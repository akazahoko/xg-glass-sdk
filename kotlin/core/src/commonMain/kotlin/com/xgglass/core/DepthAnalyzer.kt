package com.xgglass.core

import kotlin.math.sqrt

/**
 * Pure-Kotlin analyzer for monocular inverse-depth maps (e.g. MiDaS-small).
 *
 * Higher inverse-depth values correspond to closer surfaces. Detects both:
 * - **Flat close surfaces** (blank walls, closed doors, large table edges filling the frame)
 * - **Localized close obstacles** (pillars, door frames, close objects not in YOLO classes)
 *
 * Stays quiet on open corridors and streets to minimize false alarms.
 */
object DepthAnalyzer {
    fun analyzeInverseDepth(
        depthMap: FloatArray,
        width: Int,
        height: Int,
        latencyMs: Long,
        sensitivity: Float = 1.0f,
    ): DepthEstimate {
        if (width <= 0 || height <= 0 || depthMap.size < width * height) {
            return DepthEstimate(latencyMs = latencyMs)
        }

        val yStart = (height * 0.20f).toInt().coerceIn(0, height - 1)
        val yEnd = (height * 0.80f).toInt().coerceIn(yStart + 1, height)

        val xLStart = (width * 0.05f).toInt().coerceIn(0, width - 1)
        val xLEnd = (width * 0.33f).toInt().coerceIn(xLStart + 1, width)
        val xCStart = xLEnd
        val xCEnd = (width * 0.67f).toInt().coerceIn(xCStart + 1, width)
        val xRStart = xCEnd
        val xREnd = (width * 0.95f).toInt().coerceIn(xRStart + 1, width)

        val leftValues = ArrayList<Float>()
        val centerValues = ArrayList<Float>()
        val rightValues = ArrayList<Float>()

        var minInv = Float.POSITIVE_INFINITY
        var maxInv = Float.NEGATIVE_INFINITY
        var sumInv = 0.0
        var sumSqInv = 0.0
        var bandCount = 0

        for (y in yStart until yEnd) {
            val rowOffset = y * width
            for (x in xLStart until xREnd) {
                val v = depthMap[rowOffset + x]
                if (!v.isFinite()) continue
                if (v < minInv) minInv = v
                if (v > maxInv) maxInv = v
                sumInv += v
                sumSqInv += v.toDouble() * v.toDouble()
                bandCount += 1
                when {
                    x < xLEnd -> leftValues.add(v)
                    x < xCEnd -> centerValues.add(v)
                    else -> rightValues.add(v)
                }
            }
        }

        if (bandCount == 0 || !minInv.isFinite() || !maxInv.isFinite()) {
            return DepthEstimate(latencyMs = latencyMs)
        }

        val leftInv = percentile75(leftValues)
        val centerInv = percentile75(centerValues)
        val rightInv = percentile75(rightValues)

        val meanInv = (sumInv / bandCount).toFloat()
        val variance = ((sumSqInv / bandCount) - (meanInv.toDouble() * meanInv.toDouble())).coerceAtLeast(0.0)
        val stdInv = sqrt(variance).toFloat()

        // 3x3 normalized proximity grid (1.0 = closest in frame, 0.0 = farthest)
        val range = (maxInv - minInv).coerceAtLeast(1e-5f)
        val grid = ArrayList<Float>(9)
        for (gy in 0 until 3) {
            val gy0 = (gy * height) / 3
            val gy1 = (((gy + 1) * height) / 3).coerceAtLeast(gy0 + 1)
            for (gx in 0 until 3) {
                val gx0 = (gx * width) / 3
                val gx1 = (((gx + 1) * width) / 3).coerceAtLeast(gx0 + 1)
                var cellSum = 0f
                var cellCount = 0
                for (y in gy0 until gy1) {
                    val rowOffset = y * width
                    for (x in gx0 until gx1) {
                        val v = depthMap[rowOffset + x]
                        if (v.isFinite()) {
                            cellSum += v
                            cellCount += 1
                        }
                    }
                }
                val cellAvg = if (cellCount > 0) cellSum / cellCount else minInv
                grid.add(((cellAvg - minInv) / range).coerceIn(0f, 1f))
            }
        }

        val isRawMidasScale = maxInv > 5f
        fun estMeters(inv: Float): Float = if (isRawMidasScale) {
            (950f / inv.coerceAtLeast(50f)).coerceIn(0.3f, 10f)
        } else {
            (0.5f / inv.coerceAtLeast(0.05f)).coerceIn(0.3f, 10f)
        }

        val leftDistM = estMeters(leftInv)
        val centerDistM = estMeters(centerInv)
        val rightDistM = estMeters(rightInv)
        val minDistM = minOf(leftDistM, centerDistM, rightDistM)

        val factor = 1f / sensitivity.coerceIn(0.5f, 2.0f)
        val cv = if (meanInv > 1e-5f) stdInv / meanInv else Float.POSITIVE_INFINITY

        val isFlatCloseSurface: Boolean
        val blockingZone: HorizontalZone?

        if (cv < 0.18f && centerDistM <= 0.95f * factor && (!isRawMidasScale || minInv >= 650f)) {
            isFlatCloseSurface = true
            blockingZone = HorizontalZone.CENTER
        } else {
            isFlatCloseSurface = false
            val zonePairs = listOf(
                Triple(HorizontalZone.CENTER, centerInv, centerDistM),
                Triple(HorizontalZone.LEFT, leftInv, leftDistM),
                Triple(HorizontalZone.RIGHT, rightInv, rightDistM),
            )
            // Prefer CENTER when close; otherwise pick the closest standout zone.
            val centerNorm = (centerInv - minInv) / range
            blockingZone = when {
                centerDistM <= 1.05f * factor && centerNorm >= 0.75f -> HorizontalZone.CENTER
                else -> {
                    val closest = zonePairs.minByOrNull { it.third }
                    if (closest != null) {
                        val norm = (closest.second - minInv) / range
                        if (closest.third <= 0.95f * factor && norm >= 0.78f) closest.first else null
                    } else {
                        null
                    }
                }
            }
        }

        return DepthEstimate(
            grid = grid,
            centerDistanceM = centerDistM,
            minDistanceM = minDistM,
            latencyMs = latencyMs,
            blockingZone = blockingZone,
            isFlatCloseSurface = isFlatCloseSurface,
            rawCenterScore = centerInv,
        )
    }

    fun toSpatialAlert(estimate: DepthEstimate): SpatialAlert? {
        val zone = estimate.blockingZone ?: return null
        val azimuthDeg = when (zone) {
            HorizontalZone.LEFT -> -25f
            HorizontalZone.CENTER -> 0f
            HorizontalZone.RIGHT -> 25f
        }
        val pan = when (zone) {
            HorizontalZone.LEFT -> -0.7f
            HorizontalZone.CENTER -> 0f
            HorizontalZone.RIGHT -> 0.7f
        }
        val distanceLevel = if ((estimate.minDistanceM ?: 2f) <= 1.0f) {
            DistanceLevel.CLOSE
        } else {
            DistanceLevel.NEAR
        }
        val label = if (estimate.isFlatCloseSurface) "wall_or_door" else "close_surface"
        val isUrgent = zone == HorizontalZone.CENTER || distanceLevel == DistanceLevel.CLOSE
        return SpatialAlert(
            label = label,
            zone = zone,
            azimuthDeg = azimuthDeg,
            distanceLevel = distanceLevel,
            distanceM = estimate.centerDistanceM,
            pan = pan,
            isUrgent = isUrgent,
        )
    }

    private fun percentile75(values: ArrayList<Float>): Float {
        if (values.isEmpty()) return 0f
        values.sort()
        val idx = ((values.size - 1) * 0.75f).toInt().coerceIn(0, values.size - 1)
        return values[idx]
    }
}

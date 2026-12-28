package com.xgglass.core

import kotlin.math.sqrt

/**
 * Pure-Kotlin analyzer for monocular inverse-depth maps (e.g. MiDaS-small).
 *
 * Higher inverse-depth values correspond to closer surfaces. Divides the horizontal band into
 * 5 plain directional sectors (`LEFT / FRONT_LEFT / FRONT / FRONT_RIGHT / RIGHT`) and reports
 * the genuinely closest sector instead of forcing `CENTER`, while staying quiet on open corridors and streets.
 */
object DepthAnalyzer {
    private data class SectorRange(
        val clockHour: Int,
        val zone: HorizontalZone,
        val direction: DirectionSector,
        val xStartFrac: Float,
        val xEndFrac: Float,
    )

    private val SECTORS = listOf(
        SectorRange(10, HorizontalZone.LEFT, DirectionSector.LEFT, 0.05f, 0.22f),
        SectorRange(11, HorizontalZone.LEFT, DirectionSector.FRONT_LEFT, 0.22f, 0.38f),
        SectorRange(12, HorizontalZone.CENTER, DirectionSector.FRONT, 0.38f, 0.62f),
        SectorRange(1, HorizontalZone.RIGHT, DirectionSector.FRONT_RIGHT, 0.62f, 0.78f),
        SectorRange(2, HorizontalZone.RIGHT, DirectionSector.RIGHT, 0.78f, 0.95f),
    )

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
        val xREnd = (width * 0.95f).toInt().coerceIn(xLStart + 1, width)

        val sectorValues = Array(SECTORS.size) { ArrayList<Float>() }
        val sectorBounds = SECTORS.map { s ->
            val xs = (width * s.xStartFrac).toInt().coerceIn(0, width - 1)
            val xe = (width * s.xEndFrac).toInt().coerceIn(xs + 1, width)
            xs to xe
        }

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
                for (i in sectorBounds.indices) {
                    val (xs, xe) = sectorBounds[i]
                    if (x in xs until xe) {
                        sectorValues[i].add(v)
                        break
                    }
                }
            }
        }

        if (bandCount == 0 || !minInv.isFinite() || !maxInv.isFinite()) {
            return DepthEstimate(latencyMs = latencyMs)
        }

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

        val sectorInvs = sectorValues.map { percentile75(it) }
        val sectorDists = sectorInvs.map { estMeters(it) }
        val centerInv = sectorInvs[2] // 12 o'clock
        val centerDistM = sectorDists[2]
        val minDistM = sectorDists.minOrNull() ?: centerDistM

        val factor = 1f / sensitivity.coerceIn(0.5f, 2.0f)
        val cv = if (meanInv > 1e-5f) stdInv / meanInv else Float.POSITIVE_INFINITY

        val isFlatCloseSurface: Boolean
        val blockingZone: HorizontalZone?
        val blockingClockHour: Int?
        val blockingDirection: DirectionSector?

        if (cv < 0.16f && centerDistM <= 0.85f * factor && (!isRawMidasScale || minInv >= 820f)) {
            isFlatCloseSurface = true
            blockingZone = HorizontalZone.CENTER
            blockingClockHour = 12
            blockingDirection = DirectionSector.FRONT
        } else {
            isFlatCloseSurface = false
            // Always pick the truly closest sector (highest p75 inverse depth) instead of forcing CENTER.
            var bestIdx = -1
            var bestInv = Float.NEGATIVE_INFINITY
            for (i in sectorInvs.indices) {
                if (sectorValues[i].isNotEmpty() && sectorInvs[i] > bestInv) {
                    bestInv = sectorInvs[i]
                    bestIdx = i
                }
            }
            if (bestIdx >= 0) {
                val closestDistM = sectorDists[bestIdx]
                val closestNorm = (bestInv - minInv) / range
                if (closestDistM <= 0.92f * factor && closestNorm >= 0.85f) {
                    blockingZone = SECTORS[bestIdx].zone
                    blockingClockHour = SECTORS[bestIdx].clockHour
                    blockingDirection = SECTORS[bestIdx].direction
                } else {
                    blockingZone = null
                    blockingClockHour = null
                    blockingDirection = null
                }
            } else {
                blockingZone = null
                blockingClockHour = null
                blockingDirection = null
            }
        }

        val nearFloorInv = meanInvInRegion(depthMap, width, height, 0.30f, 0.70f, 0.78f, 0.94f)
        val aheadFloorInv = meanInvInRegion(depthMap, width, height, 0.30f, 0.70f, 0.60f, 0.76f)
        val midFloorInv = meanInvInRegion(depthMap, width, height, 0.30f, 0.70f, 0.45f, 0.60f)

        val nearFloorNorm = (nearFloorInv - minInv) / range
        val ratio = if (nearFloorInv > 0f) aheadFloorInv / nearFloorInv else Float.POSITIVE_INFINITY
        val maxRatio = (0.48f * sensitivity.coerceIn(0.5f, 2.0f)).coerceIn(0.36f, 0.58f)
        val hasDropOffAhead = !isFlatCloseSurface &&
            nearFloorInv > 0f &&
            aheadFloorInv > 0f &&
            nearFloorNorm >= 0.45f &&
            ratio <= maxRatio &&
            (nearFloorInv - aheadFloorInv) / range >= 0.35f &&
            (nearFloorInv - aheadFloorInv) > (aheadFloorInv - midFloorInv) * 1.6f + 0.05f * range
        val dropOffConfidence = if (hasDropOffAhead) {
            ((0.60f - ratio) / 0.40f).coerceIn(0f, 1f)
        } else {
            0f
        }

        return DepthEstimate(
            grid = grid,
            centerDistanceM = centerDistM,
            minDistanceM = minDistM,
            latencyMs = latencyMs,
            blockingZone = blockingZone,
            isFlatCloseSurface = isFlatCloseSurface,
            rawCenterScore = centerInv,
            blockingClockHour = blockingClockHour,
            blockingDirection = blockingDirection,
            sectorDistancesM = sectorDists,
            hasDropOffAhead = hasDropOffAhead,
            dropOffConfidence = dropOffConfidence,
        )
    }

    fun estimateSectorDistanceM(estimate: DepthEstimate?, direction: DirectionSector): Float? {
        if (estimate == null) return null
        val fromSector = estimate.sectorDistancesM?.getOrNull(direction.ordinal)
        if (fromSector != null && fromSector.isFinite() && fromSector > 0f) return fromSector
        return if (direction == DirectionSector.FRONT) {
            estimate.centerDistanceM ?: estimate.minDistanceM
        } else {
            estimate.minDistanceM
        }
    }

    fun toSpatialAlert(estimate: DepthEstimate): SpatialAlert? {
        val zone = estimate.blockingZone ?: return if (estimate.hasDropOffAhead) {
            SpatialAlert(
                label = "drop_off",
                zone = HorizontalZone.CENTER,
                azimuthDeg = 0f,
                distanceLevel = DistanceLevel.CLOSE,
                distanceM = 1.0f,
                pan = 0f,
                isUrgent = true,
                clockHour = 12,
                direction = DirectionSector.FRONT,
            )
        } else {
            null
        }
        val direction = estimate.blockingDirection ?: when (estimate.blockingClockHour) {
            10 -> DirectionSector.LEFT
            11 -> DirectionSector.FRONT_LEFT
            12 -> DirectionSector.FRONT
            1 -> DirectionSector.FRONT_RIGHT
            2 -> DirectionSector.RIGHT
            else -> when (zone) {
                HorizontalZone.LEFT -> DirectionSector.LEFT
                HorizontalZone.CENTER -> DirectionSector.FRONT
                HorizontalZone.RIGHT -> DirectionSector.RIGHT
            }
        }
        val clockHour = estimate.blockingClockHour ?: when (direction) {
            DirectionSector.LEFT -> 10
            DirectionSector.FRONT_LEFT -> 11
            DirectionSector.FRONT -> 12
            DirectionSector.FRONT_RIGHT -> 1
            DirectionSector.RIGHT -> 2
        }
        val pan = when (direction) {
            DirectionSector.LEFT -> -0.75f
            DirectionSector.FRONT_LEFT -> -0.38f
            DirectionSector.FRONT -> 0f
            DirectionSector.FRONT_RIGHT -> 0.38f
            DirectionSector.RIGHT -> 0.75f
        }
        val azimuthDeg = when (direction) {
            DirectionSector.LEFT -> -26f
            DirectionSector.FRONT_LEFT -> -13f
            DirectionSector.FRONT -> 0f
            DirectionSector.FRONT_RIGHT -> 13f
            DirectionSector.RIGHT -> 26f
        }
        val distanceM = estimateSectorDistanceM(estimate, direction)
            ?: estimate.minDistanceM
            ?: estimate.centerDistanceM
        val distanceLevel = if ((distanceM ?: 2f) <= 1.0f) {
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
            distanceM = distanceM,
            pan = pan,
            isUrgent = isUrgent,
            clockHour = clockHour,
            direction = direction,
        )
    }

    private fun meanInvInRegion(
        depthMap: FloatArray,
        width: Int,
        height: Int,
        xStartFrac: Float,
        xEndFrac: Float,
        yStartFrac: Float,
        yEndFrac: Float,
    ): Float {
        val xs = (width * xStartFrac).toInt().coerceIn(0, width - 1)
        val xe = (width * xEndFrac).toInt().coerceIn(xs + 1, width)
        val ys = (height * yStartFrac).toInt().coerceIn(0, height - 1)
        val ye = (height * yEndFrac).toInt().coerceIn(ys + 1, height)
        var sum = 0.0
        var count = 0
        for (y in ys until ye) {
            val rowOffset = y * width
            for (x in xs until xe) {
                val v = depthMap[rowOffset + x]
                if (v.isFinite()) {
                    sum += v
                    count += 1
                }
            }
        }
        return if (count > 0) (sum / count).toFloat() else 0f
    }

    private fun percentile75(values: ArrayList<Float>): Float {
        if (values.isEmpty()) return 0f
        values.sort()
        val idx = ((values.size - 1) * 0.75f).toInt().coerceIn(0, values.size - 1)
        return values[idx]
    }
}

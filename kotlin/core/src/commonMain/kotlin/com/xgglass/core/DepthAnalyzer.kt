package com.xgglass.core

import kotlin.math.abs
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
        geometry: CameraGeometry? = null,
        calibrator: DepthCalibrator? = null,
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

        val calib = if (geometry != null && calibrator != null) {
            calibrator.calibrate(depthMap, width, height, geometry)
        } else {
            null
        }
        val metricGrid: FloatArray? = if (calib != null && calib.valid) {
            buildMetricGrid32(depthMap, width, height, calib)
        } else {
            null
        }

        val isRawMidasScale = maxInv > 5f
        fun estMeters(inv: Float): Float = if (isRawMidasScale) {
            (950f / inv.coerceAtLeast(50f)).coerceIn(0.3f, 10f)
        } else {
            (0.5f / inv.coerceAtLeast(0.05f)).coerceIn(0.3f, 10f)
        }

        val factor = 1f / sensitivity.coerceIn(0.5f, 2.0f)
        val cv = if (meanInv > 1e-5f) stdInv / meanInv else Float.POSITIVE_INFINITY

        val sectorInvs = sectorValues.map { percentile75(it) }
        val sectorDists: List<Float>
        val centerInv = sectorInvs[2] // 12 o'clock
        val centerDistM: Float
        val minDistM: Float

        val isFlatCloseSurface: Boolean
        val wallAhead: Boolean
        val blockingZone: HorizontalZone?
        val blockingClockHour: Int?
        val blockingDirection: DirectionSector?

        if (calib != null && calib.valid && metricGrid != null) {
            // Compute sector distances from metric depth, excluding floor rows (y = 0.20..0.62).
            val metricSectorValues = Array(SECTORS.size) { ArrayList<Float>() }
            val myStart = (height * 0.20f).toInt().coerceIn(0, height - 1)
            val myEnd = (height * 0.62f).toInt().coerceIn(myStart + 1, height)
            for (y in myStart until myEnd) {
                val rowOff = y * width
                for (x in xLStart until xREnd) {
                    val v = depthMap[rowOff + x]
                    if (!v.isFinite()) continue
                    val m = calib.toMetricDepth(v)
                    if (!m.isFinite()) continue
                    for (i in sectorBounds.indices) {
                        val (xs, xe) = sectorBounds[i]
                        if (x in xs until xe) {
                            metricSectorValues[i].add(m)
                            break
                        }
                    }
                }
            }
            sectorDists = metricSectorValues.mapIndexed { idx, vals ->
                if (vals.isNotEmpty()) percentile(vals, 0.25f) else calib.toMetricDepth(sectorInvs[idx])
                    .takeIf { it.isFinite() } ?: estMeters(sectorInvs[idx])
            }
            centerDistM = sectorDists[2]
            minDistM = sectorDists.minOrNull() ?: centerDistM

            // Calibrated wall check: centre ROI x=0.35..0.65, y=0.22..0.60
            val wallVals = collectRegionMeters(depthMap, width, height, 0.35f, 0.65f, 0.22f, 0.60f, calib)
            val wallThresholdM = (1.5f * sensitivity.coerceIn(0.5f, 2.0f)).coerceIn(0.75f, 3.0f)
            val wallDetected = if (wallVals.size >= 16) {
                wallVals.sort()
                val med = wallVals[wallVals.size / 2]
                if (med < wallThresholdM) {
                    val lo = med * 0.85f
                    val hi = med * 1.15f
                    var within = 0
                    for (m in wallVals) {
                        if (m in lo..hi) within += 1
                    }
                    within.toFloat() / wallVals.size.toFloat() >= 0.70f
                } else {
                    false
                }
            } else {
                false
            }

            if (wallDetected) {
                wallAhead = true
                isFlatCloseSurface = true
                blockingZone = HorizontalZone.CENTER
                blockingClockHour = 12
                blockingDirection = DirectionSector.FRONT
            } else {
                wallAhead = false
                isFlatCloseSurface = false
                var bestIdx = -1
                var bestDist = Float.POSITIVE_INFINITY
                for (i in sectorDists.indices) {
                    if (sectorDists[i] < bestDist) {
                        bestDist = sectorDists[i]
                        bestIdx = i
                    }
                }
                if (bestIdx >= 0 && bestDist <= 0.92f * factor) {
                    blockingZone = SECTORS[bestIdx].zone
                    blockingClockHour = SECTORS[bestIdx].clockHour
                    blockingDirection = SECTORS[bestIdx].direction
                } else {
                    blockingZone = null
                    blockingClockHour = null
                    blockingDirection = null
                }
            }
        } else {
            sectorDists = sectorInvs.map { estMeters(it) }
            centerDistM = sectorDists[2]
            minDistM = sectorDists.minOrNull() ?: centerDistM

            // Uncalibrated wall check fallback (relative inverse depth only, distance reported null in alert).
            val roiVals = collectRegionValues(depthMap, width, height, 0.35f, 0.65f, 0.22f, 0.60f)
            val uncalibWall = if (geometry != null && roiVals.size >= 16) {
                val frameVals = collectRegionValues(depthMap, width, height, 0.05f, 0.95f, 0.20f, 0.80f)
                val frameP95 = if (frameVals.isNotEmpty()) percentile(frameVals, 0.95f) else maxInv
                roiVals.sort()
                val roiMed = roiVals[roiVals.size / 2]
                val roiP10 = roiVals[(roiVals.size - 1) / 10]
                var roiSum = 0.0
                var roiSumSq = 0.0
                for (v in roiVals) {
                    roiSum += v
                    roiSumSq += v.toDouble() * v.toDouble()
                }
                val roiMean = (roiSum / roiVals.size).toFloat()
                val roiVar = ((roiSumSq / roiVals.size) - roiMean.toDouble() * roiMean.toDouble()).coerceAtLeast(0.0)
                val roiCv = if (abs(roiMean) > 1e-5f) sqrt(roiVar).toFloat() / abs(roiMean) else Float.POSITIVE_INFINITY
                roiCv < 0.10f && roiMed >= 0.90f * frameP95 && roiP10 >= 0.75f * roiMed
            } else {
                false
            }

            if (uncalibWall) {
                wallAhead = true
                isFlatCloseSurface = true
                blockingZone = HorizontalZone.CENTER
                blockingClockHour = 12
                blockingDirection = DirectionSector.FRONT
            } else if (cv < 0.16f && centerDistM <= 0.85f * factor && (!isRawMidasScale || minInv >= 820f)) {
                wallAhead = false
                isFlatCloseSurface = true
                blockingZone = HorizontalZone.CENTER
                blockingClockHour = 12
                blockingDirection = DirectionSector.FRONT
            } else {
                wallAhead = false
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
            metricGrid = metricGrid,
            calibrated = calib?.valid == true,
            calibScale = calib?.takeIf { it.valid }?.scale,
            calibShift = calib?.takeIf { it.valid }?.shift,
            pitchDownDeg = calib?.takeIf { it.valid }?.pitchDownDeg,
            wallAhead = wallAhead,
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
        val distanceM = if (estimate.wallAhead && !estimate.calibrated) {
            null
        } else {
            estimateSectorDistanceM(estimate, direction)
                ?: estimate.minDistanceM
                ?: estimate.centerDistanceM
        }
        val distanceLevel = if (estimate.wallAhead && distanceM == null) {
            DistanceLevel.CLOSE
        } else if ((distanceM ?: 2f) <= 1.0f) {
            DistanceLevel.CLOSE
        } else {
            DistanceLevel.NEAR
        }
        val label = when {
            estimate.wallAhead -> "wall"
            estimate.isFlatCloseSurface -> "wall_or_door"
            else -> "close_surface"
        }
        val isUrgent = estimate.wallAhead || zone == HorizontalZone.CENTER || distanceLevel == DistanceLevel.CLOSE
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

    private fun percentile75(values: ArrayList<Float>): Float = percentile(values, 0.75f)

    private fun percentile(values: ArrayList<Float>, frac: Float): Float {
        if (values.isEmpty()) return 0f
        values.sort()
        val idx = ((values.size - 1) * frac.coerceIn(0f, 1f)).toInt().coerceIn(0, values.size - 1)
        return values[idx]
    }

    private fun collectRegionValues(
        depthMap: FloatArray,
        width: Int,
        height: Int,
        xStartFrac: Float,
        xEndFrac: Float,
        yStartFrac: Float,
        yEndFrac: Float,
    ): ArrayList<Float> {
        val xs = (width * xStartFrac).toInt().coerceIn(0, width - 1)
        val xe = (width * xEndFrac).toInt().coerceIn(xs + 1, width)
        val ys = (height * yStartFrac).toInt().coerceIn(0, height - 1)
        val ye = (height * yEndFrac).toInt().coerceIn(ys + 1, height)
        val out = ArrayList<Float>((xe - xs) * (ye - ys))
        for (y in ys until ye) {
            val rowOff = y * width
            for (x in xs until xe) {
                val v = depthMap[rowOff + x]
                if (v.isFinite()) out.add(v)
            }
        }
        return out
    }

    private fun collectRegionMeters(
        depthMap: FloatArray,
        width: Int,
        height: Int,
        xStartFrac: Float,
        xEndFrac: Float,
        yStartFrac: Float,
        yEndFrac: Float,
        calib: DepthCalibrationResult,
    ): ArrayList<Float> {
        val xs = (width * xStartFrac).toInt().coerceIn(0, width - 1)
        val xe = (width * xEndFrac).toInt().coerceIn(xs + 1, width)
        val ys = (height * yStartFrac).toInt().coerceIn(0, height - 1)
        val ye = (height * yEndFrac).toInt().coerceIn(ys + 1, height)
        val out = ArrayList<Float>((xe - xs) * (ye - ys))
        for (y in ys until ye) {
            val rowOff = y * width
            for (x in xs until xe) {
                val v = depthMap[rowOff + x]
                if (!v.isFinite()) continue
                val m = calib.toMetricDepth(v)
                if (m.isFinite()) out.add(m)
            }
        }
        return out
    }

    private fun buildMetricGrid32(
        depthMap: FloatArray,
        width: Int,
        height: Int,
        calib: DepthCalibrationResult,
    ): FloatArray {
        val gridSize = 32
        val out = FloatArray(gridSize * gridSize) { Float.NaN }
        for (gy in 0 until gridSize) {
            val y0 = (gy * height) / gridSize
            val y1 = (((gy + 1) * height) / gridSize).coerceAtLeast(y0 + 1).coerceAtMost(height)
            for (gx in 0 until gridSize) {
                val x0 = (gx * width) / gridSize
                val x1 = (((gx + 1) * width) / gridSize).coerceAtLeast(x0 + 1).coerceAtMost(width)
                var sum = 0.0
                var count = 0
                for (y in y0 until y1) {
                    val rowOff = y * width
                    for (x in x0 until x1) {
                        val v = depthMap[rowOff + x]
                        if (v.isFinite()) {
                            sum += v
                            count += 1
                        }
                    }
                }
                if (count > 0) {
                    val avgInv = (sum / count).toFloat()
                    out[gy * gridSize + gx] = calib.toMetricDepth(avgInv)
                }
            }
        }
        return out
    }
}

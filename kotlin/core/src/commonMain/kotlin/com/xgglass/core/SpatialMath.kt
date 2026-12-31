package com.xgglass.core

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.tan

enum class HorizontalZone { LEFT, CENTER, RIGHT }
enum class DistanceLevel { FAR, NEAR, CLOSE }

data class SpatialAlert(
    val label: String,
    val zone: HorizontalZone,
    val azimuthDeg: Float,
    val distanceLevel: DistanceLevel,
    val distanceM: Float?,
    val pan: Float,
    val isUrgent: Boolean,
    val clockHour: Int = 12,
    val direction: DirectionSector = DirectionSector.FRONT,
)

object SpatialMath {
    fun toDirection(centerX: Float): DirectionSector = when {
        centerX < 0.18f -> DirectionSector.LEFT
        centerX < 0.38f -> DirectionSector.FRONT_LEFT
        centerX <= 0.62f -> DirectionSector.FRONT
        centerX <= 0.82f -> DirectionSector.FRONT_RIGHT
        else -> DirectionSector.RIGHT
    }

    fun toClockHour(centerX: Float): Int = when (toDirection(centerX)) {
        DirectionSector.LEFT -> 10
        DirectionSector.FRONT_LEFT -> 11
        DirectionSector.FRONT -> 12
        DirectionSector.FRONT_RIGHT -> 1
        DirectionSector.RIGHT -> 2
    }

    /** Stereo pan (-0.8..0.8) for a coarse direction sector. */
    fun panForDirection(direction: DirectionSector): Float = when (direction) {
        DirectionSector.LEFT -> -0.8f
        DirectionSector.FRONT_LEFT -> -0.4f
        DirectionSector.FRONT -> 0f
        DirectionSector.FRONT_RIGHT -> 0.4f
        DirectionSector.RIGHT -> 0.8f
    }

    private fun typicalHeightMeters(label: String): Float = when (label.trim().lowercase()) {
        "person" -> 1.65f
        "door", "closed door", "glass door", "elevator", "wardrobe", "refrigerator" -> 2.0f
        "bus", "truck" -> 2.8f
        "car", "vehicle", "taxi", "van" -> 1.5f
        "bicycle", "bike", "motorcycle", "scooter",
        "cart", "shopping cart", "luggage cart", "wheelchair", "stroller" -> 1.05f
        "chair", "stool", "couch", "bench", "trash can",
        "bollard", "fire hydrant", "pillar", "pole", "railing", "barrier", "fence" -> 0.85f
        "table", "dining table", "desk", "counter", "cabinet", "shelf" -> 0.78f
        "traffic cone", "wet floor sign", "backpack", "suitcase", "luggage",
        "bag", "box", "cardboard box", "crate", "potted plant", "plant" -> 0.65f
        "dog", "cat", "bucket" -> 0.50f
        else -> 1.15f
    }

    private val NON_FLOOR_STANDING_LABELS = setOf(
        "wall",
        "wall_or_door",
        "traffic light",
        "traffic sign",
        "street lamp",
        "stop sign",
        "tv",
        "monitor",
        "clock",
    )

    fun estimateDistanceMeters(
        item: DetectedItem,
        depthEstimate: DepthEstimate? = null,
        geometry: CameraGeometry? = null,
    ): Float? {
        item.estimatedDistanceM?.let { explicit ->
            if (explicit.isFinite() && explicit > 0f) return explicit.coerceIn(0.3f, 10f)
        }
        val boxHeight = (item.box.bottom - item.box.top).coerceAtLeast(0f)
        val heavilyClipped = item.box.top <= 0.02f && item.box.bottom >= 0.98f

        // Calibrated path: fuse ground-contact (0.50), box-lower-half metric depth (0.35),
        // and geometry-aware pinhole height (0.15).
        val metricGrid = depthEstimate?.metricGrid
        if (depthEstimate?.calibrated == true && metricGrid != null && metricGrid.size == 32 * 32) {
            val dDepth = medianMetricDepthInLowerHalf(metricGrid, 32, item.box)
            val normLabel = item.label.trim().lowercase()
            val dGround = if (geometry != null &&
                item.box.bottom < 0.97f &&
                normLabel !in NON_FLOOR_STANDING_LABELS
            ) {
                val pitchDeg = depthEstimate.pitchDownDeg ?: geometry.pitchDownDeg
                if (pitchDeg != null && pitchDeg.isFinite()) {
                    val tanHalfVFov = tan((geometry.vFovDeg * 0.5) * PI / 180.0)
                    val alphaBottom = atan((item.box.bottom.toDouble() - 0.5) * 2.0 * tanHalfVFov)
                    val rayAngle = pitchDeg * PI / 180.0 + alphaBottom
                    if (rayAngle > 2.0 * PI / 180.0) {
                        (geometry.heightM.toDouble() / tan(rayAngle)).toFloat()
                            .takeIf { it.isFinite() && it > 0f }
                            ?.coerceIn(0.35f, 10.0f)
                    } else null
                } else null
            } else null

            val dPinhole = if (!heavilyClipped && boxHeight >= 0.08f && geometry != null && geometry.vFovDeg in 10f..130f) {
                val knownHeightM = typicalHeightMeters(item.label)
                val tanHalfVFov = tan((geometry.vFovDeg * 0.5) * PI / 180.0).toFloat()
                if (tanHalfVFov > 1e-4f) {
                    (knownHeightM / (boxHeight * 2f * tanHalfVFov)).coerceIn(0.35f, 10.0f)
                } else null
            } else null

            var weightSum = 0f
            var weighted = 0f
            if (dGround != null) {
                weighted += 0.50f * dGround
                weightSum += 0.50f
            }
            if (dDepth != null) {
                weighted += 0.35f * dDepth
                weightSum += 0.35f
            }
            if (dPinhole != null) {
                weighted += 0.15f * dPinhole
                weightSum += 0.15f
            }
            if (weightSum > 0f) {
                return (weighted / weightSum).coerceIn(0.35f, 8.0f)
            }
        }

        val centerX = (item.box.left + item.box.right) / 2f
        val dir = toDirection(centerX)
        val depthM = DepthAnalyzer.estimateSectorDistanceM(depthEstimate, dir)
            ?.takeIf { it.isFinite() && it > 0f }

        val reliablePinhole = if (!heavilyClipped && boxHeight >= 0.08f) {
            val knownHeightM = typicalHeightMeters(item.label)
            if (geometry != null && geometry.vFovDeg in 10f..130f) {
                val tanHalfVFov = tan((geometry.vFovDeg * 0.5) * PI / 180.0).toFloat()
                if (tanHalfVFov > 1e-4f) {
                    (knownHeightM / (boxHeight * 2f * tanHalfVFov)).coerceIn(0.4f, 8.0f)
                } else {
                    ((knownHeightM * 0.90f) / boxHeight).coerceIn(0.4f, 8.0f)
                }
            } else {
                ((knownHeightM * 0.90f) / boxHeight).coerceIn(0.4f, 8.0f)
            }
        } else {
            null
        }

        return when {
            depthM != null && reliablePinhole != null -> (0.6f * depthM + 0.4f * reliablePinhole).coerceIn(0.35f, 8.0f)
            depthM != null -> depthM.coerceIn(0.35f, 8.0f)
            reliablePinhole != null -> reliablePinhole
            heavilyClipped -> 0.6f
            else -> null
        }
    }

    private fun medianMetricDepthInLowerHalf(
        metricGrid: FloatArray,
        gridSize: Int,
        box: BoundingBoxNorm,
    ): Float? {
        val midY = (box.top + box.bottom) * 0.5f
        val gx0 = (box.left * gridSize).toInt().coerceIn(0, gridSize - 1)
        val gx1 = (box.right * gridSize).toInt().coerceIn(gx0, gridSize - 1)
        val gy0 = (midY * gridSize).toInt().coerceIn(0, gridSize - 1)
        val gy1 = (box.bottom * gridSize).toInt().coerceIn(gy0, gridSize - 1)
        val vals = ArrayList<Float>()
        for (gy in gy0..gy1) {
            val rowOff = gy * gridSize
            for (gx in gx0..gx1) {
                val m = metricGrid[rowOff + gx]
                if (m.isFinite() && m > 0f) vals.add(m)
            }
        }
        if (vals.isEmpty()) return null
        vals.sort()
        val mid = vals.size / 2
        return if (vals.size % 2 == 1) vals[mid] else (vals[mid - 1] + vals[mid]) * 0.5f
    }

    fun toSpatialAlert(
        item: DetectedItem,
        fovDeg: Float = 70f,
        sensitivity: Float = 1.0f,
        depthEstimate: DepthEstimate? = null,
    ): SpatialAlert? {
        val centerX = (item.box.left + item.box.right) / 2f
        val direction = toDirection(centerX)
        val clockHour = toClockHour(centerX)
        val zone = when (direction) {
            DirectionSector.LEFT, DirectionSector.FRONT_LEFT -> HorizontalZone.LEFT
            DirectionSector.FRONT -> HorizontalZone.CENTER
            DirectionSector.FRONT_RIGHT, DirectionSector.RIGHT -> HorizontalZone.RIGHT
        }
        val factor = 1f / sensitivity.coerceIn(0.5f, 2.0f)
        val area = ((item.box.right - item.box.left) * (item.box.bottom - item.box.top))
            .coerceAtLeast(0f)
        val height = (item.box.bottom - item.box.top).coerceAtLeast(0f)
        // Ignore high non-walking items (ceiling lights, wall screens, high signs)
        if (item.box.bottom < 0.42f && area < 0.25f) return null
        val boxDistanceLevel = if (area >= 0.28f * factor || height >= 0.62f * factor) {
            DistanceLevel.CLOSE
        } else if (area >= 0.16f * factor || height >= 0.45f * factor) {
            DistanceLevel.NEAR
        } else DistanceLevel.FAR
        var outDistanceM = estimateDistanceMeters(item, depthEstimate)
        val sens = sensitivity.coerceIn(0.5f, 2.0f)
        val distanceLevel = if (depthEstimate?.calibrated == true && outDistanceM != null) {
            val d = outDistanceM
            if (height >= 0.62f && d > 2.5f) {
                // Huge box contradicting far metric distance: distance is unreliable, suppress number.
                outDistanceM = null
                boxDistanceLevel
            } else {
                when {
                    d <= 1.2f * sens -> DistanceLevel.CLOSE
                    d <= 2.5f * sens -> DistanceLevel.NEAR
                    else -> DistanceLevel.FAR
                }
            }
        } else {
            boxDistanceLevel
        }
        val overlapsCenter = item.box.left < 0.62f && item.box.right > 0.38f
        val urgent = (zone == HorizontalZone.CENTER && distanceLevel != DistanceLevel.FAR) ||
            (overlapsCenter && (area >= 0.22f * factor || height >= 0.52f * factor)) ||
            distanceLevel == DistanceLevel.CLOSE
        val azimuth = (centerX - 0.5f) * fovDeg
        val pan = ((centerX * 2f - 1f).coerceIn(-1f, 1f))
        if (distanceLevel == DistanceLevel.FAR) return null
        return SpatialAlert(
            label = item.label,
            zone = zone,
            azimuthDeg = azimuth,
            distanceLevel = distanceLevel,
            distanceM = outDistanceM,
            pan = pan,
            isUrgent = urgent,
            clockHour = clockHour,
            direction = direction,
        )
    }
}

package com.xgglass.core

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

    fun estimateDistanceMeters(
        item: DetectedItem,
        depthEstimate: DepthEstimate? = null,
    ): Float? {
        item.estimatedDistanceM?.let { explicit ->
            if (explicit.isFinite() && explicit > 0f) return explicit.coerceIn(0.3f, 10f)
        }
        val centerX = (item.box.left + item.box.right) / 2f
        val dir = toDirection(centerX)
        val depthM = DepthAnalyzer.estimateSectorDistanceM(depthEstimate, dir)
            ?.takeIf { it.isFinite() && it > 0f }

        val boxHeight = (item.box.bottom - item.box.top).coerceAtLeast(0f)
        val heavilyClipped = item.box.top <= 0.02f && item.box.bottom >= 0.98f
        val reliablePinhole = if (!heavilyClipped && boxHeight >= 0.08f) {
            val knownHeightM = typicalHeightMeters(item.label)
            ((knownHeightM * 0.90f) / boxHeight).coerceIn(0.4f, 8.0f)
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

    fun toSpatialAlert(
        item: DetectedItem,
        fovDeg: Float = 70f,
        sensitivity: Float = 1.0f,
        depthEstimate: DepthEstimate? = null,
    ): SpatialAlert? {
        val centerX = (item.box.left + item.box.right) / 2f
        val direction = toDirection(centerX)
        val clockHour = when (direction) {
            DirectionSector.LEFT -> 10
            DirectionSector.FRONT_LEFT -> 11
            DirectionSector.FRONT -> 12
            DirectionSector.FRONT_RIGHT -> 1
            DirectionSector.RIGHT -> 2
        }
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
        val distanceLevel = if (area >= 0.28f * factor || height >= 0.62f * factor) {
            DistanceLevel.CLOSE
        } else if (area >= 0.16f * factor || height >= 0.45f * factor) {
            DistanceLevel.NEAR
        } else DistanceLevel.FAR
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
            distanceM = estimateDistanceMeters(item, depthEstimate),
            pan = pan,
            isUrgent = urgent,
            clockHour = clockHour,
            direction = direction,
        )
    }
}

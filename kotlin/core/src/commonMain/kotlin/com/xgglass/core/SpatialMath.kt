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
)

object SpatialMath {
    fun toClockHour(centerX: Float): Int = when {
        centerX < 0.18f -> 10
        centerX < 0.38f -> 11
        centerX <= 0.62f -> 12
        centerX <= 0.82f -> 1
        else -> 2
    }

    fun toSpatialAlert(
        item: DetectedItem,
        fovDeg: Float = 70f,
        sensitivity: Float = 1.0f,
    ): SpatialAlert? {
        val centerX = (item.box.left + item.box.right) / 2f
        val clockHour = toClockHour(centerX)
        val zone = when (clockHour) {
            10, 11 -> HorizontalZone.LEFT
            12 -> HorizontalZone.CENTER
            else -> HorizontalZone.RIGHT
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
            distanceM = item.estimatedDistanceM,
            pan = pan,
            isUrgent = urgent,
            clockHour = clockHour,
        )
    }
}

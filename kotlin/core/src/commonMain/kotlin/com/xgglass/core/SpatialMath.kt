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
)

object SpatialMath {
    fun toSpatialAlert(
        item: DetectedItem,
        fovDeg: Float = 70f,
        sensitivity: Float = 1.0f,
    ): SpatialAlert? {
        val centerX = (item.box.left + item.box.right) / 2f
        val zone = when {
            centerX < 0.33f -> HorizontalZone.LEFT
            centerX > 0.67f -> HorizontalZone.RIGHT
            else -> HorizontalZone.CENTER
        }
        val factor = 1f / sensitivity.coerceIn(0.5f, 2.0f)
        val area = ((item.box.right - item.box.left) * (item.box.bottom - item.box.top))
            .coerceAtLeast(0f)
        val height = (item.box.bottom - item.box.top).coerceAtLeast(0f)
        val distanceLevel = if (area >= 0.25f * factor || height >= 0.55f * factor) {
            DistanceLevel.CLOSE
        } else if (area >= 0.14f * factor || height >= 0.40f * factor) {
            DistanceLevel.NEAR
        } else DistanceLevel.FAR
        val overlapsCenter = item.box.left < 0.65f && item.box.right > 0.35f
        val urgent = (zone == HorizontalZone.CENTER && distanceLevel != DistanceLevel.FAR) ||
            (overlapsCenter && (area >= 0.20f * factor || height >= 0.48f * factor)) ||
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
        )
    }
}

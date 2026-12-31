package com.xgglass.core

data class BoundingBoxNorm(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    init {
        require(left in 0f..1f && top in 0f..1f && right in 0f..1f && bottom in 0f..1f)
    }
}

enum class DetectorBackend {
    MLKIT_DEFAULT,
    YOLO_TFLITE,
    VISION_AI,
}

data class DetectedItem(
    val label: String,
    val confidence: Float,
    val box: BoundingBoxNorm,
    val trackingId: Int? = null,
    val estimatedDistanceM: Float? = null,
)

data class DetectionFrameResult(
    val items: List<DetectedItem>,
    val latencyMs: Long,
    val backend: DetectorBackend,
)

data class PointedObjectResult(
    val label: String,
    val box: BoundingBoxNorm,
    val centerXNorm: Float,
    val centerYNorm: Float,
    val confidence: Float,
)

enum class DirectionSector { LEFT, FRONT_LEFT, FRONT, FRONT_RIGHT, RIGHT }

data class DepthEstimate(
    val grid: List<Float>? = null,
    val centerDistanceM: Float? = null,
    val minDistanceM: Float? = null,
    val latencyMs: Long,
    val blockingZone: HorizontalZone? = null,
    val isFlatCloseSurface: Boolean = false,
    val rawCenterScore: Float? = null,
    val blockingClockHour: Int? = null,
    val blockingDirection: DirectionSector? = null,
    val sectorDistancesM: List<Float>? = null,
    val hasDropOffAhead: Boolean = false,
    val dropOffConfidence: Float = 0f,
    val metricGrid: FloatArray? = null,
    val calibrated: Boolean = false,
    val calibScale: Float? = null,
    val calibShift: Float? = null,
    val pitchDownDeg: Float? = null,
    val wallAhead: Boolean = false,
)

/** Haptic feedback patterns for Android vibration */
enum class HapticPattern {
    /** Short tap - typical vibration for UI feedback */
    SHORT_TAP,
    
    /** Warning sound pattern with longer duration */
    WARNING,
    
    /** Urgent double beep - two pulses with gap */
    URGENT_DOUBLE,
}

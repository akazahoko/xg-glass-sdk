package com.xgglass.core

enum class FinderGuidance {
    TURN_LEFT,
    SLIGHT_LEFT,
    CENTERED,
    SLIGHT_RIGHT,
    TURN_RIGHT,
}

data class FinderMatch(
    val label: String,
    val box: BoundingBoxNorm,
    val centerX: Float,
    val pan: Float,
    val guidance: FinderGuidance,
    val estimatedDistanceM: Float?,
    val confidence: Float,
)

object ObjectFinderMath {
    fun toGuidance(centerX: Float): FinderGuidance = when {
        centerX < 0.22f -> FinderGuidance.TURN_LEFT
        centerX < 0.38f -> FinderGuidance.SLIGHT_LEFT
        centerX <= 0.62f -> FinderGuidance.CENTERED
        centerX <= 0.78f -> FinderGuidance.SLIGHT_RIGHT
        else -> FinderGuidance.TURN_RIGHT
    }

    fun beepIntervalMs(guidance: FinderGuidance): Long = when (guidance) {
        FinderGuidance.CENTERED -> 450L
        FinderGuidance.SLIGHT_LEFT, FinderGuidance.SLIGHT_RIGHT -> 750L
        FinderGuidance.TURN_LEFT, FinderGuidance.TURN_RIGHT -> 1_100L
    }

    fun locateBest(
        items: List<DetectedItem>,
        query: String,
        depthEstimate: DepthEstimate? = null,
    ): FinderMatch? {
        val matched = ObjectLocatorParser.matchLocalItem(items, query) ?: return null
        val centerX = matched.centerXNorm
        val pan = (centerX * 2f - 1f).coerceIn(-1f, 1f)
        val guidance = toGuidance(centerX)
        val estimatedDistanceM = SpatialMath.estimateDistanceMeters(
            DetectedItem(matched.label, matched.confidence, matched.box),
            depthEstimate,
        )
        return FinderMatch(
            label = matched.label,
            box = matched.box,
            centerX = centerX,
            pan = pan,
            guidance = guidance,
            estimatedDistanceM = estimatedDistanceM,
            confidence = matched.confidence,
        )
    }
}

package com.xgglass.core

enum class FramingDirection {
    READY,
    NO_TEXT,
    MOVE_LEFT,
    MOVE_RIGHT,
    MOVE_UP,
    MOVE_DOWN,
    MOVE_BACK,
    MOVE_CLOSER,
    HOLD_STEADY,
}

data class FramingAssessment(
    val direction: FramingDirection,
    val isReady: Boolean,
    val textBoxCount: Int,
    val unionBox: BoundingBoxNorm?,
)

object DocumentFramingMath {
    private const val MIN_SHARPNESS_SCORE = 18f
    private const val MAX_SPAN_BACK = 0.94f
    private const val WIDE_EDGE_SPAN = 0.70f
    private const val EDGE_MARGIN_MIN = 0.02f
    private const val EDGE_MARGIN_MAX = 0.98f
    private const val MIN_SPAN_CLOSER = 0.25f
    private const val CENTER_LEFT_THRESHOLD = 0.34f
    private const val CENTER_RIGHT_THRESHOLD = 0.66f
    private const val CENTER_UP_THRESHOLD = 0.30f
    private const val CENTER_DOWN_THRESHOLD = 0.70f

    fun assess(
        textBoxes: List<BoundingBoxNorm>,
        sharpnessScore: Float = 40f,
    ): FramingAssessment {
        if (textBoxes.isEmpty()) {
            return FramingAssessment(
                direction = FramingDirection.NO_TEXT,
                isReady = false,
                textBoxCount = 0,
                unionBox = null,
            )
        }

        var minLeft = 1f
        var minTop = 1f
        var maxRight = 0f
        var maxBottom = 0f
        for (box in textBoxes) {
            if (box.left < minLeft) minLeft = box.left
            if (box.top < minTop) minTop = box.top
            if (box.right > maxRight) maxRight = box.right
            if (box.bottom > maxBottom) maxBottom = box.bottom
        }

        val union = BoundingBoxNorm(
            left = minLeft.coerceIn(0f, 1f),
            top = minTop.coerceIn(0f, 1f),
            right = maxRight.coerceIn(0f, 1f),
            bottom = maxBottom.coerceIn(0f, 1f),
        )
        val width = (union.right - union.left).coerceAtLeast(0f)
        val height = (union.bottom - union.top).coerceAtLeast(0f)
        val centerX = (union.left + union.right) * 0.5f
        val centerY = (union.top + union.bottom) * 0.5f

        val touchesWideEdge =
            ((union.left < EDGE_MARGIN_MIN || union.right > EDGE_MARGIN_MAX) && width >= WIDE_EDGE_SPAN) ||
                ((union.top < EDGE_MARGIN_MIN || union.bottom > EDGE_MARGIN_MAX) && height >= WIDE_EDGE_SPAN)

        val direction = when {
            width >= MAX_SPAN_BACK || height >= MAX_SPAN_BACK || touchesWideEdge -> FramingDirection.MOVE_BACK
            maxOf(width, height) < MIN_SPAN_CLOSER -> FramingDirection.MOVE_CLOSER
            centerX < CENTER_LEFT_THRESHOLD -> FramingDirection.MOVE_LEFT
            centerX > CENTER_RIGHT_THRESHOLD -> FramingDirection.MOVE_RIGHT
            centerY < CENTER_UP_THRESHOLD -> FramingDirection.MOVE_UP
            centerY > CENTER_DOWN_THRESHOLD -> FramingDirection.MOVE_DOWN
            sharpnessScore < MIN_SHARPNESS_SCORE -> FramingDirection.HOLD_STEADY
            else -> FramingDirection.READY
        }

        return FramingAssessment(
            direction = direction,
            isReady = direction == FramingDirection.READY,
            textBoxCount = textBoxes.size,
            unionBox = union,
        )
    }
}

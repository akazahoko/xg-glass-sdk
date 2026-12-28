package com.xgglass.core

import kotlin.math.sqrt

data class NormalizedPoint(val x: Float, val y: Float)

/**
 * Pure-Kotlin geometry helpers for egocentric finger-pointing detection using
 * MediaPipe's 21-point hand landmarks.
 */
object HandPointerMath {
    private const val WRIST = 0
    private const val INDEX_MCP = 5
    private const val INDEX_PIP = 6
    private const val INDEX_TIP = 8
    private const val MIDDLE_PIP = 10
    private const val MIDDLE_TIP = 12
    private const val RING_PIP = 14
    private const val RING_TIP = 16
    private const val PINKY_PIP = 18
    private const val PINKY_TIP = 20

    private fun dist(a: NormalizedPoint, b: NormalizedPoint): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        return sqrt(dx * dx + dy * dy)
    }

    /**
     * Detects a clear index-finger pointing gesture and projects the target slightly ahead of
     * the fingertip along the `PIP -> TIP` ray so crops focus on what the user is pointing *at*.
     */
    fun analyzeLandmarks(
        landmarks: List<NormalizedPoint>,
        handednessScore: Float = 1f,
        timestampMs: Long = 0L,
    ): HandPointerResult? {
        if (landmarks.size < 21) return null
        val wrist = landmarks[WRIST]
        val indexMcp = landmarks[INDEX_MCP]
        val indexPip = landmarks[INDEX_PIP]
        val indexTip = landmarks[INDEX_TIP]

        val indexWristTip = dist(wrist, indexTip)
        val indexWristPip = dist(wrist, indexPip)
        val indexMcpTip = dist(indexMcp, indexTip)
        val indexMcpPip = dist(indexMcp, indexPip)
        val indexExtended = indexWristTip > indexWristPip * 1.12f &&
            indexMcpTip > indexMcpPip * 1.35f
        if (!indexExtended) return null

        val otherFingers = listOf(
            MIDDLE_PIP to MIDDLE_TIP,
            RING_PIP to RING_TIP,
            PINKY_PIP to PINKY_TIP,
        )
        val curledCount = otherFingers.count { (pipIdx, tipIdx) ->
            val wristTip = dist(wrist, landmarks[tipIdx])
            val wristPip = dist(wrist, landmarks[pipIdx])
            wristTip < wristPip * 1.18f || wristTip < indexWristTip * 0.85f
        }
        if (curledCount < 2) return null

        // Project slightly past the fingertip along PIP -> TIP.
        val dx = indexTip.x - indexPip.x
        val dy = indexTip.y - indexPip.y
        val targetX = (indexTip.x + dx * 0.85f).coerceIn(0.05f, 0.95f)
        val targetY = (indexTip.y + dy * 0.85f).coerceIn(0.05f, 0.95f)

        return HandPointerResult(
            tipXNorm = targetX,
            tipYNorm = targetY,
            confidence = handednessScore.coerceIn(0f, 1f),
            timestampMs = timestampMs,
        )
    }

    /**
     * Converts a pointing target into a normalized crop box: snaps to the smallest detected
     * object containing (or within `0.06` of) the target point; otherwise centers a square crop.
     */
    fun toTargetCropBox(
        pointer: HandPointerResult,
        detectedItems: List<DetectedItem> = emptyList(),
        cropFraction: Float = 0.36f,
    ): PointedObjectResult {
        val px = pointer.tipXNorm.coerceIn(0f, 1f)
        val py = pointer.tipYNorm.coerceIn(0f, 1f)
        val snapMargin = 0.06f

        val matched = detectedItems
            .filter { item ->
                px in (item.box.left - snapMargin)..(item.box.right + snapMargin) &&
                    py in (item.box.top - snapMargin)..(item.box.bottom + snapMargin)
            }
            .minByOrNull { item ->
                (item.box.right - item.box.left).coerceAtLeast(0f) *
                    (item.box.bottom - item.box.top).coerceAtLeast(0f)
            }

        if (matched != null) {
            val padded = ObjectLocatorParser.padBox(matched.box, margin = 0.06f)
            return PointedObjectResult(
                label = matched.label,
                box = padded,
                centerXNorm = (padded.left + padded.right) * 0.5f,
                centerYNorm = (padded.top + padded.bottom) * 0.5f,
                confidence = minOf(pointer.confidence, matched.confidence).coerceIn(0f, 1f),
            )
        }

        val span = cropFraction.coerceIn(0.15f, 0.9f)
        val half = span * 0.5f
        val left = (px - half).coerceIn(0f, 1f - span)
        val top = (py - half).coerceIn(0f, 1f - span)
        val right = (left + span).coerceIn(left, 1f)
        val bottom = (top + span).coerceIn(top, 1f)
        return PointedObjectResult(
            label = "pointed area",
            box = BoundingBoxNorm(left = left, top = top, right = right, bottom = bottom),
            centerXNorm = (left + right) * 0.5f,
            centerYNorm = (top + bottom) * 0.5f,
            confidence = pointer.confidence,
        )
    }
}

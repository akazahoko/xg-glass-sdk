package com.xgglass.core

data class CropUpscaleOptions(
    val box: BoundingBoxNorm? = null,
    val fallbackCenterFraction: Float = 0.45f,
    val targetWidth: Int = 640,
    val jpegQuality: Int = 88,
    val enhanceContrast: Boolean = false,
)

enum class CaptureIssue {
    OK,
    TOO_DARK,
    OVEREXPOSED,
    TOO_BLURRY,
}

data class CaptureQuality(
    val meanLuma: Float,
    val sharpnessScore: Float,
    val issue: CaptureIssue,
) {
    val isAcceptable: Boolean get() = issue == CaptureIssue.OK
}

fun classifyCaptureQuality(meanLuma: Float, sharpnessScore: Float): CaptureQuality {
    val issue = when {
        meanLuma < 24f -> CaptureIssue.TOO_DARK
        meanLuma > 246f -> CaptureIssue.OVEREXPOSED
        sharpnessScore < 18f -> CaptureIssue.TOO_BLURRY
        else -> CaptureIssue.OK
    }
    return CaptureQuality(
        meanLuma = meanLuma,
        sharpnessScore = sharpnessScore,
        issue = issue,
    )
}

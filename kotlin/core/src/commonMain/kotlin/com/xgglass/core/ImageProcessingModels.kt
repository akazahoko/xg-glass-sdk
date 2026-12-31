package com.xgglass.core

import kotlin.math.roundToInt

enum class LowVisionFilter {
    NORMAL,
    SHARPEN,
    HIGH_CONTRAST,
    INVERT,
    YELLOW_ON_BLACK,
}

fun parseLowVisionFilter(raw: String?): LowVisionFilter = when (raw?.trim()?.lowercase()) {
    "sharpen", "crisp", "super_res", "upscale" -> LowVisionFilter.SHARPEN
    "high_contrast", "high-contrast", "contrast" -> LowVisionFilter.HIGH_CONTRAST
    "invert", "inverted", "negative" -> LowVisionFilter.INVERT
    "yellow_on_black", "yellow-on-black", "yellow" -> LowVisionFilter.YELLOW_ON_BLACK
    else -> LowVisionFilter.NORMAL
}

data class CropUpscaleOptions(
    val box: BoundingBoxNorm? = null,
    val fallbackCenterFraction: Float = 0.45f,
    val targetWidth: Int = 640,
    val jpegQuality: Int = 88,
    val enhanceContrast: Boolean = false,
    val filter: LowVisionFilter = LowVisionFilter.NORMAL,
    val superResSharpen: Boolean = false,
)

object ImageFilterMath {
    private const val YELLOW_ON_BLACK_FG: Int = 0xFFFFEB3B.toInt()
    private const val YELLOW_ON_BLACK_BG: Int = 0xFF000000.toInt()

    fun applyUnsharpMask(
        pixels: IntArray,
        width: Int,
        height: Int,
        amount: Float = 0.8f,
    ): IntArray {
        val out = pixels.copyOf()
        if (width < 3 || height < 3 || pixels.size < width * height) return out
        for (y in 1 until (height - 1)) {
            val rowOffset = y * width
            for (x in 1 until (width - 1)) {
                val idx = rowOffset + x
                var sumR = 0
                var sumG = 0
                var sumB = 0
                for (dy in -1..1) {
                    val nRow = (y + dy) * width
                    for (dx in -1..1) {
                        val np = pixels[nRow + x + dx]
                        sumR += (np shr 16) and 0xFF
                        sumG += (np shr 8) and 0xFF
                        sumB += np and 0xFF
                    }
                }
                val blurR = sumR / 9f
                val blurG = sumG / 9f
                val blurB = sumB / 9f

                val p = pixels[idx]
                val a = p and (0xFF shl 24)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF

                val outR = (r + amount * (r - blurR)).roundToInt().coerceIn(0, 255)
                val outG = (g + amount * (g - blurG)).roundToInt().coerceIn(0, 255)
                val outB = (b + amount * (b - blurB)).roundToInt().coerceIn(0, 255)
                out[idx] = a or (outR shl 16) or (outG shl 8) or outB
            }
        }
        return out
    }

    fun applyYellowOnBlack(pixels: IntArray): IntArray {
        if (pixels.isEmpty()) return IntArray(0)
        val lumas = FloatArray(pixels.size)
        var sumLuma = 0.0
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val luma = 0.299f * r + 0.587f * g + 0.114f * b
            lumas[i] = luma
            sumLuma += luma
        }
        val meanLuma = (sumLuma / pixels.size).toFloat()
        val threshold = (meanLuma * 0.92f).coerceIn(55f, 200f)
        return IntArray(pixels.size) { i ->
            if (lumas[i] >= threshold) YELLOW_ON_BLACK_FG else YELLOW_ON_BLACK_BG
        }
    }
}

enum class CaptureIssue {
    OK,
    TOO_DARK,
    OVEREXPOSED,
    TOO_BLURRY,
    NO_CONTENT,
}

data class CaptureQuality(
    val meanLuma: Float,
    val sharpnessScore: Float,
    val issue: CaptureIssue,
) {
    val isAcceptable: Boolean get() = issue == CaptureIssue.OK
}

fun classifyCaptureQuality(
    meanLuma: Float,
    sharpnessScore: Float,
    lumaStdDev: Float? = null,
): CaptureQuality {
    val issue = when {
        meanLuma < 18f -> CaptureIssue.TOO_DARK
        meanLuma > 246f -> CaptureIssue.OVEREXPOSED
        lumaStdDev != null && lumaStdDev < 1.0f -> CaptureIssue.NO_CONTENT
        sharpnessScore < 5.0f -> CaptureIssue.TOO_BLURRY
        else -> CaptureIssue.OK
    }
    return CaptureQuality(
        meanLuma = meanLuma,
        sharpnessScore = sharpnessScore,
        issue = issue,
    )
}

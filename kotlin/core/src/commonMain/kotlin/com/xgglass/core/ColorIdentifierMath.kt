package com.xgglass.core

data class ColorResult(
    val englishName: String,
    val cantoneseName: String,
    val hexApprox: String,
    val isDark: Boolean,
    val isLight: Boolean,
)

object ColorIdentifierMath {
    private const val HEX_CHARS = "0123456789ABCDEF"

    fun identifyFromArgbPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
    ): ColorResult? {
        if (width <= 0 || height <= 0 || pixels.size < width * height) {
            return null
        }

        val startX = (width * 0.32f).toInt().coerceIn(0, width - 1)
        val endX = (width * 0.68f).toInt().coerceIn(startX + 1, width)
        val startY = (height * 0.32f).toInt().coerceIn(0, height - 1)
        val endY = (height * 0.68f).toInt().coerceIn(startY + 1, height)

        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var count = 0

        for (y in startY until endY) {
            val rowOffset = y * width
            for (x in startX until endX) {
                val argb = pixels[rowOffset + x]
                val alpha = (argb ushr 24) and 0xFF
                if (alpha == 0) continue
                sumR += (argb shr 16) and 0xFF
                sumG += (argb shr 8) and 0xFF
                sumB += argb and 0xFF
                count++
            }
        }

        if (count == 0) return null

        val avgR = (sumR / count).toInt().coerceIn(0, 255)
        val avgG = (sumG / count).toInt().coerceIn(0, 255)
        val avgB = (sumB / count).toInt().coerceIn(0, 255)

        val rf = avgR / 255f
        val gf = avgG / 255f
        val bf = avgB / 255f
        val maxC = maxOf(rf, gf, bf)
        val minC = minOf(rf, gf, bf)
        val delta = maxC - minC

        val value = maxC
        val saturation = if (maxC == 0f) 0f else delta / maxC
        var hue = when {
            delta == 0f -> 0f
            maxC == rf -> 60f * (((gf - bf) / delta) % 6f)
            maxC == gf -> 60f * (((bf - rf) / delta) + 2f)
            else -> 60f * (((rf - gf) / delta) + 4f)
        }
        if (hue < 0f) hue += 360f

        val (english, cantonese) = mapHsvToName(hue, saturation, value)
        return ColorResult(
            englishName = english,
            cantoneseName = cantonese,
            hexApprox = "#${toHex2(avgR)}${toHex2(avgG)}${toHex2(avgB)}",
            isDark = value < 0.35f,
            isLight = value > 0.80f,
        )
    }

    private fun mapHsvToName(hue: Float, saturation: Float, value: Float): Pair<String, String> = when {
        value < 0.16f || (value < 0.22f && saturation < 0.25f) -> "black" to "黑色"
        saturation < 0.14f && value >= 0.82f -> "white" to "白色"
        saturation < 0.14f -> "gray" to "灰色"
        (hue < 18f || hue >= 340f) && saturation < 0.55f && value > 0.72f -> "pink" to "粉紅色"
        hue < 18f || hue >= 340f -> "red" to "紅色"
        hue < 45f && value < 0.65f -> "brown" to "啡色"
        hue < 45f -> "orange" to "橙色"
        hue < 70f && value < 0.55f -> "brown" to "啡色"
        hue < 70f -> "yellow" to "黃色"
        hue < 165f -> "green" to "綠色"
        hue < 205f -> "cyan" to "淺藍色"
        hue < 255f -> "blue" to "藍色"
        hue < 305f -> "purple" to "紫色"
        else -> "pink" to "粉紅色"
    }

    private fun toHex2(value: Int): String {
        val v = value.coerceIn(0, 255)
        return "${HEX_CHARS[v ushr 4]}${HEX_CHARS[v and 0x0F]}"
    }
}

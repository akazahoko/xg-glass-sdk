package com.xgglass.core.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.xgglass.core.CaptureQuality
import com.xgglass.core.CropUpscaleOptions
import com.xgglass.core.ImageFilterMath
import com.xgglass.core.LowVisionFilter
import com.xgglass.core.classifyCaptureQuality
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AndroidImageProcessor {
    suspend fun cropAndUpscale(
        jpegBytes: ByteArray,
        options: CropUpscaleOptions = CropUpscaleOptions(),
    ): ByteArray? = withContext(Dispatchers.Default) {
        val original = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
            ?: return@withContext null
        try {
            val box = options.box
            val cropW: Int
            val cropH: Int
            val startX: Int
            val startY: Int
            if (box != null) {
                startX = (box.left * original.width).toInt().coerceIn(0, original.width - 1)
                startY = (box.top * original.height).toInt().coerceIn(0, original.height - 1)
                cropW = ((box.right - box.left) * original.width).toInt()
                    .coerceIn(1, original.width - startX)
                cropH = ((box.bottom - box.top) * original.height).toInt()
                    .coerceIn(1, original.height - startY)
            } else {
                val fraction = options.fallbackCenterFraction.coerceIn(0.05f, 1f)
                cropW = (original.width * fraction).toInt().coerceIn(1, original.width)
                cropH = (original.height * fraction).toInt().coerceIn(1, original.height)
                startX = ((original.width - cropW) / 2).coerceAtLeast(0)
                startY = ((original.height - cropH) / 2).coerceAtLeast(0)
            }

            val cropped = Bitmap.createBitmap(original, startX, startY, cropW, cropH)
            try {
                val outW = options.targetWidth.coerceAtLeast(1)
                val outH = (cropH * (outW.toFloat() / cropW)).toInt().coerceAtLeast(1)
                var scaled = if ((options.superResSharpen || options.filter == LowVisionFilter.SHARPEN) && outW > cropW * 1.8f) {
                    val midW = ((cropW + outW) / 2).coerceAtLeast(1)
                    val midH = ((cropH + outH) / 2).coerceAtLeast(1)
                    val mid = Bitmap.createScaledBitmap(cropped, midW, midH, true)
                    try {
                        Bitmap.createScaledBitmap(mid, outW, outH, true)
                    } finally {
                        if (mid !== cropped && mid !== original) mid.recycle()
                    }
                } else {
                    Bitmap.createScaledBitmap(cropped, outW, outH, true)
                }
                try {
                    fun swap(next: Bitmap) {
                        if (next !== scaled) {
                            if (scaled !== cropped && scaled !== original) scaled.recycle()
                            scaled = next
                        }
                    }

                    when (options.filter) {
                        LowVisionFilter.NORMAL -> {
                            if (options.enhanceContrast) {
                                swap(applyColorMatrix(scaled, contrastMatrix(contrast = 1.25f, saturation = 1.05f)))
                            }
                            if (options.superResSharpen) {
                                swap(applyPixelFilter(scaled) { pixels, w, h ->
                                    ImageFilterMath.applyUnsharpMask(pixels, w, h, amount = 0.55f)
                                })
                            }
                        }

                        LowVisionFilter.SHARPEN -> {
                            swap(applyColorMatrix(scaled, contrastMatrix(contrast = 1.15f, saturation = 1.0f)))
                            swap(applyPixelFilter(scaled) { pixels, w, h ->
                                ImageFilterMath.applyUnsharpMask(pixels, w, h, amount = 0.85f)
                            })
                        }

                        LowVisionFilter.HIGH_CONTRAST -> {
                            swap(applyColorMatrix(scaled, contrastMatrix(contrast = 1.75f, saturation = 1.0f)))
                            swap(applyPixelFilter(scaled) { pixels, w, h ->
                                ImageFilterMath.applyUnsharpMask(pixels, w, h, amount = 0.65f)
                            })
                        }

                        LowVisionFilter.INVERT -> {
                            val invert = ColorMatrix(floatArrayOf(
                                -1f, 0f, 0f, 0f, 255f,
                                0f, -1f, 0f, 0f, 255f,
                                0f, 0f, -1f, 0f, 255f,
                                0f, 0f, 0f, 1f, 0f,
                            )).apply {
                                postConcat(contrastMatrix(contrast = 1.2f, saturation = 1.0f))
                            }
                            swap(applyColorMatrix(scaled, invert))
                        }

                        LowVisionFilter.YELLOW_ON_BLACK -> {
                            swap(applyPixelFilter(scaled) { pixels, _, _ ->
                                ImageFilterMath.applyYellowOnBlack(pixels)
                            })
                        }
                    }

                    ByteArrayOutputStream().use {
                        scaled.compress(
                            Bitmap.CompressFormat.JPEG,
                            options.jpegQuality.coerceIn(1, 100),
                            it,
                        )
                        it.toByteArray()
                    }
                } finally {
                    if (scaled !== cropped && scaled !== original) scaled.recycle()
                }
            } finally {
                if (cropped !== original) cropped.recycle()
            }
        } finally {
            original.recycle()
        }
    }

    suspend fun assessCaptureQuality(jpegBytes: ByteArray): CaptureQuality? = withContext(Dispatchers.Default) {
        if (jpegBytes.isEmpty()) return@withContext null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 128 && bounds.outHeight / (sample * 2) >= 128) {
            sample *= 2
        }
        val bitmap = BitmapFactory.decodeByteArray(
            jpegBytes,
            0,
            jpegBytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return@withContext null
        try {
            val w = bitmap.width
            val h = bitmap.height
            if (w < 4 || h < 4) return@withContext null
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            val luma = FloatArray(w * h)
            var sumLuma = 0.0
            for (i in pixels.indices) {
                val p = pixels[i]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val y = 0.299f * r + 0.587f * g + 0.114f * b
                luma[i] = y
                sumLuma += y
            }
            val meanLuma = (sumLuma / pixels.size).toFloat()

            var gradSum = 0.0
            var gradCount = 0
            for (row in 1 until (h - 1)) {
                val offset = row * w
                for (col in 1 until (w - 1)) {
                    val idx = offset + col
                    val c = luma[idx]
                    val dx = kotlin.math.abs(luma[idx + 1] - c) + kotlin.math.abs(luma[idx - 1] - c)
                    val dy = kotlin.math.abs(luma[idx + w] - c) + kotlin.math.abs(luma[idx - w] - c)
                    gradSum += (dx + dy) * 0.5f
                    gradCount += 1
                }
            }
            val sharpness = if (gradCount > 0) (gradSum / gradCount).toFloat() else 0f
            classifyCaptureQuality(meanLuma = meanLuma, sharpnessScore = sharpness)
        } finally {
            bitmap.recycle()
        }
    }

    private fun contrastMatrix(contrast: Float, saturation: Float): ColorMatrix = ColorMatrix().apply {
        setSaturation(saturation)
        val offset = (1f - contrast) * 128f
        postConcat(ColorMatrix(floatArrayOf(
            contrast, 0f, 0f, 0f, offset,
            0f, contrast, 0f, 0f, offset,
            0f, 0f, contrast, 0f, offset,
            0f, 0f, 0f, 1f, 0f,
        )))
    }

    private fun applyColorMatrix(src: Bitmap, matrix: ColorMatrix): Bitmap {
        val out = Bitmap.createBitmap(
            src.width,
            src.height,
            Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(out)
        canvas.drawBitmap(src, 0f, 0f, Paint().apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        })
        return out
    }

    private fun applyPixelFilter(
        src: Bitmap,
        transform: (IntArray, Int, Int) -> IntArray,
    ): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val transformed = transform(pixels, w, h)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(transformed, 0, w, 0, 0, w, h)
        return out
    }
}

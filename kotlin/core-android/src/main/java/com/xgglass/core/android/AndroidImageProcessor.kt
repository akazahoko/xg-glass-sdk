package com.xgglass.core.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.xgglass.core.CaptureQuality
import com.xgglass.core.CropUpscaleOptions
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
                var scaled = Bitmap.createScaledBitmap(cropped, outW, outH, true)
                try {
                    if (options.enhanceContrast) {
                        val enhanced = Bitmap.createBitmap(
                            scaled.width,
                            scaled.height,
                            scaled.config ?: Bitmap.Config.ARGB_8888,
                        )
                        val canvas = Canvas(enhanced)
                        val matrix = ColorMatrix().apply {
                            setSaturation(1.05f)
                            val contrast = 1.25f
                            val offset = (1f - contrast) * 128f
                            postConcat(ColorMatrix(floatArrayOf(
                                contrast, 0f, 0f, 0f, offset,
                                0f, contrast, 0f, 0f, offset,
                                0f, 0f, contrast, 0f, offset,
                                0f, 0f, 0f, 1f, 0f,
                            )))
                        }
                        canvas.drawBitmap(scaled, 0f, 0f, Paint().apply {
                            colorFilter = ColorMatrixColorFilter(matrix)
                        })
                        scaled.recycle()
                        scaled = enhanced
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
                    scaled.recycle()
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
}

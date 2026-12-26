package com.xgglass.core.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.xgglass.core.CropUpscaleOptions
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
}

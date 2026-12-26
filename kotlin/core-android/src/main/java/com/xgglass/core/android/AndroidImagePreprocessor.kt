package com.xgglass.core.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.xgglass.core.ImagePreprocessOptions
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AndroidImagePreprocessor {
    suspend fun compressJpeg(
        bytes: ByteArray,
        options: ImagePreprocessOptions = ImagePreprocessOptions(),
    ): ByteArray = withContext(Dispatchers.Default) {
        if (bytes.isEmpty()) return@withContext bytes
        if (options.skipIfUnderBytes > 0 && bytes.size <= options.skipIfUnderBytes) return@withContext bytes
        val original = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext bytes
        try {
            val scale = if (original.width > options.maxWidth) {
                options.maxWidth.toFloat() / original.width.toFloat()
            } else 1f
            val output = if (scale >= 1f) {
                original
            } else {
                Bitmap.createScaledBitmap(
                    original,
                    options.maxWidth.coerceAtLeast(1),
                    (original.height * scale).toInt().coerceAtLeast(1),
                    true,
                )
            }
            try {
                ByteArrayOutputStream().use {
                    output.compress(Bitmap.CompressFormat.JPEG, options.quality.coerceIn(1, 100), it)
                    it.toByteArray()
                }
            } finally {
                if (output !== original) output.recycle()
            }
        } finally {
            original.recycle()
        }
    }

    suspend fun decodeScaledBitmap(
        bytes: ByteArray,
        maxWidth: Int,
    ): Bitmap? = withContext(Dispatchers.Default) {
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
        if (bitmap.width <= maxWidth) bitmap
        else {
            val scaled = Bitmap.createScaledBitmap(
                bitmap,
                maxWidth,
                (bitmap.height * maxWidth.toFloat() / bitmap.width).toInt().coerceAtLeast(1),
                true,
            )
            bitmap.recycle()
            scaled
        }
    }
}

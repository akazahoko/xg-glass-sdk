package com.xgglass.core.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.os.Build
import com.xgglass.core.CaptureQuality
import com.xgglass.core.ColorIdentifierMath
import com.xgglass.core.ColorResult
import com.xgglass.core.CropUpscaleOptions
import com.xgglass.core.ImageFilterMath
import com.xgglass.core.LowVisionFilter
import com.xgglass.core.classifyCaptureQuality
import java.io.ByteArrayInputStream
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
            val rotationDeg = readExifRotationDegrees(jpegBytes)
            val upright = rotateUpright(original, rotationDeg)
            try {
                val box = options.box
                val cropW: Int
                val cropH: Int
                val startX: Int
                val startY: Int
                if (box != null) {
                    startX = (box.left * upright.width).toInt().coerceIn(0, upright.width - 1)
                    startY = (box.top * upright.height).toInt().coerceIn(0, upright.height - 1)
                    cropW = ((box.right - box.left) * upright.width).toInt()
                        .coerceIn(1, upright.width - startX)
                    cropH = ((box.bottom - box.top) * upright.height).toInt()
                        .coerceIn(1, upright.height - startY)
                } else {
                    val fraction = options.fallbackCenterFraction.coerceIn(0.05f, 1f)
                    cropW = (upright.width * fraction).toInt().coerceIn(1, upright.width)
                    cropH = (upright.height * fraction).toInt().coerceIn(1, upright.height)
                    startX = ((upright.width - cropW) / 2).coerceAtLeast(0)
                    startY = ((upright.height - cropH) / 2).coerceAtLeast(0)
                }

                val cropped = Bitmap.createBitmap(upright, startX, startY, cropW, cropH)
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
                            if (mid !== cropped && mid !== upright && mid !== original) mid.recycle()
                        }
                    } else {
                        Bitmap.createScaledBitmap(cropped, outW, outH, true)
                    }
                    try {
                        fun swap(next: Bitmap) {
                            if (next !== scaled) {
                                if (scaled !== cropped && scaled !== upright && scaled !== original) scaled.recycle()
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
                        if (scaled !== cropped && scaled !== upright && scaled !== original) scaled.recycle()
                    }
                } finally {
                    if (cropped !== upright && cropped !== original) cropped.recycle()
                }
            } finally {
                if (upright !== original) upright.recycle()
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
        while (bounds.outWidth / (sample * 2) >= 256 && bounds.outHeight / (sample * 2) >= 256) {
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
            var sumSqDev = 0.0
            for (y in luma) {
                val d = y - meanLuma
                sumSqDev += d * d
            }
            val lumaStdDev = kotlin.math.sqrt(sumSqDev / luma.size).toFloat()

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
            classifyCaptureQuality(
                meanLuma = meanLuma,
                sharpnessScore = sharpness,
                lumaStdDev = lumaStdDev,
            )
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Decodes an encoded JPEG/PNG downsampled so neither dimension exceeds [maxDim].
     * Set [mutable] when the caller will draw onto the bitmap (e.g. detections overlay).
     */
    suspend fun decodeSampledBitmap(
        bytes: ByteArray,
        maxDim: Int = 1080,
        mutable: Boolean = false,
    ): Bitmap? = withContext(Dispatchers.Default) {
        if (bytes.isEmpty() || maxDim <= 0) return@withContext null
        // Reuse the shared obstacle-frame decode if this exact frame is already cached.
        AndroidFrameDecodeCache.copyIfPresent(bytes, maxDim, mutable)?.let { return@withContext it }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
        var sample = 1
        while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
            sample *= 2
        }
        BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inMutable = mutable
            },
        )
    }

    suspend fun identifyCenterColor(jpegBytes: ByteArray): ColorResult? = withContext(Dispatchers.Default) {
        if (jpegBytes.isEmpty()) return@withContext null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
        var sample = 1
        while (bounds.outWidth / sample > 128 || bounds.outHeight / sample > 128) {
            sample *= 2
        }
        val decoded = BitmapFactory.decodeByteArray(
            jpegBytes,
            0,
            jpegBytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return@withContext null
        try {
            val rotationDeg = readExifRotationDegrees(jpegBytes)
            val upright = rotateUpright(decoded, rotationDeg)
            try {
                val w = upright.width
                val h = upright.height
                if (w <= 0 || h <= 0) return@withContext null
                val pixels = IntArray(w * h)
                upright.getPixels(pixels, 0, w, 0, 0, w, h)
                ColorIdentifierMath.identifyFromArgbPixels(pixels, w, h)
            } finally {
                if (upright !== decoded) upright.recycle()
            }
        } finally {
            decoded.recycle()
        }
    }

    suspend fun cropCenterForItem(jpegBytes: ByteArray): ByteArray = withContext(Dispatchers.Default) {
        if (jpegBytes.isEmpty()) return@withContext jpegBytes
        val original = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
            ?: return@withContext jpegBytes
        try {
            val rotationDeg = readExifRotationDegrees(jpegBytes)
            val upright = rotateUpright(original, rotationDeg)
            try {
                val cropW = (upright.width * 0.55f).toInt().coerceIn(1, upright.width)
                val cropH = (upright.height * 0.55f).toInt().coerceIn(1, upright.height)
                val startX = ((upright.width - cropW) / 2).coerceAtLeast(0)
                val startY = ((upright.height - cropH) / 2).coerceAtLeast(0)
                val cropped = Bitmap.createBitmap(upright, startX, startY, cropW, cropH)
                try {
                    val maxDim = maxOf(cropped.width, cropped.height)
                    val scaled = if (maxDim > 800) {
                        val scale = 800f / maxDim.toFloat()
                        val targetW = (cropped.width * scale).toInt().coerceIn(1, 800)
                        val targetH = (cropped.height * scale).toInt().coerceIn(1, 800)
                        Bitmap.createScaledBitmap(cropped, targetW, targetH, true)
                    } else {
                        cropped
                    }
                    try {
                        val encoded = ByteArrayOutputStream().use { out ->
                            scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
                            out.toByteArray()
                        }
                        if (encoded.isNotEmpty()) encoded else jpegBytes
                    } finally {
                        if (scaled !== cropped && scaled !== upright && scaled !== original) {
                            scaled.recycle()
                        }
                    }
                } finally {
                    if (cropped !== upright && cropped !== original) cropped.recycle()
                }
            } finally {
                if (upright !== original) upright.recycle()
            }
        } finally {
            original.recycle()
        }
    }

    private fun rotateUpright(source: Bitmap, rotationDeg: Int): Bitmap =
        if (rotationDeg != 0) {
            val matrix = Matrix().apply { postRotate(rotationDeg.toFloat()) }
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        } else {
            source
        }

    internal fun readExifRotationDegrees(jpegBytes: ByteArray): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return 0
        if (!hasExifApp1(jpegBytes)) return 0
        return runCatching {
            val exif = ExifInterface(ByteArrayInputStream(jpegBytes))
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        }.getOrDefault(0)
    }

    internal fun hasExifApp1(jpegBytes: ByteArray): Boolean {
        if (jpegBytes.size < 4 || (jpegBytes[0].toInt() and 0xFF) != 0xFF || (jpegBytes[1].toInt() and 0xFF) != 0xD8) {
            return false
        }
        val limit = jpegBytes.size - 1
        var i = 2
        while (i < limit) {
            if ((jpegBytes[i].toInt() and 0xFF) != 0xFF) break
            val marker = jpegBytes[i + 1].toInt() and 0xFF
            if (marker == 0xFF) {
                i += 1
                continue
            }
            if (marker == 0xE1) return true
            if (marker == 0xDA || marker == 0xD9) return false
            if (marker == 0x01 || marker in 0xD0..0xD7) {
                i += 2
                continue
            }
            if (i + 3 >= jpegBytes.size) return false
            val segLen = ((jpegBytes[i + 2].toInt() and 0xFF) shl 8) or (jpegBytes[i + 3].toInt() and 0xFF)
            if (segLen < 2) return false
            i += 2 + segLen
        }
        return false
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

package com.xgglass.core.android

import android.content.Context
import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.DetectedObject
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.ObjectDetector
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import com.xgglass.core.BoundingBoxNorm
import com.xgglass.core.DetectedItem
import com.xgglass.core.DetectionFrameResult
import com.xgglass.core.DetectionOptions
import com.xgglass.core.DetectorBackend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object AndroidObjectDetector {
    @Volatile
    private var detector: ObjectDetector? = null

    fun init(@Suppress("UNUSED_PARAMETER") context: Context) {
        // Retained for API symmetry and application-level lifecycle initialization.
    }

    private fun getOrCreateDetector(): ObjectDetector {
        detector?.let { return it }
        return synchronized(this) {
            detector?.let { it } ?: run {
                val options = ObjectDetectorOptions.Builder()
                    .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
                    .enableMultipleObjects()
                    .enableClassification()
                    .build()
                ObjectDetection.getClient(options).also { detector = it }
            }
        }
    }

    suspend fun detect(
        jpegBytes: ByteArray,
        options: DetectionOptions = DetectionOptions(),
    ): Result<DetectionFrameResult> {
        if (jpegBytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty frame bytes"))
        }
        if (options.backend != DetectorBackend.MLKIT_DEFAULT) {
            return Result.failure(IllegalArgumentException("Unsupported detector backend: ${options.backend}"))
        }
        val startMs = System.currentTimeMillis()
        val bitmap = withContext(Dispatchers.Default) {
            BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
        } ?: return Result.failure(IllegalStateException("Failed to decode frame JPEG"))
        return try {
            val width = bitmap.width.coerceAtLeast(1)
            val height = bitmap.height.coerceAtLeast(1)
            val objects = suspendCancellableCoroutine<List<DetectedObject>> { cont ->
                getOrCreateDetector().process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                    .addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
            }
            val items = objects.mapNotNull { obj ->
                val box = obj.boundingBox
                val left = box.left.coerceIn(0, width)
                val top = box.top.coerceIn(0, height)
                val right = box.right.coerceIn(0, width)
                val bottom = box.bottom.coerceIn(0, height)
                val area = ((right - left) * (bottom - top)).toFloat() /
                    (width * height).toFloat().coerceAtLeast(1f)
                val heightRatio = (bottom - top).toFloat() / height
                if (area < options.minAreaRatio && heightRatio < options.minHeightRatio) return@mapNotNull null
                val label = obj.labels.maxByOrNull { it.confidence }?.text.orEmpty()
                    .ifBlank { "Object" }
                val confidence = obj.labels.maxByOrNull { it.confidence }?.confidence ?: 0f
                DetectedItem(
                    label = label,
                    confidence = confidence,
                    box = BoundingBoxNorm(
                        left = left.toFloat() / width,
                        top = top.toFloat() / height,
                        right = right.toFloat() / width,
                        bottom = bottom.toFloat() / height,
                    ),
                    trackingId = obj.trackingId,
                )
            }.take(options.maxResults)
            Result.success(
                DetectionFrameResult(
                    items = items,
                    latencyMs = System.currentTimeMillis() - startMs,
                    backend = DetectorBackend.MLKIT_DEFAULT,
                ),
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            bitmap.recycle()
        }
    }

    fun close() {
        synchronized(this) {
            runCatching { detector?.close() }
            detector = null
        }
    }
}

package com.xgglass.core.android

import android.content.Context
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.os.Build
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.DetectedObject
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.ObjectDetector
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import com.xgglass.core.BoundingBoxNorm
import com.xgglass.core.DetectionModel
import com.xgglass.core.DetectionOptions
import com.xgglass.core.DetectionResult
import com.xgglass.core.DetectedItem
import java.io.ByteArrayInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object AndroidObjectDetector {
    @Volatile
    private var detector: ObjectDetector? = null

    fun init(context: Context) {
        AndroidYoloDetector.init(context)
        AndroidLiteObjectDetector.init(context)
        AndroidDepthEstimator.init(context)
        AndroidHandPointerDetector.init(context)
    }

    private fun getOrCreateDetector(): ObjectDetector {
        detector?.let { return it }
        return synchronized(this) {
            detector?.let { it } ?: run {
                val options = ObjectDetectorOptions.Builder()
                    .setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE)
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
    ): Result<DetectionResult> {
        if (jpegBytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty frame bytes"))
        }
        val startMs = System.currentTimeMillis()
        val bitmap = withContext(Dispatchers.Default) {
            BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
        } ?: return Result.failure(IllegalStateException("Failed to decode frame JPEG"))
        val rotationDegrees = readExifRotationDegrees(jpegBytes)
        return try {
            val swapDims = rotationDegrees == 90 || rotationDegrees == 270
            val width = (if (swapDims) bitmap.height else bitmap.width).coerceAtLeast(1)
            val height = (if (swapDims) bitmap.width else bitmap.height).coerceAtLeast(1)
            val objects = suspendCancellableCoroutine<List<DetectedObject>> { cont ->
                getOrCreateDetector().process(InputImage.fromBitmap(bitmap, rotationDegrees))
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
            val latencyMs = System.currentTimeMillis() - startMs
            Result.success(
                DetectionResult(
                    items = items,
                    usedModel = DetectionModel.MLKIT,
                    latencyMs = latencyMs,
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

    private fun readExifRotationDegrees(jpegBytes: ByteArray): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return 0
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

    fun close() {
        synchronized(this) {
            runCatching { detector?.close() }
            detector = null
        }
        AndroidYoloDetector.close()
        AndroidLiteObjectDetector.close()
        AndroidDepthEstimator.close()
        AndroidHandPointerDetector.close()
    }
}

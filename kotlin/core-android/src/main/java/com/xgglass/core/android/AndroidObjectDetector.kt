package com.xgglass.core.android

import android.content.Context
import android.graphics.BitmapFactory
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
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object AndroidObjectDetector {
    private val stateLock = Any()

    @Volatile
    private var detector: ObjectDetector? = null
    private var inFlightCount: Int = 0
    private var closePending: Boolean = false

    fun init(context: Context) {
        AndroidYoloDetector.init(context)
        AndroidLiteObjectDetector.init(context)
        AndroidDepthEstimator.init(context)
        AndroidHandPointerDetector.init(context)
        AndroidCameraGeometry.init(context)
    }

    private fun acquireDetector(): ObjectDetector = synchronized(stateLock) {
        closePending = false
        inFlightCount += 1
        detector ?: run {
            val options = ObjectDetectorOptions.Builder()
                .setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE)
                .enableMultipleObjects()
                .enableClassification()
                .build()
            ObjectDetection.getClient(options).also { detector = it }
        }
    }

    private fun releaseDetector() {
        val toClose = synchronized(stateLock) {
            inFlightCount = (inFlightCount - 1).coerceAtLeast(0)
            if (closePending && inFlightCount == 0) {
                closePending = false
                detector.also { detector = null }
            } else {
                null
            }
        }
        if (toClose != null) {
            runCatching { toClose.close() }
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
        val rotationDegrees = AndroidImageProcessor.readExifRotationDegrees(jpegBytes)
        val released = AtomicBoolean(false)
        fun releaseResources() {
            if (released.compareAndSet(false, true)) {
                bitmap.recycle()
                releaseDetector()
            }
        }
        return try {
            val swapDims = rotationDegrees == 90 || rotationDegrees == 270
            val width = (if (swapDims) bitmap.height else bitmap.width).coerceAtLeast(1)
            val height = (if (swapDims) bitmap.width else bitmap.height).coerceAtLeast(1)
            val objects = suspendCancellableCoroutine<List<DetectedObject>> { cont ->
                var acquired = false
                try {
                    val activeDetector = acquireDetector()
                    acquired = true
                    activeDetector.process(InputImage.fromBitmap(bitmap, rotationDegrees))
                        .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                        .addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
                        .addOnCompleteListener { releaseResources() }
                } catch (e: Throwable) {
                    if (acquired) {
                        releaseResources()
                    } else if (released.compareAndSet(false, true)) {
                        bitmap.recycle()
                    }
                    if (cont.isActive) cont.resumeWithException(e)
                }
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
        }
    }

    fun close() {
        val toClose = synchronized(stateLock) {
            if (inFlightCount > 0) {
                closePending = true
                null
            } else {
                closePending = false
                detector.also { detector = null }
            }
        }
        if (toClose != null) {
            runCatching { toClose.close() }
        }
        AndroidYoloDetector.close()
        AndroidLiteObjectDetector.close()
        AndroidDepthEstimator.close()
        AndroidHandPointerDetector.close()
    }
}

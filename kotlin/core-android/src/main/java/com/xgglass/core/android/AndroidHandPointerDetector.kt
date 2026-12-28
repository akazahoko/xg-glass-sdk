package com.xgglass.core.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.xgglass.core.HandPointerMath
import com.xgglass.core.HandPointerResult
import com.xgglass.core.NormalizedPoint
import java.io.ByteArrayInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * On-device egocentric finger-pointing detector powered by MediaPipe **Hand Landmarker**.
 *
 * Gracefully returns `null` when [DEFAULT_MODEL_ASSET] is not bundled in the host app.
 */
object AndroidHandPointerDetector {
    const val DEFAULT_MODEL_ASSET = "models/hand_landmarker.task"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var landmarker: HandLandmarker? = null
    private val inferenceMutex = Mutex()
    private val availabilityCache = mutableMapOf<String, Boolean>()

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun isModelAvailable(assetPath: String = DEFAULT_MODEL_ASSET): Boolean {
        val ctx = appContext ?: return false
        synchronized(availabilityCache) {
            availabilityCache[assetPath]?.let { return it }
            val exists = runCatching {
                ctx.assets.open(assetPath).use { true }
            }.getOrDefault(false)
            availabilityCache[assetPath] = exists
            return exists
        }
    }

    private fun getOrCreateLandmarker(assetPath: String): HandLandmarker {
        landmarker?.let { return it }
        val ctx = appContext ?: throw IllegalStateException("AndroidHandPointerDetector not initialized")
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath(assetPath)
            .build()
        val options = HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.IMAGE)
            .setNumHands(1)
            .setMinHandDetectionConfidence(0.45f)
            .setMinHandPresenceConfidence(0.45f)
            .build()
        return HandLandmarker.createFromOptions(ctx, options).also { landmarker = it }
    }

    suspend fun detectPointer(
        jpegBytes: ByteArray,
        assetPath: String = DEFAULT_MODEL_ASSET,
    ): Result<HandPointerResult?> = withContext(Dispatchers.Default) {
        if (jpegBytes.isEmpty()) return@withContext Result.success(null)
        if (!isModelAvailable(assetPath)) return@withContext Result.success(null)

        var decoded: Bitmap? = null
        var upright: Bitmap? = null
        var mpImage: MPImage? = null
        try {
            decoded = decodeSampledBitmap(jpegBytes, maxDim = 640)
                ?: return@withContext Result.success(null)
            val rotDeg = readExifRotationDegrees(jpegBytes)
            upright = if (rotDeg != 0) {
                val matrix = Matrix().apply { postRotate(rotDeg.toFloat()) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            } else {
                decoded
            }

            val result = inferenceMutex.withLock {
                val lm = getOrCreateLandmarker(assetPath)
                mpImage = BitmapImageBuilder(upright).build()
                lm.detect(mpImage)
            }

            val firstHand = result.landmarks().firstOrNull() ?: return@withContext Result.success(null)
            val points = firstHand.map { NormalizedPoint(x = it.x(), y = it.y()) }
            val handednessScore = result.handednesses().firstOrNull()?.firstOrNull()?.score() ?: 0.85f
            val pointer = HandPointerMath.analyzeLandmarks(
                landmarks = points,
                handednessScore = handednessScore,
                timestampMs = System.currentTimeMillis(),
            )
            Result.success(pointer)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { mpImage?.close() }
            if (upright != null && upright !== decoded) upright.recycle()
            decoded?.recycle()
        }
    }

    private fun decodeSampledBitmap(jpegBytes: ByteArray, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxDim && bounds.outHeight / (sample * 2) >= maxDim) {
            sample *= 2
        }
        return BitmapFactory.decodeByteArray(
            jpegBytes,
            0,
            jpegBytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )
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
            runCatching { landmarker?.close() }
            landmarker = null
        }
    }
}

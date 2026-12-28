package com.xgglass.core.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.xgglass.core.HandPointerMath
import com.xgglass.core.HandPointerResult
import com.xgglass.core.NormalizedPoint
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
    @Volatile
    private var nativeLibraryUnavailable: Boolean = false
    private val lock = ReentrantLock()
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

    private fun getOrCreateLandmarker(assetPath: String): HandLandmarker? {
        if (nativeLibraryUnavailable) return null
        landmarker?.let { return it }
        val ctx = appContext ?: throw IllegalStateException("AndroidHandPointerDetector not initialized")
        return try {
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
            HandLandmarker.createFromOptions(ctx, options).also { landmarker = it }
        } catch (_: LinkageError) {
            nativeLibraryUnavailable = true
            null
        }
    }

    suspend fun detectPointer(
        jpegBytes: ByteArray,
        assetPath: String = DEFAULT_MODEL_ASSET,
    ): Result<HandPointerResult?> = withContext(Dispatchers.Default) {
        if (jpegBytes.isEmpty() || nativeLibraryUnavailable) return@withContext Result.success(null)
        if (!isModelAvailable(assetPath)) return@withContext Result.success(null)

        var decoded: Bitmap? = null
        var upright: Bitmap? = null
        var mpImage: MPImage? = null
        try {
            decoded = decodeSampledBitmap(jpegBytes, maxDim = 640)
                ?: return@withContext Result.success(null)
            val rotDeg = AndroidImageProcessor.readExifRotationDegrees(jpegBytes)
            upright = if (rotDeg != 0) {
                val matrix = Matrix().apply { postRotate(rotDeg.toFloat()) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            } else {
                decoded
            }

            val result = lock.withLock {
                val lm = getOrCreateLandmarker(assetPath) ?: return@withLock null
                mpImage = BitmapImageBuilder(upright).build()
                lm.detect(mpImage)
            } ?: return@withContext Result.success(null)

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
        } catch (_: LinkageError) {
            nativeLibraryUnavailable = true
            Result.success(null)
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

    fun close() {
        lock.withLock {
            runCatching { landmarker?.close() }
            landmarker = null
        }
    }
}

package com.xgglass.core.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.ExifInterface
import android.os.Build
import com.xgglass.core.DepthAnalyzer
import com.xgglass.core.DepthEstimate
import java.io.ByteArrayInputStream
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter

/**
 * On-device monocular depth estimator powered by **MiDaS-small** TFLite.
 *
 * Detects close flat surfaces (blank walls, closed doors, pillars, large tabletops) that
 * class-based object detectors miss. Gracefully reports unavailability via [isModelAvailable]
 * when the host app does not bundle [DEFAULT_MODEL_ASSET].
 */
object AndroidDepthEstimator {
    const val DEFAULT_MODEL_ASSET = "models/midas_small_256_fp16.tflite"

    private val IMAGENET_MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
    private val IMAGENET_STD = floatArrayOf(0.229f, 0.224f, 0.225f)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var interpreter: Interpreter? = null
    private val inferenceMutex = Mutex()
    private val availabilityCache = mutableMapOf<String, Boolean>()

    // Reusable buffers guarded by inferenceMutex
    private var inputBuffer: ByteBuffer? = null
    private var outputBuffer: ByteBuffer? = null
    private var pixelBuffer: IntArray? = null
    private var depthArray: FloatArray? = null
    private var scaledBitmap: Bitmap? = null
    private var scaledCanvas: Canvas? = null
    private val scaledPaint = Paint(Paint.FILTER_BITMAP_FLAG)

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

    private fun getOrCreateInterpreter(assetPath: String = DEFAULT_MODEL_ASSET): Interpreter {
        interpreter?.let { return it }
        val ctx = appContext ?: throw IllegalStateException("AndroidDepthEstimator not initialized")
        val modelBuffer = loadModelBuffer(ctx, assetPath)
        val options = Interpreter.Options().apply {
            setNumThreads(2)
            setUseXNNPACK(true)
        }
        return Interpreter(modelBuffer, options).also { interpreter = it }
    }

    private fun loadModelBuffer(ctx: Context, assetPath: String): ByteBuffer {
        return try {
            ctx.assets.openFd(assetPath).use { afd ->
                FileInputStream(afd.fileDescriptor).use { fis ->
                    fis.channel.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.declaredLength)
                }
            }
        } catch (_: Exception) {
            val bytes = ctx.assets.open(assetPath).use { it.readBytes() }
            ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply {
                put(bytes)
                rewind()
            }
        }
    }

    suspend fun estimate(
        jpegBytes: ByteArray,
        sensitivity: Float = 1.0f,
        assetPath: String = DEFAULT_MODEL_ASSET,
    ): Result<DepthEstimate> = withContext(Dispatchers.Default) {
        if (jpegBytes.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Empty frame bytes"))
        }
        if (!isModelAvailable(assetPath)) {
            return@withContext Result.failure(IllegalStateException("Depth model asset not found: $assetPath"))
        }
        val startMs = System.currentTimeMillis()
        var decoded: Bitmap? = null
        var upright: Bitmap? = null
        try {
            decoded = decodeSampledBitmap(jpegBytes, maxDim = 256)
                ?: return@withContext Result.failure(IllegalStateException("Failed to decode frame JPEG"))

            val rotationDeg = readExifRotationDegrees(jpegBytes)
            upright = if (rotationDeg != 0) {
                val matrix = Matrix().apply { postRotate(rotationDeg.toFloat()) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            } else {
                decoded
            }

            val (depthMap, outW, outH) = inferenceMutex.withLock {
                val interp = getOrCreateInterpreter(assetPath)
                val inShape = interp.getInputTensor(0).shape()
                // Support both NHWC [1, H, W, 3] and NCHW [1, 3, H, W]
                val isNchw = inShape.size == 4 && inShape[1] == 3
                val inputH = if (isNchw) inShape[2] else inShape.getOrElse(1) { 256 }
                val inputW = if (isNchw) inShape[3] else inShape.getOrElse(2) { 256 }

                val resized = scaledBitmap?.takeIf { it.width == inputW && it.height == inputH && !it.isRecycled }
                    ?: run {
                        runCatching { scaledBitmap?.recycle() }
                        Bitmap.createBitmap(inputW, inputH, Bitmap.Config.ARGB_8888).also {
                            scaledBitmap = it
                            scaledCanvas = Canvas(it)
                        }
                    }
                val canvas = scaledCanvas ?: Canvas(resized).also { scaledCanvas = it }
                canvas.drawBitmap(upright, null, RectF(0f, 0f, inputW.toFloat(), inputH.toFloat()), scaledPaint)

                val neededPixels = inputW * inputH
                val pixels = pixelBuffer?.takeIf { it.size == neededPixels }
                    ?: IntArray(neededPixels).also { pixelBuffer = it }
                resized.getPixels(pixels, 0, inputW, 0, 0, inputW, inputH)

                val neededInBytes = neededPixels * 3 * 4
                val inBuf = inputBuffer?.takeIf { it.capacity() == neededInBytes }
                    ?: ByteBuffer.allocateDirect(neededInBytes).order(ByteOrder.nativeOrder()).also { inputBuffer = it }
                inBuf.rewind()

                if (isNchw) {
                    for (c in 0 until 3) {
                        val shift = when (c) { 0 -> 16; 1 -> 8; else -> 0 }
                        val mean = IMAGENET_MEAN[c]
                        val std = IMAGENET_STD[c]
                        for (p in pixels) {
                            val v = ((p shr shift) and 0xFF) / 255f
                            inBuf.putFloat((v - mean) / std)
                        }
                    }
                } else {
                    for (p in pixels) {
                        val r = ((p shr 16) and 0xFF) / 255f
                        val g = ((p shr 8) and 0xFF) / 255f
                        val b = (p and 0xFF) / 255f
                        inBuf.putFloat((r - IMAGENET_MEAN[0]) / IMAGENET_STD[0])
                        inBuf.putFloat((g - IMAGENET_MEAN[1]) / IMAGENET_STD[1])
                        inBuf.putFloat((b - IMAGENET_MEAN[2]) / IMAGENET_STD[2])
                    }
                }
                inBuf.rewind()

                val outTensor = interp.getOutputTensor(0)
                val outShape = outTensor.shape()
                // Support [1, H, W], [1, H, W, 1], and [1, 1, H, W]
                val (height, width) = when {
                    outShape.size == 4 && outShape[1] == 1 -> outShape[2] to outShape[3]
                    outShape.size == 4 && outShape[3] == 1 -> outShape[1] to outShape[2]
                    outShape.size == 3 -> outShape[1] to outShape[2]
                    outShape.size == 2 -> outShape[0] to outShape[1]
                    else -> inputH to inputW
                }
                val numElements = height * width
                val neededOutBytes = numElements * 4
                val outBuf = outputBuffer?.takeIf { it.capacity() == neededOutBytes }
                    ?: ByteBuffer.allocateDirect(neededOutBytes).order(ByteOrder.nativeOrder()).also { outputBuffer = it }
                outBuf.rewind()

                interp.run(inBuf, outBuf)
                outBuf.rewind()

                val floats = depthArray?.takeIf { it.size == numElements }
                    ?: FloatArray(numElements).also { depthArray = it }
                outBuf.asFloatBuffer().get(floats)
                Triple(floats.copyOf(), width, height)
            }

            val latencyMs = System.currentTimeMillis() - startMs
            Result.success(DepthAnalyzer.analyzeInverseDepth(depthMap, outW, outH, latencyMs, sensitivity))
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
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

    private fun hasExifApp1(jpegBytes: ByteArray): Boolean {
        if (jpegBytes.size < 4 || (jpegBytes[0].toInt() and 0xFF) != 0xFF || (jpegBytes[1].toInt() and 0xFF) != 0xD8) {
            return false
        }
        val limit = minOf(jpegBytes.size - 1, 128)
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
            if (i + 3 >= jpegBytes.size) return false
            val segLen = ((jpegBytes[i + 2].toInt() and 0xFF) shl 8) or (jpegBytes[i + 3].toInt() and 0xFF)
            if (segLen < 2) return false
            i += 2 + segLen
        }
        return false
    }

    private fun readExifRotationDegrees(jpegBytes: ByteArray): Int {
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

    fun close() {
        synchronized(this) {
            runCatching { interpreter?.close() }
            interpreter = null
            inputBuffer = null
            outputBuffer = null
            pixelBuffer = null
            depthArray = null
            runCatching { scaledBitmap?.recycle() }
            scaledBitmap = null
            scaledCanvas = null
        }
    }
}

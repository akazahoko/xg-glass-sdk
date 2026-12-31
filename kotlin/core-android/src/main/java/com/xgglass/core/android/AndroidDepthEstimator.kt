package com.xgglass.core.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import com.xgglass.core.DepthAnalyzer
import com.xgglass.core.DepthEstimate
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
    private val lock = ReentrantLock()
    private val availabilityCache = mutableMapOf<String, Boolean>()

    // Reusable buffers guarded by lock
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

            val rotationDeg = AndroidImageProcessor.readExifRotationDegrees(jpegBytes)
            upright = if (rotationDeg != 0) {
                val matrix = Matrix().apply { postRotate(rotationDeg.toFloat()) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            } else {
                decoded
            }

            val (depthMap, outW, outH) = lock.withLock {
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
            val geometry = AndroidCameraGeometry.current(upright.width, upright.height)
            Result.success(
                DepthAnalyzer.analyzeInverseDepth(
                    depthMap = depthMap,
                    width = outW,
                    height = outH,
                    latencyMs = latencyMs,
                    sensitivity = sensitivity,
                    geometry = geometry,
                    calibrator = AndroidCameraGeometry.calibrator,
                ),
            )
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

    fun close() {
        lock.withLock {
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

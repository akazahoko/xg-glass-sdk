package com.xgglass.core.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.ExifInterface
import android.os.Build
import com.xgglass.core.DetectionModel
import com.xgglass.core.DetectionOptions
import com.xgglass.core.DetectionResult
import com.xgglass.core.YoloPostProcessor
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
 * On-device YOLOv8n TFLite object detector (80 COCO classes: person, dining table, chair,
 * couch, backpack, bicycle, car, bus, etc.).
 *
 * Expects a model asset at [DEFAULT_MODEL_ASSET] (packaged uncompressed via
 * `androidResources { noCompress += "tflite" }`). Gracefully reports unavailability via
 * [isModelAvailable] when a host app does not bundle the model asset.
 */
object AndroidYoloDetector {
    const val DEFAULT_MODEL_ASSET = "models/yolov8n_float16.tflite"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var interpreter: Interpreter? = null
    private val inferenceMutex = Mutex()
    private val availabilityCache = mutableMapOf<String, Boolean>()

    // Reusable buffers guarded by inferenceMutex
    private var inputBuffer: ByteBuffer? = null
    private var pixelBuffer: IntArray? = null
    private var outputArray: Array<Array<FloatArray>>? = null
    private var flatOutput: FloatArray? = null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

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
        val ctx = appContext ?: throw IllegalStateException("AndroidYoloDetector not initialized")
        val modelBuffer = loadModelBuffer(ctx, assetPath)
        val options = Interpreter.Options().apply {
            setNumThreads(4)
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
            // Fallback if the asset was compressed in the APK.
            val bytes = ctx.assets.open(assetPath).use { it.readBytes() }
            ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply {
                put(bytes)
                rewind()
            }
        }
    }

    suspend fun detect(
        jpegBytes: ByteArray,
        options: DetectionOptions = DetectionOptions(),
        assetPath: String = DEFAULT_MODEL_ASSET,
    ): Result<DetectionResult> = withContext(Dispatchers.Default) {
        if (jpegBytes.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Empty frame bytes"))
        }
        if (!isModelAvailable(assetPath)) {
            return@withContext Result.failure(IllegalStateException("YOLO model asset not found: $assetPath"))
        }
        val startMs = System.currentTimeMillis()
        var decoded: Bitmap? = null
        var upright: Bitmap? = null
        var letterboxed: Bitmap? = null
        try {
            decoded = decodeSampledBitmap(jpegBytes, maxDim = 640)
                ?: return@withContext Result.failure(IllegalStateException("Failed to decode frame JPEG"))

            val rotationDeg = readExifRotationDegrees(jpegBytes)
            upright = if (rotationDeg != 0) {
                val matrix = Matrix().apply { postRotate(rotationDeg.toFloat()) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            } else {
                decoded
            }

            val items = inferenceMutex.withLock {
                val interp = getOrCreateInterpreter(assetPath)
                val inShape = interp.getInputTensor(0).shape() // [1, inputH, inputW, 3]
                val inputH = inShape.getOrElse(1) { 640 }
                val inputW = inShape.getOrElse(2) { 640 }

                val origW = upright.width.coerceAtLeast(1)
                val origH = upright.height.coerceAtLeast(1)
                val scale = minOf(inputW.toFloat() / origW, inputH.toFloat() / origH)
                val scaledW = origW * scale
                val scaledH = origH * scale
                val padX = (inputW - scaledW) * 0.5f
                val padY = (inputH - scaledH) * 0.5f

                val lb = Bitmap.createBitmap(inputW, inputH, Bitmap.Config.ARGB_8888)
                letterboxed = lb
                val canvas = Canvas(lb)
                canvas.drawColor(Color.rgb(114, 114, 114))
                canvas.drawBitmap(upright, null, RectF(padX, padY, padX + scaledW, padY + scaledH), paint)

                val neededPixels = inputW * inputH
                val pixels = pixelBuffer?.takeIf { it.size == neededPixels }
                    ?: IntArray(neededPixels).also { pixelBuffer = it }
                lb.getPixels(pixels, 0, inputW, 0, 0, inputW, inputH)

                val neededBytes = neededPixels * 3 * 4
                val inBuf = inputBuffer?.takeIf { it.capacity() == neededBytes }
                    ?: ByteBuffer.allocateDirect(neededBytes).order(ByteOrder.nativeOrder()).also { inputBuffer = it }
                inBuf.rewind()
                for (p in pixels) {
                    inBuf.putFloat(((p shr 16) and 0xFF) / 255f)
                    inBuf.putFloat(((p shr 8) and 0xFF) / 255f)
                    inBuf.putFloat((p and 0xFF) / 255f)
                }
                inBuf.rewind()

                val outShape = interp.getOutputTensor(0).shape() // [1, dim1, dim2]
                val dim1 = outShape.getOrElse(1) { 84 }
                val dim2 = outShape.getOrElse(2) { 8400 }
                val out = outputArray?.takeIf { it[0].size == dim1 && it[0][0].size == dim2 }
                    ?: Array(1) { Array(dim1) { FloatArray(dim2) } }.also { outputArray = it }

                interp.run(inBuf, out)

                val flatSize = dim1 * dim2
                val flat = flatOutput?.takeIf { it.size == flatSize }
                    ?: FloatArray(flatSize).also { flatOutput = it }
                var offset = 0
                for (r in 0 until dim1) {
                    val row = out[0][r]
                    System.arraycopy(row, 0, flat, offset, dim2)
                    offset += dim2
                }

                YoloPostProcessor.decodeYolov8(
                    output = flat,
                    dim1 = dim1,
                    dim2 = dim2,
                    inputWidth = inputW,
                    inputHeight = inputH,
                    origWidth = origW,
                    origHeight = origH,
                    padX = padX,
                    padY = padY,
                    scale = scale,
                    confidenceThreshold = options.confidenceThreshold,
                    minAreaRatio = options.minAreaRatio,
                    minHeightRatio = options.minHeightRatio,
                    maxResults = options.maxResults,
                )
            }

            val latencyMs = System.currentTimeMillis() - startMs
            Result.success(
                DetectionResult(
                    items = items,
                    usedModel = DetectionModel.YOLO,
                    latencyMs = latencyMs,
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            letterboxed?.recycle()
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
            runCatching { interpreter?.close() }
            interpreter = null
            inputBuffer = null
            pixelBuffer = null
            outputArray = null
            flatOutput = null
        }
    }
}

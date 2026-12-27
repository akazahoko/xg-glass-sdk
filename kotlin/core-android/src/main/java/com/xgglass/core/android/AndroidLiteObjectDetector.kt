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
import com.xgglass.core.DetectionModel
import com.xgglass.core.DetectionOptions
import com.xgglass.core.DetectionResult
import com.xgglass.core.SsdPostProcessor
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
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter

/**
 * Fast, lightweight on-device object detector powered by **EfficientDet-Lite0 INT8** (320×320,
 * 80 COCO classes including `person`, `dining table`, `chair`, `couch`, `backpack`, `bicycle`,
 * `car`). Ideal for budget Android devices such as Galaxy A14.
 */
object AndroidLiteObjectDetector {
    const val DEFAULT_MODEL_ASSET = "models/efficientdet_lite0_int8.tflite"
    const val LITE2_MODEL_ASSET = "models/efficientdet_lite2_int8.tflite"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var interpreter: Interpreter? = null
    @Volatile
    private var loadedAssetPath: String? = null
    private val inferenceMutex = Mutex()
    private val availabilityCache = mutableMapOf<String, Boolean>()

    private var inputBuffer: ByteBuffer? = null
    private var pixelBuffer: IntArray? = null
    private var outBuffers: ArrayList<ByteBuffer>? = null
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

    fun isLite2Available(): Boolean = isModelAvailable(LITE2_MODEL_ASSET)

    private fun getOrCreateInterpreter(assetPath: String = DEFAULT_MODEL_ASSET): Interpreter {
        val existing = interpreter
        if (existing != null && loadedAssetPath == assetPath) return existing
        if (existing != null) {
            runCatching { existing.close() }
            interpreter = null
            loadedAssetPath = null
            inputBuffer = null
            pixelBuffer = null
            outBuffers = null
            runCatching { scaledBitmap?.recycle() }
            scaledBitmap = null
            scaledCanvas = null
        }
        val ctx = appContext ?: throw IllegalStateException("AndroidLiteObjectDetector not initialized")
        val modelBuffer = loadModelBuffer(ctx, assetPath)
        val options = Interpreter.Options().apply {
            setNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
            setUseXNNPACK(true)
        }
        return Interpreter(modelBuffer, options).also {
            it.allocateTensors()
            interpreter = it
            loadedAssetPath = assetPath
        }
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

    suspend fun detectLite2(
        jpegBytes: ByteArray,
        options: DetectionOptions = DetectionOptions(),
    ): Result<DetectionResult> = detectInternal(
        jpegBytes = jpegBytes,
        options = options,
        assetPath = LITE2_MODEL_ASSET,
        usedModel = DetectionModel.BALANCED_LITE2,
    )

    suspend fun detect(
        jpegBytes: ByteArray,
        options: DetectionOptions = DetectionOptions(),
        assetPath: String = DEFAULT_MODEL_ASSET,
    ): Result<DetectionResult> = detectInternal(
        jpegBytes = jpegBytes,
        options = options,
        assetPath = assetPath,
        usedModel = DetectionModel.FAST_LITE,
    )

    private suspend fun detectInternal(
        jpegBytes: ByteArray,
        options: DetectionOptions,
        assetPath: String,
        usedModel: DetectionModel,
    ): Result<DetectionResult> = withContext(Dispatchers.Default) {
        if (jpegBytes.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Empty frame bytes"))
        }
        if (!isModelAvailable(assetPath)) {
            return@withContext Result.failure(IllegalStateException("Lite model asset not found: $assetPath"))
        }
        val startMs = System.currentTimeMillis()
        var decoded: Bitmap? = null
        var upright: Bitmap? = null
        try {
            val targetMaxDim = if (assetPath == LITE2_MODEL_ASSET) 448 else 320
            decoded = decodeSampledBitmap(jpegBytes, maxDim = targetMaxDim)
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
                val inTensor = interp.getInputTensor(0)
                val inShape = inTensor.shape() // [1, 320, 320, 3]
                val inputH = inShape.getOrElse(1) { 320 }
                val inputW = inShape.getOrElse(2) { 320 }
                val isUint8 = inTensor.dataType() == DataType.UINT8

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

                val neededBytes = neededPixels * 3 * (if (isUint8) 1 else 4)
                val inBuf = inputBuffer?.takeIf { it.capacity() == neededBytes }
                    ?: ByteBuffer.allocateDirect(neededBytes).order(ByteOrder.nativeOrder()).also { inputBuffer = it }
                inBuf.rewind()
                if (isUint8) {
                    for (p in pixels) {
                        inBuf.put(((p shr 16) and 0xFF).toByte())
                        inBuf.put(((p shr 8) and 0xFF).toByte())
                        inBuf.put((p and 0xFF).toByte())
                    }
                } else {
                    for (p in pixels) {
                        inBuf.putFloat(((p shr 16) and 0xFF) / 255f)
                        inBuf.putFloat(((p shr 8) and 0xFF) / 255f)
                        inBuf.putFloat((p and 0xFF) / 255f)
                    }
                }
                inBuf.rewind()

                val outCount = interp.outputTensorCount
                val existingOutBuffers = outBuffers
                val buffers = if (existingOutBuffers != null && existingOutBuffers.size == outCount &&
                    (0 until outCount).all { existingOutBuffers[it].capacity() == interp.getOutputTensor(it).numBytes().coerceAtLeast(4) }
                ) {
                    existingOutBuffers
                } else {
                    ArrayList<ByteBuffer>(outCount).apply {
                        for (i in 0 until outCount) {
                            val numBytes = interp.getOutputTensor(i).numBytes().coerceAtLeast(4)
                            add(ByteBuffer.allocateDirect(numBytes).order(ByteOrder.nativeOrder()))
                        }
                    }.also { outBuffers = it }
                }
                val outputMap = HashMap<Int, Any>(outCount)
                for (i in 0 until outCount) {
                    buffers[i].rewind()
                    outputMap[i] = buffers[i]
                }

                interp.runForMultipleInputsOutputs(arrayOf<Any>(inBuf), outputMap)

                var locations: FloatArray? = null
                var count = 0
                val oneD = ArrayList<Pair<String, FloatArray>>()

                for (i in 0 until outCount) {
                    val t = interp.getOutputTensor(i)
                    val shape = t.shape()
                    val buf = buffers[i]
                    buf.rewind()
                    val fb = buf.asFloatBuffer()
                    val arr = FloatArray(fb.remaining())
                    fb.get(arr)

                    val total = shape.fold(1) { acc, d -> acc * d }
                    when {
                        shape.size == 3 && shape[2] == 4 -> locations = arr
                        total == 1 -> count = arr.firstOrNull()?.toInt() ?: 0
                        else -> oneD.add(t.name().lowercase() to arr)
                    }
                }

                var scores: FloatArray? = null
                var classes: FloatArray? = null
                for ((name, arr) in oneD) {
                    when {
                        name.contains("score") -> scores = arr
                        name.contains("class") || name.contains("categor") -> classes = arr
                    }
                }
                if ((scores == null || classes == null) && oneD.size >= 2) {
                    val a = oneD[0].second
                    val b = oneD[1].second
                    val aHasLarge = a.any { it > 1.001f }
                    val bHasLarge = b.any { it > 1.001f }
                    val aHasFrac = a.any { v ->
                        v in 0.001f..0.999f && kotlin.math.abs(v - kotlin.math.round(v)) > 1e-3f
                    }
                    val bHasFrac = b.any { v ->
                        v in 0.001f..0.999f && kotlin.math.abs(v - kotlin.math.round(v)) > 1e-3f
                    }
                    when {
                        aHasLarge && !bHasLarge -> { classes = a; scores = b }
                        bHasLarge && !aHasLarge -> { classes = b; scores = a }
                        aHasFrac && !bHasFrac -> { scores = a; classes = b }
                        bHasFrac && !aHasFrac -> { scores = b; classes = a }
                        else -> {
                            // TF2 Task Library EfficientDet-Lite0 order: :3=locations, :2=classes, :1=scores, :0=count
                            classes = classes ?: a
                            scores = scores ?: b
                        }
                    }
                }

                if (locations == null || scores == null || classes == null) {
                    emptyList()
                } else {
                    val effectiveCount = if (count > 0) count else minOf(scores.size, classes.size, locations.size / 4)
                    SsdPostProcessor.decodeSsd(
                        locations = locations,
                        classes = classes,
                        scores = scores,
                        count = effectiveCount,
                        confidenceThreshold = options.confidenceThreshold,
                        minAreaRatio = options.minAreaRatio,
                        minHeightRatio = options.minHeightRatio,
                        maxResults = options.maxResults,
                    )
                }
            }

            val latencyMs = System.currentTimeMillis() - startMs
            Result.success(
                DetectionResult(
                    items = items,
                    usedModel = usedModel,
                    latencyMs = latencyMs,
                )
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
            loadedAssetPath = null
            inputBuffer = null
            pixelBuffer = null
            outBuffers = null
            runCatching { scaledBitmap?.recycle() }
            scaledBitmap = null
            scaledCanvas = null
        }
    }
}

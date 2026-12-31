package com.xgglass.core.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.xgglass.core.DetectionModel
import com.xgglass.core.DetectionOptions
import com.xgglass.core.DetectionResult
import com.xgglass.core.SsdPostProcessor
import com.xgglass.core.StageTimings
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter

/**
 * Fast, lightweight on-device detector wrapper for:
 * - **EfficientDet-Lite0 INT8** (320×320, 4-output `TFLite_Detection_PostProcess`, 80 COCO classes)
 * - **EfficientDet-Lite2 INT8** (448×448, 4-output, balanced speed & accuracy)
 * - **MediaPipe SSD-MobileNet-V2 FP16** (256×256, 2 raw anchor/score tensors, 80 COCO classes)
 */
object AndroidLiteObjectDetector {
    const val DEFAULT_MODEL_ASSET = "models/efficientdet_lite0_int8.tflite"
    const val LITE2_MODEL_ASSET = "models/efficientdet_lite2_int8.tflite"
    const val SSD_MOBILENET_V2_MODEL_ASSET = "models/ssd_mobilenet_v2_float16.tflite"
    const val SSD_MOBILENET_V2_ANCHORS_ASSET = "models/ssd_mobilenet_v2_anchors.bin"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var interpreter: Interpreter? = null
    @Volatile
    private var loadedAssetPath: String? = null
    private val lock = ReentrantLock()
    private val availabilityCache = mutableMapOf<String, Boolean>()
    @Volatile
    private var cachedSsdAnchors: FloatArray? = null

    private var inputBuffer: ByteBuffer? = null
    private var pixelBuffer: IntArray? = null
    private var outBuffers: ArrayList<ByteBuffer>? = null
    private var outFloatArrays: ArrayList<FloatArray>? = null
    private var outputMap: HashMap<Int, Any>? = null
    private var cachedOutputTensors: List<org.tensorflow.lite.Tensor>? = null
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

    fun isSsdMobilenetV2Available(): Boolean =
        isModelAvailable(SSD_MOBILENET_V2_MODEL_ASSET) && isModelAvailable(SSD_MOBILENET_V2_ANCHORS_ASSET)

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
            outFloatArrays = null
            outputMap = null
            cachedOutputTensors = null
            runCatching { scaledBitmap?.recycle() }
            scaledBitmap = null
            scaledCanvas = null
            runCatching { cachedSsdAnchors = null }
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

    private fun loadSsdAnchors(ctx: Context): FloatArray {
        cachedSsdAnchors?.let { return it }
        val bytes = ctx.assets.open(SSD_MOBILENET_V2_ANCHORS_ASSET).use { it.readBytes() }
        val count = bytes.size / 4
        val floats = FloatArray(count)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(floats)
        cachedSsdAnchors = floats
        return floats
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

    suspend fun detectSsdMobilenetV2(
        jpegBytes: ByteArray,
        options: DetectionOptions = DetectionOptions(),
    ): Result<DetectionResult> {
        if (!isSsdMobilenetV2Available()) {
            return Result.failure(IllegalStateException("SSD MobileNetV2 model or anchors asset not found"))
        }
        return detectInternal(
            jpegBytes = jpegBytes,
            options = options,
            assetPath = SSD_MOBILENET_V2_MODEL_ASSET,
            usedModel = DetectionModel.SSD_MOBILENET_V2,
        )
    }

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
        var lease: AndroidFrameDecodeCache.Lease? = null
        var decodeMs = 0L
        var preprocessMs = 0L
        var inferenceMs = 0L
        var postprocessMs = 0L
        try {
            val acquireStart = System.nanoTime()
            lease = AndroidFrameDecodeCache.acquire(jpegBytes, AndroidFrameDecodeCache.DEFAULT_MAX_DIM)
                ?: return@withContext Result.failure(IllegalStateException("Failed to decode frame JPEG"))
            decodeMs = elapsedMs(acquireStart)
            val upright = lease.bitmap

            val ctx = appContext ?: return@withContext Result.failure(IllegalStateException("Not initialized"))
            val items = lock.withLock {
                val interp = getOrCreateInterpreter(assetPath)
                val inTensor = interp.getInputTensor(0)
                val inShape = inTensor.shape() // [1, 320, 320, 3]
                val inputH = inShape.getOrElse(1) { 320 }
                val inputW = inShape.getOrElse(2) { 320 }
                val isUint8 = inTensor.dataType() == DataType.UINT8
                val isFloatSymmetric = assetPath == SSD_MOBILENET_V2_MODEL_ASSET

                val preStart = System.nanoTime()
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
                } else if (isFloatSymmetric) {
                    // MediaPipe SSD-MobileNetV2: mean=127.5, std=127.5 -> [-1, 1]
                    for (p in pixels) {
                        inBuf.putFloat((((p shr 16) and 0xFF) - 127.5f) / 127.5f)
                        inBuf.putFloat((((p shr 8) and 0xFF) - 127.5f) / 127.5f)
                        inBuf.putFloat(((p and 0xFF) - 127.5f) / 127.5f)
                    }
                } else {
                    for (p in pixels) {
                        inBuf.putFloat(((p shr 16) and 0xFF) / 255f)
                        inBuf.putFloat(((p shr 8) and 0xFF) / 255f)
                        inBuf.putFloat((p and 0xFF) / 255f)
                    }
                }
                inBuf.rewind()
                preprocessMs = elapsedMs(preStart)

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
                val map = outputMap?.takeIf { it.size == outCount }
                    ?: HashMap<Int, Any>(outCount).also { outputMap = it }
                map.clear()
                for (i in 0 until outCount) {
                    buffers[i].rewind()
                    map[i] = buffers[i]
                }

                val infStart = System.nanoTime()
                interp.runForMultipleInputsOutputs(arrayOf<Any>(inBuf), map)
                inferenceMs = elapsedMs(infStart)

                val postStart = System.nanoTime()
                val tensors = cachedOutputTensors?.takeIf { it.size == outCount }
                    ?: List(outCount) { i -> interp.getOutputTensor(i) }.also { cachedOutputTensors = it }
                val existingArrays = outFloatArrays
                val arrays = if (existingArrays != null && existingArrays.size == outCount &&
                    (0 until outCount).all {
                        existingArrays[it].size == buffers[it].capacity() / sizeOf(tensors[it].dataType())
                    }
                ) {
                    existingArrays
                } else {
                    ArrayList<FloatArray>(outCount).apply {
                        for (i in 0 until outCount) {
                            add(FloatArray(buffers[i].capacity() / sizeOf(tensors[i].dataType())))
                        }
                    }.also { outFloatArrays = it }
                }
                for (i in 0 until outCount) {
                    readOutputTensor(buffers[i], tensors[i], arrays[i])
                }

                val decoded = when {
                    assetPath == SSD_MOBILENET_V2_MODEL_ASSET -> decodeRawSsdOutputs(
                        tensors = tensors,
                        arrays = arrays,
                        anchors = loadSsdAnchors(ctx),
                        options = options,
                    )
                    else -> decodePostProcessedSsd(
                        tensors = tensors,
                        arrays = arrays,
                        options = options,
                    )
                }
                postprocessMs = elapsedMs(postStart)
                decoded
            }

            val latencyMs = System.currentTimeMillis() - startMs
            Result.success(
                DetectionResult(
                    items = items,
                    usedModel = usedModel,
                    latencyMs = latencyMs,
                    timings = StageTimings(
                        decodeMs = decodeMs,
                        preprocessMs = preprocessMs,
                        inferenceMs = inferenceMs,
                        postprocessMs = postprocessMs,
                    ),
                    frameWidth = lease.bitmap.width,
                    frameHeight = lease.bitmap.height,
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            lease?.close()
        }
    }

    private fun sizeOf(type: DataType): Int = when (type) {
        DataType.FLOAT32 -> 4
        DataType.INT32 -> 4
        DataType.UINT8, DataType.INT8 -> 1
        else -> 4
    }

    private fun readOutputTensor(
        buffer: ByteBuffer,
        tensor: org.tensorflow.lite.Tensor,
        dst: FloatArray,
    ) {
        buffer.rewind()
        when (tensor.dataType()) {
            DataType.FLOAT32 -> {
                val fb = buffer.asFloatBuffer()
                val n = minOf(dst.size, fb.remaining())
                if (n > 0) fb.get(dst, 0, n)
            }
            DataType.INT8 -> {
                val q = tensor.quantizationParams()
                val scale = q.scale
                val zp = q.zeroPoint
                val n = minOf(dst.size, buffer.remaining())
                for (i in 0 until n) {
                    dst[i] = (buffer.get(i).toInt() - zp) * scale
                }
            }
            DataType.UINT8 -> {
                val q = tensor.quantizationParams()
                val scale = q.scale
                val zp = q.zeroPoint
                val n = minOf(dst.size, buffer.remaining())
                for (i in 0 until n) {
                    dst[i] = ((buffer.get(i).toInt() and 0xFF) - zp) * scale
                }
            }
            else -> {
                val fb = buffer.asFloatBuffer()
                val n = minOf(dst.size, fb.remaining())
                if (n > 0) fb.get(dst, 0, n)
            }
        }
    }

    private fun decodePostProcessedSsd(
        tensors: List<org.tensorflow.lite.Tensor>,
        arrays: List<FloatArray>,
        options: DetectionOptions,
    ): List<com.xgglass.core.DetectedItem> {
        var locations: FloatArray? = null
        var count = 0
        val oneD = ArrayList<Pair<String, FloatArray>>()

        for (i in tensors.indices) {
            val shape = tensors[i].shape()
            val arr = arrays[i]
            val total = shape.fold(1) { acc, d -> acc * d }
            when {
                shape.size == 3 && shape[2] == 4 -> locations = arr
                total == 1 -> count = arr.firstOrNull()?.toInt() ?: 0
                else -> oneD.add(tensors[i].name().lowercase() to arr)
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

        if (locations == null || scores == null || classes == null) return emptyList()
        val effectiveCount = if (count > 0) count else minOf(scores.size, classes.size, locations.size / 4)
        return SsdPostProcessor.decodeSsd(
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

    private fun decodeRawSsdOutputs(
        tensors: List<org.tensorflow.lite.Tensor>,
        arrays: List<FloatArray>,
        anchors: FloatArray,
        options: DetectionOptions,
    ): List<com.xgglass.core.DetectedItem> {
        if (tensors.size < 2) return emptyList()
        var locIdx = -1
        var scoreIdx = -1
        for (i in tensors.indices) {
            val shape = tensors[i].shape()
            if (shape.size == 3 && shape[2] == 4) locIdx = i
            else if (shape.size == 3 && shape[2] > 4) scoreIdx = i
        }
        if (locIdx < 0 || scoreIdx < 0) return emptyList()
        val locShape = tensors[locIdx].shape()
        val scoreShape = tensors[scoreIdx].shape()
        val numBoxes = locShape.getOrElse(1) { 0 }
        val numClasses = scoreShape.getOrElse(2) { 0 }
        return SsdPostProcessor.decodeRawSsd(
            locations = arrays[locIdx],
            scores = arrays[scoreIdx],
            anchors = anchors,
            numBoxes = numBoxes,
            numClasses = numClasses,
            confidenceThreshold = options.confidenceThreshold,
            minAreaRatio = options.minAreaRatio,
            minHeightRatio = options.minHeightRatio,
            maxResults = options.maxResults,
        )
    }

    private fun elapsedMs(startNanos: Long): Long = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)

    fun close() {
        lock.withLock {
            runCatching { interpreter?.close() }
            interpreter = null
            loadedAssetPath = null
            inputBuffer = null
            pixelBuffer = null
            outBuffers = null
            outFloatArrays = null
            outputMap = null
            cachedOutputTensors = null
            runCatching { scaledBitmap?.recycle() }
            scaledBitmap = null
            scaledCanvas = null
            cachedSsdAnchors = null
        }
    }
}

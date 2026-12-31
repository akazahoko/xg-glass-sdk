package com.xgglass.core.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.xgglass.core.DetectionModel
import com.xgglass.core.DetectionOptions
import com.xgglass.core.DetectionResult
import com.xgglass.core.DetectedItem
import com.xgglass.core.StageTimings
import com.xgglass.core.YoloOutputLayout
import com.xgglass.core.YoloPostProcessor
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
 * On-device YOLO TFLite object detector.
 *
 * Supports:
 * - Default 80-class COCO model (`models/yolov8n_float16.tflite`)
 * - Curated 70-class open-vocabulary blind-navigation model (`models/blind_nav_ov.tflite` +
 *   `models/blind_nav_labels.txt`), including both standard 1-output (`[1, 4+C, N]`) and
 *   multi-output NMS-free end-to-end (`[1, N, K]` where `N <= 500 && K in 6..64`) tensors.
 * - Quantized YOLO11n INT8 (`models/yolo11n_int8.tflite`, 640px, NCHW int8 input, FP32 output).
 *
 * Reuses the letterbox bitmap and tensor buffers across frames, reads each frame through the
 * shared [AndroidFrameDecodeCache], and supports both NHWC and NCHW model inputs.
 */
object AndroidYoloDetector {
    const val DEFAULT_MODEL_ASSET = "models/yolov8n_float16.tflite"
    const val OPEN_VOCAB_MODEL_ASSET = "models/blind_nav_ov.tflite"
    const val OPEN_VOCAB_LABELS_ASSET = "models/blind_nav_labels.txt"
    const val YOLO11_MODEL_ASSET = "models/yolo11n_int8.tflite"

    private val defaultNumThreads: Int get() = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var interpreter: Interpreter? = null
    @Volatile
    private var loadedAssetPath: String? = null
    @Volatile
    private var cachedOpenVocabLabels: List<String>? = null
    private val lock = ReentrantLock()
    private val availabilityCache = mutableMapOf<String, Boolean>()

    // Reusable buffers guarded by lock
    private var inputBuffer: ByteBuffer? = null
    private var pixelBuffer: IntArray? = null
    private var outputArray: Array<Array<FloatArray>>? = null
    private var flatOutput: FloatArray? = null
    private var multiOutBuffers: ArrayList<ByteBuffer>? = null
    private var outputMap: HashMap<Int, Any>? = null
    private var cachedOutputShapes: List<IntArray>? = null
    private var letterboxBitmap: Bitmap? = null
    private var letterboxCanvas: Canvas? = null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun isModelAvailable(assetPath: String = DEFAULT_MODEL_ASSET): Boolean = isAssetAvailable(assetPath)

    fun isOpenVocabAvailable(): Boolean =
        isAssetAvailable(OPEN_VOCAB_MODEL_ASSET) && isAssetAvailable(OPEN_VOCAB_LABELS_ASSET)

    fun isYolo11Available(): Boolean = isAssetAvailable(YOLO11_MODEL_ASSET)

    private fun isAssetAvailable(assetPath: String): Boolean {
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

    private fun loadLabels(ctx: Context, assetPath: String): List<String> {
        cachedOpenVocabLabels?.let { return it }
        return lock.withLock {
            cachedOpenVocabLabels?.let { return@withLock it }
            val loaded = ctx.assets.open(assetPath).bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.map { it.trim() }.filter { it.isNotEmpty() }.toList()
            }
            cachedOpenVocabLabels = loaded
            loaded
        }
    }

    private fun clearBuffers() {
        inputBuffer = null
        pixelBuffer = null
        outputArray = null
        flatOutput = null
        multiOutBuffers = null
        outputMap = null
        cachedOutputShapes = null
        runCatching { letterboxBitmap?.recycle() }
        letterboxBitmap = null
        letterboxCanvas = null
    }

    private fun getOrCreateInterpreter(
        assetPath: String = DEFAULT_MODEL_ASSET,
        numThreads: Int = defaultNumThreads,
    ): Interpreter {
        val existing = interpreter
        if (existing != null && loadedAssetPath == assetPath) return existing
        if (existing != null) {
            runCatching { existing.close() }
            interpreter = null
            loadedAssetPath = null
            clearBuffers()
        }
        val ctx = appContext ?: throw IllegalStateException("AndroidYoloDetector not initialized")
        val modelBuffer = loadModelBuffer(ctx, assetPath)
        val options = Interpreter.Options().apply {
            setNumThreads(numThreads)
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

    suspend fun detect(
        jpegBytes: ByteArray,
        options: DetectionOptions = DetectionOptions(),
        assetPath: String = DEFAULT_MODEL_ASSET,
    ): Result<DetectionResult> = detectWithAsset(
        jpegBytes = jpegBytes,
        options = options,
        assetPath = assetPath,
        labels = YoloPostProcessor.COCO_LABELS,
        numThreads = defaultNumThreads,
        usedModel = DetectionModel.YOLO,
    )

    suspend fun detectOpenVocab(
        jpegBytes: ByteArray,
        options: DetectionOptions = DetectionOptions(),
    ): Result<DetectionResult> {
        val ctx = appContext ?: return Result.failure(IllegalStateException("AndroidYoloDetector not initialized"))
        if (!isOpenVocabAvailable()) {
            return Result.failure(IllegalStateException("Open-vocab model or labels asset not found"))
        }
        val labels = runCatching { loadLabels(ctx, OPEN_VOCAB_LABELS_ASSET) }
            .getOrElse { return Result.failure(it) }
        return detectWithAsset(
            jpegBytes = jpegBytes,
            options = options.copy(confidenceThreshold = minOf(options.confidenceThreshold, 0.28f)),
            assetPath = OPEN_VOCAB_MODEL_ASSET,
            labels = labels,
            numThreads = defaultNumThreads,
            usedModel = DetectionModel.YOLO_OPEN_VOCAB,
        )
    }

    suspend fun detectYolo11(
        jpegBytes: ByteArray,
        options: DetectionOptions = DetectionOptions(),
    ): Result<DetectionResult> {
        if (!isYolo11Available()) {
            return Result.failure(IllegalStateException("YOLO11 model asset not found"))
        }
        return detectWithAsset(
            jpegBytes = jpegBytes,
            options = options,
            assetPath = YOLO11_MODEL_ASSET,
            labels = YoloPostProcessor.COCO_LABELS,
            numThreads = defaultNumThreads,
            usedModel = DetectionModel.YOLO11_NANO,
        )
    }

    private suspend fun detectWithAsset(
        jpegBytes: ByteArray,
        options: DetectionOptions,
        assetPath: String,
        labels: List<String>,
        numThreads: Int,
        usedModel: DetectionModel,
    ): Result<DetectionResult> = withContext(Dispatchers.Default) {
        if (jpegBytes.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Empty frame bytes"))
        }
        if (!isModelAvailable(assetPath)) {
            return@withContext Result.failure(IllegalStateException("YOLO model asset not found: $assetPath"))
        }
        val startMs = System.currentTimeMillis()
        val startNanos = System.nanoTime()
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
            val origW = upright.width.coerceAtLeast(1)
            val origH = upright.height.coerceAtLeast(1)

            val items = lock.withLock {
                val interp = getOrCreateInterpreter(assetPath, numThreads = numThreads)
                val inTensor = interp.getInputTensor(0)
                val inShape = inTensor.shape() // [1, inputH, inputW, 3] or [1, 3, inputH, inputW]
                val isNchw = inShape.size == 4 && inShape[1] == 3
                val inputH = if (isNchw) inShape.getOrElse(2) { 640 } else inShape.getOrElse(1) { 640 }
                val inputW = if (isNchw) inShape.getOrElse(3) { 640 } else inShape.getOrElse(2) { 640 }

                val preStart = System.nanoTime()
                val scale = minOf(inputW.toFloat() / origW, inputH.toFloat() / origH)
                val scaledW = origW * scale
                val scaledH = origH * scale
                val padX = (inputW - scaledW) * 0.5f
                val padY = (inputH - scaledH) * 0.5f

                val lb = letterboxBitmap?.takeIf { it.width == inputW && it.height == inputH && !it.isRecycled }
                    ?: run {
                        runCatching { letterboxBitmap?.recycle() }
                        Bitmap.createBitmap(inputW, inputH, Bitmap.Config.ARGB_8888).also {
                            letterboxBitmap = it
                            letterboxCanvas = Canvas(it)
                        }
                    }
                val canvas = letterboxCanvas ?: Canvas(lb).also { letterboxCanvas = it }
                canvas.drawColor(Color.rgb(114, 114, 114))
                canvas.drawBitmap(upright, null, RectF(padX, padY, padX + scaledW, padY + scaledH), paint)

                val neededPixels = inputW * inputH
                val pixels = pixelBuffer?.takeIf { it.size == neededPixels }
                    ?: IntArray(neededPixels).also { pixelBuffer = it }
                lb.getPixels(pixels, 0, inputW, 0, 0, inputW, inputH)

                val inputType = inTensor.dataType()
                val bytesPerChannel = if (inputType == DataType.FLOAT32) 4 else 1
                val quant = if (inputType == DataType.FLOAT32) {
                    null
                } else {
                    inTensor.quantizationParams()
                }
                val neededBytes = neededPixels * 3 * bytesPerChannel
                val inBuf = inputBuffer?.takeIf { it.capacity() == neededBytes }
                    ?: ByteBuffer.allocateDirect(neededBytes).order(ByteOrder.nativeOrder()).also { inputBuffer = it }
                inBuf.rewind()
                writeInputTensor(
                    buffer = inBuf,
                    pixels = pixels,
                    inputType = inputType,
                    isNchw = isNchw,
                    scale = quant?.scale ?: 0f,
                    zeroPoint = quant?.zeroPoint ?: 0,
                )
                inBuf.rewind()
                preprocessMs = elapsedMs(preStart)

                val outCount = interp.outputTensorCount
                val outputShapes = cachedOutputShapes?.takeIf { it.size == outCount }
                    ?: List(outCount) { i -> interp.getOutputTensor(i).shape() }.also { cachedOutputShapes = it }
                val primaryLayout = outputShapes.firstOrNull()?.let {
                    YoloPostProcessor.classifyOutputShape(it, labels.size)
                }
                val isEndToEnd = primaryLayout == YoloOutputLayout.END_TO_END

                if (outCount > 1 || isEndToEnd) {
                    val existingBuffers = multiOutBuffers
                    val buffers = if (existingBuffers != null && existingBuffers.size == outCount &&
                        (0 until outCount).all { existingBuffers[it].capacity() == interp.getOutputTensor(it).numBytes().coerceAtLeast(4) }
                    ) {
                        existingBuffers
                    } else {
                        ArrayList<ByteBuffer>(outCount).apply {
                            for (i in 0 until outCount) {
                                val numBytes = interp.getOutputTensor(i).numBytes().coerceAtLeast(4)
                                add(ByteBuffer.allocateDirect(numBytes).order(ByteOrder.nativeOrder()))
                            }
                        }.also { multiOutBuffers = it }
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
                    // Locate detection tensor among outputs (including -seg tensors with +32 mask coeffs).
                    val selection = YoloPostProcessor.selectDetectionTensor(outputShapes, labels.size)
                    val items = if (selection == null) {
                        emptyList()
                    } else {
                        val detShape = outputShapes[selection.index]
                        val buf = buffers[selection.index]
                        buf.rewind()
                        val fb = buf.asFloatBuffer()
                        val flatSize = fb.remaining()
                        val flat = flatOutput?.takeIf { it.size == flatSize }
                            ?: FloatArray(flatSize).also { flatOutput = it }
                        fb.get(flat)
                        if (selection.layout == YoloOutputLayout.END_TO_END) {
                            YoloPostProcessor.decodeEndToEnd(
                                output = flat,
                                numDets = detShape[1],
                                stride = detShape[2],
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
                                labels = labels,
                            )
                        } else {
                            YoloPostProcessor.decodeYolov8(
                                output = flat,
                                dim1 = detShape[1],
                                dim2 = detShape[2],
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
                                labels = labels,
                            )
                        }
                    }
                    postprocessMs = elapsedMs(postStart)
                    items
                } else {
                    val primaryShape = outputShapes.firstOrNull() ?: IntArray(0)
                    val dim1 = primaryShape.getOrElse(1) { 4 + labels.size }
                    val dim2 = primaryShape.getOrElse(2) { 8400 }
                    val out = outputArray?.takeIf { it[0].size == dim1 && it[0][0].size == dim2 }
                        ?: Array(1) { Array(dim1) { FloatArray(dim2) } }.also { outputArray = it }

                    val infStart = System.nanoTime()
                    interp.run(inBuf, out)
                    inferenceMs = elapsedMs(infStart)

                    val postStart = System.nanoTime()
                    val flatSize = dim1 * dim2
                    val flat = flatOutput?.takeIf { it.size == flatSize }
                        ?: FloatArray(flatSize).also { flatOutput = it }
                    var offset = 0
                    for (r in 0 until dim1) {
                        val row = out[0][r]
                        System.arraycopy(row, 0, flat, offset, dim2)
                        offset += dim2
                    }

                    val decoded = YoloPostProcessor.decodeYolov8(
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
                        labels = labels,
                    )
                    postprocessMs = elapsedMs(postStart)
                    decoded
                }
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

    private fun writeInputTensor(
        buffer: ByteBuffer,
        pixels: IntArray,
        inputType: DataType,
        isNchw: Boolean,
        scale: Float,
        zeroPoint: Int,
    ) {
        val quantized = inputType != DataType.FLOAT32
        val invScale = if (quantized && scale > 0f) 1f / (255f * scale) else 0f
        val zeroPlus = zeroPoint.toFloat()
        if (!quantized) {
            if (isNchw) {
                for (c in 0 until 3) {
                    val shift = when (c) {
                        0 -> 16
                        1 -> 8
                        else -> 0
                    }
                    for (p in pixels) {
                        buffer.putFloat(((p shr shift) and 0xFF) / 255f)
                    }
                }
            } else {
                for (p in pixels) {
                    buffer.putFloat(((p shr 16) and 0xFF) / 255f)
                    buffer.putFloat(((p shr 8) and 0xFF) / 255f)
                    buffer.putFloat((p and 0xFF) / 255f)
                }
            }
            return
        }
        val isInt8 = inputType == DataType.INT8
        val minQ = if (isInt8) -128 else 0
        val maxQ = if (isInt8) 127 else 255
        if (isNchw) {
            for (c in 0 until 3) {
                val shift = when (c) {
                    0 -> 16
                    1 -> 8
                    else -> 0
                }
                for (p in pixels) {
                    val v = (p shr shift) and 0xFF
                    val q = (v * invScale + zeroPlus).roundToInt().coerceIn(minQ, maxQ)
                    buffer.put(q.toByte())
                }
            }
        } else {
            for (p in pixels) {
                val r = ((p shr 16) and 0xFF).let { (it * invScale + zeroPlus).roundToInt().coerceIn(minQ, maxQ) }
                val g = ((p shr 8) and 0xFF).let { (it * invScale + zeroPlus).roundToInt().coerceIn(minQ, maxQ) }
                val b = ((p and 0xFF).let { (it * invScale + zeroPlus).roundToInt().coerceIn(minQ, maxQ) })
                buffer.put(r.toByte())
                buffer.put(g.toByte())
                buffer.put(b.toByte())
            }
        }
    }

    private fun elapsedMs(startNanos: Long): Long = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)

    private fun Float.roundToInt(): Int = kotlin.math.round(this).toInt()

    fun close() {
        lock.withLock {
            runCatching { interpreter?.close() }
            interpreter = null
            loadedAssetPath = null
            cachedOpenVocabLabels = null
            clearBuffers()
        }
    }
}

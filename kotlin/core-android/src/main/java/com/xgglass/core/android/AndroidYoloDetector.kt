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
 * On-device YOLOv8 / Open-Vocabulary YOLO TFLite object detector.
 *
 * Supports:
 * - Default 80-class COCO model (`models/yolov8n_float16.tflite`)
 * - Curated 70-class open-vocabulary blind-navigation model (`models/blind_nav_ov.tflite` +
 *   `models/blind_nav_labels.txt`), including both standard 1-output (`[1, 4+C, N]`) and
 *   multi-output NMS-free end-to-end (`[1, N, K]` where `N <= 500 && K >= 6`) tensors.
 *
 * Reuses the letterbox bitmap and tensor buffers across frames to keep GC pressure low, and
 * uses 3 XNNPACK threads so async depth estimation can share CPU cores cleanly.
 */
object AndroidYoloDetector {
    const val DEFAULT_MODEL_ASSET = "models/yolov8n_float16.tflite"
    const val OPEN_VOCAB_MODEL_ASSET = "models/blind_nav_ov.tflite"
    const val OPEN_VOCAB_LABELS_ASSET = "models/blind_nav_labels.txt"

    private val defaultNumThreads: Int get() = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var interpreter: Interpreter? = null
    @Volatile
    private var loadedAssetPath: String? = null
    @Volatile
    private var cachedOpenVocabLabels: List<String>? = null
    private val inferenceMutex = Mutex()
    private val availabilityCache = mutableMapOf<String, Boolean>()

    // Reusable buffers guarded by inferenceMutex
    private var inputBuffer: ByteBuffer? = null
    private var pixelBuffer: IntArray? = null
    private var outputArray: Array<Array<FloatArray>>? = null
    private var flatOutput: FloatArray? = null
    private var multiOutBuffers: ArrayList<ByteBuffer>? = null
    private var letterboxBitmap: Bitmap? = null
    private var letterboxCanvas: Canvas? = null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun isModelAvailable(assetPath: String = DEFAULT_MODEL_ASSET): Boolean = isAssetAvailable(assetPath)

    fun isOpenVocabAvailable(): Boolean =
        isAssetAvailable(OPEN_VOCAB_MODEL_ASSET) && isAssetAvailable(OPEN_VOCAB_LABELS_ASSET)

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
        return synchronized(this) {
            cachedOpenVocabLabels?.let { return@synchronized it }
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
        var decoded: Bitmap? = null
        var upright: Bitmap? = null
        try {
            val decodeMaxDim = if (assetPath == OPEN_VOCAB_MODEL_ASSET) 320 else 640
            decoded = decodeSampledBitmap(jpegBytes, maxDim = decodeMaxDim)
                ?: return@withContext Result.failure(IllegalStateException("Failed to decode frame JPEG"))

            val rotationDeg = readExifRotationDegrees(jpegBytes)
            upright = if (rotationDeg != 0) {
                val matrix = Matrix().apply { postRotate(rotationDeg.toFloat()) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            } else {
                decoded
            }

            val items = inferenceMutex.withLock {
                val interp = getOrCreateInterpreter(assetPath, numThreads = numThreads)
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

                val outCount = interp.outputTensorCount
                val primaryShape = interp.getOutputTensor(0).shape()
                val isEndToEnd = primaryShape.size == 3 && primaryShape[1] in 1..500 && primaryShape[2] >= 6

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

                    val outputMap = HashMap<Int, Any>(outCount)
                    for (i in 0 until outCount) {
                        buffers[i].rewind()
                        outputMap[i] = buffers[i]
                    }
                    interp.runForMultipleInputsOutputs(arrayOf<Any>(inBuf), outputMap)

                    // Locate detection tensor among outputs (including -seg tensors with +32 mask coeffs).
                    val minAttrs = 4 + labels.size
                    var detIdx = -1
                    var detIsEndToEnd = false
                    for (i in 0 until outCount) {
                        val s = interp.getOutputTensor(i).shape()
                        if (s.size == 3 && s[1] in 1..500 && s[2] >= 6) {
                            detIdx = i
                            detIsEndToEnd = true
                            break
                        }
                        if (s.size == 3 && (s[1] in minAttrs..(minAttrs + 64) || s[2] in minAttrs..(minAttrs + 64))) {
                            detIdx = i
                            detIsEndToEnd = false
                            break
                        }
                    }
                    if (detIdx < 0) {
                        emptyList()
                    } else {
                        val detShape = interp.getOutputTensor(detIdx).shape()
                        val buf = buffers[detIdx]
                        buf.rewind()
                        val fb = buf.asFloatBuffer()
                        val flatSize = fb.remaining()
                        val flat = flatOutput?.takeIf { it.size == flatSize }
                            ?: FloatArray(flatSize).also { flatOutput = it }
                        fb.get(flat)
                        if (detIsEndToEnd) {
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
                } else {
                    val dim1 = primaryShape.getOrElse(1) { 4 + labels.size }
                    val dim2 = primaryShape.getOrElse(2) { 8400 }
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
                        labels = labels,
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
            cachedOpenVocabLabels = null
            clearBuffers()
        }
    }
}

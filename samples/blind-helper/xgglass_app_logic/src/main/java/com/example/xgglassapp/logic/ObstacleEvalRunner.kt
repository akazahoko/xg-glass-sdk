package com.example.xgglassapp.logic

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import com.xgglass.core.CameraGeometry
import com.xgglass.core.DEFAULT_PITCH_PRIOR_PHONE_CHEST_DEG
import com.xgglass.core.DepthAnalyzer
import com.xgglass.core.DepthEstimate
import com.xgglass.core.DetectedItem
import com.xgglass.core.DetectionModel
import com.xgglass.core.DetectionOptions
import com.xgglass.core.NO_SENSOR_PITCH_HALF_WIDTH_DEG
import com.xgglass.core.ObstacleNarration
import com.xgglass.core.ObstaclePolicy
import com.xgglass.core.ObstacleTracker
import com.xgglass.core.SpatialAlert
import com.xgglass.core.SpatialMath
import com.xgglass.core.android.AndroidCameraGeometry
import com.xgglass.core.android.AndroidDepthEstimator
import com.xgglass.core.android.AndroidDetectionEngine
import com.xgglass.core.android.AndroidFrameDecodeCache
import com.xgglass.core.android.AndroidObjectDetector
import android.media.ExifInterface
import java.io.ByteArrayInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * On-device offline obstacle evaluation runner.
 *
 * Reads every `.mp4`, `.jpg`, and `.jpeg` file inside `context.getExternalFilesDir(null)/eval/`,
 * runs the exact obstacle detection + depth + policy pipeline used by [BlindHelperEntry],
 * saves 1-second frames for labeling under `eval/frames/`, and writes per-frame JSONL logs
 * under `eval/out/<stem>_<mode>.jsonl`.
 */
object ObstacleEvalRunner {
    private const val TAG = "ObstacleEval"
    private const val SAMPLE_STEP_MS = 500L
    private const val SAVE_FRAME_STEP_MS = 1_000L
    private const val TARGET_MAX_DIM = 640
    private const val TARGET_LANDSCAPE_W = 640
    private const val TARGET_LANDSCAPE_H = 360
    private const val JPEG_QUALITY = 85
    private const val DEFAULT_MODES = "high_accuracy,fast_depth"

    private val DIST_FILENAME_REGEX = Regex("""(?i)(\d+(?:\.\d+)?)\s*m(?:\b|_)""")
    private val running = AtomicBoolean(false)

    fun isRunning(): Boolean = running.get()

    suspend fun run(
        context: Context,
        modes: String? = null,
    ) = withContext(Dispatchers.Default) {
        if (!running.compareAndSet(false, true)) {
            Log.w(TAG, "EVAL_SKIP already running")
            return@withContext
        }
        val appContext = context.applicationContext
        val modeKeys = parseModes(modes)
        val baseDir = appContext.getExternalFilesDir(null)
        if (baseDir == null) {
            Log.e(TAG, "EVAL_DONE status=error reason=no_external_files_dir")
            running.set(false)
            return@withContext
        }
        val evalDir = File(baseDir, "eval").apply { mkdirs() }
        val framesDir = File(evalDir, "frames").apply { mkdirs() }
        val outDir = File(evalDir, "out").apply { mkdirs() }
        // Clean previous outputs so stale files do not pollute a new eval tag.
        outDir.listFiles()?.forEach { it.delete() }
        framesDir.listFiles()?.forEach { it.delete() }

        val inputExtensions = setOf("mp4", "jpg", "jpeg")
        fun listInputsIn(dir: File): List<File> = dir.listFiles()
            ?.filter { file -> file.isFile && file.extension.lowercase(Locale.US) in inputExtensions }
            ?.sortedBy { it.name.lowercase(Locale.US) }
            .orEmpty()

        val cacheInputsDir = File(appContext.cacheDir, "eval_inputs")
        val tmpEvalDir = File("/data/local/tmp/xg_eval")
        val candidateDirs = listOf(cacheInputsDir, evalDir, tmpEvalDir)
        var chosenInputDir = cacheInputsDir
        var inputs: List<File> = emptyList()
        for (dir in candidateDirs) {
            val found = listInputsIn(dir)
            if (found.isNotEmpty()) {
                chosenInputDir = dir
                inputs = found
                break
            }
        }

        if (inputs.isEmpty()) {
            Log.e(
                TAG,
                "EVAL_DONE status=error reason=no_inputs dirs=${candidateDirs.joinToString(",") { it.absolutePath }}",
            )
            running.set(false)
            return@withContext
        }

        val startAllMs = System.currentTimeMillis()
        var totalFrames = 0
        var totalErrors = 0
        try {
            AndroidObjectDetector.init(appContext)
            Log.i(
                TAG,
                "EVAL_START inputs=${inputs.size} modes=${modeKeys.joinToString(",")} " +
                    "input_dir=${chosenInputDir.absolutePath} out_dir=${outDir.absolutePath}",
            )

            for (input in inputs) {
                val ext = input.extension.lowercase(Locale.US)
                val stem = input.nameWithoutExtension
                if (ext == "mp4") {
                    val stats = evalVideo(input, stem, modeKeys, framesDir, outDir)
                    totalFrames += stats.first
                    totalErrors += stats.second
                } else {
                    val stats = evalImage(input, stem, modeKeys, outDir)
                    totalFrames += stats.first
                    totalErrors += stats.second
                }
            }
            val elapsedS = (System.currentTimeMillis() - startAllMs) / 1000.0
            Log.i(
                TAG,
                String.format(
                    Locale.US,
                    "EVAL_DONE status=ok frames=%d errors=%d elapsed_s=%.1f out=%s",
                    totalFrames,
                    totalErrors,
                    elapsedS,
                    outDir.absolutePath,
                ),
            )
        } catch (ce: CancellationException) {
            Log.w(TAG, "EVAL_DONE status=cancelled frames=$totalFrames errors=$totalErrors")
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "EVAL_DONE status=error frames=$totalFrames errors=$totalErrors msg=${e.message}", e)
        } finally {
            AndroidCameraGeometry.overrideGeometry = null
            runCatching { AndroidObjectDetector.close() }
            running.set(false)
        }
    }

    private suspend fun evalVideo(
        file: File,
        stem: String,
        modeKeys: List<String>,
        framesDir: File,
        outDir: File,
    ): Pair<Int, Int> {
        val videoId = stem.removePrefix("yt_")
        var frameCount = 0
        var errorCount = 0
        val writers = modeKeys.associateWith { modeKey ->
            File(outDir, "${videoId}_${modeKey}.jsonl").bufferedWriter()
        }
        val trackers = modeKeys.associateWith { ObstacleTracker() }
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            AndroidCameraGeometry.resetCalibrator()
            extractor.setDataSource(file.absolutePath)
            var videoTrackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) {
                    videoTrackIndex = i
                    trackFormat = fmt
                    break
                }
            }
            if (videoTrackIndex < 0 || trackFormat == null) {
                Log.e(TAG, "EVAL_ERROR video=$videoId reason=no_video_track")
                return 0 to 1
            }
            extractor.selectTrack(videoTrackIndex)
            val mime = trackFormat.getString(MediaFormat.KEY_MIME)!!
            val durationUs = if (trackFormat.containsKey(MediaFormat.KEY_DURATION)) {
                trackFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }
            val durationMs = durationUs / 1_000L
            val rotationDeg = if (trackFormat.containsKey(MediaFormat.KEY_ROTATION)) {
                trackFormat.getInteger(MediaFormat.KEY_ROTATION)
            } else {
                0
            }
            val widthPx = if (trackFormat.containsKey(MediaFormat.KEY_WIDTH)) {
                trackFormat.getInteger(MediaFormat.KEY_WIDTH)
            } else {
                TARGET_LANDSCAPE_W
            }
            val heightPx = if (trackFormat.containsKey(MediaFormat.KEY_HEIGHT)) {
                trackFormat.getInteger(MediaFormat.KEY_HEIGHT)
            } else {
                TARGET_LANDSCAPE_H
            }
            val isLandscape = if (rotationDeg == 90 || rotationDeg == 270) heightPx >= widthPx else widthPx >= heightPx
            val evalGeometry = CameraGeometry(
                heightM = 1.29f,
                vFovDeg = if (isLandscape) 40f else 65f,
                pitchDownDeg = DEFAULT_PITCH_PRIOR_PHONE_CHEST_DEG,
                pitchSearchHalfWidthDeg = NO_SENSOR_PITCH_HALF_WIDTH_DEG,
            )
            AndroidCameraGeometry.overrideGeometry = evalGeometry
            val totalSteps = if (durationMs > 0L) (((durationMs - 1L) / SAMPLE_STEP_MS).toInt() + 1) else 0
            Log.i(TAG, "EVAL_VIDEO_START video=$videoId mime=$mime duration_ms=$durationMs rot=$rotationDeg steps=$totalSteps")

            trackFormat.setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
            )
            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(trackFormat, null, null, 0)
            decoder.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var sawInputEos = false
            var sawOutputEos = false
            var nextTargetUs = 0L
            var stepIdx = 0

            while (!sawOutputEos) {
                if (!sawInputEos) {
                    val inIdx = decoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                sawInputEos = true
                            } else {
                                val ptsUs = extractor.sampleTime
                                decoder.queueInputBuffer(inIdx, 0, sampleSize, ptsUs, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = decoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                if (outIdx >= 0) {
                    val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    val ptsUs = bufferInfo.presentationTimeUs
                    val shouldSample = bufferInfo.size > 0 && ptsUs >= nextTargetUs
                    var jpegBytes: ByteArray? = null
                    var sampledMs = 0L
                    if (shouldSample) {
                        val image = runCatching { decoder.getOutputImage(outIdx) }.getOrNull()
                        if (image != null) {
                            try {
                                jpegBytes = yuvImageToScaledJpeg(image, rotationDeg, TARGET_MAX_DIM, JPEG_QUALITY)
                                sampledMs = (nextTargetUs / 1_000L)
                                while (nextTargetUs <= ptsUs) {
                                    nextTargetUs += SAMPLE_STEP_MS * 1_000L
                                }
                            } catch (e: Exception) {
                                errorCount += 1
                                Log.w(TAG, "EVAL_WARN video=$videoId pts_us=$ptsUs err=${e.message}")
                            } finally {
                                image.close()
                            }
                        }
                    }
                    decoder.releaseOutputBuffer(outIdx, false)
                    if (jpegBytes != null) {
                        if (sampledMs % SAVE_FRAME_STEP_MS == 0L) {
                            val outFrame = File(framesDir, "${videoId}_t${sampledMs}.jpg")
                            runCatching { outFrame.writeBytes(jpegBytes) }
                        }
                        for (modeKey in modeKeys) {
                            val writer = writers[modeKey] ?: continue
                            val line = runCatching {
                                evalSingleFrame(
                                    jpegBytes = jpegBytes,
                                    videoId = videoId,
                                    tMs = sampledMs,
                                    modeKey = modeKey,
                                    gtDistanceM = null,
                                    geometry = evalGeometry,
                                    tracker = trackers[modeKey],
                                )
                            }.onFailure { err ->
                                errorCount += 1
                                Log.w(TAG, "EVAL_WARN video=$videoId mode=$modeKey t_ms=$sampledMs err=${err.message}")
                            }.getOrNull()
                            if (line != null) {
                                writer.write(line.toString())
                                writer.newLine()
                            }
                        }
                        frameCount += 1
                        stepIdx += 1
                        if (stepIdx % 10 == 0 || isEos) {
                            Log.i(TAG, "EVAL_PROGRESS video=$videoId step=$stepIdx/$totalSteps t_ms=$sampledMs")
                        }
                    }
                    if (isEos) sawOutputEos = true
                }
            }
        } catch (e: Exception) {
            errorCount += 1
            Log.e(TAG, "EVAL_ERROR video=$videoId codec_err=${e.message}", e)
        } finally {
            writers.values.forEach { runCatching { it.flush(); it.close() } }
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
        return frameCount to errorCount
    }

    private fun yuvImageToScaledJpeg(image: Image, rotationDeg: Int, maxDim: Int, quality: Int): ByteArray {
        val nv21 = yuv420888ToNv21(image)
        val yuv = YuvImage(nv21, ImageFormat.NV21, image.width, image.height, null)
        val rawOut = ByteArrayOutputStream(64 * 1024)
        yuv.compressToJpeg(Rect(0, 0, image.width, image.height), 90, rawOut)
        val rawBytes = rawOut.toByteArray()
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
            ?: throw IllegalStateException("Failed to decode intermediate JPEG")
        val rotated = if (rotationDeg != 0) {
            val matrix = Matrix().apply { postRotate(rotationDeg.toFloat()) }
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }
        val scaled = scaleDownIfNeeded(rotated, maxDim)
        return try {
            encodeJpeg(scaled, quality)
        } finally {
            scaled.recycle()
        }
    }

    private fun yuv420888ToNv21(image: Image): ByteArray {
        val w = image.width
        val h = image.height
        val ySize = w * h
        val uvSize = (w * h) / 2
        val nv21 = ByteArray(ySize + uvSize)

        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuf = yPlane.buffer
        val yRowStride = yPlane.rowStride
        val yPixStride = yPlane.pixelStride
        var outPos = 0
        for (row in 0 until h) {
            val rowStart = row * yRowStride
            if (yPixStride == 1) {
                yBuf.position(rowStart)
                yBuf.get(nv21, outPos, w)
                outPos += w
            } else {
                for (col in 0 until w) {
                    nv21[outPos++] = yBuf.get(rowStart + col * yPixStride)
                }
            }
        }

        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer
        val uRowStride = uPlane.rowStride
        val vRowStride = vPlane.rowStride
        val uPixStride = uPlane.pixelStride
        val vPixStride = vPlane.pixelStride
        val chromaH = h / 2
        val chromaW = w / 2
        for (row in 0 until chromaH) {
            val vRowStart = row * vRowStride
            val uRowStart = row * uRowStride
            for (col in 0 until chromaW) {
                // NV21 interleaves V then U.
                nv21[outPos++] = vBuf.get(vRowStart + col * vPixStride)
                nv21[outPos++] = uBuf.get(uRowStart + col * uPixStride)
            }
        }
        return nv21
    }

    private suspend fun evalImage(
        file: File,
        stem: String,
        modeKeys: List<String>,
        outDir: File,
    ): Pair<Int, Int> {
        val rawBytes = runCatching { file.readBytes() }.getOrNull() ?: return 0 to 1
        val jpegBytes = normalizeImageBytes(rawBytes) ?: rawBytes
        val gtDistanceM = parseDistanceFromFilename(file.name)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, bounds)
        val isPortrait = bounds.outHeight > bounds.outWidth
        val evalGeometry = CameraGeometry(
            heightM = 1.29f,
            vFovDeg = if (isPortrait) 65f else 40f,
            pitchDownDeg = DEFAULT_PITCH_PRIOR_PHONE_CHEST_DEG,
            pitchSearchHalfWidthDeg = NO_SENSOR_PITCH_HALF_WIDTH_DEG,
        )
        AndroidCameraGeometry.overrideGeometry = evalGeometry
        AndroidCameraGeometry.resetCalibrator()
        var errorCount = 0
        try {
            for (modeKey in modeKeys) {
                val outFile = File(outDir, "${stem}_${modeKey}.jsonl")
                outFile.bufferedWriter().use { writer ->
                    val line = runCatching {
                        evalSingleFrame(
                            jpegBytes = jpegBytes,
                            videoId = stem,
                            tMs = 0L,
                            modeKey = modeKey,
                            gtDistanceM = gtDistanceM,
                            geometry = evalGeometry,
                        )
                    }.onFailure { err ->
                        errorCount += 1
                        Log.w(TAG, "EVAL_WARN image=$stem mode=$modeKey err=${err.message}")
                    }.getOrNull()
                    if (line != null) {
                        writer.write(line.toString())
                        writer.newLine()
                    }
                }
            }
        } finally {
            AndroidCameraGeometry.overrideGeometry = null
        }
        Log.i(TAG, "EVAL_PROGRESS image=$stem gt_dist=${gtDistanceM ?: "none"}")
        return 1 to errorCount
    }

    private suspend fun evalSingleFrame(
        jpegBytes: ByteArray,
        videoId: String,
        tMs: Long,
        modeKey: String,
        gtDistanceM: Float?,
        geometry: CameraGeometry? = null,
        tracker: ObstacleTracker? = null,
    ): JSONObject {
        val totalStartMs = System.currentTimeMillis()
        // Each benchmarked model gets a fresh decode for the same frame; depth then shares
        // that decode just like the live obstacle pipeline, keeping cross-model timings fair.
        AndroidFrameDecodeCache.clear()
        val model = modelForMode(modeKey)
        val options = DetectionOptions(model = model, languageHint = "en")
        val detStart = System.currentTimeMillis()
        val detRes = AndroidDetectionEngine.detect(jpegBytes, options)
        val detLatencyFallback = System.currentTimeMillis() - detStart
        val det = detRes.getOrNull()
        val detLatencyMs = det?.latencyMs ?: detLatencyFallback
        val detTimings = det?.timings

        val depthStart = System.currentTimeMillis()
        val depthRes = AndroidDepthEstimator.estimate(jpegBytes, 1.0f)
        val depthLatencyFallback = System.currentTimeMillis() - depthStart
        val depth = depthRes.getOrNull()
        val depthLatencyMs = depth?.latencyMs ?: depthLatencyFallback
        val depthTimings = depth?.stageTimings

        val enrichedItems = (det?.items ?: emptyList())
            .filterNot { ObstacleNarration.shouldSuppressFridgeFalsePositive(it) }
            .map { item ->
                item.copy(estimatedDistanceM = SpatialMath.estimateDistanceMeters(item, depth, geometry))
            }

        val detectionsJson = JSONArray()
        for (item in enrichedItems) {
            val filtered = ObstaclePolicy.evaluateForObstacleAlert(item, 1.0f)
            val alert = if (filtered != null) {
                SpatialMath.toSpatialAlert(filtered.item, sensitivity = 1.0f, depthEstimate = depth)
            } else {
                null
            }
            detectionsJson.put(itemToJson(item, filtered?.category?.name, alert))
        }

        var trackerMs = 0L
        val stableJson = if (tracker != null) {
            val trackerStart = System.nanoTime()
            val tracked = tracker.update(enrichedItems, tMs)
            trackerMs = ((System.nanoTime() - trackerStart) / 1_000_000L).coerceAtLeast(0L)
            JSONArray().apply {
                for (item in tracked) {
                    val filtered = ObstaclePolicy.evaluateForObstacleAlert(item, 1.0f)
                    val alert = if (filtered != null) {
                        SpatialMath.toSpatialAlert(filtered.item, sensitivity = 1.0f, depthEstimate = depth)
                    } else {
                        null
                    }
                    put(itemToJson(item, filtered?.category?.name, alert))
                }
            }
        } else {
            null
        }

        val calibJson = JSONObject().apply {
            put("valid", depth?.calibrated == true)
            put("scale", depth?.calibScale?.let { round3(it) } ?: JSONObject.NULL)
            put("shift", depth?.calibShift?.let { round3(it) } ?: JSONObject.NULL)
            put("pitchDeg", depth?.pitchDownDeg?.let { round3(it) } ?: JSONObject.NULL)
        }

        val depthJson = depthToJson(depth)
        val detTimingsJson = JSONObject().apply {
            put("decodeMs", detTimings?.decodeMs ?: JSONObject.NULL)
            put("preprocessMs", detTimings?.preprocessMs ?: JSONObject.NULL)
            put("inferenceMs", detTimings?.inferenceMs ?: JSONObject.NULL)
            put("postprocessMs", detTimings?.postprocessMs ?: JSONObject.NULL)
        }
        val depthTimingsJson = JSONObject().apply {
            put("decodeMs", depthTimings?.decodeMs ?: JSONObject.NULL)
            put("preprocessMs", depthTimings?.preprocessMs ?: JSONObject.NULL)
            put("inferenceMs", depthTimings?.inferenceMs ?: JSONObject.NULL)
            put("postprocessMs", depthTimings?.postprocessMs ?: JSONObject.NULL)
        }
        val totalMs = System.currentTimeMillis() - totalStartMs
        return JSONObject().apply {
            put("video", videoId)
            put("t_ms", tMs)
            put("mode", modeKey)
            put("used_model", det?.usedModel?.name ?: "NONE")
            if (gtDistanceM != null) put("gt_distance_m", gtDistanceM.toDouble())
            put("detLatencyMs", detLatencyMs)
            put("depthLatencyMs", depthLatencyMs)
            put("trackerMs", trackerMs)
            put("totalMs", totalMs)
            put("detTimings", detTimingsJson)
            put("depthTimings", depthTimingsJson)
            put("detections", detectionsJson)
            if (stableJson != null) put("stable", stableJson)
            put("calib", calibJson)
            put("depth", depthJson)
        }
    }

    private fun itemToJson(
        item: DetectedItem,
        policyCategory: String?,
        alert: SpatialAlert?,
    ): JSONObject = JSONObject().apply {
        put("label", item.label)
        put("conf", round3(item.confidence))
        put(
            "box",
            JSONObject().apply {
                put("l", round4(item.box.left))
                put("t", round4(item.box.top))
                put("r", round4(item.box.right))
                put("b", round4(item.box.bottom))
            },
        )
        put("distM", item.estimatedDistanceM?.let { round3(it) } ?: JSONObject.NULL)
        put("policyCategory", policyCategory ?: JSONObject.NULL)
        put(
            "alert",
            if (alert != null) {
                JSONObject().apply {
                    put("label", alert.label)
                    put("direction", alert.direction.name)
                    put("distM", alert.distanceM?.let { round3(it) } ?: JSONObject.NULL)
                    put("urgent", alert.isUrgent)
                }
            } else {
                JSONObject.NULL
            },
        )
    }

    private fun depthToJson(depth: DepthEstimate?): JSONObject {
        if (depth == null) return JSONObject().put("available", false)
        val sectorsArr = JSONArray()
        depth.sectorDistancesM?.forEach { sectorsArr.put(round3(it)) }
        val alert = DepthAnalyzer.toSpatialAlert(depth)
        return JSONObject().apply {
            put("available", true)
            put("sectorDistancesM", sectorsArr)
            put("centerDistanceM", depth.centerDistanceM?.let { round3(it) } ?: JSONObject.NULL)
            put("minDistanceM", depth.minDistanceM?.let { round3(it) } ?: JSONObject.NULL)
            put("isFlatCloseSurface", depth.isFlatCloseSurface)
            put("wallAhead", depth.wallAhead)
            put("calibrated", depth.calibrated)
            put("blockingDirection", depth.blockingDirection?.name ?: JSONObject.NULL)
            put("hasDropOff", depth.hasDropOffAhead)
            put(
                "depthAlert",
                if (alert != null) {
                    JSONObject().apply {
                        put("label", alert.label)
                        put("direction", alert.direction.name)
                        put("distM", alert.distanceM?.let { round3(it) } ?: JSONObject.NULL)
                        put("urgent", alert.isUrgent)
                    }
                } else {
                    JSONObject.NULL
                },
            )
        }
    }

    private fun normalizeImageBytes(bytes: ByteArray): ByteArray? {
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val rot = runCatching {
            val exif = ExifInterface(ByteArrayInputStream(bytes))
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        }.getOrDefault(0)
        val upright = if (rot != 0) {
            val matrix = android.graphics.Matrix().apply { postRotate(rot.toFloat()) }
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }
        val scaled = scaleDownIfNeeded(upright, TARGET_MAX_DIM)
        return try {
            encodeJpeg(scaled, JPEG_QUALITY)
        } finally {
            scaled.recycle()
        }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val longest = maxOf(w, h)
        if (longest <= maxDim || w <= 0 || h <= 0) return bitmap
        val ratio = maxDim.toFloat() / longest.toFloat()
        val outW = (w * ratio).toInt().coerceAtLeast(1)
        val outH = (h * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, outW, outH, true)
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    private fun encodeJpeg(bitmap: Bitmap, quality: Int): ByteArray {
        val out = ByteArrayOutputStream(32 * 1024)
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return out.toByteArray()
    }

    private fun parseModes(raw: String?): List<String> {
        val src = raw?.trim().takeUnless { it.isNullOrEmpty() } ?: DEFAULT_MODES
        return src.split(",")
            .map { it.trim().lowercase(Locale.US) }
            .filter { it.isNotEmpty() }
            .distinct()
            .ifEmpty { listOf("high_accuracy", "fast_depth") }
    }

    private fun modelForMode(modeKey: String): DetectionModel = when (modeKey) {
        "fast", "fast_depth", "lite0" -> DetectionModel.FAST_LITE
        "balanced", "lite2" -> DetectionModel.BALANCED_LITE2
        "mlkit" -> DetectionModel.MLKIT
        "yolo", "yolov8" -> DetectionModel.YOLO
        "yolo11", "yolo11n" -> DetectionModel.YOLO11_NANO
        "ssd", "ssdmv2", "ssd_mobilenet_v2" -> DetectionModel.SSD_MOBILENET_V2
        "ov70", "open_vocab", "yolo_open_vocab", "high_accuracy" -> DetectionModel.YOLO_OPEN_VOCAB
        else -> DetectionModel.YOLO_OPEN_VOCAB
    }

    private fun parseDistanceFromFilename(name: String): Float? {
        val match = DIST_FILENAME_REGEX.find(name) ?: return null
        return match.groupValues.getOrNull(1)?.toFloatOrNull()?.takeIf { it.isFinite() && it > 0f }
    }

    private fun round3(v: Float): Double = if (v.isFinite()) Math.round(v * 1000.0) / 1000.0 else 0.0
    private fun round4(v: Float): Double = if (v.isFinite()) Math.round(v * 10000.0) / 10000.0 else 0.0
}

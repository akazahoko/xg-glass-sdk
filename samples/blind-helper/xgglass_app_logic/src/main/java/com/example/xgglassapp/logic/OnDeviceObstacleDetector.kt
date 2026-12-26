package com.example.xgglassapp.logic

import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.DetectedObject
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.ObjectDetector
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Fast on-device obstacle detector powered by Google ML Kit Object Detection (STREAM_MODE).
 * Estimates rough proximity from bounding-box area/height ratios and horizontal walking zone
 * so large approaching obstacles trigger immediate local audio + haptic alerts at $0 API cost.
 */
object OnDeviceObstacleDetector {
    enum class Zone {
        LEFT,
        CENTER,
        RIGHT,
    }

    data class HazardAlert(
        val message: String,
        val zone: Zone,
        val rawLabel: String,
        val areaRatio: Float,
        val heightRatio: Float,
        val trackingId: Int?,
        val isUrgent: Boolean,
    )

    data class DetectionResult(
        val latencyMs: Long,
        val objectCount: Int,
        val topHazard: HazardAlert?,
    )

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var detector: ObjectDetector? = null

    private data class HazardTrack(
        val consecutiveFrames: Int,
        val lastSeenAtMs: Long,
        val lastAlertAtMs: Long,
    )

    private val hazardTracks = mutableMapOf<String, HazardTrack>()

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private fun getOrCreateDetector(): ObjectDetector {
        detector?.let { return it }
        synchronized(this) {
            detector?.let { return it }
            val options = ObjectDetectorOptions.Builder()
                .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
                .enableMultipleObjects()
                .enableClassification()
                .build()
            return ObjectDetection.getClient(options).also { detector = it }
        }
    }

    suspend fun detect(jpegBytes: ByteArray, modelLanguage: String?): Result<DetectionResult> {
        val cantonese = LanguageHelper.isCantoneseModelLanguage(modelLanguage)
        if (jpegBytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty frame bytes"))
        }

        val startMs = System.currentTimeMillis()
        val bitmap = withContext(Dispatchers.Default) {
            BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
        } ?: return Result.failure(IllegalStateException("Failed to decode frame JPEG"))

        return try {
            val imgWidth = bitmap.width.coerceAtLeast(1)
            val imgHeight = bitmap.height.coerceAtLeast(1)
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            val client = getOrCreateDetector()

            val objects = suspendCancellableCoroutine<List<DetectedObject>> { cont ->
                client.process(inputImage)
                    .addOnSuccessListener { results ->
                        if (cont.isActive) cont.resume(results)
                    }
                    .addOnFailureListener { err ->
                        if (cont.isActive) cont.resumeWithException(err)
                    }
            }

            val candidate = selectTopHazard(objects, imgWidth, imgHeight, modelLanguage)
            val topHazard = stabilizeHazard(candidate)
            val latencyMs = System.currentTimeMillis() - startMs
            Result.success(
                DetectionResult(
                    latencyMs = latencyMs,
                    objectCount = objects.size,
                    topHazard = topHazard,
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            bitmap.recycle()
        }
    }

    private fun selectTopHazard(
        objects: List<DetectedObject>,
        imgWidth: Int,
        imgHeight: Int,
        modelLanguage: String?,
    ): HazardAlert? {
        val totalArea = (imgWidth * imgHeight).toFloat().coerceAtLeast(1f)
        var bestHazard: HazardAlert? = null
        var bestScore = 0f

        for (obj in objects) {
            val box = obj.boundingBox
            val left = box.left.coerceIn(0, imgWidth)
            val right = box.right.coerceIn(0, imgWidth)
            val top = box.top.coerceIn(0, imgHeight)
            val bottom = box.bottom.coerceIn(0, imgHeight)

            val boxW = (right - left).coerceAtLeast(0)
            val boxH = (bottom - top).coerceAtLeast(0)
            if (boxW == 0 || boxH == 0) continue

            val areaRatio = (boxW * boxH).toFloat() / totalArea
            val heightRatio = boxH.toFloat() / imgHeight.toFloat()

            // Ignore small / distant background objects
            if (areaRatio < 0.08f && heightRatio < 0.28f) continue

            val centerXRatio = ((left + right) * 0.5f) / imgWidth.toFloat()
            val zone = when {
                centerXRatio < 0.33f -> Zone.LEFT
                centerXRatio > 0.67f -> Zone.RIGHT
                else -> Zone.CENTER
            }

            val overlapsCenter = left < imgWidth * 0.65f && right > imgWidth * 0.35f
            val isUrgent = (zone == Zone.CENTER && (areaRatio >= 0.14f || heightRatio >= 0.40f)) ||
                (overlapsCenter && (areaRatio >= 0.20f || heightRatio >= 0.48f)) ||
                (areaRatio >= 0.28f || heightRatio >= 0.60f)

            if (!isUrgent) continue

            val score = (if (zone == Zone.CENTER || overlapsCenter) 2.0f else 1.0f) * areaRatio
            if (score > bestScore) {
                bestScore = score
                val rawLabel = obj.labels.maxByOrNull { it.confidence }?.text.orEmpty()
                val isVeryClose = areaRatio >= 0.25f || heightRatio >= 0.55f
                val message = formatWarning(zone, rawLabel, isVeryClose, modelLanguage)
                bestHazard = HazardAlert(
                    message = message,
                    zone = zone,
                    rawLabel = rawLabel.ifBlank { "Object" },
                    areaRatio = areaRatio,
                    heightRatio = heightRatio,
                    trackingId = obj.trackingId,
                    isUrgent = true,
                )
            }
        }
        return bestHazard
    }

    private fun stabilizeHazard(hazard: HazardAlert?): HazardAlert? {
        val now = System.currentTimeMillis()
        return synchronized(hazardTracks) {
            val staleKeys = hazardTracks.filterValues {
                now - it.lastSeenAtMs > 1_000L
            }.keys
            staleKeys.forEach(hazardTracks::remove)

            val candidate = hazard
            if (candidate == null) {
                null
            } else {
                val key = candidate.trackingId?.let { "track-$it" }
                    ?: "${candidate.rawLabel.lowercase()}-${candidate.zone.name}"
                val previous = hazardTracks[key]
                val consecutive = if (previous != null && now - previous.lastSeenAtMs <= 750L) {
                    previous.consecutiveFrames + 1
                } else {
                    1
                }
                val lastAlert = previous?.lastAlertAtMs ?: 0L
                val shouldAlert = consecutive >= 2 && now - lastAlert >= 2_500L

                hazardTracks[key] = HazardTrack(
                    consecutiveFrames = consecutive,
                    lastSeenAtMs = now,
                    lastAlertAtMs = if (shouldAlert) now else lastAlert,
                )

                if (shouldAlert) candidate else null
            }
        }
    }

    private fun formatWarning(
        zone: Zone,
        rawLabel: String,
        isVeryClose: Boolean,
        modelLanguage: String?,
    ): String {
        val cantonese = LanguageHelper.isCantoneseModelLanguage(modelLanguage)
        return if (cantonese) {
            val dir = when (zone) {
                Zone.LEFT -> "左邊"
                Zone.CENTER -> "前面"
                Zone.RIGHT -> "右邊"
            }
            val noun = when (rawLabel.lowercase()) {
                "plant" -> "植物"
                "person" -> "人"
                "bicycle", "bike" -> "單車"
                "motorcycle" -> "電單車"
                "car", "vehicle" -> "車"
                "chair" -> "椅"
                "table" -> "檯"
                "bag", "backpack", "luggage", "suitcase" -> "行李"
                else -> "障礙物"
            }
            if (isVeryClose) "${dir}好近有$noun" else "${dir}有$noun"
        } else {
            val dir = when (zone) {
                Zone.LEFT -> "on your left"
                Zone.CENTER -> "ahead"
                Zone.RIGHT -> "on your right"
            }
            val noun = when (rawLabel.lowercase()) {
                "plant" -> "Plant"
                "person" -> "Person"
                "bicycle", "bike" -> "Bike"
                "motorcycle" -> "Motorcycle"
                "car", "vehicle" -> "Vehicle"
                "chair" -> "Chair"
                "table" -> "Table"
                "bag", "backpack", "luggage", "suitcase" -> "Bag"
                else -> "Obstacle"
            }
            if (isVeryClose) "Close $noun $dir" else "$noun $dir"
        }
    }

    fun vibrateUrgent() {
        val ctx = appContext ?: return
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (!vibrator.hasVibrator()) return
            vibrator.vibrate(
                VibrationEffect.createOneShot(140L, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        }
    }

    fun close() {
        synchronized(this) {
            runCatching { detector?.close() }
            detector = null
        }
        synchronized(hazardTracks) {
            hazardTracks.clear()
        }
    }
}

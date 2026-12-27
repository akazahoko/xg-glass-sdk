package com.example.xgglassapp.logic

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.xgglass.core.DetectionModel
import com.xgglass.core.DetectionOptions
import com.xgglass.core.DetectedItem
import com.xgglass.core.GlassesClient
import com.xgglass.core.GlassesError
import com.xgglass.appcontract.UniversalAppContext
import kotlinx.coroutines.CancellationException

/**
 * Fast on-device obstacle detector powered by Google ML Kit Object Detection (STREAM_MODE).
 *
 * This is the app-level hazard layer on top of the SDK-level
 * [com.xgglass.core.GlassesClient.detectorExtraction] primitive: each frame is handed to the
 * active [GlassesClient], and the returned bounding boxes are then used to derive proximity,
 * walking-zone and urgency alerts at $0 API cost.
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

    data class ObstacleResult(
        val latencyMs: Long,
        val objectCount: Int,
        val topHazard: HazardAlert?,
    )

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var client: GlassesClient? = null

    private data class HazardTrack(
        val consecutiveFrames: Int,
        val lastSeenAtMs: Long,
        val lastAlertAtMs: Long,
    )

    private val hazardTracks = mutableMapOf<String, HazardTrack>()

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /**
     * Feed a frame to the active [GlassesClient] and derive the hazard alert.
     *
     * @param jpegBytes Encoded frame bytes (JPEG or PNG).
     * @param options Detection options (including the [DetectionModel] strategy and the
     *   minimum object sizes used when filtering out distant background objects).
     * @param client Active glasses client; its [com.xgglass.core.GlassesClient.detectorExtraction]
     *   is called with these bytes and options.
     */
    suspend fun detect(
        jpegBytes: ByteArray,
        options: DetectionOptions = DetectionOptions(model = DetectionModel.MLKIT),
        client: GlassesClient,
        ctx: UniversalAppContext,
    ): Result<ObstacleResult> {
        if (jpegBytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty frame bytes"))
        }

        val startMs = System.currentTimeMillis()
        return try {
            val sdkResult = client.detectorExtraction(jpegBytes, options)
            val objects = sdkResult.getOrNull()?.items ?: return Result.failure(
                GlassesError.Unsupported("No objects detected")
            )

            val modelLanguage = modelLanguageFromSettings(ctx.settings)
            val candidate = selectTopHazard(objects, options, modelLanguage)
            val topHazard = stabilizeHazard(candidate)
            val latencyMs = System.currentTimeMillis() - startMs
            Result.success(
                ObstacleResult(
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
            // The SDK client owns its own detector lifecycle; nothing to release here.
        }
    }

    private fun selectTopHazard(
        objects: List<DetectedItem>,
        options: DetectionOptions,
        modelLanguage: String?,
    ): HazardAlert? {
        var bestHazard: HazardAlert? = null
        var bestScore = 0f

        for (item in objects) {
            val box = item.box
            // Boxes are normalized to the frame, so ratios are direct multiplications.
            val left = box.left.coerceIn(0f, 1f)
            val right = box.right.coerceIn(0f, 1f)
            val top = box.top.coerceIn(0f, 1f)
            val bottom = box.bottom.coerceIn(0f, 1f)

            val boxW = (right - left).coerceAtLeast(0f)
            val boxH = (bottom - top).coerceAtLeast(0f)
            if (boxW == 0f || boxH == 0f) continue

            val areaRatio = boxW * boxH
            val heightRatio = boxH

            // Ignore small / distant background objects
            if (areaRatio < options.minAreaRatio && heightRatio < options.minHeightRatio) continue

            val centerXRatio = (left + right) * 0.5f
            val zone = when {
                centerXRatio < 0.33f -> Zone.LEFT
                centerXRatio > 0.67f -> Zone.RIGHT
                else -> Zone.CENTER
            }

            val overlapsCenter = left < 0.65f && right > 0.35f
            val isUrgent = (zone == Zone.CENTER && (areaRatio >= 0.14f || heightRatio >= 0.40f)) ||
                (overlapsCenter && (areaRatio >= 0.20f || heightRatio >= 0.48f)) ||
                (areaRatio >= 0.28f || heightRatio >= 0.60f)

            if (!isUrgent) continue

            val score = (if (zone == Zone.CENTER || overlapsCenter) 2.0f else 1.0f) * areaRatio
            if (score > bestScore) {
                bestScore = score
                val rawLabel = item.label.ifBlank { "Object" }
                val isVeryClose = areaRatio >= 0.25f || heightRatio >= 0.55f
                val message = formatWarning(zone, rawLabel, isVeryClose, modelLanguage)
                bestHazard = HazardAlert(
                    message = message,
                    zone = zone,
                    rawLabel = rawLabel.ifBlank { "Object" },
                    areaRatio = areaRatio,
                    heightRatio = heightRatio,
                    trackingId = item.trackingId,
                    isUrgent = true,
                )
            }
        }
        return bestHazard
    }

    private fun modelLanguageFromSettings(settings: Map<String, String>): String? =
        settings[LanguageHelper.KEY] ?: "en"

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
            client = null
        }
        synchronized(hazardTracks) {
            hazardTracks.clear()
        }
    }
}
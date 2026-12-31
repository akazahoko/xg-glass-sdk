package com.xgglass.core

/**
 * Object-detection backend/strategy selectable by the host app or user.
 *
 * - [MLKIT]: offline Google ML Kit object detector (fast, free, on-device).
 * - [VISION_AI]: online Vision LLM image analysis (OpenAI-compatible endpoint).
 * - [HYBRID]: offline ML Kit first; upgrades to Vision AI when no objects are found
 *   or the frame is unsuitable (requires [DetectionOptions.aiApiKey]).
 */
enum class DetectionModel {
    /** Offline YOLOv8n TFLite object detector (80 COCO classes). */
    YOLO,

    /** Offline curated open-vocabulary YOLO detector (70 blind-navigation classes: doors, stairs, curbs, pillars, etc.). */
    YOLO_OPEN_VOCAB,

    /** Offline EfficientDet-Lite0 INT8 TFLite object detector (fast 320px). */
    FAST_LITE,

    /** Offline EfficientDet-Lite2 INT8 TFLite object detector (448px, balanced speed & accuracy). */
    BALANCED_LITE2,

    /**
     * Offline YOLO11n INT8 TFLite object detector (80 COCO classes, 640px letterbox).
     * Newer YOLO head with higher COCO mAP than YOLOv8n at a smaller quantized footprint.
     */
    YOLO11_NANO,

    /**
     * Offline MediaPipe SSD-MobileNet-V2 FP16 object detector (80 COCO classes, 256px).
     * Lightweight anchor/score model decoded by [SsdPostProcessor.decodeRawSsd].
     */
    SSD_MOBILENET_V2,

    /** Offline Google ML Kit object detector. */
    MLKIT,

    /** Online Vision LLM (OpenAI-compatible /chat/completions endpoint). */
    VISION_AI,

    /**
     * Legacy combined strategy: tries an offline detector first, then Vision AI when no objects
     * are found. Newer host apps should select a concrete local model and enable their own
     * independent cloud-assist toggle (cloud runs in parallel with any local detector).
     */
    HYBRID,
}

/** Maps host-app offline detector choices and performance tiers to a concrete local model. */
object DetectionModelSelector {
    /** True for every on-device detector backend (no Vision AI / network dependency). */
    fun isLocalOnly(model: DetectionModel): Boolean = when (model) {
        DetectionModel.MLKIT,
        DetectionModel.YOLO,
        DetectionModel.YOLO_OPEN_VOCAB,
        DetectionModel.FAST_LITE,
        DetectionModel.BALANCED_LITE2,
        DetectionModel.YOLO11_NANO,
        DetectionModel.SSD_MOBILENET_V2,
        -> true
        DetectionModel.VISION_AI,
        DetectionModel.HYBRID,
        -> false
    }

    /**
     * Resolves the concrete on-device detector for obstacle mode from the model selection alone.
     * Cloud hybrid assist is an independent toggle (see app settings) and does not change the
     * local detector choice.
     */
    fun selectLocal(
        fallbackOfflineActive: Boolean,
        selectedDetectionModel: DetectionModel,
    ): DetectionModel = when {
        fallbackOfflineActive -> DetectionModel.BALANCED_LITE2
        isLocalOnly(selectedDetectionModel) -> selectedDetectionModel
        else -> DetectionModel.BALANCED_LITE2
    }

    /**
     * Legacy-compatible overload retained for hosts that still store the old `hybrid` strategy
     * plus a separate performance tier. Explicit local model choices always win; [perfMode]
     * only maps a legacy [DetectionModel.HYBRID] selection.
     */
    fun selectLocal(
        fallbackOfflineActive: Boolean,
        selectedDetectionModel: DetectionModel,
        perfMode: String,
    ): DetectionModel = when {
        fallbackOfflineActive -> DetectionModel.BALANCED_LITE2
        isLocalOnly(selectedDetectionModel) -> selectedDetectionModel
        selectedDetectionModel == DetectionModel.HYBRID -> when (perfMode.trim().lowercase()) {
            "fast", "fast_depth" -> DetectionModel.FAST_LITE
            "high_accuracy", "high", "oiv7", "ov" -> DetectionModel.YOLO_OPEN_VOCAB
            else -> DetectionModel.BALANCED_LITE2
        }
        else -> DetectionModel.BALANCED_LITE2
    }

    /**
     * Coarse scheduling profile derived from the selected detector. Used for depth keyframe
     * cadence and benchmark reports; there is no separate user-facing performance mode.
     */
    fun profileName(selectedDetectionModel: DetectionModel): String = when (selectedDetectionModel) {
        DetectionModel.FAST_LITE,
        DetectionModel.SSD_MOBILENET_V2,
        -> "fast"
        DetectionModel.YOLO_OPEN_VOCAB -> "high_accuracy"
        else -> "balanced"
    }

    /** Depth keyframe interval (ms) paired with each detector profile. */
    fun depthIntervalMs(selectedDetectionModel: DetectionModel): Long =
        when (profileName(selectedDetectionModel)) {
            "fast" -> 1800L
            "high_accuracy" -> 1200L
            else -> 1500L
        }
}

/**
 * Per-stage wall-clock timings (milliseconds) for one inference pipeline call.
 * Fields sum to roughly the total latency but are kept independent for profiling.
 */
data class StageTimings(
    val decodeMs: Long = 0L,
    val preprocessMs: Long = 0L,
    val inferenceMs: Long = 0L,
    val postprocessMs: Long = 0L,
) {
    val totalMs: Long get() = decodeMs + preprocessMs + inferenceMs + postprocessMs
}

/**
 * Configuration for [GlassesClient.detectorExtraction].
 *
 * @param model Which detection backend/strategy to use.
 * @param aiBaseUrl OpenAI-compatible base URL (used for [DetectionModel.VISION_AI] / [DetectionModel.HYBRID]).
 * @param aiModel Vision model name (e.g. `gemini-2.5-flash-lite`, `gpt-4o-mini`).
 * @param aiApiKey API key for the Vision LLM endpoint.
 * @param minAreaRatio Minimum fraction of the frame area an object must cover.
 * @param minHeightRatio Minimum fraction of the frame height an object must cover.
 * @param maxResults Maximum number of objects returned per frame.
 * @param languageHint Preferred output language hint passed to the Vision AI backend
 *   (`en` or `yue`/`zh`). Mirrors [OcrOptions.languageHint].
 */
data class DetectionOptions(
    val model: DetectionModel = DetectionModel.MLKIT,
    val aiBaseUrl: String = "",
    val aiModel: String = "gemini-2.5-flash-lite",
    val aiApiKey: String = "",
    val minAreaRatio: Float = 0.08f,
    val minHeightRatio: Float = 0.28f,
    val maxResults: Int = 10,
    val languageHint: String = "en",
    val confidenceThreshold: Float = 0.35f,
)

/**
 * Result of object detection on an image or video frame.
 *
 * @param items Detected objects with normalized bounding boxes.
 * @param usedModel The detection model that actually produced this result, if known.
 * @param latencyMs Total detection processing time in milliseconds, if measured.
 */
data class DetectionResult(
    val items: List<DetectedItem>,
    val usedModel: DetectionModel? = null,
    val latencyMs: Long? = null,
    /** Per-stage timing breakdown for profiling; null when unavailable. */
    val timings: StageTimings? = null,
    /** Upright source frame width/height when known, avoiding a second JPEG decode downstream. */
    val frameWidth: Int = 0,
    val frameHeight: Int = 0,
)

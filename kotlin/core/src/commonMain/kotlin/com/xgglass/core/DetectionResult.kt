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

    /** Offline Google ML Kit object detector. */
    MLKIT,

    /** Online Vision LLM (OpenAI-compatible /chat/completions endpoint). */
    VISION_AI,

    /**
     * Hybrid: tries fast offline detector (YOLO when available, else ML Kit) first;
     * upgrades to Vision AI when no objects are detected (requires [DetectionOptions.aiApiKey]).
     */
    HYBRID,
}

/** Maps host-app offline detector choices and performance tiers to a concrete local model. */
object DetectionModelSelector {
    fun selectLocal(
        fallbackOfflineActive: Boolean,
        selectedDetectionModel: DetectionModel,
        perfMode: String,
    ): DetectionModel = when {
        fallbackOfflineActive -> DetectionModel.BALANCED_LITE2
        selectedDetectionModel == DetectionModel.MLKIT -> DetectionModel.MLKIT
        selectedDetectionModel == DetectionModel.YOLO -> DetectionModel.YOLO
        perfMode == "fast_depth" -> DetectionModel.FAST_LITE
        perfMode == "high_accuracy" -> DetectionModel.YOLO_OPEN_VOCAB
        else -> DetectionModel.BALANCED_LITE2
    }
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
)
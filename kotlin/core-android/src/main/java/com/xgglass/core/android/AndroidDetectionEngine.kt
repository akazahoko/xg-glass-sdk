package com.xgglass.core.android

import com.xgglass.core.DetectionModel
import com.xgglass.core.DetectionOptions
import com.xgglass.core.DetectionResult
import com.xgglass.core.GlassesError
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.Continuation

/**
 * Shared Android object-detection engine supporting offline Google ML Kit object detection,
 * online Vision LLM image analysis, and Hybrid mode.
 *
 * Mirrors [AndroidOcrEngine] and dispatches on [com.xgglass.core.DetectionModel]:
 *
 * - [DetectionModel.YOLO11_NANO] / [DetectionModel.SSD_MOBILENET_V2]: newer lightweight on-device
 *   COCO detectors (YOLO11n INT8 and MediaPipe SSD-MobileNet-V2) with fallback chains.
 * - [DetectionModel.MLKIT]: offline Google ML Kit object detection (fast, free, on-device).
 * - [DetectionModel.VISION_AI]: online Vision LLM image analysis (OpenAI-compatible
 *   `/chat/completions` endpoint) for cloud context/hazard analysis.
 * - [DetectionModel.HYBRID]: legacy combined strategy that tries local detection first and
 *   upgrades to Vision AI when no objects are detected (requires [DetectionOptions.aiApiKey]).
 *   The Blind Helper obstacle pipeline instead treats cloud hybrid as an independent parallel
 *   toggle on top of whichever concrete local model is selected.
 *
 * The online Vision AI path returns hazard *text* from the LLM, so it reports objects it
 * cannot provide bounding boxes for; the offline ML Kit result is kept for object boxes.
 */
object AndroidDetectionEngine {
    private val suspiciousPriceRegex = Regex("""(?i)\b(?:HK[S258]|NK[S$258]|H[A-Z]\$)\s*\d""")

    suspend fun detect(
        jpegBytes: ByteArray,
        options: DetectionOptions = DetectionOptions(),
    ): Result<DetectionResult> {
        return when (options.model) {
            DetectionModel.YOLO -> runYoloOrFallback(jpegBytes, options)
            DetectionModel.YOLO_OPEN_VOCAB -> runYoloOpenVocabOrFallback(jpegBytes, options)
            DetectionModel.FAST_LITE -> runLiteOrFallback(jpegBytes, options)
            DetectionModel.BALANCED_LITE2 -> runLite2OrFallback(jpegBytes, options)
            DetectionModel.YOLO11_NANO -> runYolo11OrFallback(jpegBytes, options)
            DetectionModel.SSD_MOBILENET_V2 -> runSsdMobilenetV2OrFallback(jpegBytes, options)
            DetectionModel.MLKIT -> AndroidObjectDetector.detect(jpegBytes, options.copy(model = DetectionModel.MLKIT))
            DetectionModel.VISION_AI -> runVisionAi(jpegBytes, options, mlKitDraft = null)
            DetectionModel.HYBRID -> runHybrid(jpegBytes, options)
        }
    }

    private suspend fun runYolo11OrFallback(data: ByteArray, options: DetectionOptions): Result<DetectionResult> {
        if (AndroidYoloDetector.isYolo11Available()) {
            val yolo11 = AndroidYoloDetector.detectYolo11(data, options)
            if (yolo11.isSuccess) return yolo11
        }
        return runYoloOrFallback(data, options)
    }

    private suspend fun runSsdMobilenetV2OrFallback(data: ByteArray, options: DetectionOptions): Result<DetectionResult> {
        if (AndroidLiteObjectDetector.isSsdMobilenetV2Available()) {
            val ssd = AndroidLiteObjectDetector.detectSsdMobilenetV2(data, options)
            if (ssd.isSuccess) return ssd
        }
        return runLiteOrFallback(data, options)
    }

    private suspend fun runLite2OrFallback(data: ByteArray, options: DetectionOptions): Result<DetectionResult> {
        if (AndroidLiteObjectDetector.isLite2Available()) {
            val lite2 = AndroidLiteObjectDetector.detectLite2(data, options)
            if (lite2.isSuccess) return lite2
        }
        return runLiteOrFallback(data, options)
    }

    private suspend fun runYoloOpenVocabOrFallback(data: ByteArray, options: DetectionOptions): Result<DetectionResult> {
        if (AndroidYoloDetector.isOpenVocabAvailable()) {
            val ov = AndroidYoloDetector.detectOpenVocab(data, options)
            if (ov.isSuccess) return ov
        }
        return runYoloOrFallback(data, options)
    }

    private suspend fun runLiteOrFallback(data: ByteArray, options: DetectionOptions): Result<DetectionResult> {
        if (AndroidLiteObjectDetector.isModelAvailable()) {
            val lite = AndroidLiteObjectDetector.detect(data, options)
            if (lite.isSuccess) return lite
        }
        return runYoloOrFallback(data, options)
    }

    private suspend fun runYoloOrFallback(data: ByteArray, options: DetectionOptions): Result<DetectionResult> {
        if (AndroidYoloDetector.isModelAvailable()) {
            val yolo = AndroidYoloDetector.detect(data, options)
            if (yolo.isSuccess) return yolo
        }
        return AndroidObjectDetector.detect(data, options.copy(model = DetectionModel.MLKIT))
    }

    private suspend fun runHybrid(data: ByteArray, options: DetectionOptions): Result<DetectionResult> {
        // Offline local detector first (YOLOv8n when bundled, else ML Kit): fast, free, no network.
        val localResult = runYoloOrFallback(data, options)
        val local = localResult.getOrNull()
        if (local?.items.isNullOrEmpty()) {
            // No on-device objects: ask the cloud Vision model for context/hazard analysis.
            val aiResult = runVisionAi(data, options, mlKitDraft = null)
            return if (aiResult.isSuccess) aiResult else localResult
        }
        return localResult
    }

    private suspend fun runVisionAi(
        data: ByteArray,
        options: DetectionOptions,
        mlKitDraft: String?,
    ): Result<DetectionResult> {
        val baseUrl = options.aiBaseUrl.trim()
        val apiKey = options.aiApiKey.trim()
        if (baseUrl.isEmpty() || apiKey.isEmpty()) {
            return Result.failure(
                GlassesError.Transport("Vision AI object detection requires aiBaseUrl and aiApiKey")
            )
        }

        val cantonese = isCantonese(options.languageHint)
        val systemPrompt = if (cantonese) {
            "你係智能眼鏡實時障礙物助手。只報清晰擋路嘅實體障礙或危險（樓梯、路緣、濕滑地面、斑馬線、玻璃門、人、袋、車）。唔好估。方向以用戶視角為準：左邊、左前、正前、右前、右邊。如果暢通或唔肯定，只答「SAFE」。否則用六個字內極簡回覆：方向、約略米數（如可估）同物件，用廣東話繁體字。"
        } else {
            "You are a real-time walking obstacle detector inside smart glasses. Report only clearly visible obstacles or hazards blocking the path (stairs, curbs, wet floors, crosswalks, glass doors, person, bag, bike, vehicle). NEVER guess. Use viewer perspective plain directions: left, front left, front, front right, right. If clear or unsure, reply ONLY SAFE. Otherwise reply in 6 words or fewer: object, direction, and rough meters if visible."
        }
        val userPrompt = if (mlKitDraft != null) {
            if (cantonese) {
                "本機即時偵測初稿參考：${mlKitDraft.take(400)}。請直接以相片為準，核對準確價錢同講出精簡重點，最後提示用戶可以用語音問細節。"
            } else {
                "Draft on-device detection for reference: ${mlKitDraft.take(400)}. Verify objects/prices directly from the image and speak a concise summary."
            }
        } else {
            if (cantonese) {
                "請讀出畫面入面清晰嘅障礙物同危險，包括樓梯、路緣、濕滑地面、斑馬線、玻璃門、企或坐喺路中間嘅人、行李袋、單車/車輛。唔肯定就答 SAFE。"
            } else {
                "Read all clearly visible obstacles and hazards in this image concisely (stairs, curbs, wet floors, crosswalks, glass doors, person in the way, bags, clearly visible bikes/vehicles). If no clear obstacle is visible, say: No clear obstacle found."
            }
        }

        return VisionAiClient.analyzeImage(
            config = VisionAiClient.VisionAiConfig(
                baseUrl = baseUrl,
                model = options.aiModel,
                apiKey = apiKey,
            ),
            jpegBytes = data,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            maxTokens = 1024,
            detail = "high",
            maxWidth = 800,
            quality = 80,
            skipIfUnderBytes = 160_000,
        ).fold(
            onSuccess = { res ->
                Result.success(
                    DetectionResult(
                        items = emptyList(),
                        usedModel = DetectionModel.VISION_AI,
                        latencyMs = res.latencyMs,
                    )
                )
            },
            onFailure = { err ->
                if (err is CancellationException) throw err
                Result.failure(
                    (err as? GlassesError)
                        ?: GlassesError.Transport(err.message ?: "Vision AI object detection failed", err)
                )
            },
        )
    }

    private fun isCantonese(hint: String): Boolean =
        hint.trim().lowercase() in setOf("yue", "yue-hk", "zh", "zh-hk", "cantonese", "粵語", "廣東話", "中文")
}
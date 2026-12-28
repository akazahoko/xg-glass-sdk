package com.xgglass.core.android

import com.xgglass.core.DetectionModel
import com.xgglass.core.DetectionOptions
import com.xgglass.core.ObjectLocatorParser
import com.xgglass.core.PointedObjectResult
import kotlinx.coroutines.CancellationException

/**
 * Locates a user-requested object inside an image for targeted magnification (`enlarge_view`).
 *
 * 1) Tries the fast on-device 70-class open-vocabulary detector first (EN + Cantonese aliases).
 * 2) Falls back to Vision AI JSON bounding-box grounding when configured online.
 */
object AndroidObjectLocator {
    suspend fun locate(
        jpegBytes: ByteArray,
        targetQuery: String,
        aiConfig: VisionAiClient.VisionAiConfig? = null,
        languageHint: String = "en",
    ): Result<PointedObjectResult?> {
        val query = targetQuery.trim()
        if (jpegBytes.isEmpty() || query.isEmpty()) return Result.success(null)

        try {
            val localDet = AndroidDetectionEngine.detect(
                jpegBytes,
                DetectionOptions(
                    model = DetectionModel.YOLO_OPEN_VOCAB,
                    confidenceThreshold = 0.25f,
                    minAreaRatio = 0.01f,
                    minHeightRatio = 0.06f,
                    languageHint = languageHint,
                ),
            ).getOrNull()
            if (localDet != null && localDet.items.isNotEmpty()) {
                val match = ObjectLocatorParser.matchLocalItem(localDet.items, query)
                if (match != null) return Result.success(match)
            }

            if (aiConfig != null && aiConfig.baseUrl.isNotBlank() && aiConfig.apiKey.isNotBlank()) {
                val systemPrompt = "You are a precise object grounding assistant. Locate the requested object in the image and respond with ONLY raw JSON, no markdown or extra text. Use normalized coordinates from 0 to 1000 in [ymin, xmin, ymax, xmax] order: {\"found\":true,\"label\":\"<name>\",\"box\":[ymin,xmin,ymax,xmax]}. If not clearly visible, reply ONLY {\"found\":false}."
                val userPrompt = "Locate: $query"
                val aiRes = VisionAiClient.analyzeImage(
                    config = aiConfig,
                    jpegBytes = jpegBytes,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    maxTokens = 256,
                    detail = "high",
                    maxWidth = 800,
                )
                aiRes.onSuccess { res ->
                    val parsed = ObjectLocatorParser.parseVisionAiResponse(res.text, query)
                    return Result.success(parsed)
                }
            }
            return Result.success(null)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            return Result.failure(e)
        }
    }
}

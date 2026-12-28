package com.xgglass.core.android

import com.xgglass.core.DetectionModel
import com.xgglass.core.DetectionOptions
import com.xgglass.core.HandPointerMath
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

    /**
     * Hybrid finger-pointing locator:
     * 1) Fast offline MediaPipe Hand Landmarker + optional 70-class object snap.
     * 2) Optional online Vision AI fallback locating what the user's finger is pointing at.
     */
    suspend fun locatePointedTarget(
        jpegBytes: ByteArray,
        aiConfig: VisionAiClient.VisionAiConfig? = null,
        languageHint: String = "en",
        allowCloudFallback: Boolean = true,
    ): Result<PointedObjectResult?> {
        if (jpegBytes.isEmpty()) return Result.success(null)

        try {
            val pointer = AndroidHandPointerDetector.detectPointer(jpegBytes).getOrNull()
            if (pointer != null) {
                val localItems = AndroidDetectionEngine.detect(
                    jpegBytes,
                    DetectionOptions(
                        model = DetectionModel.YOLO_OPEN_VOCAB,
                        confidenceThreshold = 0.25f,
                        minAreaRatio = 0.01f,
                        minHeightRatio = 0.06f,
                        languageHint = languageHint,
                    ),
                ).getOrNull()?.items.orEmpty()
                return Result.success(HandPointerMath.toTargetCropBox(pointer, localItems))
            }

            if (allowCloudFallback && aiConfig != null && aiConfig.baseUrl.isNotBlank() && aiConfig.apiKey.isNotBlank()) {
                val systemPrompt = "You are a precise pointing-gesture grounding assistant. Look for a human hand or finger pointing at an object, sign, or menu item in this image. Return the bounding box of what the finger is pointing AT (not the hand itself) as ONLY raw JSON with no markdown, using normalized coordinates 0 to 1000 in [ymin, xmin, ymax, xmax] order: {\"found\":true,\"label\":\"<short name>\",\"box\":[ymin,xmin,ymax,xmax]}. If no pointing finger is visible, reply ONLY {\"found\":false}."
                val userPrompt = "Locate the exact object or text area the user's finger is pointing at."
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
                    return Result.success(ObjectLocatorParser.parseVisionAiResponse(res.text, "pointed area"))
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

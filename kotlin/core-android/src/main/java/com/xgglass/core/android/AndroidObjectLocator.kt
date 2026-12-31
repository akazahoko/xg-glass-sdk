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
 * 1) When [preferCloud] is true and Vision AI is configured online, queries Vision AI first for
 *    accurate JSON bounding-box grounding (respecting explicit `{"found": false}`).
 * 2) Falls back to the fast on-device 70-class open-vocabulary detector (EN + Cantonese aliases)
 *    when offline, [preferCloud] is false, or Vision AI encounters an error.
 */
object AndroidObjectLocator {
    private const val LOCATE_SYSTEM_PROMPT =
        "You are a precise object grounding assistant. Locate the requested object in the image and respond with ONLY raw JSON, no markdown or extra text. Use normalized coordinates from 0 to 1000 in [ymin, xmin, ymax, xmax] order: {\"found\":true,\"label\":\"<name>\",\"box\":[ymin,xmin,ymax,xmax]}. If not clearly visible, reply ONLY {\"found\":false}."

    private const val POINTER_SYSTEM_PROMPT =
        "You are a precise finger-pointing target grounding assistant. Find the human hand/finger in this image and identify the object, sign, text, or area the fingertip is pointing AT (not the hand itself). Return a tight bounding box around that pointed target as ONLY raw JSON with no markdown, using normalized coordinates 0 to 1000 in [ymin, xmin, ymax, xmax] order: {\"found\":true,\"label\":\"<short name>\",\"box\":[ymin,xmin,ymax,xmax]}. The box must cover the pointed object/area, not the finger or hand. If no pointing finger/hand is visible, reply ONLY {\"found\":false}."

    suspend fun locate(
        jpegBytes: ByteArray,
        targetQuery: String,
        aiConfig: VisionAiClient.VisionAiConfig? = null,
        languageHint: String = "en",
        preferCloud: Boolean = true,
    ): Result<PointedObjectResult?> {
        val query = targetQuery.trim()
        if (jpegBytes.isEmpty() || query.isEmpty()) return Result.success(null)

        val cloudConfig = aiConfig?.takeIf { it.baseUrl.isNotBlank() && it.apiKey.isNotBlank() }

        try {
            if (preferCloud && cloudConfig != null) {
                val aiRes = VisionAiClient.analyzeImage(
                    config = cloudConfig,
                    jpegBytes = jpegBytes,
                    systemPrompt = LOCATE_SYSTEM_PROMPT,
                    userPrompt = "Locate: $query",
                    maxTokens = 256,
                    detail = "high",
                    maxWidth = 800,
                )
                aiRes.onSuccess { res ->
                    return Result.success(ObjectLocatorParser.parseVisionAiResponse(res.text, query))
                }
                if (aiRes.exceptionOrNull() is CancellationException) {
                    throw aiRes.exceptionOrNull() as CancellationException
                }
            }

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

            if (!preferCloud && cloudConfig != null) {
                val aiRes = VisionAiClient.analyzeImage(
                    config = cloudConfig,
                    jpegBytes = jpegBytes,
                    systemPrompt = LOCATE_SYSTEM_PROMPT,
                    userPrompt = "Locate: $query",
                    maxTokens = 256,
                    detail = "high",
                    maxWidth = 800,
                )
                aiRes.onSuccess { res ->
                    return Result.success(ObjectLocatorParser.parseVisionAiResponse(res.text, query))
                }
                if (aiRes.exceptionOrNull() is CancellationException) {
                    throw aiRes.exceptionOrNull() as CancellationException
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
     * 1) When [preferCloud] and [allowCloudFallback] are true and Vision AI is configured online,
     *    queries Vision AI first (respecting explicit `{"found": false}`).
     * 2) Falls back to offline MediaPipe Hand Landmarker + optional 70-class object snap when
     *    offline, [preferCloud] is false, or Vision AI encounters an error.
     */
    suspend fun locatePointedTarget(
        jpegBytes: ByteArray,
        aiConfig: VisionAiClient.VisionAiConfig? = null,
        languageHint: String = "en",
        allowCloudFallback: Boolean = true,
        preferCloud: Boolean = true,
    ): Result<PointedObjectResult?> {
        if (jpegBytes.isEmpty()) return Result.success(null)

        val cloudConfig = if (allowCloudFallback) {
            aiConfig?.takeIf { it.baseUrl.isNotBlank() && it.apiKey.isNotBlank() }
        } else {
            null
        }

        try {
            if (preferCloud && cloudConfig != null) {
                val aiRes = VisionAiClient.analyzeImage(
                    config = cloudConfig,
                    jpegBytes = jpegBytes,
                    systemPrompt = POINTER_SYSTEM_PROMPT,
                    userPrompt = "Locate the exact object or text area the user's finger is pointing at.",
                    maxTokens = 256,
                    detail = "high",
                    maxWidth = 800,
                )
                aiRes.onSuccess { res ->
                    val parsed = ObjectLocatorParser.parseVisionAiResponse(res.text, "pointed area")
                    if (parsed != null) return Result.success(parsed)
                }
                if (aiRes.exceptionOrNull() is CancellationException) {
                    throw aiRes.exceptionOrNull() as CancellationException
                }
            }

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

            if (!preferCloud && cloudConfig != null) {
                val aiRes = VisionAiClient.analyzeImage(
                    config = cloudConfig,
                    jpegBytes = jpegBytes,
                    systemPrompt = POINTER_SYSTEM_PROMPT,
                    userPrompt = "Locate the exact object or text area the user's finger is pointing at.",
                    maxTokens = 256,
                    detail = "high",
                    maxWidth = 800,
                )
                aiRes.onSuccess { res ->
                    val parsed = ObjectLocatorParser.parseVisionAiResponse(res.text, "pointed area")
                    if (parsed != null) return Result.success(parsed)
                }
                if (aiRes.exceptionOrNull() is CancellationException) {
                    throw aiRes.exceptionOrNull() as CancellationException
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

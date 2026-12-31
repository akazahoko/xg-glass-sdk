package com.xgglass.core.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Shared SDK Vision AI HTTP client for OpenAI-compatible `/chat/completions` endpoints
 * (including HKUST GenAI Azure API, OpenAI, and DeepSeek).
 *
 * Handles JPEG downscaling/compression, `api-key` vs `Bearer` auth headers, and latency timing
 * using built-in Android APIs with zero extra Gradle dependencies.
 */
object VisionAiClient {
    data class VisionAiConfig(
        val baseUrl: String,
        val model: String,
        val apiKey: String,
    )

    data class VisionAiResponse(
        val text: String,
        val latencyMs: Long,
        val compressedBytes: Int,
        val resolvedModel: String,
    )

    fun compressJpeg(
        jpegBytes: ByteArray,
        maxWidth: Int = 640,
        quality: Int = 75,
        skipIfUnderBytes: Int = 120_000,
    ): ByteArray {
        val decoded = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
            ?: return jpegBytes
        val rotationDeg = AndroidImageProcessor.readExifRotationDegrees(jpegBytes)
        val original = if (rotationDeg != 0) {
            val matrix = Matrix().apply { postRotate(rotationDeg.toFloat()) }
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                .also { if (it !== decoded) decoded.recycle() }
        } else {
            decoded
        }
        return try {
            // Never forward an EXIF-rotated JPEG untouched: Vision AI and crop coordinates
            // must use the same upright orientation as AndroidImageProcessor.
            if (rotationDeg == 0 && original.width <= maxWidth && jpegBytes.size <= skipIfUnderBytes) {
                jpegBytes
            } else {
                val scale = maxWidth.toFloat() / original.width.coerceAtLeast(1).toFloat()
                val targetW = maxWidth.coerceAtLeast(1)
                val targetH = (original.height * scale).toInt().coerceAtLeast(1)
                val scaled = if (scale < 1f) {
                    Bitmap.createScaledBitmap(original, targetW, targetH, true)
                } else {
                    original
                }
                try {
                    val out = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    val compressed = out.toByteArray()
                    if (compressed.isNotEmpty() &&
                        (rotationDeg != 0 || compressed.size < jpegBytes.size)
                    ) {
                        compressed
                    } else {
                        jpegBytes
                    }
                } finally {
                    if (scaled !== original) {
                        scaled.recycle()
                    }
                }
            }
        } finally {
            original.recycle()
        }
    }

    private fun buildEndpointUrl(baseUrl: String): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        return if (trimmed.endsWith("/chat/completions", ignoreCase = true)) {
            trimmed
        } else {
            "$trimmed/chat/completions"
        }
    }

    private fun resolveModel(baseUrl: String, rawModel: String): String {
        val trimmed = rawModel.trim()
        if (trimmed.isEmpty()) return "gemini-2.5-flash-lite"
        if (baseUrl.contains("azure-api.net", ignoreCase = true) &&
            trimmed.equals("deepseek-flash", ignoreCase = true)
        ) {
            return "deepseek/deepseek-v4-flash"
        }
        return trimmed
    }

    suspend fun analyzeImage(
        config: VisionAiConfig,
        jpegBytes: ByteArray,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 1024,
        detail: String = "low",
        maxWidth: Int = 640,
        quality: Int = 75,
        skipIfUnderBytes: Int = 120_000,
        history: List<Pair<String, String>> = emptyList(),
    ): Result<VisionAiResponse> = withContext(Dispatchers.IO) {
        val baseUrl = config.baseUrl.trim()
        val apiKey = config.apiKey.trim()
        if (baseUrl.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("API Base URL is empty."))
        }
        if (apiKey.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("API Key is empty."))
        }

        val endpointUrl = buildEndpointUrl(baseUrl)
        val resolvedModel = resolveModel(baseUrl, config.model)
        val compressed = compressJpeg(
            jpegBytes = jpegBytes,
            maxWidth = maxWidth,
            quality = quality,
            skipIfUnderBytes = skipIfUnderBytes,
        )
        val base64Image = Base64.encodeToString(compressed, Base64.NO_WRAP)

        val firstUserText = if (history.isEmpty()) userPrompt else history[0].first
        val payload = JSONObject().apply {
            put("model", resolvedModel)
            put("max_tokens", maxTokens)
            put("temperature", 0.2)
            put(
                "messages",
                JSONArray().apply {
                    put(
                        JSONObject().apply {
                            put("role", "system")
                            put("content", systemPrompt)
                        }
                    )
                    put(
                        JSONObject().apply {
                            put("role", "user")
                            put(
                                "content",
                                JSONArray().apply {
                                    put(
                                        JSONObject().apply {
                                            put("type", "text")
                                            put("text", firstUserText)
                                        }
                                    )
                                    put(
                                        JSONObject().apply {
                                            put("type", "image_url")
                                            put(
                                                "image_url",
                                                JSONObject().apply {
                                                    put("url", "data:image/jpeg;base64,$base64Image")
                                                    put("detail", detail)
                                                }
                                            )
                                        }
                                    )
                                }
                            )
                        }
                    )
                    if (history.isNotEmpty()) {
                        put(
                            JSONObject().apply {
                                put("role", "assistant")
                                put("content", history[0].second)
                            }
                        )
                        for (i in 1 until history.size) {
                            put(
                                JSONObject().apply {
                                    put("role", "user")
                                    put("content", history[i].first)
                                }
                            )
                            put(
                                JSONObject().apply {
                                    put("role", "assistant")
                                    put("content", history[i].second)
                                }
                            )
                        }
                        put(
                            JSONObject().apply {
                                put("role", "user")
                                put("content", userPrompt)
                            }
                        )
                    }
                }
            )
        }

        var conn: HttpURLConnection? = null
        try {
            val startMs = System.currentTimeMillis()
            conn = (URL(endpointUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 30_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                if (endpointUrl.contains("azure-api.net", ignoreCase = true)) {
                    setRequestProperty("api-key", apiKey)
                } else {
                    setRequestProperty("Authorization", "Bearer $apiKey")
                }
            }

            conn.outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
            }

            val statusCode = conn.responseCode
            val stream = if (statusCode in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val latencyMs = System.currentTimeMillis() - startMs

            if (statusCode !in 200..299) {
                val snippet = body.replace("\n", " ").take(300)
                return@withContext Result.failure(
                    IllegalStateException("HTTP $statusCode: $snippet")
                )
            }

            val json = JSONObject(body)
            val choices = json.optJSONArray("choices")
                ?: return@withContext Result.failure(
                    IllegalStateException("Missing choices in AI response: ${body.replace("\n", " ").take(200)}")
                )
            if (choices.length() == 0) {
                return@withContext Result.failure(
                    IllegalStateException("Empty choices in AI response: ${body.replace("\n", " ").take(200)}")
                )
            }
            val firstChoice = choices.getJSONObject(0)
            val finishReason = firstChoice.optString("finish_reason").ifBlank { "unknown" }
            val message = firstChoice.optJSONObject("message")
                ?: return@withContext Result.failure(
                    IllegalStateException("Missing message in AI response (finish_reason=$finishReason).")
                )
            val text = extractContentText(message.opt("content")).trim()
            if (text.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("AI returned empty text (finish_reason=$finishReason).")
                )
            }

            Result.success(
                VisionAiResponse(
                    text = text,
                    latencyMs = latencyMs,
                    compressedBytes = compressed.size,
                    resolvedModel = resolvedModel,
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    private fun extractContentText(content: Any?): String {
        return when (content) {
            is String -> content
            is JSONArray -> buildString {
                for (i in 0 until content.length()) {
                    val part = content.optJSONObject(i) ?: continue
                    if (part.optString("type") == "text") {
                        append(part.optString("text"))
                    }
                }
            }
            else -> content?.toString().orEmpty()
        }
    }
}

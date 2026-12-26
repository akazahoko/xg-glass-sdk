package com.xgglass.core

/**
 * OCR backend/strategy selectable by the host app or user.
 */
enum class OcrModel {
    /** Offline Google ML Kit Chinese + Latin recognizer (fast, free). */
    MLKIT_CHINESE,

    /** Offline Google ML Kit Latin recognizer (fast, free, English/Latin). */
    MLKIT_LATIN,

    /** Online Vision LLM (OpenAI-compatible /chat/completions endpoint). */
    VISION_AI,

    /**
     * Hybrid: tries fast offline ML Kit first; upgrades to Vision AI when no text
     * is found, text exceeds [OcrOptions.maxSummaryChars], or noisy price patterns
     * are detected (requires [OcrOptions.aiApiKey]).
     */
    HYBRID,
}

/**
 * Configuration for [GlassesClient.ocrExtract].
 *
 * @param model Which OCR backend/strategy to use.
 * @param aiBaseUrl OpenAI-compatible base URL (used for [OcrModel.VISION_AI] / [OcrModel.HYBRID]).
 * @param aiModel Vision model name (e.g. `gemini-2.5-flash-lite`, `gpt-4o-mini`).
 * @param aiApiKey API key for the Vision LLM endpoint.
 * @param languageHint Preferred output language (`en` or `yue`/`zh`).
 * @param maxSummaryChars Threshold above which [OcrModel.HYBRID] upgrades to Vision AI summary.
 */
data class OcrOptions(
    val model: OcrModel = OcrModel.MLKIT_CHINESE,
    val aiBaseUrl: String = "",
    val aiModel: String = "gemini-2.5-flash-lite",
    val aiApiKey: String = "",
    val languageHint: String = "en",
    val maxSummaryChars: Int = 150,
)

/**
 * Result of optical character recognition.
 *
 * @param text Extracted text content
 * @param language Detected language (ISO 639-1 or ISO 639-2 code)
 * @param usedModel The OCR model that actually produced this result, if known.
 * @param latencyMs Total OCR processing time in milliseconds, if measured.
 */
data class OcrResult(
    val text: String,
    val language: String,
    val usedModel: OcrModel? = null,
    val latencyMs: Long? = null,
)

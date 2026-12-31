package com.xgglass.core

/**
 * Normalizes the single "assist language" setting shared by the model prompt, speech
 * recognition, TTS voice, and OCR language hint.
 *
 * Apps persist their own setting value (friendly labels or raw tokens), so this helper accepts
 * any of the common English / Cantonese / Traditional Chinese spellings and maps them to a
 * consistent branch and platform language tag.
 */
object AssistLanguage {
    private val CANTONESE_TOKENS = setOf(
        "yue", "yue-hk", "zh", "zh-hk", "zh-hant", "zh-hant-hk",
        "cantonese", "cantonese-hk", "粵語", "廣東話", "中文",
    )

    private val ENGLISH_TOKENS = setOf(
        "en", "en-us", "en-gb", "en-au", "en-za", "en-ca", "english",
    )

    /** True when [modelLanguage] should use the Hong Kong Cantonese (Traditional Chinese) branch. */
    fun isCantonese(modelLanguage: String?): Boolean {
        val value = modelLanguage?.trim()?.lowercase() ?: "en"
        return value in CANTONESE_TOKENS
    }

    /** True when [modelLanguage] should use the English branch. */
    fun isEnglish(modelLanguage: String?): Boolean {
        val value = modelLanguage?.trim()?.lowercase() ?: "en"
        return value in ENGLISH_TOKENS
    }

    /** Recognition language tag for AndroidSpeechRecognizer. */
    fun recognitionLanguageTag(modelLanguage: String?): String =
        if (isCantonese(modelLanguage)) "yue-Hant-HK" else "en-US"

    /** TTS language tag for AndroidMultilingualTts / AudioSource.Tts. */
    fun ttsLanguageTag(modelLanguage: String?): String =
        if (isCantonese(modelLanguage)) "yue-HK" else "en-US"

    /** OCR/vision language hint (`yue` or `en`). */
    fun ocrLanguageHint(modelLanguage: String?): String =
        if (isCantonese(modelLanguage)) "yue" else "en"
}

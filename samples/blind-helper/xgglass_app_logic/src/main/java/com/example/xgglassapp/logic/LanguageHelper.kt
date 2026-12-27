package com.example.xgglassapp.logic

/**
 * Helpers for the single "model language" setting.
 *
 * The model and the spoken response share one setting ([blind_helper_language], see
 * [com.example.xgglassapp.SettingsManager]). These helpers normalize whatever the user typed
 * (the UI shows friendly labels but persists the raw token) so that the model prompt, the
 * OCR language hint, the spoken response voice and the recognition language all agree.
 */
object LanguageHelper {
    /**
     * The raw value stored by [com.example.xgglassapp.SettingsManager].
     * Defaults to "en", which is the default declared by
     * [com.example.xgglassapp.logic.BlindHelperEntry.userSettings].
     */
    const val KEY = "blind_helper_language"

    /**
     * Is this the model language used for the Hong Kong Cantonese (Traditional Chinese)
     * branch of the app?
     */
    fun isCantoneseModelLanguage(modelLanguage: String?): Boolean {
        val value = modelLanguage?.trim()?.lowercase() ?: "en"
        return value in listOf("yue", "yue-hk", "zh", "zh-hk", "cantonese", "zh-hant-hk",
            "cantonese-hk", "粵語", "廣東話", "中文")
    }

    /** Is this the model language used for the English branch of the app? */
    fun isEnglishModelLanguage(modelLanguage: String?): Boolean {
        val value = modelLanguage?.trim()?.lowercase() ?: "en"
        return value in listOf("en", "en-us", "en-gb", "en-au", "en-za", "en-ca", "english")
    }

    /**
     * Recognition language tag for [com.xgglass.core.android.AndroidSpeechRecognizer].
     */
    fun recognitionLanguage(modelLanguage: String?): String =
        if (isCantoneseModelLanguage(modelLanguage)) "yue-Hant-HK" else "en-US"

    /**
     * TTS language tag for [com.xgglass.core.android.AndroidMultilingualTts] and
     * [com.xgglass.core.AudioSource.Tts].
     */
    fun ttsLanguageTag(modelLanguage: String?): String =
        if (isCantoneseModelLanguage(modelLanguage)) "yue-HK" else "en-US"

    /**
     * OCR language hint for [com.example.xgglassapp.logic.BlindHelperEntry].
     */
    fun ocrLanguageHint(modelLanguage: String?): String =
        if (isCantoneseModelLanguage(modelLanguage)) "yue" else "en"
}
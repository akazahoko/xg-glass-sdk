package com.example.xgglassapp

import android.content.Context
import android.content.SharedPreferences
import com.xgglass.core.AssistLanguage
import java.util.Locale

/**
 * Centralized settings manager - the single source of truth for every settings value in the app.
 *
 * All components (settings UI, tools, functions) read and write through this class. Nothing else
 * touches SharedPreferences for settings.
 *
 * Storage keys are the canonical keys published by the xg.glass SDK contract, so that the same
 * configuration is shared by the settings UI and by the logic module ([BlindHelperEntry]) which
 * consumes it via [UniversalAppContext.settings]. Keeping one namespace here means there is no
 * duplicated or mismatched settings layer between "settings", "tools" and "functions".
 *
 * Defaults below match the ones declared by [com.example.xgglassapp.logic.BlindHelperEntry.userSettings],
 * so the settings UI and the logic agree on what an unset value is.
 *
 * Canonical keys (see [com.xgglass.appcontract.AIApiSettings] and
 * [com.example.xgglassapp.logic.BlindHelperEntry]):
 *  - ai_api_base_url      (was "api_url")
 *  - ai_api_model         (was "model")
 *  - ai_api_key           (was "api_key")
 *  - blind_helper_language   (was "language" / "response_language")
 *  - blind_helper_ocr_model  (was "ocr_model")
 *  - blind_helper_detection_model  (was "ocr_model" for obstacle mode)
 *  - selected_device, ray_neo_ip, rokid_secret (unchanged)
 *
 * The model language and the TTS response language are the same value:
 * [blind_helper_language]. TTS voice selection reads this one setting, so the
 * settings UI, the tools and the logic module can never disagree about the
 * language the model and the spoken response use.
 */
class SettingsManager(private val context: Context) {
    private val sharedPreferences: SharedPreferences =
        context.getSharedPreferences("blind_helper_settings", Context.MODE_PRIVATE)

    // ---------------------------------------------------------------------
    // AI API settings (shared with the logic module)
    // ---------------------------------------------------------------------
    fun getApiUrl(): String {
        return sharedPreferences.getString("ai_api_base_url", DEFAULT_AI_BASE_URL)
            ?: DEFAULT_AI_BASE_URL
    }

    fun setApiUrl(url: String) {
        sharedPreferences.edit().putString("ai_api_base_url", url).apply()
    }

    fun getApiKey(): String {
        return sharedPreferences.getString("ai_api_key", "") ?: ""
    }

    fun setApiKey(key: String) {
        sharedPreferences.edit().putString("ai_api_key", key).apply()
    }

    fun getModel(): String {
        return sharedPreferences.getString("ai_api_model", DEFAULT_MODEL)
            ?: DEFAULT_MODEL
    }

    fun setModel(model: String) {
        sharedPreferences.edit().putString("ai_api_model", model).apply()
    }

    // ---------------------------------------------------------------------
    // Language / OCR settings (shared with the logic module)
    // ---------------------------------------------------------------------
    fun getUiLanguage(): String {
        return sharedPreferences.getString(UI_LANGUAGE, DEFAULT_UI_LANGUAGE)
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it == "zh" || it == "en" }
            ?: DEFAULT_UI_LANGUAGE
    }

    fun setUiLanguage(lang: String) {
        val normalized = if (lang.trim().equals("zh", ignoreCase = true)) "zh" else "en"
        val speechLanguage = if (normalized == "zh") "yue" else "en"
        sharedPreferences.edit()
            .putString(UI_LANGUAGE, normalized)
            .putString(LANGUAGE, speechLanguage)
            .apply()
    }

    fun getThemeMode(): String {
        val raw = sharedPreferences.getString(THEME_MODE, DEFAULT_THEME_MODE)
            ?.trim()
            ?.lowercase(Locale.ROOT)
        return when (raw) {
            "light", "dark" -> raw
            else -> "auto"
        }
    }

    fun setThemeMode(mode: String) {
        val normalized = when (mode.trim().lowercase(Locale.ROOT)) {
            "light" -> "light"
            "dark" -> "dark"
            else -> "auto"
        }
        sharedPreferences.edit().putString(THEME_MODE, normalized).apply()
    }

    /**
     * Speech / AI language is unified with the UI language: Chinese UI uses Cantonese
     * (Traditional Chinese) speech and English UI uses English speech.
     */
    fun getLanguage(): String = if (getUiLanguage() == "zh") "yue" else "en"

    fun setLanguage(language: String) {
        val normalized = if (isChineseLanguage(language)) "zh" else "en"
        val speechLanguage = if (normalized == "zh") "yue" else "en"
        sharedPreferences.edit()
            .putString(UI_LANGUAGE, normalized)
            .putString(LANGUAGE, speechLanguage)
            .apply()
    }

    fun getOcrModel(): String {
        return sharedPreferences.getString("blind_helper_ocr_model", DEFAULT_OCR_MODEL)
            ?: DEFAULT_OCR_MODEL
    }

    fun setOcrModel(ocrModel: String) {
        sharedPreferences.edit().putString("blind_helper_ocr_model", ocrModel).apply()
    }

    // ---------------------------------------------------------------------
    // Object-detection model + independent hybrid cloud assist
    // (shared with the logic module)
    // ---------------------------------------------------------------------
    fun getDetectionModel(): String {
        val raw = sharedPreferences.getString(DETECTION_MODEL, null)
            ?.trim()
            ?.lowercase(Locale.ROOT)
        if (raw == null || raw == "hybrid" || raw.isBlank()) {
            // Legacy migration: old `hybrid` + performance tier decides the concrete local model.
            return legacyLocalModelFor(getPerfMode())
        }
        return raw
    }

    fun setDetectionModel(detectionModel: String) {
        val normalized = detectionModel.trim().lowercase(Locale.ROOT)
        sharedPreferences.edit().putString(DETECTION_MODEL, normalized).apply()
    }

    /**
     * Whether cloud Vision AI runs in parallel with the selected local detector.
     * Legacy installs that stored `hybrid` as a model default to enabled; explicit local
     * installs default to disabled until the user turns the switch on.
     */
    fun getHybridCloudEnabled(): Boolean {
        val stored = sharedPreferences.getString(HYBRID_CLOUD, null)
        if (stored != null) return stored.equals("true", ignoreCase = true)
        val raw = sharedPreferences.getString(DETECTION_MODEL, null)
            ?.trim()
            ?.lowercase(Locale.ROOT)
        return raw == null || raw == "hybrid"
    }

    fun setHybridCloudEnabled(enabled: Boolean) {
        sharedPreferences.edit().putString(HYBRID_CLOUD, if (enabled) "true" else "false").apply()
    }

    /** Legacy performance key kept only for migrating old `hybrid` installs. */
    fun getPerfMode(): String {
        return sharedPreferences.getString(PERF_MODE, DEFAULT_PERF_MODE) ?: DEFAULT_PERF_MODE
    }

    fun setPerfMode(perfMode: String) {
        sharedPreferences.edit().putString(PERF_MODE, perfMode).apply()
    }

    private fun legacyLocalModelFor(perfMode: String): String = when (perfMode.trim().lowercase(Locale.ROOT)) {
        "fast", "fast_depth" -> "lite0"
        "high_accuracy", "high", "oiv7", "ov" -> "ov70"
        else -> "lite2"
    }

    fun getObstacleSensitivity(): Float {
        val raw = sharedPreferences.getString(OBSTACLE_SENSITIVITY, DEFAULT_OBSTACLE_SENSITIVITY)
            ?.toFloatOrNull()
            ?: 1.0f
        return raw.coerceIn(0.5f, 2.0f)
    }

    fun setObstacleSensitivity(value: Float) {
        val clamped = value.coerceIn(0.5f, 2.0f)
        sharedPreferences.edit().putString(OBSTACLE_SENSITIVITY, "%.1f".format(Locale.US, clamped)).apply()
    }

    fun getEnlargeFilter(): String {
        return sharedPreferences.getString(ENLARGE_FILTER, DEFAULT_ENLARGE_FILTER)
            ?: DEFAULT_ENLARGE_FILTER
    }

    fun setEnlargeFilter(filter: String) {
        sharedPreferences.edit().putString(ENLARGE_FILTER, filter).apply()
    }

    fun getWakeWordEnabled(): Boolean {
        return sharedPreferences.getString(WAKE_WORD_ENABLED, DEFAULT_WAKE_WORD_ENABLED)
            ?.equals("true", ignoreCase = true) == true
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        sharedPreferences.edit().putString(WAKE_WORD_ENABLED, if (enabled) "true" else "false").apply()
    }

    fun getSpeechRate(): Float {
        val raw = sharedPreferences.getString(SPEECH_RATE, DEFAULT_SPEECH_RATE)
            ?.toFloatOrNull()
            ?: 1.0f
        return raw.coerceIn(0.8f, 2.0f)
    }

    fun setSpeechRate(value: Float) {
        val clamped = value.coerceIn(0.8f, 2.0f)
        sharedPreferences.edit().putString(SPEECH_RATE, "%.1f".format(Locale.US, clamped)).apply()
    }

    fun getVerbosity(): String {
        return sharedPreferences.getString(VERBOSITY, DEFAULT_VERBOSITY)
            ?: DEFAULT_VERBOSITY
    }

    fun setVerbosity(value: String) {
        sharedPreferences.edit().putString(VERBOSITY, value).apply()
    }

    fun getVoiceGender(): String {
        val raw = sharedPreferences.getString(VOICE_GENDER, DEFAULT_VOICE_GENDER)
            ?.trim()
            ?.lowercase(Locale.ROOT)
        return if (raw == "male") "male" else "female"
    }

    fun setVoiceGender(gender: String) {
        val normalized = if (gender.trim().equals("male", ignoreCase = true)) "male" else "female"
        sharedPreferences.edit().putString(VOICE_GENDER, normalized).apply()
    }

    fun getEarconsEnabled(): Boolean {
        return sharedPreferences.getString(EARCONS_ENABLED, DEFAULT_EARCONS_ENABLED)
            ?.equals("true", ignoreCase = true) ?: true
    }

    fun setEarconsEnabled(enabled: Boolean) {
        sharedPreferences.edit().putString(EARCONS_ENABLED, if (enabled) "true" else "false").apply()
    }

    fun getVolumeShortcutsEnabled(): Boolean {
        return sharedPreferences.getString(VOLUME_SHORTCUTS, DEFAULT_VOLUME_SHORTCUTS)
            ?.equals("true", ignoreCase = true) ?: true
    }

    fun setVolumeShortcutsEnabled(enabled: Boolean) {
        sharedPreferences.edit().putString(VOLUME_SHORTCUTS, if (enabled) "true" else "false").apply()
    }

    fun getOfflineFallbackEnabled(): Boolean {
        return sharedPreferences.getString(OFFLINE_FALLBACK, DEFAULT_OFFLINE_FALLBACK)
            ?.equals("true", ignoreCase = true) ?: true
    }

    fun setOfflineFallbackEnabled(enabled: Boolean) {
        sharedPreferences.edit().putString(OFFLINE_FALLBACK, if (enabled) "true" else "false").apply()
    }

    fun getPowerSaverEnabled(): Boolean {
        return sharedPreferences.getString(POWER_SAVER, DEFAULT_POWER_SAVER)
            ?.equals("true", ignoreCase = true) ?: true
    }

    fun setPowerSaverEnabled(enabled: Boolean) {
        sharedPreferences.edit().putString(POWER_SAVER, if (enabled) "true" else "false").apply()
    }

    fun getAutoConnectEnabled(): Boolean {
        return sharedPreferences.getString(AUTO_CONNECT, DEFAULT_AUTO_CONNECT)
            ?.equals("true", ignoreCase = true) == true
    }

    fun setAutoConnectEnabled(enabled: Boolean) {
        sharedPreferences.edit().putString(AUTO_CONNECT, if (enabled) "true" else "false").apply()
    }

    fun getQuietObstacleEnabled(): Boolean {
        return sharedPreferences.getString(QUIET_OBSTACLE, DEFAULT_QUIET_OBSTACLE)
            ?.equals("true", ignoreCase = true) == true
    }

    fun setQuietObstacleEnabled(enabled: Boolean) {
        sharedPreferences.edit().putString(QUIET_OBSTACLE, if (enabled) "true" else "false").apply()
    }

    fun getDocFramingEnabled(): Boolean {
        return sharedPreferences.getString(DOC_FRAMING, DEFAULT_DOC_FRAMING)
            ?.equals("true", ignoreCase = true) == true
    }

    fun setDocFramingEnabled(enabled: Boolean) {
        sharedPreferences.edit().putString(DOC_FRAMING, if (enabled) "true" else "false").apply()
    }

    fun getUserHeightCm(): Int {
        val raw = sharedPreferences.getString(USER_HEIGHT_CM, DEFAULT_USER_HEIGHT_CM)
            ?.trim()?.toIntOrNull() ?: 170
        return raw.coerceIn(100, 220)
    }

    fun setUserHeightCm(heightCm: Int) {
        sharedPreferences.edit().putString(USER_HEIGHT_CM, heightCm.coerceIn(100, 220).toString()).apply()
    }

    fun getCameraPosition(): String {
        val raw = sharedPreferences.getString(CAMERA_POSITION, DEFAULT_CAMERA_POSITION)
            ?.trim()?.lowercase(Locale.ROOT)
        return when (raw) {
            "phone_chest", "glasses" -> raw
            else -> "auto"
        }
    }

    fun setCameraPosition(position: String) {
        val normalized = when (position.trim().lowercase(Locale.ROOT)) {
            "phone_chest" -> "phone_chest"
            "glasses" -> "glasses"
            else -> "auto"
        }
        sharedPreferences.edit().putString(CAMERA_POSITION, normalized).apply()
    }

    fun getCameraPitchOffsetDeg(): Float {
        val raw = sharedPreferences.getString(CAMERA_PITCH_OFFSET, DEFAULT_CAMERA_PITCH_OFFSET)
            ?.trim()?.toFloatOrNull() ?: 0f
        return if (raw.isFinite()) raw.coerceIn(-30f, 30f) else 0f
    }

    fun setCameraPitchOffsetDeg(offsetDeg: Float) {
        val clamped = if (offsetDeg.isFinite()) offsetDeg.coerceIn(-30f, 30f) else 0f
        sharedPreferences.edit().putString(CAMERA_PITCH_OFFSET, "%.1f".format(Locale.US, clamped)).apply()
    }

    // ---------------------------------------------------------------------
    // Device / misc settings (app-local)
    // ---------------------------------------------------------------------
    fun getSelectedDevice(): String {
        return sharedPreferences.getString("selected_device", "RayNeo X Air (ray-neo-3)")
            ?: "RayNeo X Air (ray-neo-3)"
    }

    fun setSelectedDevice(device: String) {
        sharedPreferences.edit().putString("selected_device", device).apply()
    }

    fun getRayNeoIp(): String {
        return sharedPreferences.getString("ray_neo_ip", "") ?: ""
    }

    fun setRayNeoIp(ip: String) {
        sharedPreferences.edit().putString("ray_neo_ip", ip).apply()
    }

    fun getRokidSecret(): String {
        return sharedPreferences.getString("rokid_secret", "") ?: ""
    }

    fun setRokidSecret(secret: String) {
        sharedPreferences.edit().putString("rokid_secret", secret).apply()
    }

    private fun isChineseLanguage(language: String): Boolean =
        AssistLanguage.isCantonese(language)

    // ---------------------------------------------------------------------
    // Defaults, mirrored from BlindHelperEntry.userSettings()
    // ---------------------------------------------------------------------
    private companion object {
        /** Canonical keys - these are what [UniversalAppContext.settings] must be keyed by. */
        const val AI_BASE_URL = "ai_api_base_url"
        const val AI_MODEL = "ai_api_model"
        const val AI_KEY = "ai_api_key"
        const val UI_LANGUAGE = "blind_helper_ui_language"
        const val THEME_MODE = "blind_helper_theme_mode"
        const val LANGUAGE = "blind_helper_language"
        const val OCR_MODEL = "blind_helper_ocr_model"
        const val DETECTION_MODEL = "blind_helper_detection_model"
        const val HYBRID_CLOUD = "blind_helper_hybrid_cloud"
        const val PERF_MODE = "blind_helper_perf_mode"
        const val OBSTACLE_SENSITIVITY = "blind_helper_obstacle_sensitivity"
        const val ENLARGE_FILTER = "blind_helper_enlarge_filter"
        const val WAKE_WORD_ENABLED = "blind_helper_wake_word"
        const val SPEECH_RATE = "blind_helper_speech_rate"
        const val VERBOSITY = "blind_helper_verbosity"
        const val VOICE_GENDER = "blind_helper_voice_gender"
        const val EARCONS_ENABLED = "blind_helper_earcons"
        const val VOLUME_SHORTCUTS = "blind_helper_volume_shortcuts"
        const val OFFLINE_FALLBACK = "blind_helper_offline_fallback"
        const val POWER_SAVER = "blind_helper_power_saver"
        const val AUTO_CONNECT = "blind_helper_auto_connect"
        const val QUIET_OBSTACLE = "blind_helper_quiet_obstacle"
        const val DOC_FRAMING = "blind_helper_doc_framing"
        const val USER_HEIGHT_CM = "blind_helper_user_height_cm"
        const val CAMERA_POSITION = "blind_helper_camera_position"
        const val CAMERA_PITCH_OFFSET = "blind_helper_camera_pitch_offset"

        /** Default values - these match [com.example.xgglassapp.logic.BlindHelperEntry.userSettings]. */
        const val DEFAULT_AI_BASE_URL = "https://hkust.azure-api.net/hkust-genai/v1/"
        const val DEFAULT_MODEL = "gemini-2.5-flash-lite"
        const val DEFAULT_AI_KEY = ""
        const val DEFAULT_UI_LANGUAGE = "en"
        const val DEFAULT_THEME_MODE = "auto"
        const val DEFAULT_LANGUAGE = "en"
        const val DEFAULT_OCR_MODEL = "hybrid"
        const val DEFAULT_DETECTION_MODEL = "lite2"
        const val DEFAULT_PERF_MODE = "balanced"
        const val DEFAULT_OBSTACLE_SENSITIVITY = "1.0"
        const val DEFAULT_ENLARGE_FILTER = "sharpen"
        const val DEFAULT_WAKE_WORD_ENABLED = "false"
        const val DEFAULT_SPEECH_RATE = "1.0"
        const val DEFAULT_VERBOSITY = "normal"
        const val DEFAULT_VOICE_GENDER = "female"
        const val DEFAULT_EARCONS_ENABLED = "true"
        const val DEFAULT_VOLUME_SHORTCUTS = "true"
        const val DEFAULT_OFFLINE_FALLBACK = "true"
        const val DEFAULT_POWER_SAVER = "true"
        const val DEFAULT_AUTO_CONNECT = "false"
        const val DEFAULT_QUIET_OBSTACLE = "false"
        const val DEFAULT_DOC_FRAMING = "false"
        const val DEFAULT_USER_HEIGHT_CM = "170"
        const val DEFAULT_CAMERA_POSITION = "auto"
        const val DEFAULT_CAMERA_PITCH_OFFSET = "0"
    }

    // ---------------------------------------------------------------------
    // Load all settings as a map for easy access
    //
    // The returned map is keyed by the canonical keys consumed by
    // [com.example.xgglassapp.logic.BlindHelperEntry] via [UniversalAppContext.settings],
    // so hosts can hand it straight to commands without re-keying or duplicating
    // the configuration.
    // ---------------------------------------------------------------------
    fun getAllSettings(): Map<String, String> {
        val settings = mutableMapOf<String, String>()

        settings[AI_BASE_URL] = getApiUrl()
        settings[AI_MODEL] = getModel()
        settings[AI_KEY] = getApiKey()
        settings[UI_LANGUAGE] = getUiLanguage()
        settings[THEME_MODE] = getThemeMode()
        settings[LANGUAGE] = getLanguage()
        settings[OCR_MODEL] = getOcrModel()
        settings[DETECTION_MODEL] = getDetectionModel()
        settings[HYBRID_CLOUD] = getHybridCloudEnabled().toString()
        settings[OBSTACLE_SENSITIVITY] = "%.1f".format(Locale.US, getObstacleSensitivity())
        settings[ENLARGE_FILTER] = getEnlargeFilter()
        settings[WAKE_WORD_ENABLED] = getWakeWordEnabled().toString()
        settings[SPEECH_RATE] = "%.1f".format(Locale.US, getSpeechRate())
        settings[VERBOSITY] = getVerbosity()
        settings[VOICE_GENDER] = getVoiceGender()
        settings[EARCONS_ENABLED] = getEarconsEnabled().toString()
        settings[VOLUME_SHORTCUTS] = getVolumeShortcutsEnabled().toString()
        settings[OFFLINE_FALLBACK] = getOfflineFallbackEnabled().toString()
        settings[POWER_SAVER] = getPowerSaverEnabled().toString()
        settings[AUTO_CONNECT] = getAutoConnectEnabled().toString()
        settings[QUIET_OBSTACLE] = getQuietObstacleEnabled().toString()
        settings[DOC_FRAMING] = getDocFramingEnabled().toString()
        settings[USER_HEIGHT_CM] = getUserHeightCm().toString()
        settings[CAMERA_POSITION] = getCameraPosition()
        settings[CAMERA_PITCH_OFFSET] = "%.1f".format(Locale.US, getCameraPitchOffsetDeg())

        settings["selected_device"] = getSelectedDevice()
        settings["ray_neo_ip"] = getRayNeoIp()
        settings["rokid_secret"] = getRokidSecret()

        return settings
    }

    // Save all settings from a map
    fun saveAllSettings(settings: Map<String, String>) {
        val editor = sharedPreferences.edit()

        settings.forEach { (key, value) ->
            when (key) {
                AI_BASE_URL -> editor.putString(AI_BASE_URL, value)
                AI_MODEL -> editor.putString(AI_MODEL, value)
                AI_KEY -> editor.putString(AI_KEY, value)
                UI_LANGUAGE -> {
                    val normalized = if (value.trim().equals("zh", ignoreCase = true)) "zh" else "en"
                    editor.putString(UI_LANGUAGE, normalized)
                    editor.putString(LANGUAGE, if (normalized == "zh") "yue" else "en")
                }
                THEME_MODE -> editor.putString(
                    THEME_MODE,
                    when (value.trim().lowercase(Locale.ROOT)) {
                        "light" -> "light"
                        "dark" -> "dark"
                        else -> "auto"
                    },
                )
                LANGUAGE -> {
                    val normalized = if (isChineseLanguage(value)) "zh" else "en"
                    editor.putString(UI_LANGUAGE, normalized)
                    editor.putString(LANGUAGE, if (normalized == "zh") "yue" else "en")
                }
                OCR_MODEL -> editor.putString(OCR_MODEL, value)
                DETECTION_MODEL -> {
                    val normalized = value.trim().lowercase(Locale.ROOT)
                    // Preserve a legacy "hybrid" token only if an old caller sends it; the UI
                    // writes concrete local tokens from now on.
                    editor.putString(DETECTION_MODEL, normalized)
                }
                HYBRID_CLOUD -> editor.putString(HYBRID_CLOUD, value.trim())
                PERF_MODE -> editor.putString(PERF_MODE, value)
                OBSTACLE_SENSITIVITY -> editor.putString(OBSTACLE_SENSITIVITY, value)
                ENLARGE_FILTER -> editor.putString(ENLARGE_FILTER, value)
                WAKE_WORD_ENABLED -> editor.putString(WAKE_WORD_ENABLED, value)
                SPEECH_RATE -> editor.putString(SPEECH_RATE, value)
                VERBOSITY -> editor.putString(VERBOSITY, value)
                VOICE_GENDER -> editor.putString(
                    VOICE_GENDER,
                    if (value.trim().equals("male", ignoreCase = true)) "male" else "female",
                )
                EARCONS_ENABLED -> editor.putString(EARCONS_ENABLED, value)
                VOLUME_SHORTCUTS -> editor.putString(VOLUME_SHORTCUTS, value)
                OFFLINE_FALLBACK -> editor.putString(OFFLINE_FALLBACK, value)
                POWER_SAVER -> editor.putString(POWER_SAVER, value)
                AUTO_CONNECT -> editor.putString(AUTO_CONNECT, value)
                QUIET_OBSTACLE -> editor.putString(QUIET_OBSTACLE, value)
                DOC_FRAMING -> editor.putString(DOC_FRAMING, value)
                USER_HEIGHT_CM -> value.trim().toIntOrNull()?.let {
                    editor.putString(USER_HEIGHT_CM, it.coerceIn(100, 220).toString())
                }
                CAMERA_POSITION -> {
                    val norm = when (value.trim().lowercase(Locale.ROOT)) {
                        "phone_chest" -> "phone_chest"
                        "glasses" -> "glasses"
                        else -> "auto"
                    }
                    editor.putString(CAMERA_POSITION, norm)
                }
                CAMERA_PITCH_OFFSET -> value.trim().toFloatOrNull()?.takeIf { it.isFinite() }?.let {
                    editor.putString(CAMERA_PITCH_OFFSET, "%.1f".format(Locale.US, it.coerceIn(-30f, 30f)))
                }
                "selected_device" -> editor.putString("selected_device", value)
                "ray_neo_ip" -> editor.putString("ray_neo_ip", value)
                "rokid_secret" -> editor.putString("rokid_secret", value)
            }
        }

        editor.apply()
    }
}
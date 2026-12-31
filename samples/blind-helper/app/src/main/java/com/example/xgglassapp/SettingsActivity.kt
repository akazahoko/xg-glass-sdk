package com.example.xgglassapp

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsActivity : AppCompatActivity() {

    private enum class ApiStatusKind { NOT_CHECKED, MISSING, CHECKING, ONLINE, OFFLINE }

    private data class ApiProbeResult(
        val online: Boolean,
        val httpCode: Int? = null,
        val error: String? = null,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var apiProbeJob: Job? = null

    private lateinit var tvDeviceTitle: TextView
    private lateinit var spDevice: Spinner
    private lateinit var etRayNeoIp: EditText

    // Rokid configuration views (simplified - placeholder for now)
    private lateinit var tvRokidConfigTitle: TextView
    private lateinit var tvSnLicenseLabel: TextView
    private lateinit var btnPickSnLicense: Button
    private lateinit var tvSnLicenseFile: TextView
    private lateinit var etRokidSecret: EditText

    // API configuration views (shared with the logic module)
    private lateinit var tvAiApiTitle: TextView
    private lateinit var etApiUrl: EditText
    private lateinit var etApiKey: EditText
    private lateinit var btnSaveApi: Button
    private lateinit var tvApiStatus: TextView
    private lateinit var tvModelLabel: TextView
    private lateinit var spModel: Spinner
    private lateinit var etCustomModel: EditText

    // Language & OCR (UI and speech/AI language are unified into one setting)
    private lateinit var tvLanguageTitle: TextView
    private lateinit var tvUiLanguageLabel: TextView
    private lateinit var spUiLanguage: Spinner
    private lateinit var tvOcrModelLabel: TextView
    private lateinit var spOcrModel: Spinner

    // Appearance / theme
    private lateinit var tvAppearanceTitle: TextView
    private lateinit var tvThemeModeLabel: TextView
    private lateinit var spThemeMode: Spinner
    private lateinit var tvThemeModeHint: TextView

    // Detection & performance
    private lateinit var tvVisionGroupTitle: TextView
    private lateinit var tvDetectionModelTitle: TextView
    private lateinit var spDetectionModel: Spinner
    private lateinit var tvPerfModeTitle: TextView
    private lateinit var spPerfMode: Spinner
    private lateinit var tvSensitivityTitle: TextView
    private lateinit var tvSensitivityValue: TextView
    private lateinit var sbSensitivity: SeekBar
    private lateinit var tvSensitivityHint: TextView

    // Enlarge view
    private lateinit var tvEnlargeFilterTitle: TextView
    private lateinit var spEnlargeFilter: Spinner
    private lateinit var tvEnlargeFilterHint: TextView

    // Wake word
    private lateinit var tvWakeWordTitle: TextView
    private lateinit var swWakeWord: Switch
    private lateinit var tvWakeWordHint: TextView

    // Accessibility & audio
    private lateinit var tvAccessibilityTitle: TextView
    private lateinit var tvSpeechSpeedTitle: TextView
    private lateinit var tvSpeechRateValue: TextView
    private lateinit var sbSpeechRate: SeekBar
    private lateinit var tvVoiceGenderTitle: TextView
    private lateinit var spVoiceGender: Spinner
    private lateinit var tvVerbosityTitle: TextView
    private lateinit var spVerbosity: Spinner
    private lateinit var swEarcons: Switch
    private lateinit var swVolumeShortcuts: Switch
    private lateinit var swAutoConnect: Switch
    private lateinit var swDocFraming: Switch

    // Safety & power
    private lateinit var tvSafetyPowerTitle: TextView
    private lateinit var swOfflineFallback: Switch
    private lateinit var swPowerSaver: Switch
    private lateinit var swQuietObstacle: Switch
    private lateinit var tvUserHeightTitle: TextView
    private lateinit var etUserHeight: EditText
    private lateinit var tvCameraPositionTitle: TextView
    private lateinit var spCameraPosition: Spinner
    private lateinit var tvCameraPitchOffsetTitle: TextView
    private lateinit var etCameraPitchOffset: EditText

    // Backend
    private lateinit var tvBackendTitle: TextView
    private lateinit var tvBackend: TextView
    private lateinit var tvBackendHint: TextView
    private lateinit var tvSettingsSafetyDisclaimer: TextView
    private lateinit var tabSettings: TextView
    private lateinit var tabDebug: TextView
    private lateinit var btnBackToCamera: ImageButton

    private lateinit var settingsManager: SettingsManager

    // Selected raw values (preserved cleanly across dynamic UI language switches)
    private var previewZh: Boolean = false
    private var selectedUiLanguageRaw: String = "en"
    private var selectedThemeModeRaw: String = "auto"
    private var selectedModelRaw: String = "gemini-2.5-flash-lite"
    private var selectedOcrModelRaw: String = "hybrid"
    private var selectedDetectionModelRaw: String = "hybrid"
    private var selectedPerfModeRaw: String = "balanced"
    private var selectedEnlargeFilterRaw: String = "sharpen"
    private var selectedVerbosityRaw: String = "normal"
    private var selectedVoiceGenderRaw: String = "female"
    private var selectedCameraPositionRaw: String = "auto"

    private var apiStatusKind: ApiStatusKind = ApiStatusKind.NOT_CHECKED
    private var apiStatusHttpCode: Int? = null
    private var apiStatusError: String? = null

    // Guards against re-entrant AdapterView callbacks while rebuilding adapters for a language switch
    private var isApplyingLanguage: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsManager = SettingsManager(this)
        selectedUiLanguageRaw = settingsManager.getUiLanguage()
        previewZh = selectedUiLanguageRaw == "zh"

        try {
            setContentView(R.layout.activity_settings)
        } catch (e: Exception) {
            Log.e("SettingsActivity", "Failed to set content view", e)
            Toast.makeText(this, UiStrings.toastSettingsLayoutError(previewZh), Toast.LENGTH_SHORT).show()
            return
        }

        safeInitViews()
        loadSettings()
        attachListeners()
    }

    override fun onDestroy() {
        apiProbeJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun safeInitViews() {
        try {
            tvDeviceTitle = findViewById(R.id.tvDeviceTitle)
            spDevice = findViewById(R.id.spDevice)
            etRayNeoIp = findViewById(R.id.etRayNeoIp)
            tvRokidConfigTitle = findViewById(R.id.tvRokidConfigTitle)
            tvSnLicenseLabel = findViewById(R.id.tvSnLicenseLabel)
            btnPickSnLicense = findViewById(R.id.btnPickSnLicense)
            tvSnLicenseFile = findViewById(R.id.tvSnLicenseFile)
            etRokidSecret = findViewById(R.id.etRokidSecret)
            tvAiApiTitle = findViewById(R.id.tvAiApiTitle)
            etApiUrl = findViewById(R.id.etApiUrl)
            etApiKey = findViewById(R.id.etApiKey)
            btnSaveApi = findViewById(R.id.btnSaveApi)
            tvApiStatus = findViewById(R.id.tvApiStatus)
            tvModelLabel = findViewById(R.id.tvModelLabel)
            spModel = findViewById(R.id.spModel)
            etCustomModel = findViewById(R.id.etCustomModel)
            tvLanguageTitle = findViewById(R.id.tvLanguageTitle)
            tvUiLanguageLabel = findViewById(R.id.tvUiLanguageLabel)
            spUiLanguage = findViewById(R.id.spUiLanguage)
            tvOcrModelLabel = findViewById(R.id.tvOcrModelLabel)
            spOcrModel = findViewById(R.id.spOcrModel)
            tvAppearanceTitle = findViewById(R.id.tvAppearanceTitle)
            tvThemeModeLabel = findViewById(R.id.tvThemeModeLabel)
            spThemeMode = findViewById(R.id.spThemeMode)
            tvThemeModeHint = findViewById(R.id.tvThemeModeHint)
            tvVisionGroupTitle = findViewById(R.id.tvVisionGroupTitle)
            tvDetectionModelTitle = findViewById(R.id.tvDetectionModelTitle)
            spDetectionModel = findViewById(R.id.spDetectionModel)
            tvPerfModeTitle = findViewById(R.id.tvPerfModeTitle)
            spPerfMode = findViewById(R.id.spPerfMode)
            tvSensitivityTitle = findViewById(R.id.tvSensitivityTitle)
            tvSensitivityValue = findViewById(R.id.tvSensitivityValue)
            sbSensitivity = findViewById(R.id.sbSensitivity)
            tvSensitivityHint = findViewById(R.id.tvSensitivityHint)
            tvEnlargeFilterTitle = findViewById(R.id.tvEnlargeFilterTitle)
            spEnlargeFilter = findViewById(R.id.spEnlargeFilter)
            tvEnlargeFilterHint = findViewById(R.id.tvEnlargeFilterHint)
            tvWakeWordTitle = findViewById(R.id.tvWakeWordTitle)
            swWakeWord = findViewById(R.id.swWakeWord)
            tvWakeWordHint = findViewById(R.id.tvWakeWordHint)
            tvAccessibilityTitle = findViewById(R.id.tvAccessibilityTitle)
            tvSpeechSpeedTitle = findViewById(R.id.tvSpeechSpeedTitle)
            tvSpeechRateValue = findViewById(R.id.tvSpeechRateValue)
            sbSpeechRate = findViewById(R.id.sbSpeechRate)
            tvVoiceGenderTitle = findViewById(R.id.tvVoiceGenderTitle)
            spVoiceGender = findViewById(R.id.spVoiceGender)
            tvVerbosityTitle = findViewById(R.id.tvVerbosityTitle)
            spVerbosity = findViewById(R.id.spVerbosity)
            swEarcons = findViewById(R.id.swEarcons)
            swVolumeShortcuts = findViewById(R.id.swVolumeShortcuts)
            swAutoConnect = findViewById(R.id.swAutoConnect)
            swDocFraming = findViewById(R.id.swDocFraming)
            tvSafetyPowerTitle = findViewById(R.id.tvSafetyPowerTitle)
            swOfflineFallback = findViewById(R.id.swOfflineFallback)
            swPowerSaver = findViewById(R.id.swPowerSaver)
            swQuietObstacle = findViewById(R.id.swQuietObstacle)
            tvUserHeightTitle = findViewById(R.id.tvUserHeightTitle)
            etUserHeight = findViewById(R.id.etUserHeight)
            tvCameraPositionTitle = findViewById(R.id.tvCameraPositionTitle)
            spCameraPosition = findViewById(R.id.spCameraPosition)
            tvCameraPitchOffsetTitle = findViewById(R.id.tvCameraPitchOffsetTitle)
            etCameraPitchOffset = findViewById(R.id.etCameraPitchOffset)
            tvBackendTitle = findViewById(R.id.tvBackendTitle)
            tvBackend = findViewById(R.id.tvBackend)
            tvBackendHint = findViewById(R.id.tvBackendHint)
            tvSettingsSafetyDisclaimer = findViewById(R.id.tvSettingsSafetyDisclaimer)
            tabSettings = findViewById(R.id.tabSettings)
            tabDebug = findViewById(R.id.tabDebug)
            btnBackToCamera = findViewById(R.id.btnBackToCamera)
        } catch (e: Exception) {
            Log.e("SettingsActivity", "Error in safeInitViews", e)
        }
    }

    private fun loadSettings() {
        try {
            // Load device selection
            val selectedDevice = settingsManager.getSelectedDevice()
            val devices = arrayOf(
                "RayNeo X Air (ray-neo-3)",
                "Rokid Air (rokid-x1)",
                "Rokid Max (rokid-maxx)",
                "Rokid Station Pro (rokid-pro)",
            )
            spDevice.adapter = ArrayAdapter(
                this,
                android.R.layout.simple_spinner_item,
                devices.toList(),
            ).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            for ((index, device) in devices.withIndex()) {
                if (device == selectedDevice) {
                    spDevice.setSelection(index)
                    break
                }
            }

            // Load text fields
            etRayNeoIp.setText(settingsManager.getRayNeoIp())
            etApiUrl.setText(settingsManager.getApiUrl())
            etApiKey.setText(settingsManager.getApiKey())
            etRokidSecret.setText(settingsManager.getRokidSecret())

            // Load raw values for all spinners
            selectedUiLanguageRaw = settingsManager.getUiLanguage()
            previewZh = selectedUiLanguageRaw == "zh"
            selectedThemeModeRaw = ThemeManager.normalize(settingsManager.getThemeMode())

            val savedModel = settingsManager.getModel().trim()
            val modelPresets = UiStrings.modelOptions(previewZh)
            val matchesPreset = modelPresets.any { it.second != "Custom" && it.second == savedModel }
            selectedModelRaw = if (matchesPreset) savedModel else "Custom"
            if (!matchesPreset) {
                etCustomModel.setText(savedModel.takeUnless { it.equals("Custom", ignoreCase = true) } ?: "")
            }

            selectedOcrModelRaw = settingsManager.getOcrModel().trim().lowercase()
            selectedDetectionModelRaw = settingsManager.getDetectionModel().trim().lowercase()
            selectedPerfModeRaw = when (settingsManager.getPerfMode().trim().lowercase()) {
                "fast", "fast_depth" -> "fast_depth"
                "high_accuracy" -> "high_accuracy"
                else -> "balanced"
            }
            selectedEnlargeFilterRaw = settingsManager.getEnlargeFilter().trim().lowercase()
            selectedVerbosityRaw = settingsManager.getVerbosity().trim().lowercase()
            selectedVoiceGenderRaw = settingsManager.getVoiceGender()
            selectedCameraPositionRaw = settingsManager.getCameraPosition().trim().lowercase()
            etUserHeight.setText(settingsManager.getUserHeightCm().toString())
            etCameraPitchOffset.setText(settingsManager.getCameraPitchOffsetDeg().toString())

            setupSpinner(spUiLanguage, selectedUiLanguageRaw, UiStrings.uiLanguageOptions())

            // SeekBars
            val savedSensitivity = settingsManager.getObstacleSensitivity()
            sbSensitivity.progress = ((savedSensitivity - 0.5f) * 10f).roundToInt().coerceIn(0, 15)

            val savedSpeechRate = settingsManager.getSpeechRate()
            sbSpeechRate.progress = ((savedSpeechRate - 0.8f) * 10f).roundToInt().coerceIn(0, 12)

            // Switches
            swWakeWord.isChecked = settingsManager.getWakeWordEnabled()
            swEarcons.isChecked = settingsManager.getEarconsEnabled()
            swVolumeShortcuts.isChecked = settingsManager.getVolumeShortcutsEnabled()
            swAutoConnect.isChecked = settingsManager.getAutoConnectEnabled()
            swDocFraming.isChecked = settingsManager.getDocFramingEnabled()
            swOfflineFallback.isChecked = settingsManager.getOfflineFallbackEnabled()
            swPowerSaver.isChecked = settingsManager.getPowerSaverEnabled()
            swQuietObstacle.isChecked = settingsManager.getQuietObstacleEnabled()

            // Initial API status box state
            val savedUrl = settingsManager.getApiUrl().trim()
            val savedKey = settingsManager.getApiKey().trim()
            apiStatusHttpCode = null
            apiStatusError = null
            apiStatusKind = if (savedUrl.isBlank() || savedKey.isBlank()) {
                ApiStatusKind.MISSING
            } else {
                ApiStatusKind.NOT_CHECKED
            }

            applySettingsLanguage(previewZh)
        } catch (e: Exception) {
            Log.e("SettingsActivity", "Error loading settings", e)
        }
    }

    private fun attachListeners() {
        try {
            spDevice.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (isApplyingLanguage) return
                    persistSettings()
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            spUiLanguage.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (isApplyingLanguage) return
                    val raw = UiStrings.uiLanguageOptions().getOrNull(position)?.second ?: return
                    if (raw != selectedUiLanguageRaw) {
                        selectedUiLanguageRaw = raw
                        previewZh = (raw == "zh")
                        persistSettings()
                        applySettingsLanguage(previewZh)
                    }
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            spThemeMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (isApplyingLanguage) return
                    val raw = UiStrings.themeModeOptions(previewZh).getOrNull(position)?.second ?: return
                    if (raw != selectedThemeModeRaw) {
                        selectedThemeModeRaw = raw
                        persistSettings()
                        ThemeManager.apply(this@SettingsActivity)
                    }
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            spModel.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (isApplyingLanguage) return
                    val raw = UiStrings.modelOptions(previewZh).getOrNull(position)?.second ?: return
                    selectedModelRaw = raw
                    etCustomModel.visibility = if (raw == "Custom") View.VISIBLE else View.GONE
                    persistSettings()
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            spOcrModel.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (isApplyingLanguage) return
                    selectedOcrModelRaw = UiStrings.ocrModelOptions(previewZh).getOrNull(position)?.second ?: return
                    persistSettings()
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            spDetectionModel.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (isApplyingLanguage) return
                    val raw = UiStrings.detectionModelOptions(previewZh).getOrNull(position)?.second ?: return
                    selectedDetectionModelRaw = raw
                    runCatching {
                        renderDetectionBackend(tvBackend, tvBackendHint, raw, previewZh)
                    }
                    persistSettings()
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            spPerfMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (isApplyingLanguage) return
                    selectedPerfModeRaw = UiStrings.perfModeOptions(previewZh).getOrNull(position)?.second ?: return
                    persistSettings()
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            spEnlargeFilter.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (isApplyingLanguage) return
                    selectedEnlargeFilterRaw = UiStrings.enlargeFilterOptions(previewZh).getOrNull(position)?.second ?: return
                    persistSettings()
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            spVerbosity.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (isApplyingLanguage) return
                    selectedVerbosityRaw = UiStrings.verbosityOptions(previewZh).getOrNull(position)?.second ?: return
                    persistSettings()
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            spVoiceGender.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (isApplyingLanguage) return
                    selectedVoiceGenderRaw = UiStrings.voiceGenderOptions(previewZh).getOrNull(position)?.second ?: return
                    persistSettings()
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            spCameraPosition.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (isApplyingLanguage) return
                    selectedCameraPositionRaw = UiStrings.cameraPositionOptions(previewZh).getOrNull(position)?.second ?: return
                    persistSettings()
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            sbSensitivity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val value = 0.5f + (progress.coerceIn(0, 15) * 0.1f)
                    tvSensitivityValue.text = UiStrings.formatSensitivityLabel(value, previewZh)
                    if (fromUser) {
                        settingsManager.setObstacleSensitivity(value)
                    }
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })

            sbSpeechRate.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val value = 0.8f + (progress.coerceIn(0, 12) * 0.1f)
                    tvSpeechRateValue.text = UiStrings.formatSpeechRateLabel(value, previewZh)
                    if (fromUser) {
                        settingsManager.setSpeechRate(value)
                    }
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })

            swWakeWord.setOnCheckedChangeListener { _, _ -> persistSettings() }
            swEarcons.setOnCheckedChangeListener { _, _ -> persistSettings() }
            swVolumeShortcuts.setOnCheckedChangeListener { _, _ -> persistSettings() }
            swAutoConnect.setOnCheckedChangeListener { _, _ -> persistSettings() }
            swDocFraming.setOnCheckedChangeListener { _, _ -> persistSettings() }
            swOfflineFallback.setOnCheckedChangeListener { _, _ -> persistSettings() }
            swPowerSaver.setOnCheckedChangeListener { _, _ -> persistSettings() }
            swQuietObstacle.setOnCheckedChangeListener { _, _ -> persistSettings() }

            etRayNeoIp.doAfterTextChanged { persistSettings() }
            etRokidSecret.doAfterTextChanged { persistSettings() }
            etCustomModel.doAfterTextChanged { persistSettings() }
            etUserHeight.doAfterTextChanged { persistSettings() }
            etCameraPitchOffset.doAfterTextChanged { persistSettings() }

            btnSaveApi.setOnClickListener { saveApiSettingsAndTest() }
            tabSettings.setOnClickListener {
                tabSettings.isSelected = true
                tabDebug.isSelected = false
            }
            tabDebug.setOnClickListener { openDebugPage() }
            btnBackToCamera.setOnClickListener { goBackToCamera() }
        } catch (e: Exception) {
            Log.e("SettingsActivity", "Error attaching settings listeners", e)
        }
    }

    /**
     * Auto-saves every non-API setting as soon as the user changes it. AI API URL/key are
     * intentionally excluded and saved only by the dedicated "Save API" button.
     */
    private fun persistSettings() {
        try {
            val zh = previewZh
            val modelToSave = if (selectedModelRaw == "Custom") {
                etCustomModel.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            } else {
                selectedModelRaw
            }

            // UI language and speech/AI language are one unified setting.
            settingsManager.setUiLanguage(selectedUiLanguageRaw)
            settingsManager.setThemeMode(selectedThemeModeRaw)

            settingsManager.setSelectedDevice(
                spDevice.selectedItem?.toString() ?: settingsManager.getSelectedDevice(),
            )
            settingsManager.setRayNeoIp(etRayNeoIp.text?.toString().orEmpty())
            settingsManager.setRokidSecret(etRokidSecret.text?.toString().orEmpty())

            if (modelToSave != null) {
                settingsManager.setModel(modelToSave)
            }
            settingsManager.setOcrModel(selectedOcrModelRaw)
            settingsManager.setDetectionModel(selectedDetectionModelRaw)
            settingsManager.setPerfMode(selectedPerfModeRaw)

            val sensitivity = 0.5f + (sbSensitivity.progress.coerceIn(0, 15) * 0.1f)
            settingsManager.setObstacleSensitivity(sensitivity)
            settingsManager.setEnlargeFilter(selectedEnlargeFilterRaw)
            settingsManager.setWakeWordEnabled(swWakeWord.isChecked)

            val speechRate = 0.8f + (sbSpeechRate.progress.coerceIn(0, 12) * 0.1f)
            settingsManager.setSpeechRate(speechRate)
            settingsManager.setVoiceGender(selectedVoiceGenderRaw)
            settingsManager.setVerbosity(selectedVerbosityRaw)

            settingsManager.setEarconsEnabled(swEarcons.isChecked)
            settingsManager.setVolumeShortcutsEnabled(swVolumeShortcuts.isChecked)
            settingsManager.setAutoConnectEnabled(swAutoConnect.isChecked)
            settingsManager.setDocFramingEnabled(swDocFraming.isChecked)
            settingsManager.setOfflineFallbackEnabled(swOfflineFallback.isChecked)
            settingsManager.setPowerSaverEnabled(swPowerSaver.isChecked)
            settingsManager.setQuietObstacleEnabled(swQuietObstacle.isChecked)
            val parsedHeight = etUserHeight.text?.toString()?.trim()?.toIntOrNull()
            if (parsedHeight != null) {
                settingsManager.setUserHeightCm(parsedHeight)
            }
            settingsManager.setCameraPosition(selectedCameraPositionRaw)
            val parsedPitchOffset = etCameraPitchOffset.text?.toString()?.trim()?.toFloatOrNull()
            if (parsedPitchOffset != null && parsedPitchOffset.isFinite()) {
                settingsManager.setCameraPitchOffsetDeg(parsedPitchOffset)
            }

            runCatching {
                renderDetectionBackend(tvBackend, tvBackendHint, selectedDetectionModelRaw, zh)
            }
        } catch (e: Exception) {
            Log.e("SettingsActivity", "Error auto-saving settings", e)
        }
    }

    private fun applySettingsLanguage(zh: Boolean) {
        isApplyingLanguage = true
        try {

            tvDeviceTitle.text = UiStrings.deviceSectionTitle(zh)
            spDevice.contentDescription = UiStrings.targetDeviceDesc(zh)
            etRayNeoIp.hint = UiStrings.rayNeoIpHint(zh)

            tvRokidConfigTitle.text = UiStrings.rokidConfigTitle(zh)
            tvSnLicenseLabel.text = UiStrings.snLicenseLabel(zh)
            btnPickSnLicense.text = UiStrings.pickSnLicenseButton(zh)
            tvSnLicenseFile.text = UiStrings.noFileSelected(zh)
            etRokidSecret.hint = UiStrings.clientSecretHint(zh)

            tvAiApiTitle.text = UiStrings.aiApiSectionTitle(zh)
            etApiUrl.hint = UiStrings.apiUrlHint(zh)
            etApiKey.hint = UiStrings.apiKeyHint(zh)
            btnSaveApi.text = UiStrings.apiSaveButton(zh)
            btnSaveApi.contentDescription = UiStrings.apiSaveDesc(zh)
            renderApiStatus(zh)
            tvModelLabel.text = UiStrings.modelHeader(zh)
            spModel.contentDescription = UiStrings.aiModelSpinnerDesc(zh)
            etCustomModel.hint = UiStrings.customModelHint(zh)

            tvLanguageTitle.text = UiStrings.languageSectionTitle(zh)
            tvUiLanguageLabel.text = UiStrings.uiLanguageLabel(zh)
            spUiLanguage.contentDescription = UiStrings.uiLanguageSpinnerDesc(zh)
            tvOcrModelLabel.text = UiStrings.ocrModelLabel(zh)
            spOcrModel.contentDescription = UiStrings.ocrModelSpinnerDesc(zh)

            tvAppearanceTitle.text = UiStrings.appearanceSectionTitle(zh)
            tvThemeModeLabel.text = UiStrings.themeModeLabel(zh)
            spThemeMode.contentDescription = UiStrings.themeModeSpinnerDesc(zh)
            tvThemeModeHint.text = UiStrings.themeModeHint(zh)

            tvVisionGroupTitle.text = UiStrings.visionSectionTitle(zh)
            tvDetectionModelTitle.text = UiStrings.detectionModelSectionTitle(zh)
            spDetectionModel.contentDescription = UiStrings.detectionModelSpinnerDesc(zh)

            tvPerfModeTitle.text = UiStrings.perfModeSectionTitle(zh)
            spPerfMode.contentDescription = UiStrings.perfModeSpinnerDesc(zh)

            tvSensitivityTitle.text = UiStrings.obstacleSensitivitySectionTitle(zh)
            sbSensitivity.contentDescription = UiStrings.obstacleSensitivityDesc(zh)
            val currentSens = 0.5f + (sbSensitivity.progress.coerceIn(0, 15) * 0.1f)
            tvSensitivityValue.text = UiStrings.formatSensitivityLabel(currentSens, zh)
            tvSensitivityHint.text = UiStrings.obstacleSensitivityHint(zh)

            tvEnlargeFilterTitle.text = UiStrings.enlargeFilterSectionTitle(zh)
            spEnlargeFilter.contentDescription = UiStrings.enlargeFilterSpinnerDesc(zh)
            tvEnlargeFilterHint.text = UiStrings.enlargeFilterHint(zh)

            tvWakeWordTitle.text = UiStrings.wakeWordSectionTitle(zh)
            swWakeWord.text = UiStrings.swWakeWord(zh)
            tvWakeWordHint.text = UiStrings.wakeWordHint(zh)

            tvAccessibilityTitle.text = UiStrings.accessibilitySectionTitle(zh)
            tvSpeechSpeedTitle.text = UiStrings.speechSpeedHeader(zh)
            sbSpeechRate.contentDescription = UiStrings.speechSpeedDesc(zh)
            val currentRate = 0.8f + (sbSpeechRate.progress.coerceIn(0, 12) * 0.1f)
            tvSpeechRateValue.text = UiStrings.formatSpeechRateLabel(currentRate, zh)
            tvVoiceGenderTitle.text = UiStrings.voiceGenderTitle(zh)
            spVoiceGender.contentDescription = UiStrings.voiceGenderSpinnerDesc(zh)
            tvVerbosityTitle.text = UiStrings.verbosityHeader(zh)
            spVerbosity.contentDescription = UiStrings.verbositySpinnerDesc(zh)

            swEarcons.text = UiStrings.swEarcons(zh)
            swVolumeShortcuts.text = UiStrings.swVolumeShortcuts(zh)
            swAutoConnect.text = UiStrings.swAutoConnect(zh)
            swDocFraming.text = UiStrings.swDocFraming(zh)

            tvSafetyPowerTitle.text = UiStrings.safetyPowerSectionTitle(zh)
            swOfflineFallback.text = UiStrings.swOfflineFallback(zh)
            swPowerSaver.text = UiStrings.swPowerSaver(zh)
            swQuietObstacle.text = UiStrings.swQuietObstacle(zh)
            tvUserHeightTitle.text = UiStrings.userHeightHeader(zh)
            etUserHeight.contentDescription = UiStrings.userHeightDesc(zh)
            tvCameraPositionTitle.text = UiStrings.cameraPositionHeader(zh)
            spCameraPosition.contentDescription = UiStrings.cameraPositionDesc(zh)
            tvCameraPitchOffsetTitle.text = UiStrings.cameraPitchOffsetHeader(zh)
            etCameraPitchOffset.contentDescription = UiStrings.cameraPitchOffsetDesc(zh)

            tvBackendTitle.text = UiStrings.backendSectionTitle(zh)
            tvSettingsSafetyDisclaimer.text = UiStrings.safetyDisclaimer(zh)
            tabSettings.text = UiStrings.tabSettings(zh)
            tabSettings.contentDescription = UiStrings.tabSettingsDesc(zh)
            tabDebug.text = UiStrings.tabDebug(zh)
            tabDebug.contentDescription = UiStrings.tabDebugDesc(zh)
            tabSettings.isSelected = true
            tabDebug.isSelected = false
            btnBackToCamera.contentDescription = UiStrings.cameraPageBackDesc(zh)

            // Rebuild localized spinner adapters while preserving the selected raw token
            setupSpinner(spModel, selectedModelRaw, UiStrings.modelOptions(zh))
            etCustomModel.visibility = if (selectedModelRaw == "Custom") View.VISIBLE else View.GONE
            setupSpinner(spOcrModel, selectedOcrModelRaw, UiStrings.ocrModelOptions(zh))
            setupSpinner(spThemeMode, selectedThemeModeRaw, UiStrings.themeModeOptions(zh))
            setupSpinner(spDetectionModel, selectedDetectionModelRaw, UiStrings.detectionModelOptions(zh))
            setupSpinner(spPerfMode, selectedPerfModeRaw, UiStrings.perfModeOptions(zh))
            setupSpinner(spEnlargeFilter, selectedEnlargeFilterRaw, UiStrings.enlargeFilterOptions(zh))
            setupSpinner(spVerbosity, selectedVerbosityRaw, UiStrings.verbosityOptions(zh))
            setupSpinner(spVoiceGender, selectedVoiceGenderRaw, UiStrings.voiceGenderOptions(zh))
            setupSpinner(spCameraPosition, selectedCameraPositionRaw, UiStrings.cameraPositionOptions(zh))

            runCatching {
                renderDetectionBackend(tvBackend, tvBackendHint, selectedDetectionModelRaw, zh)
            }.onFailure { e ->
                Log.e("SettingsActivity", "Error rendering backend indicator", e)
            }
        } finally {
            isApplyingLanguage = false
        }
    }

    private fun saveApiSettingsAndTest() {
        val url = etApiUrl.text?.toString()?.trim().orEmpty()
        val apiKey = etApiKey.text?.toString()?.trim().orEmpty()
        settingsManager.setApiUrl(url)
        settingsManager.setApiKey(apiKey)
        Toast.makeText(this, UiStrings.toastApiSettingsSaved(previewZh), Toast.LENGTH_SHORT).show()

        apiProbeJob?.cancel()
        apiProbeJob = null
        apiStatusHttpCode = null
        apiStatusError = null

        if (url.isBlank() || apiKey.isBlank()) {
            apiStatusKind = ApiStatusKind.MISSING
            btnSaveApi.isEnabled = true
            renderApiStatus(previewZh)
            return
        }

        apiStatusKind = ApiStatusKind.CHECKING
        renderApiStatus(previewZh)
        btnSaveApi.isEnabled = false
        apiProbeJob = scope.launch {
            val result = probeApi(url, apiKey)
            if (isFinishing || isDestroyed) return@launch
            apiStatusHttpCode = result.httpCode
            apiStatusError = result.error
            apiStatusKind = if (result.online) ApiStatusKind.ONLINE else ApiStatusKind.OFFLINE
            btnSaveApi.isEnabled = true
            renderApiStatus(previewZh)
        }
    }

    private suspend fun probeApi(url: String, apiKey: String): ApiProbeResult = withContext(Dispatchers.IO) {
        val trimmed = url.trim().trimEnd('/')
        val probeUrl = if (trimmed.endsWith("/chat/completions")) {
            trimmed.removeSuffix("/chat/completions") + "/models"
        } else {
            "$trimmed/models"
        }
        try {
            val connection = URL(probeUrl).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "GET"
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                if (probeUrl.contains("azure-api.net", ignoreCase = true)) {
                    connection.setRequestProperty("api-key", apiKey)
                } else {
                    connection.setRequestProperty("Authorization", "Bearer $apiKey")
                }
                val code = connection.responseCode
                ApiProbeResult(
                    online = code in 200..299,
                    httpCode = code,
                    error = if (code in 200..299) null else "HTTP $code",
                )
            } finally {
                connection.disconnect()
            }
        } catch (e: Exception) {
            Log.w("SettingsActivity", "AI API probe failed: ${e::class.simpleName}: ${e.message}")
            ApiProbeResult(
                online = false,
                httpCode = null,
                error = e.message?.take(120) ?: e.javaClass.simpleName,
            )
        }
    }

    private fun renderApiStatus(zh: Boolean) {
        if (!::tvApiStatus.isInitialized) return
        val text: String
        val bgColorRes: Int
        val textColorRes: Int
        when (apiStatusKind) {
            ApiStatusKind.NOT_CHECKED -> {
                text = UiStrings.apiStatusNotChecked(zh)
                bgColorRes = R.color.api_status_neutral_background
                textColorRes = R.color.api_status_neutral_text
            }
            ApiStatusKind.MISSING -> {
                text = UiStrings.apiStatusMissing(zh)
                bgColorRes = R.color.api_status_missing_background
                textColorRes = R.color.api_status_missing_text
            }
            ApiStatusKind.CHECKING -> {
                text = UiStrings.apiStatusChecking(zh)
                bgColorRes = R.color.api_status_checking_background
                textColorRes = R.color.api_status_checking_text
            }
            ApiStatusKind.ONLINE -> {
                text = UiStrings.apiStatusOnline(zh, apiStatusHttpCode ?: 200)
                bgColorRes = R.color.api_status_online_background
                textColorRes = R.color.api_status_online_text
            }
            ApiStatusKind.OFFLINE -> {
                val code = apiStatusHttpCode
                text = if (code != null) {
                    UiStrings.apiStatusOfflineHttp(zh, code)
                } else {
                    UiStrings.apiStatusOfflineError(zh, apiStatusError ?: "unknown")
                }
                bgColorRes = R.color.api_status_offline_background
                textColorRes = R.color.api_status_offline_text
            }
        }
        tvApiStatus.text = text
        tvApiStatus.contentDescription = text
        tvApiStatus.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 12f * resources.displayMetrics.density
            setColor(ContextCompat.getColor(this@SettingsActivity, bgColorRes))
        }
        tvApiStatus.setTextColor(ContextCompat.getColor(this, textColorRes))
    }

    private fun goBackToCamera() {
        try {
            startActivity(
                Intent(this, CameraAssistActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
            )
            finish()
        } catch (e: Exception) {
            Log.e("SettingsActivity", "Failed to return to camera page", e)
        }
    }

    @Suppress("DEPRECATION")
    private fun openDebugPage() {
        try {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .putExtra("auto_connect", true)
            )
            finish()
            overridePendingTransition(0, 0)
        } catch (e: Exception) {
            Log.e("SettingsActivity", "Failed to open debug page", e)
        }
    }

    private fun setupSpinner(spinner: Spinner, selectedRaw: String, options: List<Pair<String, String>>) {
        val index = options.indexOfFirst { it.second == selectedRaw }.takeIf { it >= 0 } ?: 0
        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            options.map { it.first },
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinner.setSelection(index, false)
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }
}

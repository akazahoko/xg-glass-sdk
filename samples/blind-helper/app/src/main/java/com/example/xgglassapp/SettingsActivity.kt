package com.example.xgglassapp

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.roundToInt

class SettingsActivity : AppCompatActivity() {

    private lateinit var toolbar: com.google.android.material.appbar.MaterialToolbar
    private lateinit var tvStatus: TextView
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
    private lateinit var tvModelLabel: TextView
    private lateinit var spModel: Spinner
    private lateinit var etCustomModel: EditText

    // Language & OCR
    private lateinit var tvLanguageTitle: TextView
    private lateinit var tvUiLanguageLabel: TextView
    private lateinit var spUiLanguage: Spinner
    private lateinit var tvSpeechLanguageLabel: TextView
    private lateinit var spLanguage: Spinner
    private lateinit var tvOcrModelLabel: TextView
    private lateinit var spOcrModel: Spinner

    // Detection & performance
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

    // Backend & save
    private lateinit var tvBackendTitle: TextView
    private lateinit var tvBackend: TextView
    private lateinit var tvBackendHint: TextView
    private lateinit var tvSettingsSafetyDisclaimer: TextView
    private lateinit var btnSaveSettings: Button

    private lateinit var settingsManager: SettingsManager

    // Selected raw values (preserved cleanly across dynamic UI language switches)
    private var previewZh: Boolean = false
    private var selectedUiLanguageRaw: String = "en"
    private var selectedModelRaw: String = "gemini-2.5-flash-lite"
    private var selectedLanguageRaw: String = "en"
    private var selectedOcrModelRaw: String = "hybrid"
    private var selectedDetectionModelRaw: String = "hybrid"
    private var selectedPerfModeRaw: String = "balanced"
    private var selectedEnlargeFilterRaw: String = "sharpen"
    private var selectedVerbosityRaw: String = "normal"
    private var selectedCameraPositionRaw: String = "auto"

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

        setupToolbar()
        safeInitViews()
        loadSettings()
        setupDeviceSection()
    }

    private fun setupToolbar() {
        try {
            val tb = findViewById<com.google.android.material.appbar.MaterialToolbar>(R.id.toolbar)
            if (tb != null) {
                toolbar = tb
                setSupportActionBar(toolbar)
                supportActionBar?.apply {
                    title = UiStrings.settingsTitle(previewZh)
                    setDisplayHomeAsUpEnabled(true)
                    setDisplayShowHomeEnabled(true)
                }
                toolbar.setNavigationOnClickListener {
                    finish()
                }
            }
        } catch (e: Exception) {
            Log.e("SettingsActivity", "Error setting up toolbar", e)
        }
    }

    private fun safeInitViews() {
        try {
            tvStatus = findViewById(R.id.tvStatus)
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
            tvModelLabel = findViewById(R.id.tvModelLabel)
            spModel = findViewById(R.id.spModel)
            etCustomModel = findViewById(R.id.etCustomModel)
            tvLanguageTitle = findViewById(R.id.tvLanguageTitle)
            tvUiLanguageLabel = findViewById(R.id.tvUiLanguageLabel)
            spUiLanguage = findViewById(R.id.spUiLanguage)
            tvSpeechLanguageLabel = findViewById(R.id.tvSpeechLanguageLabel)
            spLanguage = findViewById(R.id.spLanguage)
            tvOcrModelLabel = findViewById(R.id.tvOcrModelLabel)
            spOcrModel = findViewById(R.id.spOcrModel)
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
            btnSaveSettings = findViewById(R.id.btnSaveSettings)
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

            val savedModel = settingsManager.getModel().trim()
            val modelPresets = UiStrings.modelOptions(previewZh)
            val matchesPreset = modelPresets.any { it.second != "Custom" && it.second == savedModel }
            selectedModelRaw = if (matchesPreset) savedModel else "Custom"
            if (!matchesPreset) {
                etCustomModel.setText(savedModel.takeUnless { it.equals("Custom", ignoreCase = true) } ?: "")
            }

            selectedLanguageRaw = settingsManager.getLanguage().trim().lowercase()
            selectedOcrModelRaw = settingsManager.getOcrModel().trim().lowercase()
            selectedDetectionModelRaw = settingsManager.getDetectionModel().trim().lowercase()
            selectedPerfModeRaw = when (settingsManager.getPerfMode().trim().lowercase()) {
                "fast", "fast_depth" -> "fast_depth"
                "high_accuracy" -> "high_accuracy"
                else -> "balanced"
            }
            selectedEnlargeFilterRaw = settingsManager.getEnlargeFilter().trim().lowercase()
            selectedVerbosityRaw = settingsManager.getVerbosity().trim().lowercase()
            selectedCameraPositionRaw = settingsManager.getCameraPosition().trim().lowercase()
            etUserHeight.setText(settingsManager.getUserHeightCm().toString())
            etCameraPitchOffset.setText(settingsManager.getCameraPitchOffsetDeg().toString())

            // Set up UI language spinner (previews UI language immediately without persisting until Save)
            setupSpinner(spUiLanguage, selectedUiLanguageRaw, UiStrings.uiLanguageOptions())
            spUiLanguage.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (isApplyingLanguage) return
                    val raw = UiStrings.uiLanguageOptions().getOrNull(position)?.second ?: return
                    if (raw != selectedUiLanguageRaw) {
                        selectedUiLanguageRaw = raw
                        previewZh = (raw == "zh")
                        applySettingsLanguage(previewZh)
                    }
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            // SeekBars
            val savedSensitivity = settingsManager.getObstacleSensitivity()
            sbSensitivity.progress = ((savedSensitivity - 0.5f) * 10f).roundToInt().coerceIn(0, 15)
            sbSensitivity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val value = 0.5f + (progress.coerceIn(0, 15) * 0.1f)
                    tvSensitivityValue.text = UiStrings.formatSensitivityLabel(value, previewZh)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })

            val savedSpeechRate = settingsManager.getSpeechRate()
            sbSpeechRate.progress = ((savedSpeechRate - 0.8f) * 10f).roundToInt().coerceIn(0, 12)
            sbSpeechRate.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val value = 0.8f + (progress.coerceIn(0, 12) * 0.1f)
                    tvSpeechRateValue.text = UiStrings.formatSpeechRateLabel(value, previewZh)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })

            // Switches
            swWakeWord.isChecked = settingsManager.getWakeWordEnabled()
            swEarcons.isChecked = settingsManager.getEarconsEnabled()
            swVolumeShortcuts.isChecked = settingsManager.getVolumeShortcutsEnabled()
            swAutoConnect.isChecked = settingsManager.getAutoConnectEnabled()
            swDocFraming.isChecked = settingsManager.getDocFramingEnabled()
            swOfflineFallback.isChecked = settingsManager.getOfflineFallbackEnabled()
            swPowerSaver.isChecked = settingsManager.getPowerSaverEnabled()
            swQuietObstacle.isChecked = settingsManager.getQuietObstacleEnabled()

            // Spinner item listeners track raw tokens (immune to display-language changes)
            spModel.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (isApplyingLanguage) return
                    val raw = UiStrings.modelOptions(previewZh).getOrNull(position)?.second ?: return
                    selectedModelRaw = raw
                    etCustomModel.visibility = if (raw == "Custom") View.VISIBLE else View.GONE
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            spLanguage.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (isApplyingLanguage) return
                    selectedLanguageRaw = UiStrings.languageOptions(previewZh).getOrNull(position)?.second ?: return
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            spOcrModel.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (isApplyingLanguage) return
                    selectedOcrModelRaw = UiStrings.ocrModelOptions(previewZh).getOrNull(position)?.second ?: return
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
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            spPerfMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (isApplyingLanguage) return
                    selectedPerfModeRaw = UiStrings.perfModeOptions(previewZh).getOrNull(position)?.second ?: return
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            spEnlargeFilter.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (isApplyingLanguage) return
                    selectedEnlargeFilterRaw = UiStrings.enlargeFilterOptions(previewZh).getOrNull(position)?.second ?: return
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            spVerbosity.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (isApplyingLanguage) return
                    selectedVerbosityRaw = UiStrings.verbosityOptions(previewZh).getOrNull(position)?.second ?: return
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            spCameraPosition.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (isApplyingLanguage) return
                    selectedCameraPositionRaw = UiStrings.cameraPositionOptions(previewZh).getOrNull(position)?.second ?: return
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            applySettingsLanguage(previewZh)
        } catch (e: Exception) {
            Log.e("SettingsActivity", "Error loading settings", e)
        }
    }

    private fun applySettingsLanguage(zh: Boolean) {
        isApplyingLanguage = true
        try {
            supportActionBar?.title = UiStrings.settingsTitle(zh)
            tvStatus.text = UiStrings.statusIdle(zh)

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
            tvModelLabel.text = UiStrings.modelHeader(zh)
            spModel.contentDescription = UiStrings.aiModelSpinnerDesc(zh)
            etCustomModel.hint = UiStrings.customModelHint(zh)

            tvLanguageTitle.text = UiStrings.languageSectionTitle(zh)
            tvUiLanguageLabel.text = UiStrings.uiLanguageLabel(zh)
            spUiLanguage.contentDescription = UiStrings.uiLanguageSpinnerDesc(zh)
            tvSpeechLanguageLabel.text = UiStrings.speechLanguageLabel(zh)
            spLanguage.contentDescription = UiStrings.speechLanguageSpinnerDesc(zh)
            tvOcrModelLabel.text = UiStrings.ocrModelLabel(zh)
            spOcrModel.contentDescription = UiStrings.ocrModelSpinnerDesc(zh)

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
            btnSaveSettings.text = UiStrings.saveSettingsButton(zh)
            btnSaveSettings.contentDescription = UiStrings.saveSettingsDesc(zh)

            // Rebuild localized spinner adapters while preserving the selected raw token
            setupSpinner(spModel, selectedModelRaw, UiStrings.modelOptions(zh))
            etCustomModel.visibility = if (selectedModelRaw == "Custom") View.VISIBLE else View.GONE
            setupSpinner(spLanguage, selectedLanguageRaw, UiStrings.languageOptions(zh))
            setupSpinner(spOcrModel, selectedOcrModelRaw, UiStrings.ocrModelOptions(zh))
            setupSpinner(spDetectionModel, selectedDetectionModelRaw, UiStrings.detectionModelOptions(zh))
            setupSpinner(spPerfMode, selectedPerfModeRaw, UiStrings.perfModeOptions(zh))
            setupSpinner(spEnlargeFilter, selectedEnlargeFilterRaw, UiStrings.enlargeFilterOptions(zh))
            setupSpinner(spVerbosity, selectedVerbosityRaw, UiStrings.verbosityOptions(zh))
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

    private fun setupDeviceSection() {
        try {
            btnSaveSettings.setOnClickListener {
                saveSettings()
            }
        } catch (e: Exception) {
            Log.e("SettingsActivity", "Error setting up click listeners", e)
        }
    }

    private fun saveSettings() {
        try {
            val zh = previewZh
            // Validate model selection before persisting any setting so failed validation never partially saves.
            val modelToSave = if (selectedModelRaw == "Custom") {
                val customModel = etCustomModel.text.toString().trim()
                if (customModel.isEmpty()) {
                    Toast.makeText(this, UiStrings.toastEnterCustomModel(zh), Toast.LENGTH_SHORT).show()
                    return
                }
                customModel
            } else {
                selectedModelRaw
            }

            // Save UI language preference
            settingsManager.setUiLanguage(selectedUiLanguageRaw)

            // Save device selection
            settingsManager.setSelectedDevice(
                spDevice.selectedItem?.toString() ?: settingsManager.getSelectedDevice(),
            )

            // Save text settings
            settingsManager.setRayNeoIp(etRayNeoIp.text.toString())
            settingsManager.setApiUrl(etApiUrl.text.toString())
            settingsManager.setApiKey(etApiKey.text.toString())
            settingsManager.setRokidSecret(etRokidSecret.text.toString())

            // Save validated model & language/OCR/detection raw tokens
            settingsManager.setModel(modelToSave)
            settingsManager.setLanguage(selectedLanguageRaw)
            settingsManager.setOcrModel(selectedOcrModelRaw)
            settingsManager.setDetectionModel(selectedDetectionModelRaw)
            settingsManager.setPerfMode(selectedPerfModeRaw)

            val sensitivity = 0.5f + (sbSensitivity.progress.coerceIn(0, 15) * 0.1f)
            settingsManager.setObstacleSensitivity(sensitivity)
            settingsManager.setEnlargeFilter(selectedEnlargeFilterRaw)
            settingsManager.setWakeWordEnabled(swWakeWord.isChecked)

            val speechRate = 0.8f + (sbSpeechRate.progress.coerceIn(0, 12) * 0.1f)
            settingsManager.setSpeechRate(speechRate)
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

            Toast.makeText(this, UiStrings.toastSettingsSaved(zh), Toast.LENGTH_SHORT).show()
            Log.d("SettingsActivity", "Settings saved successfully")
        } catch (e: Exception) {
            Log.e("SettingsActivity", "Error saving settings", e)
            Toast.makeText(this, UiStrings.toastSettingsSaveFailed(previewZh), Toast.LENGTH_SHORT).show()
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

    override fun onResume() {
        super.onResume()
        if (::tvStatus.isInitialized) {
            tvStatus.text = UiStrings.statusIdle(previewZh)
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }
}

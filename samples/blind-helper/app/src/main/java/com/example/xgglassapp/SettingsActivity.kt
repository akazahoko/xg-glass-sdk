package com.example.xgglassapp

import android.content.Context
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
import com.example.xgglassapp.renderDetectionBackend
import java.util.Locale
import kotlin.math.roundToInt

class SettingsActivity : AppCompatActivity() {

    private lateinit var toolbar: com.google.android.material.appbar.MaterialToolbar
    private lateinit var tvStatus: TextView
    private lateinit var spDevice: Spinner
    private lateinit var etRayNeoIp: EditText

    // Rokid configuration views (simplified - placeholder for now)
    private lateinit var etRokidSecret: EditText

    // API configuration views (shared with the logic module)
    private lateinit var etApiUrl: EditText
    private lateinit var etApiKey: EditText
    private lateinit var spModel: Spinner
    private lateinit var etCustomModel: EditText
    private lateinit var spLanguage: Spinner
    private lateinit var spOcrModel: Spinner
    private lateinit var spDetectionModel: Spinner
    private lateinit var spPerfMode: Spinner
    private lateinit var tvSensitivityValue: TextView
    private lateinit var sbSensitivity: SeekBar
    private lateinit var spEnlargeFilter: Spinner
    private lateinit var swWakeWord: Switch
    private lateinit var tvSpeechRateValue: TextView
    private lateinit var sbSpeechRate: SeekBar
    private lateinit var spVerbosity: Spinner
    private lateinit var swEarcons: Switch
    private lateinit var swVolumeShortcuts: Switch
    private lateinit var swAutoConnect: Switch
    private lateinit var swDocFraming: Switch
    private lateinit var swOfflineFallback: Switch
    private lateinit var swPowerSaver: Switch
    private lateinit var swQuietObstacle: Switch
    private lateinit var tvBackend: TextView
    private lateinit var tvBackendHint: TextView
    private lateinit var btnSaveSettings: Button

    private lateinit var settingsManager: SettingsManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            setContentView(R.layout.activity_settings)
        } catch (e: Exception) {
            Log.e("SettingsActivity", "Failed to set content view", e)
            Toast.makeText(this, "Settings layout error", Toast.LENGTH_SHORT).show()
            return
        }

        settingsManager = SettingsManager(this)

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
                    title = "Settings"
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
            spDevice = findViewById(R.id.spDevice)
            etRayNeoIp = findViewById(R.id.etRayNeoIp)
            etRokidSecret = findViewById(R.id.etRokidSecret)
            etApiUrl = findViewById(R.id.etApiUrl)
            etApiKey = findViewById(R.id.etApiKey)
            spModel = findViewById(R.id.spModel)
            etCustomModel = findViewById(R.id.etCustomModel)
            spLanguage = findViewById(R.id.spLanguage)
            spOcrModel = findViewById(R.id.spOcrModel)
            spDetectionModel = findViewById(R.id.spDetectionModel)
            spPerfMode = findViewById(R.id.spPerfMode)
            tvSensitivityValue = findViewById(R.id.tvSensitivityValue)
            sbSensitivity = findViewById(R.id.sbSensitivity)
            spEnlargeFilter = findViewById(R.id.spEnlargeFilter)
            swWakeWord = findViewById(R.id.swWakeWord)
            tvSpeechRateValue = findViewById(R.id.tvSpeechRateValue)
            sbSpeechRate = findViewById(R.id.sbSpeechRate)
            spVerbosity = findViewById(R.id.spVerbosity)
            swEarcons = findViewById(R.id.swEarcons)
            swVolumeShortcuts = findViewById(R.id.swVolumeShortcuts)
            swAutoConnect = findViewById(R.id.swAutoConnect)
            swDocFraming = findViewById(R.id.swDocFraming)
            swOfflineFallback = findViewById(R.id.swOfflineFallback)
            swPowerSaver = findViewById(R.id.swPowerSaver)
            swQuietObstacle = findViewById(R.id.swQuietObstacle)
            tvBackend = findViewById(R.id.tvBackend)
            tvBackendHint = findViewById(R.id.tvBackendHint)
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
                "Rokid Station Pro (rokid-pro)"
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

            // Load other settings as needed
            etRayNeoIp.setText(settingsManager.getRayNeoIp())

            // Load API settings
            etApiUrl.setText(settingsManager.getApiUrl())
            etApiKey.setText(settingsManager.getApiKey())

            // Load Rokid secret
            etRokidSecret.setText(settingsManager.getRokidSecret())

            // Load model settings (supports preset HKUST vision models + editable Custom ID)
            val modelPresets = listOf(
                "gemini-2.5-flash-lite" to "gemini-2.5-flash-lite",
                "gemini-2.5-flash" to "gemini-2.5-flash",
                "gemini-3.8-flash" to "gemini-3.8-flash",
                "gpt-4.1-mini" to "gpt-4.1-mini",
                "gpt-4o-mini" to "gpt-4o-mini",
                "qwen-vl" to "qwen-vl",
                "Custom" to "Custom",
            )
            val savedModel = settingsManager.getModel().trim()
            val matchesPreset = modelPresets.any { it.second != "Custom" && it.second == savedModel }
            val initialModelSelection = if (matchesPreset) savedModel else "Custom"
            setupSpinner(spModel, initialModelSelection, modelPresets)
            if (matchesPreset) {
                etCustomModel.visibility = View.GONE
            } else {
                etCustomModel.visibility = View.VISIBLE
                etCustomModel.setText(savedModel.takeUnless { it.equals("Custom", ignoreCase = true) } ?: "")
            }
            spModel.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    val selected = parent?.getItemAtPosition(position)?.toString()
                    etCustomModel.visibility = if (selected == "Custom") View.VISIBLE else View.GONE
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            // Load language settings
            setupSpinner(spLanguage, settingsManager.getLanguage().trim().lowercase(), listOf(
                "en (English)" to "en",
                "yue (Cantonese)" to "yue",
            ))

            // Load OCR model settings
            setupSpinner(spOcrModel, settingsManager.getOcrModel().trim().lowercase(), listOf(
                "hybrid" to "hybrid",
                "mlkit-zh (ML Kit offline zh)" to "mlkit-zh",
                "mlkit-en (ML Kit offline en)" to "mlkit-en",
                "vision-ai (Vision AI online)" to "vision-ai",
            ))

            // Load object-detection model settings
            setupSpinner(spDetectionModel, settingsManager.getDetectionModel().trim().lowercase(), listOf(
                "hybrid (YOLO + Cloud AI)" to "hybrid",
                "yolo (On-device YOLOv8n offline)" to "yolo",
                "mlkit (On-device ML Kit offline)" to "mlkit",
                "ai (Vision AI online)" to "ai",
            ))
            spDetectionModel.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    val selected = parent?.getItemAtPosition(position)?.toString() ?: return
                    runCatching {
                        renderDetectionBackend(tvBackend, tvBackendHint, detectionModelRaw(selected))
                    }
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            // Load performance profile settings (all tiers include async Depth)
            val savedPerfMode = when (settingsManager.getPerfMode().trim().lowercase()) {
                "fast", "fast_depth" -> "fast_depth"
                "high_accuracy" -> "high_accuracy"
                else -> "balanced"
            }
            setupSpinner(spPerfMode, savedPerfMode, listOf(
                "Fast (Lite0 INT8 + Depth)" to "fast_depth",
                "Balanced (Lite2 INT8 + Depth)" to "balanced",
                "High Accuracy (70-Class Open-Vocab 320px + Depth)" to "high_accuracy",
            ))

            // Load obstacle sensitivity / range slider (0.5x to 2.0x in 0.1x steps)
            val savedSensitivity = settingsManager.getObstacleSensitivity()
            val initialProgress = ((savedSensitivity - 0.5f) * 10f).roundToInt().coerceIn(0, 15)
            sbSensitivity.progress = initialProgress
            tvSensitivityValue.text = formatSensitivityLabel(savedSensitivity)
            sbSensitivity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val value = 0.5f + (progress.coerceIn(0, 15) * 0.1f)
                    tvSensitivityValue.text = formatSensitivityLabel(value)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })

            // Load enlarge view filter / upscale setting
            setupSpinner(spEnlargeFilter, settingsManager.getEnlargeFilter().trim().lowercase(), listOf(
                "Sharpen (Enhanced Upscale)" to "sharpen",
                "Normal" to "normal",
                "High Contrast" to "high_contrast",
                "Invert Colors" to "invert",
                "Yellow on Black (Low Vision)" to "yellow_on_black",
            ))

            // Load hands-free wake word toggle
            swWakeWord.isChecked = settingsManager.getWakeWordEnabled()

            // Load speech speed slider (0.8x to 2.0x in 0.1x steps)
            val savedSpeechRate = settingsManager.getSpeechRate()
            val initialSpeechProgress = ((savedSpeechRate - 0.8f) * 10f).roundToInt().coerceIn(0, 12)
            sbSpeechRate.progress = initialSpeechProgress
            tvSpeechRateValue.text = formatSpeechRateLabel(savedSpeechRate)
            sbSpeechRate.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val value = 0.8f + (progress.coerceIn(0, 12) * 0.1f)
                    tvSpeechRateValue.text = formatSpeechRateLabel(value)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })

            // Load response verbosity setting
            setupSpinner(spVerbosity, settingsManager.getVerbosity().trim().lowercase(), listOf(
                "Brief (Short & fast)" to "brief",
                "Normal (1-2 sentences)" to "normal",
                "Detailed (Full layout)" to "detailed",
            ))

            // Load audio earcons & hardware button shortcut toggles
            swEarcons.isChecked = settingsManager.getEarconsEnabled()
            swVolumeShortcuts.isChecked = settingsManager.getVolumeShortcutsEnabled()
            swAutoConnect.isChecked = settingsManager.getAutoConnectEnabled()
            swDocFraming.isChecked = settingsManager.getDocFramingEnabled()

            // Load safety & power toggles
            swOfflineFallback.isChecked = settingsManager.getOfflineFallbackEnabled()
            swPowerSaver.isChecked = settingsManager.getPowerSaverEnabled()
            swQuietObstacle.isChecked = settingsManager.getQuietObstacleEnabled()

            // Render the backend indicator from the effective detection model.
            // Read-only reflection of the shared [com.example.xgglassapp.Indicator] helpers
            // used by the main page, so both pages always agree.
            try {
                renderDetectionBackend(tvBackend, tvBackendHint, settingsManager.getDetectionModel())
            } catch (e: Exception) {
                Log.e("SettingsActivity", "Error rendering backend indicator", e)
            }
        } catch (e: Exception) {
            Log.e("SettingsActivity", "Error loading settings", e)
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
            // Validate model selection before persisting any setting so failed validation never partially saves.
            val selectedModel = spModel.selectedItem?.toString() ?: settingsManager.getModel()
            val modelToSave = if (selectedModel == "Custom") {
                val customModel = etCustomModel.text.toString().trim()
                if (customModel.isEmpty()) {
                    Toast.makeText(this, "Please enter a custom model name", Toast.LENGTH_SHORT).show()
                    return
                }
                customModel
            } else {
                selectedModel
            }

            // Save device selection
            settingsManager.setSelectedDevice(
                spDevice.selectedItem?.toString() ?: settingsManager.getSelectedDevice()
            )

            // Save other settings
            settingsManager.setRayNeoIp(etRayNeoIp.text.toString())

            // Save API settings
            settingsManager.setApiUrl(etApiUrl.text.toString())
            settingsManager.setApiKey(etApiKey.text.toString())

            // Save Rokid secret
            settingsManager.setRokidSecret(etRokidSecret.text.toString())

            // Save validated model setting
            settingsManager.setModel(modelToSave)

            // Save language settings
            settingsManager.setLanguage(languageRaw(spLanguage.selectedItem?.toString() ?: settingsManager.getLanguage()))

            // Save OCR model settings (persist the raw token the logic reads)
            settingsManager.setOcrModel(ocrModelRaw(spOcrModel.selectedItem?.toString() ?: settingsManager.getOcrModel()))

            // Save detection model & performance profile settings
            val savedDetection = detectionModelRaw(spDetectionModel.selectedItem?.toString() ?: settingsManager.getDetectionModel())
            settingsManager.setDetectionModel(savedDetection)
            settingsManager.setPerfMode(perfModeRaw(spPerfMode.selectedItem?.toString() ?: settingsManager.getPerfMode()))
            val sensitivity = 0.5f + (sbSensitivity.progress.coerceIn(0, 15) * 0.1f)
            settingsManager.setObstacleSensitivity(sensitivity)
            settingsManager.setEnlargeFilter(
                enlargeFilterRaw(spEnlargeFilter.selectedItem?.toString() ?: settingsManager.getEnlargeFilter())
            )
            settingsManager.setWakeWordEnabled(swWakeWord.isChecked)
            val speechRate = 0.8f + (sbSpeechRate.progress.coerceIn(0, 12) * 0.1f)
            settingsManager.setSpeechRate(speechRate)
            settingsManager.setVerbosity(
                verbosityRaw(spVerbosity.selectedItem?.toString() ?: settingsManager.getVerbosity())
            )
            settingsManager.setEarconsEnabled(swEarcons.isChecked)
            settingsManager.setVolumeShortcutsEnabled(swVolumeShortcuts.isChecked)
            settingsManager.setAutoConnectEnabled(swAutoConnect.isChecked)
            settingsManager.setDocFramingEnabled(swDocFraming.isChecked)
            settingsManager.setOfflineFallbackEnabled(swOfflineFallback.isChecked)
            settingsManager.setPowerSaverEnabled(swPowerSaver.isChecked)
            settingsManager.setQuietObstacleEnabled(swQuietObstacle.isChecked)
            runCatching {
                renderDetectionBackend(tvBackend, tvBackendHint, savedDetection)
            }

            Toast.makeText(this, "Settings saved successfully", Toast.LENGTH_SHORT).show()
            Log.d("SettingsActivity", "Settings saved successfully")
        } catch (e: Exception) {
            Log.e("SettingsActivity", "Error saving settings", e)
            Toast.makeText(this, "Failed to save settings", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------------------------------------------------------------------
    // Spinner adapters
    // ---------------------------------------------------------------------

    // Build a spinner adapter and select the option whose raw value matches [selected]
    // (or the first option if none is present).
    //
    // Each entry is a (display label, raw value) pair: the UI shows the friendly label,
    // but the value persisted and read by the logic module is the raw token. Selecting
    // on the label alone would mis-resolve a stored value that differs from its label
    // (e.g. the model language is stored as "yue" but displayed as "yue (Cantonese)").
    private fun setupSpinner(spinner: Spinner, selected: String, options: List<Pair<String, String>>) {
        val index = options.indexOfFirst { it.second == selected }.takeIf { it >= 0 } ?: 0
        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            options.map { it.first },
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinner.setSelection(index)
    }

    // The settings UI shows friendly labels, but the value persisted must be the
    // exact token read by the logic module.
    private fun languageRaw(selected: String): String = when (selected) {
        "en (English)" -> "en"
        "yue (Cantonese)" -> "yue"
        else -> selected
    }

    private fun ocrModelRaw(selected: String): String = when (selected) {
        "hybrid" -> "hybrid"
        "mlkit-zh (ML Kit offline zh)" -> "mlkit-zh"
        "mlkit-en (ML Kit offline en)" -> "mlkit-en"
        "vision-ai (Vision AI online)" -> "vision-ai"
        else -> selected
    }

    // The object-detection model the obstacle monitor uses. The raw values are the
    // tokens [BlindHelperEntry.resolveDetectionModel] reads, so the persisted value
    // and the resolved [com.xgglass.core.DetectionModel] stay in sync.
    private fun detectionModelRaw(selected: String): String = when (selected) {
        "hybrid (YOLO + Cloud AI)", "hybrid" -> "hybrid"
        "yolo (On-device YOLOv8n offline)", "yolo" -> "yolo"
        "mlkit (On-device ML Kit offline)", "mlkit (Obstacle / Object Detection)", "mlkit" -> "mlkit"
        "ai (Vision AI online)", "ai" -> "ai"
        else -> selected
    }

    private fun formatSpeechRateLabel(value: Float): String {
        val rounded = (value * 10f).roundToInt() / 10f
        val label = when {
            rounded < 1.0f -> "Slow"
            rounded >= 1.6f -> "Very Fast"
            rounded >= 1.2f -> "Fast"
            else -> "Normal"
        }
        return "$label (${"%.1f".format(Locale.US, rounded)}x)"
    }

    private fun verbosityRaw(selected: String): String = when {
        selected.startsWith("Brief", ignoreCase = true) || selected.equals("brief", ignoreCase = true) -> "brief"
        selected.startsWith("Detailed", ignoreCase = true) || selected.equals("detailed", ignoreCase = true) -> "detailed"
        else -> "normal"
    }

    private fun formatSensitivityLabel(value: Float): String {
        val label = when {
            value < 0.9f -> "Conservative — closer alerts"
            value > 1.2f -> "Sensitive — earlier alerts"
            else -> "Normal"
        }
        return "$label (${"%.1f".format(Locale.US, value)}x)"
    }

    private fun perfModeRaw(selected: String): String = when {
        selected.contains("High Accuracy", ignoreCase = true) || selected.equals("high_accuracy", ignoreCase = true) -> "high_accuracy"
        selected.startsWith("Fast", ignoreCase = true) || selected.equals("fast_depth", ignoreCase = true) || selected.equals("fast", ignoreCase = true) -> "fast_depth"
        else -> "balanced"
    }

    private fun enlargeFilterRaw(selected: String): String = when (selected) {
        "Sharpen (Enhanced Upscale)", "sharpen" -> "sharpen"
        "Normal", "normal" -> "normal"
        "High Contrast", "high_contrast" -> "high_contrast"
        "Invert Colors", "invert" -> "invert"
        "Yellow on Black (Low Vision)", "yellow_on_black" -> "yellow_on_black"
        else -> "sharpen"
    }

    override fun onResume() {
        super.onResume()
        if (::tvStatus.isInitialized) {
            tvStatus.text = "Status: idle"
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }
}
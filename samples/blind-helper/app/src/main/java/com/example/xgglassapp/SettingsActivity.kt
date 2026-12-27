package com.example.xgglassapp

import android.content.Context
import android.os.Bundle
import android.util.Log
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.xgglassapp.renderDetectionBackend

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
    private lateinit var spLanguage: Spinner
    private lateinit var spOcrModel: Spinner
    private lateinit var spDetectionModel: Spinner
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
            spLanguage = findViewById(R.id.spLanguage)
            spOcrModel = findViewById(R.id.spOcrModel)
            spDetectionModel = findViewById(R.id.spDetectionModel)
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
                devices.map { it to it },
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

            // Load model settings
            setupSpinner(spModel, settingsManager.getModel(), listOf(
                "Select Model" to "Select Model",
                "gemini-2.5-flash-lite" to "gemini-2.5-flash-lite",
                "gemini-2.5-flash" to "gemini-2.5-flash",
                "claude-sonnet-4-20250514" to "claude-sonnet-4-20250514",
                "Custom" to "Custom",
            ))

            // Load language settings
            setupSpinner(spLanguage, settingsManager.getLanguage(), listOf(
                "en (English)" to "en",
                "yue (Cantonese)" to "yue",
            ))

            // Load OCR model settings
            setupSpinner(spOcrModel, settingsManager.getOcrModel(), listOf(
                "hybrid" to "hybrid",
                "mlkit-zh (ML Kit offline zh)" to "mlkit-zh",
                "mlkit-en (ML Kit offline en)" to "mlkit-en",
                "vision-ai (Vision AI online)" to "vision-ai",
            ))

            // Load object-detection model settings
            setupSpinner(spDetectionModel, settingsManager.getDetectionModel(), listOf(
                "ai (Vision AI online)" to "ai",
                "hybrid" to "hybrid",
                "mlkit (Obstacle / Object Detection)" to "mlkit",
            ))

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
            // Save device selection
            settingsManager.setSelectedDevice(spDevice.selectedItem.toString())

            // Save other settings
            settingsManager.setRayNeoIp(etRayNeoIp.text.toString())

            // Save API settings
            settingsManager.setApiUrl(etApiUrl.text.toString())
            settingsManager.setApiKey(etApiKey.text.toString())

            // Save Rokid secret
            settingsManager.setRokidSecret(etRokidSecret.text.toString())

            // Save model settings
            settingsManager.setModel(spModel.selectedItem?.toString() ?: settingsManager.getModel())

            // Save language settings
            settingsManager.setLanguage(languageRaw(spLanguage.selectedItem?.toString() ?: settingsManager.getLanguage()))

            // Save OCR model settings (persist the raw token the logic reads)
            settingsManager.setOcrModel(ocrModelRaw(spOcrModel.selectedItem?.toString() ?: settingsManager.getOcrModel()))

            // Save detection model settings (persist the raw token the logic reads)
            settingsManager.setDetectionModel(detectionModelRaw(spDetectionModel.selectedItem?.toString() ?: settingsManager.getDetectionModel()))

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
        "ai (Vision AI online)" -> "ai"
        "hybrid" -> "hybrid"
        "mlkit (Obstacle / Object Detection)" -> "mlkit"
        else -> selected
    }

    override fun onResume() {
        super.onResume()
        if (::tvStatus.isInitialized) {
            tvStatus.text = "Status: idle"
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressed()
        return true
    }
}
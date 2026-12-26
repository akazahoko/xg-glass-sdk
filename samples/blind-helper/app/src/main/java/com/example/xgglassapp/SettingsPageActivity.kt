package com.example.xgglassapp

import android.content.Context
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import androidx.appcompat.app.AppCompatActivity
import com.example.xgglassapp.databinding.ActivitySettingsPageBinding
import com.example.xgglassapp.logic.BlindHelperEntry
import com.xgglass.appcontract.AIApiSettings

/**
 * Settings page reachable from the main screen (Settings button / menu item).
 *
 * Displays the currently-configured AI API URL, API key, model, language and
 * OCR model, and lets the user change them. Values are read from/written to
 * SharedPreferences under the "blind_helper_prefs" key.
 */
class SettingsPageActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsPageBinding

    private val prefs by lazy {
        getSharedPreferences("blind_helper_prefs", Context.MODE_PRIVATE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsPageBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.apply {
            title = "Settings"
            setDisplayHomeAsUpEnabled(true)
            setDisplayShowHomeEnabled(true)
        }
        binding.toolbar.setNavigationOnClickListener {
            finish()
        }

        setupApiFields()
        setupModelField()
        setupLanguageField()
        setupOcrModelField()
        setupSaveButton()
    }

    private fun setupApiFields() {
        val url = binding.etApiUrl
        val key = binding.etApiKey
        url.setText(getSetting(AIApiSettings.KEY_BASE_URL))
        key.setText(getSetting(AIApiSettings.KEY_API_KEY))
    }

    private fun setupModelField() {
        val model = binding.spModel
        val options = listOf(
            "gemini-2.5-flash-lite" to "Gemini 2.5 Flash Lite",
            "gemini-2.0-flash" to "Gemini 2.0 Flash",
            "gpt-4o" to "GPT-4o",
        )
        val values = options.map { it.first }
        val labels = options.map { it.second }
        val selected = getSetting(AIApiSettings.KEY_MODEL)
        val idx = values.indexOf(selected)
        model.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            labels,
        )
        model.setSelection(if (idx >= 0) idx else 0)
    }

    private fun setupLanguageField() {
        val language = binding.spLanguage
        val options = listOf(
            "en" to "English",
            "yue" to "Cantonese (Hong Kong)",
        )
        val values = options.map { it.first }
        val labels = options.map { it.second }
        val selected = getSetting(BlindHelperEntry.KEY_LANGUAGE)
        val idx = values.indexOf(selected)
        language.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            labels,
        )
        language.setSelection(if (idx >= 0) idx else 0)
    }

    private fun setupOcrModelField() {
        val ocrModel = binding.spOcrModel
        val options = listOf(
            "hybrid" to "Hybrid (ML Kit + Vision AI)",
            "mlkit-zh" to "ML Kit Offline (Chinese + English)",
            "mlkit-en" to "ML Kit Offline (English / Latin)",
            "vision-ai" to "Vision AI Online (LLM)",
        )
        val values = options.map { it.first }
        val labels = options.map { it.second }
        val selected = getSetting(BlindHelperEntry.KEY_OCR_MODEL)
        val idx = values.indexOf(selected)
        ocrModel.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            labels,
        )
        ocrModel.setSelection(if (idx >= 0) idx else 0)
    }

    private fun setupSaveButton() {
        binding.btnSaveSettings.setOnClickListener {
            saveField(binding.etApiUrl, AIApiSettings.KEY_BASE_URL)
            saveField(binding.etApiKey, AIApiSettings.KEY_API_KEY)
            saveSpinner(binding.spModel, AIApiSettings.KEY_MODEL)
            saveSpinner(binding.spLanguage, BlindHelperEntry.KEY_LANGUAGE)
            saveSpinner(binding.spOcrModel, BlindHelperEntry.KEY_OCR_MODEL)
            finish()
        }
    }

    /** Read the current value stored under [key]. */
    private fun getSetting(key: String): String {
        return prefs.getString(key, "").orEmpty()
    }

    private fun saveField(
        editText: EditText,
        key: String,
    ) {
        val text = editText.text?.toString().orEmpty()
        prefs.edit().putString(key, text).apply()
    }

    private fun saveSpinner(
        spinner: Spinner,
        key: String,
    ) {
        val text = spinner.selectedItem?.toString().orEmpty()
        prefs.edit().putString(key, text).apply()
    }
}
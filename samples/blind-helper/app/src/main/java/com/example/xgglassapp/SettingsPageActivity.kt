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
 * Shows the currently-configured AI API URL, API key, model, language and OCR
 * model, and lets the user change them. Values are persisted in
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
        loadText(binding.etApiUrl, AIApiSettings.KEY_BASE_URL)
        loadText(binding.etApiKey, AIApiSettings.KEY_API_KEY)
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
        val selected = loadSpinner(model, AIApiSettings.KEY_MODEL)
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
        val selected = loadSpinner(language, BlindHelperEntry.KEY_LANGUAGE)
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
        val selected = loadSpinner(ocrModel, BlindHelperEntry.KEY_OCR_MODEL)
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
            saveText(binding.etApiUrl, AIApiSettings.KEY_BASE_URL)
            saveText(binding.etApiKey, AIApiSettings.KEY_API_KEY)
            saveSpinner(binding.spModel, AIApiSettings.KEY_MODEL)
            saveSpinner(binding.spLanguage, BlindHelperEntry.KEY_LANGUAGE)
            saveSpinner(binding.spOcrModel, BlindHelperEntry.KEY_OCR_MODEL)
            finish()
        }
    }

    private fun loadText(
        editText: EditText,
        key: String,
    ): String {
        return editText.text?.toString().orEmpty()
    }

    private fun loadSpinner(
        spinner: Spinner,
        key: String,
    ): String {
        val selected = spinner.selectedItem?.toString().orEmpty()
        return selected
    }

    private fun saveText(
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
package com.example.xgglassapp

import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

import com.xgglass.appcontract.HostEnvironment
import com.xgglass.appcontract.UniversalAppContext
import com.xgglass.appcontract.UserSettingField
import com.example.xgglassapp.databinding.ActivitySettingsBinding

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbar()
        setupDeviceSection()
        setupRokidConfig()
        setupAiSettings()
        setupAiApiSettings()
        setupApplySettings()
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.apply {
            title = "Settings"
            setDisplayHomeAsUpEnabled(true)
            setDisplayShowHomeEnabled(true)
        }
        binding.toolbar.setNavigationOnClickListener {
            finish()
        }
    }

    private fun setupDeviceSection() {
        binding.btnConnect.setOnClickListener {
            showConnectDialog()
        }

        binding.btnDisconnect.setOnClickListener {
            // Disconnect logic removed
            disconnectDevice()
        }
    }

    private fun showConnectDialog() {
        AlertDialog.Builder(this)
            .setTitle("Connect to Device")
            .setMessage("Please enter the RayNeo IP address:")
            .setView(binding.etRayNeoIp)
            .setPositiveButton("Connect") { _, _ ->
                val ip = binding.etRayNeoIp.text.toString()
                if (ip.isNotEmpty()) {
                    // Store IP for connection
                    showToast("Connecting to: $ip")
                    // Actual connection logic would go here
                    connectDevice()
                } else {
                    showToast("Please enter an IP address")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun connectDevice() {
        val ip = binding.etRayNeoIp.text.toString().trim()
        if (ip.isNotEmpty()) {
            // Update status text to show connection attempt
            binding.tvStatus.text = "Status: connecting to $ip"

            // Store the IP for later use
            // In a real app, you would call the appropriate SDK methods here

            // Simulate successful connection after delay
            android.os.Handler().postDelayed({
                if (binding.btnConnect.visibility == View.VISIBLE) {
                    binding.btnConnect.text = "Connected - $ip"
                    binding.tvStatus.text = "Status: connected to $ip"
                    binding.btnDisconnect.visibility = View.VISIBLE
                    binding.etRayNeoIp.visibility = View.GONE
                    // Hide connect dialog
                    hideConnectDialog()
                }
            }, 2000)
        }
    }

    private fun disconnectDevice() {
        binding.tvStatus.text = "Status: idle"
        binding.btnConnect.visibility = View.VISIBLE  // Changed from isVisible to visibility
        binding.btnDisconnect.visibility = View.GONE
        binding.etRayNeoIp.visibility = View.VISIBLE
    }

    private fun setupRokidConfig() {
        binding.btnPickSnLicense.setOnClickListener {
            // Show file picker dialog to select license file
            showToast("Select a .lc license file...")
        }
    }

    private fun setupAiSettings() {
        binding.tvAiSettingsTitle.setOnClickListener {
            showAiSettingsDialog()
        }
    }

    private fun showAiSettingsDialog() {
        val builder = AlertDialog.Builder(this)
        builder.setTitle("AI Settings")

        // Display current AI settings as read-only text
        val aiSettingsText = """
            Current Configuration:

            Temperature: 0.7
            Max Tokens: 2048
            Top P: 0.9
            System Prompt Enabled: Yes
            Debug Mode: No

            To change these values, please contact support.
        """.trimIndent()

        builder.setMessage(aiSettingsText)

        builder.setPositiveButton("OK") { _, _ ->
            // Dialog closed
        }

        val dialog = builder.create()
        dialog.show()
    }

    private fun setupAiApiSettings() {
        setupSpinner(
            binding.spModel,
            listOf(
                "gemini-2.5-flash-lite" to "Gemini 2.5 Flash Lite",
                "gemini-2.0-flash" to "Gemini 2.0 Flash",
                "gpt-4o" to "GPT-4o",
            ),
        )

        setupSpinner(
            binding.spLanguage,
            listOf(
                "en" to "English",
                "yue" to "Cantonese (Hong Kong)",
            ),
        )

        setupSpinner(
            binding.spOcrModel,
            listOf(
                "hybrid" to "Hybrid (ML Kit + Vision AI)",
                "mlkit-zh" to "ML Kit Offline (Chinese + English)",
                "mlkit-en" to "ML Kit Offline (English / Latin)",
                "vision-ai" to "Vision AI Online (LLM)",
            ),
        )
    }

    private fun setupSpinner(
        spinner: Spinner,
        options: List<Pair<String, String>>,
    ) {
        val values = options.map { it.first }
        val labels = options.map { it.second }
        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            labels,
        )
        spinner.setSelection(0)
    }

    private fun setupApplySettings() {
        binding.btnApplySettings.setOnClickListener {
            showToast("All settings applied!")
            // Here you would save all settings to storage
        }
    }

    private fun hideConnectDialog() {
        binding.etRayNeoIp.visibility = View.GONE
    }

    private fun showToast(message: String) {
        // Show a toast notification (simplified - in real app use proper Toast)
        println("Toast: $message")
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressed()
        return true
    }
}
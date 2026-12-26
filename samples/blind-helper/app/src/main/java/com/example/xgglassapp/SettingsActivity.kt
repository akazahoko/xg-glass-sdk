package com.example.xgglassapp

import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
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
        setupConnectDisconnectButtons()
        setupRokidConfig()
        setupAiSettings()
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

    private fun setupConnectDisconnectButtons() {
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

    private fun showConnectDialogState() {
        // Show/hide connection dialog based on state
        // No device context in this sample
        binding.tvStatus.text = "Status: idle"
        binding.btnConnect.visibility = View.VISIBLE
        binding.btnDisconnect.visibility = View.GONE
    }

    private fun setupRokidConfig() {
        val btnPickSnLicense = binding.btnPickSnLicense
        
        btnPickSnLicense.setOnClickListener {
            // Show file picker dialog to select license file
            showToast("Select a .lc license file...")
        }
    }

    private fun setupAiSettings() {
        val tvAiSettings = binding.tvSettingsTitle
        val llSettings = binding.llSettings
        
        tvAiSettings.setOnClickListener {
            showAiSettingsDialog()
        }
        
        // AI settings displayed in dialog when clicked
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

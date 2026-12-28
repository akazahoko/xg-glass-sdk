package com.example.xgglassapp

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import com.example.xgglassapp.SettingsManager
import java.net.HttpURLConnection
import java.net.URL

/**
 * Background worker to check AI API connectivity periodically.
 */
class ApiHealthWorker(
    appContext: Context,
    private val workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    private val settingsManager = SettingsManager(applicationContext)

    private data class ProbeResult(
        val online: Boolean,
        val errorMessage: String? = null,
        val retryable: Boolean = false,
    )

    override suspend fun doWork(): Result {
        try {
            val apiUrl = settingsManager.getApiUrl().trim()
            val apiKey = settingsManager.getApiKey().trim()

            if (apiUrl.isBlank() || apiKey.isBlank()) {
                val message = "Missing API URL or API key"
                Log.w("ApiHealthWorker", "API status: $message")
                updatePrefsWithFailure(applicationContext, apiUrl, message)
                return Result.failure(
                    Data.Builder().putString("error_message", message).build()
                )
            }

            Log.d("ApiHealthWorker", "Checking API connectivity")

            val result = checkApiConnectivity(apiUrl, apiKey)

            return if (result.online) {
                Log.i("ApiHealthWorker", "API is ONLINE")
                updatePrefsWithSuccess(applicationContext, apiUrl)
                Result.success()
            } else {
                val message = result.errorMessage ?: "API Offline"
                Log.w("ApiHealthWorker", "API status: $message")
                updatePrefsWithFailure(applicationContext, apiUrl, message)
                if (result.retryable) {
                    Result.retry()
                } else {
                    Result.failure(
                        Data.Builder().putString("error_message", message).build()
                    )
                }
            }
        } catch (e: Exception) {
            Log.e("ApiHealthWorker", "Error during health check: ${e.message}", e)
            return Result.failure(
                Data.Builder()
                    .putString("error_message", e.message ?: "Unknown error")
                    .build()
            )
        }
    }

    private fun checkApiConnectivity(url: String, apiKey: String): ProbeResult {
        val trimmed = url.trim().trimEnd('/')
        val probeUrl = if (trimmed.endsWith("/chat/completions")) {
            trimmed.removeSuffix("/chat/completions") + "/models"
        } else {
            "$trimmed/models"
        }
        return try {
            val connection = URL(probeUrl).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "GET"
                connection.connectTimeout = 5000
                connection.readTimeout = 10000
                if (apiKey.isNotBlank()) {
                    if (probeUrl.contains("azure-api.net", ignoreCase = true)) {
                        connection.setRequestProperty("api-key", apiKey)
                    } else {
                        connection.setRequestProperty("Authorization", "Bearer $apiKey")
                    }
                }

                val code = connection.responseCode
                when {
                    code in 200..299 -> {
                        Log.d("ApiHealthWorker", "API responded with HTTP $code - ONLINE")
                        ProbeResult(online = true)
                    }
                    code in 500..599 -> {
                        Log.w("ApiHealthWorker", "API returned server error: HTTP $code")
                        ProbeResult(online = false, errorMessage = "HTTP $code", retryable = true)
                    }
                    code > 0 -> {
                        Log.w("ApiHealthWorker", "API returned error: HTTP $code")
                        ProbeResult(online = false, errorMessage = "HTTP $code", retryable = false)
                    }
                    else -> {
                        Log.w("ApiHealthWorker", "Connection failed or no response")
                        ProbeResult(online = false, errorMessage = "No response", retryable = true)
                    }
                }
            } finally {
                connection.disconnect()
            }
        } catch (e: Exception) {
            Log.w("ApiHealthWorker", "Exception during connectivity check: ${e::class.simpleName}: ${e.message}")
            ProbeResult(online = false, errorMessage = e.message ?: "Connection failed", retryable = true)
        }
    }

    private fun updatePrefsWithSuccess(
        context: Context,
        apiUrl: String
    ) {
        val prefs = context.getSharedPreferences("blind_helper_settings", Context.MODE_PRIVATE)
        prefs.edit().apply {
            putBoolean("api_health_check_success", true)
            putString("last_api_url", apiUrl)
            apply()
        }
    }

    private fun updatePrefsWithFailure(
        context: Context,
        apiUrl: String,
        errorMessage: String
    ) {
        val prefs = context.getSharedPreferences("blind_helper_settings", Context.MODE_PRIVATE)
        prefs.edit().apply {
            putBoolean("api_health_check_success", false)
            putString("last_api_url", apiUrl)
            putString("last_error_message", errorMessage)
            putLong("last_failure_timestamp", System.currentTimeMillis())
            apply()
        }
    }

}

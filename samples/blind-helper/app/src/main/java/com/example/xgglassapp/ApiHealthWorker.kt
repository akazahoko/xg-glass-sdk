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

    override suspend fun doWork(): Result {
        try {
            // Read API URL from the shared settings manager since bindings are not available in background
            val apiUrl = settingsManager.getApiUrl()

            Log.d("ApiHealthWorker", "Checking API connectivity at: $apiUrl")

            val result = checkApiConnectivity(apiUrl)

            if (result == true) {
                Log.i("ApiHealthWorker", "API is ONLINE")
                updatePrefsWithSuccess(applicationContext, apiUrl)
                return Result.success()
            } else {
                val message = getErrorMessage(result) ?: "API Offline"
                Log.w("ApiHealthWorker", "API status: $message")
                updatePrefsWithFailure(applicationContext, apiUrl, message)
            }

        } catch (e: Exception) {
            Log.e("ApiHealthWorker", "Error during health check: ${e.message}", e)
            return Result.failure(Data.Builder()
                .putString("error_message", e.message ?: "Unknown error")
                .build())
        }

        // Fallback - should never reach here but added for compiler safety
        return Result.success()
    }

    private suspend fun checkApiConnectivity(url: String): Boolean {
        try {
            // Use HTTP GET request for lightweight connectivity check
            val uri = URL(url)
            val connection = uri.openConnection() as HttpURLConnection

            try {
                connection.connectTimeout = 5000 // 5 second connect timeout
                connection.readTimeout = 10000 // 10 second read timeout

                if (connection.responseCode in 200..299) {
                    Log.d("ApiHealthWorker", "API responded with ${connection.responseCode} - ONLINE")
                    return true
                } else if (connection.responseCode in 400..599) {
                    Log.w("ApiHealthWorker", "API returned error: HTTP ${connection.responseCode}")
                    return false
                } else {
                    Log.w("ApiHealthWorker", "Connection failed or no response")
                    return false
                }
            } finally {
                connection.disconnect()
            }
        } catch (e: Exception) {
            Log.w("ApiHealthWorker", "Exception during connectivity check: ${e.message}", e)
            return false
        }
    }

    private fun getErrorMessage(result: Boolean?): String? {
        // Since we simplified to boolean, this will always be null
        // In a real implementation, you'd track specific error messages
        return null
    }

    private fun updatePrefsWithSuccess(
        context: Context,
        apiUrl: String
    ) {
        val prefs = context.getSharedPreferences("blind_helper_prefs", Context.MODE_PRIVATE)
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
        val prefs = context.getSharedPreferences("blind_helper_prefs", Context.MODE_PRIVATE)
        prefs.edit().apply {
            putBoolean("api_health_check_success", false)
            putString("last_api_url", apiUrl)
            putString("last_error_message", errorMessage)
            putLong("last_failure_timestamp", System.currentTimeMillis())
            apply()
        }
    }

}

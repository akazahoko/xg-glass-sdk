package com.xgglass.core

enum class ActivationSource {
    BUTTON,
    TAP,
    LONG_PRESS,
    VOICE_WAKE,
    MENU,
}

data class SttOptions(
    val languageTag: String,
    val timeoutMs: Long = 10_000L,
)

data class SttResult(
    val text: String,
    val languageTag: String,
    val latencyMs: Long,
)

data class HandPointerResult(
    val tipXNorm: Float,
    val tipYNorm: Float,
    val confidence: Float,
    val timestampMs: Long,
)

data class ImagePreprocessOptions(
    val maxWidth: Int = 1920,
    val quality: Int = 88,
    val skipIfUnderBytes: Int = 0,
)

data class RetryPolicy(
    val maxRetries: Int = 1,
    val promptOnFailure: Boolean = true,
)

suspend fun <T> runWithRetryPrompt(
    policy: RetryPolicy,
    block: suspend () -> Result<T>,
    promptOnFailure: (suspend (Throwable, attempt: Int) -> Boolean)? = null,
): Result<T> {
    var attempt = 0
    while (true) {
        val result = block()
        if (result.isSuccess) return result
        val error = result.exceptionOrNull() ?: IllegalStateException("Operation failed")
        if (attempt >= policy.maxRetries) return result
        attempt += 1
        if (policy.promptOnFailure && promptOnFailure != null &&
            !promptOnFailure(error, attempt)
        ) {
            return result
        }
    }
}

package com.xgglass.core.android

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.xgglass.core.SttOptions
import com.xgglass.core.SttResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

object AndroidSpeechRecognizer {
    @Volatile
    private var appContext: Context? = null
    private val listenMutex = Mutex()

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    suspend fun listenOnce(options: SttOptions): Result<SttResult> =
        listenMutex.withLock {
            try {
                AndroidWakeWordListener.pauseForStt()
                val ctx = appContext
                    ?: return@withLock Result.failure(
                        IllegalStateException("AndroidSpeechRecognizer.init(context) was not called.")
                    )
                val available = withContext(Dispatchers.Main) {
                    SpeechRecognizer.isRecognitionAvailable(ctx)
                }
                if (!available) {
                    return@withLock Result.failure(
                        IllegalStateException("Speech recognition is not available on this device.")
                    )
                }

                val startedAt = System.currentTimeMillis()
                val done = CompletableDeferred<Result<String>>()
                var recognizer: SpeechRecognizer? = null
                try {
                    withContext(Dispatchers.Main) {
                        val sr = SpeechRecognizer.createSpeechRecognizer(ctx)
                        recognizer = sr
                        sr.setRecognitionListener(object : RecognitionListener {
                            override fun onReadyForSpeech(params: Bundle?) {}
                            override fun onBeginningOfSpeech() {}
                            override fun onRmsChanged(rmsdB: Float) {}
                            override fun onBufferReceived(buffer: ByteArray?) {}
                            override fun onEndOfSpeech() {}
                            override fun onPartialResults(partialResults: Bundle?) {}
                            override fun onEvent(eventType: Int, params: Bundle?) {}
                            override fun onError(error: Int) {
                                if (!done.isCompleted) {
                                    done.complete(Result.failure(IllegalStateException(errorMessage(error))))
                                }
                            }
                            override fun onResults(results: Bundle?) {
                                if (done.isCompleted) return
                                val text = results
                                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                    .orEmpty()
                                    .firstOrNull { it.isNotBlank() }
                                    ?.trim()
                                    .orEmpty()
                                done.complete(
                                    if (text.isNotEmpty()) Result.success(text)
                                    else Result.failure(IllegalStateException("No speech recognized"))
                                )
                            }
                        })
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, options.languageTag)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, options.languageTag)
                            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                        }
                        sr.startListening(intent)
                    }
                    val textResult = withTimeoutOrNull(options.timeoutMs) { done.await() }
                        ?: Result.failure(IllegalStateException("Speech recognition timed out"))
                    textResult.fold(
                        onSuccess = { text ->
                            Result.success(
                                SttResult(
                                    text = text,
                                    languageTag = options.languageTag,
                                    latencyMs = System.currentTimeMillis() - startedAt,
                                )
                            )
                        },
                        onFailure = { Result.failure(it) },
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Result.failure(e)
                } finally {
                    recognizer?.let { sr ->
                        withContext(NonCancellable + Dispatchers.Main) {
                            runCatching { sr.cancel() }
                            runCatching { sr.destroy() }
                        }
                    }
                }
            } finally {
                AndroidWakeWordListener.resumeAfterStt()
            }
        }

    suspend fun cancel() = Unit

    private fun errorMessage(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
        SpeechRecognizer.ERROR_CLIENT -> "Speech recognition client error"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission denied"
        SpeechRecognizer.ERROR_NETWORK -> "Network error during speech recognition"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout"
        SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy"
        SpeechRecognizer.ERROR_SERVER -> "Speech recognition server error"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected"
        else -> "Speech recognition error ($code)"
    }
}

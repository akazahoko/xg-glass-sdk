package com.example.xgglassapp.logic

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

object VoiceRecognizer {
    @Volatile
    private var appContext: Context? = null

    private val listenMutex = Mutex()

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    suspend fun listenOnce(modelLanguage: String?, timeoutMs: Long = 10_000L): Result<String> {
        return listenMutex.withLock {
            val ctx = appContext
                ?: return@withLock Result.failure(
                    IllegalStateException("VoiceRecognizer.init(context) was not called.")
                )

            val available = withContext(Dispatchers.Main) {
                SpeechRecognizer.isRecognitionAvailable(ctx)
            }
            if (!available) {
                return@withLock Result.failure(
                    IllegalStateException("Speech recognition is not available on this device.")
                )
            }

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

                        override fun onError(error: Int) {
                            if (!done.isCompleted) {
                                done.complete(Result.failure(IllegalStateException(errorMessage(error))))
                            }
                        }

                        override fun onResults(results: Bundle?) {
                            if (done.isCompleted) return
                            val matches = results
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                .orEmpty()
                            val text = matches.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
                            if (text.isNotEmpty()) {
                                done.complete(Result.success(text))
                            } else {
                                done.complete(Result.failure(IllegalStateException("No speech recognized.")))
                            }
                        }

                        override fun onPartialResults(partialResults: Bundle?) {}
                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })

                    val langTag = LanguageHelper.recognitionLanguage(modelLanguage)
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(
                            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                        )
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    }
                    sr.startListening(intent)
                }

                withTimeoutOrNull(timeoutMs) { done.await() }
                    ?: Result.failure(IllegalStateException("Speech recognition timed out."))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                val srToDestroy = recognizer
                if (srToDestroy != null) {
                    withContext(NonCancellable + Dispatchers.Main) {
                        runCatching { srToDestroy.cancel() }
                        runCatching { srToDestroy.destroy() }
                    }
                }
            }
        }
    }

    private fun errorMessage(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error (check emulator microphone)"
        SpeechRecognizer.ERROR_CLIENT -> "Speech recognition client error"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission denied"
        SpeechRecognizer.ERROR_NETWORK -> "Network error during speech recognition"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout during speech recognition"
        SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy"
        SpeechRecognizer.ERROR_SERVER -> "Speech recognition server error"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected"
        else -> "Speech recognition error ($code)"
    }
}

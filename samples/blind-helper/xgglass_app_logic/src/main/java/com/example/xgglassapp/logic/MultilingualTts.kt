package com.example.xgglassapp.logic

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

object MultilingualTts {
    private const val LOG_TAG = "BlindHelper"

    data class SynthesisResult(
        val wavBytes: ByteArray,
        val voiceDescription: String,
    )

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var tts: TextToSpeech? = null

    private val synthMutex = Mutex()

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private suspend fun ensureEngine(): TextToSpeech {
        val existing = tts
        if (existing != null) return existing

        val ctx = appContext
            ?: throw IllegalStateException("MultilingualTts.init(context) was not called.")

        return withContext(Dispatchers.Main) {
            val again = tts
            if (again != null) return@withContext again

            suspendCancellableCoroutine { cont ->
                var engine: TextToSpeech? = null
                engine = TextToSpeech(ctx) { status ->
                    val inst = engine ?: return@TextToSpeech
                    if (!cont.isActive) return@TextToSpeech
                    if (status != TextToSpeech.SUCCESS) {
                        try {
                            inst.shutdown()
                        } catch (_: Exception) {
                        }
                        cont.resumeWithException(
                            IllegalStateException("TextToSpeech init failed with status $status")
                        )
                        return@TextToSpeech
                    }
                    logCantoneseVoices(inst)
                    tts = inst
                    cont.resume(inst)
                }
                cont.invokeOnCancellation {
                    try {
                        engine?.shutdown()
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    private fun logCantoneseVoices(engine: TextToSpeech) {
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        val yueVoices = voices.filter(::isCantoneseVoice)
        if (yueVoices.isEmpty()) {
            Log.i(LOG_TAG, "TTS init: no yue/zh-HK voices found (total voices=${voices.size})")
        } else {
            val summary = yueVoices.joinToString { v ->
                val installed = v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true
                "${v.name}[${v.locale.toLanguageTag()}, net=${v.isNetworkConnectionRequired}, installed=$installed]"
            }
            Log.i(LOG_TAG, "TTS init: Cantonese voices=$summary")
        }
    }

    private fun isCantoneseVoice(voice: Voice): Boolean {
        val lang = voice.locale.language
        val country = voice.locale.country
        return lang.equals("yue", ignoreCase = true) ||
            (lang.equals("zh", ignoreCase = true) && country.equals("HK", ignoreCase = true))
    }

    private fun selectLocaleOrVoice(engine: TextToSpeech, cantonese: Boolean): Pair<Boolean, String> {
        if (!cantonese) {
            val res = engine.setLanguage(Locale.US)
            return (res >= TextToSpeech.LANG_AVAILABLE) to "en-US"
        }

        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        val installedCantonese = voices.filter { v ->
            isCantoneseVoice(v) &&
                v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true
        }
        val matchedVoice = installedCantonese.firstOrNull { !it.isNetworkConnectionRequired }
            ?: installedCantonese.firstOrNull()

        if (matchedVoice != null) {
            val setResult = runCatching { engine.voice = matchedVoice }.isSuccess
            if (setResult) {
                return true to "${matchedVoice.name} (${matchedVoice.locale.toLanguageTag()})"
            }
        }

        val locales = listOf(
            Locale.forLanguageTag("yue-HK"),
            Locale.forLanguageTag("yue-Hant-HK"),
            Locale.forLanguageTag("zh-HK"),
        )
        for (locale in locales) {
            val res = engine.setLanguage(locale)
            if (res >= TextToSpeech.LANG_AVAILABLE) {
                return true to locale.toLanguageTag()
            }
        }

        return false to "missing"
    }

    suspend fun synthesizeToWav(text: String, cantonese: Boolean): Result<SynthesisResult> {
        return synthMutex.withLock {
            val ctx = appContext
                ?: return@withLock Result.failure(IllegalStateException("MultilingualTts.init(context) was not called."))
            var tempFile: File? = null
            try {
                val engine = ensureEngine()
                val (ok, voiceDesc) = withContext(Dispatchers.Main) {
                    selectLocaleOrVoice(engine, cantonese)
                }
                if (cantonese && !ok) {
                    return@withLock Result.failure(
                        IllegalStateException("Cantonese (yue-HK) voice data is not installed on this device.")
                    )
                }

                val outFile = withContext(Dispatchers.IO) {
                    File.createTempFile("bh_tts_", ".wav", ctx.cacheDir)
                }
                tempFile = outFile

                val utteranceId = "bh_${UUID.randomUUID()}"
                val done = CompletableDeferred<Result<Unit>>()

                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}

                    override fun onDone(id: String?) {
                        if (id == utteranceId && !done.isCompleted) {
                            done.complete(Result.success(Unit))
                        }
                    }

                    @Deprecated("Deprecated in API 21")
                    override fun onError(id: String?) {
                        if (id == utteranceId && !done.isCompleted) {
                            done.complete(Result.failure(IllegalStateException("TTS synthesis failed")))
                        }
                    }

                    override fun onError(id: String?, errorCode: Int) {
                        if (id == utteranceId && !done.isCompleted) {
                            done.complete(
                                Result.failure(IllegalStateException("TTS synthesis error code $errorCode"))
                            )
                        }
                    }
                })

                withContext(Dispatchers.Main) {
                    val res = engine.synthesizeToFile(text, null, outFile, utteranceId)
                    if (res != TextToSpeech.SUCCESS) {
                        throw IllegalStateException("synthesizeToFile returned $res")
                    }
                }

                val synthResult = withTimeoutOrNull(15_000L) { done.await() }
                    ?: return@withLock Result.failure(IllegalStateException("TTS synthesis timed out"))
                synthResult.getOrThrow()

                val bytes = withContext(Dispatchers.IO) {
                    if (outFile.exists()) outFile.readBytes() else ByteArray(0)
                }
                if (bytes.isEmpty()) {
                    return@withLock Result.failure(IllegalStateException("Synthesized WAV file is empty"))
                }

                Result.success(SynthesisResult(bytes, voiceDesc))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                val fileToDelete = tempFile
                if (fileToDelete != null) {
                    withContext(Dispatchers.IO) {
                        runCatching { fileToDelete.delete() }
                    }
                }
            }
        }
    }

    suspend fun speakDirectly(text: String, cantonese: Boolean): Result<String> {
        return synthMutex.withLock {
            try {
                val engine = ensureEngine()
                val (ok, voiceDesc) = withContext(Dispatchers.Main) {
                    selectLocaleOrVoice(engine, cantonese)
                }
                if (cantonese && !ok) {
                    return@withLock Result.failure(
                        IllegalStateException("Cantonese (yue-HK) voice data is not installed on this device.")
                    )
                }

                val utteranceId = "bh_speak_${UUID.randomUUID()}"
                val done = CompletableDeferred<Result<Unit>>()

                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}

                    override fun onDone(id: String?) {
                        if (id == utteranceId && !done.isCompleted) {
                            done.complete(Result.success(Unit))
                        }
                    }

                    @Deprecated("Deprecated in API 21")
                    override fun onError(id: String?) {
                        if (id == utteranceId && !done.isCompleted) {
                            done.complete(Result.failure(IllegalStateException("TTS speak failed")))
                        }
                    }

                    override fun onError(id: String?, errorCode: Int) {
                        if (id == utteranceId && !done.isCompleted) {
                            done.complete(
                                Result.failure(IllegalStateException("TTS speak error code $errorCode"))
                            )
                        }
                    }
                })

                withContext(Dispatchers.Main) {
                    val res = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
                    if (res != TextToSpeech.SUCCESS) {
                        throw IllegalStateException("TTS speak returned $res")
                    }
                }

                val speakResult = withTimeoutOrNull(20_000L) { done.await() }
                    ?: return@withLock Result.failure(IllegalStateException("TTS speak timed out"))
                speakResult.getOrThrow()

                Result.success(voiceDesc)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }
}

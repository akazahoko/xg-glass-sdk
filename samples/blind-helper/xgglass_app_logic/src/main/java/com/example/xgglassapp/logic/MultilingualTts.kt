package com.example.xgglassapp.logic

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** TTS bridge that selects an English or Cantonese (Hong Kong) voice. */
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

    @Volatile
    private var modelLanguage: String? = null

    private val engineMutex = Mutex()
    private val synthMutex = Mutex()

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /** Sets the model language that drives the spoken response voice. */
    fun applyLanguage(modelLanguage: String?) {
        this.modelLanguage = modelLanguage
        if (appContext == null || tts == null) return

        try {
            val engine = tts as? TextToSpeech ?: return

            // Default to Cantonese unless an explicit English locale is requested
            val localeTag = modelLanguage.orEmpty()
            val useEnglish = !localeTag.isBlank() && isEnglishLocale(localeTag)

            if (useEnglish) {
                applyEnglishVoice(engine)
                Log.i(LOG_TAG, "Applied English TTS voice for: $localeTag")
            } else {
                applyCantoneseVoice(engine)
                Log.i(LOG_TAG, "Applied Cantonese TTS voice (default)")
            }
        } catch (e: Exception) {
            Log.e(LOG_TAG, "Failed to apply TTS voice: ${e.message}")
        }
    }

    /** Returns true when the tag matches a common English locale. */
    private fun isEnglishLocale(localeTag: String): Boolean {
        return localeTag.equals("en", ignoreCase = true) ||
            localeTag.equals("en-US", ignoreCase = true) ||
            localeTag.equals("en-GB", ignoreCase = true) ||
            localeTag.equals("en-AU", ignoreCase = true) ||
            localeTag.equals("en-ZA", ignoreCase = true)
    }

    private fun applyCantoneseVoice(engine: TextToSpeech): Boolean {
        try {
            // Try Cantonese locale codes first
            val cantoneseLocales = listOf(
                Locale.forLanguageTag("yue-HK"),
                Locale.forLanguageTag("zh-HK"),
                Locale.forLanguageTag("zh-Hant-HK"),
            )

            for (locale in cantoneseLocales) {
                val res = engine.setLanguage(locale)
                if (res >= TextToSpeech.LANG_AVAILABLE) {
                    Log.i(LOG_TAG, "Applied Cantonese locale: ${locale.toLanguageTag()}")
                    return true
                }
            }

            // Try to find an installed Cantonese voice
            val voices = engine.voices?.filter { !it.isNetworkConnectionRequired } ?: emptyList()
            for (voice in voices) {
                if (isCantoneseVoice(voice)) {
                    engine.voice = voice
                    Log.i(LOG_TAG, "Selected Cantonese voice: ${voice.name} (${voice.locale.toLanguageTag()})")
                    return true
                }
            }
        } catch (e: Exception) {
            Log.e(LOG_TAG, "Failed to apply Cantonese voice: ${e.message}")
        }

        return false
    }

    private fun applyEnglishVoice(engine: TextToSpeech): Boolean {
        try {
            // Try US English locale first
            val res = engine.setLanguage(Locale.US)
            if (res >= TextToSpeech.LANG_AVAILABLE) {
                Log.i(LOG_TAG, "Applied English locale: en-US")
                return true
            }

            // Try other English locales
            val englishLocales = listOf(
                Locale.forLanguageTag("en-GB"),
                Locale.forLanguageTag("en-AU"),
                Locale.forLanguageTag("en-ZA"),
                Locale.US,
            )

            for (locale in englishLocales) {
                val r = engine.setLanguage(locale)
                if (r >= TextToSpeech.LANG_AVAILABLE) {
                    Log.i(LOG_TAG, "Applied English locale: ${locale.toLanguageTag()}")
                    return true
                }
            }

            // Try to find installed English voice
            val voices = engine.voices?.filter { !it.isNetworkConnectionRequired } ?: emptyList()
            for (voice in voices) {
                if (isEnglishVoice(voice)) {
                    engine.voice = voice
                    Log.i(LOG_TAG, "Selected English voice: ${voice.name}")
                    return true
                }
            }
        } catch (e: Exception) {
            Log.e(LOG_TAG, "Failed to apply English voice: ${e.message}")
        }

        return false
    }

    private fun isCantoneseVoice(voice: Voice): Boolean {
        val locale = voice.locale ?: return false

        // Check language or country code for Cantonese/HK
        if (locale.language.equals("yue", ignoreCase = true)) return true
        if (locale.country.equals("HK", ignoreCase = true)) return true

        // Check voice name
        val nameLower = voice.name.lowercase()
        return nameLower.contains("cantonese") ||
            nameLower.contains("hong kong") ||
            nameLower.contains("hk_cantonese")
    }

    private fun isEnglishVoice(voice: Voice): Boolean {
        val locale = voice.locale ?: return false

        // Check language or country code for English
        if (locale.language.equals("en", ignoreCase = true)) return true
        if (locale.country.equals("GB", ignoreCase = true)) return true
        if (locale.country.equals("US", ignoreCase = true)) return true
        if (locale.country.equals("AU", ignoreCase = true)) return true
        if (locale.country.equals("CA", ignoreCase = true)) return true
        if (locale.country.equals("ZA", ignoreCase = true)) return true

        // Check voice name for English indicators (not Chinese)
        val nameLower = voice.name.lowercase()
        return (nameLower.contains("en") ||
                nameLower.contains("english")) &&
            !nameLower.contains("zh") &&
            !nameLower.contains("mandarin") &&
            !nameLower.contains("cantonese") &&
            !nameLower.contains("chinese")
    }

    /** Create the engine and wait for the platform init callback. */
    private suspend fun ensureEngine(): TextToSpeech {
        val ctx = appContext
            ?: throw IllegalStateException("MultilingualTts.init(context) was not called.")

        tts?.let { return it }
        return engineMutex.withLock {
            tts?.let { return@withLock it }
            withContext(Dispatchers.Main.immediate) {
                tts?.let { return@withContext it }
                withTimeout(15_000L) {
                    suspendCancellableCoroutine { continuation ->
                        val engineReference = AtomicReference<TextToSpeech?>()
                        val created = TextToSpeech(ctx) { status ->
                            Handler(Looper.getMainLooper()).post {
                                val initialized = engineReference.get() ?: return@post
                                if (status == TextToSpeech.SUCCESS) {
                                    tts = initialized
                                    logAvailableVoices(initialized)
                                    if (continuation.isActive) continuation.resume(initialized)
                                } else {
                                    initialized.shutdown()
                                    if (continuation.isActive) {
                                        continuation.resumeWithException(
                                            IllegalStateException("TextToSpeech initialization failed ($status)")
                                        )
                                    }
                                }
                            }
                        }
                        engineReference.set(created)
                        continuation.invokeOnCancellation {
                            if (tts !== created) {
                                Handler(Looper.getMainLooper()).post {
                                    if (tts !== created) created.shutdown()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun logAvailableVoices(engine: TextToSpeech) {
        try {
            val voices = engine.voices ?: return
            val installedVoices = voices.filter { v ->
                !(v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) ?: true)
            }
            Log.i(LOG_TAG, "TTS initialized with ${installedVoices.size} installed voices")
        } catch (_: Exception) {}
    }

    suspend fun synthesizeToWav(text: String): Result<SynthesisResult> =
        synthMutex.withLock {
            val ctx = appContext
                ?: return@withLock Result.failure(
                    IllegalStateException("MultilingualTts.init(context) was not called.")
                )
            var tempFile: File? = null
            try {
                val engine = ensureEngine()
                val voiceResult = withContext(Dispatchers.Main.immediate) {
                    applyVoiceForSynthesis(engine)
                }
                val outFile = withContext(Dispatchers.IO) {
                    File.createTempFile("bh_tts_", ".wav", ctx.cacheDir)
                }
                tempFile = outFile
                val utteranceId = "bh_${UUID.randomUUID()}"
                awaitUtterance(engine, utteranceId, 15_000L) {
                    engine.synthesizeToFile(text, null, outFile, utteranceId)
                }

                val bytes = withContext(Dispatchers.IO) {
                    if (outFile.exists()) outFile.readBytes() else ByteArray(0)
                }
                if (bytes.isEmpty()) {
                    return@withLock Result.failure(IllegalStateException("Synthesized WAV file is empty"))
                }
                Result.success(SynthesisResult(bytes, voiceResult))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                tempFile?.delete()
            }
        }

    suspend fun speakDirectly(text: String): Result<String> =
        synthMutex.withLock {
            try {
                val engine = ensureEngine()
                val voiceResult = withContext(Dispatchers.Main.immediate) {
                    applyVoiceForSynthesis(engine)
                }
                val utteranceId = "bh_speak_${UUID.randomUUID()}"
                awaitUtterance(engine, utteranceId, 20_000L) {
                    engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
                }
                Result.success(voiceResult)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private suspend fun awaitUtterance(
        engine: TextToSpeech,
        utteranceId: String,
        timeoutMs: Long,
        start: () -> Int,
    ) {
        withTimeout(timeoutMs) {
            withContext(Dispatchers.Main.immediate) {
                suspendCancellableCoroutine { continuation ->
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) {}

                        override fun onDone(id: String?) {
                            if (id == utteranceId && continuation.isActive) continuation.resume(Unit)
                        }

                        @Deprecated("Deprecated in API 21")
                        override fun onError(id: String?) {
                            if (id == utteranceId && continuation.isActive) {
                                continuation.resumeWithException(
                                    IllegalStateException("Text-to-speech failed.")
                                )
                            }
                        }

                        override fun onError(id: String?, errorCode: Int) {
                            if (id == utteranceId && continuation.isActive) {
                                continuation.resumeWithException(
                                    IllegalStateException("Text-to-speech failed ($errorCode).")
                                )
                            }
                        }
                    })
                    try {
                        val status = start()
                        if (status != TextToSpeech.SUCCESS && continuation.isActive) {
                            continuation.resumeWithException(
                                IllegalStateException("Text-to-speech request failed ($status).")
                            )
                        }
                    } catch (e: Exception) {
                        if (continuation.isActive) continuation.resumeWithException(e)
                    }
                    continuation.invokeOnCancellation {
                        Handler(Looper.getMainLooper()).post { engine.stop() }
                    }
                }
            }
        }
    }

    private fun applyVoiceForSynthesis(engine: TextToSpeech): String {
        val useEnglish = isEnglishLocale(modelLanguage.orEmpty())
        if (useEnglish) {
            if (applyEnglishVoice(engine)) {
                return "en-US"
            }
            throw IllegalStateException("English voice data is not installed on this device.")
        }

        // Try Cantonese locale first
        val cantoneseLocales = listOf(
            Locale.forLanguageTag("yue-HK"),
            Locale.forLanguageTag("zh-HK"),
            Locale.forLanguageTag("zh-Hant-HK"),
        )

        for (locale in cantoneseLocales) {
            val res = engine.setLanguage(locale)
            if (res >= TextToSpeech.LANG_AVAILABLE) {
                return locale.toLanguageTag()
            }
        }

        // Try to find installed Cantonese voice
        try {
            val voices = engine.voices?.filter { !it.isNetworkConnectionRequired } ?: emptyList()
            for (voice in voices) {
                if (isCantoneseVoice(voice)) {
                    engine.voice = voice
                    return "cantonese: ${voice.name}"
                }
            }
        } catch (_: Exception) {}

        throw IllegalStateException("Cantonese (yue-HK) voice data is not installed on this device.")
    }

}
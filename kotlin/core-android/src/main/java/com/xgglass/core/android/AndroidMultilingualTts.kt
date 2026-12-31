package com.xgglass.core.android

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object AndroidMultilingualTts {
    data class SynthesisResult(val wavBytes: ByteArray, val voiceDescription: String)

    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var tts: TextToSpeech? = null
    @Volatile
    private var activeDone: CompletableDeferred<Result<Unit>>? = null
    private val mutex = Mutex()
    private var lastSelectedEngine: TextToSpeech? = null
    private var lastSelectedTag: String? = null
    private var lastSelectedGender: String? = null
    private var lastAllowZhFallback: Boolean = false
    private var lastSpeechRate: Float = 1.0f

    // Android's Voice API does not expose gender; infer it from common engine voice names.
    private val maleVoiceCodes = setOf(
        // English (US / UK / IN / AU)
        "end", "ene", "gbb", "gbd", "rjs", "iol", "iom", "tpd", "aub", "aud", "hid", "hie", "ptd",
        // Cantonese (Google TTS yue-hk-x-*): yud / yue / yuf are male voices
        "yud", "yue", "yuf",
    )
    private val femaleVoiceCodes = setOf(
        // English (US / UK / IN / AU)
        "ena", "enc", "gba", "gbc", "gbg", "fis", "sfg", "iob", "iog", "tpc", "tpf",
        "aua", "auc", "hia", "hic", "cfn", "afs", "pte",
        // Cantonese (Google TTS yue-hk-x-*): jar / yuc are female voices
        "jar", "yuc",
    )

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    suspend fun stop() {
        activeDone?.let {
            if (!it.isCompleted) it.complete(Result.success(Unit))
        }
        withContext(Dispatchers.Main) {
            runCatching { tts?.stop() }
        }
    }

    private suspend fun ensureEngine(): TextToSpeech {
        tts?.let { return it }
        val ctx = appContext
            ?: throw IllegalStateException("AndroidMultilingualTts.init(context) was not called")
        return withContext(Dispatchers.Main) {
            tts?.let { return@withContext it }
            suspendCancellableCoroutine { cont ->
                val initLock = Any()
                var engine: TextToSpeech? = null
                var pendingStatus: Int? = null
                var settled = false
                var cancelled = false

                fun completeInit(inst: TextToSpeech, status: Int) {
                    val shouldShutdown: Boolean
                    val shouldResumeSuccess: Boolean
                    val shouldResumeError: Boolean
                    synchronized(initLock) {
                        if (cancelled || !cont.isActive || settled) {
                            shouldShutdown = tts !== inst
                            shouldResumeSuccess = false
                            shouldResumeError = false
                        } else {
                            settled = true
                            if (status != TextToSpeech.SUCCESS) {
                                shouldShutdown = true
                                shouldResumeSuccess = false
                                shouldResumeError = true
                            } else {
                                tts = inst
                                shouldShutdown = false
                                shouldResumeSuccess = true
                                shouldResumeError = false
                            }
                        }
                    }
                    when {
                        shouldResumeSuccess -> cont.resume(inst)
                        shouldResumeError -> {
                            runCatching { inst.shutdown() }
                            cont.resumeWithException(IllegalStateException("TextToSpeech init failed: $status"))
                        }
                        shouldShutdown -> runCatching { inst.shutdown() }
                    }
                }

                val newEngine = TextToSpeech(ctx) { status ->
                    val inst = synchronized(initLock) {
                        val current = engine
                        if (current == null) {
                            pendingStatus = status
                        }
                        current
                    }
                    if (inst != null) {
                        completeInit(inst, status)
                    }
                }
                val immediateStatus = synchronized(initLock) {
                    engine = newEngine
                    val s = pendingStatus
                    pendingStatus = null
                    s
                }
                if (immediateStatus != null) {
                    completeInit(newEngine, immediateStatus)
                }
                cont.invokeOnCancellation {
                    val shouldShutdown = synchronized(initLock) {
                        cancelled = true
                        if (!settled && tts !== newEngine) {
                            settled = true
                            true
                        } else {
                            false
                        }
                    }
                    if (shouldShutdown) {
                        runCatching { newEngine.shutdown() }
                    }
                }
            }
        }
    }

    private fun isCantoneseVoice(voice: Voice): Boolean {
        val language = voice.locale.language
        val country = voice.locale.country
        return language.equals("yue", true) ||
            (language.equals("zh", true) && country.equals("HK", true))
    }

    private fun isCantoneseTag(languageTag: String?): Boolean =
        languageTag?.lowercase()?.let {
            it.startsWith("yue") || it.startsWith("zh-hk") || it.startsWith("zh-hant")
        } == true

    private fun normalizeVoiceGender(raw: String?): String? = when (raw?.trim()?.lowercase()) {
        "male", "m" -> "male"
        "female", "f" -> "female"
        else -> null
    }

    internal fun inferVoiceGenderFromName(rawName: String?): String? {
        val name = rawName?.lowercase() ?: return null
        val explicitFemale = Regex("female|woman|smtf\\d").containsMatchIn(name)
        val explicitMale = name.contains("male") ||
            Regex("(^|[^a-z])man([^a-z]|$)|smtm\\d").containsMatchIn(name)
        if (explicitFemale) return "female"
        if (explicitMale) return "male"
        val code = Regex("-x-([a-z]{3})").find(name)?.groupValues?.getOrNull(1)
        return when {
            code != null && code in maleVoiceCodes -> "male"
            code != null && code in femaleVoiceCodes -> "female"
            else -> null
        }
    }

    private fun voiceGenderOf(voice: Voice): String? = inferVoiceGenderFromName(voice.name)

    private fun pickVoiceForGender(voices: List<Voice>, desiredGender: String?): Voice? {
        if (desiredGender == null) return null
        return voices
            .filter { voiceGenderOf(it) == desiredGender }
            .sortedWith(
                compareBy<Voice> { it.isNetworkConnectionRequired }
                    .thenByDescending { it.quality }
            )
            .firstOrNull()
    }

    private fun installedVoices(engine: TextToSpeech): List<Voice> =
        runCatching { engine.voices }.getOrNull().orEmpty()
            .filter {
                it.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true
            }

    private fun selectVoice(
        engine: TextToSpeech,
        languageTag: String?,
        allowZhFallback: Boolean = false,
        voiceGender: String? = null,
    ): Pair<Boolean, String> {
        val desiredGender = normalizeVoiceGender(voiceGender)
        val cantonese = isCantoneseTag(languageTag)
        if (!cantonese) {
            val normalizedTag = when {
                languageTag.isNullOrBlank() || languageTag.equals("en", ignoreCase = true) -> "en-US"
                else -> languageTag
            }
            val locale = Locale.forLanguageTag(normalizedTag)
            val result = engine.setLanguage(locale)
            if (result < TextToSpeech.LANG_AVAILABLE) return false to normalizedTag
            if (desiredGender != null) {
                val voices = installedVoices(engine)
                val exactLocale = voices.filter {
                    it.locale.language.equals(locale.language, ignoreCase = true) &&
                        (locale.country.isBlank() ||
                            it.locale.country.equals(locale.country, ignoreCase = true))
                }
                val sameLanguage = voices.filter {
                    it.locale.language.equals(locale.language, ignoreCase = true)
                }
                val matched = pickVoiceForGender(exactLocale, desiredGender)
                    ?: pickVoiceForGender(sameLanguage, desiredGender)
                if (matched != null) {
                    runCatching { engine.voice = matched }
                }
            }
            return true to normalizedTag
        }
        val voices = installedVoices(engine).filter { isCantoneseVoice(it) }
        val matchedByGender = pickVoiceForGender(voices, desiredGender)
        val fallback = voices
            .sortedWith(
                compareBy<Voice> { it.isNetworkConnectionRequired }
                    .thenByDescending { it.quality }
            )
            .firstOrNull()
        val matched = matchedByGender ?: fallback
        if (matched != null) {
            if (runCatching { engine.voice = matched }.isSuccess) {
                return true to matched.locale.toLanguageTag()
            }
        }
        for (locale in listOf(
            Locale.forLanguageTag("yue-HK"),
            Locale.forLanguageTag("yue-Hant-HK"),
            Locale.forLanguageTag("zh-HK"),
        )) {
            if (engine.setLanguage(locale) >= TextToSpeech.LANG_AVAILABLE) {
                return true to locale.toLanguageTag()
            }
        }
        if (allowZhFallback) {
            for (locale in listOf(Locale.TRADITIONAL_CHINESE, Locale.CHINESE)) {
                if (engine.setLanguage(locale) >= TextToSpeech.LANG_AVAILABLE) {
                    return true to "fallback-zh"
                }
            }
        }
        return false to "missing"
    }

    suspend fun synthesizeToWav(
        text: String,
        languageTag: String? = null,
        voiceGender: String? = null,
    ): Result<SynthesisResult> = mutex.withLock {
        val ctx = appContext
            ?: return@withLock Result.failure(IllegalStateException("AndroidMultilingualTts.init(context) was not called"))
        try {
            val engine = ensureEngine()
            val desiredGender = normalizeVoiceGender(voiceGender)
            val (available, voiceDescription) = if (
                engine === lastSelectedEngine &&
                lastSelectedTag == languageTag &&
                lastSelectedGender == desiredGender &&
                !lastAllowZhFallback
            ) {
                true to (lastSelectedTag ?: "en-US")
            } else {
                withContext(Dispatchers.Main) {
                    selectVoice(engine, languageTag, voiceGender = voiceGender)
                }.also { (ok, desc) ->
                    if (ok) {
                        lastSelectedEngine = engine
                        lastSelectedTag = languageTag
                        lastSelectedGender = desiredGender
                        lastAllowZhFallback = false
                    } else {
                        lastSelectedEngine = null
                        lastSelectedTag = null
                        lastSelectedGender = null
                    }
                    if (ok && desc.isNotBlank()) Unit
                }
            }
            val cantonese = isCantoneseTag(languageTag)
            if (cantonese && !available) {
                return@withLock Result.failure(IllegalStateException("Cantonese voice data is not installed"))
            }
            val outFile = withContext(Dispatchers.IO) {
                java.io.File.createTempFile("xgglass_tts_", ".wav", ctx.cacheDir)
            }
            try {
                val utteranceId = "tts-${UUID.randomUUID()}"
                val done = CompletableDeferred<Result<Unit>>()
                activeDone = done
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) {
                        if (id == utteranceId && !done.isCompleted) done.complete(Result.success(Unit))
                    }
                    override fun onStop(id: String?, interrupted: Boolean) {
                        if (id == utteranceId && !done.isCompleted) done.complete(Result.success(Unit))
                    }
                    @Deprecated("Deprecated in API 21")
                    override fun onError(id: String?) {
                        if (id == utteranceId && !done.isCompleted) {
                            done.complete(Result.failure(IllegalStateException("TTS synthesis failed")))
                        }
                    }
                    override fun onError(id: String?, errorCode: Int) {
                        if (id == utteranceId && !done.isCompleted) {
                            done.complete(Result.failure(IllegalStateException("TTS synthesis error $errorCode")))
                        }
                    }
                })
                withContext(Dispatchers.Main) {
                    val status = engine.synthesizeToFile(text, null, outFile, utteranceId)
                    if (status != TextToSpeech.SUCCESS) throw IllegalStateException("TTS synthesis returned $status")
                }
                val result = try {
                    withTimeoutOrNull(15_000L) { done.await() }
                        ?: Result.failure(IllegalStateException("TTS synthesis timed out"))
                } finally {
                    if (activeDone === done) activeDone = null
                }
                result.getOrThrow()
                val bytes = withContext(Dispatchers.IO) {
                    if (outFile.exists()) outFile.readBytes() else ByteArray(0)
                }
                if (bytes.isEmpty()) {
                    Result.failure(IllegalStateException("Synthesized WAV file is empty"))
                } else {
                    Result.success(SynthesisResult(bytes, voiceDescription))
                }
            } finally {
                withContext(Dispatchers.IO) {
                    runCatching { outFile.delete() }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun speakDirectly(
        text: String,
        languageTag: String? = null,
        speechRate: Float = 1.0f,
        voiceGender: String? = null,
    ): Result<String> =
        mutex.withLock {
            var startedEngine: TextToSpeech? = null
            var activeUtteranceDone: CompletableDeferred<Result<Unit>>? = null
            try {
                val engine = ensureEngine()
                startedEngine = engine
                val engineChanged = engine !== lastSelectedEngine
                val desiredGender = normalizeVoiceGender(voiceGender)
                val (available, description) = if (
                    !engineChanged &&
                    lastSelectedTag == languageTag &&
                    lastSelectedGender == desiredGender &&
                    lastAllowZhFallback
                ) {
                    true to (lastSelectedTag ?: "en-US")
                } else {
                    withContext(Dispatchers.Main) {
                        selectVoice(
                            engine,
                            languageTag,
                            allowZhFallback = true,
                            voiceGender = voiceGender,
                        )
                    }.also { (ok, _) ->
                        if (ok) {
                            lastSelectedEngine = engine
                            lastSelectedTag = languageTag
                            lastSelectedGender = desiredGender
                            lastAllowZhFallback = true
                        } else {
                            lastSelectedEngine = null
                            lastSelectedTag = null
                            lastSelectedGender = null
                        }
                    }
                }
                if (!available) {
                    return@withLock Result.failure(IllegalStateException("Requested TTS language is unavailable"))
                }
                val clampedRate = speechRate.coerceIn(0.5f, 2.0f)
                val shouldSetRate = engineChanged || kotlin.math.abs(clampedRate - lastSpeechRate) > 0.001f
                val utteranceId = "direct-${UUID.randomUUID()}"
                val done = CompletableDeferred<Result<Unit>>()
                activeUtteranceDone = done
                activeDone = done
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) {
                        if (id == utteranceId && !done.isCompleted) done.complete(Result.success(Unit))
                    }
                    override fun onStop(id: String?, interrupted: Boolean) {
                        if (id == utteranceId && !done.isCompleted) done.complete(Result.success(Unit))
                    }
                    @Deprecated("Deprecated in API 21")
                    override fun onError(id: String?) {
                        if (id == utteranceId && !done.isCompleted) done.complete(Result.failure(IllegalStateException("TTS speak failed")))
                    }
                    override fun onError(id: String?, errorCode: Int) {
                        if (id == utteranceId && !done.isCompleted) done.complete(Result.failure(IllegalStateException("TTS speak error $errorCode")))
                    }
                })
                withContext(Dispatchers.Main) {
                    if (shouldSetRate) {
                        engine.setSpeechRate(clampedRate)
                        lastSpeechRate = clampedRate
                    }
                    val status = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
                    if (status != TextToSpeech.SUCCESS) throw IllegalStateException("TTS speak returned $status")
                }
                val result = withTimeoutOrNull(20_000L) { done.await() }
                    ?: Result.failure(IllegalStateException("TTS speak timed out"))
                result.fold(
                    onSuccess = { Result.success(description) },
                    onFailure = { Result.failure(it) },
                )
            } catch (ce: CancellationException) {
                startedEngine?.let { eng ->
                    withContext(NonCancellable + Dispatchers.Main) {
                        runCatching { eng.stop() }
                    }
                }
                throw ce
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                if (activeUtteranceDone != null && activeDone === activeUtteranceDone) {
                    activeDone = null
                }
            }
        }
}

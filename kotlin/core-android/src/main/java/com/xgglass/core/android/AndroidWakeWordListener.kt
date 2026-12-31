package com.xgglass.core.android

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.xgglass.core.PassiveListeningConfig
import com.xgglass.core.PassiveVoiceGate
import com.xgglass.core.WakeWordConfig
import com.xgglass.core.WakeWordListeningMode
import com.xgglass.core.WakeWordMatch
import com.xgglass.core.WakeWordMatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

object AndroidWakeWordListener {
    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var running: Boolean = false

    @Volatile
    private var sttSuspended: Boolean = false

    @Volatile
    private var runningMode: WakeWordListeningMode? = null

    private val stateLock = Any()
    private var job: Job? = null
    @Volatile
    private var activeSession: Any? = null
    private val recognizerMutex = Mutex()

    @Volatile
    private var activeRecognizer: SpeechRecognizer? = null

    @Volatile
    private var activeDone: CompletableDeferred<Pair<List<String>, Int?>>? = null

    private val recorderLock = Any()
    private var activeRecorder: AudioRecord? = null

    private data class RecognitionOutcome(
        val candidates: List<String>,
        val errorCode: Int?,
        val started: Boolean,
    )

    private enum class PassiveWaitResult {
        SPEECH_DETECTED,
        PAUSED_OR_STOPPED,
        UNAVAILABLE,
        PERMISSION_DENIED,
    }

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun isRunning(): Boolean = synchronized(stateLock) { running && job?.isActive == true }

    /** Mode of the currently active listener, or null when stopped. */
    fun currentMode(): WakeWordListeningMode? =
        if (isRunning()) runningMode else null

    fun start(
        scope: CoroutineScope,
        config: WakeWordConfig = WakeWordConfig(),
        isPaused: () -> Boolean = { false },
        onWake: suspend (WakeWordMatch) -> Unit,
        onLog: (String) -> Unit = {},
    ) {
        val ctx = appContext ?: run {
            stop()
            onLog("AndroidWakeWordListener.init(context) was not called.")
            return
        }
        val session = Any()
        val previousJob: Job?
        val doneToComplete: CompletableDeferred<Pair<List<String>, Int?>>?
        synchronized(stateLock) {
            previousJob = job
            job = null
            doneToComplete = activeDone
            activeDone = null
            activeSession = session
            running = true
            runningMode = config.mode
        }
        doneToComplete?.complete(emptyList<String>() to null)
        previousJob?.cancel()
        val newJob = scope.launch {
            var backoffMs = config.restartDelayMs.coerceAtLeast(300L)
            var useActiveFallback = config.mode == WakeWordListeningMode.ACTIVE
            var loggedPassiveStart = false
            val sessionActive = { running && activeSession === session }
            try {
                previousJob?.join()
                if (!currentCoroutineContext().isActive || !sessionActive()) {
                    return@launch
                }
                if (config.mode == WakeWordListeningMode.IDLE_PASSIVE) {
                    onLog(
                        "Wake-word listener started in idle passive mode " +
                            "(${config.passive.sampleRateHz} Hz on-device voice-activity gate)."
                    )
                    loggedPassiveStart = true
                }
                loop@ while (currentCoroutineContext().isActive && sessionActive()) {
                    if (sttSuspended || isPaused()) {
                        delay(250L)
                        continue@loop
                    }
                    val available = withContext(Dispatchers.Main) {
                        SpeechRecognizer.isRecognitionAvailable(ctx)
                    }
                    if (!available) {
                        onLog("Wake-word speech recognition is not available on this device.")
                        break@loop
                    }

                    var triggeredPassively = false
                    if (config.mode == WakeWordListeningMode.IDLE_PASSIVE && !useActiveFallback) {
                        when (awaitPassiveSpeech(ctx, config.passive, isPaused, sessionActive)) {
                            PassiveWaitResult.PERMISSION_DENIED -> {
                                onLog("Wake-word listener stopped: microphone permission denied.")
                                break@loop
                            }
                            PassiveWaitResult.UNAVAILABLE -> {
                                if (config.passive.fallbackToActive) {
                                    onLog(
                                        "Idle passive audio gate unavailable; falling back to active wake-word listening."
                                    )
                                    useActiveFallback = true
                                } else {
                                    onLog("Wake-word listener stopped: idle passive audio gate unavailable.")
                                    break@loop
                                }
                                continue@loop
                            }
                            PassiveWaitResult.PAUSED_OR_STOPPED -> {
                                continue@loop
                            }
                            PassiveWaitResult.SPEECH_DETECTED -> {
                                triggeredPassively = true
                                if (sttSuspended || isPaused() || !sessionActive()) {
                                    continue@loop
                                }
                            }
                        }
                    }

                    val timeoutMs = if (triggeredPassively) {
                        config.passive.activeListenTimeoutMs.coerceAtLeast(1_000L)
                    } else {
                        ACTIVE_RECOGNITION_TIMEOUT_MS
                    }
                    val outcome = try {
                        recognizeOnce(
                            ctx = ctx,
                            config = config,
                            timeoutMs = timeoutMs,
                            isPaused = isPaused,
                            isSessionActive = sessionActive,
                        )
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        onLog("Wake-word recognizer error: ${e.message ?: e::class.simpleName}; retrying in ${backoffMs}ms.")
                        delay(backoffMs)
                        backoffMs = (backoffMs * 2L).coerceAtMost(3_000L)
                        continue@loop
                    }

                    if (!outcome.started) {
                        delay(250L)
                        continue@loop
                    }

                    if (!sessionActive() || !currentCoroutineContext().isActive) break@loop
                    if (sttSuspended || isPaused()) {
                        delay(250L)
                        continue@loop
                    }

                    val match = WakeWordMatcher.matchAny(outcome.candidates, config.wakePhrases)
                    if (match != null) {
                        backoffMs = config.restartDelayMs.coerceAtLeast(300L)
                        try {
                            onWake(match)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (e: Exception) {
                            onLog("Wake-word callback error: ${e.message}")
                        }
                        delay(600L)
                        continue@loop
                    }

                    when (outcome.errorCode) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            onLog("Wake-word listener stopped: microphone permission denied.")
                            break@loop
                        }

                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                        null,
                        -> {
                            backoffMs = config.restartDelayMs.coerceAtLeast(300L)
                            delay(config.restartDelayMs)
                        }

                        else -> {
                            onLog("Wake-word listener error (${outcome.errorCode}); retrying in ${backoffMs}ms.")
                            delay(backoffMs)
                            backoffMs = (backoffMs * 2L).coerceAtMost(3_000L)
                        }
                    }
                }
            } finally {
                releaseActiveRecorder()
                synchronized(stateLock) {
                    if (activeSession === session) {
                        running = false
                        job = null
                        runningMode = null
                    }
                }
            }
        }
        val superseded = synchronized(stateLock) {
            if (activeSession === session) {
                job = newJob
                false
            } else {
                true
            }
        }
        if (superseded) {
            newJob.cancel()
        }
    }

    /**
     * Idle passive listening: keeps a low-overhead PCM [AudioRecord] open, runs a purely local
     * energy/voice-activity gate, and releases the recorder as soon as speech is detected so the
     * full [SpeechRecognizer] can take over the microphone. If paused/stopped mid-wait, the
     * recorder is released immediately instead of staying active in the background.
     */
    @SuppressLint("MissingPermission")
    private suspend fun awaitPassiveSpeech(
        ctx: Context,
        config: PassiveListeningConfig,
        isPaused: () -> Boolean,
        isSessionActive: () -> Boolean,
    ): PassiveWaitResult = withContext(Dispatchers.IO) {
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return@withContext PassiveWaitResult.PERMISSION_DENIED
        }
        if (sttSuspended || isPaused() || !isSessionActive()) {
            return@withContext PassiveWaitResult.PAUSED_OR_STOPPED
        }

        val sampleRate = config.sampleRateHz.coerceIn(8_000, 48_000)
        val frameDurationMs = config.frameDurationMs.coerceAtLeast(1)
        val frameSamples = ((sampleRate.toLong() * frameDurationMs) / 1000L)
            .toInt()
            .coerceAtLeast(160)

        val record = createAudioRecord(sampleRate, frameSamples)
            ?: return@withContext PassiveWaitResult.UNAVAILABLE
        synchronized(recorderLock) {
            activeRecorder = record
        }
        try {
            try {
                record.startRecording()
            } catch (e: Exception) {
                return@withContext PassiveWaitResult.UNAVAILABLE
            }
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                return@withContext PassiveWaitResult.UNAVAILABLE
            }

            val gate = PassiveVoiceGate(config)
            val frame = ShortArray(frameSamples)
            while (currentCoroutineContext().isActive) {
                if (sttSuspended || isPaused() || !isSessionActive()) {
                    return@withContext PassiveWaitResult.PAUSED_OR_STOPPED
                }
                val read = try {
                    record.read(frame, 0, frameSamples)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    if (sttSuspended || isPaused() || !isSessionActive()) {
                        return@withContext PassiveWaitResult.PAUSED_OR_STOPPED
                    }
                    return@withContext PassiveWaitResult.UNAVAILABLE
                }
                if (read <= 0) {
                    if (sttSuspended || isPaused() || !isSessionActive()) {
                        return@withContext PassiveWaitResult.PAUSED_OR_STOPPED
                    }
                    if (read < 0) {
                        return@withContext PassiveWaitResult.UNAVAILABLE
                    }
                    continue
                }
                if (sttSuspended || isPaused() || !isSessionActive()) {
                    return@withContext PassiveWaitResult.PAUSED_OR_STOPPED
                }
                if (gate.processSamples(frame, read)) {
                    return@withContext PassiveWaitResult.SPEECH_DETECTED
                }
            }
            PassiveWaitResult.PAUSED_OR_STOPPED
        } finally {
            val shouldRelease = synchronized(recorderLock) {
                if (activeRecorder === record) {
                    activeRecorder = null
                    true
                } else {
                    false
                }
            }
            if (shouldRelease) {
                releaseRecorderDirect(record)
            }
        }
    }

    private fun createAudioRecord(sampleRate: Int, frameSamples: Int): AudioRecord? {
        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) return null
        val bufferSizeBytes = maxOf(minBuffer * 2, frameSamples * 2 * 4)
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
        )
        for (source in sources) {
            val record = try {
                AudioRecord(
                    source,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSizeBytes,
                )
            } catch (_: Exception) {
                null
            } ?: continue
            if (record.state == AudioRecord.STATE_INITIALIZED) {
                return record
            }
            runCatching { record.release() }
        }
        return null
    }

    private fun releaseRecorderDirect(record: AudioRecord?) {
        if (record == null) return
        runCatching { record.stop() }
        runCatching { record.release() }
    }

    private fun releaseActiveRecorder() {
        val record = synchronized(recorderLock) {
            val current = activeRecorder
            activeRecorder = null
            current
        }
        releaseRecorderDirect(record)
    }

    private suspend fun recognizeOnce(
        ctx: Context,
        config: WakeWordConfig,
        timeoutMs: Long,
        isPaused: () -> Boolean,
        isSessionActive: () -> Boolean,
    ): RecognitionOutcome {
        val done = CompletableDeferred<Pair<List<String>, Int?>>()
        var localRecognizer: SpeechRecognizer? = null
        var started = false
        try {
            recognizerMutex.withLock {
                if (sttSuspended || isPaused() || !isSessionActive()) {
                    return@withLock
                }
                withContext(Dispatchers.Main) {
                    val sr = SpeechRecognizer.createSpeechRecognizer(ctx)
                    localRecognizer = sr
                    activeRecognizer = sr
                    activeDone = done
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
                                done.complete(emptyList<String>() to error)
                            }
                        }

                        override fun onResults(results: Bundle?) {
                            if (done.isCompleted) return
                            val list = results
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                .orEmpty()
                            done.complete(list to null)
                        }
                    })
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(
                            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                        )
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, config.languageTag)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, config.languageTag)
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                        putExtra(
                            RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                            1200L,
                        )
                        putExtra(
                            RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                            1000L,
                        )
                        if (config.preferOffline) {
                            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                        }
                    }
                    sr.startListening(intent)
                    started = true
                }
            }

            if (!started) {
                return RecognitionOutcome(emptyList(), null, started = false)
            }

            val (candidates, errorCode) = withTimeoutOrNull(timeoutMs) {
                done.await()
            } ?: (emptyList<String>() to null)
            return RecognitionOutcome(candidates, errorCode, started = true)
        } finally {
            destroyRecognizer(localRecognizer, done)
        }
    }

    fun stop() {
        val jobToCancel: Job?
        val doneToComplete: CompletableDeferred<Pair<List<String>, Int?>>?
        synchronized(stateLock) {
            activeSession = null
            running = false
            runningMode = null
            jobToCancel = job
            job = null
            doneToComplete = activeDone
            activeDone = null
        }
        doneToComplete?.complete(emptyList<String>() to null)
        releaseActiveRecorder()
        jobToCancel?.cancel()
    }

    internal suspend fun pauseForStt() {
        sttSuspended = true
        withContext(NonCancellable) {
            recognizerMutex.withLock {
                val sr = activeRecognizer
                activeRecognizer = null
                val done = activeDone
                activeDone = null
                done?.complete(emptyList<String>() to null)
                if (sr != null) {
                    withContext(Dispatchers.Main) {
                        runCatching { sr.cancel() }
                        runCatching { sr.destroy() }
                    }
                }
            }
            releaseActiveRecorder()
        }
        delay(120L)
    }

    internal fun resumeAfterStt() {
        sttSuspended = false
    }

    private suspend fun destroyRecognizer(
        recognizer: SpeechRecognizer?,
        done: CompletableDeferred<Pair<List<String>, Int?>>,
    ) {
        if (recognizer == null && activeDone !== done) return
        withContext(NonCancellable) {
            recognizerMutex.withLock {
                if (recognizer != null) {
                    withContext(Dispatchers.Main) {
                        runCatching { recognizer.cancel() }
                        runCatching { recognizer.destroy() }
                    }
                }
                if (activeRecognizer === recognizer) {
                    activeRecognizer = null
                }
                if (activeDone === done) {
                    activeDone = null
                }
            }
        }
    }

    private const val ACTIVE_RECOGNITION_TIMEOUT_MS = 12_000L
}

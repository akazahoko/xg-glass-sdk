package com.xgglass.core.android

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.xgglass.core.WakeWordConfig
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

    private val stateLock = Any()
    private var job: Job? = null
    @Volatile
    private var activeSession: Any? = null
    private val recognizerMutex = Mutex()

    @Volatile
    private var activeRecognizer: SpeechRecognizer? = null

    @Volatile
    private var activeDone: CompletableDeferred<Pair<List<String>, Int?>>? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun isRunning(): Boolean = synchronized(stateLock) { running && job?.isActive == true }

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
        }
        doneToComplete?.complete(emptyList<String>() to null)
        previousJob?.cancel()
        val newJob = scope.launch {
            var backoffMs = config.restartDelayMs.coerceAtLeast(300L)
            try {
                previousJob?.join()
                if (!currentCoroutineContext().isActive || !running || activeSession !== session) {
                    return@launch
                }
                while (currentCoroutineContext().isActive && running && activeSession === session) {
                    if (sttSuspended || isPaused()) {
                        delay(250L)
                        continue
                    }
                    val available = withContext(Dispatchers.Main) {
                        SpeechRecognizer.isRecognitionAvailable(ctx)
                    }
                    if (!available) {
                        onLog("Wake-word speech recognition is not available on this device.")
                        break
                    }

                    val done = CompletableDeferred<Pair<List<String>, Int?>>()
                    var localRecognizer: SpeechRecognizer? = null
                    var started = false
                    try {
                        recognizerMutex.withLock {
                            if (sttSuspended || isPaused() || !running || !currentCoroutineContext().isActive) {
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
                                }
                                sr.startListening(intent)
                                started = true
                            }
                        }

                        if (!started) {
                            delay(250L)
                            continue
                        }

                        val (candidates, errorCode) = withTimeoutOrNull(12_000L) {
                            done.await()
                        } ?: (emptyList<String>() to null)

                        destroyRecognizer(localRecognizer, done)
                        localRecognizer = null

                        if (!running || !currentCoroutineContext().isActive) break
                        if (sttSuspended || isPaused()) {
                            delay(250L)
                            continue
                        }

                        val match = WakeWordMatcher.matchAny(candidates, config.wakePhrases)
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
                            continue
                        }

                        when (errorCode) {
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                                onLog("Wake-word listener stopped: microphone permission denied.")
                                break
                            }

                            SpeechRecognizer.ERROR_NO_MATCH,
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                            null,
                            -> {
                                backoffMs = config.restartDelayMs.coerceAtLeast(300L)
                                delay(config.restartDelayMs)
                            }

                            else -> {
                                onLog("Wake-word listener error ($errorCode); retrying in ${backoffMs}ms.")
                                delay(backoffMs)
                                backoffMs = (backoffMs * 2L).coerceAtMost(3_000L)
                            }
                        }
                    } finally {
                        destroyRecognizer(localRecognizer, done)
                    }
                }
            } finally {
                synchronized(stateLock) {
                    if (activeSession === session) {
                        running = false
                        job = null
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

    fun stop() {
        val jobToCancel: Job?
        val doneToComplete: CompletableDeferred<Pair<List<String>, Int?>>?
        synchronized(stateLock) {
            activeSession = null
            running = false
            jobToCancel = job
            job = null
            doneToComplete = activeDone
            activeDone = null
        }
        doneToComplete?.complete(emptyList<String>() to null)
        jobToCancel?.cancel()
    }

    internal suspend fun pauseForStt() {
        sttSuspended = true
        activeDone?.complete(emptyList<String>() to null)
        withContext(NonCancellable) {
            recognizerMutex.withLock {
                val sr = activeRecognizer
                activeRecognizer = null
                if (sr != null) {
                    withContext(Dispatchers.Main) {
                        runCatching { sr.cancel() }
                        runCatching { sr.destroy() }
                    }
                }
            }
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
}

package com.example.xgglassapp.logic

import com.xgglass.appcontract.AIApiSettings
import com.xgglass.appcontract.UniversalAppContext
import com.xgglass.appcontract.UniversalAppEntrySimple
import com.xgglass.appcontract.UniversalCommand
import com.xgglass.appcontract.UserSettingField
import com.xgglass.appcontract.UserSettingInputType
import com.xgglass.core.ApproachRisk
import com.xgglass.core.ApproachTracker
import com.xgglass.core.AssistMode
import com.xgglass.core.AudioSource
import com.xgglass.core.BoundingBoxNorm
import com.xgglass.core.CaptureIssue
import com.xgglass.core.CaptureOptions
import com.xgglass.core.CaptureQuality
import com.xgglass.core.CapturedImage
import com.xgglass.core.ConversationContext
import com.xgglass.core.CropUpscaleOptions
import com.xgglass.core.DepthAnalyzer
import com.xgglass.core.CameraPosition
import com.xgglass.core.DepthEstimate
import com.xgglass.core.DetectedItem
import com.xgglass.core.DetectionModel
import com.xgglass.core.DetectionOptions
import com.xgglass.core.DirectionSector
import com.xgglass.core.DisplayImage
import com.xgglass.core.DisplayImageOptions
import com.xgglass.core.DisplayOptions
import com.xgglass.core.DistanceLevel
import com.xgglass.core.DocumentFramingMath
import com.xgglass.core.EarconType
import com.xgglass.core.FilteredObstacle
import com.xgglass.core.FinderGuidance
import com.xgglass.core.FinderMatch
import com.xgglass.core.ForkDetector
import com.xgglass.core.FramingDirection
import com.xgglass.core.GlassesModel
import com.xgglass.core.HapticPattern
import com.xgglass.core.MotionSensorLocation
import com.xgglass.core.HorizontalZone
import com.xgglass.core.ImageEncoding
import com.xgglass.core.ImageScaleMode
import com.xgglass.core.IntentParser
import com.xgglass.core.LowVisionFilter
import com.xgglass.core.ObjectFinderMath
import com.xgglass.core.ObstacleCategory
import com.xgglass.core.ObstaclePolicy
import com.xgglass.core.ObstacleTracker
import com.xgglass.core.OcrModel
import com.xgglass.core.OcrOptions
import com.xgglass.core.PhotoQuality
import com.xgglass.core.PlayAudioOptions
import com.xgglass.core.ResponseVerbosity
import com.xgglass.core.SpatialAlert
import com.xgglass.core.SpatialMath
import com.xgglass.core.SttOptions
import com.xgglass.core.VideoFrameRateTier
import com.xgglass.core.VideoStreamOptions
import com.xgglass.core.VideoStreamSession
import com.xgglass.core.WakeWordConfig
import com.xgglass.core.WakeWordListeningMode
import com.xgglass.core.parseLowVisionFilter
import com.xgglass.core.parseResponseVerbosity
import com.xgglass.core.android.AndroidCameraGeometry
import com.xgglass.core.android.AndroidHaptics
import com.xgglass.core.android.AndroidImageProcessor
import com.xgglass.core.android.AndroidMotionMonitor
import com.xgglass.core.android.AndroidMultilingualTts
import com.xgglass.core.android.AndroidObjectDetector
import com.xgglass.core.android.AndroidObjectLocator
import com.xgglass.core.android.AndroidOcrEngine
import com.xgglass.core.android.AndroidSpatialAudioPlayer
import com.xgglass.core.android.AndroidSpeechRecognizer
import com.xgglass.core.android.AndroidWakeWordListener
import com.xgglass.core.android.VisionAiClient
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class BlindHelperEntry : UniversalAppEntrySimple {
    override val id: String = "blind_helper"
    override val displayName: String = "Blind Helper"

    enum class ObstacleModeState {
        IDLE,
        STARTING,
        RUNNING,
        STOPPING,
        FAILED,
    }

    private enum class SpeechPriority(val level: Int) { LOW(0), NORMAL(1), URGENT(2) }

    @Volatile
    private var obstacleState = ObstacleModeState.IDLE
    private val obstacleStateMutex = Mutex()
    @Volatile
    private var obstacleJob: Job? = null
    @Volatile
    private var activeVideoSession: VideoStreamSession? = null
    @Volatile
    private var findObjectJob: Job? = null
    @Volatile
    private var findObjectSession: VideoStreamSession? = null
    private val findObjectStarting = AtomicBoolean(false)
    private val detectorSessionLock = Any()
    private var activeDetectorSessions = 0
    private var pendingDetectorClose = false
    private val activeSpeechCount = AtomicInteger(0)
    @Volatile
    private var listeningForVoice = false
    private val speechLock = Any()
    private val speechMutex = Mutex()
    private var activeSpeakJob: Job? = null
    private var activeSpeakPriority: SpeechPriority = SpeechPriority.LOW
    private var activeSpeakStartedAtMs: Long = 0L

    private data class SpatialTrack(
        val consecutiveFrames: Int,
        val lastSeenAtMs: Long,
        val lastAlertAtMs: Long,
    )

    private val spatialTracks = mutableMapOf<String, SpatialTrack>()

    /** Most recent frame-synced on-device detections for live preview bounding-box overlay. */
    val latestDetections = AtomicReference<Pair<Long, List<DetectedItem>>>(0L to emptyList())

    /** Optional callback invoked when a command updates a persisted setting. */
    @Volatile
    var onSettingUpdated: ((key: String, value: String) -> Unit)? = null

    /** Optional callback invoked when a stale test photo is cleared upon starting live camera. */
    @Volatile
    var onTestPhotoCleared: (() -> Unit)? = null

    /** Optional provider returning a fresh [UniversalAppContext] for background callbacks. */
    @Volatile
    var contextProvider: (() -> UniversalAppContext?)? = null

    private val runtimeSensitivityOverride = AtomicReference<Float?>(null)
    private val runtimeQuietOverride = AtomicReference<Boolean?>(null)
    private val conversationContext = ConversationContext()
    private val lastSpokenResponse = AtomicReference<String?>(null)

    private sealed class LastAction {
        data object DescribeScene : LastAction()
        data object ReadText : LastAction()
        data class EnlargeView(val targetObject: String?) : LastAction()
        data class AskQa(val question: String) : LastAction()
        data class FollowUpQa(val question: String) : LastAction()
        data class FindObject(val target: String) : LastAction()
        data object CheckCrosswalk : LastAction()
        data object CheckCurrency : LastAction()
        data object CheckExpiry : LastAction()
        data object IdentifyItem : LastAction()
    }

    @Volatile
    private var lastAction: LastAction? = null

    fun clearRuntimeSensitivityOverride() {
        runtimeSensitivityOverride.set(null)
    }

    fun clearRuntimeQuietOverride() {
        runtimeQuietOverride.set(null)
    }

    fun isWakeWordRunning(): Boolean = AndroidWakeWordListener.isRunning()

    fun startWakeWord(ctx: UniversalAppContext) {
        val runScope = ctx.scope ?: CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val langTag = LanguageHelper.recognitionLanguage(modelLanguage(ctx.settings))
        AndroidWakeWordListener.start(
            scope = runScope,
            config = WakeWordConfig(
                languageTag = langTag,
                mode = WakeWordListeningMode.IDLE_PASSIVE,
            ),
            isPaused = {
                activeSpeechCount.get() > 0 || synchronized(speechLock) { activeSpeakJob?.isActive == true }
            },
            onWake = { match ->
                val freshCtx = contextProvider?.invoke() ?: ctx
                if (freshCtx.client.capabilities.canTriggerHaptics) {
                    freshCtx.client.triggerHaptic(HapticPattern.SHORT_TAP)
                } else {
                    AndroidHaptics.trigger(HapticPattern.SHORT_TAP)
                }
                freshCtx.log("Wake word \"${match.wakePhrase}\" detected")
                playEarconAsync(freshCtx, EarconType.LISTENING)
                val wakeScope = freshCtx.scope ?: runScope
                wakeScope.launch(Dispatchers.Default) {
                    val trailing = match.trailingCommand
                    if (!trailing.isNullOrBlank()) {
                        handleVoiceQuery(freshCtx, trailing)
                    } else {
                        askVoiceCommand().run(freshCtx)
                    }
                }
            },
            onLog = { msg -> (contextProvider?.invoke() ?: ctx).log(msg) },
        )
    }

    fun stopWakeWord() = AndroidWakeWordListener.stop()

    override fun userSettings(): List<UserSettingField> {
        return AIApiSettings.fields(
            defaultBaseUrl = "https://hkust.azure-api.net/hkust-genai/v1/",
            defaultModel = "gemini-2.5-flash-lite",
        ) + listOf(
            UserSettingField(
                key = KEY_LANGUAGE,
                label = "Language",
                hint = "Choose English or Cantonese",
                defaultValue = "en",
                inputType = UserSettingInputType.TEXT,
            ),
            UserSettingField(
                key = KEY_UI_LANGUAGE,
                label = "UI Language",
                hint = "en or zh (English or Traditional Chinese interface)",
                defaultValue = "en",
                inputType = UserSettingInputType.TEXT,
            ),
            UserSettingField(
                key = KEY_OCR_MODEL,
                label = "OCR Model",
                hint = "Select OCR backend",
                defaultValue = "hybrid",
                inputType = UserSettingInputType.TEXT,
            ),
            UserSettingField(
                key = KEY_DETECTION_MODEL,
                label = "Detection Model",
                hint = "hybrid, yolo, mlkit, or vision-ai",
                defaultValue = "hybrid",
                inputType = UserSettingInputType.TEXT,
            ),
            UserSettingField(
                key = KEY_PERF_MODE,
                label = "Performance Mode",
                hint = "fast_depth, balanced, or high_accuracy",
                defaultValue = "balanced",
                inputType = UserSettingInputType.TEXT,
            ),
            UserSettingField(
                key = KEY_OBSTACLE_SENSITIVITY,
                label = "Obstacle Sensitivity",
                hint = "0.5 (closer alerts) to 2.0 (earlier alerts)",
                defaultValue = "1.0",
                inputType = UserSettingInputType.TEXT,
            ),
            UserSettingField(
                key = KEY_ENLARGE_FILTER,
                label = "Enlarge View Filter",
                hint = "sharpen, normal, high_contrast, invert, or yellow_on_black",
                defaultValue = "sharpen",
                inputType = UserSettingInputType.TEXT,
            ),
            UserSettingField(
                key = KEY_WAKE_WORD_ENABLED,
                label = "Hands-Free Wake Word",
                hint = "true or false (listen for Hey Glass / 你好眼鏡)",
                defaultValue = "false",
                inputType = UserSettingInputType.TEXT,
            ),
            UserSettingField(
                key = KEY_SPEECH_RATE,
                label = "Speech Speed",
                hint = "0.8 (slower) to 2.0 (faster)",
                defaultValue = "1.0",
                inputType = UserSettingInputType.TEXT,
            ),
            UserSettingField(
                key = KEY_VOICE_GENDER,
                label = "Speech Voice",
                hint = "female or male",
                defaultValue = "female",
                inputType = UserSettingInputType.TEXT,
            ),
            UserSettingField(
                key = KEY_VERBOSITY,
                label = "Response Verbosity",
                hint = "brief, normal, or detailed",
                defaultValue = "normal",
                inputType = UserSettingInputType.TEXT,
            ),
            UserSettingField(
                key = KEY_EARCONS_ENABLED,
                label = "Audio Earcons",
                hint = "true or false (capture, thinking, listening, error chimes)",
                defaultValue = "true",
                inputType = UserSettingInputType.TEXT,
            ),
            UserSettingField(
                key = KEY_VOLUME_SHORTCUTS,
                label = "Volume Button Shortcuts",
                hint = "true or false (Vol Up: Voice, Vol Down: Describe, Long-press: Obstacle)",
                defaultValue = "true",
                inputType = UserSettingInputType.TEXT,
            ),
            UserSettingField(
                key = KEY_OFFLINE_FALLBACK,
                label = "Auto-Offline Fallback",
                hint = "true or false (use on-device detection and OCR if network drops)",
                defaultValue = "true",
                inputType = UserSettingInputType.TEXT,
            ),
            UserSettingField(
                key = KEY_POWER_SAVER,
                label = "Stillness Power-Saver",
                hint = "true or false (reduce check rate while standing still)",
                defaultValue = "true",
                inputType = UserSettingInputType.TEXT,
            ),
            UserSettingField(
                key = KEY_AUTO_CONNECT,
                label = "Auto-Connect on Launch",
                hint = "true or false (automatically connect on app launch)",
                defaultValue = "false",
                inputType = UserSettingInputType.TEXT,
            ),
            UserSettingField(
                key = KEY_QUIET_OBSTACLE,
                label = "Quiet / Haptic-Only Obstacle Alerts",
                hint = "true or false (beeps and vibration only, no obstacle speech)",
                defaultValue = "false",
                inputType = UserSettingInputType.TEXT,
            ),
            UserSettingField(
                key = KEY_DOC_FRAMING,
                label = "Audio Document Framing Guide",
                hint = "true or false (guide framing before Read Text, Banknote, Expiry)",
                defaultValue = "false",
                inputType = UserSettingInputType.TEXT,
            ),
            UserSettingField(
                key = KEY_USER_HEIGHT_CM,
                label = "Your Height (cm)",
                hint = "100 to 220 (used to calibrate metric depth)",
                defaultValue = "170",
                inputType = UserSettingInputType.TEXT,
            ),
            UserSettingField(
                key = KEY_CAMERA_POSITION,
                label = "Camera Position",
                hint = "auto, phone_chest, or glasses",
                defaultValue = "auto",
                inputType = UserSettingInputType.TEXT,
            ),
            UserSettingField(
                key = KEY_CAMERA_PITCH_OFFSET,
                label = "Camera Tilt Offset (deg)",
                hint = "-30 to 30 (mount tilt adjustment relative to IMU)",
                defaultValue = "0",
                inputType = UserSettingInputType.TEXT,
            ),
        )
    }

    override fun commands(): List<UniversalCommand> {
        return listOf(
            speakWelcomeCommand(),
            describeSceneCommand(),
            readTextCommand(),
            enlargeViewCommand(),
            findObjectCommand(),
            askVoiceCommand(),
            checkCrosswalkCommand(),
            checkCurrencyCommand(),
            checkExpiryCommand(),
            retryLastCommand(),
            toggleWakeWordCommand(),
            startObstacleModeCommand(),
            stopObstacleModeCommand(),
            stopAudioCommand(),
            identifyItemCommand(),
            repeatLastCommand(),
        )
    }

    fun isObstacleModeRunning(): Boolean =
        obstacleState == ObstacleModeState.RUNNING

    fun isFindObjectRunning(): Boolean = findObjectStarting.get() || findObjectJob?.isActive == true

    private fun acquireDetectorSession() {
        synchronized(detectorSessionLock) {
            activeDetectorSessions += 1
        }
    }

    private fun releaseDetectorSession(
        requestClose: Boolean,
        onError: ((Throwable) -> Unit)? = null,
    ) {
        val shouldClose = synchronized(detectorSessionLock) {
            if (requestClose) pendingDetectorClose = true
            if (activeDetectorSessions > 0) activeDetectorSessions -= 1
            if (activeDetectorSessions == 0 && pendingDetectorClose) {
                pendingDetectorClose = false
                true
            } else {
                false
            }
        }
        if (shouldClose) {
            runCatching { AndroidObjectDetector.close() }
                .onFailure { err -> onError?.invoke(err) }
        }
    }

    private suspend fun stopFindObjectAndWait() {
        val job = findObjectJob
        val session = findObjectSession
        findObjectJob = null
        findObjectSession = null
        job?.cancel()
        if (job != null) {
            runCatching { withTimeoutOrNull(3_000L) { job.join() } }
        }
        if (session != null) {
            runCatching { session.stop() }
        }
        latestDetections.set(0L to emptyList())
    }

    fun stopFindObject() {
        val job = findObjectJob
        val session = findObjectSession
        findObjectJob = null
        findObjectSession = null
        job?.cancel()
        if (session != null) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                runCatching { session.stop() }
            }
        }
        latestDetections.set(0L to emptyList())
    }

    fun isSpeaking(): Boolean =
        activeSpeechCount.get() > 0 || synchronized(speechLock) { activeSpeakJob?.isActive == true }

    fun isListeningForVoice(): Boolean = listeningForVoice

    suspend fun interruptSpeech(ctx: UniversalAppContext) {
        cancelActiveSpeech()
        ctx.client.stopAudio()
        ctx.log("Speech interrupted")
    }

    suspend fun triggerVoiceAsk(ctx: UniversalAppContext): Result<Unit> =
        askVoiceCommand().run(ctx)

    /** Route an already-recognised voice utterance (e.g. trailing command after "OK Glass"). */
    suspend fun handleVoiceText(ctx: UniversalAppContext, text: String): Result<Unit> =
        handleVoiceQuery(ctx, text)

    suspend fun triggerDescribeScene(ctx: UniversalAppContext): Result<Unit> =
        describeSceneCommand().run(ctx)

    suspend fun announceConnected(ctx: UniversalAppContext) {
        playEarconAsync(ctx, EarconType.READY)
        val cantonese = LanguageHelper.isCantoneseModelLanguage(modelLanguage(ctx.settings))
        val msg = if (cantonese) {
            "Blind Helper 已連線，準備好。"
        } else {
            "Blind Helper connected and ready."
        }
        announce(ctx, msg)
    }

    private fun earconsEnabled(settings: Map<String, String>): Boolean =
        !settings[KEY_EARCONS_ENABLED].equals("false", ignoreCase = true)

    private fun offlineFallbackEnabled(settings: Map<String, String>): Boolean =
        !settings[KEY_OFFLINE_FALLBACK].equals("false", ignoreCase = true)

    private fun powerSaverEnabled(settings: Map<String, String>): Boolean =
        !settings[KEY_POWER_SAVER].equals("false", ignoreCase = true)

    private fun quietObstacleEnabled(settings: Map<String, String>): Boolean =
        runtimeQuietOverride.get() ?: settings[KEY_QUIET_OBSTACLE].equals("true", ignoreCase = true)

    private fun effectiveObstacleSensitivity(baseSensitivity: Float): Float =
        (runtimeSensitivityOverride.get() ?: baseSensitivity).coerceIn(0.5f, 2.0f)

    private fun docFramingEnabled(settings: Map<String, String>): Boolean =
        settings[KEY_DOC_FRAMING].equals("true", ignoreCase = true)

    private fun recordSpoken(text: String) {
        val trimmed = text.trim()
        if (trimmed.isNotEmpty()) lastSpokenResponse.set(trimmed)
    }

    private fun recordConversation(jpegBytes: ByteArray, prompt: String, reply: String) {
        val trimmed = reply.trim()
        if (jpegBytes.isNotEmpty() && trimmed.isNotEmpty()) {
            conversationContext.record(jpegBytes, prompt, trimmed, System.currentTimeMillis())
        }
    }

    private suspend fun triggerObstacleHaptic(ctx: UniversalAppContext, urgentDouble: Boolean) {
        val pattern = if (urgentDouble) HapticPattern.URGENT_DOUBLE else HapticPattern.WARNING
        if (ctx.client.capabilities.canTriggerHaptics) {
            ctx.client.triggerHaptic(pattern)
        } else {
            AndroidHaptics.trigger(pattern)
        }
    }

    private fun playEarconAsync(ctx: UniversalAppContext, type: EarconType) {
        if (!earconsEnabled(ctx.settings)) return
        val runScope = ctx.scope ?: CoroutineScope(SupervisorJob() + Dispatchers.IO)
        runScope.launch(Dispatchers.IO) {
            AndroidSpatialAudioPlayer.playEarcon(type)
        }
    }

    private fun baseSpeechRate(settings: Map<String, String>): Float =
        (settings[KEY_SPEECH_RATE]?.toFloatOrNull() ?: 1.0f).coerceIn(0.8f, 2.0f)

    private fun verbosityGuidance(verbosity: ResponseVerbosity, cantonese: Boolean): String = if (cantonese) {
        when (verbosity) {
            ResponseVerbosity.BRIEF -> "用一句極簡短句（15字內）回答，只講最主要物件或者障礙。"
            ResponseVerbosity.NORMAL -> "用一至兩句短句子回答。"
            ResponseVerbosity.DETAILED -> "用三至四句清晰詳細描述畫面佈局、大略距離、顏色、可見文字同附近地標。"
        }
    } else {
        when (verbosity) {
            ResponseVerbosity.BRIEF -> "Answer in 1 very short sentence (under 15 words) focusing only on the main object or hazard."
            ResponseVerbosity.NORMAL -> "Answer in 1 to 2 short sentences."
            ResponseVerbosity.DETAILED -> "Answer in 3 to 4 clear sentences covering spatial layout, approximate distances, colors, readable signs, and nearby landmarks."
        }
    }

    fun isObstacleModeActive(): Boolean =
        obstacleState == ObstacleModeState.RUNNING ||
            obstacleState == ObstacleModeState.STARTING ||
            obstacleState == ObstacleModeState.STOPPING

    suspend fun onTap(ctx: UniversalAppContext, count: Int): Result<Unit> {
        if (isFindObjectRunning()) {
            stopFindObject()
            val cantonese = LanguageHelper.isCantoneseModelLanguage(modelLanguage(ctx.settings))
            announce(ctx, if (cantonese) "已停止搜尋。" else "Stopped searching.")
            return Result.success(Unit)
        }
        val speaking = activeSpeechCount.get() > 0 || synchronized(speechLock) { activeSpeakJob?.isActive == true }
        if (speaking) {
            cancelActiveSpeech()
            ctx.client.stopAudio()
            ctx.log("Tap interrupted speech")
            return Result.success(Unit)
        }
        return if (count >= 2) {
            readTextCommand().run(ctx)
        } else {
            describeSceneCommand().run(ctx)
        }
    }

    suspend fun onLongPress(ctx: UniversalAppContext): Result<Unit> {
        return if (isObstacleModeActive()) {
            stopObstacleModeCommand().run(ctx)
        } else {
            startObstacleModeCommand().run(ctx)
        }
    }

    suspend fun stopObstacleMode(ctx: UniversalAppContext): Result<Unit> =
        stopObstacleModeCommand().run(ctx)

    private fun buildAiConfig(settings: Map<String, String>): VisionAiClient.VisionAiConfig {
        return VisionAiClient.VisionAiConfig(
            baseUrl = AIApiSettings.baseUrl(settings),
            model = AIApiSettings.model(settings),
            apiKey = AIApiSettings.apiKey(settings),
        )
    }

    /** The model language the user configured, read once per command. */
    private fun modelLanguage(settings: Map<String, String>): String =
        settings[KEY_LANGUAGE] ?: "en"

    /** Preferred TTS voice gender ("female" or "male"). */
    private fun voiceGender(settings: Map<String, String>): String =
        if (settings[KEY_VOICE_GENDER]?.trim()?.equals("male", ignoreCase = true) == true) {
            "male"
        } else {
            "female"
        }

    private fun cancelActiveSpeech() {
        val jobToCancel = synchronized(speechLock) {
            val current = activeSpeakJob
            activeSpeakJob = null
            activeSpeakPriority = SpeechPriority.LOW
            current
        }
        jobToCancel?.cancel()
    }

    private fun dispatchSpeech(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        text: String,
        priority: SpeechPriority,
        displayText: String? = null,
        speechRate: Float = 1.0f,
    ): Boolean {
        val jobToCancel: Job?
        val newJob: Job
        synchronized(speechLock) {
            val current = activeSpeakJob
            val isRunning = current?.isActive == true
            val elapsed = System.currentTimeMillis() - activeSpeakStartedAtMs
            val allowed = when {
                !isRunning -> true
                priority == SpeechPriority.LOW -> false
                priority == SpeechPriority.URGENT ->
                    activeSpeakPriority.level < SpeechPriority.URGENT.level || elapsed >= 450L
                else -> true
            }
            if (!allowed) return false
            jobToCancel = if (isRunning) current else null
            activeSpeakPriority = priority
            activeSpeakStartedAtMs = System.currentTimeMillis()
            newJob = scope.launch(context = Dispatchers.Default, start = CoroutineStart.LAZY) {
                if (jobToCancel != null) {
                    runCatching { ctx.client.stopAudio() }
                    runCatching { jobToCancel.join() }
                }
                if (displayText != null && ctx.client.capabilities.canDisplayText) {
                    ctx.client.display(displayText, DisplayOptions())
                }
                speechMutex.withLock {
                    speakOnly(ctx, text, speechRate = speechRate)
                }
            }
            activeSpeakJob = newJob
        }
        newJob.invokeOnCompletion {
            synchronized(speechLock) {
                if (activeSpeakJob === newJob) {
                    activeSpeakJob = null
                    activeSpeakPriority = SpeechPriority.LOW
                }
            }
        }
        jobToCancel?.cancel()
        newJob.start()
        return true
    }

    private suspend fun speakOnly(
        ctx: UniversalAppContext,
        text: String,
        speechRate: Float = 1.0f,
    ) {
        val ttsTag = LanguageHelper.ttsLanguageTag(modelLanguage(ctx.settings))
        val ttsGender = voiceGender(ctx.settings)
        val effectiveRate = (baseSpeechRate(ctx.settings) * speechRate).coerceIn(0.8f, 2.0f)
        ctx.log("AI output: $text")
        activeSpeechCount.incrementAndGet()
        try {
            // On phone/emulator, direct Android TTS QUEUE_FLUSH starts in ~100 ms with zero WAV disk I/O.
            if (ctx.environment.model == GlassesModel.SIMULATOR && ctx.client.capabilities.canPlayTts) {
                val directPlay = ctx.client.playAudio(
                    AudioSource.Tts(text, languageTag = ttsTag, voiceGender = ttsGender),
                    PlayAudioOptions(interrupt = true, speechRate = effectiveRate),
                )
                if (directPlay.isSuccess) return
                ctx.log("Direct TTS warning: ${directPlay.exceptionOrNull()?.message ?: "unknown"}")
            }

            if (ctx.client.capabilities.canPlayAudioBytes) {
                val synth = AndroidMultilingualTts.synthesizeToWav(text, ttsTag, voiceGender = ttsGender)
                if (synth.isSuccess) {
                    val res = synth.getOrThrow()
                    ctx.log("TTS (${res.voiceDescription}, ${res.wavBytes.size} bytes)")
                    val played = ctx.client.playAudio(
                        AudioSource.RawBytes(res.wavBytes),
                        PlayAudioOptions(interrupt = true, speechRate = effectiveRate),
                    )
                    if (played.isSuccess) return
                    ctx.log("Audio playback warning: ${played.exceptionOrNull()?.message ?: "unknown"}")
                } else {
                    val errMsg = synth.exceptionOrNull()?.message ?: "unknown"
                    ctx.log("Multilingual TTS synthesis fallback: $errMsg")
                    if (errMsg.contains("not installed", ignoreCase = true)) {
                        ctx.log(
                            "Tip: In Android Settings → Accessibility → Text-to-speech output → ⚙️ → Install voice data → Cantonese (Hong Kong)."
                        )
                    }
                }

                val direct = AndroidMultilingualTts.speakDirectly(
                    text,
                    ttsTag,
                    speechRate = effectiveRate,
                    voiceGender = ttsGender,
                )
                if (direct.isSuccess) {
                    ctx.log("TTS direct (${direct.getOrNull()})")
                    return
                } else {
                    ctx.log("TTS direct fallback warning: ${direct.exceptionOrNull()?.message ?: "unknown"}")
                }
            }

            if (ctx.client.capabilities.canPlayTts) {
                ctx.client.playAudio(
                    AudioSource.Tts(text, languageTag = ttsTag, voiceGender = ttsGender),
                    PlayAudioOptions(interrupt = true, speechRate = effectiveRate),
                ).onFailure { err ->
                    ctx.log("TTS warning: ${err.message ?: err::class.simpleName}")
                }
            }
        } finally {
            activeSpeechCount.decrementAndGet()
        }
    }

    private suspend fun announce(
        ctx: UniversalAppContext,
        text: String,
        displayText: String? = text,
    ) = coroutineScope {
        val jobToCancel: Job?
        val speakJob: Job
        synchronized(speechLock) {
            val current = activeSpeakJob
            activeSpeakPriority = SpeechPriority.NORMAL
            activeSpeakStartedAtMs = System.currentTimeMillis()
            jobToCancel = if (current?.isActive == true) current else null
            speakJob = launch(start = CoroutineStart.LAZY) {
                if (jobToCancel != null) {
                    runCatching { ctx.client.stopAudio() }
                    runCatching { jobToCancel.join() }
                }
                if (displayText != null && ctx.client.capabilities.canDisplayText) {
                    ctx.client.display(displayText, DisplayOptions())
                }
                speechMutex.withLock {
                    speakOnly(ctx, text)
                }
            }
            activeSpeakJob = speakJob
        }
        speakJob.invokeOnCompletion {
            synchronized(speechLock) {
                if (activeSpeakJob === speakJob) {
                    activeSpeakJob = null
                    activeSpeakPriority = SpeechPriority.LOW
                }
            }
        }
        jobToCancel?.cancel()
        speakJob.start()
        speakJob.join()
    }

    private fun stopAudioCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "stop_audio"
        override val title: String = "Stop Speaking"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            stopFindObject()
            cancelActiveSpeech()
            ctx.log("Stopping audio playback")
            return ctx.client.stopAudio()
        }
    }

    private fun speakWelcomeCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "speak_welcome"
        override val title: String = "Speak Welcome (Test TTS)"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            val language = modelLanguage(ctx.settings)
            val hasApiKey = AIApiSettings.apiKey(ctx.settings).isNotBlank()
            val cantonese = LanguageHelper.isCantoneseModelLanguage(language)
            val message = if (cantonese) {
                if (hasApiKey) {
                    "歡迎使用 Blind Helper。語音功能同 AI 設定已經準備好。"
                } else {
                    "歡迎使用 Blind Helper。語音功能運作正常，而家係示範模式。"
                }
            } else {
                if (hasApiKey) {
                    "Welcome to Blind Helper. Text-to-speech and AI settings are ready."
                } else {
                    "Welcome to Blind Helper. Text-to-speech is working in demo mode."
                }
            }
            recordSpoken(message)
            announce(ctx, message)
            return Result.success(Unit)
        }
    }

    private class CaptureQualityException(val issue: CaptureIssue) :
        IllegalStateException("Capture quality issue: $issue")

    private fun captureRetryPromptText(issue: CaptureIssue?, cantonese: Boolean): String = if (cantonese) {
        when (issue) {
            CaptureIssue.TOO_DARK -> "太暗，再影一次"
            CaptureIssue.OVEREXPOSED -> "太光，再影一次"
            CaptureIssue.TOO_BLURRY -> "太矇，請攞穩再影"
            CaptureIssue.NO_CONTENT -> "未影到相，再影一次"
            else -> "再影一次"
        }
    } else {
        when (issue) {
            CaptureIssue.TOO_DARK -> "Too dark, retaking"
            CaptureIssue.OVEREXPOSED -> "Too bright, retaking"
            CaptureIssue.TOO_BLURRY -> "Blurry, hold steady"
            CaptureIssue.NO_CONTENT -> "No image captured, retrying"
            else -> "Retrying photo"
        }
    }

    private fun captureFinalFailureText(issue: CaptureIssue?, cantonese: Boolean): String = if (cantonese) {
        when (issue) {
            CaptureIssue.TOO_DARK -> "相片仍然太暗，請移去光啲嘅地方再試。"
            CaptureIssue.OVEREXPOSED -> "相片仍然太光，請避開強光再試。"
            CaptureIssue.TOO_BLURRY -> "相片仍然太矇，請攞穩再試一次。"
            CaptureIssue.NO_CONTENT -> "未能夠影到相片，請再試一次。"
            else -> "影相失敗，請再試一次。"
        }
    } else {
        when (issue) {
            CaptureIssue.TOO_DARK -> "Photo is still too dark. Please move to better lighting and try again."
            CaptureIssue.OVEREXPOSED -> "Photo is still too bright. Please avoid direct glare and try again."
            CaptureIssue.TOO_BLURRY -> "Photo is still blurry. Please hold steady and try again."
            CaptureIssue.NO_CONTENT -> "No image was captured. Please try again."
            else -> "Photo capture failed. Please try again."
        }
    }

    private fun isBetterCaptureCandidate(candidate: CaptureQuality, best: CaptureQuality?): Boolean {
        if (best == null) return true
        val candidateHasLight = candidate.meanLuma >= 10f
        val bestHasLight = best.meanLuma >= 10f
        if (candidateHasLight != bestHasLight) return candidateHasLight
        return candidate.sharpnessScore > best.sharpnessScore
    }

    private fun clearStaleTestPhotoIfPresent(ctx: UniversalAppContext) {
        if (ctx.environment.model == GlassesModel.SIMULATOR && TestPhotoStore.hasPhoto()) {
            TestPhotoStore.clear()
            ctx.log("Switched back to live camera (cleared test photo)")
            onTestPhotoCleared?.invoke()
        }
    }

    private suspend fun captureOrTestPhoto(ctx: UniversalAppContext): Result<CapturedImage> {
        if (ctx.environment.model == GlassesModel.SIMULATOR) {
            val testBytes = TestPhotoStore.loadBytesOrNull()
            if (testBytes != null && testBytes.isNotEmpty()) {
                ctx.log("Using test photo (${testBytes.size / 1024} KB)")
                return Result.success(
                    CapturedImage(jpegBytes = testBytes, sourceModel = ctx.environment.model)
                )
            }
        }
        val cantonese = LanguageHelper.isCantoneseModelLanguage(modelLanguage(ctx.settings))
        val maxAttempts = 2 // one automatic retry
        var bestImage: CapturedImage? = null
        var bestQuality: CaptureQuality? = null
        var lastFailure: Throwable? = null

        for (attempt in 0 until maxAttempts) {
            val isLastAttempt = attempt == maxAttempts - 1
            val imgRes = ctx.client.capturePhoto(CaptureOptions())
            if (imgRes.isFailure) {
                val error = imgRes.exceptionOrNull()
                    ?: IllegalStateException("Photo capture failed")
                if (error is CancellationException) throw error
                lastFailure = error
                ctx.log(
                    "Capture attempt ${attempt + 1}/$maxAttempts failed: ${error.message ?: error::class.simpleName}"
                )
                if (bestImage != null) {
                    ctx.log("Using previous captured photo after retry failed")
                    return Result.success(bestImage)
                }
                if (!isLastAttempt) {
                    val cue = captureRetryPromptText(null, cantonese)
                    ctx.log("Retry #$attempt capture: $cue")
                    announce(ctx, cue)
                    delay(350L)
                }
                continue
            }

            val img = imgRes.getOrThrow()
            val quality = AndroidImageProcessor.assessCaptureQuality(img.jpegBytes)
                ?: CaptureQuality(meanLuma = 0f, sharpnessScore = 0f, issue = CaptureIssue.NO_CONTENT)
            if (quality.issue == CaptureIssue.NO_CONTENT) {
                // The camera did not actually produce a usable image (empty/decode failure or
                // featureless placeholder frame). Never call this "too blurry"; retry capture.
                val error = CaptureQualityException(CaptureIssue.NO_CONTENT)
                lastFailure = error
                ctx.log(
                    "Capture attempt ${attempt + 1}/$maxAttempts produced no usable image (luma=${"%.1f".format(quality.meanLuma)}, sharpness=${"%.1f".format(quality.sharpnessScore)})"
                )
                if (bestImage != null) {
                    ctx.log("Using previous captured photo after empty retry frame")
                    return Result.success(bestImage)
                }
                if (!isLastAttempt) {
                    val cue = captureRetryPromptText(CaptureIssue.NO_CONTENT, cantonese)
                    ctx.log("Retry #$attempt capture: $cue")
                    announce(ctx, cue)
                    delay(350L)
                }
                continue
            }

            val previousBestQuality = bestQuality
            val candidateIsBetter = isBetterCaptureCandidate(quality, previousBestQuality)
            if (candidateIsBetter) {
                bestImage = img
                bestQuality = quality
            }

            if (quality.isAcceptable) {
                return Result.success(img)
            }

            ctx.log(
                "Capture quality warning: ${quality.issue} (luma=${"%.1f".format(quality.meanLuma)}, sharpness=${"%.1f".format(quality.sharpnessScore)})"
            )
            val currentBest = bestImage
            val currentBestQuality = bestQuality ?: quality
            if (isLastAttempt) {
                val isPitchBlack = currentBestQuality.issue == CaptureIssue.TOO_DARK &&
                    currentBestQuality.meanLuma < 10f
                if (currentBest != null && !isPitchBlack) {
                    ctx.log("Proceeding with best captured photo despite ${currentBestQuality.issue}")
                    return Result.success(currentBest)
                }
                return Result.failure(CaptureQualityException(currentBestQuality.issue))
            }

            val cue = captureRetryPromptText(quality.issue, cantonese)
            ctx.log("Retry #$attempt capture: $cue")
            announce(ctx, cue)
            delay(350L)
        }
        return Result.failure(
            lastFailure ?: IllegalStateException("Photo capture failed")
        )
    }

    private fun framingGuidanceText(direction: FramingDirection, cantonese: Boolean): String? = if (cantonese) {
        when (direction) {
            FramingDirection.READY -> null
            FramingDirection.NO_TEXT -> "未見到文字，請對準文件"
            FramingDirection.MOVE_LEFT -> "向左移少少"
            FramingDirection.MOVE_RIGHT -> "向右移少少"
            FramingDirection.MOVE_UP -> "向上移少少"
            FramingDirection.MOVE_DOWN -> "向下移少少"
            FramingDirection.MOVE_BACK -> "移後少少"
            FramingDirection.MOVE_CLOSER -> "移近少少"
            FramingDirection.HOLD_STEADY -> "請攞穩少少"
        }
    } else {
        when (direction) {
            FramingDirection.READY -> null
            FramingDirection.NO_TEXT -> "No text in view, aim at the document"
            FramingDirection.MOVE_LEFT -> "Move slightly left"
            FramingDirection.MOVE_RIGHT -> "Move slightly right"
            FramingDirection.MOVE_UP -> "Move slightly up"
            FramingDirection.MOVE_DOWN -> "Move slightly down"
            FramingDirection.MOVE_BACK -> "Move slightly back"
            FramingDirection.MOVE_CLOSER -> "Move slightly closer"
            FramingDirection.HOLD_STEADY -> "Hold steady"
        }
    }

    private suspend fun captureGuidedDocumentPhoto(
        ctx: UniversalAppContext,
        cantonese: Boolean,
    ): Result<CapturedImage> {
        val hasTestPhoto = ctx.environment.model == GlassesModel.SIMULATOR &&
            TestPhotoStore.hasPhoto()
        if (hasTestPhoto ||
            !docFramingEnabled(ctx.settings) ||
            !ctx.client.capabilities.canStreamVideo
        ) {
            return captureOrTestPhoto(ctx)
        }

        val streamRes = ctx.client.startVideoStream(
            VideoStreamOptions(
                preferredWidth = 640,
                preferredHeight = 480,
                frameRateTier = VideoFrameRateTier.MEDIUM,
            )
        )
        val session = streamRes.getOrNull()
        if (session == null) {
            ctx.log(
                "doc_framing: stream unavailable (${streamRes.exceptionOrNull()?.message ?: "unknown"}), falling back to capture"
            )
            return captureOrTestPhoto(ctx)
        }

        val frameChannel = Channel<ByteArray>(Channel.CONFLATED)
        val runScope = ctx.scope ?: CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val collectorJob = runScope.launch(Dispatchers.Default) {
            try {
                session.frames.collect { frame ->
                    if (!frame.endOfStream && frame.bytes.isNotEmpty()) {
                        frameChannel.trySend(frame.bytes)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                ctx.log("doc_framing: frame collector error: ${e.message ?: e::class.simpleName}")
            } finally {
                frameChannel.close()
            }
        }

        val startMs = System.currentTimeMillis()
        val maxDurationMs = 3_500L
        var lastCoachAtMs = 0L
        var bestBytes: ByteArray? = null
        var bestBoxCount = -1
        var bestSharpness = -1f
        var readyBytes: ByteArray? = null

        try {
            ctx.log("doc_framing: guiding document alignment (up to 3.5s)")
            while (System.currentTimeMillis() - startMs < maxDurationMs) {
                val remainingMs = (maxDurationMs - (System.currentTimeMillis() - startMs)).coerceAtLeast(100L)
                val receiveResult = withTimeoutOrNull(minOf(600L, remainingMs)) {
                    frameChannel.receiveCatching()
                } ?: continue
                if (receiveResult.isClosed) break
                val frameBytes = receiveResult.getOrNull() ?: continue

                val quality = AndroidImageProcessor.assessCaptureQuality(frameBytes)
                if (quality == null || quality.issue == CaptureIssue.NO_CONTENT) {
                    // Ignore blank/placeholder or undecodable frames so we never coach the user
                    // that a frame is blurry before a real image has been captured.
                    ctx.log("doc_framing: ignoring unusable stream frame")
                    continue
                }
                val detectRemainingMs = (maxDurationMs - (System.currentTimeMillis() - startMs)).coerceAtLeast(100L)
                val boxes = withTimeoutOrNull(detectRemainingMs) {
                    AndroidOcrEngine.detectTextBoxes(frameBytes)
                }?.getOrDefault(emptyList()) ?: continue
                val sharpness = quality.sharpnessScore
                val assessment = DocumentFramingMath.assess(boxes, sharpness)

                val isBetter = bestBytes == null ||
                    assessment.textBoxCount > bestBoxCount ||
                    (assessment.textBoxCount == bestBoxCount && sharpness > bestSharpness)
                if (isBetter) {
                    bestBytes = frameBytes
                    bestBoxCount = assessment.textBoxCount
                    bestSharpness = sharpness
                }

                if (assessment.isReady) {
                    ctx.log(
                        "doc_framing: READY (boxes=${assessment.textBoxCount}, sharpness=${"%.1f".format(sharpness)}, ${System.currentTimeMillis() - startMs} ms)"
                    )
                    readyBytes = frameBytes
                    break
                }

                val now = System.currentTimeMillis()
                if (now - lastCoachAtMs >= 1_100L) {
                    val cue = framingGuidanceText(assessment.direction, cantonese)
                    if (cue != null) {
                        lastCoachAtMs = now
                        ctx.log("doc_framing: ${assessment.direction} (boxes=${assessment.textBoxCount}) -> $cue")
                        dispatchSpeech(
                            scope = runScope,
                            ctx = ctx,
                            text = cue,
                            priority = SpeechPriority.NORMAL,
                            displayText = cue,
                        )
                    }
                }
            }
        } finally {
            frameChannel.close()
            collectorJob.cancel()
            if (lastCoachAtMs > 0L) {
                cancelActiveSpeech()
                withContext(NonCancellable) {
                    runCatching { ctx.client.stopAudio() }
                }
            }
            withContext(NonCancellable) {
                runCatching { session.stop() }
            }
        }

        val chosenBytes = readyBytes ?: bestBytes
        return if (chosenBytes != null && chosenBytes.isNotEmpty()) {
            Result.success(CapturedImage(jpegBytes = chosenBytes, sourceModel = ctx.environment.model))
        } else {
            ctx.log("doc_framing: no stream frames received, falling back to capture")
            captureOrTestPhoto(ctx)
        }
    }

    private suspend fun handleCaptureError(ctx: UniversalAppContext, tag: String, error: Throwable): Result<Unit> {
        playEarconAsync(ctx, EarconType.ERROR)
        ctx.log("$tag: failed: ${error.message ?: error::class.simpleName}")
        val cantonese = LanguageHelper.isCantoneseModelLanguage(modelLanguage(ctx.settings))
        val issue = (error as? CaptureQualityException)?.issue
        announce(ctx, captureFinalFailureText(issue, cantonese))
        return Result.failure(error)
    }

    private fun describeSceneCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "describe_scene"
        override val title: String = "Describe Scene"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            lastAction = LastAction.DescribeScene
            if (!ctx.client.capabilities.canCapturePhoto) {
                return Result.failure(IllegalStateException("describe_scene: selected device cannot capture photos"))
            }

            ctx.log("describe_scene: capturing photo")
            val image = captureOrTestPhoto(ctx).getOrElse { error ->
                return handleCaptureError(ctx, "describe_scene", error)
            }
            playEarconAsync(ctx, EarconType.CAPTURE)
            ctx.onCapturedImage?.invoke(image)

            val kb = (image.jpegBytes.size + 1023) / 1024
            val language = modelLanguage(ctx.settings)
            val cantonese = LanguageHelper.isCantoneseModelLanguage(language)
            val useOfflineFallback = offlineFallbackEnabled(ctx.settings)
            val config = buildAiConfig(ctx.settings)
            if (config.apiKey.isBlank()) {
                val demoMessage = if (cantonese) {
                    "已經影咗相（${kb} KB）。示範模式：請喺設定輸入 API 金鑰以啟用真實畫面描述。"
                } else {
                    "Photo captured (${kb} KB). Demo mode: add an API key in AI Settings to enable real scene descriptions."
                }
                announce(ctx, demoMessage)
                return Result.success(Unit)
            }

            val verbosity = parseResponseVerbosity(ctx.settings[KEY_VERBOSITY])
            val lengthRule = verbosityGuidance(verbosity, cantonese)
            val systemPrompt = if (cantonese) {
                "你係一對智能眼鏡入面嘅視障輔助助手。請用自然香港廣東話（繁體中文）簡潔清晰咁回答，唔好用任何 markdown 符號或者項目符號，以安全為先。"
            } else {
                "You are an assistive guide inside smart glasses for a blind user. Be concise, clear, and safety-focused. Do not use markdown or bullet symbols."
            }
            val userPrompt = if (cantonese) {
                "描述我前面見到嘅嘢，講出主要物件、位置同任何障礙物。$lengthRule"
            } else {
                "Describe what is in front of me. Mention the main objects, layout, and any obstacles. $lengthRule"
            }

            playEarconAsync(ctx, EarconType.THINKING)
            ctx.log("describe_scene: calling AI...")
            val result = VisionAiClient.analyzeImage(
                config = config,
                jpegBytes = image.jpegBytes,
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                maxTokens = 1024,
                detail = "low",
            )
            return result.fold(
                onSuccess = { res ->
                    ctx.log(
                        "describe_scene: AI ${res.latencyMs} ms (${res.resolvedModel}, ${res.compressedBytes / 1024} KB)"
                    )
                    recordConversation(image.jpegBytes, userPrompt, res.text)
                    recordSpoken(res.text)
                    announce(ctx, res.text)
                    Result.success(Unit)
                },
                onFailure = { error ->
                    ctx.log("describe_scene: AI failed: ${error.message ?: error::class.simpleName}")
                    if (useOfflineFallback) {
                        val offlineSummary = runOfflineSceneFallback(
                            ctx = ctx,
                            jpegBytes = image.jpegBytes,
                            cantonese = cantonese,
                            includeOcr = false,
                        )
                        if (offlineSummary != null) {
                            ctx.log("describe_scene: offline fallback succeeded")
                            recordSpoken(offlineSummary)
                            announce(ctx, offlineSummary)
                            return@fold Result.success(Unit)
                        }
                    }
                    playEarconAsync(ctx, EarconType.ERROR)
                    val errText = if (cantonese) {
                        "唔好意思，AI 連線失敗，請檢查網絡或者 API 設定。"
                    } else {
                        "Sorry, AI request failed. Please check your internet or API settings."
                    }
                    announce(ctx, errText)
                    Result.failure(error)
                },
            )
        }
    }

    private fun resolveOcrModel(settings: Map<String, String>): OcrModel {
        return when (settings[KEY_OCR_MODEL]?.trim()?.lowercase()) {
            "mlkit-zh", "mlkit_chinese", "chinese", "zh" -> OcrModel.MLKIT_CHINESE
            "mlkit-en", "mlkit_latin", "latin", "en" -> OcrModel.MLKIT_LATIN
            "vision-ai", "vision_ai", "ai", "llm", "online" -> OcrModel.VISION_AI
            else -> OcrModel.HYBRID
        }
    }

    /**
     * The object-detection strategy used by the on-device obstacle monitor.
     *
     * Reads the dedicated [KEY_DETECTION_MODEL] setting. Older installs that never set
     * it fall back to the OCR-model value, so a user who previously stored `vision-ai`
     * in `blind_helper_ocr_model` keeps the same behaviour.
     */
    private fun resolveDetectionModel(settings: Map<String, String>): DetectionModel {
        val raw = settings[KEY_DETECTION_MODEL]?.trim()?.lowercase()
            ?: settings[KEY_OCR_MODEL]?.trim()?.lowercase()
        return when (raw) {
            "yolo", "yolov8", "yolov8n", "tflite" -> DetectionModel.YOLO
            "mlkit" -> DetectionModel.MLKIT
            "vision-ai", "vision_ai", "ai", "llm", "online" -> DetectionModel.VISION_AI
            else -> DetectionModel.HYBRID
        }
    }

    private fun buildObstacleOptions(settings: Map<String, String>): DetectionOptions {
        val model = resolveDetectionModel(settings)
        return DetectionOptions(
            model = model,
            aiBaseUrl = AIApiSettings.baseUrl(settings),
            aiModel = AIApiSettings.model(settings),
            aiApiKey = AIApiSettings.apiKey(settings),
        )
    }

    private suspend fun runOfflineSceneFallback(
        ctx: UniversalAppContext,
        jpegBytes: ByteArray,
        cantonese: Boolean,
        includeOcr: Boolean,
    ): String? {
        val languageHint = LanguageHelper.ocrLanguageHint(modelLanguage(ctx.settings))
        acquireDetectorSession()
        val detResult = try {
            ctx.client.detectorExtraction(
                jpegBytes,
                DetectionOptions(
                    model = DetectionModel.YOLO_OPEN_VOCAB,
                    languageHint = languageHint,
                ),
            )
        } finally {
            releaseDetectorSession(requestClose = false)
        }
        val topItems = detResult.getOrNull()?.items
            .orEmpty()
            .sortedByDescending { item ->
                ((item.box.right - item.box.left).coerceAtLeast(0f)) *
                    ((item.box.bottom - item.box.top).coerceAtLeast(0f))
            }
            .take(3)

        val objectParts = topItems.map { item ->
            val cx = (item.box.left + item.box.right) * 0.5f
            val dir = directionPhrase(SpatialMath.toDirection(cx), cantonese)
            val noun = localizedObstacleNoun(item.label, cantonese)
            if (cantonese) "${dir}有$noun" else "$noun $dir"
        }

        val ocrSnippet = if (includeOcr) {
            ctx.client.ocrExtract(
                jpegBytes,
                OcrOptions(
                    model = OcrModel.MLKIT_CHINESE,
                    languageHint = languageHint,
                    maxSummaryChars = 80,
                ),
            ).getOrNull()?.text
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                ?.take(80)
                ?.takeIf { it.isNotBlank() }
        } else {
            null
        }

        if (objectParts.isEmpty() && ocrSnippet == null) return null

        return if (cantonese) {
            buildString {
                append("離線模式：")
                if (objectParts.isNotEmpty()) {
                    append(objectParts.joinToString("，"))
                }
                if (ocrSnippet != null) {
                    if (objectParts.isNotEmpty()) append("。")
                    append("文字：")
                    append(ocrSnippet)
                }
            }
        } else {
            buildString {
                append("Offline mode: ")
                if (objectParts.isNotEmpty()) {
                    append(objectParts.joinToString(", "))
                }
                if (ocrSnippet != null) {
                    if (objectParts.isNotEmpty()) append(". ")
                    append("Text: ")
                    append(ocrSnippet)
                }
            }
        }
    }

    private fun readTextCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "read_text"
        override val title: String = "Read Text"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            lastAction = LastAction.ReadText
            if (!ctx.client.capabilities.canCapturePhoto) {
                return Result.failure(IllegalStateException("read_text: selected device cannot capture photos"))
            }

            val language = modelLanguage(ctx.settings)
            val cantonese = LanguageHelper.isCantoneseModelLanguage(language)
            ctx.log("read_text: capturing photo")
            val image = captureGuidedDocumentPhoto(ctx, cantonese).getOrElse { error ->
                return handleCaptureError(ctx, "read_text", error)
            }
            playEarconAsync(ctx, EarconType.CAPTURE)
            ctx.onCapturedImage?.invoke(image)

            val kb = (image.jpegBytes.size + 1023) / 1024
            val useOfflineFallback = offlineFallbackEnabled(ctx.settings)
            val config = buildAiConfig(ctx.settings)
            val selectedOcrModel = resolveOcrModel(ctx.settings)
            val ocrOptions = OcrOptions(
                model = selectedOcrModel,
                aiBaseUrl = config.baseUrl,
                aiModel = config.model,
                aiApiKey = config.apiKey,
                languageHint = LanguageHelper.ocrLanguageHint(language),
                maxSummaryChars = 150,
            )

            playEarconAsync(ctx, EarconType.THINKING)
            ctx.log("read_text: calling SDK ocrExtract (model=$selectedOcrModel)...")
            val ocrStart = System.currentTimeMillis()
            val ocrResult = ctx.client.ocrExtract(image.jpegBytes, ocrOptions)
            val ocrMs = System.currentTimeMillis() - ocrStart

            return ocrResult.fold(
                onSuccess = { ocr ->
                    val elapsed = ocr.latencyMs ?: ocrMs
                    val used = ocr.usedModel ?: selectedOcrModel
                    if (ocr.text.isBlank()) {
                        ctx.log("read_text: OCR $elapsed ms (model=$used) found no text")
                        val emptyMsg = if (cantonese) {
                            if (config.apiKey.isBlank() && selectedOcrModel == OcrModel.HYBRID) {
                                "已經影咗相（${kb} KB）。本機 OCR 未搵到清晰文字；請喺 AI 設定輸入金鑰以啟用雲端 Vision AI。"
                            } else {
                                "畫面入面睇唔到清晰文字。"
                            }
                        } else {
                            if (config.apiKey.isBlank() && selectedOcrModel == OcrModel.HYBRID) {
                                "Photo captured (${kb} KB). On-device OCR found no clear text. Add an API key in AI Settings to enable Vision AI."
                            } else {
                                "No readable text found."
                            }
                        }
                        announce(ctx, emptyMsg)
                    } else {
                        val sourceBadge = when (used) {
                            OcrModel.MLKIT_CHINESE -> "ML Kit Offline (zh+en)"
                            OcrModel.MLKIT_LATIN -> "ML Kit Offline (en)"
                            OcrModel.VISION_AI -> "Vision AI (Online)"
                            OcrModel.HYBRID -> "Hybrid"
                        }
                        ctx.log("read_text: [$sourceBadge] $elapsed ms (lang=${ocr.language}, ${ocr.text.length} chars)")
                        recordConversation(image.jpegBytes, "read text", ocr.text)
                        recordSpoken(ocr.text)
                        announce(
                            ctx,
                            ocr.text,
                            displayText = "[OCR: $sourceBadge · ${ocr.language} · ${elapsed} ms]\n${ocr.text}",
                        )
                    }
                    Result.success(Unit)
                },
                onFailure = { error ->
                    ctx.log("read_text: OCR failed ($selectedOcrModel): ${error.message ?: error::class.simpleName}")
                    if (useOfflineFallback &&
                        (selectedOcrModel == OcrModel.VISION_AI || selectedOcrModel == OcrModel.HYBRID)
                    ) {
                        ctx.log("read_text: retrying offline with MLKIT_CHINESE")
                        val fallbackOcr = ctx.client.ocrExtract(
                            image.jpegBytes,
                            ocrOptions.copy(model = OcrModel.MLKIT_CHINESE),
                        ).getOrNull()
                        if (fallbackOcr != null && fallbackOcr.text.isNotBlank()) {
                            val fallbackMsg = if (cantonese) {
                                "離線讀字：${fallbackOcr.text}"
                            } else {
                                "Offline OCR: ${fallbackOcr.text}"
                            }
                            ctx.log("read_text: offline OCR succeeded (${fallbackOcr.text.length} chars)")
                            recordConversation(image.jpegBytes, "read text", fallbackOcr.text)
                            recordSpoken(fallbackMsg)
                            announce(ctx, fallbackMsg)
                            return@fold Result.success(Unit)
                        }
                    }
                    playEarconAsync(ctx, EarconType.ERROR)
                    val errText = if (cantonese) {
                        if (selectedOcrModel == OcrModel.VISION_AI && config.apiKey.isBlank()) {
                            "你揀咗 Vision AI 模式，但未輸入 API 金鑰。請喺 AI 設定輸入金鑰，或者改用 hybrid / mlkit-zh。"
                        } else {
                            "唔好意思，文字辨識失敗，請檢查設定或者再試一次。"
                        }
                    } else {
                        if (selectedOcrModel == OcrModel.VISION_AI && config.apiKey.isBlank()) {
                            "Vision AI OCR requires an API key in AI Settings, or switch OCR Model to hybrid or mlkit-zh."
                        } else {
                            "Sorry, OCR failed. Please check your settings and try again."
                        }
                    }
                    announce(ctx, errText)
                    Result.failure(error)
                },
            )
        }
    }

    private fun enlargeViewCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "enlarge_view"
        override val title: String = "Enlarge View (2.2x)"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> =
            runEnlargeView(ctx, targetObject = null)
    }

    private suspend fun runEnlargeView(ctx: UniversalAppContext, targetObject: String?): Result<Unit> {
        lastAction = LastAction.EnlargeView(targetObject)
        if (!ctx.client.capabilities.canCapturePhoto) {
            return Result.failure(IllegalStateException("enlarge_view: selected device cannot capture photos"))
        }

        ctx.log("enlarge_view: capturing photo${targetObject?.let { " (target=$it)" } ?: ""}")
        val image = captureOrTestPhoto(ctx).getOrElse { error ->
            return handleCaptureError(ctx, "enlarge_view", error)
        }
        playEarconAsync(ctx, EarconType.CAPTURE)
        ctx.onCapturedImage?.invoke(image)

        val language = modelLanguage(ctx.settings)
        val cantonese = LanguageHelper.isCantoneseModelLanguage(language)
        val config = buildAiConfig(ctx.settings)
        val query = targetObject?.trim()?.takeIf { it.isNotEmpty() }
        val isPointing = IntentParser.isPointingQuery(query)
        val cloudConfig = config.takeIf { it.apiKey.isNotBlank() }
        val located = when {
            isPointing || query == null -> {
                // Finger-pointing targeting works for both the Enlarge button and pointing
                // voice commands: let Vision AI ground the object the finger is pointing at,
                // with the on-device hand-landmark detector as an offline fallback.
                val mode = if (cloudConfig != null) "Vision AI + on-device fallback" else "on-device"
                ctx.log("enlarge_view: detecting finger-pointing target ($mode)...")
                AndroidObjectLocator.locatePointedTarget(
                    jpegBytes = image.jpegBytes,
                    aiConfig = cloudConfig,
                    languageHint = LanguageHelper.ocrLanguageHint(language),
                    allowCloudFallback = cloudConfig != null,
                    preferCloud = true,
                ).onFailure { err ->
                    ctx.log("enlarge_view: pointing locator warning: ${err.message ?: err::class.simpleName}")
                }.getOrNull()
            }
            else -> {
                ctx.log("enlarge_view: locating \"$query\"...")
                AndroidObjectLocator.locate(
                    jpegBytes = image.jpegBytes,
                    targetQuery = query,
                    aiConfig = cloudConfig,
                    languageHint = LanguageHelper.ocrLanguageHint(language),
                ).onFailure { err ->
                    ctx.log("enlarge_view: locator warning: ${err.message ?: err::class.simpleName}")
                }.getOrNull()
            }
        }
        if (located != null) {
            ctx.log(
                "enlarge_view: pointed target found (label=${located.label}, " +
                    "box=[${"%.2f".format(located.box.left)}, ${"%.2f".format(located.box.top)}, " +
                    "${"%.2f".format(located.box.right)}, ${"%.2f".format(located.box.bottom)}])"
            )
        } else {
            ctx.log("enlarge_view: no pointed target detected; using center crop")
        }

        val filter = parseLowVisionFilter(ctx.settings[KEY_ENLARGE_FILTER] ?: "sharpen")
        val enlargedBytes = AndroidImageProcessor.cropAndUpscale(
            image.jpegBytes,
            CropUpscaleOptions(
                box = located?.box,
                fallbackCenterFraction = 0.45f,
                targetWidth = 800,
                jpegQuality = 90,
                enhanceContrast = true,
                filter = filter,
                superResSharpen = true,
            ),
        ) ?: return Result.failure(IllegalStateException("enlarge_view: failed to decode image"))

        if (ctx.client.capabilities.canDisplayImages) {
            ctx.client.displayImage(
                DisplayImage(bytes = enlargedBytes, encoding = ImageEncoding.JPEG),
                DisplayImageOptions(scaleMode = ImageScaleMode.FIT),
            )
        }
        val cropDesc = if (located != null) {
            "targeted crop for \"${located.label}\""
        } else {
            "2.2x center crop"
        }
        ctx.log("enlarge_view: displayed $cropDesc (filter=$filter, ${enlargedBytes.size / 1024} KB)")

        if (config.apiKey.isBlank()) {
            val msg = if (located != null) {
                if (cantonese) "已經搵到並放大${located.label}。" else "Zoomed in on ${located.label}."
            } else {
                if (cantonese) "已經放大畫面中央 2.2 倍並顯示。" else "Enlarged center view displayed at 2.2x zoom."
            }
            recordSpoken(msg)
            announce(ctx, msg, displayText = null)
            return Result.success(Unit)
        }

        val verbosity = parseResponseVerbosity(ctx.settings[KEY_VERBOSITY])
        val lengthRule = verbosityGuidance(verbosity, cantonese)
        val systemPrompt = if (cantonese) {
            "你係智能眼鏡入面嘅放大鏡輔助助手。請用自然香港廣東話（繁體中文）描述呢張放大咗嘅畫面細節或者文字，唔好用 markdown 符號。$lengthRule"
        } else {
            "You are a magnifier assistant inside smart glasses for a low-vision user. Describe the zoomed-in object, details, or any visible text. $lengthRule Do not use markdown symbols."
        }
        val userPrompt = when {
            located != null && located.label == "pointed area" && cantonese ->
                "呢張係放大咗用戶指住嘅位置。請簡潔講出指住嗰度嘅主要細節或者文字。"
            located != null && located.label == "pointed area" ->
                "This is a zoomed-in crop of the area the user is pointing at. Describe the key details or any visible text."
            located != null && cantonese ->
                "呢張係已經自動搵到並放大嘅「${located.label}」。請講出關鍵細節或者文字。"
            located != null ->
                "This is a zoomed-in crop centered on \"${located.label}\". Describe the key details or any visible text."
            isPointing && cantonese ->
                "用戶想睇清楚自己指住嘅嘢，呢張係畫面中央放大 2.2 倍嘅相。請描述指住附近嘅細節或者文字。"
            isPointing ->
                "The user asked about what they are pointing at. This is a 2.2x center crop. Describe key details or visible text."
            query != null && cantonese ->
                "用戶想放大「$query」，呢張係畫面中央放大 2.2 倍嘅相。請描述細節或文字。"
            query != null ->
                "The user asked to enlarge \"$query\". This is a 2.2x center crop. Describe key details or visible text."
            cantonese ->
                "呢張係畫面中央放大 2.2 倍嘅相。請講出主要細節或者文字。"
            else ->
                "This is a 2.2x enlarged crop of the center view. Describe the key details or any visible text."
        }

        // Keep natural colors when sending to the VLM so inverted/monochrome display filters never confuse it.
        val aiBytes = if (filter == LowVisionFilter.INVERT || filter == LowVisionFilter.YELLOW_ON_BLACK) {
            AndroidImageProcessor.cropAndUpscale(
                image.jpegBytes,
                CropUpscaleOptions(
                    box = located?.box,
                    fallbackCenterFraction = 0.45f,
                    targetWidth = 800,
                    jpegQuality = 90,
                    enhanceContrast = true,
                    filter = LowVisionFilter.SHARPEN,
                    superResSharpen = true,
                ),
            ) ?: enlargedBytes
        } else {
            enlargedBytes
        }

        playEarconAsync(ctx, EarconType.THINKING)
        ctx.log("enlarge_view: calling AI...")
        val result = VisionAiClient.analyzeImage(
            config = config,
            jpegBytes = aiBytes,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            maxTokens = 1024,
            detail = "high",
        )
        return result.fold(
            onSuccess = { res ->
                ctx.log("enlarge_view: AI ${res.latencyMs} ms (${res.resolvedModel})")
                recordConversation(aiBytes, userPrompt, res.text)
                recordSpoken(res.text)
                announce(ctx, res.text, displayText = null)
                Result.success(Unit)
            },
            onFailure = { error ->
                playEarconAsync(ctx, EarconType.ERROR)
                ctx.log("enlarge_view: AI failed: ${error.message ?: error::class.simpleName}")
                val fallback = if (located != null) {
                    if (cantonese) "已經放大${located.label}，但 AI 描述失敗。" else "Zoomed in on ${located.label}, but AI description failed."
                } else {
                    if (cantonese) "已經放大畫面中央 2.2 倍並顯示，但 AI 描述失敗。" else "Enlarged center view displayed at 2.2x zoom, but AI description failed."
                }
                recordSpoken(fallback)
                announce(ctx, fallback, displayText = null)
                Result.success(Unit)
            },
        )
    }

    private fun retryLastCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "retry_last"
        override val title: String = "Retry / Retake"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            val cantonese = LanguageHelper.isCantoneseModelLanguage(modelLanguage(ctx.settings))
            val action = lastAction
            if (action == null) {
                val msg = if (cantonese) {
                    "暫時未有上一個動作可以重試。"
                } else {
                    "Nothing to retry yet."
                }
                announce(ctx, msg)
                return Result.success(Unit)
            }
            ctx.log("retry_last: re-running $action")
            announce(ctx, if (cantonese) "再試一次。" else "Retrying.")
            return when (action) {
                LastAction.DescribeScene -> describeSceneCommand().run(ctx)
                LastAction.ReadText -> readTextCommand().run(ctx)
                is LastAction.EnlargeView -> runEnlargeView(ctx, action.targetObject)
                is LastAction.AskQa -> runAskQa(ctx, action.question)
                is LastAction.FollowUpQa -> runFollowUpQa(ctx, action.question)
                is LastAction.FindObject -> runFindObject(ctx, action.target)
                LastAction.CheckCrosswalk -> checkCrosswalkCommand().run(ctx)
                LastAction.CheckCurrency -> checkCurrencyCommand().run(ctx)
                LastAction.CheckExpiry -> checkExpiryCommand().run(ctx)
                LastAction.IdentifyItem -> identifyItemCommand().run(ctx)
            }
        }
    }

    private fun repeatLastCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "repeat_last"
        override val title: String = "Repeat Last Answer"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            val cantonese = LanguageHelper.isCantoneseModelLanguage(modelLanguage(ctx.settings))
            val last = lastSpokenResponse.get()
            if (last.isNullOrBlank()) {
                val msg = if (cantonese) {
                    "暫時未有上一個回答可以重讀。"
                } else {
                    "Nothing to repeat yet."
                }
                announce(ctx, msg)
            } else {
                ctx.log("repeat_last: replaying last answer (${last.length} chars)")
                announce(ctx, last)
            }
            return Result.success(Unit)
        }
    }

    private suspend fun runOfflineItemFallback(
        ctx: UniversalAppContext,
        croppedBytes: ByteArray,
        colorName: String?,
        cantonese: Boolean,
    ): String? {
        val languageHint = LanguageHelper.ocrLanguageHint(modelLanguage(ctx.settings))
        acquireDetectorSession()
        val detItems = try {
            ctx.client.detectorExtraction(
                croppedBytes,
                DetectionOptions(
                    model = DetectionModel.YOLO_OPEN_VOCAB,
                    languageHint = languageHint,
                ),
            ).getOrNull()?.items.orEmpty()
        } finally {
            releaseDetectorSession(requestClose = false)
        }
        val topItem = detItems.maxByOrNull { item ->
            val area = ((item.box.right - item.box.left).coerceAtLeast(0f)) *
                ((item.box.bottom - item.box.top).coerceAtLeast(0f))
            val cx = (item.box.left + item.box.right) * 0.5f
            val cy = (item.box.top + item.box.bottom) * 0.5f
            val centerBonus = 1f - ((kotlin.math.abs(cx - 0.5f) + kotlin.math.abs(cy - 0.5f)) * 0.5f)
            area * centerBonus
        }
        val noun = topItem?.let { localizedObstacleNoun(it.label, cantonese) }
        return when {
            colorName != null && noun != null ->
                if (cantonese) "離線模式：$colorName$noun。" else "Offline mode: $colorName ${noun.lowercase()}."
            noun != null ->
                if (cantonese) "離線模式：$noun。" else "Offline mode: $noun."
            colorName != null ->
                if (cantonese) "離線辨色：$colorName。" else "Offline color: $colorName."
            else -> null
        }
    }

    private fun identifyItemCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "identify_item"
        override val title: String = "Identify Item / Color"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            lastAction = LastAction.IdentifyItem
            if (!ctx.client.capabilities.canCapturePhoto) {
                return Result.failure(IllegalStateException("identify_item: selected device cannot capture photos"))
            }

            ctx.log("identify_item: capturing photo")
            val image = captureOrTestPhoto(ctx).getOrElse { error ->
                return handleCaptureError(ctx, "identify_item", error)
            }
            playEarconAsync(ctx, EarconType.CAPTURE)
            ctx.onCapturedImage?.invoke(image)

            val language = modelLanguage(ctx.settings)
            val cantonese = LanguageHelper.isCantoneseModelLanguage(language)
            val useOfflineFallback = offlineFallbackEnabled(ctx.settings)
            val croppedBytes = AndroidImageProcessor.cropCenterForItem(image.jpegBytes)
            val color = AndroidImageProcessor.identifyCenterColor(croppedBytes)
            val colorName = if (cantonese) color?.cantoneseName else color?.englishName
            if (color != null) {
                ctx.log("identify_item: offline center color=${color.englishName}/${color.cantoneseName} (${color.hexApprox})")
            }
            if (ctx.client.capabilities.canDisplayImages) {
                ctx.client.displayImage(
                    DisplayImage(bytes = croppedBytes, encoding = ImageEncoding.JPEG),
                    DisplayImageOptions(scaleMode = ImageScaleMode.FIT),
                )
            }

            val config = buildAiConfig(ctx.settings)
            if (config.apiKey.isBlank()) {
                val offlineSummary = runOfflineItemFallback(ctx, croppedBytes, colorName, cantonese)
                val demoMessage = offlineSummary ?: if (cantonese) {
                    "示範模式：請喺 AI 設定輸入金鑰以啟用物件及顏色辨識。"
                } else {
                    "Demo mode: add an API key in AI Settings for detailed item identification."
                }
                recordSpoken(demoMessage)
                announce(ctx, demoMessage)
                return Result.success(Unit)
            }

            val verbosity = parseResponseVerbosity(ctx.settings[KEY_VERBOSITY])
            val lengthRule = verbosityGuidance(verbosity, cantonese)
            val systemPrompt = if (cantonese) {
                "你係一對智能眼鏡入面嘅視障輔助助手。請用自然香港廣東話（繁體中文）辨識畫面中央或用戶揸住嘅物件、主要顏色、圖案同可見文字或狀況，唔好用任何 markdown 符號。"
            } else {
                "You are an assistive guide inside smart glasses for a blind user. Identify the held or centered object, its color or pattern, and any visible text or condition. Be concise and clear. Do not use markdown symbols."
            }
            val userPrompt = if (cantonese) {
                "呢張係畫面中央放大近鏡。請講出我揸住或者正對住咩物件、咩顏色或圖案，同埋有冇可見文字或明顯狀況。$lengthRule"
            } else {
                "This is a close-up crop of the center view. Identify what item I am holding or pointing at, its color or pattern, and any visible text or condition. $lengthRule"
            }

            playEarconAsync(ctx, EarconType.THINKING)
            ctx.log("identify_item: calling AI...")
            val result = VisionAiClient.analyzeImage(
                config = config,
                jpegBytes = croppedBytes,
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                maxTokens = 1024,
                detail = "high",
            )
            return result.fold(
                onSuccess = { res ->
                    ctx.log(
                        "identify_item: AI ${res.latencyMs} ms (${res.resolvedModel}, ${res.compressedBytes / 1024} KB)"
                    )
                    recordConversation(croppedBytes, "identify item and color", res.text)
                    recordSpoken(res.text)
                    announce(ctx, res.text)
                    Result.success(Unit)
                },
                onFailure = { error ->
                    ctx.log("identify_item: AI failed: ${error.message ?: error::class.simpleName}")
                    if (useOfflineFallback) {
                        val offlineSummary = runOfflineItemFallback(ctx, croppedBytes, colorName, cantonese)
                        if (offlineSummary != null) {
                            ctx.log("identify_item: offline fallback succeeded")
                            recordSpoken(offlineSummary)
                            announce(ctx, offlineSummary)
                            return@fold Result.success(Unit)
                        }
                    }
                    playEarconAsync(ctx, EarconType.ERROR)
                    val errText = if (cantonese) {
                        "唔好意思，物件及顏色辨識失敗，請檢查網絡或者 API 設定。"
                    } else {
                        "Sorry, item identification failed. Please check your internet or API settings."
                    }
                    announce(ctx, errText)
                    Result.failure(error)
                },
            )
        }
    }

    private fun toggleWakeWordCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "toggle_wake_word"
        override val title: String = "Toggle Wake Word"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            val cantonese = LanguageHelper.isCantoneseModelLanguage(modelLanguage(ctx.settings))
            val nowEnabled = if (AndroidWakeWordListener.isRunning()) {
                AndroidWakeWordListener.stop()
                false
            } else {
                startWakeWord(ctx)
                true
            }
            onSettingUpdated?.invoke(KEY_WAKE_WORD_ENABLED, nowEnabled.toString())
            val msg = if (nowEnabled) {
                if (cantonese) {
                    "語音喚醒已開啟，請講「你好眼鏡」。"
                } else {
                    "Hands-free wake word on. Say Hey Glass."
                }
            } else {
                if (cantonese) {
                    "語音喚醒已關閉。"
                } else {
                    "Wake word off."
                }
            }
            announce(ctx, msg)
            return Result.success(Unit)
        }
    }

    private fun askVoiceCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "ask_voice"
        override val title: String = "Ask Question (Voice)"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            val language = modelLanguage(ctx.settings)
            val cantonese = LanguageHelper.isCantoneseModelLanguage(language)
            val prompt = if (cantonese) "請講。" else "Listening."
            val langTag = LanguageHelper.recognitionLanguage(language)
            listeningForVoice = true
            val sttResult = try {
                announce(ctx, prompt)
                ctx.log("ask_voice: listening ($langTag)...")
                playEarconAsync(ctx, EarconType.LISTENING)
                AndroidSpeechRecognizer.listenOnce(SttOptions(languageTag = langTag))
            } finally {
                listeningForVoice = false
            }
            val resolvedStt = sttResult.getOrElse { err ->
                playEarconAsync(ctx, EarconType.ERROR)
                ctx.log("ask_voice: recognition failed: ${err.message ?: err::class.simpleName}")
                val retryMsg = if (cantonese) {
                    "聽唔到你講嘢，請檢查咪高峰設定再試一次。"
                } else {
                    "I didn't hear a question. Please check microphone access and try again."
                }
                announce(ctx, retryMsg)
                return Result.failure(err)
            }
            val question = resolvedStt.text

            val heardMsg = if (cantonese) "聽到：$question" else "Heard: $question"
            ctx.log("$heardMsg (${resolvedStt.latencyMs} ms)")
            if (ctx.client.capabilities.canDisplayText) {
                ctx.client.display(heardMsg, DisplayOptions())
            }

            return handleVoiceQuery(ctx, question)
        }
    }

    private suspend fun handleVoiceQuery(ctx: UniversalAppContext, question: String): Result<Unit> {
        val language = modelLanguage(ctx.settings)
        val cantonese = LanguageHelper.isCantoneseModelLanguage(language)
        val langTag = LanguageHelper.recognitionLanguage(language)
        val parsedIntent = IntentParser.parse(question, langTag)
        ctx.log(
            "ask_voice: intent=${parsedIntent.mode}, target=${parsedIntent.targetObject ?: "-"}, sensitivity=${parsedIntent.sensitivity ?: "-"}"
        )
        return when (parsedIntent.mode) {
            AssistMode.OBSTACLE_STOP -> stopObstacleModeCommand().run(ctx)
            AssistMode.OBSTACLE_START -> switchToObstacleMode(ctx)
            AssistMode.ENLARGE -> runEnlargeView(ctx, targetObject = parsedIntent.targetObject)
            AssistMode.FIND_OBJECT -> runFindObject(ctx, parsedIntent.targetObject)
            AssistMode.CHECK_CROSSWALK -> checkCrosswalkCommand().run(ctx)
            AssistMode.CHECK_CURRENCY -> checkCurrencyCommand().run(ctx)
            AssistMode.CHECK_EXPIRY -> checkExpiryCommand().run(ctx)
            AssistMode.IDENTIFY_ITEM -> identifyItemCommand().run(ctx)
            AssistMode.OCR -> readTextCommand().run(ctx)
            AssistMode.DESCRIBE_SCENE -> describeSceneCommand().run(ctx)
            AssistMode.RETRY -> retryLastCommand().run(ctx)
            AssistMode.REPEAT_LAST -> repeatLastCommand().run(ctx)
            AssistMode.HELP -> speakVoiceHelp(ctx)
            AssistMode.FOLLOW_UP -> {
                val followUpQuestion = extractFollowUpPrompt(parsedIntent.targetObject, question)
                if (followUpQuestion.isEmpty()) {
                    val prompt = if (cantonese) {
                        "你想追問咩問題？"
                    } else {
                        "What follow-up question would you like to ask?"
                    }
                    announce(ctx, prompt)
                    Result.success(Unit)
                } else {
                    runFollowUpQa(ctx, followUpQuestion)
                }
            }
            AssistMode.SET_QUIET_MODE -> {
                val enable = parsedIntent.quietMode ?: true
                runtimeQuietOverride.set(enable)
                onSettingUpdated?.invoke(KEY_QUIET_OBSTACLE, enable.toString())
                val msg = if (enable) {
                    if (cantonese) {
                        "靜音障礙模式已開啟，只會發出提示音同震動。"
                    } else {
                        "Quiet obstacle mode on. Beeps and vibration only."
                    }
                } else {
                    if (cantonese) {
                        "障礙語音提示已重新開啟。"
                    } else {
                        "Obstacle voice alerts back on."
                    }
                }
                announce(ctx, msg)
                Result.success(Unit)
            }
            AssistMode.SET_SENSITIVITY -> {
                val newVal = (parsedIntent.sensitivity ?: 1.0f).coerceIn(0.5f, 2.0f)
                runtimeSensitivityOverride.set(newVal)
                val formatted = formatSensitivity(newVal)
                onSettingUpdated?.invoke(KEY_OBSTACLE_SENSITIVITY, formatted)
                val msg = if (cantonese) {
                    "障礙靈敏度已調校至 $formatted 倍。"
                } else {
                    "Obstacle sensitivity set to ${formatted}x."
                }
                announce(ctx, msg)
                Result.success(Unit)
            }
            AssistMode.ASK_QA, AssistMode.UNKNOWN -> runAskQa(ctx, question)
        }
    }

    private suspend fun speakVoiceHelp(ctx: UniversalAppContext): Result<Unit> {
        val cantonese = LanguageHelper.isCantoneseModelLanguage(modelLanguage(ctx.settings))
        val msg = if (cantonese) {
            "單擊描述畫面，雙擊讀字，長按開關障礙偵測。音量掣上鍵語音提問，下鍵描述畫面。你可以講「你好眼鏡」喚醒，或者講：轉去障礙物模式、讀字、搵物件、咩色、追問、靜音模式、重讀。"
        } else {
            "Single tap describes the scene, double tap reads text, long press toggles obstacle mode. Volume up asks by voice, volume down describes. Say Hey Glass, or commands like switch to obstacle mode, read text, find object, what color, follow up, quiet mode, or repeat last."
        }
        announce(ctx, msg)
        return Result.success(Unit)
    }

    private suspend fun runFollowUpQa(ctx: UniversalAppContext, question: String): Result<Unit> {
        val trimmedQuestion = question.trim()
        if (trimmedQuestion.isEmpty()) {
            val cantonese = LanguageHelper.isCantoneseModelLanguage(modelLanguage(ctx.settings))
            val prompt = if (cantonese) {
                "你想追問咩問題？"
            } else {
                "What follow-up question would you like to ask?"
            }
            announce(ctx, prompt)
            return Result.success(Unit)
        }
        val now = System.currentTimeMillis()
        val activeImage = conversationContext.activeImageBytes(now)
        val activeHistory = conversationContext.activeHistory(now)
        if (activeImage == null || activeHistory.isEmpty()) {
            ctx.log("follow_up: no active conversation context, falling back to fresh Q&A")
            return runAskQa(ctx, trimmedQuestion)
        }

        lastAction = LastAction.FollowUpQa(trimmedQuestion)
        val language = modelLanguage(ctx.settings)
        val cantonese = LanguageHelper.isCantoneseModelLanguage(language)
        val config = buildAiConfig(ctx.settings)
        if (config.apiKey.isBlank()) {
            val demoMsg = if (cantonese) {
                "追問：$trimmedQuestion。示範模式：請喺 AI 設定輸入金鑰以啟用 AI 回答。"
            } else {
                "Follow-up: $trimmedQuestion. Demo mode: add an API key in AI Settings for AI answers."
            }
            recordSpoken(demoMsg)
            announce(ctx, demoMsg)
            return Result.success(Unit)
        }

        val verbosity = parseResponseVerbosity(ctx.settings[KEY_VERBOSITY])
        val lengthRule = verbosityGuidance(verbosity, cantonese)
        val systemPrompt = if (cantonese) {
            "你係一對智能眼鏡入面嘅視障輔助助手。請根據剛才張相同對話紀錄，用自然香港廣東話（繁體中文）清晰回答用戶嘅追問，唔好用 markdown 符號。$lengthRule"
        } else {
            "You are an assistive guide inside smart glasses for a blind user. Answer the user's follow-up question clearly using the previous image and conversation history. $lengthRule Do not use markdown symbols."
        }

        playEarconAsync(ctx, EarconType.THINKING)
        ctx.log("follow_up: calling AI with ${activeHistory.size} prior turn(s)...")
        val result = VisionAiClient.analyzeImage(
            config = config,
            jpegBytes = activeImage,
            systemPrompt = systemPrompt,
            userPrompt = trimmedQuestion,
            maxTokens = 1024,
            detail = "high",
            history = activeHistory,
        )
        return result.fold(
            onSuccess = { res ->
                ctx.log(
                    "follow_up: AI ${res.latencyMs} ms (${res.resolvedModel}, ${res.compressedBytes / 1024} KB)"
                )
                recordConversation(activeImage, trimmedQuestion, res.text)
                recordSpoken(res.text)
                announce(ctx, res.text)
                Result.success(Unit)
            },
            onFailure = { error ->
                playEarconAsync(ctx, EarconType.ERROR)
                ctx.log("follow_up: AI failed: ${error.message ?: error::class.simpleName}")
                val errText = if (cantonese) {
                    "唔好意思，追問連線失敗，請檢查網絡或者 API 設定。"
                } else {
                    "Sorry, follow-up request failed. Please check your internet or API settings."
                }
                announce(ctx, errText)
                Result.failure(error)
            },
        )
    }

    private suspend fun runAskQa(ctx: UniversalAppContext, question: String): Result<Unit> {
        lastAction = LastAction.AskQa(question)
        val language = modelLanguage(ctx.settings)
        val cantonese = LanguageHelper.isCantoneseModelLanguage(language)
        val useOfflineFallback = offlineFallbackEnabled(ctx.settings)

        if (!ctx.client.capabilities.canCapturePhoto) {
            return Result.failure(IllegalStateException("ask_voice: selected device cannot capture photos"))
        }

        ctx.log("ask_voice: capturing photo for Q&A")
        val image = captureOrTestPhoto(ctx).getOrElse { error ->
            return handleCaptureError(ctx, "ask_voice", error)
        }
        playEarconAsync(ctx, EarconType.CAPTURE)
        ctx.onCapturedImage?.invoke(image)

        val config = buildAiConfig(ctx.settings)
        if (config.apiKey.isBlank()) {
            val demoMsg = if (cantonese) {
                "我聽到：$question。示範模式：請喺 AI 設定輸入金鑰以啟用 AI 回答。"
            } else {
                "I heard: $question. Demo mode: add an API key in AI Settings for AI answers."
            }
            announce(ctx, demoMsg)
            return Result.success(Unit)
        }

        val verbosity = parseResponseVerbosity(ctx.settings[KEY_VERBOSITY])
        val lengthRule = verbosityGuidance(verbosity, cantonese)
        val systemPrompt = if (cantonese) {
            "你係一對智能眼鏡入面嘅視障輔助助手。請根據相機影到嘅畫面，用自然香港廣東話（繁體中文）清晰咁回答用戶嘅問題，唔好用 markdown 符號。$lengthRule"
        } else {
            "You are an assistive guide inside smart glasses for a blind user. Answer the user's question about the camera image clearly. $lengthRule Do not use markdown symbols."
        }
        val userPrompt = if (cantonese) {
            "用戶問：「$question」請根據呢張相回答。"
        } else {
            "The user asks: \"$question\". Answer based on this image."
        }

        playEarconAsync(ctx, EarconType.THINKING)
        ctx.log("ask_voice: calling AI...")
        val result = VisionAiClient.analyzeImage(
            config = config,
            jpegBytes = image.jpegBytes,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            maxTokens = 1024,
            detail = "high",
        )
        return result.fold(
                onSuccess = { res ->
                    ctx.log(
                        "ask_voice: AI ${res.latencyMs} ms (${res.resolvedModel}, ${res.compressedBytes / 1024} KB)"
                    )
                    recordConversation(image.jpegBytes, question, res.text)
                    recordSpoken(res.text)
                    announce(ctx, res.text)
                    Result.success(Unit)
                },
                onFailure = { error ->
                    ctx.log("ask_voice: AI failed: ${error.message ?: error::class.simpleName}")
                    if (useOfflineFallback) {
                        val offlineSummary = runOfflineSceneFallback(
                            ctx = ctx,
                            jpegBytes = image.jpegBytes,
                            cantonese = cantonese,
                            includeOcr = true,
                        )
                        if (offlineSummary != null) {
                            ctx.log("ask_voice: offline fallback succeeded")
                            recordSpoken(offlineSummary)
                            announce(ctx, offlineSummary)
                            return@fold Result.success(Unit)
                        }
                    }
                playEarconAsync(ctx, EarconType.ERROR)
                val errText = if (cantonese) {
                    "唔好意思，AI 連線失敗，請檢查網絡或者 API 設定。"
                } else {
                    "Sorry, AI request failed. Please check your internet or API settings."
                }
                announce(ctx, errText)
                Result.failure(error)
            },
        )
    }

    private fun findObjectCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "find_object"
        override val title: String = "Find Object (Radar)"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> =
            runFindObject(ctx, initialTarget = null)
    }

    private data class FindObjectRunConfig(
        val target: String,
        val cantonese: Boolean,
        val canStream: Boolean,
        val canPhoto: Boolean,
        val aiConfig: VisionAiClient.VisionAiConfig,
        val languageHint: String,
        val aiOnline: Boolean,
    )

    private class FindObjectRunState(
        val myJob: Job?,
    ) {
        val frameChannel = Channel<Pair<Long, ByteArray>>(Channel.CONFLATED)
        val streamEnded = AtomicBoolean(false)
        val latestFrameRef = AtomicReference<ByteArray?>(null)
        val lastPreviewAtMs = AtomicLong(0L)
        @Volatile var session: VideoStreamSession? = null
        @Volatile var collectorJob: Job? = null
        @Volatile var photoFallbackJob: Job? = null
        @Volatile var cloudLocateJob: Job? = null
        @Volatile var detectorAcquired: Boolean = false
        val scanStartMs: Long = System.currentTimeMillis()
        val lastBeepAtMs = AtomicLong(0L)
        val lastCoachAtMs = AtomicLong(0L)
        val lastCloudLocateAtMs = AtomicLong(0L)
        val lastSeenAtMs = AtomicLong(0L)
        val lastUnseenAtMs = AtomicLong(scanStartMs)
        val lastGuidanceRef = AtomicReference<FinderGuidance?>(null)
        val lastCloudBoxRef = AtomicReference<Pair<Long, DetectedItem>?>(null)
        val centeredHits = AtomicInteger(0)
        val consecutiveCloudErrors = AtomicInteger(0)
        val fallbackToLocal = AtomicBoolean(false)
        val foundAndCentered = AtomicBoolean(false)
        val lockedConfidence = AtomicReference(0f)
    }

    private suspend fun resolveFindObjectTarget(
        ctx: UniversalAppContext,
        initialTarget: String?,
        language: String,
        cantonese: Boolean,
    ): Result<String> {
        if (!initialTarget.isNullOrBlank()) {
            return Result.success(initialTarget.trim())
        }
        val langTag = LanguageHelper.recognitionLanguage(language)
        listeningForVoice = true
        val sttResult = try {
            announce(ctx, if (cantonese) "你想搵咩？" else "What should I look for?")
            ctx.log("find_object: listening for target ($langTag)...")
            playEarconAsync(ctx, EarconType.LISTENING)
            AndroidSpeechRecognizer.listenOnce(SttOptions(languageTag = langTag))
        } finally {
            listeningForVoice = false
        }
        val resolvedStt = sttResult.getOrElse { err ->
            playEarconAsync(ctx, EarconType.ERROR)
            ctx.log("find_object: target recognition failed: ${err.message ?: err::class.simpleName}")
            val errMsg = if (cantonese) {
                "聽唔到你想搵咩，請再試一次。"
            } else {
                "I didn't hear what to look for. Please try again."
            }
            announce(ctx, errMsg)
            return Result.failure(err)
        }
        val parsedTarget = IntentParser.parse(resolvedStt.text, langTag).targetObject
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: resolvedStt.text.trim().trimEnd('?', '？', '.', '。')
        if (parsedTarget.isBlank()) {
            playEarconAsync(ctx, EarconType.ERROR)
            val errMsg = if (cantonese) {
                "唔清楚你想搵咩，請再試一次。"
            } else {
                "I didn't catch the object name. Please try again."
            }
            announce(ctx, errMsg)
            return Result.failure(IllegalArgumentException("find_object: empty target"))
        }
        return Result.success(parsedTarget)
    }

    private suspend fun runFindObject(
        ctx: UniversalAppContext,
        initialTarget: String?,
    ): Result<Unit> {
        val language = modelLanguage(ctx.settings)
        val cantonese = LanguageHelper.isCantoneseModelLanguage(language)

        if (findObjectJob?.isActive == true) {
            stopFindObjectAndWait()
            announce(ctx, if (cantonese) "已停止搜尋。" else "Stopped searching.")
            return Result.success(Unit)
        }
        if (!findObjectStarting.compareAndSet(false, true)) {
            ctx.log("find_object: already starting, ignoring duplicate trigger")
            return Result.success(Unit)
        }

        try {
            val target = resolveFindObjectTarget(ctx, initialTarget, language, cantonese)
                .getOrElse { return Result.failure(it) }

            lastAction = LastAction.FindObject(target)
            val canStream = ctx.client.capabilities.canStreamVideo
            val canPhoto = ctx.client.capabilities.canCapturePhoto
            if (!canStream && !canPhoto) {
                return Result.failure(
                    IllegalStateException("find_object: selected device supports neither video streaming nor photo capture")
                )
            }

            clearStaleTestPhotoIfPresent(ctx)

            if (isObstacleModeActive()) {
                stopObstacleMode(ctx)
            }

            val aiConfig = buildAiConfig(ctx.settings)
            val config = FindObjectRunConfig(
                target = target,
                cantonese = cantonese,
                canStream = canStream,
                canPhoto = canPhoto,
                aiConfig = aiConfig,
                languageHint = LanguageHelper.ocrLanguageHint(language),
                aiOnline = aiConfig.apiKey.isNotBlank() && aiConfig.baseUrl.isNotBlank(),
            )
            val runScope = ctx.scope ?: CoroutineScope(SupervisorJob() + Dispatchers.Default)
            announce(
                ctx,
                if (cantonese) "開始搵$target，請慢慢轉動視線。" else "Searching for $target. Pan slowly.",
            )

            val launchedJob = runScope.launch(context = Dispatchers.Default, start = CoroutineStart.LAZY) {
                runFindObjectSession(this, ctx, config)
            }
            findObjectJob = launchedJob
            launchedJob.start()
            return Result.success(Unit)
        } finally {
            findObjectStarting.set(false)
        }
    }

    private suspend fun runFindObjectSession(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        config: FindObjectRunConfig,
    ) {
        val state = FindObjectRunState(myJob = scope.coroutineContext[Job])
        try {
            acquireDetectorSession()
            state.detectorAcquired = true

            if (!openFindObjectStreamOrFallback(scope, ctx, config, state)) {
                return
            }

            runFindObjectLoop(scope, ctx, config, state)

            if (state.foundAndCentered.get() && scope.isActive) {
                playEarconAsync(ctx, EarconType.READY)
                if (ctx.client.capabilities.canTriggerHaptics) {
                    ctx.client.triggerHaptic(HapticPattern.SHORT_TAP)
                } else {
                    AndroidHaptics.trigger(HapticPattern.SHORT_TAP)
                }
                ctx.log(
                    "find_object: centered on \"${config.target}\" (conf=${"%.2f".format(state.lockedConfidence.get())})"
                )
                announce(
                    ctx,
                    if (config.cantonese) "已對準${config.target}。" else "Centered on ${config.target}.",
                )
            } else if (!state.foundAndCentered.get() && scope.isActive) {
                val timeoutMsg = if (config.cantonese) {
                    "暫時搵唔到${config.target}，請換個角度再試。"
                } else {
                    "Could not find ${config.target}. Please try another angle."
                }
                announce(ctx, timeoutMsg)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            ctx.log("find_object: error: ${e.message ?: e::class.simpleName}")
            playEarconAsync(ctx, EarconType.ERROR)
        } finally {
            cleanupFindObjectRun(ctx, state)
        }
    }

    private suspend fun openFindObjectStreamOrFallback(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        config: FindObjectRunConfig,
        state: FindObjectRunState,
    ): Boolean {
        if (config.canStream) {
            val streamRes = ctx.client.startVideoStream(
                VideoStreamOptions(
                    preferredWidth = 640,
                    preferredHeight = 480,
                    frameRateTier = VideoFrameRateTier.HIGH,
                )
            )
            state.session = streamRes.getOrNull()
            if (state.session == null) {
                ctx.log(
                    "find_object: video stream failed (${streamRes.exceptionOrNull()?.message ?: "unknown"}), checking photo-capture fallback"
                )
            }
        }

        val activeSession = state.session
        if (activeSession != null) {
            findObjectSession = activeSession
            state.collectorJob = scope.launch {
                collectFindObjectStreamFrames(ctx, activeSession, state)
            }
            return true
        }
        if (config.canPhoto) {
            ctx.log("find_object: using photo-capture fallback (device has no video stream)")
            state.photoFallbackJob = scope.launch {
                runFindObjectPhotoFallback(this, ctx, state)
            }
            return true
        }
        playEarconAsync(ctx, EarconType.ERROR)
        announce(
            ctx,
            if (config.cantonese) {
                "無法開始搜尋：裝置唔支援串流或者影相。"
            } else {
                "Unable to start object search: device does not support video stream or photo capture."
            },
        )
        return false
    }

    private fun pushFindObjectPreviewFrame(
        ctx: UniversalAppContext,
        state: FindObjectRunState,
        frameBytes: ByteArray,
        now: Long,
    ) {
        val prev = state.lastPreviewAtMs.get()
        if (now - prev >= 100L && state.lastPreviewAtMs.compareAndSet(prev, now)) {
            if (!state.fallbackToLocal.get()) {
                val cloudBox = state.lastCloudBoxRef.get()
                if (cloudBox != null && now - cloudBox.first <= 3_500L) {
                    latestDetections.set(now to listOf(cloudBox.second))
                }
            }
            ctx.onCapturedImage?.invoke(
                CapturedImage(jpegBytes = frameBytes, sourceModel = ctx.environment.model)
            )
        }
    }

    private suspend fun collectFindObjectStreamFrames(
        ctx: UniversalAppContext,
        activeSession: VideoStreamSession,
        state: FindObjectRunState,
    ) {
        try {
            activeSession.frames.collect { frame ->
                if (!frame.endOfStream && frame.bytes.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    state.latestFrameRef.set(frame.bytes)
                    pushFindObjectPreviewFrame(ctx, state, frame.bytes, now)
                    state.frameChannel.trySend(now to frame.bytes)
                } else if (frame.endOfStream) {
                    state.streamEnded.set(true)
                    ctx.log("find_object: video stream ended")
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            ctx.log("find_object: frame collector error: ${e.message ?: e::class.simpleName}")
        } finally {
            state.streamEnded.set(true)
            state.frameChannel.close()
        }
    }

    private suspend fun runFindObjectPhotoFallback(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        state: FindObjectRunState,
    ) {
        var consecutiveErrors = 0
        try {
            while (scope.isActive && !state.streamEnded.get()) {
                val photoRes = ctx.client.capturePhoto(
                    CaptureOptions(
                        photoQuality = PhotoQuality.LOW,
                        targetWidth = 640,
                        targetHeight = 480,
                        timeoutMs = 8_000L,
                    )
                )
                photoRes.fold(
                    onSuccess = { img ->
                        consecutiveErrors = 0
                        if (img.jpegBytes.isNotEmpty()) {
                            val now = System.currentTimeMillis()
                            state.latestFrameRef.set(img.jpegBytes)
                            pushFindObjectPreviewFrame(ctx, state, img.jpegBytes, now)
                            state.frameChannel.trySend(now to img.jpegBytes)
                        }
                    },
                    onFailure = { err ->
                        if (err is CancellationException) throw err
                        consecutiveErrors += 1
                        ctx.log("find_object: photo fallback error: ${err.message ?: err::class.simpleName}")
                        if (consecutiveErrors >= 5) {
                            state.streamEnded.set(true)
                        } else {
                            delay(300L)
                        }
                    },
                )
                delay(60L)
            }
        } finally {
            state.frameChannel.close()
        }
    }

    private suspend fun runFindObjectLoop(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        config: FindObjectRunConfig,
        state: FindObjectRunState,
    ) {
        val maxScanMs = 25_000L
        while (scope.isActive && !state.streamEnded.get() && !state.foundAndCentered.get()) {
            val now = System.currentTimeMillis()
            val elapsedMs = now - state.scanStartMs
            if (elapsedMs >= maxScanMs) break

            val remainingMs = (maxScanMs - elapsedMs).coerceAtLeast(100L)
            val receiveResult = withTimeoutOrNull(minOf(250L, remainingMs)) {
                state.frameChannel.receiveCatching()
            }
            if (receiveResult != null && receiveResult.isClosed) break
            val frameSample = receiveResult?.getOrNull()
            val freshFrame = frameSample?.takeIf { System.currentTimeMillis() - it.first <= 1_200L }?.second
            if (freshFrame != null) {
                state.latestFrameRef.set(freshFrame)
                pushFindObjectPreviewFrame(ctx, state, freshFrame, System.currentTimeMillis())
            }

            if (state.foundAndCentered.get()) break

            val useCloudNow = config.aiOnline && !state.fallbackToLocal.get()
            if (useCloudNow) {
                maybeLaunchFindObjectCloudLocate(scope, ctx, config, state, maxScanMs)
                maybeSpeakKeepScanning(scope, ctx, config, state, System.currentTimeMillis())
            } else if (freshFrame != null) {
                runFindObjectLocalStep(scope, ctx, config, state, freshFrame)
            }
        }
    }

    private fun maybeLaunchFindObjectCloudLocate(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        config: FindObjectRunConfig,
        state: FindObjectRunState,
        maxScanMs: Long,
    ) {
        val now = System.currentTimeMillis()
        if (state.cloudLocateJob?.isActive == true || now - state.lastCloudLocateAtMs.get() < 1_900L) {
            return
        }
        val frameBytes = state.latestFrameRef.get() ?: return
        state.lastCloudLocateAtMs.set(now)
        val remainingMs = (maxScanMs - (now - state.scanStartMs)).coerceAtLeast(1_000L)
        state.cloudLocateJob = scope.launch {
            runFindObjectCloudLocate(scope, ctx, config, state, frameBytes, remainingMs)
        }
    }

    private suspend fun runFindObjectCloudLocate(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        config: FindObjectRunConfig,
        state: FindObjectRunState,
        frameBytes: ByteArray,
        remainingMs: Long,
    ) {
        val locateTimeoutMs = minOf(6_500L, remainingMs)
        val locateRes = withTimeoutOrNull(locateTimeoutMs) {
            AndroidObjectLocator.locate(
                jpegBytes = frameBytes,
                targetQuery = config.target,
                aiConfig = config.aiConfig,
                languageHint = config.languageHint,
                preferCloud = true,
            )
        }
        if (state.foundAndCentered.get()) return
        if (locateRes == null) {
            ctx.log("find_object: cloud locate timed out after $locateTimeoutMs ms")
            handleFindObjectCloudError(scope, ctx, config, state)
            return
        }
        locateRes.fold(
            onSuccess = { cloudMatch ->
                state.consecutiveCloudErrors.set(0)
                if (cloudMatch != null) {
                    val now = System.currentTimeMillis()
                    val estimatedDist = SpatialMath.estimateDistanceMeters(
                        DetectedItem(
                            label = config.target,
                            confidence = 0.90f,
                            box = cloudMatch.box,
                        ),
                        depthEstimate = null,
                    )
                    val syntheticItem = DetectedItem(
                        label = config.target,
                        confidence = 0.90f,
                        box = cloudMatch.box,
                        estimatedDistanceM = estimatedDist,
                    )
                    state.lastCloudBoxRef.set(now to syntheticItem)
                    latestDetections.set(now to listOf(syntheticItem))
                    val cx = cloudMatch.centerXNorm
                    val finderMatch = FinderMatch(
                        label = config.target,
                        box = cloudMatch.box,
                        centerX = cx,
                        pan = (cx * 2f - 1f).coerceIn(-1f, 1f),
                        guidance = ObjectFinderMath.toGuidance(cx),
                        estimatedDistanceM = estimatedDist,
                        confidence = 0.90f,
                    )
                    handleFinderMatch(scope, ctx, config, state, finderMatch, sourceTag = "CLOUD")
                } else {
                    state.lastCloudBoxRef.set(null)
                    latestDetections.set(0L to emptyList())
                    state.centeredHits.set(0)
                    state.lastGuidanceRef.set(null)
                    ctx.log("find_object: cloud locate did not spot \"${config.target}\"")
                }
            },
            onFailure = { err ->
                ctx.log("find_object: cloud locate warning: ${err.message ?: err::class.simpleName}")
                handleFindObjectCloudError(scope, ctx, config, state)
            },
        )
    }

    private fun handleFindObjectCloudError(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        config: FindObjectRunConfig,
        state: FindObjectRunState,
    ) {
        val errors = state.consecutiveCloudErrors.incrementAndGet()
        if (errors >= 2 && state.fallbackToLocal.compareAndSet(false, true)) {
            state.lastCloudBoxRef.set(null)
            ctx.log("find_object: falling back to on-device OV70 after $errors consecutive cloud errors")
            val msg = if (config.cantonese) {
                "切換至離線搵物件模式。"
            } else {
                "Switched to offline object finder."
            }
            dispatchSpeech(
                scope = scope,
                ctx = ctx,
                text = msg,
                priority = SpeechPriority.NORMAL,
                displayText = msg,
            )
        }
    }

    private suspend fun runFindObjectLocalStep(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        config: FindObjectRunConfig,
        state: FindObjectRunState,
        frameBytes: ByteArray,
    ) {
        val detResult = ctx.client.detectorExtraction(
            frameBytes,
            DetectionOptions(
                model = DetectionModel.YOLO_OPEN_VOCAB,
                languageHint = config.languageHint,
            ),
        )
        val det = detResult.getOrNull()
        if (det == null) {
            detResult.exceptionOrNull()?.let { err ->
                ctx.log("find_object: detector warning: ${err.message ?: err::class.simpleName}")
            }
            return
        }
        latestDetections.set(System.currentTimeMillis() to det.items)
        val match: FinderMatch? = ObjectFinderMath.locateBest(det.items, config.target)
        if (match != null) {
            handleFinderMatch(scope, ctx, config, state, match, sourceTag = "OV70")
        } else {
            state.centeredHits.set(0)
            state.lastGuidanceRef.set(null)
            maybeSpeakKeepScanning(scope, ctx, config, state, System.currentTimeMillis())
        }
    }

    private fun handleFinderMatch(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        config: FindObjectRunConfig,
        state: FindObjectRunState,
        match: FinderMatch,
        sourceTag: String,
    ) {
        if (state.foundAndCentered.get()) return
        val now = System.currentTimeMillis()
        state.lastSeenAtMs.set(now)
        state.lastUnseenAtMs.set(now)

        val beepInterval = ObjectFinderMath.beepIntervalMs(match.guidance)
        val prevBeep = state.lastBeepAtMs.get()
        if (now - prevBeep >= beepInterval && state.lastBeepAtMs.compareAndSet(prevBeep, now)) {
            scope.launch {
                AndroidSpatialAudioPlayer.playDirectionalBeep(
                    pan = match.pan,
                    urgent = match.guidance == FinderGuidance.CENTERED,
                )
            }
        }

        if (match.guidance == FinderGuidance.CENTERED) {
            val hits = state.centeredHits.incrementAndGet()
            if (hits >= 2) {
                state.lockedConfidence.set(match.confidence)
                state.foundAndCentered.set(true)
                return
            }
        } else {
            state.centeredHits.set(0)
        }

        val lastCoach = state.lastCoachAtMs.get()
        if (lastCoach == 0L || now - lastCoach >= 2_400L) {
            state.lastCoachAtMs.set(now)
            state.lastGuidanceRef.set(match.guidance)
            val distStr = formatApproxDistance(match.estimatedDistanceM, config.cantonese)
            val distSuffix = if (distStr != null) {
                if (config.cantonese) "，約$distStr" else ", about $distStr"
            } else {
                ""
            }
            val coachMsg = when (match.guidance) {
                FinderGuidance.TURN_LEFT, FinderGuidance.SLIGHT_LEFT ->
                    if (config.cantonese) "向左轉搵${config.target}" else "Turn left for ${config.target}"
                FinderGuidance.TURN_RIGHT, FinderGuidance.SLIGHT_RIGHT ->
                    if (config.cantonese) "向右轉搵${config.target}" else "Turn right for ${config.target}"
                FinderGuidance.CENTERED ->
                    if (config.cantonese) {
                        "搵到${config.target}，喺你正前$distSuffix"
                    } else {
                        "Found ${config.target} straight ahead$distSuffix"
                    }
            }
            ctx.log(
                "find_object [$sourceTag]: ${match.guidance} pan=${"%.2f".format(match.pan)} conf=${"%.2f".format(match.confidence)}"
            )
            dispatchSpeech(
                scope = scope,
                ctx = ctx,
                text = coachMsg,
                priority = SpeechPriority.NORMAL,
                displayText = coachMsg,
            )
        }
    }

    private fun maybeSpeakKeepScanning(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        config: FindObjectRunConfig,
        state: FindObjectRunState,
        now: Long,
    ) {
        val unseenSinceLastPrompt = now - state.lastUnseenAtMs.get()
        val unseenSinceLastSeen = now - maxOf(state.scanStartMs, state.lastSeenAtMs.get())
        if (unseenSinceLastPrompt >= 6_000L && unseenSinceLastSeen >= 6_000L) {
            if (state.lastUnseenAtMs.compareAndSet(now - unseenSinceLastPrompt, now)) {
                val keepScanningMsg = if (config.cantonese) {
                    "請繼續慢慢掃描搵${config.target}。"
                } else {
                    "Keep scanning slowly for ${config.target}."
                }
                dispatchSpeech(
                    scope = scope,
                    ctx = ctx,
                    text = keepScanningMsg,
                    priority = SpeechPriority.NORMAL,
                )
            }
        }
    }

    private suspend fun cleanupFindObjectRun(
        ctx: UniversalAppContext,
        state: FindObjectRunState,
    ) {
        val session = state.session
        val cloudJob = state.cloudLocateJob
        state.frameChannel.close()
        cloudJob?.cancel()
        state.photoFallbackJob?.cancel()
        state.collectorJob?.cancel()
        withContext(NonCancellable) {
            session?.let { runCatching { it.stop() } }
            runCatching { withTimeoutOrNull(2_000L) { cloudJob?.join() } }
            if (findObjectSession === session) findObjectSession = null
            if (findObjectJob === state.myJob) findObjectJob = null
            if (state.detectorAcquired) {
                releaseDetectorSession(requestClose = true) { err ->
                    ctx.log("find_object: detector close error: ${err.message ?: err::class.simpleName}")
                }
            }
            latestDetections.set(0L to emptyList())
        }
    }

    private suspend fun runOfflineOcrFallback(
        ctx: UniversalAppContext,
        jpegBytes: ByteArray,
        cantonese: Boolean,
        tag: String,
    ): Boolean {
        ctx.log("$tag: retrying offline with MLKIT_CHINESE")
        val fallbackOcr = ctx.client.ocrExtract(
            jpegBytes,
            OcrOptions(
                model = OcrModel.MLKIT_CHINESE,
                languageHint = LanguageHelper.ocrLanguageHint(modelLanguage(ctx.settings)),
                maxSummaryChars = 150,
            ),
        ).getOrNull()
        if (fallbackOcr != null && fallbackOcr.text.isNotBlank()) {
            val fallbackMsg = if (cantonese) {
                "離線讀字：${fallbackOcr.text}"
            } else {
                "Offline OCR: ${fallbackOcr.text}"
            }
            ctx.log("$tag: offline OCR succeeded (${fallbackOcr.text.length} chars)")
            recordConversation(jpegBytes, tag, fallbackOcr.text)
            recordSpoken(fallbackMsg)
            announce(ctx, fallbackMsg)
            return true
        }
        return false
    }

    private fun checkCrosswalkCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "check_crosswalk"
        override val title: String = "Traffic Light / Crosswalk"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            lastAction = LastAction.CheckCrosswalk
            if (!ctx.client.capabilities.canCapturePhoto) {
                return Result.failure(IllegalStateException("check_crosswalk: selected device cannot capture photos"))
            }

            ctx.log("check_crosswalk: capturing photo")
            val image = captureOrTestPhoto(ctx).getOrElse { error ->
                return handleCaptureError(ctx, "check_crosswalk", error)
            }
            playEarconAsync(ctx, EarconType.CAPTURE)
            ctx.onCapturedImage?.invoke(image)

            val kb = (image.jpegBytes.size + 1023) / 1024
            val language = modelLanguage(ctx.settings)
            val cantonese = LanguageHelper.isCantoneseModelLanguage(language)
            val useOfflineFallback = offlineFallbackEnabled(ctx.settings)
            val safetyReminder = if (cantonese) {
                "過馬路前請務必聆聽交通聲響並小心確認。"
            } else {
                "Always listen for traffic before crossing."
            }
            val config = buildAiConfig(ctx.settings)
            if (config.apiKey.isBlank()) {
                val demoMessage = if (cantonese) {
                    "已經影咗相（${kb} KB）。示範模式：請喺設定輸入 API 金鑰以啟用紅綠燈檢查。$safetyReminder"
                } else {
                    "Photo captured (${kb} KB). Demo mode: add an API key in AI Settings to enable crosswalk checks. $safetyReminder"
                }
                announce(ctx, demoMessage)
                return Result.success(Unit)
            }

            val verbosity = parseResponseVerbosity(ctx.settings[KEY_VERBOSITY])
            val lengthRule = verbosityGuidance(verbosity, cantonese)
            val systemPrompt = if (cantonese) {
                "你係一對智能眼鏡入面嘅香港過馬路安全助手。請用自然香港廣東話（繁體中文）簡潔清晰咁回答，唔好用任何 markdown 符號，以安全為最高原則。如果睇唔清楚燈號，一定要照直講睇唔清，絕對唔好估。"
            } else {
                "You are a Hong Kong pedestrian crossing safety assistant inside smart glasses for a blind user. Be concise, clear, and safety-first. Do not use markdown symbols. If any signal is unclear or occluded, state that clearly and NEVER guess."
            }
            val userPrompt = if (cantonese) {
                "檢查香港行人過路燈（紅公仔、綠公仔、閃動綠公仔）、斑馬線或行人過路處，以及有冇駛近嘅車輛。$lengthRule"
            } else {
                "Check the Hong Kong pedestrian signal (red man, green man, or flashing green man), any zebra or pedestrian crossing, and any oncoming vehicles. $lengthRule"
            }

            playEarconAsync(ctx, EarconType.THINKING)
            ctx.log("check_crosswalk: calling AI...")
            val result = VisionAiClient.analyzeImage(
                config = config,
                jpegBytes = image.jpegBytes,
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                maxTokens = 1024,
                detail = "high",
            )
            return result.fold(
                onSuccess = { res ->
                    ctx.log(
                        "check_crosswalk: AI ${res.latencyMs} ms (${res.resolvedModel}, ${res.compressedBytes / 1024} KB)"
                    )
                    val trimmed = res.text.trim()
                    val combined = if (trimmed.contains(safetyReminder)) {
                        trimmed
                    } else {
                        "$trimmed $safetyReminder"
                    }
                    recordConversation(image.jpegBytes, "check crosswalk", combined)
                    recordSpoken(combined)
                    announce(ctx, combined)
                    Result.success(Unit)
                },
                onFailure = { error ->
                    ctx.log("check_crosswalk: AI failed: ${error.message ?: error::class.simpleName}")
                    if (useOfflineFallback) {
                        val offlineSummary = runOfflineSceneFallback(
                            ctx = ctx,
                            jpegBytes = image.jpegBytes,
                            cantonese = cantonese,
                            includeOcr = false,
                        )
                        if (offlineSummary != null) {
                            ctx.log("check_crosswalk: offline fallback succeeded")
                            val fallbackMsg = "$offlineSummary $safetyReminder"
                            recordSpoken(fallbackMsg)
                            announce(ctx, fallbackMsg)
                            return@fold Result.success(Unit)
                        }
                    }
                    playEarconAsync(ctx, EarconType.ERROR)
                    val errText = if (cantonese) {
                        "唔好意思，紅綠燈檢查失敗，請檢查網絡或者 API 設定。$safetyReminder"
                    } else {
                        "Sorry, crosswalk check failed. Please check your internet or API settings. $safetyReminder"
                    }
                    announce(ctx, errText)
                    Result.failure(error)
                },
            )
        }
    }

    private fun checkCurrencyCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "check_currency"
        override val title: String = "Banknote / Price Tag"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            lastAction = LastAction.CheckCurrency
            if (!ctx.client.capabilities.canCapturePhoto) {
                return Result.failure(IllegalStateException("check_currency: selected device cannot capture photos"))
            }

            val language = modelLanguage(ctx.settings)
            val cantonese = LanguageHelper.isCantoneseModelLanguage(language)
            ctx.log("check_currency: capturing photo")
            val image = captureGuidedDocumentPhoto(ctx, cantonese).getOrElse { error ->
                return handleCaptureError(ctx, "check_currency", error)
            }
            playEarconAsync(ctx, EarconType.CAPTURE)
            ctx.onCapturedImage?.invoke(image)

            val kb = (image.jpegBytes.size + 1023) / 1024
            val useOfflineFallback = offlineFallbackEnabled(ctx.settings)
            val config = buildAiConfig(ctx.settings)
            if (config.apiKey.isBlank()) {
                val demoMessage = if (cantonese) {
                    "已經影咗相（${kb} KB）。示範模式：請喺設定輸入 API 金鑰以啟用銀紙及價錢辨識。"
                } else {
                    "Photo captured (${kb} KB). Demo mode: add an API key in AI Settings to enable banknote and price checks."
                }
                announce(ctx, demoMessage)
                return Result.success(Unit)
            }

            val verbosity = parseResponseVerbosity(ctx.settings[KEY_VERBOSITY])
            val lengthRule = verbosityGuidance(verbosity, cantonese)
            val systemPrompt = if (cantonese) {
                "你係一對智能眼鏡入面嘅視障輔助助手。請用自然香港廣東話（繁體中文）辨識香港紙幣、八達通機餘額螢幕及貨架/餐牌價錢牌，唔好用任何 markdown 符號。如果任何數字模糊或者反光睇唔清，一定要話睇唔清，絕對唔好估。"
            } else {
                "You are an assistive guide inside smart glasses for a blind user. Identify Hong Kong banknotes, Octopus reader balance screens, and shelf or menu price tags accurately. Do not use markdown symbols. If any digit is blurry, partial, or glared out, say it is unreadable and NEVER guess."
            }
            val userPrompt = if (cantonese) {
                "讀出畫面入面嘅港幣紙幣面額（$10、$20、$50、$100、$500、$1,000）、八達通機餘額螢幕數字，或者貨架同餐牌上嘅價錢。睇唔清嘅數字絕對唔好估。$lengthRule"
            } else {
                "Read any HKD banknote denomination ($10, $20, $50, $100, $500, $1,000), Octopus reader balance screen, or shelf/menu price tag in this image. Never guess unreadable digits. $lengthRule"
            }

            playEarconAsync(ctx, EarconType.THINKING)
            ctx.log("check_currency: calling AI...")
            val result = VisionAiClient.analyzeImage(
                config = config,
                jpegBytes = image.jpegBytes,
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                maxTokens = 1024,
                detail = "high",
            )
            return result.fold(
                onSuccess = { res ->
                    ctx.log(
                        "check_currency: AI ${res.latencyMs} ms (${res.resolvedModel}, ${res.compressedBytes / 1024} KB)"
                    )
                    recordConversation(image.jpegBytes, "read banknote or price", res.text)
                    recordSpoken(res.text)
                    announce(ctx, res.text)
                    Result.success(Unit)
                },
                onFailure = { error ->
                    ctx.log("check_currency: AI failed: ${error.message ?: error::class.simpleName}")
                    if (useOfflineFallback &&
                        runOfflineOcrFallback(ctx, image.jpegBytes, cantonese, "check_currency")
                    ) {
                        return@fold Result.success(Unit)
                    }
                    playEarconAsync(ctx, EarconType.ERROR)
                    val errText = if (cantonese) {
                        "唔好意思，銀紙及價錢辨識失敗，請檢查網絡或者 API 設定。"
                    } else {
                        "Sorry, banknote and price check failed. Please check your internet or API settings."
                    }
                    announce(ctx, errText)
                    Result.failure(error)
                },
            )
        }
    }

    private fun checkExpiryCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "check_expiry"
        override val title: String = "Expiry / Medicine Label"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            lastAction = LastAction.CheckExpiry
            if (!ctx.client.capabilities.canCapturePhoto) {
                return Result.failure(IllegalStateException("check_expiry: selected device cannot capture photos"))
            }

            val language = modelLanguage(ctx.settings)
            val cantonese = LanguageHelper.isCantoneseModelLanguage(language)
            ctx.log("check_expiry: capturing photo")
            val image = captureGuidedDocumentPhoto(ctx, cantonese).getOrElse { error ->
                return handleCaptureError(ctx, "check_expiry", error)
            }
            playEarconAsync(ctx, EarconType.CAPTURE)
            ctx.onCapturedImage?.invoke(image)

            val kb = (image.jpegBytes.size + 1023) / 1024
            val useOfflineFallback = offlineFallbackEnabled(ctx.settings)
            val config = buildAiConfig(ctx.settings)
            if (config.apiKey.isBlank()) {
                val demoMessage = if (cantonese) {
                    "已經影咗相（${kb} KB）。示範模式：請喺設定輸入 API 金鑰以啟用到期日及藥樽標籤檢查。"
                } else {
                    "Photo captured (${kb} KB). Demo mode: add an API key in AI Settings to enable expiry and medicine label checks."
                }
                announce(ctx, demoMessage)
                return Result.success(Unit)
            }

            val verbosity = parseResponseVerbosity(ctx.settings[KEY_VERBOSITY])
            val lengthRule = verbosityGuidance(verbosity, cantonese)
            val systemPrompt = if (cantonese) {
                "你係一對智能眼鏡入面嘅視障輔助助手。請用自然香港廣東話（繁體中文）讀出產品名稱、到期日同藥物服法指示，唔好用任何 markdown 符號。如果任何文字或日期模糊睇唔清，一定要照直講睇唔清，絕對唔好估，以用藥同食品安全為先。"
            } else {
                "You are an assistive guide inside smart glasses for a blind user. Read product names, expiry dates, and medicine dosage instructions accurately. Do not use markdown symbols. If any text or date is blurry or partially obscured, say it is unreadable and NEVER guess."
            }
            val userPrompt = if (cantonese) {
                "搵出並讀出 EXP、Best Before、Use By、此日期前最佳、此日期或之前食用嘅日期、產品名稱，同埋任何藥物劑量或服法指示。睇唔清嘅文字絕對唔好估。$lengthRule"
            } else {
                "Find and read any EXP, Best Before, Use By, 此日期前最佳, or 此日期或之前食用 date, the product name, and any medicine dosage instructions. Never guess unreadable text. $lengthRule"
            }

            playEarconAsync(ctx, EarconType.THINKING)
            ctx.log("check_expiry: calling AI...")
            val result = VisionAiClient.analyzeImage(
                config = config,
                jpegBytes = image.jpegBytes,
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                maxTokens = 1024,
                detail = "high",
            )
            return result.fold(
                onSuccess = { res ->
                    ctx.log(
                        "check_expiry: AI ${res.latencyMs} ms (${res.resolvedModel}, ${res.compressedBytes / 1024} KB)"
                    )
                    recordConversation(image.jpegBytes, "read expiry or medicine label", res.text)
                    recordSpoken(res.text)
                    announce(ctx, res.text)
                    Result.success(Unit)
                },
                onFailure = { error ->
                    ctx.log("check_expiry: AI failed: ${error.message ?: error::class.simpleName}")
                    if (useOfflineFallback &&
                        runOfflineOcrFallback(ctx, image.jpegBytes, cantonese, "check_expiry")
                    ) {
                        return@fold Result.success(Unit)
                    }
                    playEarconAsync(ctx, EarconType.ERROR)
                    val errText = if (cantonese) {
                        "唔好意思，到期日及標籤辨識失敗，請檢查網絡或者 API 設定。"
                    } else {
                        "Sorry, expiry and medicine label check failed. Please check your internet or API settings."
                    }
                    announce(ctx, errText)
                    Result.failure(error)
                },
            )
        }
    }

    private data class ObstacleRunConfig(
        val canStream: Boolean,
        val canPhoto: Boolean,
        val language: String,
        val cantonese: Boolean,
        val useOfflineFallback: Boolean,
        val usePowerSaver: Boolean,
        val aiConfig: VisionAiClient.VisionAiConfig,
        val obstacleOptions: DetectionOptions,
        val selectedDetectionModel: DetectionModel,
        val perfMode: String,
        val baseObstacleSensitivity: Float,
        val depthIntervalMs: Long,
        val enableDepth: Boolean,
        val isOfflineOnly: Boolean,
        val systemPrompt: String,
        val userPrompt: String,
    )

    private class ObstacleRunState(
        val myJob: Job?,
    ) {
        val frameChannel = Channel<Pair<Long, ByteArray>>(Channel.CONFLATED)
        val streamEnded = AtomicReference(false)
        @Volatile var session: VideoStreamSession? = null
        @Volatile var collectorJob: Job? = null
        @Volatile var photoFallbackJob: Job? = null
        @Volatile var depthJob: Job? = null
        @Volatile var cloudJob: Job? = null
        @Volatile var detectorAcquired: Boolean = false
        @Volatile var finalState: ObstacleModeState = ObstacleModeState.IDLE
        val modeStartMs: Long = System.currentTimeMillis()
        @Volatile var loopStartMs: Long = modeStartMs
        val approachTracker = ApproachTracker()
        val obstacleTracker = ObstacleTracker()
        val lastApproachAlertAtMsRef = AtomicReference(0L)
        val consecutiveCloudErrors = AtomicInteger(0)
        val runtimeFallbackToOffline = AtomicBoolean(false)
        var wasStationary: Boolean = false
        val localCheckCount = AtomicInteger(0)
        val localLatencyTotalMs = AtomicLong(0L)
        val localUrgentCount = AtomicInteger(0)
        val depthCheckCount = AtomicInteger(0)
        val depthLatencyTotalMs = AtomicLong(0L)
        var lastDepthCheckAtMs: Long = 0L
        val lastCalibLogAtMsRef = AtomicLong(0L)
        val cloudCheckCount = AtomicInteger(0)
        val cloudLatencyTotalMs = AtomicLong(0L)
        var lastCloudStartedAtMs: Long = 0L
        val latestDepthRef = AtomicReference<Pair<Long, DepthEstimate>?>(null)
        val lastLocalKeyRef = AtomicReference("")
        val lastLocalDistRef = AtomicReference<Float?>(null)
        val lastLocalAlertAtMsRef = AtomicReference(0L)
        val lastLocalAlertDirRef = AtomicReference<DirectionSector?>(null)
        val lastLocalAlertGenericRef = AtomicReference(false)
        val pinnedAlertBoxRef = AtomicReference<Pair<Long, DetectedItem>?>(null)
        val lastSideBeepLeftAtMsRef = AtomicReference(0L)
        val lastSideBeepRightAtMsRef = AtomicReference(0L)
        val lastSafeAnnouncedAtMsRef = AtomicReference(0L)
        val hadObstacleOrJustStartedRef = AtomicReference(true)
        var lastCloudWarning: String = ""
        var lastCloudWarningAtMs: Long = 0L
        @Volatile var lastDemoDisplayAtMs: Long = 0L
        val forkConsecutive = AtomicInteger(0)
        val lastForkAlertAtMsRef = AtomicLong(0L)
    }

    private fun buildObstacleRunConfig(ctx: UniversalAppContext): ObstacleRunConfig {
        val language = modelLanguage(ctx.settings)
        val cantonese = LanguageHelper.isCantoneseModelLanguage(language)
        val aiConfig = buildAiConfig(ctx.settings)
        val obstacleOptions = buildObstacleOptions(ctx.settings)
        val selectedDetectionModel = obstacleOptions.model
        val perfMode = when (ctx.settings[KEY_PERF_MODE]?.trim()?.lowercase()) {
            "fast", "fast_depth" -> "fast_depth"
            "high_accuracy", "high", "oiv7", "ov" -> "high_accuracy"
            else -> "balanced"
        }
        val baseObstacleSensitivity = (ctx.settings[KEY_OBSTACLE_SENSITIVITY]?.toFloatOrNull() ?: 1.0f)
            .coerceIn(0.5f, 2.0f)
        val depthIntervalMs = when (perfMode) {
            "fast_depth" -> 1800L
            "high_accuracy" -> 1200L
            else -> 1500L
        }
        val enableDepth = selectedDetectionModel != DetectionModel.VISION_AI
        val isOfflineOnly = aiConfig.apiKey.isBlank() ||
            selectedDetectionModel == DetectionModel.MLKIT ||
            selectedDetectionModel == DetectionModel.YOLO ||
            selectedDetectionModel == DetectionModel.YOLO_OPEN_VOCAB ||
            selectedDetectionModel == DetectionModel.FAST_LITE ||
            selectedDetectionModel == DetectionModel.BALANCED_LITE2
        val systemPrompt = if (cantonese) {
            "你係智能眼鏡實時障礙物助手。只報會撞倒、絆倒或受傷嘅危險（車、單車、樓梯、落差、積水），或者大件擋住行路通道嘅障礙（人、檯、牆、門、柱、路障）。忽略細小物件、招牌、海報、螢幕同唔阻路嘅側邊物件。如果明顯擋路但唔肯定係乜，msg 填「正前有障礙物」，唔好估。如果見到前面係分叉路／岔路（中間被分隔、左右兩邊都有路行），喺 JSON 加入 \"fork\":true、\"branches\":\"left,right\"（逗號分隔，可用 left/front_left/front/front_right/right）同 \"fork_conf\":0.0-1.0；否則寫 \"fork\":false。只輸出單行 JSON，box 用 0 至 1000 [ymin,xmin,ymax,xmax]：暢通答 {\"safe\":true,\"fork\":false}；擋路或危險答 {\"safe\":false,\"msg\":\"<最多5個中文字>\",\"dir\":\"left|front_left|front|front_right|right\",\"box\":[ymin,xmin,ymax,xmax]}。"
        } else {
            "You are a real-time walking obstacle detector inside smart glasses. ONLY report hazards that could hurt, crash, or trip the user (vehicles, bikes, stairs, drop-offs, wet floors) OR large obstacles physically blocking the walking path (people, desks/tables, walls, doors, pillars, barriers). Ignore small items, signs, posters, screens, or side objects that do not block walking. If clearly blocking but unsure what it is, say \"Obstacle front\" — NEVER guess! If there is a visible fork / path split ahead (centre divided, walkable on both sides), add \"fork\":true, \"branches\":\"left,right\" (comma list from left/front_left/front/front_right/right) and \"fork_conf\":0.0-1.0 to the JSON; otherwise set \"fork\":false. Reply ONLY with single-line JSON using [ymin,xmin,ymax,xmax] in 0..1000: clear -> {\"safe\":true,\"fork\":false}; blocked/hazard -> {\"safe\":false,\"msg\":\"<4 words or fewer>\",\"dir\":\"left|front_left|front|front_right|right\",\"box\":[ymin,xmin,ymax,xmax]}."
        }
        val userPrompt = if (cantonese) {
            "只報危險或大件擋路障礙（單行 JSON），並用 fork 欄位報告前方有冇分叉路。唔肯定係乜就 msg 寫「正前有障礙物」，暢通答 {\"safe\":true}。"
        } else {
            "Report only hazards or large blocking obstacles as single-line JSON, and use the fork field to report any fork ahead. If unsure what is blocking, use msg \"Obstacle front\". If clear, reply {\"safe\":true}."
        }
        return ObstacleRunConfig(
            canStream = ctx.client.capabilities.canStreamVideo,
            canPhoto = ctx.client.capabilities.canCapturePhoto,
            language = language,
            cantonese = cantonese,
            useOfflineFallback = offlineFallbackEnabled(ctx.settings),
            usePowerSaver = powerSaverEnabled(ctx.settings),
            aiConfig = aiConfig,
            obstacleOptions = obstacleOptions,
            selectedDetectionModel = selectedDetectionModel,
            perfMode = perfMode,
            baseObstacleSensitivity = baseObstacleSensitivity,
            depthIntervalMs = depthIntervalMs,
            enableDepth = enableDepth,
            isOfflineOnly = isOfflineOnly,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
        )
    }

    /**
     * Hard switch into obstacle mode from a voice command: interrupt any speech/audio and
     * any running Find-Object session, wait for a pending stop to finish, then start obstacle
     * mode immediately. Works for both English and Cantonese voice intents.
     */
    private suspend fun switchToObstacleMode(ctx: UniversalAppContext): Result<Unit> {
        cancelActiveSpeech()
        runCatching { ctx.client.stopAudio() }
        if (isFindObjectRunning()) {
            stopFindObjectAndWait()
        }
        val stoppingJob = obstacleStateMutex.withLock {
            if (obstacleState == ObstacleModeState.STOPPING) obstacleJob else null
        }
        if (stoppingJob != null) {
            runCatching { withTimeoutOrNull(1_500L) { stoppingJob.join() } }
            obstacleStateMutex.withLock {
                if (obstacleState == ObstacleModeState.STOPPING) {
                    obstacleState = ObstacleModeState.IDLE
                    obstacleJob = null
                    activeVideoSession = null
                }
            }
        }
        return startObstacleModeCommand().run(ctx)
    }

    private fun startObstacleModeCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "obstacle_start"
        override val title: String = "Start Obstacle Mode"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            val config = buildObstacleRunConfig(ctx)
            if (!config.canStream && !config.canPhoto) {
                return Result.failure(
                    IllegalStateException("obstacle_start: selected device supports neither video streaming nor photo capture")
                )
            }
            clearStaleTestPhotoIfPresent(ctx)
            val runScope = ctx.scope ?: CoroutineScope(SupervisorJob() + Dispatchers.Default)

            if (isFindObjectRunning()) {
                stopFindObjectAndWait()
            }

            var jobToStart: Job? = null
            val alreadyActive = obstacleStateMutex.withLock {
                if (obstacleState == ObstacleModeState.RUNNING ||
                    obstacleState == ObstacleModeState.STARTING ||
                    obstacleState == ObstacleModeState.STOPPING
                ) {
                    true
                } else {
                    obstacleState = ObstacleModeState.STARTING
                    val launched = runScope.launch(context = Dispatchers.Default, start = CoroutineStart.LAZY) {
                        runObstacleSession(this, ctx, config)
                    }
                    obstacleJob = launched
                    jobToStart = launched
                    false
                }
            }
            jobToStart?.start()

            if (alreadyActive) {
                val alreadyMsg = if (config.cantonese) {
                    "障礙物偵測已經開啟緊。"
                } else {
                    "Obstacle mode is already running."
                }
                announce(ctx, alreadyMsg)
            }
            return Result.success(Unit)
        }
    }

    private suspend fun runObstacleSession(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        config: ObstacleRunConfig,
    ) {
        val state = ObstacleRunState(myJob = scope.coroutineContext[Job])
        try {
            acquireDetectorSession()
            state.detectorAcquired = true

            if (!openObstacleStreamOrFallback(scope, ctx, config, state)) {
                return
            }

            val movedToRunning = obstacleStateMutex.withLock {
                if (obstacleState == ObstacleModeState.STARTING) {
                    obstacleState = ObstacleModeState.RUNNING
                    true
                } else {
                    false
                }
            }
            if (!movedToRunning) return

            applyCameraGeometrySettings(ctx)
            AndroidCameraGeometry.resetCalibrator()
            if (AndroidCameraGeometry.motionSource == MotionSensorLocation.HOST_DEVICE) {
                AndroidMotionMonitor.start()
            } else if (config.usePowerSaver) {
                ctx.log("Power saver disabled: no camera-attached motion sensor (video / tethered glasses)")
            }
            ctx.log("Camera geometry: ${AndroidCameraGeometry.describe()}")
            announceObstacleModeStart(ctx, config)
            latestDetections.set(0L to emptyList())
            state.loopStartMs = System.currentTimeMillis()
            runObstacleLoop(scope, ctx, config, state)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            ctx.log("Obstacle mode error: ${e.message ?: e::class.simpleName}")
        } finally {
            cleanupObstacleRun(ctx, config, state)
        }
    }

    private suspend fun openObstacleStreamOrFallback(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        config: ObstacleRunConfig,
        state: ObstacleRunState,
    ): Boolean {
        if (config.canStream) {
            val streamRes = ctx.client.startVideoStream(
                VideoStreamOptions(
                    preferredWidth = 640,
                    preferredHeight = 480,
                    frameRateTier = if (config.isOfflineOnly) {
                        VideoFrameRateTier.NATIVE
                    } else {
                        VideoFrameRateTier.HIGH
                    },
                )
            )
            state.session = streamRes.getOrNull()
            if (state.session == null) {
                ctx.log(
                    "obstacle_start: video stream failed (${streamRes.exceptionOrNull()?.message ?: "unknown"}), checking photo-capture fallback"
                )
            }
        }

        val activeSession = state.session
        if (activeSession != null) {
            activeVideoSession = activeSession
            state.collectorJob = scope.launch {
                collectObstacleStreamFrames(ctx, activeSession, state)
            }
            return true
        }
        if (config.canPhoto) {
            ctx.log("Obstacle mode using photo-capture fallback (device has no video stream)")
            state.photoFallbackJob = scope.launch {
                runObstaclePhotoFallback(this, ctx, state)
            }
            return true
        }
        state.finalState = ObstacleModeState.FAILED
        val failureText = if (config.cantonese) {
            "障礙物偵測開唔到：裝置唔支援串流或者影相。"
        } else {
            "Unable to start obstacle mode: device does not support video stream or photo capture."
        }
        announce(ctx, failureText)
        return false
    }

    private suspend fun collectObstacleStreamFrames(
        ctx: UniversalAppContext,
        activeSession: VideoStreamSession,
        state: ObstacleRunState,
    ) {
        try {
            activeSession.frames.collect { frame ->
                if (!frame.endOfStream && frame.bytes.isNotEmpty()) {
                    state.frameChannel.trySend(System.currentTimeMillis() to frame.bytes)
                } else if (frame.endOfStream) {
                    state.streamEnded.set(true)
                    ctx.log("obstacle_start: video stream ended")
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            ctx.log("obstacle_start: frame collector error: ${e.message ?: e::class.simpleName}")
        } finally {
            state.streamEnded.set(true)
            state.frameChannel.close()
        }
    }

    private suspend fun runObstaclePhotoFallback(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        state: ObstacleRunState,
    ) {
        var consecutiveErrors = 0
        try {
            while (scope.isActive && !state.streamEnded.get()) {
                val photoRes = ctx.client.capturePhoto(
                    CaptureOptions(
                        photoQuality = PhotoQuality.LOW,
                        targetWidth = 640,
                        targetHeight = 480,
                        timeoutMs = 8_000L,
                    )
                )
                photoRes.fold(
                    onSuccess = { img ->
                        consecutiveErrors = 0
                        if (img.jpegBytes.isNotEmpty()) {
                            state.frameChannel.trySend(System.currentTimeMillis() to img.jpegBytes)
                        }
                    },
                    onFailure = { err ->
                        if (err is CancellationException) throw err
                        consecutiveErrors += 1
                        ctx.log("obstacle photo fallback error: ${err.message ?: err::class.simpleName}")
                        if (consecutiveErrors >= 5) {
                            state.streamEnded.set(true)
                        } else {
                            delay(300L)
                        }
                    },
                )
                delay(30L)
            }
        } finally {
            state.frameChannel.close()
        }
    }

    private suspend fun announceObstacleModeStart(
        ctx: UniversalAppContext,
        config: ObstacleRunConfig,
    ) {
        val startMsg = when {
            config.selectedDetectionModel == DetectionModel.VISION_AI ->
                if (config.cantonese) "雲端障礙偵測開始" else "Cloud obstacle on"
            config.isOfflineOnly ->
                if (config.cantonese) "障礙偵測開始" else "Obstacle mode on"
            else ->
                if (config.cantonese) "混合障礙偵測開始" else "Hybrid obstacle on"
        }
        announce(ctx, startMsg)
    }

    private suspend fun runObstacleLoop(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        config: ObstacleRunConfig,
        state: ObstacleRunState,
    ) {
        while (scope.isActive && !state.streamEnded.get()) {
            val frameSample = state.frameChannel.receiveCatching().getOrNull() ?: break
            if (System.currentTimeMillis() - frameSample.first > 1_200L) {
                continue
            }
            runObstacleLoopIteration(scope, ctx, config, state, frameSample.second)
        }
    }

    private suspend fun runObstacleLoopIteration(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        config: ObstacleRunConfig,
        state: ObstacleRunState,
        frameBytes: ByteArray,
    ) {
        val loopStart = System.currentTimeMillis()
        val isStill = config.usePowerSaver &&
            AndroidCameraGeometry.motionSource == MotionSensorLocation.HOST_DEVICE &&
            AndroidMotionMonitor.isStationary() &&
            (loopStart - state.lastLocalAlertAtMsRef.get()) >= 3_000L
        if (isStill != state.wasStationary) {
            state.wasStationary = isStill
            if (isStill) {
                ctx.log("Power saver: stationary, reducing obstacle check rate")
            } else {
                ctx.log("Power saver: movement detected, resuming full rate")
            }
        }
        val effectiveDepthIntervalMs = if (isStill) config.depthIntervalMs * 2L else config.depthIntervalMs
        val fallbackOfflineActive = state.runtimeFallbackToOffline.get()
        val useLocalNow = config.selectedDetectionModel != DetectionModel.VISION_AI || fallbackOfflineActive
        val effectiveEnableDepth = config.enableDepth || fallbackOfflineActive
        val currentSensitivity = effectiveObstacleSensitivity(config.baseObstacleSensitivity)

        // 1) Fast on-device SDK Object Detection + SpatialMath
        val localStep = runLocalObstacleStep(
            scope = scope,
            ctx = ctx,
            config = config,
            state = state,
            frameBytes = frameBytes,
            loopStart = loopStart,
            obstacleSensitivity = currentSensitivity,
            fallbackOfflineActive = fallbackOfflineActive,
            useLocalNow = useLocalNow,
        )
        if (localStep.checked) {
            state.localCheckCount.incrementAndGet()
            state.localLatencyTotalMs.addAndGet(localStep.latencyMs)
            if (localStep.urgent != 0) state.localUrgentCount.addAndGet(localStep.urgent)
        }

        // 1b) Async Monocular Depth check (MiDaS-small) — never blocks object detection/stream
        maybeLaunchObstacleDepthCheck(
            scope = scope,
            ctx = ctx,
            config = config,
            state = state,
            frameBytes = frameBytes,
            effectiveEnableDepth = effectiveEnableDepth,
            effectiveDepthIntervalMs = effectiveDepthIntervalMs,
        )

        // 2) Background Cloud VLM context check every ~2.5s (5s when stationary)
        maybeLaunchObstacleCloudCheck(scope, ctx, config, state, frameBytes)

        if (isStill) delay(380L)
    }

    private suspend fun maybeAnnounceSafe(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        config: ObstacleRunConfig,
        state: ObstacleRunState,
        displayText: String,
        throttleDisplay: Boolean,
    ) {
        val nowSafe = System.currentTimeMillis()
        if (nowSafe - state.lastLocalAlertAtMsRef.get() < 3_000L) return
        val shouldDisplay = !throttleDisplay || (nowSafe - state.lastDemoDisplayAtMs >= 1_500L)
        if (shouldDisplay && ctx.client.capabilities.canDisplayText) {
            if (throttleDisplay) state.lastDemoDisplayAtMs = nowSafe
            ctx.client.display(displayText, DisplayOptions())
        }
        val firstClear = state.hadObstacleOrJustStartedRef.get() && (nowSafe - state.loopStartMs) >= 3_000L
        val periodicClear = (nowSafe - state.lastSafeAnnouncedAtMsRef.get()) >= 20_000L
        if (firstClear || periodicClear) {
            if (quietObstacleEnabled(ctx.settings)) {
                state.lastSafeAnnouncedAtMsRef.set(nowSafe)
                state.hadObstacleOrJustStartedRef.set(false)
            } else {
                val safeSpoken = if (config.cantonese) "前方安全" else "Path clear"
                val dispatched = dispatchSpeech(scope, ctx, safeSpoken, SpeechPriority.LOW)
                if (dispatched) {
                    state.lastSafeAnnouncedAtMsRef.set(nowSafe)
                    state.hadObstacleOrJustStartedRef.set(false)
                }
            }
        }
    }

    /**
     * Speaks a low-priority, cautiously-worded fork (分叉路) hint and plays left/right stereo
     * beacons for the open branches. Fork hints never override urgent obstacle/drop-off alerts
     * and are throttled to once every 20 s per approach.
     */
    private suspend fun maybeAnnounceFork(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        config: ObstacleRunConfig,
        state: ObstacleRunState,
        branches: List<DirectionSector>,
        confidence: Float,
        source: String,
    ) {
        if (branches.isEmpty()) return
        val now = System.currentTimeMillis()
        if (now - state.lastLocalAlertAtMsRef.get() < 2_500L) return
        val prev = state.lastForkAlertAtMsRef.get()
        if (now - prev < 20_000L) return
        if (!state.lastForkAlertAtMsRef.compareAndSet(prev, now)) return

        val hasLeft = branches.any { it == DirectionSector.LEFT || it == DirectionSector.FRONT_LEFT }
        val hasRight = branches.any { it == DirectionSector.RIGHT || it == DirectionSector.FRONT_RIGHT }
        val message = if (config.cantonese) {
            when {
                hasLeft && hasRight -> "前方似乎有分叉路，左右兩邊都有路。"
                hasLeft -> "前方似乎有分叉路，左邊有路。"
                hasRight -> "前方似乎有分叉路，右邊有路。"
                else -> "前方似乎有分叉路，請小心。"
            }
        } else {
            when {
                hasLeft && hasRight -> "There may be a fork ahead, with paths on the left and right."
                hasLeft -> "There may be a fork ahead, with a path on the left."
                hasRight -> "There may be a fork ahead, with a path on the right."
                else -> "There may be a fork ahead. Please be careful."
            }
        }
        ctx.log("Fork [$source] (conf=${"%.2f".format(confidence)}, branches=${branches.joinToString(",")}): $message")
        dispatchSpeech(
            scope = scope,
            ctx = ctx,
            text = message,
            priority = SpeechPriority.NORMAL,
            displayText = message,
        )
        scope.launch {
            for (dir in branches) {
                val pan = if (dir == DirectionSector.LEFT || dir == DirectionSector.FRONT_LEFT) -0.6f else 0.6f
                AndroidSpatialAudioPlayer.playDirectionalBeep(pan = pan, urgent = false)
                delay(170L)
            }
        }
    }

    private fun maybeLaunchObstacleDepthCheck(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        config: ObstacleRunConfig,
        state: ObstacleRunState,
        frameBytes: ByteArray,
        effectiveEnableDepth: Boolean,
        effectiveDepthIntervalMs: Long,
    ) {
        val nowForDepth = System.currentTimeMillis()
        if (!effectiveEnableDepth ||
            state.depthJob?.isActive == true ||
            (nowForDepth - state.lastDepthCheckAtMs) < effectiveDepthIntervalMs
        ) {
            return
        }
        state.lastDepthCheckAtMs = nowForDepth
        state.depthJob = scope.launch {
            runObstacleDepthCheck(this, ctx, config, state, frameBytes)
        }
    }

    private suspend fun runObstacleDepthCheck(
        jobScope: CoroutineScope,
        ctx: UniversalAppContext,
        config: ObstacleRunConfig,
        state: ObstacleRunState,
        frameBytes: ByteArray,
    ) {
        val depthSensitivity = effectiveObstacleSensitivity(config.baseObstacleSensitivity)
        val depthResult = ctx.client.estimateDepth(frameBytes, depthSensitivity)
        depthResult.onFailure { err ->
            ctx.log("Depth estimator error: ${err.message ?: err::class.simpleName}")
        }
        val depth = depthResult.getOrNull() ?: return
        state.depthCheckCount.incrementAndGet()
        state.depthLatencyTotalMs.addAndGet(depth.latencyMs)
        val nowDepth = System.currentTimeMillis()
        state.latestDepthRef.set(nowDepth to depth)
        maybeLogDepthCalib(ctx, state, depth, nowDepth)
        val depthAlert = DepthAnalyzer.toSpatialAlert(depth)
        val stabilizedDepth = stabilizeSpatialAlert(depthAlert, trackingId = null, minFramesOverride = 2)
        val recentObjectAlert = (nowDepth - state.lastLocalAlertAtMsRef.get()) < 1_000L
        if (stabilizedDepth == null || !stabilizedDepth.isUrgent || recentObjectAlert) {
            // No urgent depth hazard: opportunistically probe for a path fork (offline heuristic,
            // requires several consecutive depth frames before it is spoken aloud).
            val fork = ForkDetector.detect(depth)
            if (fork != null && fork.isFork && fork.branches.isNotEmpty()) {
                if (state.forkConsecutive.incrementAndGet() >= 2) {
                    maybeAnnounceFork(jobScope, ctx, config, state, fork.branches, fork.confidence, "DEPTH")
                }
            } else {
                state.forkConsecutive.set(0)
            }
            return
        }
        state.forkConsecutive.set(0)

        state.localUrgentCount.incrementAndGet()
        val alertKey = "${stabilizedDepth.label.lowercase()}-${stabilizedDepth.direction.name}"
        val currDist = stabilizedDepth.distanceM
        val prevDist = state.lastLocalDistRef.get()
        val jumpedCloser = prevDist != null && currDist != null && (prevDist - currDist) >= 0.5f
        val sameAlert = alertKey == state.lastLocalKeyRef.get() && !jumpedCloser
        val cooldownMs = if (sameAlert) 2_500L else 1_100L
        if (nowDepth - state.lastLocalAlertAtMsRef.get() < cooldownMs) return

        emitObstacleDepthAlert(jobScope, ctx, config, state, depth, stabilizedDepth, alertKey, nowDepth, frameBytes)
    }

    private suspend fun emitObstacleDepthAlert(
        jobScope: CoroutineScope,
        ctx: UniversalAppContext,
        config: ObstacleRunConfig,
        state: ObstacleRunState,
        depth: DepthEstimate,
        stabilizedDepth: SpatialAlert,
        alertKey: String,
        nowDepth: Long,
        frameBytes: ByteArray,
    ) {
        val isDropOff = stabilizedDepth.label.equals("drop_off", ignoreCase = true)
        val isCloseSurface = stabilizedDepth.label.equals("close_surface", ignoreCase = true)
        val message = if (!depth.isFlatCloseSurface && isCloseSurface) {
            if (config.cantonese) "正前有障礙物" else "Obstacle front"
        } else {
            formatSpatialWarning(stabilizedDepth, config.cantonese)
        }
        val currDist = stabilizedDepth.distanceM
        val distLog = currDist?.let { "%.1fm".format(it) } ?: "?"
        val displayText = message
        val urgentHaptic = stabilizedDepth.distanceLevel == DistanceLevel.CLOSE || isDropOff
        val depthBoxLabel = when {
            isDropOff -> "drop_off"
            isCloseSurface -> "obstacle"
            else -> stabilizedDepth.label
        }
        val depthItem = DetectedItem(
            label = depthBoxLabel,
            confidence = 0.85f,
            box = ObstaclePolicy.sectorAlertBox(stabilizedDepth.direction, isDropOff),
            estimatedDistanceM = currDist,
        )
        if (quietObstacleEnabled(ctx.settings)) {
            if (ctx.client.capabilities.canDisplayText) {
                ctx.client.display(displayText, DisplayOptions())
            }
            state.lastLocalKeyRef.set(alertKey)
            state.lastLocalDistRef.set(currDist)
            state.lastLocalAlertAtMsRef.set(nowDepth)
            state.lastLocalAlertDirRef.set(stabilizedDepth.direction)
            state.lastLocalAlertGenericRef.set(isGenericObstacleLabel(stabilizedDepth.label))
            state.hadObstacleOrJustStartedRef.set(true)
            pinObstacleAlertBox(ctx, state, depthItem, frameBytes)
            jobScope.launch {
                AndroidSpatialAudioPlayer.playDirectionalBeep(
                    pan = stabilizedDepth.pan,
                    urgent = urgentHaptic,
                )
            }
            triggerObstacleHaptic(ctx, urgentDouble = urgentHaptic)
            ctx.log(
                "DEPTH [QUIET] (${depth.latencyMs} ms, dir=${stabilizedDepth.direction}, dist=$distLog, flat=${depth.isFlatCloseSurface}): $message"
            )
            return
        }
        val dispatched = dispatchSpeech(
            scope = jobScope,
            ctx = ctx,
            text = message,
            priority = SpeechPriority.URGENT,
            displayText = displayText,
            speechRate = 1.15f,
        )
        if (dispatched) {
            state.lastLocalKeyRef.set(alertKey)
            state.lastLocalDistRef.set(currDist)
            state.lastLocalAlertAtMsRef.set(nowDepth)
            state.lastLocalAlertDirRef.set(stabilizedDepth.direction)
            state.lastLocalAlertGenericRef.set(isGenericObstacleLabel(stabilizedDepth.label))
            state.hadObstacleOrJustStartedRef.set(true)
            pinObstacleAlertBox(ctx, state, depthItem, frameBytes)
            triggerObstacleHaptic(ctx, urgentDouble = urgentHaptic)
            ctx.log(
                "DEPTH (${depth.latencyMs} ms, dir=${stabilizedDepth.direction}, dist=$distLog, flat=${depth.isFlatCloseSurface}): $message"
            )
        }
    }

    private fun maybeLaunchObstacleCloudCheck(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        config: ObstacleRunConfig,
        state: ObstacleRunState,
        frameBytes: ByteArray,
    ) {
        val now = System.currentTimeMillis()
        val model = config.selectedDetectionModel
        val cloudIntervalMs = if (state.wasStationary) 3_500L else 1_000L
        if (model == DetectionModel.MLKIT ||
            model == DetectionModel.YOLO ||
            model == DetectionModel.YOLO_OPEN_VOCAB ||
            model == DetectionModel.FAST_LITE ||
            model == DetectionModel.BALANCED_LITE2 ||
            config.aiConfig.apiKey.isBlank() ||
            state.cloudJob?.isActive == true ||
            now - state.lastCloudStartedAtMs < cloudIntervalMs
        ) {
            return
        }
        state.lastCloudStartedAtMs = now
        state.cloudJob = scope.launch {
            runObstacleCloudCheck(sessionScope = scope, jobScope = this, ctx = ctx, config = config, state = state, frameBytes = frameBytes)
        }
    }

    private suspend fun runObstacleCloudCheck(
        sessionScope: CoroutineScope,
        jobScope: CoroutineScope,
        ctx: UniversalAppContext,
        config: ObstacleRunConfig,
        state: ObstacleRunState,
        frameBytes: ByteArray,
    ) {
        val result = VisionAiClient.analyzeImage(
            config = config.aiConfig,
            jpegBytes = frameBytes,
            systemPrompt = config.systemPrompt,
            userPrompt = config.userPrompt,
            maxTokens = 512,
            detail = "low",
            maxWidth = 384,
        )
        result.fold(
            onSuccess = { res ->
                handleObstacleCloudSuccess(
                    sessionScope = sessionScope,
                    jobScope = jobScope,
                    ctx = ctx,
                    config = config,
                    state = state,
                    answer = res.text.trim(),
                    latencyMs = res.latencyMs,
                    resolvedModel = res.resolvedModel,
                    frameBytes = frameBytes,
                )
            },
            onFailure = { err ->
                handleObstacleCloudFailure(jobScope, ctx, config, state, err)
            },
        )
    }

    private suspend fun handleObstacleCloudSuccess(
        sessionScope: CoroutineScope,
        jobScope: CoroutineScope,
        ctx: UniversalAppContext,
        config: ObstacleRunConfig,
        state: ObstacleRunState,
        answer: String,
        latencyMs: Long,
        resolvedModel: String,
        frameBytes: ByteArray,
    ) {
        state.consecutiveCloudErrors.set(0)
        val cloudNum = state.cloudCheckCount.incrementAndGet()
        state.cloudLatencyTotalMs.addAndGet(latencyMs)
        val parsed = ObstaclePolicy.parseCloudObstacleResponse(answer)
        ctx.log("Cloud VLM #$cloudNum ($latencyMs ms, $resolvedModel): $answer")

        val currentNow = System.currentTimeMillis()
        if (parsed.isSafe) {
            val curLocalCount = state.localCheckCount.get()
            val avgLocal = if (curLocalCount > 0) state.localLatencyTotalMs.get() / curLocalCount else 0L
            ctx.log("Cloud VLM safe (avgLocal=${avgLocal}ms, cloud=${latencyMs}ms)")
            if (parsed.isFork && parsed.forkBranches.isNotEmpty() && parsed.forkConfidence >= 0.6f) {
                maybeAnnounceFork(jobScope, ctx, config, state, parsed.forkBranches, parsed.forkConfidence, "CLOUD")
            }
            val clearText = if (config.cantonese) "前方安全" else "Path clear"
            maybeAnnounceSafe(sessionScope, ctx, config, state, clearText, throttleDisplay = false)
            return
        }

        val displayMsg = parsed.message.ifBlank {
            if (config.cantonese) "正前有障礙物" else "Obstacle front"
        }
        val elapsedSinceLocal = currentNow - state.lastLocalAlertAtMsRef.get()
        val suppressDueToLocal = elapsedSinceLocal < 1_800L &&
            !state.lastLocalAlertGenericRef.get() &&
            state.lastLocalAlertDirRef.get() == parsed.direction
        val isRepeat = displayMsg.equals(state.lastCloudWarning, ignoreCase = true) &&
            (currentNow - state.lastCloudWarningAtMs) < 5_000L
        if (isRepeat) return
        if (suppressDueToLocal) {
            ctx.log("Cloud VLM suppressed (specific local alert ${elapsedSinceLocal}ms ago, dir=${parsed.direction}): $displayMsg")
            return
        }

        val cloudBoxLabel = when {
            parsed.isDropOff -> if (config.cantonese) "落差" else "Drop-off"
            else -> displayMsg.trim().take(18).ifBlank { if (config.cantonese) "障礙物" else "Obstacle" }
        }
        val cloudItem = DetectedItem(
            label = cloudBoxLabel,
            confidence = 0.90f,
            box = parsed.box,
        )

        if (quietObstacleEnabled(ctx.settings)) {
            if (ctx.client.capabilities.canDisplayText) {
                ctx.client.display(displayMsg, DisplayOptions())
            }
            state.lastCloudWarning = displayMsg
            state.lastCloudWarningAtMs = currentNow
            state.hadObstacleOrJustStartedRef.set(true)
            pinObstacleAlertBox(ctx, state, cloudItem, frameBytes)
            jobScope.launch {
                AndroidSpatialAudioPlayer.playDirectionalBeep(
                    pan = directionToPan(parsed.direction),
                    urgent = true,
                )
            }
            triggerObstacleHaptic(ctx, urgentDouble = parsed.isDropOff)
            ctx.log("Cloud VLM [QUIET] (dir=${parsed.direction}, drop=${parsed.isDropOff}): $displayMsg")
            return
        }
        val dispatched = dispatchSpeech(
            scope = jobScope,
            ctx = ctx,
            text = displayMsg,
            priority = SpeechPriority.URGENT,
            displayText = displayMsg,
            speechRate = 1.15f,
        )
        if (dispatched) {
            state.lastCloudWarning = displayMsg
            state.lastCloudWarningAtMs = currentNow
            state.hadObstacleOrJustStartedRef.set(true)
            pinObstacleAlertBox(ctx, state, cloudItem, frameBytes)
            triggerObstacleHaptic(ctx, urgentDouble = parsed.isDropOff)
        } else {
            ctx.log("Cloud VLM warning (speech skipped): $displayMsg")
        }
    }

    private fun handleObstacleCloudFailure(
        jobScope: CoroutineScope,
        ctx: UniversalAppContext,
        config: ObstacleRunConfig,
        state: ObstacleRunState,
        err: Throwable,
    ) {
        ctx.log("Cloud VLM error: ${err.message ?: err::class.simpleName}")
        val errCount = state.consecutiveCloudErrors.incrementAndGet()
        if (config.selectedDetectionModel == DetectionModel.VISION_AI &&
            config.useOfflineFallback &&
            errCount >= 2 &&
            state.runtimeFallbackToOffline.compareAndSet(false, true)
        ) {
            val fallbackMsg = if (config.cantonese) {
                "網絡中斷，已自動切換至離線障礙偵測。"
            } else {
                "Network lost, switched to offline obstacle mode."
            }
            ctx.log("Obstacle mode: switching to offline fallback after $errCount cloud errors")
            dispatchSpeech(
                scope = jobScope,
                ctx = ctx,
                text = fallbackMsg,
                priority = SpeechPriority.URGENT,
                displayText = fallbackMsg,
            )
        }
    }

    private data class LocalObstacleStepResult(
        val checked: Boolean = false,
        val latencyMs: Long = 0L,
        val urgent: Int = 0,
    )

    private fun pinObstacleAlertBox(
        ctx: UniversalAppContext,
        state: ObstacleRunState,
        item: DetectedItem,
        frameBytes: ByteArray,
        holdMs: Long = 2_500L,
    ) {
        val now = System.currentTimeMillis()
        state.pinnedAlertBoxRef.set((now + holdMs) to item)
        latestDetections.updateAndGet { (ts, current) ->
            val base = if (now - ts <= 1_000L) current else emptyList()
            now to mergeWithPinnedBox(base, state, now)
        }
        ctx.onCapturedImage?.invoke(
            CapturedImage(jpegBytes = frameBytes, sourceModel = ctx.environment.model)
        )
    }

    private fun mergeWithPinnedBox(
        liveItems: List<DetectedItem>,
        state: ObstacleRunState,
        now: Long,
    ): List<DetectedItem> {
        val pinned = state.pinnedAlertBoxRef.get() ?: return liveItems
        val (expiryMs, pinnedItem) = pinned
        if (now >= expiryMs) {
            state.pinnedAlertBoxRef.compareAndSet(pinned, null)
            return liveItems
        }
        val pinnedLabel = pinnedItem.label.trim().lowercase()
        val hasDuplicate = liveItems.any { live ->
            live.label.trim().lowercase() == pinnedLabel ||
                boxIoU(live.box, pinnedItem.box) >= 0.35f
        }
        return if (hasDuplicate) liveItems else liveItems + pinnedItem
    }

    private suspend fun runLocalObstacleStep(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        config: ObstacleRunConfig,
        state: ObstacleRunState,
        frameBytes: ByteArray,
        loopStart: Long,
        obstacleSensitivity: Float,
        fallbackOfflineActive: Boolean,
        useLocalNow: Boolean,
    ): LocalObstacleStepResult {
        if (!useLocalNow) {
            val now = System.currentTimeMillis()
            val merged = mergeWithPinnedBox(emptyList(), state, now)
            latestDetections.set(if (merged.isEmpty()) 0L to emptyList() else now to merged)
            ctx.onCapturedImage?.invoke(
                CapturedImage(jpegBytes = frameBytes, sourceModel = ctx.environment.model)
            )
            return LocalObstacleStepResult()
        }
        val localBackendModel = selectLocalBackendModel(
            fallbackOfflineActive = fallbackOfflineActive,
            selectedDetectionModel = config.selectedDetectionModel,
            perfMode = config.perfMode,
        )
        val localResult = ctx.client.detectorExtraction(
            frameBytes,
            config.obstacleOptions.copy(
                model = localBackendModel,
                languageHint = LanguageHelper.ocrLanguageHint(config.language),
            ),
        )
        localResult.onFailure { err ->
            val now = System.currentTimeMillis()
            val merged = mergeWithPinnedBox(emptyList(), state, now)
            latestDetections.set(if (merged.isEmpty()) 0L to emptyList() else now to merged)
            ctx.onCapturedImage?.invoke(
                CapturedImage(jpegBytes = frameBytes, sourceModel = ctx.environment.model)
            )
            ctx.log("Local detector error ($localBackendModel): ${err.message ?: err::class.simpleName}")
        }
        val det = localResult.getOrNull() ?: return LocalObstacleStepResult()
        val detLatencyMs = det.latencyMs ?: (System.currentTimeMillis() - loopStart)
        val engineTag = when (det.usedModel) {
            DetectionModel.YOLO_OPEN_VOCAB -> "OV70"
            DetectionModel.BALANCED_LITE2 -> "LITE2"
            DetectionModel.YOLO -> "YOLO"
            DetectionModel.FAST_LITE -> "LITE0"
            else -> "MLKit"
        }
        val freshDepth = state.latestDepthRef.get()
            ?.takeIf { (System.currentTimeMillis() - it.first) <= 2_000L }
            ?.second
        val nowDet = System.currentTimeMillis()
        val enrichedItems = stabilizeObstacleItems(det.items, freshDepth, frameBytes, nowDet, state)
        val filteredObstacles: List<FilteredObstacle> = enrichedItems.mapNotNull { item ->
            ObstaclePolicy.evaluateForObstacleAlert(item, obstacleSensitivity)
        }
        val filteredItems = filteredObstacles.map { it.item }
        latestDetections.set(nowDet to mergeWithPinnedBox(filteredItems, state, nowDet))
        ctx.onCapturedImage?.invoke(
            CapturedImage(jpegBytes = frameBytes, sourceModel = ctx.environment.model)
        )
        val approachAlertFired = maybeEmitApproachAlert(
            scope = scope,
            ctx = ctx,
            config = config,
            state = state,
            frameBytes = frameBytes,
            engineTag = engineTag,
            filteredObstacles = filteredObstacles,
            freshDepth = freshDepth,
            obstacleSensitivity = obstacleSensitivity,
        )
        val spatialOutcome = maybeEmitSpatialAlert(
            scope = scope,
            ctx = ctx,
            config = config,
            state = state,
            frameBytes = frameBytes,
            engineTag = engineTag,
            detLatencyMs = detLatencyMs,
            filteredObstacles = filteredObstacles,
            freshDepth = freshDepth,
            obstacleSensitivity = obstacleSensitivity,
            approachAlertFired = approachAlertFired,
            fallbackOfflineActive = fallbackOfflineActive,
        )
        maybeEmitSideBeacon(
            scope = scope,
            ctx = ctx,
            state = state,
            enrichedItems = enrichedItems,
            spokenItem = spatialOutcome.spokenItem,
        )
        return LocalObstacleStepResult(checked = true, latencyMs = detLatencyMs, urgent = spatialOutcome.urgentDelta)
    }

    private data class SpatialOutcome(
        val urgentDelta: Int = 0,
        val spokenItem: DetectedItem? = null,
    )

    private suspend fun maybeEmitApproachAlert(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        config: ObstacleRunConfig,
        state: ObstacleRunState,
        frameBytes: ByteArray,
        engineTag: String,
        filteredObstacles: List<FilteredObstacle>,
        freshDepth: DepthEstimate?,
        obstacleSensitivity: Float,
    ): Boolean {
        val filteredItems = filteredObstacles.map { it.item }
        val approachRisk: ApproachRisk? = state.approachTracker.update(
            filteredItems,
            System.currentTimeMillis(),
            obstacleSensitivity,
        )
        if (approachRisk == null || !approachRisk.isImminent) return false
        val nowApproach = System.currentTimeMillis()
        if (nowApproach - state.lastApproachAlertAtMsRef.get() < 2_800L) return false

        val matchedObstacle = filteredObstacles
            .filter { fo ->
                val sector = SpatialMath.toSpatialAlert(fo.item, sensitivity = obstacleSensitivity, depthEstimate = freshDepth)?.direction
                fo.item.label.equals(approachRisk.label, ignoreCase = true) && (sector == null || sector == approachRisk.direction)
            }
            .maxByOrNull { fo ->
                (fo.item.box.right - fo.item.box.left) * (fo.item.box.bottom - fo.item.box.top)
            }
            ?: filteredObstacles.firstOrNull { it.item.label.equals(approachRisk.label, ignoreCase = true) }
        val pinLabel = when {
            matchedObstacle?.isUncertain == true -> "obstacle"
            isGenericObstacleLabel(approachRisk.label) -> "obstacle"
            else -> matchedObstacle?.spokenLabel ?: approachRisk.label
        }
        val approachItem = (matchedObstacle?.item ?: DetectedItem(
            label = pinLabel,
            confidence = 0.85f,
            box = ObstaclePolicy.sectorAlertBox(approachRisk.direction, isDropOff = false),
            estimatedDistanceM = approachRisk.distanceM,
        )).copy(label = pinLabel)
        val isGeneric = matchedObstacle?.isUncertain == true || isGenericObstacleLabel(pinLabel)
        val dir = directionPhrase(approachRisk.direction, config.cantonese)
        val noun = localizedObstacleNoun(pinLabel, config.cantonese)
        val approachMsg = if (config.cantonese) {
            "${dir}有${noun}靠近"
        } else {
            "$noun approaching $dir"
        }
        if (quietObstacleEnabled(ctx.settings)) {
            if (ctx.client.capabilities.canDisplayText) {
                ctx.client.display(approachMsg, DisplayOptions())
            }
            state.lastApproachAlertAtMsRef.set(nowApproach)
            state.lastLocalAlertAtMsRef.set(nowApproach)
            state.lastLocalAlertDirRef.set(approachRisk.direction)
            state.lastLocalAlertGenericRef.set(isGeneric)
            state.hadObstacleOrJustStartedRef.set(true)
            pinObstacleAlertBox(ctx, state, approachItem, frameBytes)
            scope.launch {
                AndroidSpatialAudioPlayer.playDirectionalBeep(
                    pan = approachRisk.pan,
                    urgent = true,
                )
            }
            triggerObstacleHaptic(ctx, urgentDouble = true)
            ctx.log(
                "$engineTag approach alert [QUIET] (TTC=${"%.1f".format(approachRisk.ttcSeconds)}s, v=${"%.1f".format(approachRisk.closingSpeedMps)}m/s, dir=${approachRisk.direction}, pan=${"%.2f".format(approachRisk.pan)}, $pinLabel): $approachMsg"
            )
            return true
        }
        val dispatched = dispatchSpeech(
            scope = scope,
            ctx = ctx,
            text = approachMsg,
            priority = SpeechPriority.URGENT,
            displayText = approachMsg,
            speechRate = 1.25f,
        )
        if (!dispatched) return false
        state.lastApproachAlertAtMsRef.set(nowApproach)
        state.lastLocalAlertAtMsRef.set(nowApproach)
        state.lastLocalAlertDirRef.set(approachRisk.direction)
        state.lastLocalAlertGenericRef.set(isGeneric)
        state.hadObstacleOrJustStartedRef.set(true)
        pinObstacleAlertBox(ctx, state, approachItem, frameBytes)
        scope.launch {
            AndroidSpatialAudioPlayer.playDirectionalBeep(
                pan = approachRisk.pan,
                urgent = true,
            )
        }
        triggerObstacleHaptic(ctx, urgentDouble = true)
        ctx.log(
            "$engineTag approach alert (TTC=${"%.1f".format(approachRisk.ttcSeconds)}s, v=${"%.1f".format(approachRisk.closingSpeedMps)}m/s, dir=${approachRisk.direction}, pan=${"%.2f".format(approachRisk.pan)}, $pinLabel): $approachMsg"
        )
        return true
    }

    private suspend fun maybeEmitSpatialAlert(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        config: ObstacleRunConfig,
        state: ObstacleRunState,
        frameBytes: ByteArray,
        engineTag: String,
        detLatencyMs: Long,
        filteredObstacles: List<FilteredObstacle>,
        freshDepth: DepthEstimate?,
        obstacleSensitivity: Float,
        approachAlertFired: Boolean,
        fallbackOfflineActive: Boolean,
    ): SpatialOutcome {
        val allSpatial = filteredObstacles.mapNotNull { fo ->
            SpatialMath.toSpatialAlert(
                fo.item,
                sensitivity = obstacleSensitivity,
                depthEstimate = freshDepth,
            )?.let { alert -> fo to alert }
        }
        val topSpatial = allSpatial
            .filter { (_, alert) -> alert.isUrgent }
            .maxByOrNull { (fo, alert) ->
                val area = (fo.item.box.right - fo.item.box.left) * (fo.item.box.bottom - fo.item.box.top)
                val zoneWeight = if (alert.zone == HorizontalZone.CENTER) 2.0f else 1.0f
                val priorityWeight = obstaclePriorityWeight(fo.item.label)
                zoneWeight * priorityWeight * area
            }
        val stabilized = stabilizeSpatialAlert(
            topSpatial?.second,
            topSpatial?.first?.item?.trackingId,
        )
        if (!approachAlertFired && stabilized != null) {
            val message = formatSpatialWarning(stabilized, config.cantonese)
            val now = System.currentTimeMillis()
            val alertKey = "${stabilized.label.lowercase()}-${stabilized.direction.name}"
            val currDist = stabilized.distanceM
            val prevDist = state.lastLocalDistRef.get()
            val jumpedCloser = prevDist != null && currDist != null && (prevDist - currDist) >= 0.5f
            val sameAlert = alertKey == state.lastLocalKeyRef.get() && !jumpedCloser
            val cooldownMs = if (sameAlert) 2_500L else 1_100L
            if (now - state.lastLocalAlertAtMsRef.get() >= cooldownMs) {
                val topObstacle = topSpatial?.first
                val cxPct = topObstacle?.item?.let {
                    (((it.box.left + it.box.right) * 0.5f) * 100f).toInt()
                } ?: -1
                val distLog = currDist?.let { "%.1fm".format(it) } ?: "?"
                val isDropOff = stabilized.label.equals("drop_off", ignoreCase = true)
                val urgentHaptic = stabilized.distanceLevel == DistanceLevel.CLOSE || isDropOff
                val isGeneric = topObstacle?.isUncertain == true || isGenericObstacleLabel(stabilized.label)
                val pinnedItem = (topObstacle?.item ?: DetectedItem(
                    label = stabilized.label,
                    confidence = 0.85f,
                    box = ObstaclePolicy.sectorAlertBox(stabilized.direction, isDropOff),
                    estimatedDistanceM = currDist,
                )).copy(label = topObstacle?.spokenLabel ?: stabilized.label)
                if (quietObstacleEnabled(ctx.settings)) {
                    if (ctx.client.capabilities.canDisplayText) {
                        ctx.client.display(message, DisplayOptions())
                    }
                    state.lastLocalKeyRef.set(alertKey)
                    state.lastLocalDistRef.set(currDist)
                    state.lastLocalAlertAtMsRef.set(now)
                    state.lastLocalAlertDirRef.set(stabilized.direction)
                    state.lastLocalAlertGenericRef.set(isGeneric)
                    state.hadObstacleOrJustStartedRef.set(true)
                    pinObstacleAlertBox(ctx, state, pinnedItem, frameBytes)
                    scope.launch {
                        AndroidSpatialAudioPlayer.playDirectionalBeep(
                            pan = stabilized.pan,
                            urgent = urgentHaptic,
                        )
                    }
                    triggerObstacleHaptic(ctx, urgentDouble = urgentHaptic)
                    ctx.log(
                        "$engineTag obstacle [QUIET] ($detLatencyMs ms, dir=${stabilized.direction}, x=$cxPct%, dist=$distLog, level=${stabilized.distanceLevel}, pan=${"%.2f".format(stabilized.pan)}, ${stabilized.label}): $message"
                    )
                } else {
                    val dispatched = dispatchSpeech(
                        scope = scope,
                        ctx = ctx,
                        text = message,
                        priority = SpeechPriority.URGENT,
                        displayText = message,
                        speechRate = 1.15f,
                    )
                    if (dispatched) {
                        state.lastLocalKeyRef.set(alertKey)
                        state.lastLocalDistRef.set(currDist)
                        state.lastLocalAlertAtMsRef.set(now)
                        state.lastLocalAlertDirRef.set(stabilized.direction)
                        state.lastLocalAlertGenericRef.set(isGeneric)
                        state.hadObstacleOrJustStartedRef.set(true)
                        pinObstacleAlertBox(ctx, state, pinnedItem, frameBytes)
                        triggerObstacleHaptic(ctx, urgentDouble = urgentHaptic)
                        ctx.log(
                            "$engineTag obstacle ($detLatencyMs ms, dir=${stabilized.direction}, x=$cxPct%, dist=$distLog, level=${stabilized.distanceLevel}, pan=${"%.2f".format(stabilized.pan)}, ${stabilized.label}): $message"
                        )
                    }
                }
            }
            return SpatialOutcome(urgentDelta = 1, spokenItem = topSpatial?.first?.item)
        }
        if (!approachAlertFired && (config.isOfflineOnly || fallbackOfflineActive)) {
            val statusText = if (config.cantonese) "前方安全" else "Path clear"
            maybeAnnounceSafe(scope, ctx, config, state, statusText, throttleDisplay = true)
        }
        return SpatialOutcome(urgentDelta = 0, spokenItem = null)
    }

    private fun maybeEmitSideBeacon(
        scope: CoroutineScope,
        ctx: UniversalAppContext,
        state: ObstacleRunState,
        enrichedItems: List<DetectedItem>,
        spokenItem: DetectedItem?,
    ) {
        val topSide = enrichedItems
            .asSequence()
            .filter { item ->
                if (spokenItem != null && (item.box == spokenItem.box || (item.trackingId != null && item.trackingId == spokenItem.trackingId))) return@filter false
                if (ObstaclePolicy.classifyLabel(item.label) == ObstacleCategory.NON_BLOCKING) return@filter false
                val cx = (item.box.left + item.box.right) * 0.5f
                val w = (item.box.right - item.box.left).coerceAtLeast(0f)
                val h = (item.box.bottom - item.box.top).coerceAtLeast(0f)
                val area = w * h
                val isSide = cx < 0.35f || cx > 0.65f
                val isHighItem = item.box.bottom < 0.40f && area < 0.25f
                isSide && !isHighItem && (area >= 0.06f || h >= 0.28f)
            }
            .maxByOrNull { item ->
                (item.box.right - item.box.left).coerceAtLeast(0f) *
                    (item.box.bottom - item.box.top).coerceAtLeast(0f)
            }
        if (topSide != null) {
            val nowSide = System.currentTimeMillis()
            val cx = (topSide.box.left + topSide.box.right) * 0.5f
            val pan = (cx * 2f - 1f).coerceIn(-1f, 1f)
            val isLeft = cx < 0.5f
            val ref = if (isLeft) state.lastSideBeepLeftAtMsRef else state.lastSideBeepRightAtMsRef
            if (nowSide - ref.get() >= 1_800L) {
                ref.set(nowSide)
                scope.launch {
                    AndroidSpatialAudioPlayer.playDirectionalBeep(pan = pan, urgent = false)
                }
                ctx.log(
                    "Side beacon (${if (isLeft) "LEFT" else "RIGHT"}, pan=${"%.2f".format(pan)}, ${topSide.label})"
                )
            }
        }
    }

    private fun maybeLogDepthCalib(
        ctx: UniversalAppContext,
        state: ObstacleRunState,
        depth: DepthEstimate,
        nowMs: Long,
    ) {
        val last = state.lastCalibLogAtMsRef.get()
        if (nowMs - last < 5_000L) return
        if (!state.lastCalibLogAtMsRef.compareAndSet(last, nowMs)) return
        val pitchStr = depth.pitchDownDeg?.let { "%.1f°".format(it) } ?: "?"
        val centerStr = depth.centerDistanceM?.let { "%.2fm".format(it) } ?: "?"
        ctx.log("Depth calib: valid=${depth.calibrated}, pitch=$pitchStr, centre=$centerStr, wall=${depth.wallAhead}")
    }

    private fun applyCameraGeometrySettings(ctx: UniversalAppContext) {
        val settings = ctx.settings
        val heightCm = (settings[KEY_USER_HEIGHT_CM]?.toIntOrNull() ?: 170).coerceIn(100, 220)
        val rawPos = settings[KEY_CAMERA_POSITION]?.trim()?.lowercase()
        val position = when (rawPos) {
            "glasses" -> CameraPosition.GLASSES
            "phone_chest" -> CameraPosition.PHONE_CHEST
            else -> if (ctx.environment.model == GlassesModel.SIMULATOR) {
                CameraPosition.PHONE_CHEST
            } else {
                CameraPosition.GLASSES
            }
        }
        val pitchOffset = (settings[KEY_CAMERA_PITCH_OFFSET]?.toFloatOrNull() ?: 0f)
            .coerceIn(-30f, 30f)
        AndroidCameraGeometry.overrideGeometry = null
        AndroidCameraGeometry.motionSource = ctx.client.capabilities.motionSensorLocation
        AndroidCameraGeometry.userHeightCm = heightCm
        AndroidCameraGeometry.position = position
        AndroidCameraGeometry.pitchOffsetDeg = pitchOffset
    }

    private fun stabilizeObstacleItems(
        rawItems: List<DetectedItem>,
        freshDepth: DepthEstimate?,
        frameBytes: ByteArray,
        nowMs: Long,
        state: ObstacleRunState,
    ): List<DetectedItem> {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            android.graphics.BitmapFactory.decodeByteArray(frameBytes, 0, frameBytes.size, bounds)
        }
        val frameW = if (bounds.outWidth > 0) bounds.outWidth else 640
        val frameH = if (bounds.outHeight > 0) bounds.outHeight else 480
        val geometry = AndroidCameraGeometry.current(frameW, frameH)
        val measured = rawItems
            .filterNot { shouldSuppressFridgeFalsePositive(it) }
            .map { item ->
                item.copy(
                    estimatedDistanceM = SpatialMath.estimateDistanceMeters(item, freshDepth, geometry),
                )
            }
        return state.obstacleTracker.update(measured, nowMs)
    }

    private suspend fun cleanupObstacleRun(
        ctx: UniversalAppContext,
        config: ObstacleRunConfig,
        state: ObstacleRunState,
    ) {
        val depthJob = state.depthJob
        val cloudJob = state.cloudJob
        val session = state.session
        val finalState = state.finalState
        val detectorAcquired = state.detectorAcquired
        state.frameChannel.close()
        depthJob?.cancel()
        cloudJob?.cancel()
        cancelActiveSpeech()
        state.photoFallbackJob?.cancel()
        state.collectorJob?.cancel()
        withContext(NonCancellable) {
            session?.let {
                runCatching { it.stop() }
                    .onFailure { err -> ctx.log("Obstacle cleanup error (stream): ${err.message ?: err::class.simpleName}") }
            }
            // Wait for any in-flight native TFLite/depth or cloud job before closing interpreters
            // (prevents SIGSEGV from closing MiDaS/Lite/YOLO interpreters mid-inference).
            runCatching { withTimeoutOrNull(4_000L) { depthJob?.join() } }
            runCatching { withTimeoutOrNull(2_000L) { cloudJob?.join() } }
            runCatching { AndroidMotionMonitor.stop() }
                .onFailure { err -> ctx.log("Obstacle cleanup error (motion): ${err.message ?: err::class.simpleName}") }
            runCatching { state.approachTracker.clear() }
                .onFailure { err -> ctx.log("Obstacle cleanup error (tracker): ${err.message ?: err::class.simpleName}") }
            runCatching { state.obstacleTracker.reset() }
            runCatching { AndroidCameraGeometry.resetCalibrator() }
            if (detectorAcquired) {
                if (depthJob?.isActive == true) {
                    ctx.log("Obstacle cleanup: depthJob still active after timeout; deferring detector close")
                    depthJob.invokeOnCompletion {
                        releaseDetectorSession(requestClose = true) { err ->
                            ctx.log("Obstacle cleanup error (deferred detector close): ${err.message ?: err::class.simpleName}")
                        }
                    }
                } else {
                    releaseDetectorSession(requestClose = true) { err ->
                        ctx.log("Obstacle cleanup error (detector): ${err.message ?: err::class.simpleName}")
                    }
                }
            }
            state.pinnedAlertBoxRef.set(null)
            state.lastLocalAlertDirRef.set(null)
            state.lastLocalAlertGenericRef.set(false)
            latestDetections.set(0L to emptyList())
            synchronized(spatialTracks) { spatialTracks.clear() }
            obstacleStateMutex.withLock {
                if (obstacleJob === state.myJob) {
                    activeVideoSession = null
                    obstacleJob = null
                    obstacleState = finalState
                }
            }
            val localCheckCount = state.localCheckCount.get()
            val localLatencyTotalMs = state.localLatencyTotalMs.get()
            val localUrgentCount = state.localUrgentCount.get()
            val depthCheckCount = state.depthCheckCount.get()
            val depthLatencyTotalMs = state.depthLatencyTotalMs.get()
            val cloudCheckCount = state.cloudCheckCount.get()
            val cloudLatencyTotalMs = state.cloudLatencyTotalMs.get()
            val obstacleSensitivity = effectiveObstacleSensitivity(config.baseObstacleSensitivity)
            val elapsedMs = (System.currentTimeMillis() - state.modeStartMs).coerceAtLeast(1L)
            val elapsedSecTenths = (elapsedMs / 100L) / 10.0
            val localFpsTenths = ((localCheckCount * 10_000L) / elapsedMs) / 10.0
            val avgLocalMs = if (localCheckCount > 0) localLatencyTotalMs / localCheckCount else 0L
            val avgDepthMs = if (depthCheckCount > 0) depthLatencyTotalMs / depthCheckCount else 0L
            val avgCloudMs = if (cloudCheckCount > 0) cloudLatencyTotalMs / cloudCheckCount else 0L
            val sourceMode = if (session != null) "stream" else "photo-fallback"
            ctx.log(
                "Hybrid obstacle summary (${elapsedSecTenths}s, $sourceMode, perf=${config.perfMode}, sens=${formatSensitivity(obstacleSensitivity)}x): " +
                    "Local=$localCheckCount checks (~${localFpsTenths} FPS, avg ${avgLocalMs} ms, $localUrgentCount urgent), " +
                    "Depth=$depthCheckCount checks (avg ${avgDepthMs} ms), " +
                    "Cloud=$cloudCheckCount checks (avg ${avgCloudMs} ms)"
            )
        }
    }

    private fun stopObstacleModeCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "obstacle_stop"
        override val title: String = "Stop Obstacle Mode"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            val language = modelLanguage(ctx.settings)
            val cantonese = LanguageHelper.isCantoneseModelLanguage(language)
            val jobToStop: Job? = obstacleStateMutex.withLock {
                val job = obstacleJob
                if (obstacleState == ObstacleModeState.IDLE ||
                    obstacleState == ObstacleModeState.FAILED ||
                    obstacleState == ObstacleModeState.STOPPING ||
                    job == null
                ) {
                    null
                } else {
                    obstacleState = ObstacleModeState.STOPPING
                    job
                }
            }

            if (jobToStop == null) {
                val msg = if (cantonese) {
                    "障礙物偵測未開啟。"
                } else {
                    "Obstacle mode is not running."
                }
                announce(ctx, msg)
                return Result.success(Unit)
            }

            jobToStop.cancel()
            jobToStop.join()
            obstacleStateMutex.withLock {
                if (obstacleJob === jobToStop) {
                    activeVideoSession = null
                    obstacleJob = null
                    if (obstacleState == ObstacleModeState.STOPPING) {
                        obstacleState = ObstacleModeState.IDLE
                    }
                }
            }

            val stoppedMsg = if (cantonese) {
                "障礙物偵測已停止。"
            } else {
                "Obstacle mode stopped."
            }
            announce(ctx, stoppedMsg)
            return Result.success(Unit)
        }
    }

    private fun stabilizeSpatialAlert(
        alert: SpatialAlert?,
        trackingId: Int?,
        minFramesOverride: Int? = null,
    ): SpatialAlert? {
        val now = System.currentTimeMillis()
        return synchronized(spatialTracks) {
            val staleKeys = spatialTracks.filterValues { now - it.lastSeenAtMs > 3_500L }.keys
            staleKeys.forEach(spatialTracks::remove)
            if (alert == null) {
                null
            } else {
                val key = trackingId?.let { "track-$it" }
                    ?: "${alert.label.lowercase()}-${alert.direction.name}"
                val prev = spatialTracks[key]
                val consecutive = if (prev != null && now - prev.lastSeenAtMs <= 2_500L) {
                    prev.consecutiveFrames + 1
                } else {
                    1
                }
                val lastAlert = prev?.lastAlertAtMs ?: 0L
                val requiredFrames = minFramesOverride ?: if (alert.distanceLevel == DistanceLevel.CLOSE) 1 else 2
                val shouldAlert = consecutive >= requiredFrames && now - lastAlert >= 2_500L
                spatialTracks[key] = SpatialTrack(
                    consecutiveFrames = consecutive,
                    lastSeenAtMs = now,
                    lastAlertAtMs = if (shouldAlert) now else lastAlert,
                )
                if (shouldAlert) alert else null
            }
        }
    }

    private fun formatApproxDistance(distanceM: Float?, cantonese: Boolean): String? {
        if (distanceM == null || !distanceM.isFinite() || distanceM > 3.5f) return null
        return if (cantonese) {
            when {
                distanceM <= 0.85f -> "1米內"
                distanceM <= 1.25f -> "1米"
                distanceM <= 1.75f -> "1.5米"
                distanceM <= 2.4f -> "2米"
                else -> "3米"
            }
        } else {
            when {
                distanceM <= 0.85f -> "under 1 meter"
                distanceM <= 1.25f -> "1 meter"
                distanceM <= 1.75f -> "1.5 meters"
                distanceM <= 2.4f -> "2 meters"
                else -> "3 meters"
            }
        }
    }

    companion object {
        const val KEY_LANGUAGE = "blind_helper_language"
        const val KEY_UI_LANGUAGE = "blind_helper_ui_language"
        const val KEY_OCR_MODEL = "blind_helper_ocr_model"
        const val KEY_DETECTION_MODEL = "blind_helper_detection_model"
        const val KEY_PERF_MODE = "blind_helper_perf_mode"
        const val KEY_OBSTACLE_SENSITIVITY = "blind_helper_obstacle_sensitivity"
        const val KEY_ENLARGE_FILTER = "blind_helper_enlarge_filter"
        const val KEY_WAKE_WORD_ENABLED = "blind_helper_wake_word"
        const val KEY_SPEECH_RATE = "blind_helper_speech_rate"
        const val KEY_VOICE_GENDER = "blind_helper_voice_gender"
        const val KEY_VERBOSITY = "blind_helper_verbosity"
        const val KEY_EARCONS_ENABLED = "blind_helper_earcons"
        const val KEY_VOLUME_SHORTCUTS = "blind_helper_volume_shortcuts"
        const val KEY_OFFLINE_FALLBACK = "blind_helper_offline_fallback"
        const val KEY_POWER_SAVER = "blind_helper_power_saver"
        const val KEY_AUTO_CONNECT = "blind_helper_auto_connect"
        const val KEY_QUIET_OBSTACLE = "blind_helper_quiet_obstacle"
        const val KEY_DOC_FRAMING = "blind_helper_doc_framing"
        const val KEY_USER_HEIGHT_CM = "blind_helper_user_height_cm"
        const val KEY_CAMERA_POSITION = "blind_helper_camera_position"
        const val KEY_CAMERA_PITCH_OFFSET = "blind_helper_camera_pitch_offset"

        private val FOLLOW_UP_PREFIX_REGEX =
            Regex("^(?:follow[- ]?up|ask again|追問)[\\s:：,，.。]*", RegexOption.IGNORE_CASE)

        private fun directionPhrase(direction: DirectionSector, cantonese: Boolean): String = if (cantonese) {
            when (direction) {
                DirectionSector.LEFT -> "左邊"
                DirectionSector.FRONT_LEFT -> "左前"
                DirectionSector.FRONT -> "正前"
                DirectionSector.FRONT_RIGHT -> "右前"
                DirectionSector.RIGHT -> "右邊"
            }
        } else {
            when (direction) {
                DirectionSector.LEFT -> "left"
                DirectionSector.FRONT_LEFT -> "front left"
                DirectionSector.FRONT -> "front"
                DirectionSector.FRONT_RIGHT -> "front right"
                DirectionSector.RIGHT -> "right"
            }
        }

        private fun localizedObstacleNoun(label: String, cantonese: Boolean): String = if (cantonese) {
            when (label.lowercase()) {
                "plant", "potted plant" -> "盆栽"
                "person" -> "人"
                "bicycle", "bike" -> "單車"
                "motorcycle" -> "電單車"
                "car", "vehicle", "bus", "truck", "taxi", "van" -> "車"
                "chair" -> "椅"
                "stool" -> "凳"
                "couch" -> "梳化"
                "bed" -> "床"
                "bench" -> "長凳"
                "table", "dining table" -> "檯"
                "desk" -> "書檯"
                "bag", "backpack", "handbag" -> "袋"
                "luggage", "suitcase" -> "行李"
                "tv", "laptop" -> "電腦"
                "monitor", "computer monitor" -> "電腦螢幕"
                "dog" -> "狗"
                "cat" -> "貓"
                "umbrella" -> "雨遮"
                "refrigerator" -> "雪櫃"
                "fire hydrant" -> "消防栓"
                "stop sign" -> "停車牌"
                "traffic light" -> "交通燈"
                "wall" -> "牆"
                "wall_or_door" -> "牆或門"
                "close_surface", "obstacle" -> "障礙物"
                "door", "closed door" -> "門"
                "glass door" -> "玻璃門"
                "elevator" -> "升降機"
                "stairs" -> "樓梯"
                "escalator" -> "扶手電梯"
                "curb" -> "路緣"
                "railing" -> "欄杆"
                "pillar" -> "柱"
                "pole" -> "柱"
                "bollard" -> "防撞柱"
                "turnstile" -> "閘機"
                "gate" -> "大閘"
                "fence" -> "圍欄"
                "barrier" -> "路障"
                "traffic cone" -> "雪糕筒"
                "wet floor sign" -> "小心地滑牌"
                "shelf" -> "架"
                "cabinet" -> "櫃"
                "wardrobe" -> "衣櫃"
                "counter" -> "櫃檯"
                "trash can" -> "垃圾桶"
                "cart", "shopping cart", "luggage cart" -> "手推車"
                "wheelchair" -> "輪椅"
                "stroller" -> "BB車"
                "scooter" -> "滑板車"
                "ladder" -> "梯"
                "tree" -> "樹"
                "street lamp" -> "街燈柱"
                "mailbox" -> "郵筒"
                "traffic sign" -> "路牌"
                "vending machine" -> "自動販賣機"
                "box", "cardboard box", "crate" -> "紙箱"
                "bucket" -> "水桶"
                "puddle" -> "積水"
                "mirror" -> "鏡"
                "fan" -> "風扇"
                "fountain" -> "噴水池"
                "washing machine" -> "洗衣機"
                "printer" -> "打印機"
                "piano" -> "鋼琴"
                "treadmill" -> "跑步機"
                "tripod" -> "三腳架"
                "sink" -> "洗手盆"
                "toilet" -> "馬桶"
                else -> "障礙物"
            }
        } else {
            when (label.lowercase()) {
                "plant", "potted plant" -> "Plant"
                "person" -> "Person"
                "bicycle", "bike" -> "Bike"
                "motorcycle" -> "Motorcycle"
                "car", "vehicle", "taxi", "van" -> "Car"
                "bus" -> "Bus"
                "truck" -> "Truck"
                "chair" -> "Chair"
                "stool" -> "Stool"
                "couch" -> "Couch"
                "bed" -> "Bed"
                "bench" -> "Bench"
                "table", "dining table" -> "Table"
                "desk" -> "Desk"
                "backpack" -> "Backpack"
                "handbag" -> "Bag"
                "bag", "luggage", "suitcase" -> "Suitcase"
                "tv" -> "TV"
                "laptop" -> "Laptop"
                "monitor", "computer monitor" -> "Monitor"
                "dog" -> "Dog"
                "cat" -> "Cat"
                "umbrella" -> "Umbrella"
                "refrigerator" -> "Fridge"
                "fire hydrant" -> "Fire hydrant"
                "stop sign" -> "Stop sign"
                "traffic light" -> "Traffic light"
                "wall" -> "Wall"
                "wall_or_door" -> "Wall or door"
                "close_surface", "obstacle" -> "Obstacle"
                "door", "closed door" -> "Door"
                "glass door" -> "Glass door"
                "elevator" -> "Elevator"
                "stairs" -> "Stairs"
                "escalator" -> "Escalator"
                "curb" -> "Curb"
                "railing" -> "Railing"
                "pillar" -> "Pillar"
                "pole" -> "Pole"
                "bollard" -> "Bollard"
                "turnstile" -> "Turnstile"
                "gate" -> "Gate"
                "fence" -> "Fence"
                "barrier" -> "Barrier"
                "traffic cone" -> "Traffic cone"
                "wet floor sign" -> "Wet floor sign"
                "shelf" -> "Shelf"
                "cabinet" -> "Cabinet"
                "wardrobe" -> "Wardrobe"
                "counter" -> "Counter"
                "trash can" -> "Trash can"
                "cart", "shopping cart", "luggage cart" -> "Cart"
                "wheelchair" -> "Wheelchair"
                "stroller" -> "Stroller"
                "scooter" -> "Scooter"
                "ladder" -> "Ladder"
                "tree" -> "Tree"
                "street lamp" -> "Street lamp"
                "mailbox" -> "Mailbox"
                "traffic sign" -> "Traffic sign"
                "vending machine" -> "Vending machine"
                "box", "cardboard box", "crate" -> "Box"
                "bucket" -> "Bucket"
                "puddle" -> "Puddle"
                "mirror" -> "Mirror"
                "fan" -> "Fan"
                "fountain" -> "Fountain"
                "washing machine" -> "Washing machine"
                "printer" -> "Printer"
                "piano" -> "Piano"
                "treadmill" -> "Treadmill"
                "tripod" -> "Tripod"
                "sink" -> "Sink"
                "toilet" -> "Toilet"
                else -> label.replaceFirstChar { it.uppercase() }.ifBlank { "Obstacle" }
            }
        }

        private val NAVIGATION_PRIORITY_LABELS = setOf(
            "door", "closed door", "glass door", "stairs", "escalator",
            "curb", "drop_off", "pillar", "wall", "wall_or_door",
        )

        internal fun obstaclePriorityWeight(label: String): Float = when (label.trim().lowercase()) {
            in NAVIGATION_PRIORITY_LABELS -> 1.6f
            "refrigerator" -> 0.45f
            else -> 1.0f
        }

        internal fun shouldSuppressFridgeFalsePositive(item: DetectedItem): Boolean {
            if (!item.label.equals("refrigerator", ignoreCase = true)) return false
            val width = (item.box.right - item.box.left).coerceAtLeast(0f)
            val height = (item.box.bottom - item.box.top).coerceAtLeast(0f)
            return item.confidence < 0.62f && height >= 0.45f && height > width * 1.2f
        }

        private fun formatShortObstacleDistance(distanceM: Float?, cantonese: Boolean): String? {
            if (distanceM == null || !distanceM.isFinite() || distanceM > 3.25f) return null
            return if (cantonese) {
                when {
                    distanceM <= 0.85f -> "1米內"
                    distanceM <= 1.25f -> "1米"
                    distanceM <= 1.75f -> "1.5米"
                    distanceM <= 2.25f -> "2米"
                    distanceM <= 2.75f -> "2.5米"
                    else -> "3米"
                }
            } else {
                when {
                    distanceM <= 0.85f -> "under 1m"
                    distanceM <= 1.25f -> "1m"
                    distanceM <= 1.75f -> "1.5m"
                    distanceM <= 2.25f -> "2m"
                    distanceM <= 2.75f -> "2.5m"
                    else -> "3m"
                }
            }
        }

        internal fun formatSpatialWarning(alert: SpatialAlert, cantonese: Boolean): String {
            if (alert.label.equals("drop_off", ignoreCase = true)) {
                return if (cantonese) "正前有落差" else "Drop-off ahead"
            }
            val distM = alert.distanceM?.takeIf { it.isFinite() }
            val showDistance = alert.distanceLevel == DistanceLevel.CLOSE || (distM != null && distM <= 1.5f)
            val shortDist = if (showDistance) formatShortObstacleDistance(distM, cantonese) else null
            val dir = directionPhrase(alert.direction, cantonese)
            val noun = localizedObstacleNoun(alert.label, cantonese)
            return if (cantonese) {
                if (shortDist != null) "${dir}有${noun}，${shortDist}" else "${dir}有${noun}"
            } else {
                if (shortDist != null) "$noun $dir, $shortDist" else "$noun $dir"
            }
        }

        internal fun isGenericObstacleLabel(label: String): Boolean {
            val lower = label.trim().lowercase()
            return lower == "obstacle" || lower == "close_surface" || lower == "object"
        }

        private fun directionToPan(direction: DirectionSector): Float = when (direction) {
            DirectionSector.LEFT -> -0.8f
            DirectionSector.FRONT_LEFT -> -0.4f
            DirectionSector.FRONT -> 0f
            DirectionSector.FRONT_RIGHT -> 0.4f
            DirectionSector.RIGHT -> 0.8f
        }

        private fun boxIoU(a: BoundingBoxNorm, b: BoundingBoxNorm): Float {
            val interLeft = maxOf(a.left, b.left)
            val interTop = maxOf(a.top, b.top)
            val interRight = minOf(a.right, b.right)
            val interBottom = minOf(a.bottom, b.bottom)
            val interW = (interRight - interLeft).coerceAtLeast(0f)
            val interH = (interBottom - interTop).coerceAtLeast(0f)
            val interArea = interW * interH
            if (interArea <= 0f) return 0f
            val areaA = (a.right - a.left).coerceAtLeast(0f) * (a.bottom - a.top).coerceAtLeast(0f)
            val areaB = (b.right - b.left).coerceAtLeast(0f) * (b.bottom - b.top).coerceAtLeast(0f)
            val union = areaA + areaB - interArea
            return if (union > 0f) interArea / union else 0f
        }

        internal fun formatSensitivity(value: Float): String =
            "%.1f".format(Locale.US, value.coerceIn(0.5f, 2.0f))

        internal fun selectLocalBackendModel(
            fallbackOfflineActive: Boolean,
            selectedDetectionModel: DetectionModel,
            perfMode: String,
        ): DetectionModel = when {
            fallbackOfflineActive -> DetectionModel.BALANCED_LITE2
            selectedDetectionModel == DetectionModel.MLKIT -> DetectionModel.MLKIT
            selectedDetectionModel == DetectionModel.YOLO -> DetectionModel.YOLO
            perfMode == "fast_depth" -> DetectionModel.FAST_LITE
            perfMode == "high_accuracy" -> DetectionModel.YOLO_OPEN_VOCAB
            else -> DetectionModel.BALANCED_LITE2
        }

        internal fun extractFollowUpPrompt(targetObject: String?, rawQuestion: String): String {
            val candidate = targetObject?.trim()?.takeIf { it.isNotEmpty() }
                ?: rawQuestion.trim().replace(FOLLOW_UP_PREFIX_REGEX, "")
            return candidate.trim(' ', ':', '：', ',', '，', '.', '。', '?', '？')
        }
    }
}

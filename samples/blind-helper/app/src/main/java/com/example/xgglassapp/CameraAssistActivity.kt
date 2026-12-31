package com.example.xgglassapp

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.Bundle
import android.os.PowerManager
import android.util.Log
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.xgglassapp.logic.BlindHelperEntry
import com.example.xgglassapp.logic.LanguageHelper
import com.example.xgglassapp.logic.TestPhotoStore
import com.xgglass.appcontract.HostEnvironment
import com.xgglass.appcontract.HostKind
import com.xgglass.appcontract.UniversalAppContext
import com.xgglass.core.ConnectionState
import com.xgglass.core.DetectedItem
import com.xgglass.core.DisplayImageOptions
import com.xgglass.core.GlassesClient
import com.xgglass.core.GlassesModel
import com.xgglass.core.ImageScaleMode
import com.xgglass.core.VideoFrameRateTier
import com.xgglass.core.VideoStreamOptions
import com.xgglass.core.VideoStreamSession
import com.xgglass.core.WakeWordConfig
import com.xgglass.core.WakeWordListeningMode
import com.xgglass.core.WakeWordMatcher
import com.xgglass.core.android.AndroidHaptics
import com.xgglass.core.android.AndroidMotionMonitor
import com.xgglass.core.android.AndroidMultilingualTts
import com.xgglass.core.android.AndroidObjectDetector
import com.xgglass.core.android.AndroidSpeechRecognizer
import com.xgglass.core.android.AndroidWakeWordListener
import com.xgglass.device.sim.SimulatorGlassesClient
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-screen camera page.
 *
 * Shows the complete camera input edge-to-edge, with the AI response in a semi-transparent
 * panel at the top, quick actions and a circular microphone button at the bottom. Kept separate
 * from [MainActivity] so the original dashboard page remains unchanged and reachable.
 *
 * The page always listens for the "OK Glass" wake phrase (and the other default wake phrases)
 * and auto-starts a voice command when it hears one.
 */
class CameraAssistActivity : AppCompatActivity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val entry = BlindHelperEntry()
    private lateinit var settingsManager: SettingsManager
    private lateinit var ivFullPreview: ImageView
    private lateinit var ivFullPreviewOverlay: ImageView
    private lateinit var ivEnlargedResult: ImageView
    private lateinit var tvCameraStatus: TextView
    private lateinit var tvAiResponse: TextView
    private lateinit var tvCameraSafetyDisclaimer: TextView
    private lateinit var btnOpenSettings: ImageButton
    private lateinit var btnVoiceCommand: ImageButton
    private lateinit var btnQuickDescribe: View
    private lateinit var btnQuickFind: View
    private lateinit var btnQuickRead: View
    private lateinit var btnQuickEnlarge: View
    private lateinit var btnQuickObstacle: View
    private lateinit var tvQuickDescribe: TextView
    private lateinit var tvQuickFind: TextView
    private lateinit var tvQuickRead: TextView
    private lateinit var tvQuickEnlarge: TextView
    private lateinit var tvQuickObstacle: TextView
    private lateinit var ivQuickObstacle: ImageView
    private lateinit var tvWakeHint: TextView
    private lateinit var scaleDetector: ScaleGestureDetector
    private var hardwareLinearZoom: Float = 0f
    private var zoomJob: Job? = null

    private var client: SimulatorGlassesClient? = null
    private var connecting = false
    private var stateJob: Job? = null
    @Volatile
    private var previewSession: VideoStreamSession? = null
    @Volatile
    private var previewJob: Job? = null
    @Volatile
    private var activePreviewProfile: PreviewProfile? = null
    @Volatile
    private var lowPowerPreview = false
    private var batteryReceiverRegistered = false
    private var previewMonitorJob: Job? = null
    private var previewRenderJob: Job? = null
    private var voiceStateJob: Job? = null
    private var actionJob: Job? = null
    @Volatile
    private var actionInProgress = false
    @Volatile
    private var voiceActionPending = false
    private var voiceButtonShowingStop = false
    private var hasAiResponse = false
    private var activePreviewView: ImageView? = null
    private val previewFrames = Channel<ByteArray>(Channel.CONFLATED)
    private val lastPreviewUpdateAt = AtomicLong(0L)

    private data class PreviewProfile(
        val width: Int,
        val height: Int,
        val frameRateTier: VideoFrameRateTier,
    )

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val previous = lowPowerPreview
            lowPowerPreview = isLowPowerMode()
            if (lowPowerPreview != previous) {
                Log.i(LOG_TAG, "Preview power mode -> ${if (lowPowerPreview) "LOW POWER" else "NORMAL"}")
            }
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        val hasCamera = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        val hasAudio = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (hasCamera && hasAudio) {
            connectSimulator()
        } else {
            updateCameraStatus(UiStrings.cameraPageNotConnected(isZh()))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_camera_assist)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK

        AndroidMultilingualTts.init(applicationContext)
        AndroidSpeechRecognizer.init(applicationContext)
        AndroidObjectDetector.init(applicationContext)
        AndroidHaptics.init(applicationContext)
        AndroidMotionMonitor.init(applicationContext)
        AndroidWakeWordListener.init(applicationContext)
        TestPhotoStore.init(applicationContext)
        // This page always previews the live camera, so do not use a stale test photo.
        TestPhotoStore.clear()

        settingsManager = SettingsManager(this)
        ivFullPreview = findViewById(R.id.ivFullPreview)
        ivFullPreviewOverlay = findViewById(R.id.ivFullPreviewOverlay)
        ivEnlargedResult = findViewById(R.id.ivEnlargedResult)
        tvCameraStatus = findViewById(R.id.tvCameraStatus)
        tvAiResponse = findViewById(R.id.tvAiResponse)
        tvCameraSafetyDisclaimer = findViewById(R.id.tvCameraSafetyDisclaimer)
        btnOpenSettings = findViewById(R.id.btnOpenSettings)
        btnVoiceCommand = findViewById(R.id.btnVoiceCommand)
        btnQuickDescribe = findViewById(R.id.btnQuickDescribe)
        btnQuickFind = findViewById(R.id.btnQuickFind)
        btnQuickRead = findViewById(R.id.btnQuickRead)
        btnQuickEnlarge = findViewById(R.id.btnQuickEnlarge)
        btnQuickObstacle = findViewById(R.id.btnQuickObstacle)
        tvQuickDescribe = findViewById(R.id.tvQuickDescribe)
        tvQuickFind = findViewById(R.id.tvQuickFind)
        tvQuickRead = findViewById(R.id.tvQuickRead)
        tvQuickEnlarge = findViewById(R.id.tvQuickEnlarge)
        tvQuickObstacle = findViewById(R.id.tvQuickObstacle)
        ivQuickObstacle = findViewById(R.id.ivQuickObstacle)
        tvWakeHint = findViewById(R.id.tvWakeHint)
        scaleDetector = ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val delta = detector.scaleFactor - 1f
                    val next = (hardwareLinearZoom + delta * 0.85f).coerceIn(0f, 1f)
                    if (kotlin.math.abs(next - hardwareLinearZoom) > 0.001f) {
                        hardwareLinearZoom = next
                        applyHardwareZoom()
                    }
                    return true
                }
            },
        )

        applyUiLanguage()
        btnOpenSettings.setOnClickListener { openSettingsPage() }
        btnVoiceCommand.setOnClickListener { onVoiceButtonClicked() }
        btnQuickDescribe.setOnClickListener { runQuickCommand("describe_scene") }
        btnQuickFind.setOnClickListener { runQuickCommand("find_object") }
        btnQuickRead.setOnClickListener { runQuickCommand("read_text") }
        btnQuickEnlarge.setOnClickListener { runQuickCommand("enlarge_view") }
        btnQuickObstacle.setOnClickListener { runQuickCommand("obstacle_toggle") }
        ivEnlargedResult.setOnClickListener { hideEnlargedResult() }

        entry.onSettingUpdated = { key, value ->
            settingsManager.saveAllSettings(mapOf(key to value))
        }
        entry.contextProvider = { client?.let { buildAppContext(it) } }

        registerBatteryReceiver()
        requestPermissionsThenConnect()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        return super.dispatchTouchEvent(event)
    }

    private fun applyHardwareZoom() {
        val activeClient = client ?: return
        val target = hardwareLinearZoom
        zoomJob?.cancel()
        zoomJob = scope.launch {
            activeClient.setCameraZoom(target).onFailure { error ->
                Log.w(LOG_TAG, "Hardware zoom unavailable: ${error.message ?: error::class.simpleName}")
            }
        }
    }

    override fun onStart() {
        super.onStart()
        startPreviewRenderer()
        startPreviewMonitor()
        startVoiceStateMonitor()
        if (client == null && !connecting && hasRequiredPermissions()) {
            connectSimulator()
        }
        if (client != null) startOkGlassWakeWord()
    }

    override fun onResume() {
        super.onResume()
        if (::settingsManager.isInitialized) applyUiLanguage()
    }

    override fun onPause() {
        previewMonitorJob?.cancel()
        previewMonitorJob = null
        previewRenderJob?.cancel()
        previewRenderJob = null
        voiceStateJob?.cancel()
        voiceStateJob = null
        actionJob?.cancel()
        actionJob = null
        actionInProgress = false
        voiceActionPending = false
        voiceButtonShowingStop = false
        entry.stopWakeWord()
        entry.stopFindObject()
        val session = previewSession
        previewSession = null
        previewJob?.cancel()
        previewJob = null
        drainPreviewFrames()
        val shouldDisconnect = isFinishing
        val activeClient = if (shouldDisconnect) client else null
        if (shouldDisconnect) {
            client = null
            activePreviewProfile = null
        }
        if (session != null || activeClient != null) {
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
                runCatching { session?.stop() }
                if (activeClient != null) runCatching { activeClient.disconnect() }
            }
        }
        super.onPause()
    }

    override fun onDestroy() {
        unregisterBatteryReceiver()
        previewMonitorJob?.cancel()
        voiceStateJob?.cancel()
        actionJob?.cancel()
        zoomJob?.cancel()
        entry.stopWakeWord()
        entry.stopFindObject()
        val activeClient = client
        val activeSession = previewSession
        client = null
        previewSession = null
        previewJob?.cancel()
        previewRenderJob?.cancel()
        stateJob?.cancel()
        previewFrames.close()
        scope.cancel()
        if (!isChangingConfigurations) {
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
                runCatching { activeSession?.stop() }
                if (activeClient != null) runCatching { activeClient.disconnect() }
            }
        }
        super.onDestroy()
    }

    private fun isZh(): Boolean = settingsManager.getUiLanguage() == "zh"

    private fun applyUiLanguage() {
        val zh = isZh()
        btnOpenSettings.contentDescription = UiStrings.cameraPageSettingsDesc(zh)
        tvCameraSafetyDisclaimer.text = UiStrings.safetyDisclaimer(zh)
        tvCameraSafetyDisclaimer.contentDescription = UiStrings.safetyDisclaimer(zh)
        if (!hasAiResponse) {
            tvAiResponse.text = UiStrings.cameraPageAiPlaceholder(zh)
        }
        tvAiResponse.contentDescription = UiStrings.cameraPageAiResponseDesc(zh)
        ivFullPreview.contentDescription = UiStrings.cameraPagePreviewDesc(zh)
        ivFullPreviewOverlay.contentDescription = UiStrings.cameraPagePreviewDesc(zh)
        ivEnlargedResult.contentDescription = UiStrings.cameraEnlargedResultDesc(zh)
        btnVoiceCommand.contentDescription = UiStrings.cameraPageVoiceButtonDesc(zh)
        tvWakeHint.text = UiStrings.cameraOkGlassHint(zh)
        tvQuickDescribe.text = UiStrings.cameraQuickDescribe(zh)
        tvQuickFind.text = UiStrings.cameraQuickFind(zh)
        tvQuickRead.text = UiStrings.cameraQuickRead(zh)
        tvQuickEnlarge.text = UiStrings.cameraQuickEnlarge(zh)
        btnQuickDescribe.contentDescription = UiStrings.cameraQuickDescribeDesc(zh)
        btnQuickFind.contentDescription = UiStrings.cameraQuickFindDesc(zh)
        btnQuickRead.contentDescription = UiStrings.cameraQuickReadDesc(zh)
        btnQuickEnlarge.contentDescription = UiStrings.cameraQuickEnlargeDesc(zh)
        updateQuickObstacleLabel()
        updateVoiceButtonState(force = true)
    }

    private fun updateQuickObstacleLabel() {
        val zh = isZh()
        val active = entry.isObstacleModeActive()
        tvQuickObstacle.text = UiStrings.cameraQuickObstacle(active, zh)
        btnQuickObstacle.contentDescription = UiStrings.cameraQuickObstacleDesc(active, zh)
        if (::ivQuickObstacle.isInitialized) {
            ivQuickObstacle.setBackgroundResource(
                if (active) R.drawable.bg_quick_action_active else R.drawable.bg_quick_action
            )
        }
    }

    private fun hasRequiredPermissions(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun openSettingsPage() {
        try {
            startActivity(Intent(this, SettingsActivity::class.java))
        } catch (e: Exception) {
            Log.e(LOG_TAG, "Failed to open SettingsActivity", e)
        }
    }

    private fun registerBatteryReceiver() {
        if (batteryReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                batteryReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            batteryReceiverRegistered = true
            lowPowerPreview = isLowPowerMode()
        }.onFailure { e ->
            Log.w(LOG_TAG, "Battery receiver unavailable: ${e.message}")
            lowPowerPreview = false
        }
    }

    private fun unregisterBatteryReceiver() {
        if (!batteryReceiverRegistered) return
        batteryReceiverRegistered = false
        runCatching { unregisterReceiver(batteryReceiver) }
    }

    private fun isLowPowerMode(): Boolean {
        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (powerManager?.isPowerSaveMode == true) return true
        val battery = runCatching {
            registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return false
        val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        if (level < 0 || scale <= 0) return false
        val percent = level * 100 / scale
        return !charging && percent <= 20
    }

    private fun desiredPreviewProfile(): PreviewProfile = if (lowPowerPreview) {
        PreviewProfile(
            width = 640,
            height = 480,
            frameRateTier = VideoFrameRateTier.MEDIUM,
        )
    } else {
        PreviewProfile(
            width = 1024,
            height = 768,
            frameRateTier = VideoFrameRateTier.HIGH,
        )
    }

    private fun requestPermissionsThenConnect() {
        val required = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        val missing = required.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) connectSimulator() else permissionLauncher.launch(missing.toTypedArray())
    }

    private fun connectSimulator() {
        if (client != null || connecting) return
        connecting = true
        updateCameraStatus(UiStrings.cameraPageConnecting(isZh()))
        scope.launch {
            val simulator = SimulatorGlassesClient(
                activity = this@CameraAssistActivity,
                displaySink = { text ->
                    runOnUiThread {
                        hideEnlargedResult()
                        updateAiResponse(text)
                    }
                },
                imageDisplaySink = { bitmap, options ->
                    runOnUiThread { showEnlargedResult(bitmap, options) }
                },
                videoPath = BuildConfig.XG_SIM_VIDEO_PATH.takeIf { it.isNotBlank() },
            )
            client = simulator
            stateJob = launch {
                simulator.state.collect { state ->
                    if (state is ConnectionState.Error && client === simulator) {
                        updateCameraStatus(UiStrings.cameraPageNotConnected(isZh()))
                    }
                }
            }
            try {
                val result = simulator.connect()
                if (result.isSuccess && client === simulator) {
                    Log.i(LOG_TAG, "CameraAssist connected; starting full-screen preview")
                    startPreviewRenderer()
                    startPreviewStream()
                    startOkGlassWakeWord()
                } else {
                    if (client === simulator) client = null
                    stateJob?.cancel()
                    stateJob = null
                    runCatching { simulator.disconnect() }
                    updateCameraStatus(UiStrings.cameraPageNotConnected(isZh()))
                    updateAiResponse(UiStrings.cameraPageNotConnected(isZh()))
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e(LOG_TAG, "CameraAssist connect failed", e)
                if (client === simulator) client = null
                stateJob?.cancel()
                stateJob = null
                runCatching { simulator.disconnect() }
                updateCameraStatus(UiStrings.cameraPageNotConnected(isZh()))
                updateAiResponse(UiStrings.cameraPageNotConnected(isZh()))
            } finally {
                connecting = false
            }
        }
    }

    /**
     * Always-on "OK Glass" wake-word auto-start for this page (plus the standard EN/YUE wake
     * phrases). Paused while TTS or a command is active; [AndroidSpeechRecognizer] also pauses
     * it during the actual voice command so the two recognizers never fight over the mic.
     */
    private fun startOkGlassWakeWord() {
        if (client == null) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        if (AndroidWakeWordListener.isRunning()) return
        val language = settingsManager.getLanguage()
        val langTag = LanguageHelper.recognitionLanguage(language)
        AndroidWakeWordListener.start(
            scope = scope,
            config = WakeWordConfig(
                wakePhrases = OK_GLASS_WAKE_PHRASES,
                languageTag = langTag,
                restartDelayMs = 250L,
                mode = WakeWordListeningMode.IDLE_PASSIVE,
            ),
            isPaused = { entry.isSpeaking() || actionInProgress },
            onWake = { match ->
                Log.i(
                    LOG_TAG,
                    "Wake phrase matched: \"${match.wakePhrase}\" trailing=${match.trailingCommand ?: "-"}",
                )
                if (client != null) {
                    AndroidHaptics.trigger(com.xgglass.core.HapticPattern.SHORT_TAP)
                }
                val trailing = match.trailingCommand
                if (trailing.isNullOrBlank()) {
                    startVoiceCommand()
                } else {
                    runWakeTrailingCommand(trailing)
                }
            },
            onLog = { message -> Log.d(LOG_TAG, "Wake listener: $message") },
        )
    }

    private fun startPreviewMonitor() {
        if (previewMonitorJob?.isActive == true) return
        previewMonitorJob = scope.launch {
            while (isActive) {
                delay(700L)
                if (client == null || actionInProgress) continue
                if (entry.isObstacleModeActive() || entry.isFindObjectRunning()) continue
                if (previewSession == null && previewJob?.isActive != true) {
                    startPreviewStream()
                } else if (previewSession != null && activePreviewProfile != desiredPreviewProfile()) {
                    // Battery saver / low battery changed: switch preview profile (15 fps <-> 8 fps).
                    stopActivePreviewStream()
                    startPreviewStream()
                }
            }
        }
    }

    private suspend fun startPreviewStream() {
        val activeClient = client ?: return
        if (previewSession != null || previewJob?.isActive == true) return
        val profile = desiredPreviewProfile()
        val streamRes = activeClient.startVideoStream(
            VideoStreamOptions(
                preferredWidth = profile.width,
                preferredHeight = profile.height,
                frameRateTier = profile.frameRateTier,
            )
        )
        val session = streamRes.getOrNull()
        if (session == null) {
            Log.w(LOG_TAG, "Preview stream unavailable: ${streamRes.exceptionOrNull()?.message ?: "unknown"}")
            return
        }
        previewSession = session
        activePreviewProfile = profile
        previewJob = scope.launch(Dispatchers.Default) {
            try {
                session.frames.collect { frame ->
                    if (frame.endOfStream || frame.bytes.isEmpty()) return@collect
                    offerPreviewFrame(frame.bytes)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(LOG_TAG, "Preview collector error: ${e.message ?: e::class.simpleName}")
            } finally {
                if (previewSession === session) {
                    previewSession = null
                    previewJob = null
                    activePreviewProfile = null
                }
            }
        }
    }

    private suspend fun stopActivePreviewStream() {
        val session = previewSession
        previewSession = null
        activePreviewProfile = null
        previewJob?.cancel()
        previewJob = null
        if (session != null) runCatching { session.stop() }
    }

    /**
     * Single-consumer, conflated decode pipeline: when the camera is momentarily slow or the
     * decoder is busy, stale frames are dropped instead of piling up and causing stutter.
     */
    private fun startPreviewRenderer() {
        if (previewRenderJob?.isActive == true) return
        previewRenderJob = scope.launch(Dispatchers.Default) {
            try {
                for (bytes in previewFrames) {
                    if (isFinishing || isDestroyed) break
                    val obstacleActive = entry.isObstacleModeActive()
                    val (detTs, detItems) = entry.latestDetections.get()
                    val shouldDrawBoxes = obstacleActive &&
                        detItems.isNotEmpty() &&
                        (System.currentTimeMillis() - detTs) <= 2_600L
                    val bitmap = decodeSampledBitmap(
                        bytes,
                        maxDim = 1024,
                        mutable = shouldDrawBoxes,
                    ) ?: continue
                    if (isFinishing || isDestroyed) {
                        bitmap.recycle()
                        break
                    }
                    val displayBitmap = if (shouldDrawBoxes) {
                        drawDetectionBoxes(bitmap, detItems)
                    } else {
                        bitmap
                    }
                    withContext(Dispatchers.Main) { showPreviewFrame(displayBitmap) }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(LOG_TAG, "Preview renderer error: ${e.message ?: e::class.simpleName}")
            }
        }
    }

    private fun offerPreviewFrame(jpegBytes: ByteArray) {
        if (jpegBytes.isEmpty()) return
        val now = System.currentTimeMillis()
        val previous = lastPreviewUpdateAt.get()
        // Normal preview accepts ~15 fps frames; low-power preview accepts ~8 fps frames.
        val minIntervalMs = if (lowPowerPreview) 120L else 45L
        if (now - previous < minIntervalMs || !lastPreviewUpdateAt.compareAndSet(previous, now)) return
        previewFrames.trySend(jpegBytes)
    }

    private fun showPreviewFrame(bitmap: Bitmap) {
        if (isFinishing || isDestroyed) {
            bitmap.recycle()
            return
        }
        val incoming: ImageView
        val outgoing: ImageView?
        if (activePreviewView === ivFullPreview) {
            incoming = ivFullPreviewOverlay
            outgoing = ivFullPreview
        } else {
            incoming = ivFullPreview
            outgoing = ivFullPreviewOverlay
        }
        outgoing?.animate()?.cancel()
        incoming.animate().cancel()
        incoming.setImageBitmap(bitmap)
        incoming.alpha = 0f
        incoming.visibility = View.VISIBLE
        incoming.elevation = 2f
        if (outgoing != null) {
            outgoing.alpha = 1f
            outgoing.elevation = 0f
        }
        activePreviewView = incoming
        if (lowPowerPreview) {
            // Skip per-frame animation work in battery-saver mode.
            incoming.alpha = 1f
        } else {
            // Very short cross-fade: smooths frame edges without visible ghosting/double exposure.
            incoming.animate()
                .alpha(1f)
                .setDuration(55L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
        updateCameraStatus(null)
    }

    private fun drainPreviewFrames() {
        while (previewFrames.tryReceive().isSuccess) {
            // Drop queued frames from the paused preview.
        }
    }

    private fun decodeSampledBitmap(
        bytes: ByteArray,
        maxDim: Int,
        mutable: Boolean = false,
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
            sample *= 2
        }
        return BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inMutable = mutable
            },
        )
    }

    private fun drawDetectionBoxes(source: Bitmap, items: List<DetectedItem>): Bitmap {
        val mutable = if (source.isMutable) source else source.copy(Bitmap.Config.ARGB_8888, true)
        val w = mutable.width.toFloat()
        val h = mutable.height.toFloat()
        if (w <= 0f || h <= 0f) return mutable

        val canvas = Canvas(mutable)
        val strokeW = (minOf(w, h) * 0.008f).coerceIn(3f, 8f)
        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#00E676")
            strokeWidth = strokeW
        }
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(205, 27, 94, 32)
        }
        val textSizePx = (minOf(w, h) * 0.038f).coerceIn(14f, 28f)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = textSizePx
            typeface = Typeface.DEFAULT_BOLD
        }
        val padH = textSizePx * 0.35f
        val padV = textSizePx * 0.22f
        val fm = textPaint.fontMetrics
        val textH = fm.descent - fm.ascent

        for (item in items) {
            val left = (item.box.left * w).coerceIn(0f, w)
            val top = (item.box.top * h).coerceIn(0f, h)
            val right = (item.box.right * w).coerceIn(left, w)
            val bottom = (item.box.bottom * h).coerceIn(top, h)
            if (right - left < 2f || bottom - top < 2f) continue

            canvas.drawRect(left, top, right, bottom, boxPaint)

            val confPct = (item.confidence * 100f).toInt().coerceIn(0, 100)
            val distSuffix = item.estimatedDistanceM
                ?.takeIf { it.isFinite() && it in 0.2f..5.0f }
                ?.let { " · ${"%.1f".format(Locale.US, it)}m" }
                ?: ""
            val labelText = "${item.label} $confPct%$distSuffix"
            val pillW = textPaint.measureText(labelText) + padH * 2f
            val pillH = textH + padV * 2f
            val pillLeft = left.coerceIn(0f, (w - pillW).coerceAtLeast(0f))
            val pillTop = if (top >= pillH) top - pillH else top.coerceIn(0f, (h - pillH).coerceAtLeast(0f))
            val pillRect = RectF(
                pillLeft,
                pillTop,
                (pillLeft + pillW).coerceAtMost(w),
                (pillTop + pillH).coerceAtMost(h),
            )
            canvas.drawRoundRect(pillRect, 4f, 4f, pillPaint)
            canvas.drawText(labelText, pillRect.left + padH, pillRect.top + padV - fm.ascent, textPaint)
        }
        return mutable
    }

    private fun startVoiceCommand() {
        val activeClient = client
        if (activeClient == null) {
            connectSimulator()
            return
        }
        launchAction(activeClient, voiceBusy = true) { ctx ->
            entry.triggerVoiceAsk(ctx)
        }
    }

    private fun runWakeTrailingCommand(trailing: String) {
        val activeClient = client ?: return
        launchAction(activeClient, voiceBusy = false) { ctx ->
            entry.handleVoiceText(ctx, trailing)
        }
    }

    private fun runQuickCommand(commandId: String) {
        val activeClient = client
        if (activeClient == null) {
            connectSimulator()
            return
        }
        launchAction(activeClient, voiceBusy = false) { ctx ->
            val targetId = if (commandId == "obstacle_toggle") {
                if (entry.isObstacleModeActive()) "obstacle_stop" else "obstacle_start"
            } else {
                commandId
            }
            val command = entry.commands().firstOrNull { it.id == targetId }
            if (command == null) {
                Result.failure(IllegalStateException("Missing command: $targetId"))
            } else {
                command.run(ctx)
            }
        }
    }

    private fun launchAction(
        activeClient: GlassesClient,
        voiceBusy: Boolean,
        action: suspend (UniversalAppContext) -> Result<Unit>,
    ) {
        if (actionJob?.isActive == true) return
        actionJob = scope.launch {
            actionInProgress = true
            voiceActionPending = voiceBusy
            setControlsBusy(true, voiceBusy)
            try {
                val ctx = buildAppContext(activeClient)
                if (entry.isSpeaking()) entry.interruptSpeech(ctx)
                action(ctx)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e(LOG_TAG, "Action failed", e)
                updateAiResponse(UiStrings.cameraPageVoiceFailed(isZh()))
            } finally {
                actionInProgress = false
                voiceActionPending = false
                setControlsBusy(false, voiceBusy)
                updateQuickObstacleLabel()
                if (client === activeClient &&
                    !entry.isObstacleModeActive() &&
                    !entry.isFindObjectRunning() &&
                    previewSession == null
                ) {
                    startPreviewStream()
                }
            }
        }
    }

    private fun setControlsBusy(busy: Boolean, voiceBusy: Boolean) {
        val quickButtons = listOf(
            btnQuickDescribe,
            btnQuickFind,
            btnQuickRead,
            btnQuickEnlarge,
            btnQuickObstacle,
        )
        quickButtons.forEach { button ->
            button.isEnabled = !busy
            button.alpha = if (busy) 0.55f else 1f
        }
        updateVoiceButtonState(force = true)
    }

    private fun startVoiceStateMonitor() {
        if (voiceStateJob?.isActive == true) return
        voiceStateJob = scope.launch {
            while (isActive) {
                updateVoiceButtonState()
                delay(80L)
            }
        }
    }

    private fun onVoiceButtonClicked() {
        if (voiceButtonShowingStop) {
            stopAiResponse()
        } else {
            startVoiceCommand()
        }
    }

    private fun stopAiResponse() {
        val activeClient = client ?: return
        scope.launch {
            val ctx = buildAppContext(activeClient)
            actionJob?.cancel()
            actionJob = null
            actionInProgress = false
            voiceActionPending = false
            entry.interruptSpeech(ctx)
            setControlsBusy(false, voiceBusy = false)
            updateVoiceButtonState(force = true)
        }
    }

    /**
     * Switches the circular voice button between the microphone (idle/listening) and a red
     * stop button whenever the AI is processing or speaking a response.
     */
    private fun updateVoiceButtonState(force: Boolean = false) {
        if (!::btnVoiceCommand.isInitialized) return
        if (voiceActionPending && entry.isListeningForVoice()) {
            voiceActionPending = false
        }
        val listening = entry.isListeningForVoice() || voiceActionPending
        val showStop = !listening && (entry.isSpeaking() || actionInProgress)
        val zh = isZh()
        if (showStop != voiceButtonShowingStop || force) {
            voiceButtonShowingStop = showStop
            if (showStop) {
                btnVoiceCommand.setImageResource(R.drawable.ic_stop)
                btnVoiceCommand.setBackgroundResource(R.drawable.bg_stop_circle)
                btnVoiceCommand.contentDescription = UiStrings.cameraPageStopResponseDesc(zh)
            } else {
                btnVoiceCommand.setImageResource(R.drawable.ic_mic)
                btnVoiceCommand.setBackgroundResource(R.drawable.bg_voice_circle)
                btnVoiceCommand.contentDescription = UiStrings.cameraPageVoiceButtonDesc(zh)
            }
        }
        if (showStop) {
            btnVoiceCommand.isEnabled = true
            btnVoiceCommand.alpha = 1f
            btnVoiceCommand.contentDescription = UiStrings.cameraPageStopResponseDesc(zh)
        } else {
            val busy = actionInProgress || entry.isSpeaking()
            btnVoiceCommand.isEnabled = !busy
            btnVoiceCommand.alpha = if (busy) 0.55f else 1f
            btnVoiceCommand.contentDescription = if (busy && listening) {
                UiStrings.cameraPageVoiceBusy(zh)
            } else {
                UiStrings.cameraPageVoiceButtonDesc(zh)
            }
        }
    }

    private fun buildAppContext(activeClient: GlassesClient) = UniversalAppContext(
        environment = HostEnvironment(HostKind.PHONE, GlassesModel.SIMULATOR),
        client = activeClient,
        scope = scope,
        log = { message ->
            if (message.startsWith("AI output: ")) {
                updateAiResponse(message.removePrefix("AI output: "))
            }
        },
        onCapturedImage = { image ->
            // The live preview stream is already feeding the screen; avoid flashing a still frame.
            if (previewSession == null) offerPreviewFrame(image.jpegBytes)
        },
        settings = settingsManager.getAllSettings(),
    )

    private fun showEnlargedResult(bitmap: Bitmap, options: DisplayImageOptions) {
        if (isFinishing || isDestroyed) {
            bitmap.recycle()
            return
        }
        if (bitmap.isRecycled) return
        ivEnlargedResult.scaleType = when (options.scaleMode) {
            ImageScaleMode.FIT -> ImageView.ScaleType.FIT_CENTER
            ImageScaleMode.FILL -> ImageView.ScaleType.CENTER_CROP
            ImageScaleMode.CENTER -> ImageView.ScaleType.CENTER
        }
        ivEnlargedResult.setImageBitmap(bitmap)
        ivEnlargedResult.visibility = View.VISIBLE
        ivEnlargedResult.contentDescription = UiStrings.cameraEnlargedResultDesc(isZh())
    }

    private fun hideEnlargedResult() {
        ivEnlargedResult.setImageDrawable(null)
        ivEnlargedResult.visibility = View.GONE
    }

    private fun updateAiResponse(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        hasAiResponse = true
        runOnUiThread {
            if (!isFinishing && !isDestroyed) {
                tvAiResponse.text = trimmed
            }
        }
    }

    private fun updateCameraStatus(text: String?) {
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            if (text == null) {
                tvCameraStatus.visibility = View.GONE
            } else {
                tvCameraStatus.text = text
                tvCameraStatus.visibility = View.VISIBLE
            }
        }
    }

    private companion object {
        const val LOG_TAG = "CameraAssist"

        val OK_GLASS_WAKE_PHRASES: List<String> = listOf(
            "ok glass",
            "okay glass",
            "ok glasses",
            "okay glasses",
            "ok glass!",
        ) + WakeWordMatcher.DEFAULT_WAKE_PHRASES

    }
}

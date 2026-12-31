package com.example.xgglassapp

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.xgglassapp.logic.BlindHelperEntry
import com.example.xgglassapp.logic.ObstacleEvalRunner
import com.example.xgglassapp.logic.TestPhotoStore
import com.google.android.material.button.MaterialButton
import com.xgglass.appcontract.HostEnvironment
import com.xgglass.appcontract.HostKind
import com.xgglass.appcontract.UniversalAppContext
import com.xgglass.appcontract.UniversalCommand
import com.xgglass.core.ConnectionState
import com.xgglass.core.DetectedItem
import com.xgglass.core.DisplayImageOptions
import com.xgglass.core.GlassesClient
import com.xgglass.core.GlassesEvent
import com.xgglass.core.GlassesModel
import com.xgglass.core.HapticPattern
import com.xgglass.core.ImageScaleMode
import com.xgglass.core.android.AndroidHaptics
import com.xgglass.core.android.AndroidMotionMonitor
import com.xgglass.core.android.AndroidMultilingualTts
import com.xgglass.core.android.AndroidObjectDetector
import com.xgglass.core.android.AndroidSpeechRecognizer
import com.xgglass.core.android.AndroidWakeWordListener
import com.xgglass.device.sim.SimulatorGlassesClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private enum class StatusKey {
        IDLE,
        CONNECTING,
        CONNECTED,
        DISCONNECTED,
        FAILED,
        DISCONNECT_FAILED,
        PERMISSIONS_REQUIRED,
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val entry = BlindHelperEntry()
    private lateinit var tvAppTitle: TextView
    private lateinit var btnUiLang: Button
    private lateinit var tvStatus: TextView
    private lateinit var tvSafetyDisclaimer: TextView
    private lateinit var tvSystemStatusTitle: TextView
    private lateinit var tvDetHeader: TextView
    private lateinit var tvOcrHeader: TextView
    private lateinit var tvAiModelHeader: TextView
    private lateinit var tvPerfModeHeader: TextView
    private lateinit var spQuickDetectionModel: Spinner
    private lateinit var spQuickOcrModel: Spinner
    private lateinit var spQuickPerfMode: Spinner
    private lateinit var tvQuickActionsTitle: TextView
    private lateinit var tvLogTitle: TextView
    private lateinit var btnCopyLog: Button
    private lateinit var tvLog: TextView
    private lateinit var tvDisplayTitle: TextView
    private lateinit var tvDisplay: TextView
    private lateinit var tvDetBackend: TextView
    private lateinit var tvDetBackendHint: TextView
    private lateinit var tvOcrBackend: TextView
    private lateinit var tvOcrBackendHint: TextView
    private lateinit var tvAiModelBadge: TextView
    private lateinit var tvAiModelHint: TextView
    private lateinit var spDevice: Spinner
    private lateinit var llTestPhotoBanner: LinearLayout
    private lateinit var tvTestPhotoBanner: TextView
    private lateinit var btnUseLiveCamera: Button
    private lateinit var tvInputTitle: TextView
    private lateinit var ivPreview: ImageView
    private lateinit var ivDisplayImage: ImageView
    private lateinit var tvInputPlaceholder: TextView
    private lateinit var llCommands: LinearLayout
    private lateinit var tvToolsTitle: TextView
    private lateinit var btnOpenSettings: Button
    private lateinit var llUtilityCommands: LinearLayout
    private lateinit var btnConnect: Button
    private lateinit var btnDisconnect: Button
    private var client: SimulatorGlassesClient? = null
    private var stateJob: Job? = null
    private var eventsJob: Job? = null
    private var probeJob: Job? = null
    private var lastProbedKey: Triple<String, String, String>? = null
    private var lastAiOnline: Boolean? = null
    private var isCheckingAi: Boolean = false
    private var activeWakeWordLang: String? = null
    private var settingsManager: SettingsManager? = null
    private var hasAutoConnected = false
    private var volumeDownLongPressed = false
    private var currentStatusKey: StatusKey = StatusKey.IDLE
    private var isTestPhotoActive: Boolean = false
    private var hasPreviewImage: Boolean = false
    private var hasAiOutput: Boolean = false
    private val lastPreviewAtMs = AtomicLong(0L)
    private val previewGeneration = AtomicLong(0L)
    private val logRing = ArrayDeque<LogEntry>(80)
    private val expandedSections = mutableMapOf<String, Boolean>()
    private var isBindingQuickSpinners = false
    private var obstacleToggleButton: Button? = null

    private enum class LogLevel { INFO, SUCCESS, WARNING, ERROR, DEFAULT }

    private data class LogEntry(
        val time: String,
        val message: String,
        val level: LogLevel,
    )

    private data class QuickAction(
        val label: String,
        val description: String,
        val onClick: () -> Unit,
        val enabled: Boolean = true,
    )

    private data class CommandGroup(
        val key: String,
        val commandIds: List<String>,
    )

    private val commandGroups = listOf(
        CommandGroup(
            key = "navigation_safety",
            commandIds = listOf("find_object", "check_crosswalk"),
        ),
        CommandGroup(
            key = "daily_tools",
            commandIds = listOf("identify_item", "check_currency", "check_expiry"),
        ),
        CommandGroup(
            key = "voice_session",
            commandIds = listOf("speak_welcome", "toggle_wake_word", "retry_last", "repeat_last", "stop_audio"),
        ),
    )

    private fun isZh(): Boolean = settingsManager?.getUiLanguage() == "zh"

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val hasCamera = grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val hasAudio = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (hasCamera && hasAudio) {
            connectSimulator()
        } else {
            currentStatusKey = StatusKey.PERMISSIONS_REQUIRED
            renderStatusText()
        }
    }

    private val pickTestPhotoLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val gen = previewGeneration.incrementAndGet()
        scope.launch {
            val zh = isZh()
            try {
                val loaded: Pair<ByteArray, Bitmap?>? = withContext(Dispatchers.IO) {
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: return@withContext null
                    if (bytes.isEmpty()) return@withContext Pair(bytes, null)
                    val bitmap = decodeSampledBitmap(bytes, maxDim = 1080, mutable = false)
                        ?: return@withContext Pair(bytes, null)
                    if (previewGeneration.get() == gen) {
                        TestPhotoStore.setBytes(bytes)
                        entry.latestDetections.set(0L to emptyList())
                    }
                    Pair(bytes, bitmap)
                }
                if (isFinishing || isDestroyed) {
                    loaded?.second?.recycle()
                    return@launch
                }
                if (loaded == null) {
                    Toast.makeText(this@MainActivity, UiStrings.toastLoadImageFailed(zh), Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val (bytes, bitmap) = loaded
                if (bytes.isEmpty()) {
                    Toast.makeText(this@MainActivity, UiStrings.toastImageEmpty(zh), Toast.LENGTH_SHORT).show()
                    return@launch
                }
                if (bitmap == null) {
                    Toast.makeText(this@MainActivity, UiStrings.toastImageUnreadable(zh), Toast.LENGTH_SHORT).show()
                    return@launch
                }
                if (previewGeneration.get() == gen) {
                    showPreview(bitmap, isTestPhoto = true)
                    isTestPhotoActive = true
                    llTestPhotoBanner.visibility = View.VISIBLE
                    appendLog("Test photo loaded (${bytes.size / 1024} KB)")
                } else {
                    bitmap.recycle()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e("MainActivity", "Failed to load test photo", e)
                if (!isFinishing && !isDestroyed) {
                    Toast.makeText(this@MainActivity, UiStrings.toastLoadImageFailed(zh), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        AndroidMultilingualTts.init(applicationContext)
        AndroidSpeechRecognizer.init(applicationContext)
        AndroidObjectDetector.init(applicationContext)
        AndroidHaptics.init(applicationContext)
        AndroidMotionMonitor.init(applicationContext)
        AndroidWakeWordListener.init(applicationContext)
        TestPhotoStore.init(applicationContext)
        // Always start fresh in live camera mode on app launch.
        TestPhotoStore.clear()

        tvAppTitle = findViewById(R.id.tvAppTitle)
        btnUiLang = findViewById(R.id.btnUiLang)
        tvStatus = findViewById(R.id.tvStatus)
        tvSafetyDisclaimer = findViewById(R.id.tvSafetyDisclaimer)
        tvSystemStatusTitle = findViewById(R.id.tvSystemStatusTitle)
        tvDetHeader = findViewById(R.id.tvDetHeader)
        tvOcrHeader = findViewById(R.id.tvOcrHeader)
        tvAiModelHeader = findViewById(R.id.tvAiModelHeader)
        tvPerfModeHeader = findViewById(R.id.tvPerfModeHeader)
        spQuickDetectionModel = findViewById(R.id.spQuickDetectionModel)
        spQuickOcrModel = findViewById(R.id.spQuickOcrModel)
        spQuickPerfMode = findViewById(R.id.spQuickPerfMode)
        tvQuickActionsTitle = findViewById(R.id.tvQuickActionsTitle)
        tvLogTitle = findViewById(R.id.tvLogTitle)
        btnCopyLog = findViewById(R.id.btnCopyLog)
        tvLog = findViewById(R.id.tvLog)
        tvDisplayTitle = findViewById(R.id.tvDisplayTitle)
        tvDisplay = findViewById(R.id.tvDisplay)
        tvDetBackend = findViewById(R.id.tvDetBackend)
        tvDetBackendHint = findViewById(R.id.tvDetBackendHint)
        tvOcrBackend = findViewById(R.id.tvOcrBackend)
        tvOcrBackendHint = findViewById(R.id.tvOcrBackendHint)
        tvAiModelBadge = findViewById(R.id.tvAiModelBadge)
        tvAiModelHint = findViewById(R.id.tvAiModelHint)
        spDevice = findViewById(R.id.spDevice)
        llTestPhotoBanner = findViewById(R.id.llTestPhotoBanner)
        tvTestPhotoBanner = findViewById(R.id.tvTestPhotoBanner)
        btnUseLiveCamera = findViewById(R.id.btnUseLiveCamera)
        tvInputTitle = findViewById(R.id.tvInputTitle)
        ivPreview = findViewById(R.id.ivPreview)
        ivDisplayImage = findViewById(R.id.ivDisplayImage)
        tvInputPlaceholder = findViewById(R.id.tvInputPlaceholder)
        llCommands = findViewById(R.id.llCommands)
        tvToolsTitle = findViewById(R.id.tvToolsTitle)
        btnOpenSettings = findViewById(R.id.btnOpenSettings)
        llUtilityCommands = findViewById(R.id.llUtilityCommands)
        btnConnect = findViewById(R.id.btnConnect)
        btnDisconnect = findViewById(R.id.btnDisconnect)
        findViewById<LinearLayout>(R.id.llRokidConfig).visibility = View.GONE

        // Initialize settings manager - this is the single source of truth for all settings
        settingsManager = SettingsManager(this)

        btnUiLang.setOnClickListener {
            val next = if (isZh()) "en" else "zh"
            settingsManager?.setUiLanguage(next)
            applyUiLanguage(probeAi = false)
        }

        btnUseLiveCamera.setOnClickListener {
            clearTestPhotoAndShowLiveCamera()
        }

        btnCopyLog.setOnClickListener {
            copyLogToClipboard()
        }

        btnOpenSettings.setOnClickListener {
            Log.d("MainActivity", "Settings button clicked")
            try {
                val intent = Intent(this, SettingsActivity::class.java)
                startActivity(intent)
                Log.d("MainActivity", "Started SettingsActivity successfully")
            } catch (e: Exception) {
                Log.e("MainActivity", "Failed to start SettingsActivity", e)
                Toast.makeText(this, UiStrings.toastUnableOpenSettings(isZh()), Toast.LENGTH_SHORT).show()
            }
        }

        entry.onSettingUpdated = { key, value ->
            settingsManager?.saveAllSettings(mapOf(key to value))
            val shouldProbe = key == "ai_api_base_url" || key == "ai_api_key" || key == "ai_api_model"
            runOnUiThread { renderStatusBadges(probeAi = shouldProbe) }
        }
        entry.onTestPhotoCleared = {
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    clearTestPhotoBannerUi(updatePlaceholder = false)
                }
            }
        }
        entry.contextProvider = { client?.let { buildAppContext(it) } }

        currentStatusKey = StatusKey.IDLE
        applyUiLanguage(probeAi = true)

        btnConnect.setOnClickListener { requestPermissionsThenConnect() }
        btnDisconnect.setOnClickListener { disconnectSimulator() }

        if (settingsManager?.getAutoConnectEnabled() == true && !hasAutoConnected && intent?.getBooleanExtra("eval_run", false) != true) {
            hasAutoConnected = true
            btnConnect.post {
                if (client == null && !isFinishing && !isDestroyed) {
                    requestPermissionsThenConnect()
                }
            }
        }
        maybeStartEvalFromIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        maybeStartEvalFromIntent(intent)
    }

    private fun maybeStartEvalFromIntent(launchIntent: Intent?) {
        if (launchIntent?.getBooleanExtra("eval_run", false) != true) return
        val modes = launchIntent.getStringExtra("eval_modes")
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        appendLog("Starting ObstacleEvalRunner (modes=${modes ?: "default"})...")
        scope.launch {
            ObstacleEvalRunner.run(applicationContext, modes = modes)
            if (!isFinishing && !isDestroyed) {
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                appendLog("ObstacleEvalRunner finished.")
            }
        }
    }

    override fun onResume() {
        super.onResume()
        entry.clearRuntimeSensitivityOverride()
        entry.clearRuntimeQuietOverride()
        val activeClient = client
        if (activeClient != null) {
            val enabled = settingsManager?.getWakeWordEnabled() == true
            val lang = settingsManager?.getLanguage()?.trim()?.lowercase() ?: "en"
            if (enabled && (!entry.isWakeWordRunning() || activeWakeWordLang != lang)) {
                if (entry.isWakeWordRunning()) {
                    entry.stopWakeWord()
                }
                activeWakeWordLang = lang
                entry.startWakeWord(buildAppContext(activeClient))
            } else if (!enabled && entry.isWakeWordRunning()) {
                entry.stopWakeWord()
                activeWakeWordLang = null
            }
        }
        // Re-apply UI language (may have changed in SettingsActivity), rebuild commands,
        // and re-render status badges so they always match the persisted settings.
        val apiUrl = settingsManager?.getApiUrl()?.trim() ?: ""
        val apiKey = settingsManager?.getApiKey()?.trim() ?: ""
        val model = settingsManager?.getModel()?.trim() ?: ""
        val currentKey = Triple(apiUrl, apiKey, model)
        val alreadyProbingSameKey = probeJob?.isActive == true && lastProbedKey == currentKey
        if (::llCommands.isInitialized) {
            applyUiLanguage(probeAi = !alreadyProbingSameKey)
        }
    }

    override fun onDestroy() {
        entry.stopWakeWord()
        activeWakeWordLang = null
        entry.stopFindObject()
        AndroidMotionMonitor.stop()
        val activeClient = client
        client = null
        eventsJob?.cancel()
        stateJob?.cancel()
        probeJob?.cancel()
        scope.cancel()
        if (activeClient != null && !isChangingConfigurations) {
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
                runCatching { activeClient.disconnect() }
            }
        }
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val activeClient = client
        if (activeClient != null && settingsManager?.getVolumeShortcutsEnabled() == true) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP,
                KeyEvent.KEYCODE_HEADSETHOOK,
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    if (event.repeatCount == 0) {
                        AndroidHaptics.trigger(HapticPattern.SHORT_TAP)
                        scope.launch {
                            try {
                                val ctx = buildAppContext(activeClient)
                                if (entry.isSpeaking()) {
                                    entry.interruptSpeech(ctx)
                                } else {
                                    entry.triggerVoiceAsk(ctx).onFailure { error ->
                                        appendLog("Voice ask failed: ${error.message ?: error.javaClass.simpleName}")
                                    }
                                }
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (e: Exception) {
                                appendLog("Hardware shortcut failed: ${e.message ?: e.javaClass.simpleName}")
                            }
                        }
                    }
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    if (event.repeatCount == 0) {
                        volumeDownLongPressed = false
                        event.startTracking()
                    }
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyLongPress(keyCode: Int, event: KeyEvent): Boolean {
        if (client != null && settingsManager?.getVolumeShortcutsEnabled() == true && keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            volumeDownLongPressed = true
            runGesture { entry.onLongPress(it) }
            return true
        }
        return super.onKeyLongPress(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val activeClient = client
        if (activeClient != null && settingsManager?.getVolumeShortcutsEnabled() == true) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP,
                KeyEvent.KEYCODE_HEADSETHOOK,
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> return true
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    if (!volumeDownLongPressed && !event.isCanceled) {
                        scope.launch {
                            try {
                                val ctx = buildAppContext(activeClient)
                                if (entry.isSpeaking()) {
                                    entry.interruptSpeech(ctx)
                                } else {
                                    entry.triggerDescribeScene(ctx).onFailure { error ->
                                        appendLog("Describe scene failed: ${error.message ?: error.javaClass.simpleName}")
                                    }
                                }
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (e: Exception) {
                                appendLog("Hardware shortcut failed: ${e.message ?: e.javaClass.simpleName}")
                            }
                        }
                    }
                    volumeDownLongPressed = false
                    return true
                }
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun requestPermissionsThenConnect() {
        val required = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        val missing = required.filter {
            ContextCompat.checkSelfPermission(this, it) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) connectSimulator() else permissionLauncher.launch(missing.toTypedArray())
    }

    private fun connectSimulator() {
        if (client != null) return
        btnConnect.isEnabled = false
        currentStatusKey = StatusKey.CONNECTING
        renderStatusText()
        scope.launch {
            val simulator = SimulatorGlassesClient(
                activity = this@MainActivity,
                displaySink = { text ->
                    runOnUiThread {
                        hasAiOutput = true
                        tvDisplay.text = text
                        ivDisplayImage.visibility = View.GONE
                    }
                },
                imageDisplaySink = { bitmap, options ->
                    runOnUiThread { showDisplayedImage(bitmap, options) }
                },
                videoPath = BuildConfig.XG_SIM_VIDEO_PATH.takeIf { it.isNotBlank() },
            )
            client = simulator
            stateJob = launch {
                simulator.state.collect { state ->
                    currentStatusKey = when (state) {
                        ConnectionState.Disconnected -> StatusKey.DISCONNECTED
                        ConnectionState.Connecting -> StatusKey.CONNECTING
                        ConnectionState.Connected -> StatusKey.CONNECTED
                        is ConnectionState.Error -> StatusKey.FAILED
                    }
                    renderStatusText()
                    btnDisconnect.visibility =
                        if (state is ConnectionState.Connected) View.VISIBLE else View.GONE
                }
            }
            eventsJob = launch {
                simulator.events.collect { event ->
                    when (event) {
                        is GlassesEvent.Log -> appendLog(event.message)
                        is GlassesEvent.Warning -> appendLog("Warning: ${event.message}")
                        is GlassesEvent.Tap -> runGesture { entry.onTap(it, event.count) }
                        GlassesEvent.LongPress -> runGesture { entry.onLongPress(it) }
                        is GlassesEvent.BatteryLevel -> appendLog("Battery: ${event.percent}%")
                    }
                }
            }
            try {
                val result = simulator.connect()
                if (result.isSuccess) {
                    currentStatusKey = StatusKey.CONNECTED
                    renderStatusText()
                    btnDisconnect.visibility = View.VISIBLE
                    clearTestPhotoAndShowLiveCamera()
                    renderCommands(connected = true)
                    if (settingsManager?.getWakeWordEnabled() == true) {
                        val lang = settingsManager?.getLanguage()?.trim()?.lowercase() ?: "en"
                        activeWakeWordLang = lang
                        entry.startWakeWord(buildAppContext(simulator))
                    }
                    launch {
                        entry.announceConnected(buildAppContext(simulator))
                    }
                } else {
                    appendLog("Simulator connection failed: ${result.exceptionOrNull()?.message ?: "unknown error"}")
                    eventsJob?.cancel()
                    stateJob?.cancel()
                    simulator.disconnect()
                    client = null
                    btnDisconnect.visibility = View.GONE
                    currentStatusKey = StatusKey.FAILED
                    renderStatusText()
                    updateInputPlaceholderText()
                    renderCommands(connected = false)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e("MainActivity", "Simulator connection failed", e)
                appendLog("Simulator connection failed: ${e.message ?: e.javaClass.simpleName}")
                eventsJob?.cancel()
                stateJob?.cancel()
                simulator.disconnect()
                client = null
                btnDisconnect.visibility = View.GONE
                currentStatusKey = StatusKey.FAILED
                renderStatusText()
                updateInputPlaceholderText()
                renderCommands(connected = false)
            } finally {
                btnConnect.isEnabled = true
            }
        }
    }

    private fun disconnectSimulator() {
        val activeClient = client ?: return
        btnDisconnect.isEnabled = false
        scope.launch {
            try {
                entry.stopWakeWord()
                activeWakeWordLang = null
                entry.stopFindObject()
                entry.stopObstacleMode(buildAppContext(activeClient))
                eventsJob?.cancel()
                stateJob?.cancel()
                activeClient.disconnect()
                client = null
                btnDisconnect.visibility = View.GONE
                currentStatusKey = StatusKey.IDLE
                renderStatusText()
                updateInputPlaceholderText()
                renderCommands(connected = false)
            } catch (e: Exception) {
                Log.e("MainActivity", "Failed to disconnect simulator", e)
                currentStatusKey = StatusKey.DISCONNECT_FAILED
                renderStatusText()
            } finally {
                btnDisconnect.isEnabled = true
            }
        }
    }

    private fun applyUiLanguage(probeAi: Boolean = false) {
        val zh = isZh()
        tvAppTitle.text = UiStrings.appTitle(zh)
        btnUiLang.text = UiStrings.uiLangToggleLabel(zh)
        btnUiLang.contentDescription = UiStrings.uiLangToggleContentDesc(zh)

        renderStatusText()
        tvSafetyDisclaimer.text = UiStrings.safetyDisclaimer(zh)
        tvSystemStatusTitle.text = UiStrings.systemStatusTitle(zh)
        tvDetHeader.text = UiStrings.objectDetectionHeader(zh)
        tvOcrHeader.text = UiStrings.ocrHeader(zh)
        tvAiModelHeader.text = UiStrings.aiModelHeader(zh)
        tvPerfModeHeader.text = UiStrings.perfModeSectionTitle(zh)
        setupQuickModelSpinners(zh)

        val deviceAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            arrayOf(UiStrings.deviceSimulatorLabel(zh)),
        )
        deviceAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spDevice.adapter = deviceAdapter
        spDevice.contentDescription = UiStrings.selectDeviceDesc(zh)

        btnConnect.text = UiStrings.connectButton(zh)
        btnConnect.contentDescription = UiStrings.connectButtonDesc(zh)
        btnDisconnect.text = UiStrings.disconnectButton(zh)
        btnDisconnect.contentDescription = UiStrings.disconnectButtonDesc(zh)

        tvTestPhotoBanner.text = UiStrings.testPhotoBannerText(zh)
        btnUseLiveCamera.text = UiStrings.useLiveCameraButton(zh)
        btnUseLiveCamera.contentDescription = UiStrings.useLiveCameraDesc(zh)
        llTestPhotoBanner.visibility = if (isTestPhotoActive) View.VISIBLE else View.GONE

        tvInputTitle.text = UiStrings.cameraInputTitle(zh)
        updateInputPlaceholderText()
        ivPreview.contentDescription = when {
            !hasPreviewImage -> UiStrings.previewEmptyDesc(zh)
            isTestPhotoActive -> UiStrings.previewTestPhotoDesc(zh)
            else -> UiStrings.previewLiveDesc(zh)
        }

        tvDisplayTitle.text = UiStrings.aiResponseTitle(zh)
        if (!hasAiOutput) {
            tvDisplay.text = UiStrings.aiResponsePlaceholder(zh)
        }
        ivDisplayImage.contentDescription = UiStrings.displayImageDesc(zh)

        tvQuickActionsTitle.text = UiStrings.quickActionsTitle(zh)
        tvToolsTitle.text = UiStrings.toolsAndSettingsTitle(zh)
        btnOpenSettings.text = UiStrings.settingsButton(zh)
        btnOpenSettings.contentDescription = UiStrings.settingsButtonDesc(zh)
        tvLogTitle.text = UiStrings.systemLogTitle(zh)
        btnCopyLog.text = UiStrings.copyLogButton(zh)
        btnCopyLog.contentDescription = UiStrings.copyLogButtonDesc(zh)
        renderLog()

        renderCommands(connected = client != null)
        renderStatusBadges(probeAi = probeAi)
    }

    private fun setupQuickModelSpinners(zh: Boolean) {
        val manager = settingsManager ?: return
        spQuickDetectionModel.contentDescription = UiStrings.detectionModelSpinnerDesc(zh)
        spQuickOcrModel.contentDescription = UiStrings.ocrModelSpinnerDesc(zh)
        spQuickPerfMode.contentDescription = UiStrings.perfModeSpinnerDesc(zh)

        setupQuickSpinner(
            spinner = spQuickDetectionModel,
            options = UiStrings.detectionModelOptions(zh),
            selectedRaw = manager.getDetectionModel(),
        ) { raw ->
            manager.setDetectionModel(raw)
            appendLog("Detection model set to $raw")
            renderStatusBadges(probeAi = false)
        }
        setupQuickSpinner(
            spinner = spQuickOcrModel,
            options = UiStrings.ocrModelOptions(zh),
            selectedRaw = manager.getOcrModel(),
        ) { raw ->
            manager.setOcrModel(raw)
            appendLog("OCR model set to $raw")
            renderStatusBadges(probeAi = false)
        }
        setupQuickSpinner(
            spinner = spQuickPerfMode,
            options = UiStrings.perfModeOptions(zh),
            selectedRaw = manager.getPerfMode(),
        ) { raw ->
            manager.setPerfMode(raw)
            appendLog("Performance mode set to $raw")
        }
    }

    private fun setupQuickSpinner(
        spinner: Spinner,
        options: List<Pair<String, String>>,
        selectedRaw: String,
        onSelected: (String) -> Unit,
    ) {
        isBindingQuickSpinners = true
        try {
            spinner.adapter = ArrayAdapter(
                this,
                android.R.layout.simple_spinner_item,
                options.map { it.first },
            ).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            val index = options.indexOfFirst { it.second == selectedRaw }.takeIf { it >= 0 } ?: 0
            spinner.setSelection(index, false)
        } finally {
            isBindingQuickSpinners = false
        }
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (isBindingQuickSpinners) return
                val raw = options.getOrNull(position)?.second ?: return
                if (raw == selectedRaw) return
                onSelected(raw)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    private fun renderStatusText() {
        val zh = isZh()
        tvStatus.text = when (currentStatusKey) {
            StatusKey.IDLE -> UiStrings.statusIdle(zh)
            StatusKey.CONNECTING -> UiStrings.statusConnecting(zh)
            StatusKey.CONNECTED -> UiStrings.statusConnected(zh)
            StatusKey.DISCONNECTED -> UiStrings.statusDisconnected(zh)
            StatusKey.FAILED -> UiStrings.statusFailed(zh)
            StatusKey.DISCONNECT_FAILED -> UiStrings.statusDisconnectFailed(zh)
            StatusKey.PERMISSIONS_REQUIRED -> UiStrings.statusPermissionsRequired(zh)
        }
        tvStatus.contentDescription = null
    }

    private fun updateInputPlaceholderText() {
        val zh = isZh()
        tvInputPlaceholder.text = if (client != null) {
            UiStrings.cameraPlaceholderConnected(zh)
        } else {
            UiStrings.cameraPlaceholderDisconnected(zh)
        }
    }

    private fun clearTestPhotoAndShowLiveCamera() {
        previewGeneration.incrementAndGet()
        scope.launch(Dispatchers.IO) { TestPhotoStore.clear() }
        entry.latestDetections.set(0L to emptyList())
        clearTestPhotoBannerUi(updatePlaceholder = true)
        appendLog("Switched to live camera")
    }

    private fun clearTestPhotoBannerUi(updatePlaceholder: Boolean) {
        val wasActive = isTestPhotoActive || llTestPhotoBanner.visibility == View.VISIBLE
        isTestPhotoActive = false
        llTestPhotoBanner.visibility = View.GONE
        if (updatePlaceholder) {
            hasPreviewImage = false
            ivPreview.setImageDrawable(null)
            ivPreview.contentDescription = UiStrings.previewEmptyDesc(isZh())
            updateInputPlaceholderText()
            tvInputPlaceholder.visibility = View.VISIBLE
            tvInputPlaceholder.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        } else if (wasActive) {
            appendLog("Switched to live camera")
        }
    }

    private fun renderCommands(connected: Boolean) {
        val zh = isZh()
        obstacleToggleButton = null
        llCommands.removeAllViews()
        llUtilityCommands.removeAllViews()

        renderUtilityCommands(zh, connected)

        if (!connected) {
            llCommands.addView(TextView(this).apply {
                text = UiStrings.commandsDisconnectedHint(zh)
                textSize = 15f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
                setPadding(dp(4), dp(8), dp(4), dp(8))
            })
            return
        }

        val commands = entry.commands()
        val commandsById = commands.associateBy { it.id }
        val primaryIds = listOf(
            "describe_scene",
            "read_text",
            "enlarge_view",
            "ask_voice",
        )
        val primaryCommands = primaryIds.mapNotNull { commandsById[it] }
        addCommandGrid(llCommands, primaryCommands, zh = zh)

        val active = entry.isObstacleModeActive()
        val toggleAction = QuickAction(
            label = UiStrings.obstacleToggleLabel(active, zh),
            description = UiStrings.obstacleToggleDesc(active, zh),
            onClick = { toggleObstacleMode() },
        )
        obstacleToggleButton = addFullWidthAction(llCommands, toggleAction)

        val assigned = (primaryIds + listOf("obstacle_start", "obstacle_stop")).toMutableSet()
        commandGroups.forEach { group ->
            val groupCommands = group.commandIds.mapNotNull { id ->
                commandsById[id]?.also { assigned.add(id) }
            }
            if (groupCommands.isNotEmpty()) {
                addCollapsibleCommandGroup(group.key, groupCommands, zh)
            }
        }
        val remaining = commands.filterNot { it.id in assigned }
        if (remaining.isNotEmpty()) {
            addCollapsibleCommandGroup("other", remaining, zh)
        }
    }

    private fun toggleObstacleMode() {
        val commandId = if (entry.isObstacleModeActive()) "obstacle_stop" else "obstacle_start"
        val command = entry.commands().firstOrNull { it.id == commandId } ?: return
        runCommand(command)
    }

    private fun refreshObstacleToggleLabel() {
        val button = obstacleToggleButton ?: return
        val zh = isZh()
        val active = entry.isObstacleModeActive()
        button.text = UiStrings.obstacleToggleLabel(active, zh)
        button.contentDescription = UiStrings.obstacleToggleDesc(active, zh)
    }

    private fun renderUtilityCommands(zh: Boolean, connected: Boolean) {
        val simulator = client?.takeIf { connected }
        val actions = listOf(
            QuickAction(
                label = UiStrings.pickTestPhoto(zh),
                description = UiStrings.pickTestPhotoDesc(zh),
                onClick = { pickTestPhotoLauncher.launch("image/*") },
            ),
            QuickAction(
                label = UiStrings.clearTestPhoto(zh),
                description = UiStrings.clearTestPhotoDesc(zh),
                onClick = { clearTestPhotoAndShowLiveCamera() },
            ),
            QuickAction(
                label = UiStrings.simulateTap(zh),
                description = UiStrings.simulateTapDesc(zh),
                onClick = { simulator?.simulateTap(1) },
                enabled = simulator != null,
            ),
            QuickAction(
                label = UiStrings.simulateLongPress(zh),
                description = UiStrings.simulateLongPressDesc(zh),
                onClick = { simulator?.simulateLongPress() },
                enabled = simulator != null,
            ),
        )
        llUtilityCommands.addView(TextView(this).apply {
            text = UiStrings.simulatorToolsTitle(zh)
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            setPadding(0, dp(8), 0, dp(2))
        })
        addActionGrid(llUtilityCommands, actions)
    }

    private fun addCollapsibleCommandGroup(key: String, commands: List<UniversalCommand>, zh: Boolean) {
        val title = UiStrings.commandGroupTitle(key, zh)
        val expanded = expandedSections[key] ?: false
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (expanded) View.VISIBLE else View.GONE
        }
        val header = createSectionHeader(title, commands.size, expanded, zh)
        header.setOnClickListener {
            val nowExpanded = body.visibility != View.VISIBLE
            body.visibility = if (nowExpanded) View.VISIBLE else View.GONE
            expandedSections[key] = nowExpanded
            updateSectionHeader(header, title, commands.size, nowExpanded, zh)
        }
        addCommandGrid(body, commands, zh = zh)
        llCommands.addView(header)
        llCommands.addView(body)
    }

    private fun addCommandGrid(
        container: LinearLayout,
        commands: List<UniversalCommand>,
        zh: Boolean,
    ) {
        val actions = commands.map { command ->
            val localizedTitle = UiStrings.commandTitle(command.id, command.title, zh)
            QuickAction(
                label = localizedTitle,
                description = UiStrings.commandButtonContentDesc(localizedTitle, zh),
                onClick = { runCommand(command) },
            )
        }
        addActionGrid(container, actions)
    }

    private fun createActionButton(action: QuickAction): MaterialButton {
        return MaterialButton(this).apply {
            text = action.label
            contentDescription = action.description
            isAllCaps = false
            textSize = 14f
            minHeight = dp(48)
            isEnabled = action.enabled
            setOnClickListener { action.onClick() }
        }
    }

    private fun addActionGrid(container: LinearLayout, actions: List<QuickAction>) {
        if (actions.isEmpty()) return
        actions.chunked(2).forEach { rowActions ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(6) }
            }
            rowActions.forEachIndexed { index, action ->
                val button = createActionButton(action)
                button.layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f,
                ).apply {
                    if (index == 0 && rowActions.size > 1) marginEnd = dp(6)
                }
                row.addView(button)
            }
            if (rowActions.size == 1) {
                row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            }
            container.addView(row)
        }
    }

    private fun addFullWidthAction(container: LinearLayout, action: QuickAction): Button {
        val button = createActionButton(action)
        button.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(6) }
        container.addView(button)
        return button
    }

    private fun createSectionHeader(title: String, count: Int, expanded: Boolean, zh: Boolean): Button {
        val header = Button(this).apply {
            isAllCaps = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            textSize = 14f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_section_header)
            minHeight = dp(48)
            setPadding(dp(12), 0, dp(12), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        }
        updateSectionHeader(header, title, count, expanded, zh)
        return header
    }

    private fun updateSectionHeader(
        header: Button,
        title: String,
        count: Int,
        expanded: Boolean,
        zh: Boolean,
    ) {
        val arrow = if (expanded) "▾" else "▸"
        header.text = "$arrow $title · $count"
        header.contentDescription = UiStrings.sectionHeaderContentDesc(title, count, expanded, zh)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /**
     * Paints the three status badges in the SYSTEM STATUS section.
     *
     * Each badge is resolved from the raw token persisted by [settingsManager], so the main
     * page always shows the same backend the obstacle monitor / OCR command actually use. The
     * AI-model badge additionally probes the configured API endpoint in the background.
     */
    private fun renderStatusBadges(probeAi: Boolean = true) {
        val settings = settingsManager
        val zh = isZh()
        try {
            // Object-detection backend, from the dedicated detection-model setting.
            renderDetectionBackend(tvDetBackend, tvDetBackendHint, settings?.getDetectionModel() ?: "", zh)
            tvDetBackend.contentDescription =
                "${UiStrings.detBackendDesc(tvDetBackend.text.toString(), zh)}. ${tvDetBackendHint.text}"

            // OCR backend, from the OCR-model setting.
            renderOcrBackend(tvOcrBackend, tvOcrBackendHint, settings?.getOcrModel() ?: "", zh)
            tvOcrBackend.contentDescription =
                "${UiStrings.ocrBackendDesc(tvOcrBackend.text.toString(), zh)}. ${tvOcrBackendHint.text}"

            // AI-model availability: probe /models on Dispatchers.IO with auth header, then paint
            // the badge on the main thread from the result.
            val apiUrl = settings?.getApiUrl()?.trim() ?: ""
            val apiKey = settings?.getApiKey()?.trim() ?: ""
            val model = settings?.getModel()?.trim() ?: ""
            val currentKey = Triple(apiUrl, apiKey, model)
            if (apiUrl.isBlank() || apiKey.isBlank()) {
                probeJob?.cancel()
                probeJob = null
                lastProbedKey = null
                lastAiOnline = null
                isCheckingAi = false
                renderAiAvailability(
                    tvAiModelBadge,
                    tvAiModelHint,
                    apiUrl,
                    hasApiKey = apiKey.isNotEmpty(),
                    online = false,
                    model = model,
                    zh = zh,
                )
                tvAiModelBadge.contentDescription = aiBadgeDescription(tvAiModelBadge.text.toString(), zh)
            } else if (probeAi || lastProbedKey != currentKey) {
                probeJob?.cancel()
                lastProbedKey = currentKey
                isCheckingAi = true
                tvAiModelBadge.text = UiStrings.checking(zh)
                tvAiModelBadge.contentDescription = aiBadgeDescription(UiStrings.checking(zh), zh)
                probeJob = scope.launch {
                    val online = probeAiOnline(apiUrl, apiKey)
                    lastAiOnline = online
                    isCheckingAi = false
                    val nowZh = isZh()
                    renderAiAvailability(
                        tvAiModelBadge,
                        tvAiModelHint,
                        apiUrl,
                        hasApiKey = true,
                        online = online,
                        model = model,
                        zh = nowZh,
                    )
                    tvAiModelBadge.contentDescription = aiBadgeDescription(tvAiModelBadge.text.toString(), nowZh)
                }
            } else if (isCheckingAi) {
                tvAiModelBadge.text = UiStrings.checking(zh)
                tvAiModelBadge.contentDescription = aiBadgeDescription(UiStrings.checking(zh), zh)
            } else {
                renderAiAvailability(
                    tvAiModelBadge,
                    tvAiModelHint,
                    apiUrl,
                    hasApiKey = true,
                    online = lastAiOnline == true,
                    model = model,
                    zh = zh,
                )
                tvAiModelBadge.contentDescription = aiBadgeDescription(tvAiModelBadge.text.toString(), zh)
            }
        } catch (e: Exception) {
            Log.e("MainActivity", "Error rendering status badges", e)
        }
    }

    private fun aiBadgeDescription(label: String, zh: Boolean): String {
        val hint = tvAiModelHint.text?.toString().orEmpty()
        val base = UiStrings.aiModelDesc(label, zh)
        return if (hint.isBlank()) base else "$base. $hint"
    }

    /**
     * Lightweight background probe of the configured AI API `/models` endpoint.
     *
     * Runs on [Dispatchers.IO] and includes the endpoint's auth header (`api-key` for Azure /
     * HKUST GenAI, `Authorization: Bearer` otherwise). Never logs the API key.
     */
    private suspend fun probeAiOnline(url: String, apiKey: String): Boolean = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext false
        val trimmed = url.trim().trimEnd('/')
        val probeUrl = if (trimmed.endsWith("/chat/completions")) {
            trimmed.removeSuffix("/chat/completions") + "/models"
        } else {
            "$trimmed/models"
        }
        try {
            val connection = URL(probeUrl).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "GET"
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                if (apiKey.isNotBlank()) {
                    if (probeUrl.contains("azure-api.net", ignoreCase = true)) {
                        connection.setRequestProperty("api-key", apiKey)
                    } else {
                        connection.setRequestProperty("Authorization", "Bearer $apiKey")
                    }
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    Log.w("MainActivity", "AI probe HTTP $code for $probeUrl")
                }
                code in 200..299
            } finally {
                connection.disconnect()
            }
        } catch (e: Exception) {
            Log.w("MainActivity", "AI probe failed: ${e::class.simpleName}: ${e.message}")
            false
        }
    }

    private fun runCommand(command: UniversalCommand) {
        scope.launch {
            val activeClient = client ?: return@launch
            try {
                command.run(buildAppContext(activeClient)).onFailure { error ->
                    appendLog("Command failed: ${error.message ?: error.javaClass.simpleName}")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e("MainActivity", "Command failed: ${command.id}", e)
                appendLog("Command failed: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                refreshObstacleToggleLabel()
            }
        }
    }

    private fun runGesture(action: suspend (UniversalAppContext) -> Result<Unit>) {
        scope.launch {
            val activeClient = client ?: return@launch
            try {
                action(buildAppContext(activeClient)).onFailure { error ->
                    appendLog("Gesture action failed: ${error.message ?: error.javaClass.simpleName}")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                appendLog("Gesture action failed: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                refreshObstacleToggleLabel()
            }
        }
    }

    /**
     * Build the [UniversalAppContext] handed to every command.
     *
     * Settings are read live from [settingsManager] (the single source of truth) rather than
     * from the cached [appliedSettings] snapshot, so that every command sees the AI API
     * configuration the user just saved in SettingsActivity.
     */
    private fun buildAppContext(activeClient: GlassesClient) = UniversalAppContext(
        environment = HostEnvironment(HostKind.PHONE, GlassesModel.SIMULATOR),
        client = activeClient,
        scope = scope,
        log = { message ->
            runOnUiThread {
                if (message.startsWith("AI output: ")) {
                    hasAiOutput = true
                    tvDisplay.text = message.removePrefix("AI output: ")
                }
                appendLog(message)
            }
        },
        onCapturedImage = { image ->
            val now = System.currentTimeMillis()
            val prev = lastPreviewAtMs.get()
            if (now - prev >= 66L && lastPreviewAtMs.compareAndSet(prev, now)) {
                val gen = previewGeneration.get()
                scope.launch {
                    val bitmap = withContext(Dispatchers.IO) {
                        val decoded = decodeSampledBitmap(image.jpegBytes, maxDim = 720, mutable = true)
                        val (detTs, detItems) = entry.latestDetections.get()
                        if (decoded != null && detItems.isNotEmpty() && (System.currentTimeMillis() - detTs) <= 2_600L) {
                            drawDetectionBoxes(decoded, detItems)
                        } else {
                            decoded
                        }
                    }
                    if (bitmap != null && !isFinishing && !isDestroyed) {
                        if (previewGeneration.get() == gen) {
                            showPreview(bitmap, isTestPhoto = false)
                        } else {
                            bitmap.recycle()
                        }
                    }
                }
            }
        },
        settings = settingsManager?.getAllSettings() ?: emptyMap(),
    )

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
            val pillRect = RectF(pillLeft, pillTop, (pillLeft + pillW).coerceAtMost(w), (pillTop + pillH).coerceAtMost(h))
            canvas.drawRoundRect(pillRect, 4f, 4f, pillPaint)
            canvas.drawText(labelText, pillRect.left + padH, pillRect.top + padV - fm.ascent, textPaint)
        }
        return mutable
    }

    private fun decodeSampledBitmap(
        bytes: ByteArray,
        maxDim: Int = 1080,
        mutable: Boolean = false,
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxDim && bounds.outHeight / (sample * 2) >= maxDim) {
            sample *= 2
        }
        while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > maxDim * 2) {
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

    private fun showPreview(bitmap: Bitmap, isTestPhoto: Boolean) {
        hasPreviewImage = true
        ivPreview.setImageBitmap(bitmap)
        ivPreview.contentDescription = if (isTestPhoto) {
            UiStrings.previewTestPhotoDesc(isZh())
        } else {
            UiStrings.previewLiveDesc(isZh())
        }
        tvInputPlaceholder.visibility = View.GONE
        tvInputPlaceholder.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun showDisplayedImage(bitmap: Bitmap, options: DisplayImageOptions) {
        ivDisplayImage.scaleType = when (options.scaleMode) {
            ImageScaleMode.FIT -> ImageView.ScaleType.FIT_CENTER
            ImageScaleMode.FILL -> ImageView.ScaleType.CENTER_CROP
            ImageScaleMode.CENTER -> ImageView.ScaleType.CENTER
        }
        ivDisplayImage.setImageBitmap(bitmap)
        ivDisplayImage.visibility = View.VISIBLE
    }

    private fun appendLog(message: String, level: LogLevel? = null) {
        Log.i("MainActivity", message)
        val timestamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val entry = LogEntry(
            time = timestamp,
            message = message,
            level = level ?: classifyLogLevel(message),
        )
        runOnUiThread {
            if (logRing.size >= 80) logRing.removeFirst()
            logRing.addLast(entry)
            renderLog()
        }
    }

    private fun classifyLogLevel(message: String): LogLevel {
        val lower = message.trim().lowercase(Locale.ROOT)
        if (lower.startsWith("ai output:")) return LogLevel.INFO
        return when {
            listOf(
                "failed", "error", "exception", "crash", "unable", "denied",
                "could not", "unreadable", "panic",
            ).any { lower.contains(it) } -> LogLevel.ERROR

            listOf(
                "warning", "warn", "retry", "timeout", "fallback", "offline",
                "suppressed", "skipped", "not running", "not connected",
                "permission", "no clear text", "no readable",
            ).any { lower.contains(it) } -> LogLevel.WARNING

            listOf(
                "connected", "ready", "success", "succeeded", "finished", "loaded",
                "started", "stopped", "switched", "path clear", "safe", "centered on",
            ).any { lower.contains(it) } -> LogLevel.SUCCESS

            listOf(
                "ai ", "cloud", "local", "depth", "detect", "ocr", "describe",
                "read_text", "enlarge", "find_object", "obstacle", "speech", "tts",
                "wake", "photo", "capture", "listening", "battery",
            ).any { lower.contains(it) } -> LogLevel.INFO

            else -> LogLevel.DEFAULT
        }
    }

    private fun renderLog() {
        if (logRing.isEmpty()) {
            tvLog.text = UiStrings.logsInitialPlaceholder(isZh())
            return
        }
        val builder = SpannableStringBuilder()
        val timestampColor = ContextCompat.getColor(this, R.color.log_timestamp)
        logRing.forEachIndexed { index, entry ->
            val timeStart = builder.length
            builder.append(entry.time)
            builder.setSpan(
                ForegroundColorSpan(timestampColor),
                timeStart,
                builder.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            builder.append("  ")
            val messageStart = builder.length
            builder.append(entry.message)
            val messageEnd = builder.length
            builder.setSpan(
                ForegroundColorSpan(logColor(entry.level)),
                messageStart,
                messageEnd,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            if (entry.level == LogLevel.ERROR || entry.level == LogLevel.WARNING) {
                builder.setSpan(
                    StyleSpan(Typeface.BOLD),
                    messageStart,
                    messageEnd,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
            if (index < logRing.lastIndex) builder.append("\n")
        }
        tvLog.text = builder
    }

    private fun logColor(level: LogLevel): Int = ContextCompat.getColor(
        this,
        when (level) {
            LogLevel.INFO -> R.color.log_info
            LogLevel.SUCCESS -> R.color.log_success
            LogLevel.WARNING -> R.color.log_warning
            LogLevel.ERROR -> R.color.log_error
            LogLevel.DEFAULT -> R.color.log_default
        },
    )

    private fun copyLogToClipboard() {
        val zh = isZh()
        if (logRing.isEmpty()) {
            Toast.makeText(this, UiStrings.toastNoLogsToCopy(zh), Toast.LENGTH_SHORT).show()
            return
        }
        val copyText = logRing.joinToString("\n") { "${it.time}  ${it.message}" }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard == null) {
            Toast.makeText(this, UiStrings.toastLogCopyFailed(zh), Toast.LENGTH_SHORT).show()
            return
        }
        clipboard.setPrimaryClip(ClipData.newPlainText("Blind Helper Log", copyText))
        Toast.makeText(this, UiStrings.toastLogCopied(zh), Toast.LENGTH_SHORT).show()
    }
}

package com.example.xgglassapp

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.util.Log
import android.view.KeyEvent
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.xgglass.appcontract.HostEnvironment
import com.xgglass.appcontract.HostKind
import com.xgglass.appcontract.UniversalAppContext
import com.xgglass.appcontract.UniversalAppEntry
import com.xgglass.appcontract.UserSettingField
import com.xgglass.appcontract.UserSettingInputType
import com.xgglass.appcontract.commandsWithDefaults
import com.xgglass.core.ConnectionState
import com.xgglass.core.DeviceManager
import com.xgglass.core.DeviceManagerState
import com.xgglass.core.ExternalActivityBridge
import com.xgglass.core.ExternalActivityResult
import com.xgglass.core.GlassesEvent
import com.xgglass.core.GlassesClient
import com.xgglass.core.GlassesModel
import com.xgglass.core.ImageScaleMode
import com.xgglass.core.android.SecureStore
import com.example.xgglassapp.logic.BlindHelperEntry
import com.example.xgglassapp.logic.MultilingualTts
import com.example.xgglassapp.logic.OnDeviceObstacleDetector
import com.example.xgglassapp.logic.TestPhotoStore
import com.example.xgglassapp.logic.VoiceRecognizer
import com.xgglass.device.rokid.RokidGlassesClient
import com.xgglass.device.sim.SimulatorGlassesClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

class MainActivity : AppCompatActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var tvStatus: TextView
    private lateinit var tvLog: TextView
    private lateinit var spDevice: Spinner
    private lateinit var btnConnect: Button
    private lateinit var btnDisconnect: Button
    private lateinit var ivPreview: ImageView
    private lateinit var tvInputPlaceholder: TextView
    private lateinit var tvDisplay: TextView
    private lateinit var ivDisplayImage: ImageView
    private lateinit var tvDisplayTitle: TextView
    private lateinit var etRayNeoIp: EditText
    private lateinit var llCommands: LinearLayout
    private lateinit var llUtilityCommands: LinearLayout
    private lateinit var llToolsPanel: LinearLayout
    private lateinit var btnToolsMenu: Button
    private lateinit var tvSettingsTitle: TextView
    private lateinit var llSettings: LinearLayout
    private lateinit var btnApplySettings: Button
    private lateinit var btnOpenSettings: Button

    // Rokid runtime credential UI
    private lateinit var llRokidConfig: LinearLayout
    private lateinit var btnPickSnLicense: Button
    private lateinit var tvSnLicenseFile: TextView
    private lateinit var etRokidSecret: EditText

    private val entry: UniversalAppEntry? by lazy { loadEntryOrNull() }

    /** Map of setting key → EditText widget, populated by [renderSettings]. */
    private val settingEdits = mutableMapOf<String, EditText>()

    /** Map of setting key → (Spinner, optionValues), populated by [renderSettings]. */
    private val settingSpinners = mutableMapOf<String, Pair<Spinner, List<String>>>()

    /** Current applied settings (key → value). */
    private var appliedSettings: Map<String, String> = emptyMap()

    private var client: GlassesClient? = null
    private var deviceManager: DeviceManager? = null
    private var connectJob: Job? = null
    private var stateJob: Job? = null
    private var eventsJob: Job? = null
    private var gestureJob: Job? = null
    private var pendingConnectModel: GlassesModel? = null
    private var externalActivityContinuation: kotlinx.coroutines.CancellableContinuation<ExternalActivityResult>? = null
    private val externalActivityMutex = Mutex()

    private val requestPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val allGranted = result.values.all { it }
        if (!allGranted) {
            appendLog("Permissions denied; cannot connect.")
            tvStatus.text = "Status: permissions denied"
            pendingConnectModel = null
            return@registerForActivityResult
        }
        val model = pendingConnectModel
        pendingConnectModel = null
        if (model != null) connect(model)
    }

    private val externalActivityLauncher = registerForActivityResult(StartActivityForResult()) { result ->
        externalActivityContinuation?.let { continuation ->
            if (continuation.isActive) {
                continuation.resume(
                    ExternalActivityResult(
                        resultCode = result.resultCode,
                        data = result.data,
                    )
                )
            }
        }
        externalActivityContinuation = null
    }

    /** Launcher for picking the Rokid SN license (.lc) file at runtime. */
    private val pickSnLicenseLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        try {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes == null || bytes.isEmpty()) {
                appendLog("Rokid: selected file is empty.")
                return@registerForActivityResult
            }
            // Persist the .lc bytes into internal storage so we survive app restarts.
            val lcFile = File(filesDir, ROKID_LC_FILENAME)
            lcFile.writeBytes(bytes)
            // Extract a display name for the UI.
            val displayName = queryFileName(uri) ?: "sn_license.lc"
            secureRokid.putString(PREF_ROKID_LC_DISPLAY_NAME, displayName)
            tvSnLicenseFile.text = displayName
            appendLog("Rokid: SN license loaded (${bytes.size} bytes).")
        } catch (e: Exception) {
            appendLog("Rokid: failed to read file – ${e.message}")
        }
    }

    /** Launcher for picking a simulator test photo (menu, sign, etc.). */
    private val pickTestPhotoLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        try {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes == null || bytes.isEmpty()) {
                appendLog("Test photo: selected file is empty.")
                return@registerForActivityResult
            }
            TestPhotoStore.setBytes(bytes)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            if (bmp != null) {
                ivPreview.setImageBitmap(bmp)
                tvInputPlaceholder.visibility = android.view.View.GONE
            }
            appendLog("Test photo loaded (${bytes.size / 1024} KB)")
        } catch (e: Exception) {
            appendLog("Test photo: failed to load – ${e.message}")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        MultilingualTts.init(applicationContext)
        VoiceRecognizer.init(applicationContext)
        TestPhotoStore.init(applicationContext)
        OnDeviceObstacleDetector.init(applicationContext)

        tvStatus = findViewById(R.id.tvStatus)
        tvLog = findViewById(R.id.tvLog)
        spDevice = findViewById(R.id.spDevice)
        btnConnect = findViewById(R.id.btnConnect)
        btnDisconnect = findViewById(R.id.btnDisconnect)
        ivPreview = findViewById(R.id.ivPreview)
        tvInputPlaceholder = findViewById(R.id.tvInputPlaceholder)
        tvDisplay = findViewById(R.id.tvDisplay)
        ivDisplayImage = findViewById(R.id.ivDisplayImage)
        tvDisplayTitle = findViewById(R.id.tvDisplayTitle)
        etRayNeoIp = findViewById(R.id.etRayNeoIp)
        llCommands = findViewById(R.id.llCommands)
        llUtilityCommands = findViewById(R.id.llUtilityCommands)
        llToolsPanel = findViewById(R.id.llToolsPanel)
        btnToolsMenu = findViewById(R.id.btnToolsMenu)
        tvSettingsTitle = findViewById(R.id.tvSettingsTitle)
        llSettings = findViewById(R.id.llSettings)
        btnApplySettings = findViewById(R.id.btnApplySettings)
        btnOpenSettings = findViewById(R.id.btnOpenSettings)

        // Rokid runtime credential UI
        llRokidConfig = findViewById(R.id.llRokidConfig)
        btnPickSnLicense = findViewById(R.id.btnPickSnLicense)
        tvSnLicenseFile = findViewById(R.id.tvSnLicenseFile)
        etRokidSecret = findViewById(R.id.etRokidSecret)

        // Restore previously-saved Rokid credentials into the UI.
        restoreRokidCredentialUI()

        btnPickSnLicense.setOnClickListener {
            pickSnLicenseLauncher.launch(arrayOf("*/*"))
        }

        val deviceItems = if (BuildConfig.XG_SIMULATOR) {
            listOf("SIMULATOR")
        } else {
            listOf(
                "ROKID",
                "SIMULATOR",
            )
        }
        spDevice.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            deviceItems,
        )

        spDevice.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: android.widget.AdapterView<*>?,
                view: android.view.View?,
                position: Int,
                id: Long
            ) {
                onDeviceSelectionChanged(spDevice.selectedItem?.toString() ?: "ROKID")
            }

            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        btnConnect.setOnClickListener {
            val selected = spDevice.selectedItem?.toString() ?: "ROKID"
            val model = when (selected) {
                "SIMULATOR" -> GlassesModel.SIMULATOR
                "META" -> GlassesModel.META
                "FRAME" -> GlassesModel.FRAME
                "RAYNEO" -> GlassesModel.RAYNEO
                "INMO" -> GlassesModel.INMO
                "OMI" -> GlassesModel.OMI
                "EVEN" -> GlassesModel.EVEN
                else -> GlassesModel.ROKID
            }
            // Save Rokid credentials entered in the UI before connecting.
            if (model == GlassesModel.ROKID) {
                saveRokidCredentials()
            }
            ensurePermissionsThenConnect(model)
        }
        btnDisconnect.setOnClickListener { disconnectCurrentClient() }
        btnToolsMenu.setOnClickListener {
            val showTools = llToolsPanel.visibility != android.view.View.VISIBLE
            llToolsPanel.visibility = if (showTools) android.view.View.VISIBLE else android.view.View.GONE
            btnToolsMenu.text = if (showTools) "×" else "⋮"
            btnToolsMenu.contentDescription =
                if (showTools) "Hide test tools and settings" else "Show test tools and settings"
        }

        renderSettings()

        btnApplySettings.setOnClickListener { applySettings() }

        btnOpenSettings.setOnClickListener {
            val intent = Intent(this, SettingsPageActivity::class.java)
            startActivity(intent)
        }

        // Settings title click toggles collapsible content
        tvSettingsTitle.setOnClickListener { toggleSettingsCollapse() }

        renderCommandsForCurrentSelection(connected = false)

        // Set initial display visibility based on default device selection
        onDeviceSelectionChanged(spDevice.selectedItem?.toString() ?: "ROKID")

        if (BuildConfig.XG_SIMULATOR) {
            // Simulator builds are meant to run on an emulator; auto-connect.
            ensurePermissionsThenConnect(GlassesModel.SIMULATOR)
        }
    }

    override fun onDestroy() {
        // Cancel SDK collectors/jobs so this Activity is not retained after destroy.
        scope.cancel()
        super.onDestroy()
    }


    private fun connect(model: GlassesModel) {

        connectJob?.cancel()
        connectJob = scope.launch {
            btnConnect.isEnabled = false
            tvStatus.text = "Status: switching to ${model.name}..."

            try {
                // Disconnect previous client FIRST (sequentially) so we don't accidentally destroy the new one.
                val old = client
                client = null
                try {
                    val bh = entry as? BlindHelperEntry
                    if (bh != null && old != null) {
                        bh.stopObstacleMode(
                            buildAppContext(
                                HostEnvironment(hostKind = HostKind.PHONE, model = old.model),
                                old,
                            )
                        )
                    }
                    old?.disconnect()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    appendLog("WARN: disconnect previous client failed: ${e.message}")
                }

                val newClient: GlassesClient = when (model) {
                    GlassesModel.SIMULATOR -> SimulatorGlassesClient(
                        activity = this@MainActivity,
                        displaySink = { text ->
                            tvDisplay.text = text
                            ivDisplayImage.setImageDrawable(null)
                        },
                        imageDisplaySink = { bitmap, options ->
                            tvDisplay.text = "Image displayed (${bitmap.width}x${bitmap.height})"
                            ivDisplayImage.scaleType = options.scaleMode.toAndroidScaleType()
                            ivDisplayImage.setImageBitmap(bitmap)
                        },
                        videoPath = BuildConfig.XG_SIM_VIDEO_PATH.takeIf { it.isNotEmpty() },
                    )
                    GlassesModel.ROKID -> createRokidClient()
                    GlassesModel.ANDROID_XR -> {
                        appendLog("Android XR: preview scaffold is not enabled in this app.")
                        tvStatus.text = "Status: Android XR preview scaffold not enabled"
                        return@launch
                    }
                    else -> {
                        appendLog("${model.name}: not included in this generated app.")
                        tvStatus.text = "Status: ${model.name} not included"
                        return@launch
                    }
                }

                client = newClient
                val oldManager = deviceManager
                deviceManager = null
                try {
                    oldManager?.close()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    appendLog("WARN: close previous device manager failed: ${e.message}")
                }

                // Restart collectors for the new client.
                stateJob?.cancel()
                eventsJob?.cancel()

                stateJob = launch {
                    newClient.state.collectLatest { st ->
                        tvStatus.text = "Status: $st"
                        val connected = st is ConnectionState.Connected
                        btnDisconnect.visibility =
                            if (connected) android.view.View.VISIBLE else android.view.View.GONE
                        renderCommandsForCurrentSelection(connected = connected)
                    }
                }

                eventsJob = launch {
                    newClient.events.collect { ev ->
                        when (ev) {
                            is GlassesEvent.Log -> appendLog(ev.message)
                            is GlassesEvent.Warning -> appendLog("WARN: ${ev.message}")
                            is GlassesEvent.Tap -> {
                                appendLog("TAP: ${ev.count}")
                                val bh = entry as? BlindHelperEntry
                                val activeClient = client
                                if (bh != null && activeClient != null) {
                                    if (gestureJob?.isActive == true) {
                                        appendLog("Gesture ignored: previous action still running")
                                    } else {
                                        val env = HostEnvironment(hostKind = HostKind.PHONE, model = model)
                                        gestureJob = scope.launch {
                                            val r = bh.onTap(buildAppContext(env, activeClient), ev.count)
                                            if (r.isFailure) {
                                                appendLog("Tap action failed: ${r.exceptionOrNull()?.message ?: "unknown"}")
                                            }
                                        }
                                    }
                                }
                            }
                            is GlassesEvent.BatteryLevel -> appendLog("BATTERY: ${ev.percent}%")
                            GlassesEvent.LongPress -> {
                                appendLog("LONG_PRESS")
                                val bh = entry as? BlindHelperEntry
                                val activeClient = client
                                if (bh != null && activeClient != null) {
                                    val env = HostEnvironment(hostKind = HostKind.PHONE, model = model)
                                    scope.launch {
                                        val r = bh.onLongPress(buildAppContext(env, activeClient))
                                        if (r.isFailure) {
                                            appendLog("Long-press action failed: ${r.exceptionOrNull()?.message ?: "unknown"}")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                val r = newClient.connect()
                appendLog("connect(${model.name}) => ${r.isSuccess} ${r.exceptionOrNull()?.message ?: ""}")
                if (model == GlassesModel.SIMULATOR && r.isSuccess) {
                    val savedTestPhoto = TestPhotoStore.loadBytesOrNull()
                    if (savedTestPhoto != null) {
                        val bmp = BitmapFactory.decodeByteArray(savedTestPhoto, 0, savedTestPhoto.size)
                        if (bmp != null) ivPreview.setImageBitmap(bmp)
                        appendLog("Loaded saved test photo (${savedTestPhoto.size / 1024} KB)")
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                client = null
                appendLog("connect(${model.name}) crashed: ${e.message ?: e.javaClass.simpleName}")
                tvStatus.text = "Status: connect failed"
                btnDisconnect.visibility = android.view.View.GONE
                renderCommandsForCurrentSelection(connected = false)
            } finally {
                btnConnect.isEnabled = true
            }
        }
    }

    private fun disconnectCurrentClient() {
        connectJob?.cancel()
        connectJob = scope.launch {
            btnDisconnect.isEnabled = false
            try {
                stateJob?.cancel()
                eventsJob?.cancel()
                val oldClient = client
                val oldManager = deviceManager
                client = null
                deviceManager = null
                val bh = entry as? BlindHelperEntry
                if (bh != null && oldClient != null) {
                    bh.stopObstacleMode(
                        buildAppContext(
                            HostEnvironment(hostKind = HostKind.PHONE, model = oldClient.model),
                            oldClient,
                        )
                    )
                }
                oldClient?.disconnect()
                oldManager?.close()
                tvStatus.text = "Status: Disconnected"
                appendLog("disconnect() => true")
                renderCommandsForCurrentSelection(connected = false)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                appendLog("disconnect() failed: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                btnDisconnect.isEnabled = true
                btnDisconnect.visibility = android.view.View.GONE
            }
        }
    }


    private fun createRokidClient(): RokidGlassesClient {
        // 1. Try runtime credentials (user-provided via in-app UI).
        val auth = loadRokidAuthFromRuntime()
            // 2. Fall back to build-time credentials (local.properties / env / res/raw).
            ?: loadRokidAuthFromBuildConfig()

        if (auth == null) {
            appendLog(
                "Rokid: SN auth missing.\n" +
                    "  Option A (recommended): select your .lc file and enter client secret in the UI above.\n" +
                    "  Option B: put .lc under app/src/main/res/raw/ and set in local.properties:\n" +
                    "    rokid.clientSecret=<your-client-secret>\n" +
                    "    rokid.snRawName=<raw_resource_name_without_extension>"
            )
        }

        return RokidGlassesClient(
            this,
            RokidGlassesClient.RokidOptions(authorization = auth),
        )
    }



    /**
     * Load Rokid authorization from runtime user input (internal storage + SecureStore).
     */
    private fun loadRokidAuthFromRuntime(): RokidGlassesClient.RokidAuthorization? {
        val secret = secureRokid.getString(PREF_ROKID_CLIENT_SECRET)?.trim().orEmpty()
        if (secret.isBlank()) return null

        val lcFile = File(filesDir, ROKID_LC_FILENAME)
        if (!lcFile.exists()) return null
        val bytes = try { lcFile.readBytes() } catch (_: Exception) { ByteArray(0) }
        if (bytes.isEmpty()) return null

        return RokidGlassesClient.RokidAuthorization(
            snLc = bytes,
            clientSecret = secret,
        )
    }

    /**
     * Load Rokid authorization from build-time config (BuildConfig fields + res/raw resource).
     * This is the legacy path: developer sets rokid.clientSecret / rokid.snRawName in
     * local.properties (or env vars) and places the .lc file in app/src/main/res/raw/.
     */
    private fun loadRokidAuthFromBuildConfig(): RokidGlassesClient.RokidAuthorization? {
        val secret = BuildConfig.ROKID_CLIENT_SECRET.trim()
        val rawName = BuildConfig.ROKID_SN_RAW_NAME.trim()
        if (rawName.isBlank() || secret.isBlank()) return null

        val resId = resources.getIdentifier(rawName, "raw", packageName)
        if (resId == 0) return null

        val bytes = try {
            resources.openRawResource(resId).use { it.readBytes() }
        } catch (_: Exception) {
            ByteArray(0)
        }
        if (bytes.isEmpty()) return null

        return RokidGlassesClient.RokidAuthorization(
            snLc = bytes,
            clientSecret = secret,
        )
    }

    private fun ensurePermissionsThenConnect(model: GlassesModel) {
        val required = requiredPermissionsFor(model)
        val missing = required.filter { perm ->
            ContextCompat.checkSelfPermission(this, perm) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            connect(model)
            return
        }
        pendingConnectModel = model
        appendLog("Requesting permissions: ${missing.joinToString()}")
        requestPermissionsLauncher.launch(missing.toTypedArray())
    }

    private fun requiredPermissionsFor(model: GlassesModel): List<String> {
        val perms = mutableListOf<String>()

        if (model == GlassesModel.SIMULATOR || model == GlassesModel.INMO) {
            perms += Manifest.permission.CAMERA
            perms += Manifest.permission.RECORD_AUDIO
        }

        if (model == GlassesModel.META) {
            perms += Manifest.permission.RECORD_AUDIO
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                perms += Manifest.permission.BLUETOOTH_CONNECT
            }
        }

        // BLE permissions (Frame + Rokid + OMI + Even)
        if (
            model == GlassesModel.ROKID ||
            model == GlassesModel.FRAME ||
            model == GlassesModel.OMI ||
            model == GlassesModel.EVEN
        ) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                perms += Manifest.permission.BLUETOOTH_SCAN
                perms += Manifest.permission.BLUETOOTH_CONNECT
            } else {
                perms += Manifest.permission.ACCESS_FINE_LOCATION
                perms += Manifest.permission.BLUETOOTH
                perms += Manifest.permission.BLUETOOTH_ADMIN
            }
        }

        // Rokid needs Wi‑Fi P2P on Android 13+
        if (model == GlassesModel.ROKID && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            perms += Manifest.permission.NEARBY_WIFI_DEVICES
        }

        return perms.distinct()
    }

    private fun appendLog(msg: String) {
        Log.i(LOG_TAG, msg)
        tvLog.text = tvLog.text.toString() + "\n" + msg
    }

    /** Update UI elements that depend on the currently selected device. */
    private fun onDeviceSelectionChanged(selected: String) {
        btnConnect.text = if (selected == "RAYNEO") "Install app to glasses" else "Connect"
        etRayNeoIp.visibility =
            if (selected == "RAYNEO") android.view.View.VISIBLE else android.view.View.GONE
        llRokidConfig.visibility =
            if (selected == "ROKID") android.view.View.VISIBLE else android.view.View.GONE

        tvDisplayTitle.visibility = android.view.View.VISIBLE
        tvDisplay.visibility = android.view.View.VISIBLE
        ivDisplayImage.visibility =
            if (selected == "SIMULATOR" && ivDisplayImage.drawable != null) {
                android.view.View.VISIBLE
            } else {
                android.view.View.GONE
            }
    }

    private fun ImageScaleMode.toAndroidScaleType(): ImageView.ScaleType = when (this) {
        ImageScaleMode.FIT -> ImageView.ScaleType.FIT_CENTER
        ImageScaleMode.FILL -> ImageView.ScaleType.CENTER_CROP
        ImageScaleMode.CENTER -> ImageView.ScaleType.CENTER
    }

    /** Toggle the collapsible settings panel. */
    private fun toggleSettingsCollapse() {
        val isVisible = llSettings.visibility == android.view.View.VISIBLE
        if (isVisible) {
            llSettings.visibility = android.view.View.GONE
            btnApplySettings.visibility = android.view.View.GONE
            tvSettingsTitle.text = "▶ Settings"
        } else {
            llSettings.visibility = android.view.View.VISIBLE
            btnApplySettings.visibility = android.view.View.VISIBLE
            tvSettingsTitle.text = "▼ Settings"
        }
    }

    private fun renderCommandsForCurrentSelection(connected: Boolean) {
        val model = when (spDevice.selectedItem?.toString()) {
            "SIMULATOR" -> GlassesModel.SIMULATOR
            "META" -> GlassesModel.META
            "FRAME" -> GlassesModel.FRAME
            "RAYNEO" -> GlassesModel.RAYNEO
            "INMO" -> GlassesModel.INMO
            "OMI" -> GlassesModel.OMI
            "EVEN" -> GlassesModel.EVEN
            else -> GlassesModel.ROKID
        }

        llCommands.removeAllViews()
        llUtilityCommands.removeAllViews()
        if (model == GlassesModel.RAYNEO) {
            llCommands.addView(TextView(this).apply {
                text = "RayNeo uses an on-glasses app. Install it to the glasses, then run commands on the glasses."
            })
            return
        }

        val e = entry
        if (e == null) {
            llCommands.addView(TextView(this).apply { text = "No UniversalAppEntry (meta-data com.xgglass.app_entry_class)" })
            return
        }

        if (!connected || client == null) {
            llCommands.addView(TextView(this).apply {
                text = "Connect your glasses to enable the main actions."
                textSize = 16f
                setPadding(0, 8, 0, 8)
            })
            return
        }

        val env = HostEnvironment(hostKind = HostKind.PHONE, model = model)
        val cmds = e.commandsWithDefaults(env)
        if (cmds.isEmpty()) {
            llCommands.addView(TextView(this).apply { text = "No commands for PHONE/${model.name}" })
            return
        }

        if (model == GlassesModel.SIMULATOR) {
            val simulatorClient = client as? SimulatorGlassesClient
            if (simulatorClient != null) {
                llUtilityCommands.addView(Button(this).apply {
                    text = "Simulate Tap"
                    setOnClickListener { simulatorClient.simulateTap(1) }
                })
                llUtilityCommands.addView(Button(this).apply {
                    text = "Simulate Long-press"
                    setOnClickListener { simulatorClient.simulateLongPress() }
                })
                llUtilityCommands.addView(Button(this).apply {
                    text = "Simulate Battery 77%"
                    setOnClickListener { simulatorClient.simulateBatteryLevel(77) }
                })
                llUtilityCommands.addView(Button(this).apply {
                    text = "Pick Test Photo"
                    setOnClickListener { pickTestPhotoLauncher.launch(arrayOf("image/*")) }
                })
                llUtilityCommands.addView(Button(this).apply {
                    text = "Clear Test Photo"
                    setOnClickListener {
                        TestPhotoStore.clear()
                        ivPreview.setImageDrawable(null)
                        tvInputPlaceholder.visibility = android.view.View.VISIBLE
                        appendLog("Test photo cleared (back to camera/video)")
                    }
                })
            }
        }

        val primaryCommandIds = setOf(
            "describe_scene",
            "read_text",
            "enlarge_view",
            "ask_voice",
            "obstacle_start",
            "obstacle_stop",
        )
        val (primaryCommands, utilityCommands) = cmds.partition { it.id in primaryCommandIds }
        addCommandButtons(llCommands, primaryCommands, env)
        addCommandButtons(llUtilityCommands, utilityCommands, env)
    }

    private fun addCommandButtons(
        container: LinearLayout,
        commands: List<com.xgglass.appcontract.UniversalCommand>,
        env: HostEnvironment,
    ) {
        commands.chunked(2).forEach { rowCommands ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
            }
            rowCommands.forEach { cmd ->
                row.addView(Button(this).apply {
                    text = cmd.title
                    minHeight = (64 * resources.displayMetrics.density).toInt()
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f,
                    ).apply {
                        marginEnd = (4 * resources.displayMetrics.density).toInt()
                    }
                    setOnClickListener {
                        scope.launch {
                            try {
                                val activeClient = client ?: return@launch
                                val result = cmd.run(buildAppContext(env, activeClient))
                                if (result.isFailure) {
                                    appendLog("Command failed: ${result.exceptionOrNull()?.message ?: "unknown"}")
                                }
                            } catch (e: Exception) {
                                appendLog("Command error: ${e.javaClass.simpleName}: ${e.message}")
                            }
                        }
                    }
                })
            }
            if (rowCommands.size == 1) {
                row.addView(android.view.View(this), LinearLayout.LayoutParams(0, 1, 1f))
            }
            container.addView(row)
        }
    }

    private fun buildAppContext(
        env: HostEnvironment,
        activeClient: GlassesClient,
    ): UniversalAppContext {
        return UniversalAppContext(
            environment = env,
            client = activeClient,
            scope = scope,
            log = { message ->
                if (message.startsWith("AI output: ")) {
                    tvDisplay.text = message.removePrefix("AI output: ")
                }
                appendLog(message)
            },
            onCapturedImage = { img ->
                val bytes = img.jpegBytes
                if (bytes.isNotEmpty()) {
                    scope.launch {
                        val bmp = withContext(Dispatchers.Default) {
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        }
                        if (bmp != null) {
                            ivPreview.setImageBitmap(bmp)
                            tvInputPlaceholder.visibility = android.view.View.GONE
                        }
                    }
                }
            },
            settings = appliedSettings,
        )
    }

    // ===================================================================
    // User settings UI
    // ===================================================================

    private val secureSettings by lazy {
        SecureStore.create(this, SECURE_SETTINGS_STORE).also(::migrateLegacySettingsIfNeeded)
    }

    /**
     * Render input fields for the entry's [UniversalAppEntry.userSettings].
     * Values are pre-filled from SecureStore (falling back to defaults).
     */
    private fun renderSettings() {
        val e = entry ?: return
        val fields = e.userSettings()
        if (fields.isEmpty()) return

        tvSettingsTitle.visibility = android.view.View.VISIBLE
        // Start collapsed — user clicks title to expand
        llSettings.visibility = android.view.View.GONE
        btnApplySettings.visibility = android.view.View.GONE
        tvSettingsTitle.text = "▶ AI Settings"
        llSettings.removeAllViews()
        settingEdits.clear()
        settingSpinners.clear()

        for (field in fields) {
            val label = TextView(this).apply {
                text = field.label
                setPadding(0, 12, 0, 2)
            }
            llSettings.addView(label)

            if (field.key == BlindHelperEntry.KEY_LANGUAGE) {
                val options = listOf(
                    "en" to "English",
                    "yue" to "Cantonese (Hong Kong)",
                )
                val values = options.map { it.first }
                val labels = options.map { it.second }
                val spinner = Spinner(this).apply {
                    adapter = ArrayAdapter(
                        this@MainActivity,
                        android.R.layout.simple_spinner_dropdown_item,
                        labels,
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    )
                    val stored = (secureSettings.getString(field.key) ?: field.defaultValue).trim().lowercase()
                    val selectedIdx = values.indexOf(stored).let { if (it >= 0) it else 0 }
                    setSelection(selectedIdx)
                }
                llSettings.addView(spinner)
                settingSpinners[field.key] = spinner to values
                continue
            }

            if (field.key == BlindHelperEntry.KEY_OCR_MODEL) {
                val options = listOf(
                    "hybrid" to "Hybrid (ML Kit + Vision AI)",
                    "mlkit-zh" to "ML Kit Offline (Chinese + English)",
                    "mlkit-en" to "ML Kit Offline (English / Latin)",
                    "vision-ai" to "Vision AI Online (LLM)",
                )
                val values = options.map { it.first }
                val labels = options.map { it.second }
                val spinner = Spinner(this).apply {
                    adapter = ArrayAdapter(
                        this@MainActivity,
                        android.R.layout.simple_spinner_dropdown_item,
                        labels,
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    )
                    val stored = (secureSettings.getString(field.key) ?: field.defaultValue).trim().lowercase()
                    val selectedIdx = values.indexOf(stored).let { if (it >= 0) it else 0 }
                    setSelection(selectedIdx)
                }
                llSettings.addView(spinner)
                settingSpinners[field.key] = spinner to values
                continue
            }

            val editText = EditText(this).apply {
                hint = field.hint
                inputType = when (field.inputType) {
                    UserSettingInputType.PASSWORD ->
                        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                    UserSettingInputType.URL ->
                        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                    UserSettingInputType.NUMBER ->
                        InputType.TYPE_CLASS_NUMBER
                    else ->
                        InputType.TYPE_CLASS_TEXT
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
                // Restore from encrypted storage, or use default
                val stored = secureSettings.getString(field.key)
                setText(stored ?: field.defaultValue)
            }
            llSettings.addView(editText)
            settingEdits[field.key] = editText
        }

        // Build the initial applied settings from stored/default values.
        appliedSettings = buildSettingsMap(fields)
    }

    /** Save current input values to SecureStore and update [appliedSettings]. */
    private fun applySettings() {
        val e = entry ?: return
        val fields = e.userSettings()
        for (field in fields) {
            val spinnerEntry = settingSpinners[field.key]
            val value = if (spinnerEntry != null) {
                val (spinner, values) = spinnerEntry
                values.getOrElse(spinner.selectedItemPosition) { field.defaultValue }
            } else {
                settingEdits[field.key]?.text?.toString().orEmpty()
            }
            secureSettings.putString(field.key, value)
        }
        appliedSettings = buildSettingsMap(fields)
        appendLog("Settings applied.")

    }


    /** Build a key→value map from current SecureStore values (or defaults). */
    private fun buildSettingsMap(fields: List<UserSettingField>): Map<String, String> {
        return fields.associate { field ->
            val stored = secureSettings.getString(field.key)
            field.key to (stored ?: field.defaultValue)
        }
    }

    private fun migrateLegacySettingsIfNeeded(store: SecureStore) {
        if (store.getString(KEY_SETTINGS_MIGRATED) == "true") return
        val legacyPrefs = getSharedPreferences(LEGACY_SETTINGS_PREFS, Context.MODE_PRIVATE)
        legacyPrefs.all.forEach { (key, value) ->
            if (value is String && store.getString(key) == null) {
                store.putString(key, value)
            }
        }
        legacyPrefs.edit().clear().apply()
        deleteSharedPreferences(LEGACY_SETTINGS_PREFS)
        store.putString(KEY_SETTINGS_MIGRATED, "true")
    }

    // ===================================================================
    // Rokid runtime credentials
    // ===================================================================

    private val secureRokid by lazy {
        SecureStore.create(this, SECURE_ROKID_STORE).also(::migrateLegacyRokidIfNeeded)
    }

    /** Save the client secret from the UI into SecureStore. */
    private fun saveRokidCredentials() {
        val secret = etRokidSecret.text?.toString().orEmpty().trim()
        secureRokid.putString(PREF_ROKID_CLIENT_SECRET, secret)
    }

    /** Restore previously-saved credentials into the Rokid config UI. */
    private fun restoreRokidCredentialUI() {
        val secret = secureRokid.getString(PREF_ROKID_CLIENT_SECRET).orEmpty()
        if (secret.isNotBlank()) etRokidSecret.setText(secret)
        val displayName = secureRokid.getString(PREF_ROKID_LC_DISPLAY_NAME)
        if (!displayName.isNullOrBlank()) tvSnLicenseFile.text = displayName
    }

    private fun migrateLegacyRokidIfNeeded(store: SecureStore) {
        if (store.getString(KEY_ROKID_MIGRATED) == "true") return
        val legacyPrefs = getSharedPreferences(LEGACY_ROKID_PREFS, Context.MODE_PRIVATE)
        legacyPrefs.all.forEach { (key, value) ->
            if (value is String && store.getString(key) == null) {
                store.putString(key, value)
            }
        }
        legacyPrefs.edit().clear().apply()
        deleteSharedPreferences(LEGACY_ROKID_PREFS)
        store.putString(KEY_ROKID_MIGRATED, "true")
    }

    /** Try to extract a display file name from a content URI. */
    private fun queryFileName(uri: Uri): String? {
        val cursor = contentResolver.query(uri, null, null, null, null) ?: return null
        return cursor.use {
            if (it.moveToFirst()) {
                val idx = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) it.getString(idx) else null
            } else null
        }
    }

    private companion object {
        const val LOG_TAG = "BlindHelper"
        /** Internal storage file name for the persisted Rokid SN license bytes. */
        const val ROKID_LC_FILENAME = "rokid_sn_license.lc"
        const val SECURE_SETTINGS_STORE = "xgglass_user_settings_secure"
        const val LEGACY_SETTINGS_PREFS = "xgglass_user_settings"
        const val KEY_SETTINGS_MIGRATED = "__xgglass_settings_migrated"
        const val SECURE_ROKID_STORE = "xgglass_rokid_credentials_secure"
        const val LEGACY_ROKID_PREFS = "xgglass_rokid_credentials"
        const val KEY_ROKID_MIGRATED = "__xgglass_rokid_migrated"
        const val PREF_ROKID_CLIENT_SECRET = "rokid_client_secret"
        const val PREF_ROKID_LC_DISPLAY_NAME = "rokid_lc_display_name"
    }

    // ===================================================================

    private fun loadEntryOrNull(): UniversalAppEntry? {
        val cls = try {
            val appInfo = packageManager.getApplicationInfo(packageName, android.content.pm.PackageManager.GET_META_DATA)
            appInfo.metaData?.getString("com.xgglass.app_entry_class")?.trim().orEmpty()
        } catch (_: Throwable) {
            ""
        }
        if (cls.isBlank()) return null
        return try {
            val k = Class.forName(cls)
            k.getDeclaredConstructor().newInstance() as UniversalAppEntry
        } catch (_: Throwable) {
            null
        }
    }
}

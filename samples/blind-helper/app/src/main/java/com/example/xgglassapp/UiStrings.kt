package com.example.xgglassapp

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Bilingual UI strings (English / Traditional Chinese - Hong Kong) for Blind Helper.
 *
 * Used by [MainActivity], [SettingsActivity], and [Indicator] so switching UI language
 * updates every visible label, button, status text, and badge in place without recreating
 * activities or altering persisted setting values.
 */
object UiStrings {

    // ---------------------------------------------------------------------
    // Command button titles (keyed by UniversalCommand.id)
    // ---------------------------------------------------------------------
    fun commandTitle(id: String, fallback: String, zh: Boolean): String = if (!zh) {
        when (id) {
            "speak_welcome" -> "Speak Welcome (Test TTS)"
            "describe_scene" -> "Describe Scene"
            "read_text" -> "Read Text"
            "enlarge_view" -> "Enlarge View (2.2x)"
            "find_object" -> "Find Object (Radar)"
            "ask_voice" -> "Ask Question (Voice)"
            "check_crosswalk" -> "Traffic Light / Crosswalk"
            "check_currency" -> "Banknote / Price Tag"
            "check_expiry" -> "Expiry / Medicine Label"
            "retry_last" -> "Retry / Retake"
            "toggle_wake_word" -> "Toggle Wake Word"
            "obstacle_start" -> "Start Obstacle Mode"
            "obstacle_stop" -> "Stop Obstacle Mode"
            "stop_audio" -> "Stop Speaking"
            "identify_item" -> "Identify Item / Color"
            "repeat_last" -> "Repeat Last Answer"
            else -> fallback
        }
    } else {
        when (id) {
            "speak_welcome" -> "播放歡迎語音 (測試語音)"
            "describe_scene" -> "描述眼前環境"
            "read_text" -> "朗讀文字"
            "enlarge_view" -> "放大畫面 (2.2x)"
            "find_object" -> "尋找物件 (雷達)"
            "ask_voice" -> "語音提問"
            "check_crosswalk" -> "交通燈 / 過馬路"
            "check_currency" -> "辨認鈔票 / 價格標籤"
            "check_expiry" -> "到期日 / 藥物標籤"
            "retry_last" -> "重試 / 重新拍攝"
            "toggle_wake_word" -> "切換喚醒詞"
            "obstacle_start" -> "啟動障礙物偵測"
            "obstacle_stop" -> "停止障礙物偵測"
            "stop_audio" -> "停止朗讀"
            "identify_item" -> "辨認物品 / 顏色"
            "repeat_last" -> "重複上次回答"
            else -> fallback
        }
    }

    fun commandButtonContentDesc(title: String, zh: Boolean): String =
        if (zh) "$title 按鈕" else "$title button"

    fun obstacleToggleLabel(active: Boolean, zh: Boolean): String = when {
        zh && active -> "停止障礙物偵測"
        zh -> "啟動障礙物偵測"
        active -> "Stop Obstacle Mode"
        else -> "Start Obstacle Mode"
    }

    fun obstacleToggleDesc(active: Boolean, zh: Boolean): String = when {
        zh && active -> "停止障礙物偵測按鈕"
        zh -> "啟動障礙物偵測按鈕"
        active -> "Stop Obstacle Mode button"
        else -> "Start Obstacle Mode button"
    }

    fun quickActionsTitle(zh: Boolean): String = if (zh) "快速操作" else "QUICK ACTIONS"

    fun commandGroupTitle(key: String, zh: Boolean): String = when (key) {
        "quick" -> if (zh) "快速" else "Quick"
        "navigation_safety" -> if (zh) "導航與安全" else "Navigation & Safety"
        "daily_tools" -> if (zh) "日常工具" else "Daily Tools"
        "voice_session" -> if (zh) "語音與工作階段" else "Voice & Session"
        "other" -> if (zh) "更多功能" else "More Commands"
        else -> key
    }

    fun simulatorToolsTitle(zh: Boolean): String = if (zh) "模擬器與測試" else "Simulator & Testing"

    fun sectionHeaderContentDesc(title: String, count: Int, expanded: Boolean, zh: Boolean): String =
        if (zh) {
            if (expanded) "收起 $title（$count 項）" else "展開 $title（$count 項）"
        } else {
            if (expanded) "Collapse $title ($count)" else "Expand $title ($count)"
        }

    // ---------------------------------------------------------------------
    // Shared
    // ---------------------------------------------------------------------
    fun safetyDisclaimer(zh: Boolean): String = if (zh) {
        "安全提示：視障助手僅作輔助用途，不能取代白手杖、導盲犬或個人警覺。"
    } else {
        "Safety notice: Blind Helper is an assistive aid only and does not replace a white cane, guide dog, or personal awareness."
    }

    // ---------------------------------------------------------------------
    // MainActivity
    // ---------------------------------------------------------------------
    fun appTitle(zh: Boolean): String = if (zh) "視障助手（調試）" else "Blind Helper (Debug)"

    /** Displays the target language to switch TO: "中文" when English, "EN" when Chinese. */
    fun uiLangToggleLabel(zh: Boolean): String = if (zh) "EN" else "中文"

    fun uiLangToggleContentDesc(zh: Boolean): String = if (zh) {
        "Switch interface language to English"
    } else {
        "切換介面語言至繁體中文"
    }

    fun statusIdle(zh: Boolean): String = if (zh) "狀態：待機中" else "Status: idle"
    fun statusConnecting(zh: Boolean): String = if (zh) "狀態：正在連接模擬器..." else "Status: connecting to simulator..."
    fun statusConnected(zh: Boolean): String = if (zh) "狀態：已連接（模擬器）" else "Status: connected (Simulator)"
    fun statusDisconnected(zh: Boolean): String = if (zh) "狀態：已中斷連接" else "Status: disconnected"
    fun statusFailed(zh: Boolean): String = if (zh) "狀態：連接失敗" else "Status: connection failed"
    fun statusDisconnectFailed(zh: Boolean): String = if (zh) "狀態：中斷連接失敗" else "Status: disconnect failed"
    fun statusPermissionsRequired(zh: Boolean): String = if (zh) {
        "需要相機及麥克風權限才能使用。"
    } else {
        "Camera and microphone permissions are required."
    }

    fun systemStatusTitle(zh: Boolean): String = if (zh) "系統狀態" else "SYSTEM STATUS"
    fun objectDetectionHeader(zh: Boolean): String = if (zh) "物件偵測" else "Object Detection"
    fun ocrHeader(zh: Boolean): String = if (zh) "文字辨識 (OCR)" else "OCR"
    fun aiModelHeader(zh: Boolean): String = if (zh) "AI 模型" else "AI Model"
    fun checking(zh: Boolean): String = if (zh) "檢查中..." else "Checking..."

    fun detBackendDesc(label: String, zh: Boolean): String =
        if (zh) "物件偵測後端：$label" else "Object detection backend: $label"

    fun ocrBackendDesc(label: String, zh: Boolean): String =
        if (zh) "文字辨識後端：$label" else "OCR backend: $label"

    fun aiModelDesc(label: String, zh: Boolean): String =
        if (zh) "AI 模型狀態：$label" else "AI model status: $label"

    fun deviceSimulatorLabel(zh: Boolean): String = if (zh) "模擬器" else "Simulator"
    fun selectDeviceDesc(zh: Boolean): String = if (zh) "選擇眼鏡裝置" else "Select glasses device"
    fun connectButton(zh: Boolean): String = if (zh) "連接" else "Connect"
    fun connectButtonDesc(zh: Boolean): String = if (zh) "連接所選眼鏡裝置" else "Connect to selected glasses device"
    fun disconnectButton(zh: Boolean): String = if (zh) "中斷連接" else "Disconnect"
    fun disconnectButtonDesc(zh: Boolean): String = if (zh) "中斷眼鏡裝置連接" else "Disconnect from glasses device"

    fun testPhotoBannerText(zh: Boolean): String = if (zh) {
        "正在使用測試相片（非即時相機）"
    } else {
        "Using test photo (not live camera)"
    }

    fun useLiveCameraButton(zh: Boolean): String = if (zh) "改用即時相機" else "Use Live Camera"
    fun useLiveCameraDesc(zh: Boolean): String = if (zh) {
        "清除測試相片並切換回即時相機"
    } else {
        "Clear test photo and switch back to live camera"
    }

    fun cameraInputTitle(zh: Boolean): String = if (zh) "相機畫面" else "CAMERA INPUT"
    fun cameraPlaceholderDisconnected(zh: Boolean): String = if (zh) {
        "連接眼鏡後，此處會顯示相機畫面。"
    } else {
        "Connect glasses to see the camera feed here."
    }

    fun cameraPlaceholderConnected(zh: Boolean): String = if (zh) {
        "已連接 — 等待相機畫面..."
    } else {
        "Connected — waiting for camera frame..."
    }

    fun openCameraPageButton(zh: Boolean): String = if (zh) {
        "返回鏡頭主頁"
    } else {
        "Back to Camera"
    }

    fun openCameraPageDesc(zh: Boolean): String = if (zh) {
        "返回全螢幕鏡頭主頁"
    } else {
        "Return to the full-screen camera page"
    }

    fun cameraPageTitle(zh: Boolean): String = if (zh) "鏡頭與語音助手" else "Camera & Voice"
    fun cameraPageSettings(zh: Boolean): String = if (zh) "設定" else "Settings"
    fun cameraPageSettingsDesc(zh: Boolean): String = if (zh) "開啟設定頁面" else "Open Settings"
    fun cameraPageDebug(zh: Boolean): String = if (zh) "調試" else "Debug"
    fun tabSettings(zh: Boolean): String = if (zh) "設定" else "Settings"
    fun tabDebug(zh: Boolean): String = if (zh) "調試" else "Debug"
    fun tabSettingsDesc(zh: Boolean): String = if (zh) "切換至設定頁面" else "Switch to Settings"
    fun tabDebugDesc(zh: Boolean): String = if (zh) "切換至調試頁面" else "Switch to Debug page"
    fun cameraPageDebugDesc(zh: Boolean): String = if (zh) {
        "開啟原本主頁面（連接、狀態及調試工具）"
    } else {
        "Open the original main page with connection, status and debug tools"
    }

    fun cameraPageBack(zh: Boolean): String = if (zh) "返回" else "Back"
    fun cameraPageBackDesc(zh: Boolean): String = if (zh) "返回主頁面" else "Return to the main page"
    fun cameraPageAiPlaceholder(zh: Boolean): String = if (zh) {
        "點擊下方語音按鈕並說話。"
    } else {
        "Tap the voice button below and speak."
    }

    fun cameraPageVoiceButton(zh: Boolean): String = if (zh) "語音指令" else "Voice Command"
    fun cameraPageVoiceButtonDesc(zh: Boolean): String = if (zh) {
        "語音指令按鈕：點擊開始說話"
    } else {
        "Voice command button: tap to speak"
    }

    fun cameraOkGlassHint(zh: Boolean): String = if (zh) {
        "講「OK Glass」即可開始"
    } else {
        "Say “OK Glass” to start"
    }

    fun cameraPageStopResponse(zh: Boolean): String = if (zh) "停止 AI 回應" else "Stop AI response"
    fun cameraPageStopResponseDesc(zh: Boolean): String = if (zh) {
        "紅色停止按鈕：停止目前 AI 回應及朗讀"
    } else {
        "Red stop button: stop the current AI response and speech"
    }

    fun cameraQuickDescribe(zh: Boolean): String = if (zh) "描述" else "Describe"
    fun cameraQuickFind(zh: Boolean): String = if (zh) "尋物" else "Find"
    fun cameraQuickFindDesc(zh: Boolean): String = if (zh) "快速尋找物件" else "Quick action: find an object"
    fun cameraQuickRead(zh: Boolean): String = if (zh) "讀字" else "Read"
    fun cameraQuickEnlarge(zh: Boolean): String = if (zh) "放大" else "Zoom"
    fun cameraQuickObstacle(active: Boolean, zh: Boolean): String = when {
        zh && active -> "停避障"
        zh -> "避障"
        active -> "Stop"
        else -> "Obstacle"
    }

    fun cameraQuickDescribeDesc(zh: Boolean): String = if (zh) "快速描述眼前環境" else "Quick action: describe scene"
    fun cameraQuickReadDesc(zh: Boolean): String = if (zh) "快速朗讀文字" else "Quick action: read text"
    fun cameraQuickEnlargeDesc(zh: Boolean): String = if (zh) "快速放大畫面" else "Quick action: enlarge view"
    fun cameraQuickObstacleDesc(active: Boolean, zh: Boolean): String = if (zh) {
        if (active) "快速停止障礙物偵測" else "快速啟動障礙物偵測"
    } else {
        if (active) "Quick action: stop obstacle mode" else "Quick action: start obstacle mode"
    }

    fun cameraPageVoiceBusy(zh: Boolean): String = if (zh) "正在聆聽…" else "Listening…"
    fun cameraPageConnecting(zh: Boolean): String = if (zh) "正在連接鏡頭…" else "Connecting camera…"
    fun cameraPageNotConnected(zh: Boolean): String = if (zh) {
        "鏡頭未連接，請再試一次。"
    } else {
        "Camera is not connected. Please try again."
    }

    fun cameraPageVoiceFailed(zh: Boolean): String = if (zh) {
        "語音指令失敗，請再試一次。"
    } else {
        "Voice command failed. Please try again."
    }

    fun cameraPagePreviewDesc(zh: Boolean): String = if (zh) {
        "全螢幕即時相機畫面"
    } else {
        "Full-screen live camera view"
    }

    fun cameraEnlargedResultDesc(zh: Boolean): String = if (zh) {
        "放大影像，點一下關閉"
    } else {
        "Enlarged view, tap to close"
    }

    fun cameraPageAiResponseDesc(zh: Boolean): String = if (zh) {
        "AI 回應（半透明覆蓋層）"
    } else {
        "AI response (semi-transparent overlay)"
    }

    fun previewLiveDesc(zh: Boolean): String = if (zh) "即時相機預覽" else "Live camera preview"
    fun previewTestPhotoDesc(zh: Boolean): String = if (zh) "測試相片預覽" else "Test photo preview"
    fun previewEmptyDesc(zh: Boolean): String = if (zh) "未載入影像" else "No image loaded"

    fun commandsDisconnectedHint(zh: Boolean): String = if (zh) {
        "請先連接模擬器以使用視障助手功能。"
    } else {
        "Connect the simulator to use Blind Helper actions."
    }

    fun aiResponseTitle(zh: Boolean): String = if (zh) "AI 回應" else "AI RESPONSE"
    fun aiResponsePlaceholder(zh: Boolean): String = if (zh) {
        "AI 回應會顯示在此處。"
    } else {
        "Your AI response will appear here."
    }

    fun displayImageDesc(zh: Boolean): String = if (zh) {
        "眼鏡應用程式顯示的影像"
    } else {
        "Image shown by the glasses app"
    }

    fun toolsAndSettingsTitle(zh: Boolean): String = if (zh) "調試工具" else "Debug tools"
    fun settingsButton(zh: Boolean): String = if (zh) "設定" else "Settings"
    fun settingsButtonDesc(zh: Boolean): String = if (zh) "開啟視障助手設定" else "Open Blind Helper settings"

    fun pickTestPhoto(zh: Boolean): String = if (zh) "選擇測試相片" else "Pick Test Photo"
    fun pickTestPhotoDesc(zh: Boolean): String = if (zh) "從裝置選擇測試相片" else "Pick test photo from device"
    fun clearTestPhoto(zh: Boolean): String = if (zh) "清除測試相片" else "Clear Test Photo"
    fun clearTestPhotoDesc(zh: Boolean): String = if (zh) "清除已載入的測試相片" else "Clear loaded test photo"
    fun simulateTap(zh: Boolean): String = if (zh) "模擬輕按" else "Simulate Tap"
    fun simulateTapDesc(zh: Boolean): String = if (zh) "模擬眼鏡輕按手勢" else "Simulate glasses tap gesture"
    fun simulateLongPress(zh: Boolean): String = if (zh) "模擬長按" else "Simulate Long-press"
    fun simulateLongPressDesc(zh: Boolean): String = if (zh) "模擬眼鏡長按手勢" else "Simulate glasses long-press gesture"

    fun systemLogTitle(zh: Boolean): String = if (zh) "系統紀錄" else "System Log"
    fun logsInitialPlaceholder(zh: Boolean): String = if (zh) "尚未有紀錄。" else "No log entries yet."
    fun copyLogButton(zh: Boolean): String = if (zh) "複製" else "Copy"
    fun copyLogButtonDesc(zh: Boolean): String = if (zh) "複製所有系統紀錄" else "Copy all system logs"
    fun toastLogCopied(zh: Boolean): String = if (zh) "已複製系統紀錄" else "System log copied"
    fun toastNoLogsToCopy(zh: Boolean): String = if (zh) "未有紀錄可複製" else "No logs to copy"
    fun toastLogCopyFailed(zh: Boolean): String = if (zh) "無法複製系統紀錄" else "Could not copy system log"

    fun toastUnableOpenSettings(zh: Boolean): String = if (zh) {
        "無法開啟設定，請重新啟動應用程式。"
    } else {
        "Unable to open settings. Please restart the app."
    }

    fun toastLoadImageFailed(zh: Boolean): String = if (zh) {
        "無法載入所選相片。"
    } else {
        "Could not load the selected image."
    }

    fun toastImageEmpty(zh: Boolean): String = if (zh) {
        "所選相片為空。"
    } else {
        "The selected image is empty."
    }

    fun toastImageUnreadable(zh: Boolean): String = if (zh) {
        "無法讀取所選相片。"
    } else {
        "Could not read the selected image."
    }

    // ---------------------------------------------------------------------
    // SettingsActivity
    // ---------------------------------------------------------------------
    fun settingsTitle(zh: Boolean): String = if (zh) "設定" else "Settings"
    fun deviceSectionTitle(zh: Boolean): String = if (zh) "連線與裝置" else "Connection & Device"
    fun targetDeviceDesc(zh: Boolean): String = if (zh) "目標眼鏡裝置" else "Target glasses device"
    fun rayNeoIpHint(zh: Boolean): String = if (zh) "RayNeo IP（供連接／安裝使用）" else "RayNeo IP (for connect/install)"
    fun rokidConfigTitle(zh: Boolean): String = if (zh) "ROKID 設定" else "ROKID CONFIGURATION"
    fun snLicenseLabel(zh: Boolean): String = if (zh) "SN 授權檔 (.lc)" else "SN License File (.lc)"
    fun pickSnLicenseButton(zh: Boolean): String = if (zh) "選擇 SN 授權檔 (.lc)" else "Select SN License (.lc)"
    fun noFileSelected(zh: Boolean): String = if (zh) "未選擇檔案" else "No file selected"
    fun clientSecretHint(zh: Boolean): String = if (zh) "用戶端密鑰" else "Client Secret"

    fun aiApiSectionTitle(zh: Boolean): String = if (zh) "AI 與語言" else "AI & Language"
    fun apiUrlHint(zh: Boolean): String = if (zh) "API 網址" else "API URL"
    fun apiKeyHint(zh: Boolean): String = if (zh) "API 金鑰" else "API Key"
    fun apiSaveButton(zh: Boolean): String = if (zh) "儲存 API 設定" else "Save API"
    fun apiSaveDesc(zh: Boolean): String = if (zh) {
        "儲存 AI API 網址及金鑰並檢查連線"
    } else {
        "Save AI API URL and key and check connectivity"
    }
    fun apiStatusNotChecked(zh: Boolean): String = if (zh) {
        "API 狀態：尚未檢查（點擊「儲存 API 設定」以測試）"
    } else {
        "API status: not checked (tap Save API to test)"
    }
    fun apiStatusMissing(zh: Boolean): String = if (zh) {
        "API 狀態：缺少 API 網址或金鑰"
    } else {
        "API status: missing API URL or API key"
    }
    fun apiStatusChecking(zh: Boolean): String = if (zh) {
        "API 狀態：正在檢查連線..."
    } else {
        "API status: checking connectivity..."
    }
    fun apiStatusOnline(zh: Boolean, httpCode: Int): String = if (zh) {
        "API 狀態：在線（HTTP $httpCode）"
    } else {
        "API status: online (HTTP $httpCode)"
    }
    fun apiStatusOfflineHttp(zh: Boolean, httpCode: Int): String = if (zh) {
        "API 狀態：離線（HTTP $httpCode），請檢查網址、金鑰或網絡"
    } else {
        "API status: offline (HTTP $httpCode). Check URL, key, or network."
    }
    fun apiStatusOfflineError(zh: Boolean, message: String): String = if (zh) {
        "API 狀態：離線（$message）"
    } else {
        "API status: offline ($message)"
    }
    fun toastApiSettingsSaved(zh: Boolean): String = if (zh) "已儲存 API 設定" else "API settings saved"
    fun modelHeader(zh: Boolean): String = if (zh) "模型" else "Model"
    fun aiModelSpinnerDesc(zh: Boolean): String = if (zh) "AI 視覺模型" else "AI vision model"
    fun customModelHint(zh: Boolean): String = if (zh) {
        "自訂模型 ID（例如 gemini-3.8-flash）"
    } else {
        "Custom model ID (e.g. gemini-3.8-flash)"
    }

    fun languageSectionTitle(zh: Boolean): String = if (zh) "語言與文字辨識" else "LANGUAGE & OCR"
    fun uiLanguageLabel(zh: Boolean): String = if (zh) "語言（介面及語音）" else "Language (UI & Speech)"
    fun uiLanguageSpinnerDesc(zh: Boolean): String = if (zh) {
        "應用程式介面及語音語言"
    } else {
        "App interface and speech language"
    }
    fun ocrModelLabel(zh: Boolean): String = if (zh) "文字辨識 (OCR) 模型" else "OCR Model"
    fun ocrModelSpinnerDesc(zh: Boolean): String = if (zh) "文字辨識 OCR 模型" else "Text recognition OCR model"

    fun appearanceSectionTitle(zh: Boolean): String = if (zh) "外觀" else "Appearance"
    fun themeModeLabel(zh: Boolean): String = if (zh) "主題模式" else "Theme mode"
    fun themeModeSpinnerDesc(zh: Boolean): String = if (zh) "應用程式主題模式" else "App theme mode"
    fun themeModeHint(zh: Boolean): String = if (zh) {
        "自動會跟隨手機的淺色／深色模式設定。"
    } else {
        "Auto follows your phone's light/dark mode setting."
    }

    fun themeModeOptions(zh: Boolean): List<Pair<String, String>> = if (zh) {
        listOf(
            "自動（跟隨手機）" to "auto",
            "淺色" to "light",
            "深色" to "dark",
        )
    } else {
        listOf(
            "Auto (follow phone)" to "auto",
            "Light" to "light",
            "Dark" to "dark",
        )
    }

    fun visionSectionTitle(zh: Boolean): String = if (zh) "視覺與障礙物偵測" else "Vision & Obstacle Detection"
    fun detectionModelSectionTitle(zh: Boolean): String = if (zh) "物件偵測模型" else "DETECTION MODEL"
    fun detectionModelSpinnerDesc(zh: Boolean): String = if (zh) "物件偵測模型" else "Object detection model"

    fun perfModeSectionTitle(zh: Boolean): String = if (zh) "效能模式" else "PERFORMANCE MODE"
    fun perfModeSpinnerDesc(zh: Boolean): String = if (zh) "偵測效能模式" else "Detection performance mode"

    fun obstacleSensitivitySectionTitle(zh: Boolean): String = if (zh) {
        "障礙物靈敏度 / 偵測距離"
    } else {
        "OBSTACLE SENSITIVITY / RANGE"
    }

    fun obstacleSensitivityDesc(zh: Boolean): String = if (zh) {
        "障礙物靈敏度（0.5x 至 2.0x）"
    } else {
        "Obstacle sensitivity from 0.5x to 2.0x"
    }

    fun obstacleSensitivityHint(zh: Boolean): String = if (zh) {
        "越低＝非常接近才警告；越高＝較遠距離便提早警告。"
    } else {
        "Lower = warn only when very close; Higher = warn earlier at longer range."
    }

    fun enlargeFilterSectionTitle(zh: Boolean): String = if (zh) {
        "放大檢視濾鏡 / 畫質提升"
    } else {
        "ENLARGE VIEW FILTER / UPSCALE"
    }

    fun enlargeFilterSpinnerDesc(zh: Boolean): String = if (zh) {
        "放大檢視濾鏡與畫質提升模式"
    } else {
        "Enlarge view color filter and upscale mode"
    }

    fun enlargeFilterHint(zh: Boolean): String = if (zh) {
        "銳利化可提升細節；高對比／反轉顏色／黑底黃字有助低視能閱讀。"
    } else {
        "Sharpen boosts detail; High Contrast / Invert / Yellow on Black aid low-vision reading."
    }

    fun wakeWordSectionTitle(zh: Boolean): String = if (zh) "免提喚醒詞" else "HANDS-FREE WAKE WORD"
    fun swWakeWord(zh: Boolean): String = if (zh) {
        "聆聽「Hey Glass」/「你好眼鏡」"
    } else {
        "Listen for \"Hey Glass\" / \"你好眼鏡\""
    }

    fun wakeWordHint(zh: Boolean): String = if (zh) {
        "連接後自動聆聽喚醒詞，朗讀時會自動暫停。"
    } else {
        "Automatically listens for wake phrase when connected and pauses while speaking."
    }

    fun accessibilitySectionTitle(zh: Boolean): String = if (zh) "語音與無障礙" else "Speech & Accessibility"
    fun speechSpeedHeader(zh: Boolean): String = if (zh) "語速" else "SPEECH SPEED"
    fun speechSpeedDesc(zh: Boolean): String = if (zh) {
        "語速（0.8x 至 2.0x）"
    } else {
        "Speech speed from 0.8x to 2.0x"
    }

    fun voiceGenderTitle(zh: Boolean): String = if (zh) "語音聲音" else "SPEECH VOICE"
    fun voiceGenderSpinnerDesc(zh: Boolean): String = if (zh) "語音聲音性別" else "Speech voice gender"
    fun verbosityHeader(zh: Boolean): String = if (zh) "回應詳細程度" else "RESPONSE DETAIL"
    fun verbositySpinnerDesc(zh: Boolean): String = if (zh) "回應詳細程度" else "Response verbosity level"

    fun swEarcons(zh: Boolean): String = if (zh) {
        "提示音效（拍攝及聆聽提示音）"
    } else {
        "Audio earcons (capture and listening chimes)"
    }

    fun swVolumeShortcuts(zh: Boolean): String = if (zh) {
        "實體按鍵捷徑（音量＋：語音提問，音量－：描述環境，長按：障礙物偵測）"
    } else {
        "Hardware button shortcuts (Volume Up: Voice, Volume Down: Describe, Long-press: Obstacle)"
    }

    fun swAutoConnect(zh: Boolean): String = if (zh) {
        "啟動時自動連接（略過按「連接」）"
    } else {
        "Auto-connect on launch (skip tapping Connect)"
    }

    fun swDocFraming(zh: Boolean): String = if (zh) {
        "文件對位語音引導（朗讀文字、鈔票及到期日前）"
    } else {
        "Audio document framing guide (before Read Text, Banknote, Expiry)"
    }

    fun safetyPowerSectionTitle(zh: Boolean): String = if (zh) "安全、省電與相機" else "Safety, Power & Camera"

    fun swOfflineFallback(zh: Boolean): String = if (zh) {
        "自動離線後備（斷網時改用裝置端偵測及 OCR）"
    } else {
        "Auto-offline fallback (use on-device detection and OCR if network drops)"
    }

    fun swPowerSaver(zh: Boolean): String = if (zh) {
        "靜止省電模式（站立不動時降低偵測頻率）"
    } else {
        "Stillness power-saver (reduce check rate while standing still)"
    }

    fun swQuietObstacle(zh: Boolean): String = if (zh) {
        "靜音／純震動障礙物提示（提示音及震動，不朗讀）"
    } else {
        "Quiet / haptic-only obstacle alerts (beeps & vibration, no speech)"
    }

    fun userHeightHeader(zh: Boolean): String = if (zh) {
        "身高（厘米，用於距離校正）"
    } else {
        "Your height (cm, for distance calibration)"
    }

    fun userHeightDesc(zh: Boolean): String = if (zh) {
        "輸入你的身高（100 至 220 厘米）以校正距離估算"
    } else {
        "Enter your height from 100 to 220 centimetres for distance calibration"
    }

    fun cameraPositionHeader(zh: Boolean): String = if (zh) {
        "相機位置"
    } else {
        "Camera position"
    }

    fun cameraPositionDesc(zh: Boolean): String = if (zh) {
        "選擇自動、手機放胸前或配戴智能眼鏡"
    } else {
        "Choose auto, phone held at chest, or smart glasses"
    }

    fun cameraPitchOffsetHeader(zh: Boolean): String = if (zh) {
        "鏡頭傾斜補償（度）"
    } else {
        "Camera tilt offset (°)"
    }

    fun cameraPitchOffsetDesc(zh: Boolean): String = if (zh) {
        "輸入 -30 至 30 度作為鏡頭安裝傾斜補償"
    } else {
        "Enter minus 30 to 30 degrees to adjust camera mount tilt relative to the motion sensor"
    }

    fun backendSectionTitle(zh: Boolean): String = if (zh) "後端狀態" else "BACKEND STATUS"
    fun saveSettingsButton(zh: Boolean): String = if (zh) "儲存設定" else "Save Settings"
    fun saveSettingsDesc(zh: Boolean): String = if (zh) {
        "儲存所有視障助手設定"
    } else {
        "Save all Blind Helper settings"
    }

    fun formatSpeechRateLabel(value: Float, zh: Boolean): String {
        val rounded = (value * 10f).roundToInt() / 10f
        val label = if (zh) {
            when {
                rounded < 1.0f -> "慢"
                rounded >= 1.6f -> "極快"
                rounded >= 1.2f -> "快"
                else -> "一般"
            }
        } else {
            when {
                rounded < 1.0f -> "Slow"
                rounded >= 1.6f -> "Very Fast"
                rounded >= 1.2f -> "Fast"
                else -> "Normal"
            }
        }
        return "$label (${"%.1f".format(Locale.US, rounded)}x)"
    }

    fun formatSensitivityLabel(value: Float, zh: Boolean): String {
        val label = if (zh) {
            when {
                value < 0.9f -> "保守 — 較近才提示"
                value > 1.2f -> "靈敏 — 較早提示"
                else -> "一般"
            }
        } else {
            when {
                value < 0.9f -> "Conservative — closer alerts"
                value > 1.2f -> "Sensitive — earlier alerts"
                else -> "Normal"
            }
        }
        return "$label (${"%.1f".format(Locale.US, value)}x)"
    }

    // ---------------------------------------------------------------------
    // Spinner options (display label, persisted raw value)
    // ---------------------------------------------------------------------
    fun uiLanguageOptions(): List<Pair<String, String>> = listOf(
        "English" to "en",
        "繁體中文 (香港)" to "zh",
    )

    fun modelOptions(zh: Boolean): List<Pair<String, String>> = listOf(
        "gemini-2.5-flash-lite" to "gemini-2.5-flash-lite",
        "gemini-2.5-flash" to "gemini-2.5-flash",
        "gemini-3.8-flash" to "gemini-3.8-flash",
        "gpt-4.1-mini" to "gpt-4.1-mini",
        "gpt-4o-mini" to "gpt-4o-mini",
        "qwen-vl" to "qwen-vl",
        (if (zh) "自訂" else "Custom") to "Custom",
    )

    fun voiceGenderOptions(zh: Boolean): List<Pair<String, String>> = if (zh) {
        listOf(
            "女聲" to "female",
            "男聲" to "male",
        )
    } else {
        listOf(
            "Female" to "female",
            "Male" to "male",
        )
    }

    fun ocrModelOptions(zh: Boolean): List<Pair<String, String>> = if (zh) {
        listOf(
            "hybrid（自動混合）" to "hybrid",
            "mlkit-zh（ML Kit 離線中文）" to "mlkit-zh",
            "mlkit-en（ML Kit 離線英文）" to "mlkit-en",
            "vision-ai（雲端視覺 AI）" to "vision-ai",
        )
    } else {
        listOf(
            "hybrid" to "hybrid",
            "mlkit-zh (ML Kit offline zh)" to "mlkit-zh",
            "mlkit-en (ML Kit offline en)" to "mlkit-en",
            "vision-ai (Vision AI online)" to "vision-ai",
        )
    }

    fun detectionModelOptions(zh: Boolean): List<Pair<String, String>> = if (zh) {
        listOf(
            "hybrid（YOLO + 雲端 AI）" to "hybrid",
            "yolo（裝置端 YOLOv8n 離線）" to "yolo",
            "mlkit（裝置端 ML Kit 離線）" to "mlkit",
            "ai（雲端視覺 AI）" to "ai",
        )
    } else {
        listOf(
            "hybrid (YOLO + Cloud AI)" to "hybrid",
            "yolo (On-device YOLOv8n offline)" to "yolo",
            "mlkit (On-device ML Kit offline)" to "mlkit",
            "ai (Vision AI online)" to "ai",
        )
    }

    fun perfModeOptions(zh: Boolean): List<Pair<String, String>> = if (zh) {
        listOf(
            "快速（Lite0 INT8 + 深度）" to "fast_depth",
            "平衡（Lite2 INT8 + 深度）" to "balanced",
            "高準確度（70 類開放詞彙 320px + 深度）" to "high_accuracy",
        )
    } else {
        listOf(
            "Fast (Lite0 INT8 + Depth)" to "fast_depth",
            "Balanced (Lite2 INT8 + Depth)" to "balanced",
            "High Accuracy (70-Class Open-Vocab 320px + Depth)" to "high_accuracy",
        )
    }

    fun enlargeFilterOptions(zh: Boolean): List<Pair<String, String>> = if (zh) {
        listOf(
            "銳利化（增強放大）" to "sharpen",
            "一般" to "normal",
            "高對比" to "high_contrast",
            "反轉顏色" to "invert",
            "黑底黃字（低視能）" to "yellow_on_black",
        )
    } else {
        listOf(
            "Sharpen (Enhanced Upscale)" to "sharpen",
            "Normal" to "normal",
            "High Contrast" to "high_contrast",
            "Invert Colors" to "invert",
            "Yellow on Black (Low Vision)" to "yellow_on_black",
        )
    }

    fun verbosityOptions(zh: Boolean): List<Pair<String, String>> = if (zh) {
        listOf(
            "簡短（快速精簡）" to "brief",
            "一般（1–2 句）" to "normal",
            "詳細（完整環境描述）" to "detailed",
        )
    } else {
        listOf(
            "Brief (Short & fast)" to "brief",
            "Normal (1-2 sentences)" to "normal",
            "Detailed (Full layout)" to "detailed",
        )
    }

    fun cameraPositionOptions(zh: Boolean): List<Pair<String, String>> = if (zh) {
        listOf(
            "自動（模擬器用手機、眼鏡裝置用眼鏡）" to "auto",
            "手機放胸前" to "phone_chest",
            "智能眼鏡" to "glasses",
        )
    } else {
        listOf(
            "Auto (phone in simulator, glasses on devices)" to "auto",
            "Phone held at chest" to "phone_chest",
            "Smart glasses" to "glasses",
        )
    }

    // ---------------------------------------------------------------------
    // SettingsActivity toasts
    // ---------------------------------------------------------------------
    fun toastSettingsLayoutError(zh: Boolean): String = if (zh) {
        "設定介面載入錯誤"
    } else {
        "Settings layout error"
    }

    fun toastEnterCustomModel(zh: Boolean): String = if (zh) {
        "請輸入自訂模型名稱"
    } else {
        "Please enter a custom model name"
    }

    fun toastSettingsSaved(zh: Boolean): String = if (zh) {
        "設定已成功儲存"
    } else {
        "Settings saved successfully"
    }

    fun toastSettingsSaveFailed(zh: Boolean): String = if (zh) {
        "儲存設定失敗"
    } else {
        "Failed to save settings"
    }
}

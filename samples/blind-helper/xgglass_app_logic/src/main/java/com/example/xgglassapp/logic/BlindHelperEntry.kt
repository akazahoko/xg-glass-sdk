package com.example.xgglassapp.logic

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.xgglass.appcontract.AIApiSettings
import com.xgglass.appcontract.UniversalAppContext
import com.xgglass.appcontract.UniversalAppEntrySimple
import com.xgglass.appcontract.UniversalCommand
import com.xgglass.appcontract.UserSettingField
import com.xgglass.appcontract.UserSettingInputType
import com.xgglass.core.DetectionModel
import com.xgglass.core.DetectionOptions
import com.xgglass.core.AudioSource
import com.xgglass.core.CaptureOptions
import com.xgglass.core.CapturedImage
import com.xgglass.core.DisplayImage
import com.xgglass.core.DisplayImageOptions
import com.xgglass.core.DisplayOptions
import com.xgglass.core.GlassesModel
import com.xgglass.core.ImageEncoding
import com.xgglass.core.ImageScaleMode
import com.xgglass.core.OcrModel
import com.xgglass.core.OcrOptions
import com.xgglass.core.PlayAudioOptions
import com.xgglass.core.VideoStreamOptions
import com.xgglass.core.VideoStreamSession
import com.xgglass.core.android.VisionAiClient
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

    @Volatile
    private var obstacleState = ObstacleModeState.IDLE
    private val obstacleStateMutex = Mutex()
    @Volatile
    private var obstacleJob: Job? = null
    @Volatile
    private var activeVideoSession: VideoStreamSession? = null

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
                key = KEY_OCR_MODEL,
                label = "OCR Model",
                hint = "Select OCR backend",
                defaultValue = "hybrid",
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
            askVoiceCommand(),
            startObstacleModeCommand(),
            stopObstacleModeCommand(),
        )
    }

    fun isObstacleModeRunning(): Boolean =
        obstacleState == ObstacleModeState.RUNNING

    private fun isObstacleModeActive(): Boolean =
        obstacleState == ObstacleModeState.RUNNING ||
            obstacleState == ObstacleModeState.STARTING ||
            obstacleState == ObstacleModeState.STOPPING

    suspend fun onTap(ctx: UniversalAppContext, count: Int): Result<Unit> {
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

    private suspend fun speakOnly(ctx: UniversalAppContext, text: String) {
        ctx.log("AI output: $text")
        ctx.log(text)
        if (ctx.client.capabilities.canPlayAudioBytes) {
            val synth = MultilingualTts.synthesizeToWav(text)
            if (synth.isSuccess) {
                val res = synth.getOrThrow()
                ctx.log("TTS (${res.voiceDescription}, ${res.wavBytes.size} bytes)")
                val played = ctx.client.playAudio(
                    AudioSource.RawBytes(res.wavBytes),
                    PlayAudioOptions(interrupt = true),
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

            val direct = MultilingualTts.speakDirectly(text)
            if (direct.isSuccess) {
                ctx.log("TTS direct (${direct.getOrNull()})")
                return
            } else {
                ctx.log("TTS direct fallback warning: ${direct.exceptionOrNull()?.message ?: "unknown"}")
            }
        }

        if (ctx.client.capabilities.canPlayTts) {
            ctx.client.playAudio(AudioSource.Tts(text), PlayAudioOptions(interrupt = true))
                .onFailure { err ->
                    ctx.log("TTS warning: ${err.message ?: err::class.simpleName}")
                }
        }
    }

    private suspend fun announce(ctx: UniversalAppContext, text: String) {
        if (ctx.client.capabilities.canDisplayText) {
            ctx.client.display(text, DisplayOptions())
        }
        MultilingualTts.applyLanguage(modelLanguage(ctx.settings))
        speakOnly(ctx, text)
    }

    private suspend fun speakWelcome(ctx: UniversalAppContext) {
        MultilingualTts.applyLanguage(modelLanguage(ctx.settings))
        announce(ctx, "歡迎使用視障輔助功能。")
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
            announce(ctx, message)
            return Result.success(Unit)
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
        return ctx.client.capturePhoto(CaptureOptions())
    }

    private fun describeSceneCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "describe_scene"
        override val title: String = "Describe Scene"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            if (!ctx.client.capabilities.canCapturePhoto) {
                return Result.failure(IllegalStateException("describe_scene: selected device cannot capture photos"))
            }

            ctx.log("describe_scene: capturing photo")
            val image = captureOrTestPhoto(ctx).getOrElse { error ->
                ctx.log("describe_scene: failed: ${error.message ?: error::class.simpleName}")
                return Result.failure(error)
            }
            ctx.onCapturedImage?.invoke(image)

            val kb = (image.jpegBytes.size + 1023) / 1024
            val language = modelLanguage(ctx.settings)
            val cantonese = LanguageHelper.isCantoneseModelLanguage(language)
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

            val systemPrompt = if (cantonese) {
                "你係一對智能眼鏡入面嘅視障輔助助手。請用自然香港廣東話（繁體中文）簡潔清晰咁回答，唔好用任何 markdown 符號或者項目符號，以安全為先。"
            } else {
                "You are an assistive guide inside smart glasses for a blind user. Be concise, clear, and safety-focused. Do not use markdown or bullet symbols."
            }
            val userPrompt = if (cantonese) {
                "用一至兩句短句子描述我前面見到嘅嘢，講出主要物件、位置同任何障礙物。"
            } else {
                "Describe what is in front of me in 1 to 2 short sentences. Mention the main objects, layout, and any obstacles."
            }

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
                    announce(ctx, res.text)
                    Result.success(Unit)
                },
                onFailure = { error ->
                    ctx.log("describe_scene: AI failed: ${error.message ?: error::class.simpleName}")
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
            "vision-ai", "vision_ai", "ai", "llm", "online" -> DetectionModel.VISION_AI
            "hybrid" -> DetectionModel.HYBRID
            else -> DetectionModel.MLKIT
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

    private fun readTextCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "read_text"
        override val title: String = "Read Text"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            if (!ctx.client.capabilities.canCapturePhoto) {
                return Result.failure(IllegalStateException("read_text: selected device cannot capture photos"))
            }

            ctx.log("read_text: capturing photo")
            val image = captureOrTestPhoto(ctx).getOrElse { error ->
                ctx.log("read_text: failed: ${error.message ?: error::class.simpleName}")
                return Result.failure(error)
            }
            ctx.onCapturedImage?.invoke(image)

            val kb = (image.jpegBytes.size + 1023) / 1024
            val language = modelLanguage(ctx.settings)
            val cantonese = LanguageHelper.isCantoneseModelLanguage(language)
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
                        if (ctx.client.capabilities.canDisplayText) {
                            ctx.client.display(
                                "[OCR: $sourceBadge · ${ocr.language} · ${elapsed} ms]\n${ocr.text}",
                                DisplayOptions(),
                            )
                        }
                        speakOnly(ctx, ocr.text)
                    }
                    Result.success(Unit)
                },
                onFailure = { error ->
                    ctx.log("read_text: OCR failed ($selectedOcrModel): ${error.message ?: error::class.simpleName}")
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

    private suspend fun cropCenterAndUpscale(
        jpegBytes: ByteArray,
        cropFraction: Float = 0.45f,
        targetWidth: Int = 640,
    ): ByteArray? = withContext(Dispatchers.Default) {
        val original = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
            ?: return@withContext null
        try {
            val cropW = (original.width * cropFraction).toInt().coerceIn(1, original.width)
            val cropH = (original.height * cropFraction).toInt().coerceIn(1, original.height)
            val startX = ((original.width - cropW) / 2).coerceAtLeast(0)
            val startY = ((original.height - cropH) / 2).coerceAtLeast(0)

            val cropped = Bitmap.createBitmap(original, startX, startY, cropW, cropH)
            try {
                val scale = targetWidth.toFloat() / cropW.coerceAtLeast(1).toFloat()
                val outW = targetWidth.coerceAtLeast(1)
                val outH = (cropH * scale).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(cropped, outW, outH, true)
                try {
                    ByteArrayOutputStream().use { out ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
                        out.toByteArray()
                    }
                } finally {
                    if (scaled !== cropped) scaled.recycle()
                }
            } finally {
                if (cropped !== original) cropped.recycle()
            }
        } finally {
            original.recycle()
        }
    }

    private fun enlargeViewCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "enlarge_view"
        override val title: String = "Enlarge View (2.2x)"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            if (!ctx.client.capabilities.canCapturePhoto) {
                return Result.failure(IllegalStateException("enlarge_view: selected device cannot capture photos"))
            }

            ctx.log("enlarge_view: capturing photo")
            val image = captureOrTestPhoto(ctx).getOrElse { error ->
                ctx.log("enlarge_view: failed: ${error.message ?: error::class.simpleName}")
                return Result.failure(error)
            }
            ctx.onCapturedImage?.invoke(image)

            val enlargedBytes = cropCenterAndUpscale(image.jpegBytes)
                ?: return Result.failure(IllegalStateException("enlarge_view: failed to decode image"))

            if (ctx.client.capabilities.canDisplayImages) {
                ctx.client.displayImage(
                    DisplayImage(bytes = enlargedBytes, encoding = ImageEncoding.JPEG),
                    DisplayImageOptions(scaleMode = ImageScaleMode.FIT),
                )
            }
            ctx.log("enlarge_view: displayed 2.2x center crop (${enlargedBytes.size / 1024} KB)")

            val language = modelLanguage(ctx.settings)
            val cantonese = LanguageHelper.isCantoneseModelLanguage(language)
            val config = buildAiConfig(ctx.settings)
            if (config.apiKey.isBlank()) {
                val msg = if (cantonese) {
                    "已經放大畫面中央 2.2 倍並顯示。"
                } else {
                    "Enlarged center view displayed at 2.2x zoom."
                }
                speakOnly(ctx, msg)
                return Result.success(Unit)
            }

            val systemPrompt = if (cantonese) {
                "你係智能眼鏡入面嘅放大鏡輔助助手。請用自然香港廣東話（繁體中文）簡潔描述呢張放大咗嘅畫面中央細節或者文字，唔好用 markdown 符號，限一至兩句。"
            } else {
                "You are a magnifier assistant inside smart glasses for a low-vision user. Briefly describe the zoomed-in center object, details, or any visible text in 1 to 2 sentences. Do not use markdown symbols."
            }
            val userPrompt = if (cantonese) {
                "呢張係畫面中央放大 2.2 倍嘅相。請講出主要細節或者文字。"
            } else {
                "This is a 2.2x enlarged crop of the center view. Describe the key details or any visible text."
            }

            ctx.log("enlarge_view: calling AI...")
            val result = VisionAiClient.analyzeImage(
                config = config,
                jpegBytes = enlargedBytes,
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                maxTokens = 1024,
                detail = "high",
            )
            return result.fold(
                onSuccess = { res ->
                    ctx.log("enlarge_view: AI ${res.latencyMs} ms (${res.resolvedModel})")
                    speakOnly(ctx, res.text)
                    Result.success(Unit)
                },
                onFailure = { error ->
                    ctx.log("enlarge_view: AI failed: ${error.message ?: error::class.simpleName}")
                    val fallback = if (cantonese) {
                        "已經放大畫面中央 2.2 倍並顯示，但 AI 描述失敗。"
                    } else {
                        "Enlarged center view displayed at 2.2x zoom, but AI description failed."
                    }
                    speakOnly(ctx, fallback)
                    Result.success(Unit)
                },
            )
        }
    }

    private fun askVoiceCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "ask_voice"
        override val title: String = "Ask Question (Voice)"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            val language = modelLanguage(ctx.settings)
            val cantonese = LanguageHelper.isCantoneseModelLanguage(language)
            val prompt = if (cantonese) "請講。" else "Listening."
            announce(ctx, prompt)

            ctx.log("ask_voice: listening (${LanguageHelper.recognitionLanguage(language)})...")
            val question = VoiceRecognizer.listenOnce(language).getOrElse { err ->
                ctx.log("ask_voice: recognition failed: ${err.message ?: err::class.simpleName}")
                val retryMsg = if (cantonese) {
                    "聽唔到你講嘢，請檢查咪高峰設定再試一次。"
                } else {
                    "I didn't hear a question. Please check microphone access and try again."
                }
                announce(ctx, retryMsg)
                return Result.failure(err)
            }

            val heardMsg = if (cantonese) "聽到：$question" else "Heard: $question"
            ctx.log(heardMsg)
            if (ctx.client.capabilities.canDisplayText) {
                ctx.client.display(heardMsg, DisplayOptions())
            }

            val lower = question.lowercase()
            if (
                lower.contains("stop obstacle") ||
                lower.contains("stop warning") ||
                question.contains("停止障礙") ||
                question.contains("停障礙") ||
                question.contains("關閉障礙")
            ) {
                return stopObstacleModeCommand().run(ctx)
            }
            if (
                lower.contains("start obstacle") ||
                lower.contains("obstacle mode") ||
                question.contains("開障礙") ||
                question.contains("障礙物偵測")
            ) {
                return startObstacleModeCommand().run(ctx)
            }
            if (
                lower.contains("enlarge") ||
                lower.contains("zoom") ||
                question.contains("放大")
            ) {
                return enlargeViewCommand().run(ctx)
            }
            if (
                lower.contains("read text") ||
                lower.contains("read this") ||
                lower.contains("read sign") ||
                question.contains("讀字") ||
                question.contains("讀文字") ||
                question.contains("讀出")
            ) {
                return readTextCommand().run(ctx)
            }

            if (!ctx.client.capabilities.canCapturePhoto) {
                return Result.failure(IllegalStateException("ask_voice: selected device cannot capture photos"))
            }

            ctx.log("ask_voice: capturing photo for Q&A")
            val image = captureOrTestPhoto(ctx).getOrElse { error ->
                ctx.log("ask_voice: capture failed: ${error.message ?: error::class.simpleName}")
                return Result.failure(error)
            }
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

            val systemPrompt = if (cantonese) {
                "你係一對智能眼鏡入面嘅視障輔助助手。請根據相機影到嘅畫面，用自然香港廣東話（繁體中文）簡潔清晰咁回答用戶嘅問題，唔好用 markdown 符號，限一至兩句。"
            } else {
                "You are an assistive guide inside smart glasses for a blind user. Answer the user's question about the camera image concisely in 1 to 2 sentences. Do not use markdown symbols."
            }
            val userPrompt = if (cantonese) {
                "用戶問：「$question」請根據呢張相回答。"
            } else {
                "The user asks: \"$question\". Answer concisely based on this image."
            }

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
                    announce(ctx, res.text)
                    Result.success(Unit)
                },
                onFailure = { error ->
                    ctx.log("ask_voice: AI failed: ${error.message ?: error::class.simpleName}")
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

    private fun startObstacleModeCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "obstacle_start"
        override val title: String = "Start Obstacle Mode"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            if (!ctx.client.capabilities.canStreamVideo) {
                return Result.failure(IllegalStateException("obstacle_start: selected device cannot stream video"))
            }

            val language = modelLanguage(ctx.settings)
            val cantonese = LanguageHelper.isCantoneseModelLanguage(language)
            val config = buildAiConfig(ctx.settings)
            val runScope = ctx.scope ?: CoroutineScope(SupervisorJob() + Dispatchers.Default)

            val alreadyActive = obstacleStateMutex.withLock {
                if (obstacleState == ObstacleModeState.RUNNING ||
                    obstacleState == ObstacleModeState.STARTING ||
                    obstacleState == ObstacleModeState.STOPPING
                ) {
                    true
                } else {
                    obstacleState = ObstacleModeState.STARTING
                    obstacleJob = runScope.launch {
                        val session = ctx.client.startVideoStream(
                            VideoStreamOptions(
                                preferredWidth = 640,
                                preferredHeight = 480,
                                frameRateTier = com.xgglass.core.VideoFrameRateTier.MEDIUM,
                            )
                        ).getOrElse { error ->
                            ctx.log("obstacle_start: failed to start stream: ${error.message ?: error::class.simpleName}")
                            obstacleState = ObstacleModeState.FAILED
                            obstacleJob = null
                            val failureText = if (cantonese) {
                                "障礙物偵測開唔到：${error.message ?: "未知錯誤"}"
                            } else {
                                "Unable to start obstacle mode: ${error.message ?: "unknown error"}"
                            }
                            announce(ctx, failureText)
                            return@launch
                        }

                        activeVideoSession = session
                        obstacleState = ObstacleModeState.RUNNING

                        val latestFrame = AtomicReference<Pair<Long, ByteArray>?>(null)
                        val streamEnded = AtomicReference(false)
                        val collectorJob = launch {
                            try {
                                session.frames.collect { frame ->
                                    if (!frame.endOfStream && frame.bytes.isNotEmpty()) {
                                        latestFrame.set(System.currentTimeMillis() to frame.bytes)
                                    } else if (frame.endOfStream) {
                                        streamEnded.set(true)
                                        ctx.log("obstacle_start: video stream ended")
                                    }
                                }
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (e: Exception) {
                                ctx.log("obstacle_start: frame collector error: ${e.message ?: e::class.simpleName}")
                            } finally {
                                streamEnded.set(true)
                            }
                        }

                val modeStartMs = System.currentTimeMillis()
                var speakJob: Job? = null
                var cloudJob: Job? = null
                var localCheckCount = 0
                var localLatencyTotalMs = 0L
                var localUrgentCount = 0
                var cloudCheckCount = 0
                var cloudLatencyTotalMs = 0L
                var lastCloudStartedAtMs = 0L
                var lastLocalAlert = ""
                var lastLocalAlertAtMs = 0L
                var lastCloudWarning = ""
                var lastCloudWarningAtMs = 0L
                var lastDemoDisplayAtMs = 0L

                val systemPrompt = if (cantonese) {
                    "你係智能眼鏡入面嘅實時行路障礙物助手。只報告你清晰見到、直接擋住前面行路路徑嘅實體障礙物或者環境危險（例如樓梯、路緣、濕滑地面、斑馬線、玻璃門、企或坐喺路中間嘅人、行李袋、單車/車輛）。絕對唔好靠估或者虛構睇唔到嘅車同單車。如果前面條路暢通，或者唔肯定，只回覆「SAFE」。如果有清晰障礙物，只用十個字以內講出物件同方向（前面、左邊、右邊），用廣東話繁體字。"
                } else {
                    "You are a real-time walking obstacle detector inside smart glasses for a blind user. Report only clearly visible physical obstacles or environmental hazards blocking the walking path ahead (stairs, curbs, wet floors, crosswalks, glass doors, person standing/sitting in the way, bags, or clearly visible bikes/vehicles). NEVER guess or invent cars or bikes if not clearly visible. If the path is clear or you are unsure, reply with ONLY SAFE. If there IS a clear obstacle, reply with ONLY a very short warning under 10 words stating the object and direction (ahead, left, right)."
                }
                val userPrompt = if (cantonese) {
                    "檢查呢格畫面有冇清晰擋路嘅障礙物、樓梯、路緣或者人。唔肯定就答 SAFE。"
                } else {
                    "Check this frame for any clearly visible obstacle, stairs, curb, or person blocking the walking path. If unsure or clear, reply SAFE."
                }

                try {
                    val startMsg = if (config.apiKey.isBlank()) {
                        if (cantonese) {
                            "混合障礙物偵測已開啟（本機即時偵測運作中；加入 API 金鑰可啟用雲端樓梯及環境分析）。"
                        } else {
                            "Hybrid obstacle mode started (on-device detection active; add an API key for cloud stairs & context checks)."
                        }
                    } else {
                        if (cantonese) {
                            "混合障礙物偵測已開啟。本機即時偵測同雲端分析已經準備好。"
                        } else {
                            "Hybrid obstacle mode started. On-device alerts and cloud context checks are active."
                        }
                    }
                    announce(ctx, startMsg)

                    while (isActive && !streamEnded.get()) {
                        val frameSample = latestFrame.getAndSet(null)
                        if (frameSample == null) {
                            delay(40L)
                            continue
                        }
                        val frameAgeMs = System.currentTimeMillis() - frameSample.first
                        if (frameAgeMs > 800L) {
                            continue
                        }
                        val frameBytes = frameSample.second

                        ctx.onCapturedImage?.invoke(
                            CapturedImage(jpegBytes = frameBytes, sourceModel = ctx.environment.model)
                        )

                        val loopStart = System.currentTimeMillis()

                        // 1) Fast on-device ML Kit Object Detection (~15-30 FPS, $0 cost, offline)
                        val localResult = OnDeviceObstacleDetector.detect(
                            frameBytes,
                            buildObstacleOptions(ctx.settings),
                            ctx.client,
                            ctx,
                        )
                        localResult.onSuccess { det ->
                            localCheckCount += 1
                            localLatencyTotalMs += det.latencyMs
                            val hazard = det.topHazard
                            if (hazard != null && hazard.isUrgent) {
                                localUrgentCount += 1
                                val now = System.currentTimeMillis()
                                val sameAlert = hazard.message.equals(lastLocalAlert, ignoreCase = true)
                                val cooldownMs = if (sameAlert) 2_500L else 1_200L
                                if (now - lastLocalAlertAtMs >= cooldownMs) {
                                    lastLocalAlert = hazard.message
                                    lastLocalAlertAtMs = now
                                    OnDeviceObstacleDetector.vibrateUrgent()
                                    ctx.log(
                                        "Local obstacle (${det.latencyMs} ms, area=${(hazard.areaRatio * 100).toInt()}%, ${hazard.rawLabel}): ${hazard.message}"
                                    )
                                    if (ctx.client.capabilities.canDisplayText) {
                                        ctx.client.display(
                                            "LOCAL (${det.latencyMs} ms): ${hazard.message}",
                                            DisplayOptions(),
                                        )
                                    }
                                    if (speakJob?.isActive != true) {
                                        speakJob = launch {
                                            speakOnly(ctx, hazard.message)
                                        }
                                    }
                                }
                            } else if (config.apiKey.isBlank()) {
                                val now = System.currentTimeMillis()
                                if (now - lastDemoDisplayAtMs >= 1_500L) {
                                    lastDemoDisplayAtMs = now
                                    if (ctx.client.capabilities.canDisplayText) {
                                        val statusText = if (cantonese) {
                                            "本機安全 (${det.latencyMs} ms, ${det.objectCount} 物件)"
                                        } else {
                                            "Local clear (${det.latencyMs} ms, ${det.objectCount} obj)"
                                        }
                                        ctx.client.display(statusText, DisplayOptions())
                                    }
                                }
                            }
                        }

                        // 2) Background Cloud VLM context check every ~3.5s for stairs, curbs, wet floors
                        val now = System.currentTimeMillis()
                        if (config.apiKey.isNotBlank() &&
                            cloudJob?.isActive != true &&
                            now - lastCloudStartedAtMs >= 3_500L
                        ) {
                            lastCloudStartedAtMs = now
                            cloudJob = launch {
                                val result = VisionAiClient.analyzeImage(
                                    config = config,
                                    jpegBytes = frameBytes,
                                    systemPrompt = systemPrompt,
                                    userPrompt = userPrompt,
                                    maxTokens = 512,
                                    detail = "low",
                                    maxWidth = 384,
                                )
                                result.fold(
                                    onSuccess = { res ->
                                        cloudCheckCount += 1
                                        cloudLatencyTotalMs += res.latencyMs
                                        val answer = res.text.trim()
                                        val isSafe = answer.equals("SAFE", ignoreCase = true) ||
                                            answer.startsWith("SAFE", ignoreCase = true) ||
                                            answer == "安全"
                                        ctx.log("Cloud VLM #$cloudCheckCount (${res.latencyMs} ms, ${res.resolvedModel}): $answer")

                                        val currentNow = System.currentTimeMillis()
                                        val recentLocalAlert = (currentNow - lastLocalAlertAtMs) < 1_500L
                                        if (isSafe) {
                                            if (!recentLocalAlert && ctx.client.capabilities.canDisplayText) {
                                                val avgLocal = if (localCheckCount > 0) localLatencyTotalMs / localCheckCount else 0L
                                                val clearText = if (cantonese) {
                                                    "前方安全 (本機 ${avgLocal}ms / 雲端 ${res.latencyMs}ms)"
                                                } else {
                                                    "Path clear (Local ${avgLocal}ms / Cloud ${res.latencyMs}ms)"
                                                }
                                                ctx.client.display(clearText, DisplayOptions())
                                            }
                                        } else {
                                            val isRepeat = answer.equals(lastCloudWarning, ignoreCase = true) &&
                                                (currentNow - lastCloudWarningAtMs) < 5_000L
                                            if (!isRepeat && !recentLocalAlert) {
                                                lastCloudWarning = answer
                                                lastCloudWarningAtMs = currentNow
                                                if (speakJob?.isActive != true) {
                                                    speakJob = launch {
                                                        announce(ctx, answer)
                                                    }
                                                } else {
                                                    ctx.log("Cloud VLM warning (TTS busy): $answer")
                                                }
                                            }
                                        }
                                    },
                                    onFailure = { err ->
                                        ctx.log("Cloud VLM error: ${err.message ?: err::class.simpleName}")
                                    },
                                )
                            }
                        }

                        val elapsed = System.currentTimeMillis() - loopStart
                        if (elapsed < 50L) {
                            delay(50L - elapsed)
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    ctx.log("Obstacle mode error: ${e.message ?: e::class.simpleName}")
                } finally {
                    cloudJob?.cancel()
                    speakJob?.cancel()
                    collectorJob.cancel()
                    withContext(NonCancellable) {
                        runCatching { session.stop() }
                    }
                    OnDeviceObstacleDetector.close()
                    activeVideoSession = null
                    obstacleJob = null
                    obstacleState = ObstacleModeState.IDLE
                    val elapsedMs = (System.currentTimeMillis() - modeStartMs).coerceAtLeast(1L)
                    val elapsedSecTenths = (elapsedMs / 100L) / 10.0
                    if (localCheckCount > 0 || cloudCheckCount > 0) {
                        val localFpsTenths = ((localCheckCount * 10_000L) / elapsedMs) / 10.0
                        val avgLocalMs = if (localCheckCount > 0) localLatencyTotalMs / localCheckCount else 0L
                        val avgCloudMs = if (cloudCheckCount > 0) cloudLatencyTotalMs / cloudCheckCount else 0L
                        ctx.log(
                            "Hybrid obstacle summary (${elapsedSecTenths}s): " +
                                "Local=$localCheckCount checks (~${localFpsTenths} FPS, avg ${avgLocalMs} ms, $localUrgentCount urgent), " +
                                "Cloud=$cloudCheckCount checks (avg ${avgCloudMs} ms)"
                        )
                    }
                }
            }
                false
            }
            }

            if (alreadyActive) {
            val alreadyMsg = if (cantonese) {
                "障礙物偵測已經開啟緊。"
            } else {
                "Obstacle mode is already running."
            }
            announce(ctx, alreadyMsg)
            }
            return Result.success(Unit)
        }
    }

    private fun stopObstacleModeCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "obstacle_stop"
        override val title: String = "Stop Obstacle Mode"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            val language = modelLanguage(ctx.settings)
            val cantonese = LanguageHelper.isCantoneseModelLanguage(language)
            val stopped = obstacleStateMutex.withLock {
                val job = obstacleJob
                if (obstacleState == ObstacleModeState.IDLE ||
                    obstacleState == ObstacleModeState.FAILED ||
                    obstacleState == ObstacleModeState.STOPPING ||
                    job == null
                ) {
                    false
                } else {
                    obstacleState = ObstacleModeState.STOPPING
                    job.cancel()
                    job.join()
                    activeVideoSession = null
                    obstacleJob = null
                    obstacleState = ObstacleModeState.IDLE
                    true
                }
            }

            if (!stopped) {
                val msg = if (cantonese) {
                    "障礙物偵測未開啟。"
                } else {
                    "Obstacle mode is not running."
                }
                announce(ctx, msg)
                return Result.success(Unit)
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

    companion object {
        const val KEY_LANGUAGE = "blind_helper_language"
        const val KEY_OCR_MODEL = "blind_helper_ocr_model"
        const val KEY_DETECTION_MODEL = "blind_helper_detection_model"
    }
}

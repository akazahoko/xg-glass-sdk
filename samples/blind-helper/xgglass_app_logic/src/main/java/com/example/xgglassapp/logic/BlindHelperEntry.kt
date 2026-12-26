package com.example.xgglassapp.logic

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.xgglass.appcontract.AIApiSettings
import com.xgglass.appcontract.UniversalAppContext
import com.xgglass.appcontract.UniversalAppEntrySimple
import com.xgglass.appcontract.UniversalCommand
import com.xgglass.appcontract.UserSettingField
import com.xgglass.appcontract.UserSettingInputType
import com.xgglass.core.AudioSource
import com.xgglass.core.CaptureOptions
import com.xgglass.core.CapturedImage
import com.xgglass.core.DisplayImage
import com.xgglass.core.DisplayImageOptions
import com.xgglass.core.DisplayOptions
import com.xgglass.core.GlassesModel
import com.xgglass.core.ImageEncoding
import com.xgglass.core.ImageScaleMode
import com.xgglass.core.PlayAudioOptions
import com.xgglass.core.VideoStreamOptions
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

class BlindHelperEntry : UniversalAppEntrySimple {
    override val id: String = "blind_helper"
    override val displayName: String = "Blind Helper"

    @Volatile
    private var obstacleJob: Job? = null

    override fun userSettings(): List<UserSettingField> {
        return AIApiSettings.fields(
            defaultBaseUrl = "https://hkust.azure-api.net/hkust-genai/v1/",
            defaultModel = "gemini-2.5-flash-lite",
        ) + UserSettingField(
            key = KEY_LANGUAGE,
            label = "Language (en / yue)",
            hint = "en for English, yue for Cantonese",
            defaultValue = "en",
            inputType = UserSettingInputType.TEXT,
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

    fun isObstacleModeRunning(): Boolean = obstacleJob?.isActive == true

    suspend fun onTap(ctx: UniversalAppContext, count: Int): Result<Unit> {
        return if (count >= 2) {
            readTextCommand().run(ctx)
        } else {
            describeSceneCommand().run(ctx)
        }
    }

    suspend fun onLongPress(ctx: UniversalAppContext): Result<Unit> {
        return if (isObstacleModeRunning()) {
            stopObstacleModeCommand().run(ctx)
        } else {
            startObstacleModeCommand().run(ctx)
        }
    }

    private fun isCantonese(settings: Map<String, String>): Boolean {
        return when (settings[KEY_LANGUAGE]?.trim()?.lowercase()) {
            "yue", "yue-hk", "zh", "zh-hk", "cantonese", "粵語", "廣東話", "中文" -> true
            else -> false
        }
    }

    private fun buildAiConfig(settings: Map<String, String>): AiClient.AiConfig {
        return AiClient.AiConfig(
            baseUrl = AIApiSettings.baseUrl(settings),
            model = AIApiSettings.model(settings),
            apiKey = AIApiSettings.apiKey(settings),
        )
    }

    private suspend fun speakOnly(ctx: UniversalAppContext, text: String, cantonese: Boolean) {
        ctx.log(text)
        if (ctx.client.capabilities.canPlayAudioBytes) {
            val synth = MultilingualTts.synthesizeToWav(text, cantonese)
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
                if (cantonese && errMsg.contains("not installed", ignoreCase = true)) {
                    ctx.log(
                        "Tip: In Android Settings → Accessibility → Text-to-speech output → ⚙️ → Install voice data → Cantonese (Hong Kong)."
                    )
                }
            }

            val direct = MultilingualTts.speakDirectly(text, cantonese)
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

    private suspend fun announce(ctx: UniversalAppContext, text: String, cantonese: Boolean) {
        if (ctx.client.capabilities.canDisplayText) {
            ctx.client.display(text, DisplayOptions())
        }
        speakOnly(ctx, text, cantonese)
    }

    private fun speakWelcomeCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "speak_welcome"
        override val title: String = "Speak Welcome (Test TTS)"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            val cantonese = isCantonese(ctx.settings)
            val hasApiKey = AIApiSettings.apiKey(ctx.settings).isNotBlank()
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
            announce(ctx, message, cantonese)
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
            val cantonese = isCantonese(ctx.settings)
            val config = buildAiConfig(ctx.settings)
            if (config.apiKey.isBlank()) {
                val demoMessage = if (cantonese) {
                    "已經影咗相（${kb} KB）。示範模式：請喺設定輸入 API 金鑰以啟用真實畫面描述。"
                } else {
                    "Photo captured (${kb} KB). Demo mode: add an API key in AI Settings to enable real scene descriptions."
                }
                announce(ctx, demoMessage, cantonese)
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
            val result = AiClient.analyzeImage(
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
                    announce(ctx, res.text, cantonese)
                    Result.success(Unit)
                },
                onFailure = { error ->
                    ctx.log("describe_scene: AI failed: ${error.message ?: error::class.simpleName}")
                    val errText = if (cantonese) {
                        "唔好意思，AI 連線失敗，請檢查網絡或者 API 設定。"
                    } else {
                        "Sorry, AI request failed. Please check your internet or API settings."
                    }
                    announce(ctx, errText, cantonese)
                    Result.failure(error)
                },
            )
        }
    }

    private fun needsVisionOcrVerification(ocrText: String): Boolean {
        if (ocrText.length > 150) return true
        return SUSPICIOUS_PRICE_REGEX.containsMatchIn(ocrText)
    }

    private fun formatOfflineOcrPreview(ocrText: String, cantonese: Boolean): String {
        if (ocrText.length <= 160) return ocrText
        val preview = ocrText.take(160).trimEnd()
        return if (cantonese) {
            "$preview。文字太長，共 ${ocrText.length} 字，請加入 API 金鑰以啟用 AI 精簡摘要。"
        } else {
            "$preview. Text is ${ocrText.length} characters long; add an API key for a concise AI summary."
        }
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
            val cantonese = isCantonese(ctx.settings)
            val config = buildAiConfig(ctx.settings)

            // Hybrid OCR: 1) Try fast on-device Google ML Kit OCR first (offline & free)
            val ocrStart = System.currentTimeMillis()
            val ocrResult = ctx.client.ocrExtract(image.jpegBytes)
            val ocrMs = System.currentTimeMillis() - ocrStart
            val ocr = ocrResult.getOrNull()
            val ocrText = ocr?.text?.trim().orEmpty()

            if (ocrText.isNotEmpty()) {
                val verifyWithAi = needsVisionOcrVerification(ocrText)
                ctx.log(
                    "read_text: ML Kit OCR $ocrMs ms (lang=${ocr?.language}, ${ocrText.length} chars, verifyWithAi=$verifyWithAi)"
                )

                if (!verifyWithAi) {
                    announce(ctx, ocrText, cantonese)
                    return Result.success(Unit)
                }

                if (config.apiKey.isBlank()) {
                    announce(ctx, formatOfflineOcrPreview(ocrText, cantonese), cantonese)
                    return Result.success(Unit)
                }

                // Long/dense text (>150 chars) or noisy price OCR -> Vision AI verifies prices & summarizes
                val summarySystemPrompt = if (cantonese) {
                    "你係視障人士嘅智能讀字助手。請直接睇相片核對文字同價錢（特別留意 HK$ 銀碼唔好讀錯），用自然香港廣東話（繁體中文）做一個 10 至 15 秒講完嘅精簡重點摘要（例如標題、主要套餐或項目、價錢範圍），唔好用 markdown 符號，最後提醒用戶可以用語音問問題查詢細節。"
                } else {
                    "You are a smart text-reading assistant for a blind user. Inspect the image directly to verify any prices or small text accurately, then give a concise 10 to 15 second spoken summary (title, key items/sets, and price range) without markdown symbols. End by reminding the user they can use Ask Question (Voice) for details."
                }
                val summaryUserPrompt = if (cantonese) {
                    "呢張相片有較多文字或者可能有價錢字體細唔清晰。本機 OCR 初稿參考：${ocrText.take(400)}。請直接以相片為準，核對準確價錢同講出精簡摘要，最後提示用戶可以用「Ask Question」問細節。"
                } else {
                    "This image has dense text or possible OCR price typos. Draft on-device OCR for reference: ${ocrText.take(400)}. Verify prices directly from the image, speak a concise 10-15 second summary, and prompt the user to use Ask Question (Voice) for details."
                }

                ctx.log("read_text: calling Vision AI for price verification & summary...")
                val summaryResult = AiClient.analyzeImage(
                    config = config,
                    jpegBytes = image.jpegBytes,
                    systemPrompt = summarySystemPrompt,
                    userPrompt = summaryUserPrompt,
                    maxTokens = 1024,
                    detail = "high",
                )
                summaryResult.fold(
                    onSuccess = { res ->
                        ctx.log(
                            "read_text: Vision AI summary ${res.latencyMs} ms (${res.resolvedModel}, ${res.compressedBytes / 1024} KB)"
                        )
                        announce(ctx, res.text, cantonese)
                        return Result.success(Unit)
                    },
                    onFailure = { error ->
                        ctx.log("read_text: Vision AI summary failed (${error.message}); falling back to ML Kit preview")
                        announce(ctx, formatOfflineOcrPreview(ocrText, cantonese), cantonese)
                        return Result.success(Unit)
                    },
                )
            }
            ctx.log("read_text: ML Kit returned no text / unsupported ($ocrMs ms); falling back to Vision AI")

            // 2) Fallback to Vision AI when ML Kit finds no text or device doesn't support it
            if (config.apiKey.isBlank()) {
                val demoMessage = if (cantonese) {
                    "已經影咗相（${kb} KB）。本機 OCR 未搵到清晰文字；請喺 AI 設定輸入金鑰以啟用 AI 文字朗讀備援。"
                } else {
                    "Photo captured (${kb} KB). On-device OCR found no clear text. Add an API key in AI Settings to enable Vision AI fallback."
                }
                announce(ctx, demoMessage, cantonese)
                return Result.success(Unit)
            }

            val systemPrompt = if (cantonese) {
                "你係視障人士嘅文字朗讀助手。請用繁體中文同自然廣東話簡潔讀出畫面入面清晰見到嘅文字，唔好用 markdown 符號。"
            } else {
                "You are a text-reading assistant for a blind user. Read visible text concisely and clearly. Do not use markdown symbols."
            }
            val userPrompt = if (cantonese) {
                "請讀出畫面入面所有清晰嘅文字（路牌、標籤、餐牌、螢幕）。如果睇唔到清晰文字，淨係講「畫面入面睇唔到清晰文字。」"
            } else {
                "Read all clearly visible text in this image (signs, labels, menus, screens) concisely. If no readable text is visible, say exactly: No readable text found."
            }

            ctx.log("read_text: calling AI...")
            val result = AiClient.analyzeImage(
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
                        "read_text: AI ${res.latencyMs} ms (${res.resolvedModel}, ${res.compressedBytes / 1024} KB)"
                    )
                    announce(ctx, res.text, cantonese)
                    Result.success(Unit)
                },
                onFailure = { error ->
                    ctx.log("read_text: AI failed: ${error.message ?: error::class.simpleName}")
                    val errText = if (cantonese) {
                        "唔好意思，AI 連線失敗，請檢查網絡或者 API 設定。"
                    } else {
                        "Sorry, AI request failed. Please check your internet or API settings."
                    }
                    announce(ctx, errText, cantonese)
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

            val cantonese = isCantonese(ctx.settings)
            val config = buildAiConfig(ctx.settings)
            if (config.apiKey.isBlank()) {
                val msg = if (cantonese) {
                    "已經放大畫面中央 2.2 倍並顯示。"
                } else {
                    "Enlarged center view displayed at 2.2x zoom."
                }
                speakOnly(ctx, msg, cantonese)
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
            val result = AiClient.analyzeImage(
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
                    speakOnly(ctx, res.text, cantonese)
                    Result.success(Unit)
                },
                onFailure = { error ->
                    ctx.log("enlarge_view: AI failed: ${error.message ?: error::class.simpleName}")
                    val fallback = if (cantonese) {
                        "已經放大畫面中央 2.2 倍並顯示，但 AI 描述失敗。"
                    } else {
                        "Enlarged center view displayed at 2.2x zoom, but AI description failed."
                    }
                    speakOnly(ctx, fallback, cantonese)
                    Result.success(Unit)
                },
            )
        }
    }

    private fun askVoiceCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "ask_voice"
        override val title: String = "Ask Question (Voice)"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            val cantonese = isCantonese(ctx.settings)
            val prompt = if (cantonese) "請講。" else "Listening."
            announce(ctx, prompt, cantonese)

            ctx.log("ask_voice: listening (${if (cantonese) "yue-Hant-HK" else "en-US"})...")
            val question = VoiceRecognizer.listenOnce(cantonese).getOrElse { err ->
                ctx.log("ask_voice: recognition failed: ${err.message ?: err::class.simpleName}")
                val retryMsg = if (cantonese) {
                    "聽唔到你講嘢，請檢查咪高峰設定再試一次。"
                } else {
                    "I didn't hear a question. Please check microphone access and try again."
                }
                announce(ctx, retryMsg, cantonese)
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
                announce(ctx, demoMsg, cantonese)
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
            val result = AiClient.analyzeImage(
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
                    announce(ctx, res.text, cantonese)
                    Result.success(Unit)
                },
                onFailure = { error ->
                    ctx.log("ask_voice: AI failed: ${error.message ?: error::class.simpleName}")
                    val errText = if (cantonese) {
                        "唔好意思，AI 連線失敗，請檢查網絡或者 API 設定。"
                    } else {
                        "Sorry, AI request failed. Please check your internet or API settings."
                    }
                    announce(ctx, errText, cantonese)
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

            val cantonese = isCantonese(ctx.settings)
            if (obstacleJob?.isActive == true) {
                val alreadyMsg = if (cantonese) {
                    "障礙物偵測已經開啟緊。"
                } else {
                    "Obstacle mode is already running."
                }
                announce(ctx, alreadyMsg, cantonese)
                return Result.success(Unit)
            }

            val config = buildAiConfig(ctx.settings)
            val runScope = ctx.scope ?: CoroutineScope(SupervisorJob() + Dispatchers.Default)

            obstacleJob = runScope.launch {
                val session = ctx.client.startVideoStream(VideoStreamOptions()).getOrElse { error ->
                    ctx.log("obstacle_start: failed to start stream: ${error.message ?: error::class.simpleName}")
                    obstacleJob = null
                    return@launch
                }

                val latestFrame = AtomicReference<ByteArray?>(null)
                val collectorJob = launch {
                    try {
                        session.frames.collect { frame ->
                            if (!frame.endOfStream && frame.bytes.isNotEmpty()) {
                                latestFrame.set(frame.bytes)
                            }
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        ctx.log("obstacle_start: frame collector error: ${e.message ?: e::class.simpleName}")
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
                    announce(ctx, startMsg, cantonese)

                    while (isActive) {
                        val frameBytes = latestFrame.getAndSet(null)
                        if (frameBytes == null) {
                            delay(40L)
                            continue
                        }

                        ctx.onCapturedImage?.invoke(
                            CapturedImage(jpegBytes = frameBytes, sourceModel = ctx.environment.model)
                        )

                        val loopStart = System.currentTimeMillis()

                        // 1) Fast on-device ML Kit Object Detection (~15-30 FPS, $0 cost, offline)
                        val localResult = OnDeviceObstacleDetector.detect(frameBytes, cantonese)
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
                                            speakOnly(ctx, hazard.message, cantonese)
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
                                val result = AiClient.analyzeImage(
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
                                                        announce(ctx, answer, cantonese)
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
                    obstacleJob = null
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

            return Result.success(Unit)
        }
    }

    private fun stopObstacleModeCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "obstacle_stop"
        override val title: String = "Stop Obstacle Mode"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            val cantonese = isCantonese(ctx.settings)
            val job = obstacleJob
            if (job == null || !job.isActive) {
                val msg = if (cantonese) {
                    "障礙物偵測未開啟。"
                } else {
                    "Obstacle mode is not running."
                }
                announce(ctx, msg, cantonese)
                return Result.success(Unit)
            }

            job.cancel()
            job.join()
            obstacleJob = null

            val stoppedMsg = if (cantonese) {
                "障礙物偵測已停止。"
            } else {
                "Obstacle mode stopped."
            }
            announce(ctx, stoppedMsg, cantonese)
            return Result.success(Unit)
        }
    }

    companion object {
        const val KEY_LANGUAGE = "blind_helper_language"
        private val SUSPICIOUS_PRICE_REGEX = Regex("""(?i)\b(?:HK[S258]|NK[S$258]|H[A-Z]\$)\s*\d""")
    }
}

package com.example.xgglassapp.logic

import com.xgglass.appcontract.AIApiSettings
import com.xgglass.appcontract.UniversalAppContext
import com.xgglass.appcontract.UniversalAppEntrySimple
import com.xgglass.appcontract.UniversalCommand
import com.xgglass.appcontract.UserSettingField
import com.xgglass.appcontract.UserSettingInputType
import com.xgglass.core.AudioSource
import com.xgglass.core.CaptureOptions
import com.xgglass.core.CapturedImage
import com.xgglass.core.DisplayOptions
import com.xgglass.core.PlayAudioOptions
import com.xgglass.core.VideoStreamOptions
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
            startObstacleModeCommand(),
            stopObstacleModeCommand(),
        )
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

    private suspend fun announce(ctx: UniversalAppContext, text: String, cantonese: Boolean) {
        ctx.log(text)
        if (ctx.client.capabilities.canDisplayText) {
            ctx.client.display(text, DisplayOptions())
        }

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

    private fun describeSceneCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "describe_scene"
        override val title: String = "Describe Scene"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            if (!ctx.client.capabilities.canCapturePhoto) {
                return Result.failure(IllegalStateException("describe_scene: selected device cannot capture photos"))
            }

            ctx.log("describe_scene: capturing photo")
            val image = ctx.client.capturePhoto(CaptureOptions()).getOrElse { error ->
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

    private fun readTextCommand(): UniversalCommand = object : UniversalCommand {
        override val id: String = "read_text"
        override val title: String = "Read Text"

        override suspend fun run(ctx: UniversalAppContext): Result<Unit> {
            if (!ctx.client.capabilities.canCapturePhoto) {
                return Result.failure(IllegalStateException("read_text: selected device cannot capture photos"))
            }

            ctx.log("read_text: capturing photo")
            val image = ctx.client.capturePhoto(CaptureOptions()).getOrElse { error ->
                ctx.log("read_text: failed: ${error.message ?: error::class.simpleName}")
                return Result.failure(error)
            }
            ctx.onCapturedImage?.invoke(image)

            val kb = (image.jpegBytes.size + 1023) / 1024
            val cantonese = isCantonese(ctx.settings)
            val config = buildAiConfig(ctx.settings)
            if (config.apiKey.isBlank()) {
                val demoMessage = if (cantonese) {
                    "已經影咗相（${kb} KB）。示範模式：請喺設定輸入 API 金鑰以啟用真實文字朗讀。"
                } else {
                    "Photo captured (${kb} KB). Demo mode: add an API key in AI Settings to enable real text reading."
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

                var checkCount = 0
                var totalLatencyMs = 0L
                var lastSpokenWarning = ""
                var lastSpokenAtMs = 0L
                var lastDemoLogAtMs = 0L

                val systemPrompt = if (cantonese) {
                    "你係智能眼鏡入面嘅實時障礙物安全助手。只留意即時行路危險（樓梯、級位、路緣、車輛、單車、燈柱、門、牆、障礙物、濕滑地面）。如果前面安全無即時危險，只回覆「SAFE」。如果有危險，只用十個字以內講出危險同方向（左邊、右邊、前面），用廣東話繁體字。"
                } else {
                    "You are a real-time walking hazard detector inside smart glasses for a blind user. Check only for immediate physical walking hazards directly ahead or close to the user (stairs, step down, curbs, vehicles, bikes, poles, doors, walls, obstacles, wet floor). If the path is clear with no immediate hazard, reply with ONLY SAFE. If there IS a hazard, reply with ONLY a very short warning under 10 words stating the hazard and direction (left, right, ahead)."
                }
                val userPrompt = if (cantonese) {
                    "檢查呢格畫面有冇即時障礙物或者危險。"
                } else {
                    "Check this frame for immediate walking hazards."
                }

                try {
                    val startMsg = if (config.apiKey.isBlank()) {
                        if (cantonese) {
                            "障礙物偵測示範模式已開啟。請喺 AI 設定輸入金鑰以啟用真實警告。"
                        } else {
                            "Obstacle mode started in demo mode. Add an API key in AI Settings for AI warnings."
                        }
                    } else {
                        if (cantonese) {
                            "障礙物偵測已開啟。前面有危險我會即刻提醒你。"
                        } else {
                            "Obstacle mode started. I will warn you if there is a hazard ahead."
                        }
                    }
                    announce(ctx, startMsg, cantonese)

                    while (isActive) {
                        val frameBytes = latestFrame.getAndSet(null)
                        if (frameBytes == null) {
                            delay(200L)
                            continue
                        }

                        ctx.onCapturedImage?.invoke(
                            CapturedImage(jpegBytes = frameBytes, sourceModel = ctx.environment.model)
                        )

                        if (config.apiKey.isBlank()) {
                            val now = System.currentTimeMillis()
                            if (now - lastDemoLogAtMs >= 3_000L) {
                                lastDemoLogAtMs = now
                                val kb = frameBytes.size / 1024
                                ctx.log("obstacle_demo: streaming live frame ($kb KB) — add API key for AI checks")
                                if (ctx.client.capabilities.canDisplayText) {
                                    val demoText = if (cantonese) {
                                        "示範模式：串流中 ($kb KB)"
                                    } else {
                                        "Demo mode: streaming ($kb KB)"
                                    }
                                    ctx.client.display(demoText, DisplayOptions())
                                }
                            }
                            delay(1_500L)
                            continue
                        }

                        val loopStart = System.currentTimeMillis()
                        val result = AiClient.analyzeImage(
                            config = config,
                            jpegBytes = frameBytes,
                            systemPrompt = systemPrompt,
                            userPrompt = userPrompt,
                            maxTokens = 512,
                            detail = "low",
                        )

                        result.fold(
                            onSuccess = { res ->
                                checkCount += 1
                                totalLatencyMs += res.latencyMs
                                val answer = res.text.trim()
                                val isSafe = answer.equals("SAFE", ignoreCase = true) ||
                                    answer.startsWith("SAFE", ignoreCase = true) ||
                                    answer == "安全"
                                ctx.log("Obstacle #$checkCount (${res.latencyMs} ms, ${res.resolvedModel}): $answer")

                                if (isSafe) {
                                    if (ctx.client.capabilities.canDisplayText) {
                                        val clearText = if (cantonese) {
                                            "前方安全 (${res.latencyMs} ms)"
                                        } else {
                                            "Path clear (${res.latencyMs} ms)"
                                        }
                                        ctx.client.display(clearText, DisplayOptions())
                                    }
                                } else {
                                    val now = System.currentTimeMillis()
                                    val isRepeat = answer.equals(lastSpokenWarning, ignoreCase = true) &&
                                        (now - lastSpokenAtMs) < 5_000L
                                    if (!isRepeat) {
                                        announce(ctx, answer, cantonese)
                                        lastSpokenWarning = answer
                                        lastSpokenAtMs = now
                                    }
                                }
                            },
                            onFailure = { err ->
                                ctx.log("Obstacle check error: ${err.message ?: err::class.simpleName}")
                                delay(2_500L)
                            },
                        )

                        val elapsed = System.currentTimeMillis() - loopStart
                        if (elapsed < 1_500L) {
                            delay(1_500L - elapsed)
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    ctx.log("Obstacle mode error: ${e.message ?: e::class.simpleName}")
                } finally {
                    collectorJob.cancel()
                    withContext(NonCancellable) {
                        runCatching { session.stop() }
                    }
                    obstacleJob = null
                    if (checkCount > 0) {
                        ctx.log(
                            "Obstacle mode summary: $checkCount checks, avg latency ${totalLatencyMs / checkCount} ms"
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
    }
}

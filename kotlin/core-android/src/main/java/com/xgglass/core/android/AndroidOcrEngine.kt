package com.xgglass.core.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.xgglass.core.BoundingBoxNorm
import com.xgglass.core.GlassesError
import com.xgglass.core.OcrModel
import com.xgglass.core.OcrOptions
import com.xgglass.core.OcrResult
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Shared Android OCR engine supporting offline Google ML Kit (Chinese + Latin / Latin-only),
 * online Vision LLM (OpenAI-compatible `/chat/completions`), and Hybrid mode.
 *
 * Used by Android [com.xgglass.core.GlassesClient] adapters (Simulator, Rokid, RayNeo, INMO, etc.).
 */
object AndroidOcrEngine {
    private val suspiciousPriceRegex = Regex("""(?i)\b(?:HK[S258]|NK[S$258]|H[A-Z]\$)\s*\d""")

    @Volatile
    private var chineseRecognizer: TextRecognizer? = null

    @Volatile
    private var latinRecognizer: TextRecognizer? = null

    private fun getChineseRecognizer(): TextRecognizer {
        chineseRecognizer?.let { return it }
        return synchronized(this) {
            chineseRecognizer ?: TextRecognition
                .getClient(ChineseTextRecognizerOptions.Builder().build())
                .also { chineseRecognizer = it }
        }
    }

    private fun getLatinRecognizer(): TextRecognizer {
        latinRecognizer?.let { return it }
        return synchronized(this) {
            latinRecognizer ?: TextRecognition
                .getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                .also { latinRecognizer = it }
        }
    }

    suspend fun extract(
        data: ByteArray,
        options: OcrOptions = OcrOptions(),
    ): Result<OcrResult> {
        if (data.isEmpty()) {
            return Result.failure(GlassesError.Transport("OCR extraction failed: empty image bytes"))
        }

        return when (options.model) {
            OcrModel.MLKIT_CHINESE -> runMlKit(data, useChinese = true)
            OcrModel.MLKIT_LATIN -> runMlKit(data, useChinese = false)
            OcrModel.VISION_AI -> runVisionAi(data, options, mlKitDraft = null)
            OcrModel.HYBRID -> runHybrid(data, options)
        }
    }

    private suspend fun runHybrid(data: ByteArray, options: OcrOptions): Result<OcrResult> {
        if (options.aiApiKey.isNotBlank() && options.aiBaseUrl.isNotBlank()) {
            // AI-first when online for higher accuracy on signs, Cantonese menus, labels, and handwriting.
            val aiResult = runVisionAi(data, options, mlKitDraft = null)
            if (aiResult.isSuccess) {
                return aiResult
            }
            // Seamless fallback to offline ML Kit if Vision AI fails (network/error).
            val mlKitFallback = runMlKit(data, useChinese = true)
            val mlKit = mlKitFallback.getOrNull()
            val mlKitText = mlKit?.text?.trim().orEmpty()
            return if (mlKitText.isNotEmpty()) {
                val lang = mlKit?.language ?: detectLang(mlKitText)
                val fallbackText = if (mlKitText.length > 160) mlKitText.take(160).trimEnd() else mlKitText
                Result.success(
                    OcrResult(
                        text = fallbackText,
                        language = lang,
                        usedModel = OcrModel.MLKIT_CHINESE,
                        latencyMs = mlKit?.latencyMs,
                    )
                )
            } else {
                aiResult
            }
        }

        // Offline path: ML Kit directly
        val mlKitResult = runMlKit(data, useChinese = true)
        val mlKit = mlKitResult.getOrNull()
        val mlKitText = mlKit?.text?.trim().orEmpty()

        val needsUpgrade = mlKitText.isEmpty() ||
            mlKitText.length > options.maxSummaryChars ||
            suspiciousPriceRegex.containsMatchIn(mlKitText)

        if (!needsUpgrade) {
            return mlKitResult
        }

        return if (mlKitText.isNotEmpty()) {
            val lang = mlKit?.language ?: detectLang(mlKitText)
            val preview = if (mlKitText.length > 160) {
                val cut = mlKitText.take(160).trimEnd()
                if (isCantonese(options.languageHint)) {
                    "$cut。文字共 ${mlKitText.length} 字，加入 API 金鑰可啟用 AI 精簡摘要。"
                } else {
                    "$cut. Text is ${mlKitText.length} chars; add an API key for a concise AI summary."
                }
            } else {
                mlKitText
            }
            Result.success(
                OcrResult(
                    text = preview,
                    language = lang,
                    usedModel = OcrModel.MLKIT_CHINESE,
                    latencyMs = mlKit?.latencyMs,
                )
            )
        } else {
            mlKitResult
        }
    }

    suspend fun detectTextBoxes(data: ByteArray): Result<List<BoundingBoxNorm>> {
        if (data.isEmpty()) {
            return Result.failure(
                GlassesError.Transport("Text box detection failed: empty image bytes")
            )
        }
        val bitmap = withContext(Dispatchers.Default) {
            decodeSampledBitmap(data, maxDim = 640)
        } ?: return Result.failure(
            GlassesError.Transport("Failed to decode image bytes for text box detection")
        )
        val rotationDegrees = AndroidImageProcessor.readExifRotationDegrees(data)
        val recycled = AtomicBoolean(false)
        fun recycleOnce() {
            if (recycled.compareAndSet(false, true)) {
                bitmap.recycle()
            }
        }
        return try {
            val swapDims = rotationDegrees == 90 || rotationDegrees == 270
            val uprightW = (if (swapDims) bitmap.height else bitmap.width).coerceAtLeast(1)
            val uprightH = (if (swapDims) bitmap.width else bitmap.height).coerceAtLeast(1)
            val inputImage = InputImage.fromBitmap(bitmap, rotationDegrees)
            val boxes = suspendCancellableCoroutine<List<BoundingBoxNorm>> { cont ->
                try {
                    getChineseRecognizer().process(inputImage)
                        .addOnSuccessListener { visionText ->
                            if (cont.isActive) {
                                val mapped = visionText.textBlocks.mapNotNull { block ->
                                    val rect = block.boundingBox ?: return@mapNotNull null
                                    val left = rect.left.coerceIn(0, uprightW)
                                    val top = rect.top.coerceIn(0, uprightH)
                                    val right = rect.right.coerceIn(0, uprightW)
                                    val bottom = rect.bottom.coerceIn(0, uprightH)
                                    if (right <= left || bottom <= top) return@mapNotNull null
                                    BoundingBoxNorm(
                                        left = (left.toFloat() / uprightW).coerceIn(0f, 1f),
                                        top = (top.toFloat() / uprightH).coerceIn(0f, 1f),
                                        right = (right.toFloat() / uprightW).coerceIn(0f, 1f),
                                        bottom = (bottom.toFloat() / uprightH).coerceIn(0f, 1f),
                                    )
                                }
                                cont.resume(mapped)
                            }
                        }
                        .addOnFailureListener { e ->
                            if (cont.isActive) cont.resumeWithException(e)
                        }
                        .addOnCompleteListener { recycleOnce() }
                } catch (e: Throwable) {
                    recycleOnce()
                    if (cont.isActive) cont.resumeWithException(e)
                }
            }
            Result.success(boxes)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(GlassesError.Transport(e.message ?: "Text box detection failed", e))
        }
    }

    private fun decodeSampledBitmap(data: ByteArray, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
            sample *= 2
        }
        return BitmapFactory.decodeByteArray(
            data,
            0,
            data.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )
    }

    private suspend fun runMlKit(data: ByteArray, useChinese: Boolean): Result<OcrResult> {
        val startMs = System.currentTimeMillis()
        val bitmap = withContext(Dispatchers.Default) {
            BitmapFactory.decodeByteArray(data, 0, data.size)
        } ?: return Result.failure(GlassesError.Transport("Failed to decode image bytes for OCR"))

        val rotationDegrees = AndroidImageProcessor.readExifRotationDegrees(data)
        val recycled = AtomicBoolean(false)
        fun recycleOnce() {
            if (recycled.compareAndSet(false, true)) {
                bitmap.recycle()
            }
        }
        return try {
            val recognizer = if (useChinese) getChineseRecognizer() else getLatinRecognizer()
            val inputImage = InputImage.fromBitmap(bitmap, rotationDegrees)
            val extractedText = suspendCancellableCoroutine<String> { cont ->
                try {
                    recognizer.process(inputImage)
                        .addOnSuccessListener { visionText ->
                            if (cont.isActive) cont.resume(visionText.text.trim())
                        }
                        .addOnFailureListener { e ->
                            if (cont.isActive) cont.resumeWithException(e)
                        }
                        .addOnCompleteListener { recycleOnce() }
                } catch (e: Throwable) {
                    recycleOnce()
                    if (cont.isActive) cont.resumeWithException(e)
                }
            }
            val latencyMs = System.currentTimeMillis() - startMs
            val language = detectLang(extractedText)
            val model = if (useChinese) OcrModel.MLKIT_CHINESE else OcrModel.MLKIT_LATIN
            Result.success(
                OcrResult(
                    text = extractedText,
                    language = language,
                    usedModel = model,
                    latencyMs = latencyMs,
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(GlassesError.Transport(e.message ?: "OCR extraction failed", e))
        }
    }

    private suspend fun runVisionAi(
        data: ByteArray,
        options: OcrOptions,
        mlKitDraft: String?,
    ): Result<OcrResult> {
        val baseUrl = options.aiBaseUrl.trim()
        val apiKey = options.aiApiKey.trim()
        if (baseUrl.isEmpty() || apiKey.isEmpty()) {
            return Result.failure(
                GlassesError.Transport("Vision AI OCR requires aiBaseUrl and aiApiKey")
            )
        }

        val cantonese = isCantonese(options.languageHint)
        val systemPrompt = if (cantonese) {
            "你係視障人士嘅智能讀字助手。請直接睇相片核對文字同價錢（特別留意 HK$ 銀碼唔好讀錯），用自然香港廣東話（繁體中文）做一個 10 至 15 秒講完嘅精簡重點讀出或摘要，唔好用 markdown 符號。如果相片有大量項目（例如餐牌），講出標題、主要項目同價錢範圍，最後提醒用戶可以用語音問問題查詢細節。"
        } else {
            "You are a smart text-reading assistant for a blind user. Inspect the image directly to verify any prices or small text accurately. For short signs/labels, read the text clearly; for dense menus/documents, speak a concise 10-15 second summary (title, key items, price range) and remind the user they can ask follow-up voice questions. Do not use markdown symbols."
        }
        val userPrompt = if (mlKitDraft != null) {
            if (cantonese) {
                "本機 OCR 初稿參考：${mlKitDraft.take(400)}。請直接以相片為準，核對準確價錢同講出精簡重點，最後提示用戶可以用語音問細節。"
            } else {
                "Draft on-device OCR for reference: ${mlKitDraft.take(400)}. Verify prices/text directly from the image and speak a concise summary."
            }
        } else {
            if (cantonese) {
                "請讀出畫面入面清晰嘅文字同價錢；如果文字好多，講出 10 至 15 秒精簡摘要。如果睇唔到清晰文字，講「畫面入面睇唔到清晰文字。」"
            } else {
                "Read all clearly visible text and prices in this image concisely (summarize in 10-15s if dense). If no readable text is visible, say: No readable text found."
            }
        }

        return VisionAiClient.analyzeImage(
            config = VisionAiClient.VisionAiConfig(
                baseUrl = baseUrl,
                model = options.aiModel,
                apiKey = apiKey,
            ),
            jpegBytes = data,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            maxTokens = 1024,
            detail = "high",
            maxWidth = 800,
            quality = 80,
            skipIfUnderBytes = 160_000,
        ).fold(
            onSuccess = { res ->
                Result.success(
                    OcrResult(
                        text = res.text,
                        language = detectLang(res.text),
                        usedModel = OcrModel.VISION_AI,
                        latencyMs = res.latencyMs,
                    )
                )
            },
            onFailure = { err ->
                if (err is CancellationException) throw err
                Result.failure(
                    (err as? GlassesError)
                        ?: GlassesError.Transport(err.message ?: "Vision AI OCR failed", err)
                )
            },
        )
    }

    private fun detectLang(text: String): String {
        val hasZh = text.any { it in '\u4E00'..'\u9FFF' }
        val hasEn = text.any { it in 'A'..'Z' || it in 'a'..'z' }
        return when {
            hasZh && hasEn -> "zh+en"
            hasZh -> "zh"
            else -> "en"
        }
    }

    private fun isCantonese(hint: String): Boolean =
        hint.trim().lowercase() in setOf("yue", "yue-hk", "zh", "zh-hk", "cantonese", "粵語", "廣東話", "中文")

    fun close() {
        synchronized(this) {
            runCatching { chineseRecognizer?.close() }
            runCatching { latinRecognizer?.close() }
            chineseRecognizer = null
            latinRecognizer = null
        }
    }
}

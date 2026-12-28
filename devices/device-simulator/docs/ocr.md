# OCR Function — Shared SDK Engine (`AndroidOcrEngine`)

## Overview

`GlassesClient.ocrExtract(data, options)` is powered by the shared SDK engine [`AndroidOcrEngine`](../../../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidOcrEngine.kt) and is wired across all four Android device adapters:

- [`SimulatorGlassesClient`](../../../devices/device-simulator/src/main/java/com/xgglass/device/sim/SimulatorGlassesClient.kt)
- [`RokidGlassesClient`](../../../devices/device-rokid/src/main/java/com/xgglass/device/rokid/RokidGlassesClient.kt)
- [`RayNeoRuntimeGlassesClient`](../../../devices/device-rayneo-runtime/src/main/java/com/xgglass/device/rayneo/runtime/RayNeoRuntimeGlassesClient.kt)
- [`InmoRuntimeGlassesClient`](../../../devices/device-inmo-runtime/src/main/java/com/xgglass/device/inmo/runtime/InmoRuntimeGlassesClient.kt)

All four override both `ocrExtract(data: ByteArray)` (defaults to `OcrOptions()`, i.e. `MLKIT_CHINESE`) and `ocrExtract(data: ByteArray, options: OcrOptions)`.

---

## Supported `OcrModel` Modes

Defined in [`kotlin/core/src/commonMain/kotlin/com/xgglass/core/OcrResult.kt`](../../../kotlin/core/src/commonMain/kotlin/com/xgglass/core/OcrResult.kt):

| Mode | Description | Network Required |
|---|---|---|
| `MLKIT_CHINESE` | Offline Google ML Kit Chinese + Latin recognizer (`com.google.mlkit:text-recognition-chinese:16.0.1`). Default mode. | No |
| `MLKIT_LATIN` | Offline Google ML Kit Latin recognizer (`com.google.mlkit:text-recognition:16.0.1`). | No |
| `VISION_AI` | Online Vision LLM via `VisionAiClient.analyzeImage()` (`detail = "high"`, `maxWidth = 800`, `quality = 80`, `maxTokens = 1024`, `skipIfUnderBytes = 160_000`). | Yes (`aiBaseUrl` + `aiApiKey`) |
| `HYBRID` | Runs `MLKIT_CHINESE` first; upgrades to `VISION_AI` (passing up to 400 chars of the ML Kit draft) when text is empty, exceeds `maxSummaryChars`, or matches suspicious price typos (`HK[S258]`, `NK[S$258]`, `H[A-Z]\$` followed by a digit). Falls back gracefully to offline ML Kit (160-char preview when long) if no API key is configured or the online call fails. | Optional |

### Language Detection

`AndroidOcrEngine` detects the output language from the returned text:
- `"zh+en"` — contains both CJK (`\u4E00..\u9FFF`) and Latin letters
- `"zh"` — contains CJK characters only
- `"en"` — otherwise

---

## API Signatures & Data Classes

### `GlassesClient`

```kotlin
suspend fun ocrExtract(data: ByteArray): Result<OcrResult>

suspend fun ocrExtract(data: ByteArray, options: OcrOptions): Result<OcrResult> =
    ocrExtract(data)
```

### `OcrOptions`

```kotlin
data class OcrOptions(
    val model: OcrModel = OcrModel.MLKIT_CHINESE,
    val aiBaseUrl: String = "",
    val aiModel: String = "gemini-2.5-flash-lite",
    val aiApiKey: String = "",
    val languageHint: String = "en",
    val maxSummaryChars: Int = 150,
)
```

| Field | Type | Default | Description |
|---|---|---|---|
| `model` | `OcrModel` | `OcrModel.MLKIT_CHINESE` | OCR backend/strategy to run. |
| `aiBaseUrl` | `String` | `""` | OpenAI-compatible base URL (used for `VISION_AI` / `HYBRID`). |
| `aiModel` | `String` | `"gemini-2.5-flash-lite"` | Vision model ID (e.g. `gemini-2.5-flash-lite`, `gemini-3.8-flash`). |
| `aiApiKey` | `String` | `""` | API key for the Vision LLM endpoint (`api-key` for `azure-api.net`, else `Bearer`). |
| `languageHint` | `String` | `"en"` | Preferred output language (`en`, or Cantonese/Chinese tokens such as `yue`, `yue-hk`, `zh`, `zh-hk`). |
| `maxSummaryChars` | `Int` | `150` | Character threshold above which `HYBRID` upgrades to Vision AI summary. |

### `OcrResult`

```kotlin
data class OcrResult(
    val text: String,
    val language: String,
    val usedModel: OcrModel? = null,
    val latencyMs: Long? = null,
)
```

| Field | Type | Default | Description |
|---|---|---|---|
| `text` | `String` | — | Extracted text or concise Vision AI summary. |
| `language` | `String` | — | Detected language code (`"en"`, `"zh"`, or `"zh+en"`). |
| `usedModel` | `OcrModel?` | `null` | Backend that produced this result (e.g. `MLKIT_CHINESE`, `MLKIT_LATIN`, or `VISION_AI`). |
| `latencyMs` | `Long?` | `null` | Total processing latency in milliseconds, if measured. |

### `AndroidOcrEngine`

```kotlin
object AndroidOcrEngine {
    suspend fun extract(
        data: ByteArray,
        options: OcrOptions = OcrOptions(),
    ): Result<OcrResult>

    fun close()
}
```

---

## Example Usage

### 1. Offline Chinese + English OCR (default)

```kotlin
val photo = client.capturePhoto(CaptureOptions()).getOrThrow()

client.ocrExtract(photo.data)
    .onSuccess { result ->
        println("Text: ${result.text}")
        println("Language: ${result.language}")
        println("Backend: ${result.usedModel} (${result.latencyMs} ms)")
    }
    .onFailure { error ->
        println("OCR failed: ${error.message}")
    }
```

### 2. Smart Hybrid OCR with Vision AI Fallback/Summary

```kotlin
val options = OcrOptions(
    model = OcrModel.HYBRID,
    aiBaseUrl = "https://hkust.azure-api.net/hkust-genai/v1/",
    aiModel = "gemini-2.5-flash-lite",
    aiApiKey = apiKey, // Read from user settings; never hardcode or commit.
    languageHint = "yue",
    maxSummaryChars = 150,
)

client.ocrExtract(photo.data, options)
    .onSuccess { result ->
        println("[${result.usedModel} · ${result.latencyMs} ms] ${result.text}")
    }
```

### 3. Direct Latin-Only Offline OCR

```kotlin
val result = client.ocrExtract(photo.data, OcrOptions(model = OcrModel.MLKIT_LATIN))
```

---

## Error Handling & Lifecycle

- Empty image bytes or bitmap decode failures return `Result.failure(GlassesError.Transport(...))`.
- `VISION_AI` without `aiBaseUrl` or `aiApiKey` returns `Result.failure(GlassesError.Transport("Vision AI OCR requires aiBaseUrl and aiApiKey"))`.
- `HYBRID` gracefully falls back to ML Kit output when offline or when Vision AI fails (truncating very long raw ML Kit fallback text to 160 characters).
- Coroutine `CancellationException` is always rethrown cleanly.
- Call `AndroidOcrEngine.close()` when tearing down OCR resources to release cached ML Kit `TextRecognizer` instances.

---

## Related APIs

- [`GlassesClient.ocrExtract()`](../../../kotlin/core/src/commonMain/kotlin/com/xgglass/core/GlassesClient.kt)
- [`OcrModel` / `OcrOptions` / `OcrResult`](../../../kotlin/core/src/commonMain/kotlin/com/xgglass/core/OcrResult.kt)
- [`AndroidOcrEngine`](../../../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidOcrEngine.kt)
- [`VisionAiClient`](../../../kotlin/core-android/src/main/java/com/xgglass/core/android/VisionAiClient.kt)
- [`docs/vision-assist-sdk-api.md`](../../../docs/vision-assist-sdk-api.md)

---

**Status:** Implemented across Simulator, Rokid, RayNeo, and INMO via `AndroidOcrEngine`  
**Last Updated:** 2026-12-28 (synced to `2e96dd7`)

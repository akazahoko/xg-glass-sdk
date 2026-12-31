# Vision-Assist SDK API Reference

> **Scope:** Shared vision-assist modules in `kotlin/core` (`com.xgglass.core`) and `kotlin/core-android` (`com.xgglass.core.android`).  
> **Updated:** 2027-01-01 (adds section 11 shared helpers extracted from Blind Helper; formerly in `vision-assist-sdk-new-functions.md`)
> **Security note:** Never hardcode or commit API keys; load `aiApiKey` from runtime settings.

---

## 1. Vision AI HTTP Client (`kotlin/core-android`)

### `VisionAiClient`
Source: [`VisionAiClient.kt`](../kotlin/core-android/src/main/java/com/xgglass/core/android/VisionAiClient.kt)

OpenAI-compatible `/chat/completions` client using built-in `HttpURLConnection` + `org.json`. Automatically sends `api-key` for `azure-api.net` endpoints (HKUST GenAI) and `Authorization: Bearer` otherwise, and maps legacy `deepseek-flash` on Azure to `deepseek/deepseek-v4-flash`.

```kotlin
object VisionAiClient {
    data class VisionAiConfig(
        val baseUrl: String,
        val model: String,
        val apiKey: String,
    )

    data class VisionAiResponse(
        val text: String,
        val latencyMs: Long,
        val compressedBytes: Int,
        val resolvedModel: String,
    )

    fun compressJpeg(
        jpegBytes: ByteArray,
        maxWidth: Int = 640,
        quality: Int = 75,
        skipIfUnderBytes: Int = 120_000,
    ): ByteArray

    suspend fun analyzeImage(
        config: VisionAiConfig,
        jpegBytes: ByteArray,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 1024,
        detail: String = "low",
        maxWidth: Int = 640,
        quality: Int = 75,
        skipIfUnderBytes: Int = 120_000,
    ): Result<VisionAiResponse>
}
```

---

## 2. OCR Engine (`kotlin/core-android` & `kotlin/core`)

### `AndroidOcrEngine`
Source: [`AndroidOcrEngine.kt`](../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidOcrEngine.kt) · Models: [`OcrResult.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/OcrResult.kt)

Wired into `SimulatorGlassesClient`, `RokidGlassesClient`, `RayNeoRuntimeGlassesClient`, and `InmoRuntimeGlassesClient`. See [`devices/device-simulator/docs/ocr.md`](../devices/device-simulator/docs/ocr.md) for full usage examples.

```kotlin
enum class OcrModel { MLKIT_CHINESE, MLKIT_LATIN, VISION_AI, HYBRID }

data class OcrOptions(
    val model: OcrModel = OcrModel.MLKIT_CHINESE,
    val aiBaseUrl: String = "",
    val aiModel: String = "gemini-2.5-flash-lite",
    val aiApiKey: String = "",
    val languageHint: String = "en",
    val maxSummaryChars: Int = 150,
)

data class OcrResult(
    val text: String,
    val language: String,
    val usedModel: OcrModel? = null,
    val latencyMs: Long? = null,
)

object AndroidOcrEngine {
    suspend fun extract(
        data: ByteArray,
        options: OcrOptions = OcrOptions(),
    ): Result<OcrResult>

    fun close()
}
```

---

## 3. Object Detection & Monocular Depth (`kotlin/core-android`)

Models: [`DetectionResult.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/DetectionResult.kt) (`DetectionModel`: `YOLO`, `YOLO_OPEN_VOCAB`, `FAST_LITE`, `BALANCED_LITE2`, `YOLO11_NANO`, `SSD_MOBILENET_V2`, `MLKIT`, `VISION_AI`, `HYBRID`; `StageTimings`; `DetectionModelSelector`; `DetectionOptions`; `DetectionResult`) and [`VisionModels.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/VisionModels.kt) (`BoundingBoxNorm`, `DetectedItem`, `DirectionSector`, `DepthEstimate`, `HapticPattern`, `PointedObjectResult`).

```kotlin
data class StageTimings(
    val decodeMs: Long = 0L,
    val preprocessMs: Long = 0L,
    val inferenceMs: Long = 0L,
    val postprocessMs: Long = 0L,
) { val totalMs: Long }

data class DetectionResult(
    val items: List<DetectedItem>,
    val usedModel: DetectionModel? = null,
    val latencyMs: Long? = null,
    val timings: StageTimings? = null,
    val frameWidth: Int = 0,
    val frameHeight: Int = 0,
)

object DetectionModelSelector {
    fun isLocalOnly(model: DetectionModel): Boolean
    fun selectLocal(
        fallbackOfflineActive: Boolean,
        selectedDetectionModel: DetectionModel,
    ): DetectionModel
    fun selectLocal(
        fallbackOfflineActive: Boolean,
        selectedDetectionModel: DetectionModel,
        perfMode: String,
    ): DetectionModel // legacy HYBRID + perf-tier compatibility
    fun profileName(selectedDetectionModel: DetectionModel): String
    fun depthIntervalMs(selectedDetectionModel: DetectionModel): Long
}
```

Model selection and performance mode are merged: selecting a concrete local model also determines
its scheduling profile (`fast` for Lite0/SSD-MobileNetV2 → 1800 ms depth interval,
`high_accuracy` for OV70 → 1200 ms, `balanced` for the rest → 1500 ms). The 3-arg overload only
maps legacy `DetectionModel.HYBRID` + old `perfMode` values. Cloud hybrid is an independent app
toggle that runs Vision AI in parallel with whichever local model is selected. `DepthEstimate`
also carries `stageTimings: StageTimings? = null`.

### `AndroidDetectionEngine`
Source: [`AndroidDetectionEngine.kt`](../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidDetectionEngine.kt)

Dispatches on `DetectionOptions.model` with graceful fallback chains (`YOLO_OPEN_VOCAB → YOLO → MLKIT`, `BALANCED_LITE2 → FAST_LITE → YOLO → MLKIT`, `HYBRID`: local first, upgrades to `VISION_AI` when no objects are detected).

```kotlin
object AndroidDetectionEngine {
    suspend fun detect(
        jpegBytes: ByteArray,
        options: DetectionOptions = DetectionOptions(),
    ): Result<DetectionResult>
}
```

Fallback chains include `YOLO11_NANO → YOLO → MLKIT` and `SSD_MOBILENET_V2 → FAST_LITE → YOLO → MLKIT`.

### `AndroidYoloDetector`
Source: [`AndroidYoloDetector.kt`](../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidYoloDetector.kt)

Memory-mapped XNNPACK TFLite detector supporting 80-class COCO (`yolov8n_float16.tflite`), 70-class open-vocabulary blind-navigation (`blind_nav_ov.tflite` + `blind_nav_labels.txt`, incl. `-seg` and end-to-end NMS-free outputs), and quantized YOLO11n INT8 (`yolo11n_int8.tflite`, 640px NCHW INT8 input / FP32 output). Uses reusable letterbox/output buffers, shared frame decoding, and both NHWC/NCHW input layouts.

```kotlin
object AndroidYoloDetector {
    const val DEFAULT_MODEL_ASSET = "models/yolov8n_float16.tflite"
    const val OPEN_VOCAB_MODEL_ASSET = "models/blind_nav_ov.tflite"
    const val OPEN_VOCAB_LABELS_ASSET = "models/blind_nav_labels.txt"
    const val YOLO11_MODEL_ASSET = "models/yolo11n_int8.tflite"

    fun init(context: Context)
    fun isModelAvailable(assetPath: String = DEFAULT_MODEL_ASSET): Boolean
    fun isOpenVocabAvailable(): Boolean
    fun isYolo11Available(): Boolean
    suspend fun detect(
        jpegBytes: ByteArray,
        options: DetectionOptions = DetectionOptions(),
        assetPath: String = DEFAULT_MODEL_ASSET,
    ): Result<DetectionResult>
    suspend fun detectOpenVocab(
        jpegBytes: ByteArray,
        options: DetectionOptions = DetectionOptions(),
    ): Result<DetectionResult>
    suspend fun detectYolo11(
        jpegBytes: ByteArray,
        options: DetectionOptions = DetectionOptions(),
    ): Result<DetectionResult>
    fun close()
}
```

### `AndroidLiteObjectDetector`
Source: [`AndroidLiteObjectDetector.kt`](../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidLiteObjectDetector.kt)

Memory-mapped XNNPACK detector for EfficientDet INT8 (`Lite0` 320×320 / `Lite2` 448×448, 4-output `TFLite_Detection_PostProcess`) and MediaPipe SSD-MobileNet-V2 FP16 (`256×256`, raw 2-output anchors/scores decoded by `SsdPostProcessor.decodeRawSsd`). Reusable output buffers and arrays avoid per-frame allocations.

```kotlin
object AndroidLiteObjectDetector {
    const val DEFAULT_MODEL_ASSET = "models/efficientdet_lite0_int8.tflite"
    const val LITE2_MODEL_ASSET = "models/efficientdet_lite2_int8.tflite"
    const val SSD_MOBILENET_V2_MODEL_ASSET = "models/ssd_mobilenet_v2_float16.tflite"
    const val SSD_MOBILENET_V2_ANCHORS_ASSET = "models/ssd_mobilenet_v2_anchors.bin"

    fun init(context: Context)
    fun isModelAvailable(assetPath: String = DEFAULT_MODEL_ASSET): Boolean
    fun isLite2Available(): Boolean
    fun isSsdMobilenetV2Available(): Boolean
    suspend fun detectLite2(
        jpegBytes: ByteArray,
        options: DetectionOptions = DetectionOptions(),
    ): Result<DetectionResult>
    suspend fun detectSsdMobilenetV2(
        jpegBytes: ByteArray,
        options: DetectionOptions = DetectionOptions(),
    ): Result<DetectionResult>
    suspend fun detect(
        jpegBytes: ByteArray,
        options: DetectionOptions = DetectionOptions(),
        assetPath: String = DEFAULT_MODEL_ASSET,
    ): Result<DetectionResult>
    fun close()
}
```

### `SsdPostProcessor.decodeRawSsd` (`kotlin/core`)
Source: [`SsdPostProcessor.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/SsdPostProcessor.kt)

Pure-Kotlin decoder for out-of-model-NMS SSD models (MediaPipe `TensorsToDetectionsCalculator` YXHW + exponential box size semantics, ignoring class 0 background) with greedy class-agnostic NMS.

```kotlin
fun decodeRawSsd(
    locations: FloatArray,
    scores: FloatArray,
    anchors: FloatArray, // [numBoxes * 4] = yCenter, xCenter, height, width
    numBoxes: Int,
    numClasses: Int,
    confidenceThreshold: Float = 0.35f,
    iouThreshold: Float = 0.5f,
    minAreaRatio: Float = 0.04f,
    minHeightRatio: Float = 0.16f,
    maxResults: Int = 10,
    labels: List<String> = EFFICIENTDET_LABELS,
): List<DetectedItem>
```

### `AndroidFrameDecodeCache` (`kotlin/core-android`)
Source: [`AndroidFrameDecodeCache.kt`](../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidFrameDecodeCache.kt)

Short-TTL (4 s, 2 entries) shared JPEG decode cache/lease for one obstacle frame. Detector, depth estimator, and ML Kit fallback decode/EXIF-rotate once and share the upright bitmap via ref-counted leases; `AndroidImageProcessor.decodeSampledBitmap()` reuses cached frames when present. Leases prevent a consumer from recycling a bitmap still in use and clear on `AndroidObjectDetector.close()`.

```kotlin
object AndroidFrameDecodeCache {
    const val DEFAULT_MAX_DIM = 640
    fun acquire(jpegBytes: ByteArray, maxDim: Int = DEFAULT_MAX_DIM): Lease?
    fun acquireIfPresent(jpegBytes: ByteArray): Lease?
    fun copyIfPresent(jpegBytes: ByteArray, maxDim: Int, mutable: Boolean = false): Bitmap?
    fun clear()
}
```

### `AndroidDepthEstimator`
Source: [`AndroidDepthEstimator.kt`](../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidDepthEstimator.kt)

Memory-mapped XNNPACK 2-thread MiDaS-small TFLite estimator (`256×256`, ImageNet norm, NHWC/NCHW & dynamic output shapes) feeding `DepthAnalyzer.analyzeInverseDepth()`.

```kotlin
object AndroidDepthEstimator {
    const val DEFAULT_MODEL_ASSET = "models/midas_small_256_fp16.tflite"

    fun init(context: Context)
    fun isModelAvailable(assetPath: String = DEFAULT_MODEL_ASSET): Boolean
    suspend fun estimate(
        jpegBytes: ByteArray,
        sensitivity: Float = 1.0f,
        assetPath: String = DEFAULT_MODEL_ASSET,
    ): Result<DepthEstimate>
    fun close()
}
```

### `AndroidObjectDetector`
Source: [`AndroidObjectDetector.kt`](../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidObjectDetector.kt)

Google ML Kit fallback (`SINGLE_IMAGE_MODE` with EXIF rotation normalization). `init()` and `close()` initialize/release `AndroidYoloDetector`, `AndroidLiteObjectDetector`, `AndroidDepthEstimator`, and `AndroidHandPointerDetector` together.

```kotlin
object AndroidObjectDetector {
    fun init(context: Context)
    suspend fun detect(
        jpegBytes: ByteArray,
        options: DetectionOptions = DetectionOptions(),
    ): Result<DetectionResult>
    fun close()
}
```

---

## 4. Spatial Audio & Earcons (`kotlin/core` & `kotlin/core-android`)

### `SpatialAudioPcm` & `EarconType`
Source: [`SpatialAudioPcm.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/SpatialAudioPcm.kt)

Pure-Kotlin constant-power stereo 16-bit interleaved PCM synthesizer (`pan` in `-1f..1f`).

```kotlin
enum class EarconType { CAPTURE, THINKING, LISTENING, READY, ERROR }

object SpatialAudioPcm {
    fun generateDirectionalDoubleBeep(
        pan: Float,
        urgent: Boolean = false,
        sampleRateHz: Int = 44_100,
    ): ShortArray

    fun generateEarcon(
        type: EarconType,
        sampleRateHz: Int = 44_100,
    ): ShortArray
}
```

### `AndroidSpatialAudioPlayer`
Source: [`AndroidSpatialAudioPlayer.kt`](../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidSpatialAudioPlayer.kt)

Non-blocking `AudioTrack` player using `USAGE_ASSISTANCE_SONIFICATION` so beacons and earcons mix alongside TTS. Uses separate guards so directional beacons and earcons never block each other.


```kotlin
object AndroidSpatialAudioPlayer {
    suspend fun playDirectionalBeep(pan: Float, urgent: Boolean = false)
    suspend fun playEarcon(type: EarconType)
}
```

---

## 5. Object Targeting, Finding & Finger-Pointing (`kotlin/core` & `kotlin/core-android`)

### `ObjectLocatorParser`
Source: [`ObjectLocatorParser.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/ObjectLocatorParser.kt)

Pure-Kotlin EN/Cantonese alias matcher (longest-key specificity), bounding-box padding, and Vision AI JSON bbox parser (`0..1000` or `0..1`, fenced JSON, `"found": false`).

```kotlin
object ObjectLocatorParser {
    fun padBox(
        box: BoundingBoxNorm,
        margin: Float = 0.08f,
        minSpan: Float = 0.15f,
    ): BoundingBoxNorm

    fun matchLocalItem(items: List<DetectedItem>, query: String): PointedObjectResult?
    fun parseVisionAiResponse(rawText: String, fallbackLabel: String): PointedObjectResult?
}
```

### `AndroidObjectLocator`
Source: [`AndroidObjectLocator.kt`](../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidObjectLocator.kt)

Local-first 70-class open-vocab locator with Vision AI JSON grounding fallback, plus hybrid finger-pointing targeting.

```kotlin
object AndroidObjectLocator {
    suspend fun locate(
        jpegBytes: ByteArray,
        targetQuery: String,
        aiConfig: VisionAiClient.VisionAiConfig? = null,
        languageHint: String = "en",
    ): Result<PointedObjectResult?>

    suspend fun locatePointedTarget(
        jpegBytes: ByteArray,
        aiConfig: VisionAiClient.VisionAiConfig? = null,
        languageHint: String = "en",
        allowCloudFallback: Boolean = true,
    ): Result<PointedObjectResult?>
}
```

### `ObjectFinderMath`
Source: [`ObjectFinderMath.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/ObjectFinderMath.kt)

Pure-Kotlin radar guidance helper mapping horizontal position to turning cues and beep cadence.

```kotlin
enum class FinderGuidance { TURN_LEFT, SLIGHT_LEFT, CENTERED, SLIGHT_RIGHT, TURN_RIGHT }

data class FinderMatch(
    val label: String,
    val box: BoundingBoxNorm,
    val centerX: Float,
    val pan: Float,
    val guidance: FinderGuidance,
    val estimatedDistanceM: Float?,
    val confidence: Float,
)

object ObjectFinderMath {
    fun toGuidance(centerX: Float): FinderGuidance
    fun beepIntervalMs(guidance: FinderGuidance): Long
    fun locateBest(
        items: List<DetectedItem>,
        query: String,
        depthEstimate: DepthEstimate? = null,
    ): FinderMatch?
}
```

### `HandPointerMath`
Source: [`HandPointerMath.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/HandPointerMath.kt)

Pure-Kotlin 21-point MediaPipe hand-landmark pointing detector (projects past fingertip along `PIP → TIP`, rejects fists/open palms) and crop-box snapper.

```kotlin
data class NormalizedPoint(val x: Float, val y: Float)

object HandPointerMath {
    fun analyzeLandmarks(
        landmarks: List<NormalizedPoint>,
        handednessScore: Float = 1f,
        timestampMs: Long = 0L,
    ): HandPointerResult?

    fun toTargetCropBox(
        pointer: HandPointerResult,
        detectedItems: List<DetectedItem> = emptyList(),
        cropFraction: Float = 0.36f,
    ): PointedObjectResult
}
```

### `AndroidHandPointerDetector`
Source: [`AndroidHandPointerDetector.kt`](../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidHandPointerDetector.kt)

On-device MediaPipe `HandLandmarker` wrapper (`models/hand_landmarker.task`); returns `Result.success(null)` if the asset is not bundled.

```kotlin
object AndroidHandPointerDetector {
    const val DEFAULT_MODEL_ASSET = "models/hand_landmarker.task"

    fun init(context: Context)
    fun isModelAvailable(assetPath: String = DEFAULT_MODEL_ASSET): Boolean
    suspend fun detectPointer(
        jpegBytes: ByteArray,
        assetPath: String = DEFAULT_MODEL_ASSET,
    ): Result<HandPointerResult?>
    fun close()
}
```

---

## 6. Wake Word & Motion Power-Saver (`kotlin/core` & `kotlin/core-android`)

### `WakeWordMatcher`
Source: [`WakeWordMatcher.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/WakeWordMatcher.kt)

Longest-first case-insensitive matcher with 7 English + 6 Cantonese/Traditional Chinese default wake phrases and trailing-command extraction.

```kotlin
enum class WakeWordListeningMode {
    ACTIVE,       // continuous SpeechRecognizer loop (highest power use)
    IDLE_PASSIVE, // local PCM VAD gate -> SpeechRecognizer only after speech
}

data class PassiveListeningConfig(
    val sampleRateHz: Int = 16_000,
    val frameDurationMs: Int = 20,
    val calibrationMs: Long = 400L,
    val speechThresholdMultiplier: Float = 3.0f,
    val minSpeechMs: Long = 120L,
    val minThresholdRms: Float = 0.008f,
    val maxThresholdRms: Float = 0.4f,
    val activeListenTimeoutMs: Long = 8_000L,
    val fallbackToActive: Boolean = true,
)

data class WakeWordConfig(
    val wakePhrases: List<String> = WakeWordMatcher.DEFAULT_WAKE_PHRASES,
    val languageTag: String = "en-US",
    val restartDelayMs: Long = 350L,
    val mode: WakeWordListeningMode = WakeWordListeningMode.ACTIVE,
    val passive: PassiveListeningConfig = PassiveListeningConfig(),
    val preferOffline: Boolean = false,
)

class PassiveVoiceGate(
    config: PassiveListeningConfig = PassiveListeningConfig(),
) {
    fun reset()
    fun onSpeechHandled()
    fun processSamples(samples: ShortArray, count: Int = samples.size): Boolean
}

data class WakeWordMatch(
    val wakePhrase: String,
    val trailingCommand: String?,
    val rawTranscript: String,
)

object WakeWordMatcher {
    val DEFAULT_WAKE_PHRASES: List<String>

    fun match(
        transcript: String,
        wakePhrases: List<String> = DEFAULT_WAKE_PHRASES,
    ): WakeWordMatch?

    fun matchAny(
        candidates: List<String>,
        wakePhrases: List<String> = DEFAULT_WAKE_PHRASES,
    ): WakeWordMatch?
}
```

### `AndroidWakeWordListener`
Source: [`AndroidWakeWordListener.kt`](../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidWakeWordListener.kt)

Wake-word listener with two modes:

- `ACTIVE` — continuous Android `SpeechRecognizer` loop on `Dispatchers.Main` (legacy behavior).
- `IDLE_PASSIVE` — holds only a low-overhead 16 kHz mono `AudioRecord` and runs the on-device `PassiveVoiceGate` energy/voice-activity detector while idle. The recorder is released immediately on pause/stop or when speech is detected; `SpeechRecognizer` is created only for the triggered recognition window and destroyed afterwards. Falls back to active mode if `AudioRecord` is unavailable.

Both modes share exponential backoff (up to `3 s`), `600 ms` post-wake cooldown, optional `preferOffline` recognizer hint, and automatic pause/resume cooperation with `AndroidSpeechRecognizer` (`internal pauseForStt()` / `resumeAfterStt()`).

```kotlin
object AndroidWakeWordListener {
    fun init(context: Context)
    fun isRunning(): Boolean
    fun currentMode(): WakeWordListeningMode?
    fun start(
        scope: CoroutineScope,
        config: WakeWordConfig = WakeWordConfig(),
        isPaused: () -> Boolean = { false },
        onWake: suspend (WakeWordMatch) -> Unit,
        onLog: (String) -> Unit = {},
    )
    fun stop()
}
```

Note: true hardware-offloaded hotword detection is not exposed to third-party Android apps, so `IDLE_PASSIVE` still keeps the microphone open while waiting for the wake phrase (the system privacy indicator stays on), but avoids keeping the speech-recognition service/network recognizer running continuously.

### `StillnessDetector`
Source: [`StillnessDetector.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/StillnessDetector.kt)

Orientation-independent low-pass gravity filter over tri-axial accelerometer samples.

```kotlin
class StillnessDetector(
    private val motionDeltaThreshold: Float = 0.45f,
    private val stillnessDelayMs: Long = 5_000L,
) {
    fun onAcceleration(ax: Float, ay: Float, az: Float, nowMs: Long): Boolean
    fun isStationary(nowMs: Long): Boolean
    fun reset()
}
```

### `AndroidMotionMonitor`
Source: [`AndroidMotionMonitor.kt`](../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidMotionMonitor.kt)

Accelerometer wrapper feeding `StillnessDetector` with `SystemClock.elapsedRealtime()` timestamps.

```kotlin
object AndroidMotionMonitor {
    fun init(context: Context)
    fun start()
    fun stop()
    fun isStationary(): Boolean
}
```

---

## 7. Image Processing, Filters & Capture Quality (`kotlin/core` & `kotlin/core-android`)

### `LowVisionFilter`, `CropUpscaleOptions`, `ImageFilterMath`, `CaptureQuality`
Source: [`ImageProcessingModels.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/ImageProcessingModels.kt)

```kotlin
enum class LowVisionFilter { NORMAL, SHARPEN, HIGH_CONTRAST, INVERT, YELLOW_ON_BLACK }

fun parseLowVisionFilter(raw: String?): LowVisionFilter

data class CropUpscaleOptions(
    val box: BoundingBoxNorm? = null,
    val fallbackCenterFraction: Float = 0.45f,
    val targetWidth: Int = 640,
    val jpegQuality: Int = 88,
    val enhanceContrast: Boolean = false,
    val filter: LowVisionFilter = LowVisionFilter.NORMAL,
    val superResSharpen: Boolean = false,
)

object ImageFilterMath {
    fun applyUnsharpMask(
        pixels: IntArray,
        width: Int,
        height: Int,
        amount: Float = 0.8f,
    ): IntArray

    fun applyYellowOnBlack(pixels: IntArray): IntArray
}

enum class CaptureIssue { OK, TOO_DARK, OVEREXPOSED, TOO_BLURRY }

data class CaptureQuality(
    val meanLuma: Float,
    val sharpnessScore: Float,
    val issue: CaptureIssue,
) {
    val isAcceptable: Boolean
}

fun classifyCaptureQuality(meanLuma: Float, sharpnessScore: Float): CaptureQuality
```

Thresholds: `TOO_DARK` (`meanLuma < 24f`), `OVEREXPOSED` (`meanLuma > 246f`), `TOO_BLURRY` (`sharpnessScore < 18f`).

### `AndroidImageProcessor`
Source: [`AndroidImageProcessor.kt`](../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidImageProcessor.kt)

Applies 2-step progressive upscaling when `superResSharpen || filter == SHARPEN` and `outW > cropW * 1.8f`, all 5 `LowVisionFilter` modes, and fast ≤128 px luma/gradient capture-quality checks.

```kotlin
object AndroidImageProcessor {
    suspend fun cropAndUpscale(
        jpegBytes: ByteArray,
        options: CropUpscaleOptions = CropUpscaleOptions(),
    ): ByteArray?

    suspend fun assessCaptureQuality(jpegBytes: ByteArray): CaptureQuality?
}
```

---

## 8. Spatial Math, Depth Analysis & TTC Tracking (`kotlin/core`)

### `SpatialMath`
Source: [`SpatialMath.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/SpatialMath.kt)

5 plain directional sectors (`LEFT < 0.18`, `FRONT_LEFT < 0.38`, `FRONT 0.38..0.62`, `FRONT_RIGHT <= 0.82`, `RIGHT > 0.82`), fused distance estimation (60% MiDaS sector depth + 40% class-height pinhole fallback), and high non-walking item filtering (`bottom < 0.42f && area < 0.25f`).

```kotlin
enum class HorizontalZone { LEFT, CENTER, RIGHT }
enum class DistanceLevel { FAR, NEAR, CLOSE }

data class SpatialAlert(
    val label: String,
    val zone: HorizontalZone,
    val azimuthDeg: Float,
    val distanceLevel: DistanceLevel,
    val distanceM: Float?,
    val pan: Float,
    val isUrgent: Boolean,
    val clockHour: Int = 12,
    val direction: DirectionSector = DirectionSector.FRONT,
)

object SpatialMath {
    fun toDirection(centerX: Float): DirectionSector
    fun toClockHour(centerX: Float): Int
    fun estimateDistanceMeters(
        item: DetectedItem,
        depthEstimate: DepthEstimate? = null,
    ): Float?
    fun toSpatialAlert(
        item: DetectedItem,
        fovDeg: Float = 70f,
        sensitivity: Float = 1.0f,
        depthEstimate: DepthEstimate? = null,
    ): SpatialAlert?
}
```

### `DepthAnalyzer`
Source: [`DepthAnalyzer.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/DepthAnalyzer.kt)

Analyzes MiDaS-small inverse-depth maps across 5 horizontal sectors, separating flat close walls/doors (`wall_or_door`), localized close surfaces (`close_surface`), open corridors (`null`), and lower-center non-linear step-down/drop-off hazards (`hasDropOffAhead` → urgent `"drop_off"` `SpatialAlert` when `blockingZone == null`).

```kotlin
object DepthAnalyzer {
    fun analyzeInverseDepth(
        depthMap: FloatArray,
        width: Int,
        height: Int,
        latencyMs: Long,
        sensitivity: Float = 1.0f,
    ): DepthEstimate

    fun estimateSectorDistanceM(
        estimate: DepthEstimate?,
        direction: DirectionSector,
    ): Float?

    fun toSpatialAlert(estimate: DepthEstimate): SpatialAlert?
}
```

### `ApproachTracker`
Source: [`ApproachTracker.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/ApproachTracker.kt)

Estimates closing speed (`m/s`) and time-to-collision (`TTC`) while holding baselines across high-FPS frames (`dtMs >= minDeltaTimeMs` or receding distance).

```kotlin
data class ApproachRisk(
    val label: String,
    val direction: DirectionSector,
    val distanceM: Float,
    val closingSpeedMps: Float,
    val ttcSeconds: Float,
    val pan: Float,
    val isImminent: Boolean,
)

class ApproachTracker(
    private val minDeltaTimeMs: Long = 200L,
    private val maxSampleAgeMs: Long = 1_600L,
) {
    fun update(
        items: List<DetectedItem>,
        nowMs: Long,
        sensitivity: Float = 1.0f,
    ): ApproachRisk?

    fun clear()
}
```

---

## 9. Voice Intent Parsing & Retry Policy (`kotlin/core`)

### `IntentParser` & `ResponseVerbosity`
Source: [`IntentModels.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/IntentModels.kt)

Bilingual EN / Cantonese intent router covering navigation, reading, targeting/pointing, HK daily-life modes, retry, and live sensitivity adjustment.

```kotlin
enum class ResponseVerbosity { BRIEF, NORMAL, DETAILED }
fun parseResponseVerbosity(raw: String?): ResponseVerbosity

enum class AssistMode {
    DESCRIBE_SCENE,
    OCR,
    ENLARGE,
    FIND_OBJECT,
    CHECK_CROSSWALK,
    CHECK_CURRENCY,
    CHECK_EXPIRY,
    OBSTACLE_START,
    OBSTACLE_STOP,
    RETRY,
    SET_SENSITIVITY,
    ASK_QA,
    UNKNOWN,
}

data class ParsedIntent(
    val mode: AssistMode,
    val targetObject: String? = null,
    val sensitivity: Float? = null,
    val maxDistanceM: Float? = null,
    val rawQuery: String,
)

object IntentParser {
    fun parse(utterance: String, languageHint: String? = null): ParsedIntent
    fun isPointingQuery(query: String?): Boolean
}
```

### `RetryPolicy` & `runWithRetryPrompt`
Source: [`InputModels.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/InputModels.kt)

```kotlin
data class RetryPolicy(
    val maxRetries: Int = 1,
    val promptOnFailure: Boolean = true,
)

suspend fun <T> runWithRetryPrompt(
    policy: RetryPolicy,
    block: suspend () -> Result<T>,
    promptOnFailure: (suspend (Throwable, attempt: Int) -> Boolean)? = null,
): Result<T>
```

---

## 10. Metric Depth Calibration, Tracking & Motion Sensor Source (`kotlin/core` & `kotlin/core-android`)

### `MotionSensorLocation` & `DeviceCapabilities.motionSensorLocation`
Source: [`Models.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/Models.kt)

```kotlin
enum class MotionSensorLocation {
    /** No camera-attached IMU (video playback, phone-tethered glasses such as Rokid). */
    NONE,
    /** App runs rigidly with the camera (live phone back camera, RayNeo/INMO runtime OS). */
    HOST_DEVICE,
}
// Added at the end of DeviceCapabilities:
// val motionSensorLocation: MotionSensorLocation = MotionSensorLocation.NONE
```

### `CameraGeometry`, `CameraPosition`, `DepthCalibrator` & `pitchDownFromGravityDeg`
Source: [`CameraGeometry.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/CameraGeometry.kt)

```kotlin
enum class CameraPosition(val heightRatio: Float) { GLASSES(0.93f), PHONE_CHEST(0.76f) }

data class CameraGeometry(
    val heightM: Float,
    val vFovDeg: Float,
    val pitchDownDeg: Float? = null,
    val pitchSearchHalfWidthDeg: Float = 8f,
)

const val DEFAULT_PITCH_PRIOR_PHONE_CHEST_DEG = 12f
const val DEFAULT_PITCH_PRIOR_GLASSES_DEG = 10f
const val NO_SENSOR_PITCH_HALF_WIDTH_DEG = 12f

fun cameraHeightFor(userHeightCm: Int, position: CameraPosition): Float
fun pitchDownFromGravityDeg(ax: Float, ay: Float, az: Float): Float?

data class DepthCalibrationResult(
    val valid: Boolean,
    val scale: Float = 0f,
    val shift: Float = 0f,
    val pitchDownDeg: Float = 0f,
    val rSquared: Float = 0f,
    val binsUsed: Int = 0,
) {
    fun toMetricDepth(inverseDepth: Float): Float
}

class DepthCalibrator(emaAlpha: Float = 0.3f) {
    fun reset()
    fun calibrate(depthMap: FloatArray, width: Int, height: Int, geometry: CameraGeometry): DepthCalibrationResult
}
```

### `AndroidCameraGeometry`
Source: [`AndroidCameraGeometry.kt`](../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidCameraGeometry.kt)

Reads back-camera vFOV from `CameraCharacteristics` (fallback `60°` portrait / `40°` landscape), consumes gravity vectors from `AndroidMotionMonitor` (only when `motionSource == HOST_DEVICE`, otherwise uses `12°/10° ± 12°` prior), owns the shared `DepthCalibrator`, and supports `pitchOffsetDeg` (`-30°..30°`) and `describe()`.

### `ObstacleTracker`
Source: [`ObstacleTracker.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/ObstacleTracker.kt)

```kotlin
class ObstacleTracker(
    iouThreshold: Float = 0.3f,
    trackExpiryMs: Long = 1_500L,
    voteWindowMs: Long = 1_500L,
    emaAlpha: Float = 0.4f,
    jumpThresholdFrac: Float = 0.40f,
    tallConfusionMinShare: Float = 0.60f,
) {
    fun reset()
    fun update(items: List<DetectedItem>, nowMs: Long): List<DetectedItem>
    companion object {
        fun normalizeTrackLabel(raw: String): String
        fun roundToHalfMeter(distanceM: Float?): Float?
    }
}
```

### Extended `DepthAnalyzer` & `SpatialMath` Signatures
- `DepthAnalyzer.analyzeInverseDepth(depthMap, width, height, latencyMs, sensitivity = 1.0f, geometry: CameraGeometry? = null, calibrator: DepthCalibrator? = null): DepthEstimate` — populates `metricGrid` (`32×32` metres), `calibrated`, `calibScale`, `calibShift`, `pitchDownDeg`, and `wallAhead` (`60%` of ROI `x=0.35..0.65, y=0.22..0.60` within `±20%` of median `< 1.5 m * sensitivity`; uncalibrated fallback available).
- `SpatialMath.estimateDistanceMeters(item, depthEstimate = null, geometry: CameraGeometry? = null): Float?` — fuses ground-contact (`0.50`), box-lower-half metric depth (`0.35`), and FOV-aware pinhole (`0.15`) when calibrated; falls back to legacy sector/pinhole blend otherwise. `SpatialMath.toSpatialAlert()` derives `CLOSE`/`NEAR`/`FAR` from calibrated metres (suppressing `distanceM` when a huge box contradicts far metres).

---

## 11. Shared Helper APIs (2027-01-01)

These helpers were extracted from the Blind Helper sample so other apps can reuse them.
Previously documented separately in `vision-assist-sdk-new-functions.md`.

### `AssistLanguage` (`kotlin/core`)
Source: [`AssistLanguage.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/AssistLanguage.kt)

Normalizes model/speech language tokens (raw `yue`/`en`, locale codes, or Chinese labels) into
one branch and platform tag. Replaces the sample app's former `LanguageHelper`.

```kotlin
object AssistLanguage {
    fun isCantonese(modelLanguage: String?): Boolean
    fun isEnglish(modelLanguage: String?): Boolean
    fun recognitionLanguageTag(modelLanguage: String?): String // "yue-Hant-HK" or "en-US"
    fun ttsLanguageTag(modelLanguage: String?): String         // "yue-HK" or "en-US"
    fun ocrLanguageHint(modelLanguage: String?): String        // "yue" or "en"
}
```

Cantonese tokens: `yue`, `yue-hk`, `zh`, `zh-hk`, `zh-hant`, `zh-hant-hk`, `cantonese`,
`cantonese-hk`, `粵語`, `廣東話`, `中文`. English tokens: `en`, `en-us`, `en-gb`, `en-au`,
`en-za`, `en-ca`, `english`. Case/whitespace-insensitive; `null`/unknown defaults to English.

### `ObstacleNarration` (`kotlin/core`)
Source: [`ObstacleNarration.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/ObstacleNarration.kt)

Pure-Kotlin EN / Hong Kong Cantonese obstacle speech and ranking helpers.

```kotlin
object ObstacleNarration {
    fun directionPhrase(direction: DirectionSector, cantonese: Boolean): String
    fun localizedObstacleNoun(label: String, cantonese: Boolean): String
    fun formatShortObstacleDistance(distanceM: Float?, cantonese: Boolean): String?
    fun formatApproxDistance(distanceM: Float?, cantonese: Boolean): String?
    fun formatSpatialWarning(alert: SpatialAlert, cantonese: Boolean): String
    fun isGenericObstacleLabel(label: String): Boolean
    fun obstaclePriorityWeight(label: String): Float
    fun shouldSuppressFridgeFalsePositive(item: DetectedItem): Boolean
    fun formatSensitivity(value: Float): String
}
```

- `formatShortObstacleDistance`: half-metre spoken rounding up to `3.25 m`; `null` above that.
- `formatApproxDistance`: approximate Find Object distance up to `3.5 m`.
- `formatSpatialWarning`: e.g. `"正前有門，1米"` / `"Door front, 1m"`; distance only for `CLOSE`
  or `distanceM <= 1.5 m`; `drop_off` maps to `"正前有落差"` / `"Drop-off ahead"`.
- `obstaclePriorityWeight`: `1.6f` for doors/stairs/escalators/curbs/drop-offs/pillars/walls,
  `0.45f` for refrigerators, `1.0f` otherwise.
- `shouldSuppressFridgeFalsePositive`: filters low-confidence (`< 0.62`) tall doorway-like
  `refrigerator` detections.
- `formatSensitivity`: clamps to `0.5..2.0` with a US decimal dot.

### `DetectionModelSelector` (`kotlin/core`)
Source: [`DetectionResult.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/DetectionResult.kt)

```kotlin
object DetectionModelSelector {
    fun isLocalOnly(model: DetectionModel): Boolean
    fun selectLocal(
        fallbackOfflineActive: Boolean,
        selectedDetectionModel: DetectionModel,
    ): DetectionModel
    fun selectLocal(
        fallbackOfflineActive: Boolean,
        selectedDetectionModel: DetectionModel,
        perfMode: String,
    ): DetectionModel // legacy HYBRID + perf-tier compatibility
    fun profileName(selectedDetectionModel: DetectionModel): String
    fun depthIntervalMs(selectedDetectionModel: DetectionModel): Long
}
```

`fallbackOfflineActive -> BALANCED_LITE2`; any explicit local model wins; the legacy 3-arg
overload maps `HYBRID` + `fast_depth/high_accuracy/balanced` only for old installs.
Cloud hybrid assist is an independent app toggle, not a `DetectionModel` choice.

### `IntentParser.extractFollowUpPrompt` (`kotlin/core`)
Source: [`IntentModels.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/IntentModels.kt)

```kotlin
fun extractFollowUpPrompt(targetObject: String?, rawQuestion: String): String
```

Prefers a non-blank target and strips bare `follow up` / `ask again` / `追問` prefixes and
surrounding punctuation.

### `BoundingBoxNorm.iou` (`kotlin/core`)
Source: [`VisionModels.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/VisionModels.kt)

```kotlin
fun BoundingBoxNorm.iou(other: BoundingBoxNorm): Float
```

Standard IoU of two normalized boxes, shared by `ObstacleTracker` and apps pinning/deduplicating
boxes across frames.

### `SpatialMath.panForDirection` (`kotlin/core`)
Source: [`SpatialMath.kt`](../kotlin/core/src/commonMain/kotlin/com/xgglass/core/SpatialMath.kt)

```kotlin
fun panForDirection(direction: DirectionSector): Float
```

Stereo pan `-0.8` / `-0.4` / `0` / `0.4` / `0.8` for `LEFT` / `FRONT_LEFT` / `FRONT` /
`FRONT_RIGHT` / `RIGHT`. `toSpatialAlert()` now reuses `toClockHour()` internally.

### `AndroidImageProcessor.decodeSampledBitmap` (`kotlin/core-android`)
Source: [`AndroidImageProcessor.kt`](../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidImageProcessor.kt)

```kotlin
suspend fun decodeSampledBitmap(
    bytes: ByteArray,
    maxDim: Int = 1080,
    mutable: Boolean = false,
): Bitmap?
```

Bounds-first sampled decode on `Dispatchers.Default`; doubles `inSampleSize` until both
dimensions are `<= maxDim`; returns `null` for empty/invalid data. Replaces duplicated activity
helpers and the unused `AndroidImagePreprocessor.decodeScaledBitmap`.

### `AndroidDetectionOverlay.drawDetectionBoxes` (`kotlin/core-android`)
Source: [`AndroidDetectionOverlay.kt`](../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidDetectionOverlay.kt)

```kotlin
object AndroidDetectionOverlay {
    fun drawDetectionBoxes(source: Bitmap, items: List<DetectedItem>): Bitmap
}
```

Draws shared green boxes and `<label> <confidence>% · <distance>m` pills on a preview bitmap;
copies to `ARGB_8888` if needed. Caller owns the returned bitmap.

### Migration Notes

- `samples/blind-helper/.../LanguageHelper.kt` removed — use `AssistLanguage`.
- Per-activity decode/overlay copies removed — use `AndroidImageProcessor` +
  `AndroidDetectionOverlay`.
- `checkCrosswalkCommand` / `checkCurrencyCommand` / `checkExpiryCommand` share
  `runHighDetailVisionTool`; `read_text` reuses the shared offline OCR fallback.
- Dead badge/section/string helpers removed from `Indicator.kt`, `MainActivity.kt`, `UiStrings.kt`.

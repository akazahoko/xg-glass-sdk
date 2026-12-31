# Blind Helper (`xg-glass-sdk`) — Project Summary Snapshot

> **Snapshot date:** 2026-12-31  
> **Git `HEAD`:** `349f831` on `main` *(pinned green box on all 4 obstacle alert paths, `ObstaclePolicy` hazard/blocking-only filter + uncertain → `"Obstacle"`, Cloud JSON `1.0 s` walk / `3.5 s` still / `1.8 s` dedupe fusion, plus AI-first accuracy & instant `EN` ↔ `繁體中文` UI toggle)*  
> **Purpose:** Complete, self-contained reference to reload project context cleanly after `/compact` or share progress with teammates. *(Contains zero API keys or secrets.)*

---

## 1. Project Overview, Team & Deadlines

- **Project:** HKUST ECE Final Year Project (**MZ02**) — *xg.glass: Unified Smart Glasses Development SDK* (reference app: **Blind Helper** for visually impaired users)
- **Supervisor:** Prof. Zili Meng (`zilim@ust.hk`)
- **Team Members (MZ02 Proposal, 30/09/2026):**
  - CHAU Sai Fung (`21065388`)
  - CHEUNG Chin Ho (`21065338`)
  - FONG Ka Po (`21057628`)
- **Repositories:**
  - Local workspace: `c:\Users\Chris\Documents\GitHub\xg-glass-sdk`
  - `origin`: `https://github.com/akazahoko/xg-glass-sdk.git`
  - `upstream`: `https://github.com/hkust-spark/xg-glass-sdk.git`
- **Key Deadlines:**
  | Date | Deliverable |
  |---|---|
  | **13 Jan 2027, 23:59** | **Progress report** (Canvas + FYPMS) and **mid-term poster** (FYPMS) |
  | **25 Jan 2027** | Poster stands set up (LTK & LTJ communal area) |
  | **27 Jan 2027, before 1:00 PM** | Print & mount poster (up to HKD 200 reimbursed) |
  | **27 Jan 2027, 1:45 PM** | Mid-term Progress Day registration & ~5-min pitch (2:00–5:30 PM, LTK) |

---

## 2. Local Dev Environment & Workflow Rules

- **Shell:** Windows PowerShell 5.1 — use `;` (never `&&` / `||`).
- **Managed JDK 21 (required — Android Studio's JDK 25 breaks AGP/Gradle):**
  ```powershell
  $env:JAVA_HOME = "$env:USERPROFILE\.xg-glass\jdk\jdk-21.0.13.1+2"
  ```
- **Android Studio & SDK:** `D:\android studio` | SDK at `C:\Users\Chris\AppData\Local\Android\Sdk` (Platforms `36.1` / `37.0`, Build Tools `36.0.0`, WHPX enabled).
- **Emulator:** `Medium_Phone_API_37.0` (`emulator-5554`). Start from Android Studio Device Manager so the window is visible; install APKs via `adb install -r samples\blind-helper\app\build\outputs\apk\debug\app-x86_64-debug.apk`.
- **Git Push:** Commit locally on `main` and click **`Push origin`** in **GitHub Desktop** (avoids Windows GCM hangs in terminal).
- **AI Endpoint (No VPN needed in HK):**
  - **HKUST GenAI API:** `https://hkust.azure-api.net/hkust-genai/v1/chat/completions`
  - **Auth header:** `api-key: <key>` for `azure-api.net` (else `Authorization: Bearer <key>`).
  - *Google AI Studio Gemini API is region-blocked in Hong Kong — never use/recommend VPN.*
  - Free HKD 8/month student quota from `hkust.developer.azure-api.net`.
- **Cached Test Videos** (outside repo in `C:\Users\Chris\.xg-glass\video_cache\`): `yt_7VyDBm8hzaQ.mp4` (`2,558,811` bytes), `yt_x_UO_YQAD_k.mp4` (71 s, 16.48 MiB), `yt_L_w5Dc2m5XI.mp4` (63 s, 13.73 MiB), `yt_oL5bVJVoNMQ.mp4` (64 s, 10.28 MiB).
- **Security / Git hygiene:** Never commit API keys, `local.properties`, `*.lc`, keystores, or personal test photos (`samples/blind-helper/benchmarks/images/*` except `.gitkeep` are gitignored).
- **Standard Verification Commands:**
  ```powershell
  # Root SDK tests + all 4 device adapters
  $env:JAVA_HOME="$env:USERPROFILE\.xg-glass\jdk\jdk-21.0.13.1+2"
  .\gradlew.bat :core:testAndroidHostTest :core-android:testDebugUnitTest :device-simulator:compileDebugKotlin :device-rokid:compileDebugKotlin :device-rayneo-runtime:compileDebugKotlin :device-inmo-runtime:compileDebugKotlin

  # Blind Helper app build
  Push-Location samples\blind-helper
  .\gradlew.bat :xgglass_app_logic:compileDebugKotlin :app:assembleDebug
  Pop-Location
  ```

---

## 3. Current System Architecture (`HEAD = 349f831`)

### `kotlin/core` (Pure Kotlin / KMP)
- **`Audio.kt`:** `AudioSource.Tts(text, languageTag = null)`
- **`Models.kt`:** `DeviceCapabilities.canTriggerHaptics = false`
- **`GlassesClient.kt`:** `stopAudio()`, `triggerHaptic(HapticPattern)`, `ocrExtract(data, options)`, `detectorExtraction(data, options)`, `estimateDepth(data)`, `estimateDepth(data, sensitivity)` (all with safe default implementations so adapters stay source-compatible).
- **`ImageProcessingModels.kt`:** `CropUpscaleOptions` (extended with `filter: LowVisionFilter = LowVisionFilter.NORMAL` and `superResSharpen: Boolean = false`), `LowVisionFilter` (`NORMAL`, `SHARPEN`, `HIGH_CONTRAST`, `INVERT`, `YELLOW_ON_BLACK`), `parseLowVisionFilter()`, `ImageFilterMath` (`applyUnsharpMask`, `applyYellowOnBlack`), `CaptureIssue` (`OK`, `TOO_DARK`, `OVEREXPOSED`, `TOO_BLURRY`), `CaptureQuality`, `classifyCaptureQuality(meanLuma, sharpnessScore)` with relaxed real-phone indoor thresholds (`sharpness < 5.0f`, `meanLuma < 18f`).
- **`WakeWordMatcher.kt`:** Pure-Kotlin `WakeWordConfig`, `WakeWordMatch`, and `WakeWordMatcher` (`DEFAULT_WAKE_PHRASES` with 7 EN + 6 Cantonese/ZH wake phrases, longest-first case-insensitive `match` with punctuation stripping, `matchAny`).
- **`ObjectLocatorParser.kt`:** Pure-Kotlin target-object matcher with expanded EN/Cantonese aliases (door adds `"門口"`, `"出口"`, `"exit"`; bottle adds `"水樽"`, `"water bottle"`; elevator adds `"扶手電梯"`; added `toilet`/`washroom`/`restroom` and `vending machine`; longest-key specificity preserved so `"門"` does not match `"門牌"` and `"exit sign"` still resolves to `"wet floor sign"`), `padBox()`, and Vision AI JSON bbox parser (`0..1000` & `0..1`, fenced JSON, `"found": false`).
- **`ObjectFinderMath.kt`:** Pure-Kotlin **`FinderGuidance`** (`TURN_LEFT`, `SLIGHT_LEFT`, `CENTERED`, `SLIGHT_RIGHT`, `TURN_RIGHT`), **`FinderMatch`** (`label`, `box`, `centerX`, `pan`, `guidance`, `estimatedDistanceM`, `confidence`), and **`ObjectFinderMath`** (`toGuidance`, `beepIntervalMs`, `locateBest` via `ObjectLocatorParser.matchLocalItem` + `SpatialMath.estimateDistanceMeters`).
- **`HandPointerMath.kt`:** Pure-Kotlin 21-point hand-landmark pointing-gesture detector (projects target past fingertip along `PIP → TIP`, rejects fists/open palms) and target crop snapping (`toTargetCropBox()`).
- **`DetectionResult.kt`:** `DetectionModel` (`YOLO`, `YOLO_OPEN_VOCAB`, `FAST_LITE`, `BALANCED_LITE2`, `MLKIT`, `VISION_AI`, `HYBRID`), `DetectionOptions` (includes `confidenceThreshold = 0.35f`), `DetectionResult`.
- **`VisionModels.kt`:** `BoundingBoxNorm`, `DetectedItem`, `DetectorBackend`, `DirectionSector` (`LEFT`, `FRONT_LEFT`, `FRONT`, `FRONT_RIGHT`, `RIGHT`), `DepthEstimate` (extended with `blockingZone`, `blockingClockHour`, `blockingDirection`, `sectorDistancesM`, `isFlatCloseSurface`, `rawCenterScore`, `hasDropOffAhead = false`, `dropOffConfidence = 0f`, plus Phase 1 metric fields `metricGrid: FloatArray? = null`, `calibrated = false`, `calibScale`, `calibShift`, `pitchDownDeg`, `wallAhead = false`), `HapticPattern`.
- **`CameraGeometry.kt`:** Pure-Kotlin `CameraPosition` (`GLASSES` ×0.93, `PHONE_CHEST` ×0.76), `CameraGeometry(heightM, vFovDeg, pitchDownDeg, pitchSearchHalfWidthDeg)`, `cameraHeightFor()`, `pitchDownFromGravityDeg()`, default priors (`12°` phone chest, `10°` glasses, `±12°` no-sensor half-width), `DepthCalibrationResult`, and stateful `DepthCalibrator` (floor ROI `x=0.30..0.70, y=0.62..0.97` in 12 row bins, least-squares `inv = s*(1/d) + t`, valid if `s>0`, `R²>=0.6`, `>=6` bins, EMA `α=0.3`).
- **`Models.kt`:** `DeviceCapabilities.canTriggerHaptics = false`, `motionSensorLocation: MotionSensorLocation = MotionSensorLocation.NONE` (`HOST_DEVICE` on live Simulator, RayNeo runtime, INMO runtime; `NONE` on video playback and phone-tethered Rokid).
- **`ObstacleTracker.kt`:** Pure-Kotlin greedy IoU `>=0.3` tracker (1.5 s expiry), confidence-weighted label voter (`door`/`closed door` → `door`, tall-rectangle confusion group `<0.6` share → `"obstacle"`), and distance EMA (`α=0.4`) with 2-frame gate on `>40%` jumps + `roundToHalfMeter()`.
- **`ObstaclePolicy.kt`:** Pure-Kotlin obstacle alert policy shared by on-device filtering and cloud fallback parsing: `ObstacleCategory` (`HAZARD`, `BLOCKING`, `NON_BLOCKING`), `FilteredObstacle`, `CloudObstacleParsed`, `evaluateForObstacleAlert(item, sensitivity)` (filters to collision/trip hazards and large path-blocking obstacles; uncertain/low-confidence/`close_surface`/`object` labels become `"obstacle"`), `sectorAlertBox(direction, isDropOff)`, `inferDirectionFromText()`, and `parseCloudObstacleResponse(rawText)` (pure-Kotlin `JsonObjectScanner` supporting `[ymin,xmin,ymax,xmax]` in `0..1000` or `0..1` + fenced JSON + plain-text fallback, zero `org.json` dependency).
- **`ApproachTracker.kt`:** Pure-Kotlin **`ApproachRisk`** (`label`, `direction`, `distanceM`, `closingSpeedMps`, `ttcSeconds`, `pan`, `isImminent`) and **`ApproachTracker`** (`minDeltaTimeMs = 200L`, `maxSampleAgeMs = 1_600L`, corridor-only TTC with `minSpeed = 0.95f` and `2.8 s` cooldown in `BlindHelperEntry`, `update(items, nowMs, sensitivity)`, `clear()`). Holds baselines across high-FPS frames (`dtMs >= 200ms` or receding distance) for 30 FPS-safe TTC estimation.
- **`StillnessDetector.kt`:** Pure-Kotlin low-pass gravity filter (`motionDeltaThreshold = 0.45f`, `stillnessDelayMs = 5_000L`) with `onAcceleration(ax, ay, az, nowMs)`, `isStationary(nowMs)`, and `reset()`.
- **`YoloPostProcessor.kt`:** Pure-Kotlin YOLOv8 / YOLOE decoder generalized via `labels: List<String> = COCO_LABELS` (supports standard `[1, 4+C, N]`, `-seg` tensors with trailing mask coeffs like `[1, 106, 2100]`, and NMS-free `decodeEndToEnd`), plus `YoloOutputLayout` / `YoloTensorSelection`, `classifyOutputShape()`, and `selectDetectionTensor()` (checks `STANDARD` before `END_TO_END` with bounded stride `6..64` so `[1, 106, 2100]` and `[1, 84, 8400]` are never misclassified as end-to-end), plus Door (`1.25×`) vs Refrigerator (`0.60×`) weighting and raw-top swap to prevent closed doors from being misread as refrigerators.
- **`SpatialAudioPcm.kt`:** Pure-Kotlin constant-power stereo 16-bit PCM double-beep (`"bib-bib"`) synthesizer for directional left/center/right spatial beacons, plus **`EarconType`** (`CAPTURE`, `THINKING`, `LISTENING`, `READY`, `ERROR`) and **`generateEarcon()`** (centered stereo PCM chimes with 6 ms fades & clamping).
- **`SsdPostProcessor.kt`:** Pure-Kotlin 90-slot EfficientDet-Lite0 / Lite2 SSD decoder (`[ymin, xmin, ymax, xmax]`, skips `???` placeholders).
- **`DepthAnalyzer.kt`:** Pure-Kotlin 5-sector (`LEFT / FRONT_LEFT / FRONT / FRONT_RIGHT / RIGHT`) inverse-depth analyzer for MiDaS-small; reports per-sector distance estimates (`sectorDistancesM` + `estimateSectorDistanceM()`), picks the genuinely closest sector instead of forcing `CENTER`, separates flat close walls/closed doors (`cv < 0.16f`, `<= 0.85 m`, `minInv >= 820f`), localized close surfaces (`<= 0.92 m`, standout `>= 0.85`), open corridors (quiet), and **lower-center non-linear drop-off/cliff detection** (`x in 0.30..0.70`, `near = 0.78..0.94`, `ahead = 0.60..0.76`, `mid = 0.45..0.60`, populating `hasDropOffAhead`/`dropOffConfidence` and emitting urgent `CLOSE` `"drop_off"` `SpatialAlert` in `toSpatialAlert()` when `blockingZone == null`).
- **`SpatialMath.kt`:** 5 plain directional sectors (`LEFT`: `< 0.18`, `FRONT_LEFT`: `< 0.38`, `FRONT`: `0.38..0.62`, `FRONT_RIGHT`: `<= 0.82`, `RIGHT`: `> 0.82`; legacy `clockHour` kept for compatibility), fused approximate distance estimation (`estimateDistanceMeters` combining 60% MiDaS sector depth + 40% class-height pinhole fallback), tighter proximity (`NEAR`: `area >= 0.16f` or `height >= 0.45f`; `CLOSE`: `area >= 0.28f` or `height >= 0.62f`), filters high non-walking items (`bottom < 0.42f && area < 0.25f`), pan/azimuth, sensitivity scaling.
- **`IntentModels.kt`:** EN & Cantonese `IntentParser.parse()` (routes commands incl. `AssistMode.FIND_OBJECT`, `CHECK_CROSSWALK`, `CHECK_CURRENCY`, `CHECK_EXPIRY`, `RETRY`, `SET_SENSITIVITY`, **`FOLLOW_UP`**, **`REPEAT_LAST`**, **`HELP`**, **`SET_QUIET_MODE`** with `quietMode: Boolean?`, and **`IDENTIFY_ITEM`** vs `ASK_QA`, extracts `ENLARGE`, `FIND_OBJECT`, and `FOLLOW_UP` targets, without matching generic `"price"` alone), plus **`ResponseVerbosity`** (`BRIEF`, `NORMAL`, `DETAILED`) and **`parseResponseVerbosity()`**.
- **`ConversationContext.kt`:** Pure-Kotlin multi-turn memory (`ConversationTurn`, `maxTurns = 3`, `ttlMs = 60_000L`) with `record(jpegBytes, userPrompt, assistantReply, nowMs)`, `activeImageBytes(nowMs)`, `activeHistory(nowMs)`, `hasActiveSession(nowMs)`, and `clear()`.
- **`DocumentFramingMath.kt`:** Pure-Kotlin pre-capture document framing heuristic (`FramingDirection`, `FramingAssessment`, `assess(textBoxes, sharpnessScore)` returning `READY`, `NO_TEXT`, `MOVE_LEFT/RIGHT/UP/DOWN/BACK/CLOSER`, or `HOLD_STEADY`).
- **`ColorIdentifierMath.kt`:** Pure-Kotlin center 36%×36% RGB→HSV color classifier (`ColorResult`, `identifyFromArgbPixels`) mapping to 12 everyday EN/Cantonese colors (`black/黑色`, `white/白色`, `gray/灰色`, `red/紅色`, `orange/橙色`, `yellow/黃色`, `green/綠色`, `cyan/淺藍色`, `blue/藍色`, `purple/紫色`, `pink/粉紅色`, `brown/啡色`).
- **`VisionAssistCoreTest.kt`:** Unit tests (**83 tests** in `:core:testAndroidHostTest`) covering `SpatialMath`, `ObstaclePolicy` (category classification, blocking/hazard filtering, uncertain → `"obstacle"`, `sectorAlertBox`, `parseCloudObstacleResponse` JSON + plain-text + code fence), `IntentParser` (incl. `FOLLOW_UP`, `REPEAT_LAST`, `HELP`, `SET_QUIET_MODE`, `IDENTIFY_ITEM`, pointing, HK modes, `RETRY`, `SET_SENSITIVITY`), `ConversationContext`, `DocumentFramingMath`, `ColorIdentifierMath`, `ObjectFinderMath`, `WakeWordMatcher`, `parseLowVisionFilter`, `ImageFilterMath`, `YoloPostProcessor` (incl. Door > Refrigerator weighting), `SpatialAudioPcm`, `parseResponseVerbosity`, `DepthAnalyzer`, `ApproachTracker`, `StillnessDetector`, `SsdPostProcessor`, `ObjectLocatorParser`, `HandPointerMath`, `classifyCaptureQuality`, and `runWithRetryPrompt`.

### `kotlin/core-android` (Android Runtime)
- **Dependency:** `com.google.mlkit:object-detection:17.0.2`, `text-recognition:16.0.1`, `text-recognition-chinese:16.0.1`, `org.tensorflow:tensorflow-lite:2.16.1`, `com.google.mediapipe:tasks-vision:0.10.26`.
- **`VisionAiClient.kt`:** OpenAI-compatible Vision LLM HTTP client (`api-key` vs `Bearer`, JPEG compression, latency tracking, and optional multi-turn `history: List<Pair<String, String>> = emptyList()`).
- **`AndroidOcrEngine.kt`:** `MLKIT_CHINESE` (mixed `zh+en`), `MLKIT_LATIN`, `VISION_AI`, `HYBRID` (**AI-first** when online with automatic offline `MLKIT_CHINESE` fallback for higher menu/price accuracy; `detail = "high"`), plus EXIF-aware `detectTextBoxes(data)` for pre-capture document framing.
- **`AndroidYoloDetector.kt`:** Memory-mapped XNNPACK (2–4 threads, `availableProcessors().coerceIn(2, 4)`) YOLOv8/YOLOE TFLite (reusable letterbox `Bitmap`, fast EXIF APP1 skip, `inSampleSize` decoding at `320px` for OV / `640px` for YOLOv8n, `Mutex`-guarded); uses `YoloPostProcessor.classifyOutputShape()` / `selectDetectionTensor()` to route cleanly between `yolov8n_float16.tflite` (COCO `[1, 84, 8400]`), `blind_nav_ov.tflite` + `blind_nav_labels.txt` (curated 70-class open-vocab `YOLOE-26n @ 320px` `[1, 106, 2100]`, `confidenceThreshold = 0.28f`), and NMS-free end-to-end (`N <= 500 && K in 6..64`) tensors.
- **`AndroidSpatialAudioPlayer.kt`:** Non-blocking stereo directional `"bib-bib"` radar beacon plus **`playEarcon(type)`** using shared `playStereoPcm()` (`AudioTrack`, `USAGE_ASSISTANCE_SONIFICATION`, mixes alongside TTS) with a separate `isEarconPlaying` guard and clean `AudioTrack` stop/release.
- **`AndroidLiteObjectDetector.kt`:** Memory-mapped XNNPACK (2–4 threads) EfficientDet INT8 switching cleanly between `efficientdet_lite0_int8.tflite` (`320×320`) and `efficientdet_lite2_int8.tflite` (`448×448`, `detectLite2()`), reusable scaled `Bitmap`/`Canvas` & output `ByteBuffer`s, fast EXIF APP1 skip, `allocateTensors()`, `inSampleSize`, hardened `scores` vs `classes` via tensor names / value ranges / fractional checks.
- **`AndroidDepthEstimator.kt`:** Memory-mapped XNNPACK 2-thread MiDaS-small TFLite (`256×256`, ImageNet norm, NHWC/NCHW + dynamic output shapes, reusable scaled `Bitmap`/`Canvas`, fast EXIF APP1 skip, `inSampleSize`), passing `AndroidCameraGeometry.current(w, h)` and `AndroidCameraGeometry.calibrator` into `DepthAnalyzer.analyzeInverseDepth()`.
- **`AndroidCameraGeometry.kt`:** Reads back-camera vFOV from `CameraCharacteristics` (fallback `60°` portrait / `40°` landscape), holds `motionSource`, `userHeightCm` (`170` default), `position` (`PHONE_CHEST`/`GLASSES`, default `auto` in app), `pitchOffsetDeg` (`-30°..30°`), gravity-derived pitch via `pitchDownFromGravityDeg()` (only when `motionSource == HOST_DEVICE`, else `12°/10° ± 12°` prior), `describe()`, and the shared `DepthCalibrator`.
- **`AndroidObjectDetector.kt`:** ML Kit fallback (`SINGLE_IMAGE_MODE`, EXIF rotation + upright box normalization); `init()`/`close()` manage ML Kit, YOLO, Lite, and Depth together, plus the shared `AndroidFrameDecodeCache` (per-stage `StageTimings` recorded).
- **`AndroidDetectionEngine.kt`:** Dispatches `YOLO`, `YOLO_OPEN_VOCAB` (falls back to `YOLO` → `MLKIT`), `BALANCED_LITE2` (falls back to `FAST_LITE` → `YOLO`), `FAST_LITE`, `YOLO11_NANO` (falls back to `YOLO`), `SSD_MOBILENET_V2` (falls back to `FAST_LITE`), `MLKIT`, `VISION_AI` (streamlined 5-way plain directions prompt, `<= 6 words`), and `HYBRID` (YOLO-first with ML Kit fallback).
- **`AndroidMultilingualTts.kt`:** HK Cantonese (`yue-hk-x-yud-local` / `yue-HK`) & `en-US` WAV synthesis + direct `speakDirectly(..., speechRate)` (cached voice selection + speech-rate tracking to avoid redundant binder IPC, `zh-TW`/`zh` fallback when HK Cantonese voice data isn't installed); overrides `onStop()`, releases `activeDone` instantly on `stop()` so the TTS mutex never stalls, and stops speech cleanly on coroutine cancellation (`NonCancellable`).
- **`AndroidSpeechRecognizer.kt`:** Single-utterance STT (`en-US` / `yue-Hant-HK`); pauses/resumes `AndroidWakeWordListener` inside `listenMutex` (`pauseForStt()` / `finally { resumeAfterStt() }`) so background wake listening never conflicts with active voice queries.
- **`AndroidWakeWordListener.kt`:** Continuous hands-free wake-word listener (`init`, `isRunning`, `start`, `stop`, internal `pauseForStt`/`resumeAfterStt`) wrapping Android `SpeechRecognizer` on `Dispatchers.Main` with `recognizerMutex` → `Dispatchers.Main` lock ordering, `activeSession` token guards, `EXTRA_MAX_RESULTS=5`, silence timeouts (`1200L`/`1000L`), `12 s` recognition timeout, backoff up to `3 s`, and `600 ms` post-wake cooldown.
- **`AndroidHaptics.kt`:** Vibration patterns (`SHORT_TAP`, `WARNING`, `URGENT_DOUBLE`).
- **`AndroidMotionMonitor.kt`:** Accelerometer wrapper (`init(context)`, `start()`, `stop()`, `isStationary()`) feeding `StillnessDetector` with consistent `SystemClock.elapsedRealtime()` timestamps, double-register guard, and safe unregister/reset on `stop()`.
- **`AndroidImageProcessor.kt`:** Crop & upscale (`2.2×`) with progressive 2-step upscale (`outW > cropW * 1.8f` for `superResSharpen` / `SHARPEN`), all 5 `LowVisionFilter` modes (`NORMAL`, `SHARPEN`, `HIGH_CONTRAST`, `INVERT`, `YELLOW_ON_BLACK`), safe bitmap recycling, `assessCaptureQuality(jpegBytes)` (luma + 4-neighbor gradient sharpness check with **`256 px`** quality floor), plus `identifyCenterColor(jpegBytes)` and `cropCenterForItem(jpegBytes)` (center 55%×55%, max `800 px`).
- **`AndroidObjectLocator.kt`:** **AI-first** `locate()` / `locatePointedTarget()` (`preferCloud: Boolean = true`) when online with automatic local 70-class open-vocab EN/Cantonese alias fallback (`ObjectLocatorParser`) for voice-targeted `enlarge_view` and `find_object`.
- **`AndroidHandPointerDetector.kt`:** On-device MediaPipe `HandLandmarker` (`models/hand_landmarker.task`) detecting index-finger pointing gestures for offline-first pointing enlarge; catches `LinkageError` (`UnsatisfiedLinkError` when `libmediapipe_tasks_vision_jni.so` is absent on `x86_64`) and gracefully falls back to 2.2× center crop.

### `devices/*` (All 4 Android Adapters Wired)
- `SimulatorGlassesClient`, `RokidGlassesClient`, `RayNeoRuntimeGlassesClient`, and `InmoRuntimeGlassesClient` all override `ocrExtract()`, `detectorExtraction()`, `estimateDepth(data)`, and `estimateDepth(data, sensitivity)`.
- **`SimulatorGlassesClient.kt`** additionally upgrades live camera streaming to **CameraX `ImageAnalysis`** (`640×480` RAM frames, `STRATEGY_KEEP_ONLY_LATEST`, zero disk I/O, reusable `ByteArrayOutputStream` at JPEG quality `60`, up to `30 FPS` live `NATIVE` tier), logs bound camera (`BACK` vs `FRONT-mirrored`) and horizontally mirrors front-camera frames to prevent left/right flips, wires `PlayAudioOptions.speechRate` to `AndroidMultilingualTts.speakDirectly`, with `ImageCapture` fallback for local `.mp4` or single-usecase cameras; implements `canTriggerHaptics`, `stopAudio()`, `triggerHaptic()`, `AudioSource.Tts.languageTag`, and initializes `AndroidObjectDetector` (all 4 detectors/depth) on `doConnect()`.

### `samples/blind-helper` (Reference App)
- **Bundled TFLite models (all uncompressed via `noCompress += "tflite"`):**
  | Asset (`app/src/main/assets/models/`) | Size | Role |
  |---|---:|---|
  | `blind_nav_ov.tflite` | `11,026,564` B (`10.52 MB`) | Curated 70-class open-vocab `YOLOE-26n @ 320px` (`[1, 320, 320, 3]` → `[1, 106, 2100]`, ~`24.7 ms` CPU) |
  | `blind_nav_labels.txt` | `70` lines | Curated HK/campus blind-navigation classes (`door`, `glass door`, `closed door`, `stairs`, `escalator`, `curb`, `pillar`, `wet floor sign`, etc.) |
  | `efficientdet_lite2_int8.tflite` | `7,557,887` B (`7.21 MB`) | Official 4-output `TFLite_Detection_PostProcess` INT8 (`448×448`, ~`59.4 ms` CPU, Balanced default) |
  | `efficientdet_lite0_int8.tflite` | `4,563,519` B (`4.35 MB`) | Official 4-output `TFLite_Detection_PostProcess` INT8 (`320×320`, ~`23.5 ms` CPU, Fast tier) |
  | `yolov8n_float16.tflite` | `6,434,532` B (`6.13 MB`) | 80-class COCO detector (`[1, 640, 640, 3]` → `[1, 84, 8400]`, fallback) |
  | `yolo11n_int8.tflite` | `4,597,296` B (`4.38 MB`) | YOLO11n INT8 COCO (`[1, 3, 640, 640]` int8 NCHW → `[1, 84, 8400]`, new fast COCO option) |
  | `ssd_mobilenet_v2_float16.tflite` + `ssd_mobilenet_v2_anchors.bin` | `5,918,749` + `196,416` B | MediaPipe SSD-MobileNet-V2 FP16 (`256×256`, raw 2-output anchors/scores, 80 COCO classes) |
  | `midas_small_256_fp16.tflite` | `33,507,904` B (`31.95 MB`) | Monocular inverse depth (`[1, 256, 256, 3]` → `[1, 256, 256]`) |
  | `hand_landmarker.task` | `7,819,105` B (`7.46 MB`) | MediaPipe 21-point hand landmarker (uncompressed via `noCompress += "task"`, offline finger-pointing enlarge) |
- **`BlindHelperEntry.kt`:**
  - Modes (**16 commands**, 8 even 2-column rows): `Speak Welcome`, `Describe Scene`, `Read Text` (Smart Hybrid OCR + optional audio doc framing), `Enlarge View (2.2x)` (voice-targeted via `AndroidObjectLocator`, falls back to 2.2× center crop, applies `KEY_ENLARGE_FILTER` + `superResSharpen` at `800 px` / JPEG `90` with a separate natural-color `SHARPEN` crop sent to the VLM when display uses `INVERT` or `YELLOW_ON_BLACK`), **`Find Object (Radar)`**, `Ask Question (Voice)` (+ multi-turn follow-up & voice help), **`Traffic Light / Crosswalk`**, **`Banknote / Price Tag`**, **`Expiry / Medicine Label`**, **`Identify Item / Color`** (`identify_item`, center 55% crop + Vision AI + offline 12-color HSV / `OV70` fallback), **`Repeat Last Answer`** (`repeat_last`), **`Retry / Retake`** (`retry_last`, re-runs `LastAction`), **`Toggle Wake Word`** (`toggle_wake_word`, persists `KEY_WAKE_WORD_ENABLED`), `Start / Stop Obstacle Mode` (with optional Quiet/Haptic-Only mode), `Stop Speaking`.
  - **5 New Eyes-Free UX Upgrades:** (1) Multi-turn **Follow-Up Q&A** (`ConversationContext`, 60 s / 3 turns) + **Repeat Last Answer** (`repeat_last`); (2) **Auto-Connect on launch** (`blind_helper_auto_connect`, default `"false"`) + spoken **Voice Help** (`"help"` / `"有咩功能"`); (3) **Quiet / Haptic-Only Obstacle Mode** (`blind_helper_quiet_obstacle`, default `"false"`, suppresses TTS for stereo beeps + haptics); (4) **Audio Document-Framing Guide** (`blind_helper_doc_framing`, default `"false"`, 3.5 s pre-capture coaching before **Read Text**, **Banknote**, **Expiry**); (5) **Close-Up Item / Color Identifier** (`identify_item`).
  - Hong Kong & daily-life modes (Group C, committed in `2e96dd7`, #41/#42/#43):
    - **`Find Object (Radar)` (`find_object` / `runFindObject()`):** voice-prompted target if blank, stops obstacle mode, streams `HIGH` (640×480) with `PhotoQuality.LOW` fallback and `Channel.CONFLATED` up to `25 s` using `YOLO_OPEN_VOCAB`, updates `latestDetections` for live preview boxes, uses `ObjectFinderMath.locateBest` + stereo `"bib-bib"` beacons (`beepIntervalMs`) + coaching every `2.6 s` or on guidance change, locks on at `centeredHits >= 2` (`READY` earcon + `SHORT_TAP`), runs one-shot `AndroidObjectLocator.locate` cloud fallback when unseen `>= 6 s` with API key, and provides `stopFindObject()` (wired into `stopAudioCommand()`, `onTap()`, and `MainActivity`) with full `finally` cleanup (`frameChannel`, `photoFallbackJob`, `collectorJob`, `session.stop()` in `NonCancellable`, identity-guarded refs, `AndroidObjectDetector.close()`, `latestDetections` reset).
    - **`Traffic Light / Crosswalk` (`check_crosswalk`):** high-detail Vision AI HK pedestrian signal check (red/green/flashing green man, zebra crossing, oncoming vehicles) with mandatory safety reminder appended on demo/success/offline/failure paths (`"Always listen for traffic before crossing."` / `"過馬路前請務必聆聽交通聲響並小心確認。"`), plus `runOfflineSceneFallback(..., includeOcr = false)`.
    - **`Banknote / Price Tag` (`check_currency`):** high-detail Vision AI for HKD banknotes (`$10/$20/$50/$100/$500/$1,000`), Octopus reader balance screens, and shelf/menu price tags with explicit never-guess instructions for unreadable digits and offline `MLKIT_CHINESE` OCR retry (`runOfflineOcrFallback()`).
    - **`Expiry / Medicine Label` (`check_expiry`):** high-detail Vision AI for `EXP`/`Best Before`/`Use By`/`此日期前最佳`/`此日期或之前食用`, product name, and medicine dosage instructions with explicit never-guess instructions for unreadable text and offline `MLKIT_CHINESE` OCR retry (`runOfflineOcrFallback()`).
  - Voice routing & live sensitivity override: extracted `handleVoiceQuery()` and `runAskQa()` route `AssistMode.RETRY` → `retryLastCommand()` and `AssistMode.SET_SENSITIVITY` → clamps `0.5×–2.0×`, updates `runtimeSensitivityOverride` (preferred by `startObstacleModeCommand()`), persists via `onSettingUpdated`, and announces EN/Cantonese confirmation.
  - Hands-free wake-word hooks: exposes `onSettingUpdated`, `contextProvider`, `clearRuntimeSensitivityOverride()`, `isWakeWordRunning()`, `startWakeWord(ctx)` (pauses while speaking, haptics + `LISTENING` earcon + `handleVoiceQuery` for trailing commands or `askVoiceCommand` on bare wake phrase), and `stopWakeWord()`.
  - Eyes-free usability & Group A controls: adds `KEY_SPEECH_RATE` (`"1.0"`), `KEY_VERBOSITY` (`"normal"`), `KEY_EARCONS_ENABLED` (`"true"`), `KEY_VOLUME_SHORTCUTS` (`"true"`) in `companion object` and `userSettings()`; public helpers `isSpeaking()`, `interruptSpeech(ctx)`, `triggerVoiceAsk(ctx)`, `triggerDescribeScene(ctx)`, and `announceConnected(ctx)` (`READY` earcon + EN/Cantonese ready cue); async earcons (`playEarconAsync`) wired across `READY`, `CAPTURE`, `THINKING`, `LISTENING`, and `ERROR` paths; configurable TTS speed (`baseSpeechRate` `0.8×–2.0×`, applied as `effectiveRate` to all `PlayAudioOptions` and `speakDirectly` calls); and EN/Cantonese `verbosityGuidance()` injected into `describe_scene`, `enlarge_view`, and `ask_voice` Q&A prompts.
  - Safety & power (Group B, committed in `b1703a2`, #31/#32): adds `KEY_OFFLINE_FALLBACK` (`blind_helper_offline_fallback`, default `"true"`) and `KEY_POWER_SAVER` (`blind_helper_power_saver`, default `"true"`) with `offlineFallbackEnabled()`/`powerSaverEnabled()` helpers; extracted `directionPhrase()` and `localizedObstacleNoun()` with direct `"drop_off"` warning phrasing (`"小心，正前有落差或落樓梯"` / `"Caution, step down or stairs ahead"`); `ApproachTracker` TTC alerts in obstacle mode (`1.25×` `URGENT` speech + urgent directional stereo beep + `URGENT_DOUBLE` haptic + `1.4 s` cooldown, `approachAlertFired` suppressing duplicate regular spatial speech and safe announcement on the same frame, cleared in `finally`); stillness power-saver (`AndroidMotionMonitor.start()` when enabled, 3 s post-alert guard, single-transition logs, `2×` depth interval + `delay(380L)` while still, `stop()` always in `finally`); and `runOfflineSceneFallback()` (`YOLO_OPEN_VOCAB` top 3 objects + optional 80-char `MLKIT_CHINESE` OCR snippet) wired into `describeSceneCommand()` (`includeOcr = false`), `runAskQa()` (`includeOcr = true`), `readTextCommand()` (`MLKIT_CHINESE` retry on `VISION_AI`/`HYBRID` failure), and `startObstacleModeCommand()` (thread-safe `AtomicInteger`/`AtomicBoolean` switching `VISION_AI` to local `BALANCED_LITE2` + Depth after 2 consecutive cloud errors, resetting on cloud success).
  - Capture retry flow: live captures in `describe_scene`, `read_text`, `enlarge_view`, and `ask_voice` run `AndroidImageProcessor.assessCaptureQuality()` inside SDK `runWithRetryPrompt(RetryPolicy(maxRetries = 1))` (static `TestPhotoStore` images bypass rejection), speaking a brief EN/Cantonese retry cue and retrying once before reporting persistent dark/overexposed/blurry errors.
  - Gestures: `onTap` (interrupts TTS if speaking; else 1× Describe, 2× Read Text); `onLongPress` (toggle Obstacle Mode).
  - Priority speech & barge-in: 3-tier non-blocking coordinator (`LOW` for `"Path clear"`, `NORMAL` for commands, `URGENT` for local/depth/cloud hazards; `speechMutex` serializes speech inside the launched job so the camera loop never blocks). On `SIMULATOR` (phone/emulator), `speakOnly` uses direct Android `TextToSpeech` (`QUEUE_FLUSH`, ~100 ms start).
  - Directional `"bib-bib"` beacons: widened and decoupled from urgent speech alerts so **all modes** (`Fast`, `Balanced`, `High Accuracy`, `ML Kit`) trigger constant-power stereo `"bib-bib"` tones via `AndroidSpatialAudioPlayer` for side objects (`cx < 0.35` or `> 0.65`, `area >= 0.06` or `height >= 0.28`, excluding high items and any currently spoken urgent object; `1.8 s` cooldown per side).
  - **Live green detection overlay (guaranteed on all 4 alert paths):** `BlindHelperEntry.latestDetections` stores frame-synced enriched detections (filtered through `ObstaclePolicy`) right before invoking `onCapturedImage`; **`pinnedAlertBoxRef` (`2.5 s`)**, `pinObstacleAlertBox()`, and `mergeWithPinnedBox()` guarantee a `#00E676` green bounding box renders on **all 4 obstacle alert paths** (Local TTC, Local spatial, MiDaS Depth, Cloud VLM), and `MainActivity.drawDetectionBoxes` renders `<label> <conf>% · <dist>m` pills directly onto `ivPreview` with an extended **`2.6 s`** overlay freshness window.
  - **Obstacle Mode (hazard/blocking policy + tuned Cloud JSON fusion):** Runs on `Dispatchers.Default` (off UI thread, decomposed into cohesive `private suspend fun` helpers below ART's 65K `invokeSuspend` limit); uses `Channel.CONFLATED` zero-polling wakeups, `VideoFrameRateTier.NATIVE` (30 FPS live camera) for offline non-AI / `HIGH` (15 FPS) for hybrid/cloud, and `30 ms` photo-capture fallback polling; runs `FAST_LITE` (`LITE0`) / `BALANCED_LITE2` (`LITE2`) / `YOLO_OPEN_VOCAB` (`OV70`) / `MLKIT` in main loop, **MiDaS Depth asynchronously** (`depthJob`, `900 ms` fast / `800 ms` balanced & high, 2 threads, feeding `latestDepthRef` into object distance fusion), and **Cloud VLM asynchronously** with compact single-line JSON (`[ymin,xmin,ymax,xmax]` `0..1000` bbox) every **`1.0 s` walking / `3.5 s` stationary** and **`1.8 s` same-direction specific-local deduplication** (still letting Cloud clarify generic Depth/`"obstacle"` alerts immediately); filters `ApproachTracker` (corridor-only, `minSpeed = 0.95f`, `2.8 s` cooldown), urgent alerts, side beacons, and green boxes through **`ObstaclePolicy`** (only hazards/large blocking obstacles; uncertain/low-confidence/`close_surface` speaks **`障礙物`** / **`Obstacle`**); concise Door-priority alerts (`1.25×` door vs `0.60×` fridge); **5 plain directions + rounded approximate distances**, spoken at **`1.15×`** speed for urgent alerts with distance-jitter deduplication; speaks **`"前方安全"` / `"Path clear"`** on first clear check (~3 s after startup prompt), after obstacle clears, and every ~20 s.
- **`SettingsManager.kt` / `SettingsActivity.kt`:**
  - Single SharedPreferences source of truth (`blind_helper_settings`) using canonical `AIApiSettings` keys.
  - Editable **`Custom` AI model** text box + 6 verified HKUST vision presets (default `gemini-2.5-flash-lite`).
  - **`DETECTION MODEL (SPEED / ACCURACY)`:** `lite0`, `lite2` (default), `ov70` (70-class indoor obstacles), `yolo11n` (YOLO11n INT8), `ssd_mobilenet_v2` (MediaPipe SSD-MobileNet-V2 FP16), `yolo`, `mlkit`, `ai` (cloud only). Old Performance Mode is merged into model selection (each model derives its own depth cadence profile; legacy `perf_mode` migrates automatically).
  - **`HYBRID CLOUD AI ASSIST`:** independent switch (`blind_helper_hybrid_cloud`, default on) that runs cloud Vision AI in parallel with any selected local model when an API key is configured.
  - **`OBSTACLE SENSITIVITY / RANGE`:** `SeekBar` (`0.5×`–`2.0×`, default `1.0×`, persisted under `blind_helper_obstacle_sensitivity`) wired into both `SpatialMath` and `GlassesClient.estimateDepth(data, sensitivity)`.
  - **`ENLARGE VIEW FILTER / UPSCALE`:** `spEnlargeFilter` `Spinner` (`blind_helper_enlarge_filter`, default `"sharpen"`) with `Sharpen (Enhanced Upscale)`, `Normal`, `High Contrast`, `Invert Colors`, and `Yellow on Black (Low Vision)`.
  - **`HANDS-FREE WAKE WORD`:** `swWakeWord` `Switch` (`blind_helper_wake_word`, default `"false"`) to listen for `"Hey Glass"` / `"你好眼鏡"` when connected and pause while speaking.
  - **`ACCESSIBILITY & AUDIO` (`activity_settings.xml` / `SettingsActivity.kt`):** `sbSpeechRate` `SeekBar` + live `tvSpeechRateValue` label (`blind_helper_speech_rate`, `0.8×–2.0×`, default `1.0×`), `spVerbosity` `Spinner` (`blind_helper_verbosity`, `brief` / `normal` / `detailed`, default `"normal"`), `swEarcons` `Switch` (`blind_helper_earcons`, default `"true"`), `swVolumeShortcuts` `Switch` (`blind_helper_volume_shortcuts`, default `"true"`), **`swAutoConnect`** (`blind_helper_auto_connect`, default `"false"`), and **`swDocFraming`** (`blind_helper_doc_framing`, default `"false"`), all wired through `SettingsManager.getAllSettings()`/`saveAllSettings()`.
  - **`SAFETY & POWER` (`activity_settings.xml` / `SettingsActivity.kt`, #29):** `swOfflineFallback` `Switch` (`blind_helper_offline_fallback`, default `"true"`), `swPowerSaver` `Switch` (`blind_helper_power_saver`, default `"true"`), and **`swQuietObstacle`** (`blind_helper_quiet_obstacle`, default `"false"`) with TalkBack heading/contentDescriptions, wired through `SettingsManager` getters/setters and `getAllSettings()`/`saveAllSettings()`.
- **`MainActivity.kt` / `Indicator.kt`:**
  - Initializes `AndroidWakeWordListener` and `AndroidMotionMonitor.init(applicationContext)` in `onCreate()`, wires `entry.onSettingUpdated` and `entry.contextProvider`, starts wake word on `connectSimulator()` when enabled, announces connection audio-first (`entry.announceConnected` + `tvStatus.announceForAccessibility`), clears `runtimeSensitivityOverride` and syncs wake-word state in `onResume()`, and calls `entry.stopWakeWord()` + `entry.stopFindObject()` (#40) + `AndroidMotionMonitor.stop()` in `disconnectSimulator()` / `onDestroy()`.
  - Hardware Volume/headset button shortcuts (`onKeyDown`/`onKeyLongPress`/`onKeyUp`, gated by `client != null && getVolumeShortcutsEnabled()`): `KEYCODE_VOLUME_UP` / `KEYCODE_HEADSETHOOK` / `KEYCODE_MEDIA_PLAY_PAUSE` interrupt speech or trigger `triggerVoiceAsk()` with haptic tap; `KEYCODE_VOLUME_DOWN` short press interrupts speech or triggers `triggerDescribeScene()` (checking `!event.isCanceled`), and long press toggles Obstacle Mode via `onLongPress`.
  - TalkBack accessibility pass across `activity_main.xml`, `activity_settings.xml`, and `MainActivity.kt`: `android:accessibilityHeading="true"` on major section headers, `android:accessibilityLiveRegion="polite"` on `tvStatus` and `tvDisplay`, descriptive `android:contentDescription` on controls, spinners, status badges, command/utility buttons, and preview states (`importantForAccessibility` toggle on `tvInputPlaceholder`).
  - **Bilingual UI Toggle (`EN` ↔ `繁體中文 (香港)`):** `UiStrings.kt`, `KEY_UI_LANGUAGE` (`blind_helper_ui_language`, default `"en"`), header `btnUiLang` in `MainActivity`, `spUiLanguage` in `SettingsActivity`, and `zh` support in `Indicator.kt` (updating all 16 commands, badges, hints, and settings dynamically).
  - **Test Photo → Live Camera UX:** Clears stale test photos on cold launch, fresh `Connect`, and Obstacle/Find start (`onTestPhotoCleared`), plus amber `llTestPhotoBanner` with one-tap `Use Live Camera` / `改用即時相機`.
  - **Persistent high-contrast amber safety notice banner** on both `MainActivity` and `SettingsActivity` (*assistive aid only; does not replace a white cane, guide dog, or personal awareness*).
  - **SYSTEM STATUS** badges: `Object Detection`, `OCR`, and **`AI Model` (`Ready`)** via `Dispatchers.IO` `/models` probe with `api-key`/`Bearer` auth.
  - UI preview throttled to ~15 FPS (`66 ms`) with `inSampleSize` decoding; `tvLog` capped to a **80-line ring buffer** to prevent UI layout lag.
- **Note:** `samples/blind-helper/xgglass_app_logic/` contains `BlindHelperEntry.kt`, `LanguageHelper.kt`, `TestPhotoStore.kt`, and `ObstacleEvalRunner.kt` (on-device frame-accurate `MediaCodec` evaluation runner).

---

## 4. Recent Commits (`6aa754c` → latest)

| Commit | Summary |
|---|---|
| `349f831` | Pin green box on every obstacle alert (all 4 paths via `pinnedAlertBoxRef` + `2.6 s` overlay window), add pure-Kotlin `ObstaclePolicy` hazard/blocking-only filter (uncertain → `"Obstacle"`), and tune Cloud JSON fusion (`1.0 s` walk / `3.5 s` still / `1.8 s` same-dir specific-local dedupe) |
| `b5300cc` | Upgrade `Find Object` / `HYBRID` OCR / `AndroidObjectLocator` to AI-first with offline fallback & continuous live preview; add instant `EN` ↔ `繁體中文 (香港)` UI toggle (`UiStrings.kt`, `btnUiLang`, `spUiLanguage`); add Test Photo → Live Camera banner & auto-clear; relax indoor `TOO_BLURRY` + best-photo retry; shorten obstacle alerts & boost Door > Refrigerator weighting; corridor-only TTC (`minSpeed=0.95f`) |
| `05a51b0` | Fix 35+ bugs across 24 files (`Enlarge View` `UnsatisfiedLinkError` fallback, `Obstacle Mode` ART `SIGSEGV` decomposition verified 5/5 clean runs, `RokidConnectionPublicationTest` `ocrExtract` compile fix, `IntentParser`/Quiet Mode/EXIF/detector lock/UI/Settings/TalkBack fixes) + add [`docs/TEAMMATE_GUIDE_ZH.md`](docs/TEAMMATE_GUIDE_ZH.md) |
| `9e1cb02` | Add 5 eyes-free UX upgrades (16 commands: Follow-Up Q&A, Repeat Last, Auto-Connect & Voice Help, Quiet/Haptic-Only Obstacle Mode, Audio Document Framing, Close-Up Item/Color ID) + polished `.docx` report & A1 `.pptx` poster w/ real QR code |
| `1e40bf2` | Add progress report draft, A1 poster/pitch & 2026-12-28 guide; fix 3 compiler warnings and add `AndroidMotionMonitorTest` + `LanguageHelperTest` (`94/94` unit tests) |
| `202d051` | Fix YOLO/OV70 output tensor classification (`classifyOutputShape`/`selectDetectionTensor`) and refresh 3-video OV70 benchmarks (`0` → `14` urgent + `18` side beacons, `2.13 FPS`) |
| `a01a31a` | Sync docs & API ref (`docs/blind-helper-progress.md`, `TEAM_GUIDE.md`, `ocr.md`, new `docs/vision-assist-sdk-api.md`), fix CLI `buildConfigField` duplication bug + 4 regression tests, add 3-video Part A2 obstacle benchmarks, and fix `BlindHelperEntry.kt` ART 65K `invokeSuspend` / TFLite `SIGSEGV` stop bugs |
| `2e96dd7` | Add Group C HK & daily modes: Find-Object Radar, crosswalk, currency/Octopus, expiry (**14 commands**) |
| `b1703a2` | Implement Group B high-value safety & power upgrades (`ApproachTracker` TTC alerts, drop-off/step-down detection, stillness power-saver, auto-offline fallback, `SAFETY & POWER` toggles) |
| `477996e` | Implement Group A eyes-free usability (earcons, TTS speech speed, response verbosity, volume/headset shortcuts, audio-first connect, TalkBack pass) |
| `6b8a8cc` | Implement Proposal Fig. 1 & Table 1 functional gaps (wake word, manual retry + spoken sensitivity, low-vision enlarge filters & progressive upscaling) |
| `3138c7d` | Add hybrid finger-pointing enlarge (`HandPointerMath`, MediaPipe `AndroidHandPointerDetector` + `hand_landmarker.task`, Vision AI pointing fallback, voice pointing intents) |
| `3a145e7` | Phase B: Add safety disclaimer banners, `0.5×–2.0×` obstacle sensitivity slider wired to `estimateDepth(data, sensitivity)`, `AndroidObjectLocator` voice-targeted enlarge, and `CaptureQuality` + `RetryPolicy` retake flow |
| `b7a524d` | Enable directional `"bib-bib"` side beacons across all modes and add frame-synced green detection boxes (`<label> <conf>% · <dist>m`) on live preview |
| `f19ca27` | Replace clock-face directions with 5 plain directions (`left/front left/front/front right/right`), add MiDaS + pinhole distance fusion, boost non-AI FPS (`NATIVE` 30 FPS, `Channel.CONFLATED`, buffer reuse, EXIF skip, 2–4 threads), and streamline vocal output (`1.15×` urgent rate, cached TTS voice, distance-jitter dedupe) |
| `0758d95` | Add clock-face directions, Lite2 INT8 Balanced tier, 320px 70-class OV model, and tighter depth/distance |
| `d4285cf` | Replace OIV7 with 70-class YOLOE-26n, add stereo side beacons, and fix loop/UI lag |
| `3990db2` | Create `PROJECT_SUMMARY.md` |
| `0e31a9f` | Add urgent vocal cut-in (barge-in), fix offline vocal alerts, 3-tier perf modes & YOLOv8s-OIV7 601-class detector |
| `15fcf6e` | Fix Lite INT8 4-output model, spoken Path Clear, Depth calibration & generic perf labels |
| `39bb813` | Optimize real-time obstacle FPS (`ImageAnalysis`, async Depth, Lite INT8) & glasses photo fallback |
| `c92b1f0` | Add offline YOLOv8n + MiDaS-small Depth to SDK, fix Custom model & AI Ready probe |
| `b4566dc` | Part A1: Add 6-model Vision AI benchmark harness and log 60-call results |
| `cff0ffa` | Merge `origin/main`: integrate SDK `detectorExtraction` & status indicators with Phase A |
| `cf89533` | Phase A: Migrate Blind Helper vision-assist modules into core SDK |
| `fbcf2fb` | *(Teammate)* Add `detectorExtraction` to SDK, wire into `GlassesClient`, main-page status badges |
| `6aa754c` | *(Teammate)* Consolidate settings into single `SettingsManager` + merged model language |

*(Click **`Push origin`** in GitHub Desktop to upload local commits.)*

---

## 5. Key Measured Benchmark Results (For 13 Jan Report & 27 Jan Poster)

### A. 6-Model Vision AI Benchmark (2026-12-27, 60/60 Calls via HKUST GenAI)
- **Script:** `samples/blind-helper/benchmarks/run_model_benchmark.py`
- **Outputs:** `samples/blind-helper/benchmarks/results/benchmark_summary.md` & `benchmark_raw.csv`

| Model | Avg Latency | Obstacle (`obstacle_yue`) | Menu OCR (`menu_wagyu.jpg`) | Cantonese Quality | Verdict |
|---|---:|---:|---|---|---|
| **`gemini-2.5-flash-lite`** | **1537 ms** | 1254 ms (`SAFE`) | **1785 ms** — accurate `$1,180`/`$780`/`$680`/`+$118`, 0 hallucinations | Very natural HK Cantonese | **Best overall default** |
| **`gemini-3.8-flash`** | 5792 ms | 4730 ms (`SAFE`) | **7088 ms** — best accuracy (both columns + abalone + wine + all 4 desk texts) | Best HK Cantonese + UX prompt | **Best for dense OCR** |
| **`gemini-2.5-flash`** | 3444 ms | 1557 ms (`SAFE`) | **4384 ms — truncated both runs** (`1020/1024` thinking tokens) | Natural HK Cantonese | Needs `max_tokens >= 2048` |
| **`gpt-4.1-mini`** | 2297 ms | 1470 ms (`SAFE`) | **2696 ms** — dish/price errors (`$890`) on run 2 | Good Cantonese | Decent backup |
| **`gpt-4o-mini`** | 2864 ms | 2534 ms (`SAFE`) | **2582 ms — fabricated prices** + 8.7k–14.4k input tokens | Written Mandarin + bullets | **Not recommended** |
| **`qwen-vl`** *(HKUST local)* | **516 ms** | **117 ms** (`SAFE`) | **1206 ms — fabricated prices** (`$680` salad, `$60/$80` steak) | Awkward phrasing | Ultra-fast for obstacle checks; **never for OCR** |
| `deepseek/deepseek-v4-flash` | — | — | **HTTP 404** (no image input on HKUST endpoint) | — | Text-only |

### B. Earlier Baseline Findings (in `docs/blind-helper-progress.md`)
- **Obstacle Mode v1 → v2 (YouTube Short `7VyDBm8hzaQ`):** `384 px` + non-blocking TTS + anti-hallucination prompt dropped false car/bike alerts to zero (`1107 ms` avg, ~0.5–1.0 checks/s cloud-only).
- **ML Kit OCR Menu Audit (43 KB JPEG):** `4228 ms` cold load, `1148` chars (2m16s raw TTS), critical price typos (`HK$1,180` → `HK21,180`, `HK$1,380` → `NKS180`) → solved by Smart Hybrid OCR routing dense/suspicious text to Vision AI.

### C. 3-Video Part A2 Offline Obstacle Mode Benchmark (2026-12-28, `emulator-5554`, 12/12 `summary=True`, #65/#66)
- **Script:** `samples/blind-helper/benchmarks/run_obstacle_benchmark.py`
- **Outputs:** `samples/blind-helper/benchmarks/results/obstacle_benchmark_summary.md` & `obstacle_benchmark_raw.csv`
- **Videos** (cached outside repo in `%USERPROFILE%\.xg-glass\video_cache\`, 1280×720 30 fps H.264/avc1): `yt_x_UO_YQAD_k.mp4` (71 s), `yt_L_w5Dc2m5XI.mp4` (63 s), `yt_oL5bVJVoNMQ.mp4` (64 s).

| Mode | Avg FPS | Avg Local (ms) | Local Checks | Depth Checks | Avg Depth (ms) | Urgent | Obs | TTC | Drop-off | Side Beacons | Errors |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| **Fast (Lite0 INT8 + Depth)** | **3.40** | 113.7 | 72.7 | 18.3 | 316.3 | 8 | 7 | 2 | 0 | 12 | 0 |
| **Balanced (Lite2 INT8 + Depth)** | 2.50 | 343.3 | 57.3 | 19.7 | 352.7 | 7 | 7 | 2 | 0 | 8 | 0 |
| **High Accuracy (70-Class OV 320px + Depth)** | 2.13 | 404.7 | 48.3 | 20.0 | 340.0 | **14** | **12** | 2 | 0 | **18** | 0 |
| **ML Kit (Offline + Depth)** | 3.13 | **81.3** | 68.3 | 19.7 | 337.3 | 14 | 13 | 4 | 0 | 25 | 0 |

- **Takeaways:** `Fast (Lite0 INT8 + Depth)` is fastest on CPU (`3.40 FPS`, `113.7 ms`, basic COCO labels); `ML Kit` has lowest inference latency (`81.3 ms`) but generic labels (`object:36`). **After fixing the YOLO tensor-layout misclassification bug** (previously `[1, 106, 2100]` and `[1, 84, 8400]` routed to `decodeEndToEnd()`, causing 0 alerts across 117 frames), **`High Accuracy (OV70)`** emitted **14 urgent alerts (12 obstacle, 2 TTC) and 18 side beacons at 2.13 FPS** with clearly superior semantics (`escalator`/`traffic sign` on `L_w5Dc2m5XI` vs COCO `surfboard`/`tv`, and `closed door`/`shelf` on `oL5bVJVoNMQ` vs COCO `train`/`refrigerator`). *(Emulator `x86_64` CPU numbers; re-run on physical `arm64-v8a` phone before finalizing poster latency claims.)*

### D. Phase 0 + Phase 1 On-Device Accuracy Evaluation (2026-12-31, `emulator-5554`, 398 timestamps / 200 unique labeled frames)
- **Scripts:** `samples/blind-helper/benchmarks/run_obstacle_eval.py` + `score_obstacle_eval.py` | **Labels:** `labels/obstacle_labels.csv` (200 rows, `labeler=agent-draft`)
- **Report:** `samples/blind-helper/benchmarks/results/obstacle_accuracy_baseline_vs_after2.md` *(also `baseline_vs_after.md`)*
- **Floor calibration valid rate (`after2`, `12° ± 12°` prior):** `L_w5Dc2m5XI` **95.3%** (121/127), `oL5bVJVoNMQ` **93.8%** (120/128), `x_UO_YQAD_k` **98.6%** (141/143).

| Mode | Metric | Baseline (raw) | After (raw) | After2 (stable) | Delta (base → after2) |
|---|---|---:|---:|---:|---:|
| `high_accuracy` | Path-blocked F1 | 33.1% | 34.5% | **37.9%** | **+4.9 pp** |
| `high_accuracy` | Path-blocked Precision | 27.3% | 27.0% | **33.3%** | **+6.1 pp** |
| `high_accuracy` | True Wall Recall (depth `wall`) | 0.0% (0/11) | 18.2% (2/11) | 9.1% (1/11) | **+9.1 pp** |
| `high_accuracy` | Side-Surface Hits (wall frames) | 1/11 | — | **4/11** | **+27.3 pp** |
| `high_accuracy` | FA Rate (clear) | 37.3% | 43.3% | **29.3%** | **−8.0 pp** |
| `high_accuracy` | Distance Jitter (med `|Δd|`) | 0.167 m | 0.282 m | **0.145 m** | **−0.022 m (−13%)** |
| `high_accuracy` | Det / Depth Latency | 150.4 / 139.0 ms | 167.2 / 149.4 ms | 162.5 / 146.0 ms | +12.1 / +7.1 ms |
| `fast_depth` | Path-blocked F1 | 27.5% | 28.6% | 23.9% | −3.7 pp |
| `fast_depth` | True Wall Recall (depth `wall`) | 0.0% (0/11) | 18.2% (2/11) | 9.1% (1/11) | **+9.1 pp** |
| `fast_depth` | Side-Surface Hits (wall frames) | 1/11 | — | **4/11** | **+27.3 pp** |
| `fast_depth` | FA Rate (clear) | 29.3% | 34.7% | 30.7% | +1.3 pp |
| `fast_depth` | Distance Jitter (med `|Δd|`) | 0.173 m | 0.131 m | **0.051 m** | **−0.122 m (−71%)** |
| `fast_depth` | Det / Depth Latency | 54.4 / 136.5 ms | 59.6 / 146.2 ms | 58.9 / 144.8 ms | +4.4 / +8.3 ms |

- **Notes:** Person recall stayed **87.2%** (`high_accuracy`) / **79.5%** (`fast_depth`). Door recall stayed `3.8%` / `0.0%` (mostly transparent glass doors). No real refrigerators appear in the 3 campus videos. `MotionSensorLocation` now gates both gravity pitch and stillness power-saver so video playback and tethered Rokid never use an unattached phone accelerometer. `SpatialMath.toSpatialAlert()` derives `CLOSE/NEAR/FAR` from calibrated metres (suppressing distance on huge contradicting boxes), and `formatShortObstacleDistance()` rounds honestly to `0.5 m` up to `3 m` (omitting `> 3.25 m`).

---

## 6. Remaining Roadmap

### Before 13 Jan 2027 (Progress Report & Mid-Term Poster)
1. **Part A2 — Real-Device & Emulator Obstacle Benchmarks:** ✅ Emulator 3-video × 4-mode benchmark complete (`obstacle_benchmark_summary.md`, including refreshed `OV70` post-fix run); still need **real-phone `arm64-v8a` runs**.
2. **Custom HKUST Campus Dataset:** Record 20–30 s `.mp4` clips & photos (stairs, escalators, curbs, blocked walkways, closed doors, glass doors, signs, menus) and run `run_model_benchmark.py` across campus obstacle/sign photos.
3. **Sync Docs:** ✅ Completed (#52/#54) — updated [`docs/blind-helper-progress.md`](../../docs/blind-helper-progress.md), `samples/blind-helper/TEAM_GUIDE.md`, and `devices/device-simulator/docs/ocr.md`, and created [`docs/vision-assist-sdk-api.md`](../../docs/vision-assist-sdk-api.md) (Objective 4, Task 4.1).
4. **CLI Tooling Fix:** ✅ Completed (#51) — fixed `xg-glass run --sim --local_video` `buildConfigField` duplication in `tools/xg_glass_cli/scaffold.py` (`_set_build_config_field` using `re.subn` match count + duplicate collapsing) with 4 regression tests in `tools/tests/test_scaffold.py`.
5. **Report & Poster Draft:** ✅ Completed & aligned to **official HKUST ECE templates** — [`docs/PROGRESS_REPORT_DRAFT.docx`](docs/PROGRESS_REPORT_DRAFT.docx) (Calibri 11pt/14pt, official margins, Roman/Arabic/Landscape Gantt numbering, References `[1]`–`[14]`, Appendices A–C incl. 3 individual 1-page summaries, 3 ≥300-DPI figures), [`docs/MIDTERM_POSTER.pptx`](docs/MIDTERM_POSTER.pptx) (**official vertical A0 `841×1189 mm` template**, official HKUST ECE banner logo preserved, 1 slide, ≥300-DPI figures, real [`figures/qr_repo.png`](docs/figures/qr_repo.png), `0` out-of-bounds shapes), plus synced Markdown drafts and [`docs/CHANGELOG_2026-12-28_GUIDE.md`](docs/CHANGELOG_2026-12-28_GUIDE.md); ready for real-phone screenshots `S1–S4` & `arm64-v8a` benchmarks.

### Phase B (Core items implemented — pending real-phone testing)
- **`AndroidObjectLocator` + `ObjectLocatorParser`:** ✅ Completed (local-first 70-class EN/Cantonese alias match + Vision AI JSON bbox fallback, wired into voice-targeted `enlarge_view`).
- **`AndroidSpatialAudioPlayer`:** ✅ Completed (constant-power stereo L/C/R `"bib-bib"` beacons using `SpatialMath.pan` & `SpatialAudioPcm`, enabled across all modes).
- **Obstacle sensitivity / distance slider:** ✅ Completed (`0.5×–2.0×` `SeekBar` in Settings wired to `SpatialMath` and `GlassesClient.estimateDepth(data, sensitivity)` across all 4 device adapters).
- **Retake / retry prompt flow (`CaptureQuality` + `RetryPolicy`):** ✅ Completed (`AndroidImageProcessor.assessCaptureQuality` checks dark/overexposed/blurry live frames; `runWithRetryPrompt` prompts & retries once automatically).
- **Safety disclaimer:** ✅ Completed (high-contrast amber notice on both `MainActivity` and `SettingsActivity`).

### Verification Snapshot (`HEAD = 349f831`, 2026-12-31)
- **Automated tests (JDK 21, `EXIT_CODE=0`):** **83/83 `:core`**, **4/4 `:app-contract`**, **19/19 `:core-android`**, **13/13 `:xgglass_app_logic`** (`BlindHelperLogicTest` `9` + `LanguageHelperTest` `4`), `tools/` `python -m pytest -v` → **132 passed, 2 skipped** *(all device adapters compiled cleanly; `:device-rokid` `21/21`, `:device-rayneo-runtime` `10/10`, `:device-inmo-runtime` `20/20`, `:device-even` `34/34`, `:device-omi` `26/26`; 0 failures)*.
- **Compiler warnings:** **0 Kotlin warnings** across `:core-android` (touched), `:xgglass_app_logic:compileDebugKotlin`, and `:app:compileDebugKotlin`.
- **Fresh APKs built (`samples\blind-helper\app\build\outputs\apk\debug\`):** `app-arm64-v8a-debug.apk` (`157.0 MB`), `app-x86_64-debug.apk` (`144.0 MB`), `app-armeabi-v7a-debug.apk` (`132.6 MB`).
- **Live E2E (`emulator-5554`, `app-x86_64-debug.apk`):**
  - At `349f831`: 2 clean Obstacle Mode runs (`25.0 s` + `17.2 s`, ~`3.2 FPS` local, `14/14` valid Cloud JSON responses with `0..1000` bbox, visually verified `#00E676` green box `drop_off 85% · 1.0m` synced with `正前有落差`, **0 `SIGSEGV` / 0 crashes**).
  - At `b5300cc`: `EN` ↔ `繁體中文 (香港)` toggle updated all 16 commands, badges, headers, and `SettingsActivity` cleanly; Test Photo amber banner (`改用即時相機` / `Use Live Camera`) and Obstacle Mode auto-clear verified; blurry emulator camera (`sharpness=4.8`) proceeded cleanly on `Read Text` (`1975 ms`), `Check Currency` (`1401 ms`), `Check Expiry` (`1395 ms`) with **0** `TOO_BLURRY` hard-fails; `Find Object` voice flow graceful.
- **Hygiene:** Zero `java.*`/`android.*` imports in `kotlin/core/src/commonMain`, zero API keys/secrets, zero phone brand/model names, `samples/blind-helper/app/build.gradle.kts` untouched, `0` `.mp4` files inside repo.
- **Emulator (`emulator-5554`):** Refreshed `high_accuracy` (`OV70`) benchmark passed 3/3 (`summary=True`, `engine=OV70`, `errs=0`, 14 urgent / 18 side beacons); clean debug APK (`XG_SIM_VIDEO_PATH=""`) rebuilt and reinstalled; `blind_helper_settings.xml` restored to original keys.

### Proposal Audit (MZ02 Fig. 1 & Table 1 — Functional Gaps Implemented in `6b8a8cc`)
*(Schedule puts **28 Dec – 18 Jan** on Objective 3 testing/benchmarks and **18 Jan – 15 Feb** on Objective 4 SDK docs.)*
1. **Hands-free wake-word activation:** ✅ Implemented (`6b8a8cc`) — `WakeWordMatcher` (`kotlin/core`), `AndroidWakeWordListener` + `AndroidSpeechRecognizer` pause/resume (`kotlin/core-android`), `BlindHelperEntry.toggleWakeWordCommand()` / `startWakeWord()` / `stopWakeWord()`, `swWakeWord` in Settings, and `MainActivity` lifecycle hooks.
2. **`User accept result? → NO → Retry` loop & spoken sensitivity:** ✅ Implemented (`6b8a8cc`) — auto-retry on failed/dark/blurry captures plus manual `Retry / Retake` command (`LastAction`), `AssistMode.RETRY`, and `AssistMode.SET_SENSITIVITY` updating `runtimeSensitivityOverride` and persisting via `onSettingUpdated`.
3. **Extra image manipulation & progressive upscaling:** ✅ Implemented (`6b8a8cc`) — `LowVisionFilter` (`NORMAL`, `SHARPEN`, `HIGH_CONTRAST`, `INVERT`, `YELLOW_ON_BLACK`), `ImageFilterMath` (`applyUnsharpMask`, `applyYellowOnBlack`), progressive 2-step upscale in `AndroidImageProcessor`, `spEnlargeFilter` in Settings, and natural-color `SHARPEN` crop fallback for VLM analysis when `INVERT` / `YELLOW_ON_BLACK` is selected.
4. **Group A eyes-free usability:** ✅ Implemented (`477996e`) — earcons (`EarconType`/`generateEarcon`/`playEarcon`), configurable TTS speech speed (`0.8×–2.0×`), EN/Cantonese response verbosity (`BRIEF`/`NORMAL`/`DETAILED`), hardware Volume/headset button shortcuts, audio-first connect announcement, and TalkBack accessibility pass across main/settings layouts.
5. **Group B high-value safety & power upgrades:** ✅ Implemented (`b1703a2`, #29/#30/#31/#32) — approaching-speed TTC alerts (`ApproachTracker`, `1.25×` urgent TTS + urgent directional beep + `URGENT_DOUBLE` haptic + `1.4 s` cooldown), drop-off/step-down cliff detection (`DepthAnalyzer` `hasDropOffAhead`/`"drop_off"`), stillness power-saver (`StillnessDetector`, `AndroidMotionMonitor`, `2×` depth interval + `380 ms` pause while still), auto-offline fallback (`runOfflineSceneFallback`, `MLKIT_CHINESE` OCR retry, `VISION_AI` obstacle switch after 2 cloud errors), and `SAFETY & POWER` Settings toggles (`swOfflineFallback`, `swPowerSaver`).
6. **Group C Hong Kong & daily-life modes:** ✅ Implemented (`2e96dd7`, #40/#41/#42/#43) — **Find Object (Radar)** (`ObjectFinderMath`, expanded `ObjectLocatorParser` aliases, stereo `"bib-bib"` guidance, `centeredHits >= 2` lock-on, one-shot `AndroidObjectLocator` cloud fallback, `stopFindObject()` lifecycle wiring), **Traffic Light / Crosswalk** (`checkCrosswalkCommand()` with mandatory safety reminder), **Banknote / Price Tag** (`checkCurrencyCommand()` for HKD & Octopus + offline OCR retry), and **Expiry / Medicine Label** (`checkExpiryCommand()` + offline OCR retry), bringing Blind Helper to **14 commands** (7 even rows).

### Phase C (Feb 2027+)
- Physical glasses deployment & debugging (**Rokid / RayNeo / INMO** — verify BLE/Wi-Fi, real camera latency, `photo-fallback` vs streaming, temple gestures).
- Egocentric hand-pointer tracking: ✅ Completed (`HandPointerMath` + MediaPipe `AndroidHandPointerDetector` + hybrid Vision AI fallback).
- Structured user evaluation (latency CDF, accuracy, volunteer/NGO usability survey).

---

## 7. Known Pitfalls & Lessons Learned (Already Fixed)

- **Always use JDK 21** (`$env:USERPROFILE\.xg-glass\jdk\jdk-21.0.13.1+2`) — Android Studio's JDK 25 fails builds.
- **Fixed: `xg-glass run --sim --local_video` duplicated `buildConfigField` lines** in `app/build.gradle.kts` — resolved in `tools/xg_glass_cli/scaffold.py` (`_set_build_config_field` using `re.subn` match count + duplicate collapsing) with 4 regression tests in `tools/tests/test_scaffold.py` (#51, `132 passed, 2 skipped` via `python -m pytest`).
- **Fixed: OV70 / YOLOv8n emitting 0 detections with 0 errors (`YoloPostProcessor.kt` / `AndroidYoloDetector.kt`)** — `s[1] in 1..500 && s[2] >= 6` ran before the `4+C` standard check, misrouting `[1, 106, 2100]` (`blind_nav_ov.tflite`) and `[1, 84, 8400]` (`yolov8n_float16.tflite`) to `decodeEndToEnd()`. Fixed via `classifyOutputShape()` / `selectDetectionTensor()` (checking `STANDARD` first, bounding `END_TO_END` stride to `6..64`).
- **Fixed: `AndroidHandPointerDetector` `UnsatisfiedLinkError` on `x86_64` APKs** — MediaPipe's `libmediapipe_tasks_vision_jni.so` is absent on `x86_64`, crashing `Enlarge View`; caught `LinkageError` (`UnsatisfiedLinkError`) and cached `nativeLibraryUnavailable` so `Enlarge View` gracefully falls back to 2.2× center crop.
- **Fixed: `Obstacle Mode` ART interpreter `SIGSEGV` regression (`ExecuteSwitchImplCpp`, `r10+0x683c`)** — wrapping the entire setup + loop in `try/finally` with extra locals pushed `startObstacleModeCommand`'s `invokeSuspend` frame over ART's safe interpreter limit; decomposed it into 17 cohesive `private suspend fun` helpers (14–75 lines each) + `ObstacleRunConfig`/`ObstacleRunState` data classes (verified 5/5 clean runs on `emulator-5554`).
- **Fixed: missing `Hybrid obstacle summary` & native TFLite `SIGSEGV` on stop (`BlindHelperEntry.kt`, #65)** — (1) `startObstacleModeCommand()` `invokeSuspend` had grown to **90,356–91,346 instructions**, exceeding ART's 65K compiler limit and causing `JobCancellationException` / `NoSuchFieldError` aborts in `finally`; (2) `AndroidObjectDetector.close()` raced an in-flight `depthJob` inside native XNNPACK (`SIGSEGV`). Fixed by extracting `runLocalObstacleStep(...)` + `cleanupObstacleRun(...)` and awaiting `withTimeoutOrNull(4_000L) { depthJob?.join() }` before closing interpreters.
- **MediaPipe's `efficientdet_lite0/int8` URL** returned a **2-output raw anchor model** (0 detections). Replaced with Google's official **4-output `TFLite_Detection_PostProcess`** Task Library model (`4,563,519` B).
- **CameraX `ImageCapture.takePicture()`** caps live streaming at ~1 FPS on budget phones; `ImageAnalysis` streams in RAM at 15–30 FPS with zero disk writes.
- **ML Kit `STREAM_MODE` + missing EXIF rotation** drops detections on 1–2 FPS portrait phone cameras — switched to `SINGLE_IMAGE_MODE` + EXIF rotation.
- **ML Kit default detector** only covers 5 coarse categories (`Fashion`, `Food`, `Home`, `Place`, `Plant`) — misses tables, chairs, people, walls, and doors.
- **HKUST `gemini-2.5-flash`** consumes thinking tokens from `max_tokens` (truncated even at `1024` on dense menus); use `gemini-2.5-flash-lite` by default.
- **`MainActivity.probeAiOnline()`** originally ran on the main thread without auth header or `/models` path, causing false `"Unavailable"` — fixed on `Dispatchers.IO`.
- **Gradle commands in Windows sandbox** fail with `Access is denied.` accessing `.xg-glass\jdk`; run Gradle builds with `BypassSandbox: true`.
- **Kotlin does not allow `@Volatile` on local variables** inside suspend functions — use `AtomicReference`.
- **Ultralytics `8.4.262` blocks `tflite`/`litert` export on Windows**, and `onnx2tf -tb tf_converter` hung with zero output. `onnx2tf` `flatbuffer_direct` exports in ~2 s, but its `float16` output uses FP16 activations that crash on CPU (`MAX_POOL_2D`); its **`float32` output (`43.49 MB`)** runs cleanly on XNNPACK CPU with FP32 I/O.
- **`AndroidMultilingualTts` requires `onStop()` + `activeDone` completion** inside `stop()` — otherwise interrupting speech leaves the TTS mutex blocked until the 20 s timeout.
- **Git push in terminal** hangs on GCM; commit locally and click **`Push origin`** in GitHub Desktop.

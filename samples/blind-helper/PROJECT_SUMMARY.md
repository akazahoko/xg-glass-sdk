# Blind Helper (`xg-glass-sdk`) — Project Summary Snapshot

> **Snapshot date:** 2026-12-27  
> **Git `HEAD`:** `15fcf6e` on `main` (clean working tree)  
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
- **Cached Test Video:** `C:\Users\Chris\.xg-glass\video_cache\yt_7VyDBm8hzaQ.mp4` (also pushed to emulator at `/data/local/tmp/xg_glass_sim_video.mp4`, `2,558,811` bytes).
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

## 3. Current System Architecture (`HEAD = 15fcf6e`)

### `kotlin/core` (Pure Kotlin / KMP)
- **`Audio.kt`:** `AudioSource.Tts(text, languageTag = null)`
- **`Models.kt`:** `DeviceCapabilities.canTriggerHaptics = false`
- **`GlassesClient.kt`:** `stopAudio()`, `triggerHaptic(HapticPattern)`, `ocrExtract(data, options)`, `detectorExtraction(data, options)`, `estimateDepth(data)` (all with safe default implementations so adapters stay source-compatible).
- **`DetectionResult.kt`:** `DetectionModel` (`YOLO`, `FAST_LITE`, `MLKIT`, `VISION_AI`, `HYBRID`), `DetectionOptions` (includes `confidenceThreshold = 0.35f`), `DetectionResult`.
- **`VisionModels.kt`:** `BoundingBoxNorm`, `DetectedItem`, `DetectorBackend`, `DepthEstimate` (extended with `blockingZone`, `isFlatCloseSurface`, `rawCenterScore`), `HapticPattern`.
- **`YoloPostProcessor.kt`:** Pure-Kotlin 80-class COCO YOLOv8 decoder (channels-first/last, normalized/pixel coords, letterbox un-mapping, greedy NMS).
- **`SsdPostProcessor.kt`:** Pure-Kotlin 90-slot EfficientDet-Lite0 / SSD decoder (`[ymin, xmin, ymax, xmax]`, skips `???` placeholders).
- **`DepthAnalyzer.kt`:** Pure-Kotlin inverse-depth analyzer for MiDaS-small; separates flat close walls/closed doors (`wall_or_door`: `cv < 0.18f`, `<= 0.95 m`, `minInv >= 650f`), localized close surfaces (`close_surface`: `<= 1.05 m`, standout `>= 0.75`), and open corridors (quiet). Scale: `950f / inv`.
- **`SpatialMath.kt`:** Horizontal zones (`LEFT`/`CENTER`/`RIGHT`), proximity (`FAR`/`NEAR`/`CLOSE`), pan/azimuth, sensitivity scaling (`1f / sensitivity`), urgency logic.
- **`IntentModels.kt`:** EN & Cantonese `IntentParser.parse()` (routes commands vs `ASK_QA`, extracts `ENLARGE` targets).
- **`VisionAssistCoreTest.kt`:** Unit tests for `SpatialMath`, `IntentParser`, `YoloPostProcessor`, `DepthAnalyzer`, and `SsdPostProcessor`.

### `kotlin/core-android` (Android Runtime)
- **Dependency:** `com.google.mlkit:object-detection:17.0.2`, `text-recognition:16.0.1`, `text-recognition-chinese:16.0.1`, `org.tensorflow:tensorflow-lite:2.16.1`.
- **`VisionAiClient.kt`:** OpenAI-compatible Vision LLM HTTP client (`api-key` vs `Bearer`, JPEG compression, latency tracking).
- **`AndroidOcrEngine.kt`:** `MLKIT_CHINESE` (mixed `zh+en`), `MLKIT_LATIN`, `VISION_AI`, `HYBRID` (routes dense `> 150 chars` or suspicious price typos to Vision AI with `detail = "high"`).
- **`AndroidYoloDetector.kt`:** Memory-mapped XNNPACK 4-thread YOLOv8n TFLite (`640×640`, `inSampleSize` decoding, EXIF rotation, `Mutex`-guarded).
- **`AndroidLiteObjectDetector.kt`:** Memory-mapped XNNPACK 4-thread EfficientDet-Lite0 INT8 (`320×320`, `allocateTensors()`, `inSampleSize`, EXIF rotation, hardened `scores` vs `classes` via tensor names / value ranges / fractional checks).
- **`AndroidDepthEstimator.kt`:** Memory-mapped XNNPACK 4-thread MiDaS-small TFLite (`256×256`, ImageNet norm, NHWC/NCHW + dynamic output shapes, `inSampleSize`, EXIF rotation).
- **`AndroidObjectDetector.kt`:** ML Kit fallback (`SINGLE_IMAGE_MODE`, EXIF rotation + upright box normalization); `init()`/`close()` manage ML Kit, YOLO, Lite, and Depth together.
- **`AndroidDetectionEngine.kt`:** Dispatches `YOLO`, `FAST_LITE`, `MLKIT`, `VISION_AI`, and `HYBRID` (YOLO-first with ML Kit fallback).
- **`AndroidMultilingualTts.kt`:** HK Cantonese (`yue-hk-x-yud-local` / `yue-HK`) & `en-US` WAV synthesis via `AudioSource.RawBytes` (temp WAV deleted in `finally`).
- **`AndroidSpeechRecognizer.kt`:** Single-utterance STT (`en-US` / `yue-Hant-HK`).
- **`AndroidHaptics.kt`:** Vibration patterns (`SHORT_TAP`, `WARNING`, `URGENT_DOUBLE`).
- **`AndroidImageProcessor.kt`:** Crop & upscale (`2.2×`) with optional contrast enhancement.

### `devices/*` (All 4 Android Adapters Wired)
- `SimulatorGlassesClient`, `RokidGlassesClient`, `RayNeoRuntimeGlassesClient`, and `InmoRuntimeGlassesClient` all override `ocrExtract()`, `detectorExtraction()`, and `estimateDepth()`.
- **`SimulatorGlassesClient.kt`** additionally upgrades live camera streaming to **CameraX `ImageAnalysis`** (`640×480` RAM frames, `STRATEGY_KEEP_ONLY_LATEST`, zero disk I/O), with `ImageCapture` fallback for local `.mp4` or single-usecase cameras; implements `canTriggerHaptics`, `stopAudio()`, `triggerHaptic()`, `AudioSource.Tts.languageTag`, and initializes `AndroidObjectDetector` (all 4 detectors/depth) on `doConnect()`.

### `samples/blind-helper` (Reference App)
- **Bundled TFLite models (all uncompressed via `noCompress += "tflite"`):**
  | Asset (`app/src/main/assets/models/`) | Size | Role |
  |---|---:|---|
  | `yolov8n_float16.tflite` | `6,434,532` B (`6.13 MB`) | 80-class COCO detector (`[1, 640, 640, 3]` → `[1, 84, 8400]`) |
  | `efficientdet_lite0_int8.tflite` | `4,563,519` B (`4.35 MB`) | Official 4-output `TFLite_Detection_PostProcess` INT8 (`320×320`, 90-slot `labelmap.txt`) |
  | `midas_small_256_fp16.tflite` | `33,507,904` B (`31.95 MB`) | Monocular inverse depth (`[1, 256, 256, 3]` → `[1, 256, 256]`) |
- **`BlindHelperEntry.kt`:**
  - Modes: `Speak Welcome`, `Describe Scene`, `Read Text` (Smart Hybrid OCR), `Enlarge View (2.2x)`, `Ask Question (Voice)`, `Start / Stop Obstacle Mode`, `Stop Speaking`.
  - Gestures: `onTap` (interrupts TTS if speaking; else 1× Describe, 2× Read Text); `onLongPress` (toggle Obstacle Mode).
  - Obstacle Mode: supports `canStreamVideo` **with automatic `capturePhoto()` polling fallback** for smart glasses without video streaming; runs YOLO/Lite/MLKit in main loop, **MiDaS Depth asynchronously** (`depthJob`, `700 ms`, `minFramesOverride = 2`), **Cloud VLM asynchronously** (`3.5 s`); stabilization window `2500 ms` (`1` frame for `CLOSE` YOLO/Lite, `2` frames for `NEAR` & `DEPTH`); speaks **`"前方安全"` / `"Path clear"`** on first clear check (~3 s), after obstacle clears, and every ~12 s.
- **`SettingsManager.kt` / `SettingsActivity.kt`:**
  - Single SharedPreferences source of truth (`blind_helper_settings`) using canonical `AIApiSettings` keys.
  - Editable **`Custom` AI model** text box + 6 verified HKUST vision presets.
  - **`DETECTION MODEL`:** `hybrid (YOLO + Cloud AI)`, `yolo`, `mlkit`, `ai`.
  - **`PERFORMANCE MODE`** (generic labels, no phone brand names): `Balanced (YOLOv8n + Depth)`, `Fast (Lite INT8, no Depth)`, `Fast + Depth (Lite INT8 + Depth)`.
- **`MainActivity.kt` / `Indicator.kt`:**
  - **SYSTEM STATUS** badges: `Object Detection` (`Hybrid (YOLO + Depth + AI)` / `On-device YOLO + Depth` / etc.), `OCR`, and **`AI Model` (`Ready`)** via `Dispatchers.IO` `/models` probe with `api-key`/`Bearer` auth.
  - UI preview throttled to ~15 FPS (`66 ms`) and decoded with `inSampleSize` targeting `720×720`.
- **Note:** `samples/blind-helper/xgglass_app_logic/` now contains only `BlindHelperEntry.kt`, `LanguageHelper.kt`, and `TestPhotoStore.kt`.

---

## 4. Recent Commits (`6aa754c` → `15fcf6e`)

| Commit | Summary |
|---|---|
| `15fcf6e` | Fix Lite INT8 4-output model, spoken Path Clear, Depth calibration & generic perf labels |
| `39bb813` | Optimize real-time obstacle FPS (`ImageAnalysis`, async Depth, Lite INT8) & glasses photo fallback |
| `c92b1f0` | Add offline YOLOv8n + MiDaS-small Depth to SDK, fix Custom model & AI Ready probe |
| `b4566dc` | Part A1: Add 6-model Vision AI benchmark harness and log 60-call results |
| `cff0ffa` | Merge `origin/main`: integrate SDK `detectorExtraction` & status indicators with Phase A |
| `cf89533` | Phase A: Migrate Blind Helper vision-assist modules into core SDK |
| `fbcf2fb` | *(Teammate)* Add `detectorExtraction` to SDK, wire into `GlassesClient`, main-page status badges |
| `6aa754c` | *(Teammate)* Consolidate settings into single `SettingsManager` + merged model language |

*(Check GitHub Desktop if `15fcf6e` still needs `Push origin`.)*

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

### B. Earlier Baseline Findings (in `PROGRESS.md`)
- **Obstacle Mode v1 → v2 (YouTube Short `7VyDBm8hzaQ`):** `384 px` + non-blocking TTS + anti-hallucination prompt dropped false car/bike alerts to zero (`1107 ms` avg, ~0.5–1.0 checks/s cloud-only).
- **ML Kit OCR Menu Audit (43 KB JPEG):** `4228 ms` cold load, `1148` chars (2m16s raw TTS), critical price typos (`HK$1,180` → `HK21,180`, `HK$1,380` → `NKS180`) → solved by Smart Hybrid OCR routing dense/suspicious text to Vision AI.

---

## 6. Remaining Roadmap

### Before 13 Jan 2027 (Progress Report & Mid-Term Poster)
1. **Part A2 — Real-Device & Emulator Obstacle Benchmarks:** Measure and log `Balanced (YOLOv8n + Depth)`, `Fast (Lite INT8)`, `Fast + Depth`, and `ML Kit` FPS/latency/accuracy using `yt_7VyDBm8hzaQ.mp4` and real phone tests (`Hybrid obstacle summary` from `logcat`).
2. **Custom HKUST Campus Dataset:** Record 20–30 s `.mp4` clips & photos (stairs, escalators, curbs, blocked walkways, closed doors, glass doors, signs, menus) and run `run_model_benchmark.py` across campus obstacle/sign photos.
3. **Sync Docs:** Update `samples/blind-helper/PROGRESS.md` and `samples/blind-helper/TEAM_GUIDE.md` with the new YOLO + MiDaS Depth + Lite INT8 + `ImageAnalysis` stack; update SDK API docs (`VisionAiClient`, `AndroidYoloDetector`, `AndroidDepthEstimator`, `SpatialMath`, `IntentParser`).
4. **Report & Poster Draft:** Pull tables/charts from `benchmark_summary.md` and `PROGRESS.md` for the **13 Jan** submission & **27 Jan** pitch.

### Phase B (Mid-Term / Post-Midterm)
- **`AndroidObjectLocator`:** 2D bounding-box lookup of a named object from Vision AI for targeted `enlarge_view`.
- **`AndroidSpatialAudioPlayer`:** Stereo L/C/R panning beacons using `SpatialMath.pan`.
- Configurable obstacle sensitivity / distance threshold slider in Settings.
- Retake/retry prompt flow (`RetryPolicy`) on blurry/failed captures + explicit **safety disclaimer** (assistive aid, not a replacement for cane/guide dog).

### Phase C (Feb 2027+)
- Physical glasses deployment & debugging (**Rokid / RayNeo / INMO** — verify BLE/Wi-Fi, real camera latency, `photo-fallback` vs streaming, temple gestures).
- Optional egocentric hand-pointer tracking & wake-word activation.
- Structured user evaluation (latency CDF, accuracy, volunteer/NGO usability survey).

---

## 7. Known Pitfalls & Lessons Learned (Already Fixed)

- **Always use JDK 21** (`$env:USERPROFILE\.xg-glass\jdk\jdk-21.0.13.1+2`) — Android Studio's JDK 25 fails builds.
- **`xg-glass run --sim --local_video` duplicates `buildConfigField` lines** in `app/build.gradle.kts` — always check `git diff` before committing.
- **MediaPipe's `efficientdet_lite0/int8` URL** returned a **2-output raw anchor model** (0 detections). Replaced with Google's official **4-output `TFLite_Detection_PostProcess`** Task Library model (`4,563,519` B).
- **CameraX `ImageCapture.takePicture()`** caps live streaming at ~1 FPS on budget phones; `ImageAnalysis` streams in RAM at 15–30 FPS with zero disk writes.
- **ML Kit `STREAM_MODE` + missing EXIF rotation** drops detections on 1–2 FPS portrait phone cameras — switched to `SINGLE_IMAGE_MODE` + EXIF rotation.
- **ML Kit default detector** only covers 5 coarse categories (`Fashion`, `Food`, `Home`, `Place`, `Plant`) — misses tables, chairs, people, walls, and doors.
- **HKUST `gemini-2.5-flash`** consumes thinking tokens from `max_tokens` (truncated even at `1024` on dense menus); use `gemini-2.5-flash-lite` by default.
- **`MainActivity.probeAiOnline()`** originally ran on the main thread without auth header or `/models` path, causing false `"Unavailable"` — fixed on `Dispatchers.IO`.
- **Gradle commands in Windows sandbox** fail with `Access is denied.` accessing `.xg-glass\jdk`; run Gradle builds with `BypassSandbox: true`.
- **Kotlin does not allow `@Volatile` on local variables** inside suspend functions — use `AtomicReference`.
- **Git push in terminal** hangs on GCM; commit locally and click **`Push origin`** in GitHub Desktop.

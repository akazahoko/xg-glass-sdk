# HKUST ECE Final Year Project (MZ02) — Mid-Term Progress Report Draft

| Field | Details |
|---|---|
| **Project Code & Title** | **MZ02:** `xg.glass` — Unified Smart Glasses Development SDK & Blind Helper Reference Application |
| **Department / Course** | Department of Electronic and Computer Engineering, HKUST |
| **Supervisor** | Prof. Zili Meng (`zilim@ust.hk`) |
| **Team Members** | CHAU Sai Fung (`21065388`) · CHEUNG Chin Ho (`21065338`) · FONG Ka Po (`21057628`) |
| **Report Draft Date** | 2026-12-28 |
| **Submission Deadline** | 13 January 2027, 23:59 (Progress Report on Canvas + FYPMS; Mid-Term Poster on FYPMS) |
| **Mid-Term Progress Day** | 27 January 2027, 13:45 Registration / 14:00–17:30 Pitch & Poster Session (LTK) |
| **Repository Snapshot** | `main` @ `202d051` + eyes-free UX upgrades *(OV70 tensor-layout fix, 16 commands, 5 UX upgrades, refreshed 3-video benchmark)* |

> **Safety Notice:** *Blind Helper is an assistive software prototype designed to supplement situational awareness. It does not replace a white cane, guide dog, or personal judgment when navigating.*

---

## 1. Executive Summary & Progress Overview

Smart glasses present a compelling hands-free form factor for assistive vision, yet existing vendor SDKs fragment camera streaming, audio playback, display output, and gesture handling across incompatible platforms. Project **MZ02** addresses this challenge through two tightly coupled deliverables:

1. **`xg.glass` Unified Smart Glasses SDK:** A layered Kotlin architecture (`kotlin/core` → `kotlin/core-android` → `devices/*`) that abstracts vendor differences behind a single `GlassesClient` contract while providing reusable, offline-capable vision-assist primitives (object detection, monocular depth, OCR, spatial audio, speech, haptics, image enhancement, wake word, and motion monitoring).
2. **Blind Helper Reference Application (`samples/blind-helper`):** A bilingual (English and Hong Kong Cantonese) assistive app built strictly as a thin consumer of the SDK, delivering **16 user commands** spanning real-time obstacle avoidance, Smart Hybrid OCR, voice-targeted and finger-pointing enlargement, low-vision filters, hands-free wake-word activation, multi-turn follow-up Q&A, quiet/haptic-only alerts, audio document framing, close-up item/color identification, and Hong Kong daily-life utilities.

### Mid-Term Status Snapshot (as of 2026-12-28)

- **Core SDK & Application Implementation:** All 3 tasks under Objective 1 (*Core Pipeline*) and Tasks 2.1–2.2 under Objective 2 (*Blind Helper App*) are **completed**. Four Android device adapters (`Simulator`, `Rokid`, `RayNeo`, and `INMO`) implement the unified OCR, detection, and sensitivity-aware depth contracts.
- **Vision AI & Offline Evaluation Complete (Initial Phase):**
  - **6-Model Vision AI Benchmark:** 60/60 API calls completed via the HKUST GenAI endpoint (no VPN required in Hong Kong). **`gemini-2.5-flash-lite`** (`1537 ms` avg) was selected as the default model for its optimal balance of speed, natural HK Cantonese, and zero price hallucinations; **`gemini-3.8-flash`** (`5792 ms` avg) achieved the strongest dense two-column OCR accuracy.
  - **3-Video × 4-Mode Offline Obstacle Benchmark:** 12/12 trials completed on an `x86_64` Android emulator (`emulator-5554`, `summary=True`, `0` detector errors). **`Fast (Lite0 INT8 + Depth)`** achieved the highest CPU throughput (**3.40 FPS**, **113.7 ms** avg), while **`High Accuracy (70-Class OV 320px + Depth)`** achieved superior indoor/transit obstacle semantics (**closed door**, **escalator**, **shelf**, **traffic sign**) with **14 urgent alerts (12 obstacle, 2 TTC)** and **18 side beacons** at **2.13 FPS** (**404.7 ms** avg) after resolving a critical YOLO tensor-layout misclassification bug.
- **Verification Health:** **98/98** unit tests pass under JDK 21 (`75` `:core` + `19` `:core-android` + `4` `:xgglass_app_logic`), all 4 device adapters compile cleanly, the Blind Helper debug APK builds cleanly, and **132/132** runnable CLI pytest cases pass (`2` skipped).
- **Remaining Prior to Final Submission:** Physical `arm64-v8a` phone obstacle benchmarking, custom HKUST campus hazard dataset collection, Phase C deployment onto physical Rokid/RayNeo/INMO glasses, structured volunteer/NGO usability evaluation, and final documentation polish.

---

## 2. Objectives & 12-Task Status Matrix

Progress is tracked against the 4 Objectives and 12 Tasks defined in the MZ02 FYP proposal (30 September 2026).

| Obj. | Task | Proposal Scope | Owner | Status | Key Evidence / Remaining Work |
|---|---|---|---|---|---|
| **1** | **1.1** | Activation, input & pre-processing | CHAU Sai Fung | ✅ Done | CameraX `ImageAnalysis` streaming, tap/long-press gestures, `AndroidSpeechRecognizer`, `WakeWordMatcher` + `AndroidWakeWordListener`, `HandPointerMath` + `AndroidHandPointerDetector`, `CaptureQuality` + `RetryPolicy`, JPEG compression. |
| **1** | **1.2** | AI models & perception pipeline | FONG Ka Po | ✅ Done | `VisionAiClient`, `AndroidOcrEngine`, `AndroidDetectionEngine` (YOLOv8n, 70-class OV `YOLOE-26n`, EfficientDet-Lite0/Lite2, ML Kit, Hybrid), `AndroidDepthEstimator` + `DepthAnalyzer` (incl. drop-off), `ApproachTracker`, `AndroidObjectLocator`, `ObjectFinderMath`, `IntentParser`. |
| **1** | **1.3** | Post-processing & multimodal outputs | CHEUNG Chin Ho | ✅ Done | `AndroidMultilingualTts` (EN/HK Cantonese), `SpatialAudioPcm` + `AndroidSpatialAudioPlayer` (stereo beacons + `EarconType` chimes), `AndroidImageProcessor` (5 `LowVisionFilter`s + 2-step progressive upscale), `SpatialMath`, `AndroidHaptics`, `stopAudio()`, `triggerHaptic()`. |
| **2** | **2.1** | Build app skeleton & settings | CHEUNG Chin Ho | ✅ Done | `samples/blind-helper/` module layout, unified `SettingsManager` + `SettingsActivity` (AI, OCR, Detection, Performance, Sensitivity, Enlarge Filter, Wake Word, Accessibility & Audio, Safety & Power), `SYSTEM STATUS` badges, amber safety banners, test photo picker. |
| **2** | **2.2** | Implement assistive functions | CHAU Sai Fung | ✅ Done | All **16 commands** (incl. Find-Object Radar, Crosswalk, Banknote/Price Tag, Expiry/Medicine, Identify Item/Color, Repeat Last, Retry/Retake, Wake Word), Follow-Up Q&A, Auto-Connect + Voice Help, Quiet/Haptic-Only Obstacle Mode, Audio Document Framing, gestures, Volume/headset shortcuts, tap-to-interrupt TTS, TalkBack pass, stillness power-saver, auto-offline fallback, Demo Mode. |
| **2** | **2.3** | Integration testing & debugging | FONG Ka Po | 🟡 Partial | Emulator smoke tests clean (`0` errors in 12/12 obstacle runs); fixed OV70 tensor bug, ART 65K `invokeSuspend` limit, XNNPACK `SIGSEGV`, and CLI `buildConfigField` duplication (`132` pytest passed, `2` skipped). **Pending:** real-phone `arm64-v8a` & physical glasses debugging. |
| **3** | **3.1** | Vision AI & model evaluation | All | 🟡 Partial | 6-model Vision AI benchmark (60/60 calls) and 3-video × 4-mode emulator obstacle benchmark (12/12 runs) completed. **Pending:** real-phone `arm64-v8a` runs & custom HKUST campus hazard/sign dataset. |
| **3** | **3.2** | Usability & UX evaluation | All | 🟡 Partial | Group A eyes-free UX controls (earcons, TTS speed, verbosity, Volume shortcuts, TalkBack) and Demo Mode implemented. **Pending:** structured blindfolded volunteer / NGO usability evaluation. |
| **3** | **3.3** | Edge-case & robustness validation | All | 🟡 Partial | Automated retry on dark/overexposed/blurry frames, auto-offline fallback, TTC/drop-off unit tests, and 2-cloud-error failover implemented. **Pending:** outdoor HK field tests (glare, glass doors, stairs, crowds, night scenes). |
| **4** | **4.1** | SDK API reference documentation | All | 🟡 Partial | Created `docs/vision-assist-sdk-api.md` covering all shared `kotlin/core` and `kotlin/core-android` vision-assist modules; updated `devices/device-simulator/docs/ocr.md`. **Pending:** final pass for `202d051` changes & final report. |
| **4** | **4.2** | Sample app & developer guides | All | 🟡 Partial | Updated `samples/blind-helper/PROGRESS.md`, `TEAM_GUIDE.md`, and `PROJECT_SUMMARY.md`. **Pending:** onboarding walkthrough polish & physical glasses setup notes. |
| **4** | **4.3** | Final report, poster & handover | All | 🟡 Partial | Mid-term Progress Report Draft prepared (this document). **Pending:** 13 Jan final submission, 27 Jan poster pitch, demo video, and May 2027 final report. |

---

## 3. Unified 3-Layer SDK Architecture

To prevent app-level duplication and ensure portability across smart glasses hardware, Blind Helper's vision-assist building blocks were migrated out of the sample app into a **3-layer SDK architecture** topped by a thin reference application (`samples/blind-helper/xgglass_app_logic/` now holds only `BlindHelperEntry.kt`, `LanguageHelper.kt`, and `TestPhotoStore.kt`).

```mermaid
flowchart TD
    subgraph App["Thin Reference App Layer (samples/blind-helper)"]
        UI["MainActivity & SettingsActivity\n(UI, TalkBack, Status Badges, Live Overlay)"]
        Entry["BlindHelperEntry\n(16 Commands, Gesture & Voice Routing, Coordinator)"]
        Settings["SettingsManager\n(Single SharedPreferences Source of Truth)"]
        Assets["Bundled Models (Uncompressed Assets)\nOV70, Lite0, Lite2, YOLOv8n, MiDaS, HandLandmarker"]
    end

    subgraph Adapters["Device Adapter Layer (devices/*)"]
        Sim["SimulatorGlassesClient\n(CameraX ImageAnalysis 30 FPS / Photo Fallback)"]
        Rokid["RokidGlassesClient"]
        RayNeo["RayNeoRuntimeGlassesClient"]
        INMO["InmoRuntimeGlassesClient"]
    end

    subgraph AndroidSDK["Android Runtime Layer (kotlin/core-android)"]
        Det["AndroidDetectionEngine\n(Yolo / Lite / ML Kit / Hybrid)"]
        Depth["AndroidDepthEstimator\n(MiDaS-small 256x256 XNNPACK)"]
        OCR["AndroidOcrEngine\n(ML Kit Chinese/Latin + Vision AI)"]
        VLM["VisionAiClient\n(OpenAI-Compatible HKUST GenAI HTTP)"]
        Loc["AndroidObjectLocator &\nAndroidHandPointerDetector"]
        IO["AndroidMultilingualTts, AndroidSpeechRecognizer,\nAndroidWakeWordListener, AndroidSpatialAudioPlayer"]
        Sys["AndroidImageProcessor, AndroidHaptics,\nAndroidMotionMonitor"]
    end

    subgraph CoreSDK["Pure Kotlin / KMP Core Layer (kotlin/core)"]
        Contract["GlassesClient Interface &\nCapabilities / Audio / Vision Models"]
        Math["SpatialMath, DepthAnalyzer,\nApproachTracker, StillnessDetector"]
        Decoders["YoloPostProcessor & SsdPostProcessor\n(Shape Classifier, NMS / End-to-End)"]
        Parsers["IntentParser, WakeWordMatcher, ConversationContext,\nDocumentFramingMath, ColorIdentifierMath,\nObjectLocatorParser, ObjectFinderMath, HandPointerMath"]
        Media["SpatialAudioPcm (Beacons + Earcons),\nImageFilterMath, CaptureQuality, RetryPolicy"]
    end

    UI --> Entry
    UI --> Settings
    Entry --> Contract
    Entry --> IO
    Entry --> Sys
    Entry --> Loc
    Entry --> Math
    Assets --> Det
    Assets --> Depth
    Assets --> Loc

    Contract --> Sim
    Contract --> Rokid
    Contract --> RayNeo
    Contract --> INMO

    Sim --> Det
    Sim --> Depth
    Sim --> OCR
    Rokid --> Det
    Rokid --> Depth
    Rokid --> OCR
    RayNeo --> Det
    RayNeo --> Depth
    RayNeo --> OCR
    INMO --> Det
    INMO --> Depth
    INMO --> OCR

    Det --> Decoders
    Depth --> Math
    OCR --> VLM
    Loc --> Parsers
    Loc --> VLM
    IO --> Media
    Sys --> Media
    Sys --> Math
```

### Layer Responsibilities

1. **Layer 1 — Pure Kotlin / KMP Core (`kotlin/core`, `com.xgglass.core`):**
   - Platform-independent contracts (`GlassesClient` with safe defaults for `stopAudio()`, `triggerHaptic()`, `ocrExtract()`, `detectorExtraction()`, and `estimateDepth(data, sensitivity)`), plus `AudioSource.Tts(text, languageTag)` and `DeviceCapabilities.canTriggerHaptics`.
   - Deterministic, host-testable algorithms: 5-sector `SpatialMath`, `DepthAnalyzer` (wall/door separation + lower-center drop-off heuristic), `ApproachTracker` (closing speed & TTC), `StillnessDetector` (low-pass gravity filter), `YoloPostProcessor` / `SsdPostProcessor`, `SpatialAudioPcm` (constant-power stereo beacons + earcons), `ImageFilterMath`, `CaptureQuality`, `IntentParser`, `WakeWordMatcher`, `ObjectLocatorParser`, `ObjectFinderMath`, and `HandPointerMath`.
2. **Layer 2 — Android Runtime (`kotlin/core-android`, `com.xgglass.core.android`):**
   - Executes on-device inference via TensorFlow Lite (memory-mapped XNNPACK, 2–4 threads, reusable buffers, fast EXIF APP1 skip, `inSampleSize` decoding), Google ML Kit (Object Detection & Chinese/Latin OCR), and MediaPipe `HandLandmarker`.
   - Provides OpenAI-compatible Vision AI HTTP integration (`VisionAiClient`), automatically applying `api-key` for `azure-api.net` (HKUST GenAI) and `Authorization: Bearer` otherwise.
   - Manages Android audio/sensor lifecycles: `AndroidMultilingualTts` (HK Cantonese & `en-US`, instant `onStop()` mutex release), `AndroidSpeechRecognizer` + cooperating `AndroidWakeWordListener`, `AndroidSpatialAudioPlayer` (`USAGE_ASSISTANCE_SONIFICATION`, mixes alongside TTS), `AndroidHaptics`, and `AndroidMotionMonitor`.
3. **Layer 3 — Device Adapters (`devices/*`):**
   - `SimulatorGlassesClient`, `RokidGlassesClient`, `RayNeoRuntimeGlassesClient`, and `InmoRuntimeGlassesClient` all override `ocrExtract()`, `detectorExtraction()`, `estimateDepth(data)`, and `estimateDepth(data, sensitivity)`.
   - `SimulatorGlassesClient` streams live camera frames via **CameraX `ImageAnalysis`** (`640×480` RAM frames, `STRATEGY_KEEP_ONLY_LATEST`, zero disk I/O, up to `30 FPS` `NATIVE` tier, front-camera horizontal mirroring) with `ImageCapture` fallback for local `.mp4` or single-usecase camera setups.
4. **Reference App (`samples/blind-helper`):**
   - Coordinates user interaction, safety disclaimers, settings persistence (`blind_helper_settings` via `SettingsManager`), system status badges (`Object Detection`, `OCR`, `AI Model` `/models` probe), and live preview overlays (`#00E676` bounding boxes showing `<label> <conf>% · <dist>m`).

### Bundled On-Device Model Assets

All models are packaged uncompressed (`noCompress += "tflite"` / `"task"`) under `samples/blind-helper/app/src/main/assets/models/`:

| Asset | Size | Runtime / Input → Output | Role |
|---|---:|---|---|
| `blind_nav_ov.tflite` + `blind_nav_labels.txt` | `10.52 MB` (`70` classes) | TFLite `YOLOE-26n` (`[1,320,320,3]` → `[1,106,2100]`) | High Accuracy open-vocab HK/campus hazards (`door`, `glass door`, `closed door`, `stairs`, `escalator`, `curb`, `pillar`, `wet floor sign`, etc.) |
| `efficientdet_lite2_int8.tflite` | `7.21 MB` | TFLite INT8 4-output (`448×448`) | Balanced default detector |
| `efficientdet_lite0_int8.tflite` | `4.35 MB` | TFLite INT8 4-output (`320×320`) | Fast CPU-first detector tier |
| `yolov8n_float16.tflite` | `6.13 MB` (`80` classes) | TFLite (`[1,640,640,3]` → `[1,84,8400]`) | COCO fallback detector |
| `midas_small_256_fp16.tflite` | `31.95 MB` | TFLite MiDaS-small (`[1,256,256,3]` → `[1,256,256]`) | Async monocular inverse depth & drop-off heuristic |
| `hand_landmarker.task` | `7.46 MB` | MediaPipe 21-point Hand Landmarker | Offline egocentric finger-pointing enlargement |

---

## 4. Blind Helper Core Features & UX/Safety Enhancements

### 4.1 Complete Command Surface (16 Commands)

| # | Command ID | Display Title | Group | Behavior & Safety Notes |
|---:|---|---|---|---|
| 1 | `speak_welcome` | Speak Welcome (Test TTS) | Core | Plays EN / Cantonese TTS sanity check. |
| 2 | `describe_scene` | Describe Scene | Core | 1–2 concise spoken sentences (respects verbosity); offline `YOLO_OPEN_VOCAB` fallback if cloud fails. |
| 3 | `read_text` | Read Text | Core | **Smart Hybrid OCR** (+ optional Audio Document-Framing Guide): offline `MLKIT_CHINESE` (`<= 150 chars`); escalates dense/price typos to Vision AI (`detail = "high"`), offline retry. |
| 4 | `enlarge_view` | Enlarge View (2.2x) | Core | Voice-targeted (`AndroidObjectLocator`) or finger-pointed (`AndroidHandPointerDetector` + Vision AI fallback) crop, else center `45%×45%`; applies 2-step progressive upscale + selected `LowVisionFilter`. |
| 5 | `find_object` | Find Object (Radar) | Group C | Streams `HIGH` (`640×480`) with `YOLO_OPEN_VOCAB` up to `25 s`; stereo `"bib-bib"` radar + EN/Cantonese turn cues; lock-on at `centeredHits >= 2`; one-shot cloud fallback if unseen `>= 6 s`. |
| 6 | `ask_voice` | Ask Question (Voice) | Core | Single-utterance STT (`en-US` / `yue-Hant-HK`), routes intents via `IntentParser` (incl. `FOLLOW_UP`, `REPEAT_LAST`, `HELP`, `SET_QUIET_MODE`, `IDENTIFY_ITEM`, `RETRY`, `SET_SENSITIVITY`) or runs visual Q&A with offline fallback. |
| 7 | `check_crosswalk` | Traffic Light / Crosswalk | Group C | High-detail Vision AI pedestrian signal & oncoming vehicle check; appends mandatory safety reminder (*"Always listen for traffic before crossing"*) on every path. |
| 8 | `check_currency` | Banknote / Price Tag | Group C | High-detail Vision AI (+ optional Audio Document-Framing Guide) for HKD banknotes (`$10`–`$1,000`), Octopus reader screens, and price tags; explicit never-guess prompt + offline `MLKIT_CHINESE` OCR retry. |
| 9 | `check_expiry` | Expiry / Medicine Label | Group C | High-detail Vision AI (+ optional Audio Document-Framing Guide) for `EXP`/`Best Before`/`Use By`/`此日期前最佳` and dosage instructions; explicit never-guess prompt + offline `MLKIT_CHINESE` OCR retry. |
| 10 | `retry_last` | Retry / Retake | Proposal Gap | Re-runs the last `LastAction` (Describe, OCR, Enlarge, Find, Crosswalk, Currency, Expiry, Identify Item, or Ask Q&A). |
| 11 | `toggle_wake_word` | Toggle Wake Word | Proposal Gap | Toggles and persists continuous hands-free wake-word listening (`Hey Glass` / `你好眼鏡`). |
| 12 | `obstacle_start` | Start Obstacle Mode | Core | Launches continuous multi-threaded local obstacle detection + async MiDaS Depth + TTC + drop-off + beacons + optional async Cloud VLM (`3.5 s`) + Quiet/Haptic-Only toggle support. |
| 13 | `obstacle_stop` | Stop Obstacle Mode | Core | Cleanly cancels stream & awaits `depthJob` shutdown before closing native TFLite interpreters; logs aggregate summary metrics. |
| 14 | `stop_audio` | Stop Speaking | Core | Immediately cancels active TTS speech, stops active Find-Object Radar if running, and releases the speech mutex without stalling. |
| 15 | `identify_item` | Identify Item / Color | UX Upgrade | Crops center `55%×55%`, computes offline dominant color (12 EN/Cantonese RGB→HSV colors via `ColorIdentifierMath`), runs high-detail Vision AI for item/color/pattern/text, with offline color + `YOLO_OPEN_VOCAB` fallback. |
| 16 | `repeat_last` | Repeat Last Answer | UX Upgrade | Replays `lastSpokenResponse` across Describe, OCR, Crosswalk, Currency, Expiry, Identify Item, Ask Q&A, and Follow-Up Q&A with one tap or voice phrase (`"repeat last"`, `"講多次"`). |

### 4.2 Real-Time 4-Mode Offline Obstacle Mode & Safety Intelligence

- **Zero-polling pipeline:** Runs on `Dispatchers.Default` with `Channel.CONFLATED` frame delivery (`NATIVE` 30 FPS tier for offline modes; `HIGH` 15 FPS for hybrid/cloud) and 3-tier priority speech (`LOW` clear-path, `NORMAL` commands, `URGENT` hazards at `1.15×` speed with barge-in and distance-jitter deduplication).
- **4 selectable detection tiers:** `Fast (Lite0 INT8 + Depth)`, `Balanced (Lite2 INT8 + Depth)`, `High Accuracy (70-Class OV 320px + Depth)`, and `ML Kit (Offline + Depth)`.
- **Async MiDaS-small Depth & Drop-off Detection:** Runs on an independent coroutine (`900 ms` fast / `800 ms` balanced & high) so foreground detection is never blocked. Divides frames into **5 plain directional sectors** (`LEFT`, `FRONT_LEFT`, `FRONT`, `FRONT_RIGHT`, `RIGHT`), fuses approximate distance (`60%` MiDaS sector depth + `40%` class-height pinhole fallback), separates flat close walls/doors from open corridors, and inspects lower-center floor bands (`x ∈ [0.30, 0.70]`) to emit urgent `"drop_off"` warnings when a non-linear step-down is detected without a blocking wall.
- **Approaching-Speed TTC Alerts (`ApproachTracker`):** Maintains distance baselines across high-FPS frames (`minDeltaTimeMs = 200L`, `maxSampleAgeMs = 1_600L`) to trigger `1.25×` `URGENT` TTS, urgent directional stereo beeps, and `URGENT_DOUBLE` haptics (`1.4 s` cooldown).
- **Decoupled Stereo `"bib-bib"` Beacons:** Active across all four obstacle modes for side objects (`cx < 0.35` or `> 0.65`, `1.8 s` per-side cooldown) using constant-power stereo PCM mixed alongside TTS.
- **Stillness Power-Saver (`StillnessDetector` + `AndroidMotionMonitor`):** Low-pass gravity filter (`motionDeltaThreshold = 0.45f`, `stillnessDelayMs = 5_000L`) doubles the depth interval and pauses `380 ms` per loop while stationary (with a `3 s` post-alert guard).
- **Auto-Offline Fallback:** Switches `VISION_AI` obstacle mode to local `BALANCED_LITE2` + Depth after 2 consecutive cloud errors and provides `YOLO_OPEN_VOCAB` + optional 80-char `MLKIT_CHINESE` OCR fallbacks for scene/Q&A/OCR failures.

### 4.3 Low-Vision Enlargement, Wake Word & Eyes-Free UX

- **Targeted & Finger-Pointing Enlarge:** Combines local-first 70-class EN/Cantonese alias matching (`ObjectLocatorParser` with longest-key specificity) and on-device MediaPipe 21-point hand landmarking (`HandPointerMath` projects past `PIP → TIP` and rejects fists/open palms), falling back to Vision AI JSON bounding-box grounding.
- **5 Low-Vision Filters & Progressive Upscaling:** Supports `NORMAL`, `SHARPEN` (unsharp mask), `HIGH_CONTRAST`, `INVERT`, and `YELLOW_ON_BLACK` with 2-step progressive upscaling (`800 px`, JPEG `90`). When display output uses `INVERT` or `YELLOW_ON_BLACK`, a separate natural-color `SHARPEN` crop is sent to the Vision AI model so interpretation accuracy is preserved.
- **Hands-Free Wake Word:** `WakeWordMatcher` supports 7 English and 6 Cantonese/Traditional Chinese default phrases with trailing-command extraction. `AndroidWakeWordListener` runs continuously on `Dispatchers.Main` with `12 s` session timeout, backoff up to `3 s`, `600 ms` post-wake cooldown, and mutual pause/resume cooperation with `AndroidSpeechRecognizer` inside `listenMutex`.
- **Group A Eyes-Free Usability Controls:** Centered stereo interaction earcons (`CAPTURE`, `THINKING`, `LISTENING`, `READY`, `ERROR`), configurable TTS speech speed (`0.8×–2.0×`), EN/Cantonese response verbosity (`BRIEF` / `NORMAL` / `DETAILED`), hardware Volume/headset button shortcuts (Volume Up / Headset Hook / Play-Pause → Voice Ask; Volume Down → Describe / long-press Obstacle Mode), audio-first connection announcements, and TalkBack accessibility pass (`accessibilityHeading`, `accessibilityLiveRegion="polite"`, descriptive `contentDescription`s).
- **Capture Quality & Retry Flow:** Live single-shot captures run `AndroidImageProcessor.assessCaptureQuality()` (`TOO_DARK`, `OVEREXPOSED`, `TOO_BLURRY`) inside `runWithRetryPrompt(RetryPolicy(maxRetries = 1))`, automatically cueing and retrying once on poor frames.

### 4.4 Five New Eyes-Free UX Upgrades

All three new Settings toggles default to **`false`** so existing benchmark runs and default behavior stay deterministic:

1. **(a) Multi-Turn Follow-Up Q&A + Repeat Last (`ConversationContext` & `repeat_last`):** Caches the last captured image and up to **`3` Q&A turns** for **`60 s`** (`ttlMs = 60_000L`), feeding prior turns into `VisionAiClient.analyzeImage(..., history = ...)` without retaking a photo (resets automatically on image change or expiry). `repeat_last` replays `lastSpokenResponse` on tap or voice (`"repeat last"`, `"say that again"`, `"講多次"`, `"再講一次"`, `"重讀"`).
2. **(b) Auto-Connect on Launch + Voice Help (`blind_helper_auto_connect`, `AssistMode.HELP`):** When enabled, `MainActivity.onCreate()` calls `connectSimulator()` once automatically after initialization so low-vision users skip tapping Connect. Saying `"help"` / `"what can you do"` / `"有咩功能"` / `"點用"` speaks a concise ~10 s EN/Cantonese guide to gestures, Volume shortcuts, wake phrases, and top commands.
3. **(c) Quiet / Haptic-Only Obstacle Mode (`blind_helper_quiet_obstacle`, `AssistMode.SET_QUIET_MODE`):** Suppresses spoken obstacle, clear-path, depth, and TTC speech in meetings or quiet transit, replacing TTS with directional stereo `"bib-bib"` beeps plus `URGENT_DOUBLE` (`CLOSE`/TTC/drop-off) or `WARNING` (`NEAR`) haptics while keeping live display overlays and logs active. Supports instant voice toggle (`"quiet mode"` / `"靜音模式"` and `"voice alerts"` / `"開返語音"`) with `runtimeQuietOverride` cleared on return from Settings.
4. **(d) Audio Document-Framing Guide (`blind_helper_doc_framing`, `DocumentFramingMath`):** Before `Read Text`, `Banknote / Price Tag`, or `Expiry / Medicine Label`, streams up to `3.5 s` (`MEDIUM` 640×480), runs `AndroidOcrEngine.detectTextBoxes()` + sharpness check, and gives EN/Cantonese alignment prompts at `<= 1` cue per `1.1 s` (`NO_TEXT`, `MOVE_LEFT/RIGHT/UP/DOWN`, `MOVE_BACK`, `MOVE_CLOSER`, `HOLD_STEADY`, `READY`). Bypassed cleanly when a static test photo is loaded or streaming is unavailable.
5. **(e) Close-Up Color / Item Identifier (`identify_item`, `ColorIdentifierMath`):** Crops the center **`55% × 55%`** (`max 800 px`, JPEG `85`), extracts an offline dominant center color across **`12` everyday EN/Cantonese colors** (center `36% × 36%` RGB → HSV), and calls high-detail Vision AI for item/color/pattern/visible text — falling back to offline color + `YOLO_OPEN_VOCAB` when offline.

---

## 5. Related Work Comparison

Existing assistive vision apps and dedicated wearables solve parts of the problem but typically lock users into proprietary hardware, cloud-only pipelines, or non-Hong-Kong language/API ecosystems.

| System | Hardware Portability | Offline Obstacle + Depth | HK Cantonese (STT/TTS/AI) | Zero-VPN Access in HK | Open / Extensible SDK |
|---|---|---|---|---|---|
| **`xg.glass + Blind Helper` (Ours)** | **4 adapters** (Simulator, Rokid, RayNeo, INMO) via one `GlassesClient` contract | **Yes** — 4 local detectors + async MiDaS depth, TTC, drop-off & stereo beacons | **Yes** — `yue-Hant-HK` STT, local `yue-HK` TTS, natural HK Cantonese prompts | **Yes** — HKUST GenAI endpoint (`api-key`, no VPN) | **Yes** — KMP + Android layered Kotlin SDK |
| **Be My Eyes** *(App / Be My AI)* | Smartphone + Meta smart glasses integration (limited vendor tie-in) | **No** — cloud volunteer / VLM only | Partial (multi-language VLM; human volunteers vary) | Partial (commercial cloud / partner routing) | **No** — closed consumer app |
| **Seeing AI** *(Microsoft)* | Smartphone only (iOS / Android) | **No** — no continuous real-time depth/TTC obstacle mode | Partial (Chinese supported; HK Cantonese nuances limited) | Varies (cloud services depend on region) | **No** — closed consumer app |
| **Envision Glasses** | Proprietary Google Glass / vendor frame | **No** — relies on cloud OCR/scene description | Partial (Cantonese TTS available; cloud-dependent) | Varies (cloud API dependencies) | **No** — closed commercial OS |
| **OrCam MyEye** | Proprietary clip-on dedicated camera | **No** — focused on reading/face/product ID, not depth navigation | Limited (fixed built-in language packs) | **Yes** (fully offline hardware) | **No** — closed proprietary firmware |

---

## 6. Experimental Evaluation & Benchmarks

### 6.1 6-Model Vision AI Benchmark (HKUST GenAI API)

- **Date / Endpoint:** 2026-12-27 · `https://hkust.azure-api.net/hkust-genai/v1/chat/completions` (`api-key` auth, no VPN required in Hong Kong)
- **Methodology:** `samples/blind-helper/benchmarks/run_model_benchmark.py` — `2` runs × `5` task-image pairs = `10` calls/model (`60/60` succeeded). Test inputs: a desk/fine-text scene photo (`describe_en`, `describe_yue`, `ocr_yue`, `obstacle_yue`) and a 43 KB bilingual two-column menu photo (`ocr_yue`).

| Model | Success | Avg Latency (ms) | Min / Max (ms) | Avg Comp. Tokens | Obstacle (`obstacle_yue`) | Menu OCR (`ocr_yue`, 43 KB 2-col) | Cantonese Quality | Selection Verdict |
|---|---:|---:|---:|---:|---:|---|---|---|
| **`gemini-2.5-flash-lite`** | 10/10 | **1537** | 1186 / 1884 | 47 | 1254 ms (`SAFE`) | **1785 ms** — accurate `$1,180`/`$780`/`$680`/`+$118`, 0 hallucinations (missed right col) | Very natural HK Cantonese | **Default model** |
| **`gemini-3.8-flash`** | 10/10 | 5792 | 3121 / 10083 | 453 | 4730 ms (`SAFE`) | **7088 ms** — best accuracy (both columns, abalone, add-on wine, all 4 desk texts) | Best HK Cantonese + UX prompt | **Best for dense OCR** |
| **`gemini-2.5-flash`** | 10/10 | 3444 | 1531 / 5827 | 602 | 1557 ms (`SAFE`) | **4384 ms — truncated both runs** (`finish_reason=length`, `1020/1024` thinking tokens) | Natural HK Cantonese | Needs `max_tokens >= 2048` |
| **`gpt-4.1-mini`** | 10/10 | 2297 | 1142 / 3561 | 54 | 1470 ms (`SAFE`) | **2696 ms** — accurate run 1; dish/price errors (`$890`) on run 2 | Good Cantonese | Decent backup |
| **`gpt-4o-mini`** | 10/10 | 2864 | 2171 / 3336 | 44 | 2534 ms (`SAFE`) | **2582 ms — fabricated prices** (`$78`, `$198`, `$580`) + 8,696–14,363 input tokens | Written Mandarin + bullets | **Not recommended** |
| **`qwen-vl`** *(HKUST local)* | 10/10 | **516** | 103 / 1275 | 60 | **117 ms** (`SAFE`) | **1206 ms — fabricated prices** (`$680` salad, `$380` sushi, `$60/$80` steak) | Awkward phrasing | Ultra-fast obstacle only; **never OCR** |
| `deepseek/deepseek-v4-flash` *(earlier probe)* | — | — | — | — | — | **HTTP 404** (no image input on HKUST endpoint) | — | Text-only |

**Supporting Baseline Findings (`PROGRESS.md`):**
- **Cloud Obstacle Mode v1 → v2 (`yt_7VyDBm8hzaQ.mp4`):** Resizing to `384 px`, making TTS non-blocking, and enforcing an anti-hallucination prompt cut false car/bike alerts to zero (`1107 ms` avg, `~0.5–1.0 checks/s` cloud-only), motivating our hybrid on-device architecture.
- **Standalone ML Kit Menu OCR Audit (43 KB JPEG):** Extracted `1,148 chars` (`~2 min 16 sec` raw TTS, `4228 ms` cold load on emulator CPU) with severe price typos (`HK$1,180` → `HK21,180`, `HK$1,380` → `NKS180`, `HK$780` → `HKS780`), directly justifying **Smart Hybrid OCR** routing dense/suspicious text to Vision AI.

### 6.2 3-Video × 4-Mode Offline Obstacle Mode Benchmark

- **Date / Device:** 2026-12-28 17:43 *(OV70 rows refreshed post-fix)* · `emulator-5554` (`x86_64` debug APK, `power_saver=false`, `sens=1.0x`)
- **Harness & Inputs:** `samples/blind-helper/benchmarks/run_obstacle_benchmark.py` — 3 cached 1280×720 30 fps H.264/avc1 videos (`yt_x_UO_YQAD_k.mp4` 71 s, `yt_L_w5Dc2m5XI.mp4` 63 s, `yt_oL5bVJVoNMQ.mp4` 64 s), ~18–24 s active obstacle mode per trial (**12/12 runs logged `summary=True`, `0` errors**).

#### Aggregate 4-Mode Comparison (Mean Across 3 Videos)

| Mode | Runs | Source | Local FPS | Avg Local Latency (ms) | Local Checks | Depth Checks | Avg Depth Latency (ms) | Urgent Count | Obs Alerts | Depth Alerts | TTC Alerts | Drop-off Alerts | Side Beacons | Errors |
|---|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| **Fast (Lite0 INT8 + Depth)** | 3 | `stream` | **3.40** | 113.7 | 72.7 | 18.3 | 316.3 | 8 | 7 | 0 | 2 | 0 | 12 | 0 |
| **Balanced (Lite2 INT8 + Depth)** | 3 | `stream` | 2.50 | 343.3 | 57.3 | 19.7 | 352.7 | 7 | 7 | 0 | 2 | 0 | 8 | 0 |
| **High Accuracy (70-Class OV 320px + Depth)** | 3 | `stream` | 2.13 | 404.7 | 48.3 | 20.0 | 340.0 | **14** | **12** | 0 | 2 | 0 | **18** | 0 |
| **ML Kit (Offline + Depth)** | 3 | `stream` | 3.13 | **81.3** | 68.3 | 19.7 | 337.3 | 14 | 13 | 0 | 4 | 0 | 25 | 0 |

#### Per-Video Breakdown & Label Semantics

| Video | Mode | Elapsed (s) | Local Checks | Local FPS | Avg Local (ms) | Depth Checks | Avg Depth (ms) | Urgent | Obs | TTC | Side | Top Detected Labels |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|
| `x_UO_YQAD_k` | Fast (Lite0 INT8 + Depth) | 21.1 | 66 | 3.1 | 123 | 18 | 357 | 2 | 2 | 1 | 5 | `person:6`, `potted plant:2` |
| `x_UO_YQAD_k` | Balanced (Lite2 INT8 + Depth) | 21.9 | 54 | 2.4 | 356 | 19 | 369 | 2 | 2 | 1 | 2 | `person:3`, `potted plant:2` |
| `x_UO_YQAD_k` | High Accuracy (OV70 320px + Depth) | 23.5 | 51 | 2.1 | 409 | 22 | 334 | 2 | 2 | 1 | 8 | `person:9`, `potted plant:2` |
| `x_UO_YQAD_k` | ML Kit (Offline + Depth) | 20.6 | 64 | 3.1 | 92 | 18 | 337 | 5 | 5 | 0 | 7 | `object:8`, `fashion good:2`, `place:1`, `plant:1` |
| `L_w5Dc2m5XI` | Fast (Lite0 INT8 + Depth) | 21.4 | 73 | 3.3 | 118 | 19 | 300 | 2 | 2 | 0 | 3 | `chair:5` |
| `L_w5Dc2m5XI` | Balanced (Lite2 INT8 + Depth) | 24.1 | 64 | 2.6 | 333 | 21 | 345 | 2 | 2 | 0 | 4 | `surfboard:3`, `chair:2`, `tv:1` |
| `L_w5Dc2m5XI` | High Accuracy (OV70 320px + Depth) | 21.5 | 44 | 2.0 | 430 | 19 | 347 | 6 | 5 | 0 | 3 | **`escalator:5`, `traffic sign:3`** |
| `L_w5Dc2m5XI` | ML Kit (Offline + Depth) | 21.5 | 69 | 3.2 | 70 | 20 | 321 | 2 | 2 | 0 | 5 | `object:7` |
| `oL5bVJVoNMQ` | Fast (Lite0 INT8 + Depth) | 20.4 | 79 | 3.8 | 100 | 18 | 292 | 4 | 3 | 1 | 4 | `train:6`, `refrigerator:2` |
| `oL5bVJVoNMQ` | Balanced (Lite2 INT8 + Depth) | 21.2 | 54 | 2.5 | 341 | 19 | 344 | 3 | 3 | 1 | 2 | `train:3`, `refrigerator:3` |
| `oL5bVJVoNMQ` | High Accuracy (OV70 320px + Depth) | 21.5 | 50 | 2.3 | 375 | 19 | 339 | 6 | 5 | 1 | 7 | **`closed door:8`, `shelf:5`** |
| `oL5bVJVoNMQ` | ML Kit (Offline + Depth) | 22.9 | 72 | 3.1 | 82 | 21 | 354 | 7 | 6 | 4 | 13 | `object:21`, `home good:2` |

#### Key Benchmark Insights

1. **Semantic superiority of OV70 for indoor/transit navigation:** On `oL5bVJVoNMQ`, COCO-based Lite0/Lite2 misclassified hallway structures as **`train`** and **`refrigerator`**, whereas **`OV70`** correctly reported **`closed door`** and **`shelf`**. On `L_w5Dc2m5XI`, Lite0/Lite2 emitted **`chair`**, **`surfboard`**, and **`tv`**, whereas **`OV70`** detected **`escalator`** and **`traffic sign`**. ML Kit produced generic **`object:36`** labels across all 3 clips.
2. **Async MiDaS depth isolation:** Depth consistently completed **18.3–20.0 checks per trial** at **316.3–352.7 ms** on its separate coroutine interval without stalling foreground detection. (No depth-only or drop-off alerts fired in these 3 clips at `sens=1.0x`.)
3. **Stream-pipeline ceiling:** Although ML Kit inference (`81.3 ms`) is ~28% faster than Lite0 (`113.7 ms`), both plateaued at **3.13–3.40 FPS** on the emulator because JPEG decoding, frame delivery, and preview rendering share the pipeline budget.

#### Three Critical Bugs Discovered & Resolved Through Benchmarking

| # | Symptom Observed | Root Cause | Fix & Verified Impact |
|---:|---|---|---|
| **1** | **OV70 & YOLOv8n returned 0 detections across 117 frames (0 errors)** | `AndroidYoloDetector` checked the end-to-end heuristic (`s[1] in 1..500 && s[2] >= 6`) *before* the standard `4+C` layout check. Both `blind_nav_ov.tflite` (`[1, 106, 2100]`) and `yolov8n_float16.tflite` (`[1, 84, 8400]`) were misclassified as NMS-free end-to-end tensors and routed to `decodeEndToEnd()`. | Extracted pure-Kotlin `YoloPostProcessor.classifyOutputShape()` and `selectDetectionTensor()` (checks `STANDARD` first; bounds `END_TO_END` stride to `6..64`). Unblocked OV70 detection (**14 urgent [12 obs, 2 TTC], 18 side beacons**), improved OV70 throughput (**1.80 FPS / 472.7 ms → 2.13 FPS / 404.7 ms**), and restored Targeted/Pointing Enlarge, Find-Object Radar, and Offline Scene Fallback. |
| **2** | **`Hybrid obstacle summary` never logged on stop across all 4 modes** | `startObstacleModeCommand()`'s generated `invokeSuspend` bytecode had grown to **90,356–91,346 instructions**, exceeding ART's 65K compiler limit and causing `JobCancellationException` / `NoSuchFieldError` aborts inside `finally`. | Extracted `runLocalObstacleStep(...)` and `cleanupObstacleRun(...)` to keep every suspend method well below ART's limit. Verified **12/12** runs log `summary=True`. |
| **3** | **Intermittent native `SIGSEGV` crash on stopping Obstacle Mode** | `AndroidObjectDetector.close()` tore down TFLite interpreters while an in-flight `depthJob` was still executing inside native XNNPACK code. | Awaited `withTimeoutOrNull(4_000L) { depthJob?.join() }` inside `cleanupObstacleRun(...)` before closing interpreters. Verified **0** crashes and **0** errors across 12/12 trials. |

### 6.3 Automated Test Coverage & Build Verification

| Verification Suite | Scope | Command / Environment | Result |
|---|---|---|---|
| **Core SDK Host Unit Tests** | `SpatialMath`, `IntentParser` (incl. 5 new modes), `ConversationContext`, `DocumentFramingMath`, `ColorIdentifierMath`, `ObjectFinderMath`, `WakeWordMatcher`, `ImageFilterMath`, `YoloPostProcessor`, `SsdPostProcessor`, `SpatialAudioPcm`, `DepthAnalyzer`, `ApproachTracker`, `StillnessDetector`, `ObjectLocatorParser`, `HandPointerMath`, `CaptureQuality`, `runWithRetryPrompt` | `.\gradlew.bat :core:testAndroidHostTest` (JDK 21) | **75 passed**, 0 failed |
| **Core-Android Unit Tests** | Android runtime helpers, `SecureStore`, `Pcm8`, `AndroidMotionMonitorTest` (5) | `.\gradlew.bat :core-android:testDebugUnitTest` (JDK 21) | **19 passed**, 0 failed |
| **App Logic Unit Tests** | `LanguageHelperTest` (4) | `.\gradlew.bat :xgglass_app_logic:testDebugUnitTest` (JDK 21) | **4 passed**, 0 failed |
| **Device Adapter Compilation** | `:device-simulator`, `:device-rokid`, `:device-rayneo-runtime`, `:device-inmo-runtime` | `.\gradlew.bat ...:compileDebugKotlin` (JDK 21) | **4/4 clean** |
| **CLI Tooling Regression Suite** | `tools/` (`xg-glass` CLI, incl. 4 regression tests for `buildConfigField` deduplication in `tools/xg_glass_cli/scaffold.py`) | `python -m pytest -v` (`tools/`) | **132 passed, 2 skipped** |
| **Reference App Build** | `:xgglass_app_logic:compileDebugKotlin :app:assembleDebug` | Gradle (JDK 21, clean `XG_SIM_VIDEO_PATH=""`) | **BUILD SUCCESSFUL** |

*(Total unit tests: **98** = `75` `:core` + `19` `:core-android` + `4` `:xgglass_app_logic`; 0 failures.)*

---

## 7. Challenges, Known Limitations & Mitigations

| Limitation / Risk | Impact | Current Status & Mitigation |
|---|---|---|
| **Emulator `x86_64` CPU vs. Physical `arm64-v8a` Phone** | Reported obstacle latencies (`81.3–404.7 ms`, `2.13–3.40 FPS`) reflect host-CPU execution in `x86_64` debug builds without mobile NPU/GPU delegates or real camera ISP pipelines. | **Explicit caveat for Mid-Term Report & Poster.** Absolute latency and battery claims must not be generalized until `run_obstacle_benchmark.py` is re-run on physical `arm64-v8a` Android phones. |
| **Pending Phase C Physical Smart Glasses Testing** | Simulator validates SDK logic and CameraX streaming, not physical glasses BLE/Wi-Fi pairing, real camera latency, `photo-fallback` vs streaming behavior, open-ear speaker clarity, or temple gesture ergonomics. | All 4 adapters (`Simulator`, `Rokid`, `RayNeo`, `INMO`) already share the unified SDK contracts. Dedicated hardware bring-up and debugging are scheduled for **February 2027**. |
| **Pending Structured UX & Volunteer Evaluation** | No quantitative human-factors results (latency CDF, task completion rate, cognitive load, or NGO feedback) have been collected yet. | Group A eyes-free UX controls and safety disclaimers are ready; blindfolded volunteer / NGO usability evaluation is scheduled for **March 2027**. |
| **Missing Custom HKUST Campus Dataset** | Public YouTube test videos did not trigger depth-only or drop-off alerts (`0` events at `sens=1.0x`), and campus-specific signs/glass doors/curbs remain untested in a standardized set. | Record 20–30 s `.mp4` clips & photos of HKUST stairs, escalators, curbs, blocked walkways, closed/glass doors, signs, banknotes, and medicine labels before 13 Jan 2027. |
| **Cloud AI Hallucinations & Regional Blocking** | Google AI Studio is region-blocked in HK; `gpt-4o-mini` and `qwen-vl` fabricated menu prices; `gemini-2.5-flash` truncated due to thinking tokens; `deepseek/deepseek-v4-flash` lacks image input. | Use HKUST GenAI API (no VPN required), default to `gemini-2.5-flash-lite` (`max_tokens = 1024`/`512`), enforce never-guess prompts for currency/expiry/crosswalk, and fall back to offline `MLKIT_CHINESE` / `YOLO_OPEN_VOCAB` when offline. |
| **Continuous Wake-Word & STT Contention** | Android `SpeechRecognizer` cannot serve two concurrent sessions reliably. | `AndroidSpeechRecognizer` explicitly calls `pauseForStt()` / `resumeAfterStt()` inside `listenMutex`, with `600 ms` post-wake cooldown and exponential backoff up to `3 s`. |
| **Build & Export Tooling Constraints** | Android Studio's JDK 25 breaks AGP/Gradle; Ultralytics TFLite export blocks on Windows; MediaPipe's `efficientdet_lite0/int8` URL returned a 2-output anchor model. | Standardize on managed JDK 21 (`~/.xg-glass/jdk/`), bundle Google's official 4-output INT8 Task Library models, and use `onnx2tf` `flatbuffer_direct` FP32 when re-exporting custom models. |

---

## 8. Remaining Schedule (January – May 2027)

| Period | Milestone / Focus | Key Deliverables & Target Criteria |
|---|---|---|
| **29 Dec 2026 – 13 Jan 2027** | **Pre-Submission Benchmarking & Deliverables** | Run `run_obstacle_benchmark.py` on physical `arm64-v8a` Android phone(s); capture custom HKUST campus dataset (stairs, escalators, curbs, glass/closed doors, signs, menus, HKD banknotes, medicine labels) & run `run_model_benchmark.py`; field-check Group A/B/C & 5 UX upgrades; submit **Progress Report** (Canvas + FYPMS) and **Mid-Term Poster** (FYPMS) by **13 Jan 2027, 23:59**. |
| **25 – 27 Jan 2027** | **Mid-Term Progress Day** | Poster stand setup (**25 Jan**); print & mount poster before 13:00 (**27 Jan**, up to HKD 200 reimbursed); register at 13:45 and deliver ~5-minute pitch (14:00–17:30, LTK). |
| **Feb 2027** | **Phase C Hardware Bring-Up & SDK Docs Polish** | Deploy and debug on physical **Rokid / RayNeo / INMO** smart glasses (BLE/Wi-Fi pairing, camera streaming vs `photo-fallback`, audio clarity, temple gestures); finalize Objective 4 SDK documentation review (`docs/vision-assist-sdk-api.md`, `TEAM_GUIDE.md`, setup guides). |
| **Mar 2027** | **Structured User Evaluation & Field Tuning** | Conduct blindfolded volunteer and/or NGO partner sessions measuring end-to-end latency CDF, obstacle/OCR accuracy on campus scenarios, drop-off/TTC calibration, and usability survey scores; address top UX findings. |
| **Apr 2027** | **Optimization, Stabilization & Demo Video** | Tune model thresholds/delegates (GPU/NNAPI evaluation on `arm64-v8a`), resolve remaining edge-case bugs, record end-to-end demo video on phone + physical glasses, and freeze SDK APIs. |
| **May 2027** | **Final FYP Report, Defense & Handover** | Submit final thesis report, deliver final oral defense/poster demonstration, archive benchmark artifacts (no secrets or personal photos), and push clean repository handover. |

---

## 9. Individual Member Contributions

Mapped directly to the MZ02 FYP proposal ownership (30 September 2026):

| Team Member (ID) | Primary Proposal Tasks | Key Technical Contributions (Mid-Term Snapshot) |
|---|---|---|
| **CHAU Sai Fung** (`21065388`) | Tasks **1.1** (Activation, Input & Pre-Processing) & **2.2** (Assistive Functions) | Built CameraX `ImageAnalysis` streaming, tap/long-press gestures, `AndroidSpeechRecognizer`, `WakeWordMatcher` + `AndroidWakeWordListener` (13 EN/Cantonese phrases), `HandPointerMath` + MediaPipe detector, `CaptureQuality` + `RetryPolicy`, and all **16 Blind Helper commands** including Find-Object Radar, Crosswalk, Banknote/Price Tag, Expiry/Medicine, Identify Item/Color, Repeat Last, Multi-Turn Follow-Up Q&A, Voice Help, Quiet/Haptic-Only Obstacle Mode, Audio Document Framing, Volume/headset shortcuts, stillness power-saver, and auto-offline fallback. |
| **CHEUNG Chin Ho** (`21065338`) | Tasks **1.3** (Post-Processing & Multimodal Outputs) & **2.1** (App Skeleton & Settings) | Engineered `AndroidMultilingualTts` (EN/HK Cantonese with barge-in mutex safety), `SpatialAudioPcm` + `AndroidSpatialAudioPlayer` (stereo beacons + interaction earcons), `AndroidImageProcessor` (5 low-vision filters, 2-step progressive upscale, center-crop color ID), `SpatialMath`, `AndroidHaptics`, `stopAudio()` / `triggerHaptic()` contracts, `samples/blind-helper/` module architecture, unified `SettingsManager` + `SettingsActivity` (incl. Auto-Connect, Quiet Mode & Doc Framing switches), live `SYSTEM STATUS` badges, amber safety banners, and TalkBack accessibility pass. |
| **FONG Ka Po** (`21057628`) | Tasks **1.2** (AI Models & Perception Pipeline) & **2.3** (Integration Testing & Debugging) | Developed `VisionAiClient` (zero-VPN HKUST GenAI + multi-turn history support), `AndroidOcrEngine` (Smart Hybrid OCR + `detectTextBoxes`), `AndroidDetectionEngine` (`OV70`, `Lite0/Lite2`, `YOLOv8n`, ML Kit, Hybrid), `AndroidDepthEstimator` + `DepthAnalyzer` (drop-off heuristic), `ApproachTracker` (TTC), `AndroidObjectLocator`, `ObjectFinderMath`, `IntentParser` (incl. 5 new UX intents); led the 60-call Vision AI benchmark, 12-run obstacle benchmark, CLI `buildConfigField` regression fix, and resolved the OV70 tensor-layout bug, ART 65K `invokeSuspend` limit, and XNNPACK stop-time `SIGSEGV`. |

*(Shared across all three members: Objectives **3.1–3.3** evaluation & field testing, Objectives **4.1–4.3** SDK/app documentation, Mid-Term Report, Poster, and Pitch.)*

---

## 10. References

1. **YOLOE & YOLOv8:** A. Wang *et al.*, "YOLOE: Real-Time Seeing Anything," *arXiv:2503.07465*, 2025; G. Jocher, A. Chaurasia, and J. Qiu, "Ultralytics YOLOv8," Ultralytics, 2023.
2. **EfficientDet:** M. Tan, R. Pang, and Q. V. Le, "EfficientDet: Scalable and Efficient Object Detection," in *Proc. IEEE/CVF Conf. Computer Vision and Pattern Recognition (CVPR)*, 2020, pp. 10781–10790 (bundled via TensorFlow Lite INT8 Task Library models).
3. **MiDaS Monocular Depth:** R. Ranftl, K. Lasinger, D. Hafner, K. Schindler, and V. Koltun, "Towards Robust Monocular Depth Estimation: Mixing Datasets for Zero-Shot Cross-Dataset Transfer," *IEEE Trans. Pattern Analysis and Machine Intelligence (TPAMI)*, vol. 44, no. 3, pp. 1623–1637, 2022.
4. **MediaPipe Hands / Hand Landmarker:** F. Zhang *et al.*, "MediaPipe Hands: On-Device Real-Time Hand Tracking," in *CVPR Workshop on Computer Vision for Augmented and Virtual Reality*, 2020 (Google AI Edge MediaPipe Tasks Vision).
5. **Google ML Kit:** Google Developers, "ML Kit for Android: Text Recognition v2 (Chinese & Latin Scripts) and Object Detection and Tracking," https://developers.google.com/ml-kit.
6. **AndroidX CameraX:** Android Developers, "CameraX Architecture and `ImageAnalysis` Use Case," https://developer.android.com/media/camera/camerax.
7. **HKUST GenAI API:** HKUST Information Technology Services Center (ITSC), "HKUST Generative AI Platform — OpenAI-Compatible API Documentation" (`hkust.azure-api.net`, accessible in Hong Kong without VPN).

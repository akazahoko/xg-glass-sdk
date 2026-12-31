# Blind Helper — Quick Guide for Teammates

> **Last updated:** 2026-12-28 (synced to `HEAD = 2e96dd7`)  
> **Repo:** `https://github.com/akazahoko/xg-glass-sdk` → folder **`samples/blind-helper/`**  
> **Deadlines:** **13 Jan 2027 (23:59)** Progress Report & Mid-Term Poster | **27 Jan 2027** Progress Day (register 1:45 PM, LTK)

> **Safety notice:** Blind Helper is an assistive aid only — it does **not** replace a white cane, guide dog, or personal awareness.

---

## 1. What is Blind Helper?

An assistive smart-glasses reference app built on **`xg-glass-sdk`** for blind and low-vision users. It combines fast **on-device vision models** (EfficientDet-Lite0/Lite2, 70-class open-vocab `YOLOE-26n`, YOLOv8n, MiDaS-small depth, MediaPipe hand landmarks, ML Kit OCR) with **Vision AI** (HKUST GenAI API) and speaks concise answers in **English (`en`)** or **Hong Kong Cantonese (`yue`)**.

---

## 2. All 14 Commands (Grouped)

### Core Scene, Reading & Zoom
| Command | ID | What it does |
|---|---|---|
| **Speak Welcome (Test TTS)** | `speak_welcome` | Quick EN / Cantonese TTS audio check. |
| **Describe Scene** | `describe_scene` | Concise spoken summary (respects verbosity setting; offline fallback if cloud fails). |
| **Read Text** | `read_text` | Smart Hybrid OCR: fast offline ML Kit (`zh+en`) for short signs; routes dense text (`> 150 chars`) or suspicious price typos to Vision AI (`detail = "high"`). |
| **Enlarge View (2.2x)** | `enlarge_view` | Voice-targeted (`AndroidObjectLocator`) or finger-pointing (MediaPipe `HandLandmarker` + VLM fallback) zoom with 5 low-vision filters (`Sharpen`, `Normal`, `High Contrast`, `Invert`, `Yellow on Black`). |

### Navigation & Safety
| Command | ID | What it does |
|---|---|---|
| **Start Obstacle Mode** | `obstacle_start` | Real-time 5-sector obstacle alerts (`left / front left / front / front right / right`), fused distance, async MiDaS depth + drop-off detection, TTC approaching-speed warnings, stereo `"bib-bib"` side beacons, haptics, stillness power-saver, and auto-offline fallback. |
| **Stop Obstacle Mode** | `obstacle_stop` | Stops live obstacle detection and logs FPS / latency summary. |
| **Find Object (Radar)** | `find_object` | Voice-prompted target search using 70-class OV YOLO + stereo `"bib-bib"` panning cues, coaching prompts, `READY` lock-on chime, and one-shot Vision AI fallback after `6 s` unseen. |

### Hong Kong & Daily-Life Modes
| Command | ID | What it does |
|---|---|---|
| **Traffic Light / Crosswalk** | `check_crosswalk` | Checks HK pedestrian signal (red/green/flashing green man), zebra crossing, and oncoming traffic with a mandatory safety reminder on every path. |
| **Banknote / Price Tag** | `check_currency` | Identifies HKD banknotes (`$10–$1,000`), Octopus reader screens, and price tags (never guesses unreadable digits; offline OCR fallback). |
| **Expiry / Medicine Label** | `check_expiry` | Reads `EXP` / `Best Before` / `Use By` / `此日期前最佳` / `此日期或之前食用` and dosage labels (never guesses unreadable text; offline OCR fallback). |

### Voice, Hands-Free & Playback Controls
| Command | ID | What it does |
|---|---|---|
| **Ask Question (Voice)** | `ask_voice` | Single-utterance EN / Cantonese voice query or command router (supports pointing, find, crosswalk, currency, expiry, retry, sensitivity, and open Q&A). |
| **Retry / Retake** | `retry_last` | Re-runs the last capture/AI action (`Describe`, `Read Text`, `Enlarge`, `Find`, `Crosswalk`, `Currency`, `Expiry`, or `Ask Q&A`). |
| **Toggle Wake Word** | `toggle_wake_word` | Turns hands-free wake-word listening (`"Hey Glass"` / `"你好眼鏡"`) on or off and persists the setting. |
| **Stop Speaking** | `stop_audio` | Immediately interrupts active TTS and stops Find-Object Radar. |

### Hands-Free Controls (Phone / Glasses)
- **Glasses gestures:** Single tap = interrupt speech (or Describe Scene); Double tap = Read Text; Long press = toggle Obstacle Mode.
- **Volume / headset shortcuts** *(when enabled in Settings)*: Volume Up / Headset Hook / Play-Pause = interrupt or Voice Ask; Volume Down = interrupt or Describe Scene (long press toggles Obstacle Mode).
- **Audio feedback:** Centered stereo earcons (`READY`, `CAPTURE`, `THINKING`, `LISTENING`, `ERROR`), configurable speech rate (`0.8×–2.0×`), and TalkBack headings/live regions.

---

## 3. Setup & Running Locally (JDK 21 Required)

> **Important:** Android Studio ships JDK 25, which **breaks AGP/Gradle**. Always set `JAVA_HOME` to the managed **JDK 21** in PowerShell 5.1 (use `;`, never `&&` / `||`).

1. **Pull `main`** from GitHub Desktop (or `git clone https://github.com/akazahoko/xg-glass-sdk.git`).
2. **Set JDK 21 in PowerShell:**
   ```powershell
   $env:JAVA_HOME = "$env:USERPROFILE\.xg-glass\jdk\jdk-21.0.13.1+2"
   ```
3. **Run unit tests & compile all SDK modules (repo root):**
   ```powershell
   .\gradlew.bat :core:testAndroidHostTest :core-android:testDebugUnitTest :device-simulator:compileDebugKotlin :device-rokid:compileDebugKotlin :device-rayneo-runtime:compileDebugKotlin :device-inmo-runtime:compileDebugKotlin
   ```
4. **Build the Blind Helper app:**
   ```powershell
   Push-Location samples\blind-helper
   .\gradlew.bat :xgglass_app_logic:compileDebugKotlin :app:assembleDebug
   Pop-Location
   ```
5. **Run on Emulator or Phone:**
   - Start your emulator from Android Studio Device Manager (e.g. `Medium_Phone_API_37.0`), then install:
     ```powershell
     adb install -r samples\blind-helper\app\build\outputs\apk\debug\app-x86_64-debug.apk
     ```
   - Or use the CLI (`pip install -e tools/`): `xg-glass run --sim` (add `--local_video C:\path\to\clip.mp4` for walking video tests).
   - On the main page in Simulator mode, use **Pick Test Photo** to test menus, signs, banknotes, and labels.
6. **Git workflow:** Commit locally on `main` and click **`Push origin`** in **GitHub Desktop**.

---

## 4. Settings Page & HKUST GenAI Setup (No VPN Needed)

Open the **Settings** page from the top bar of **Blind Helper** *(the old inline `▶ AI Settings` expander was replaced by `SettingsActivity`, backed by the single `SettingsManager`)*:

1. **Get your free HKUST GenAI key (NO VPN needed in HK):**
   - Go to **`https://hkust.developer.azure-api.net`**, sign in with your HKUST account, subscribe to **HKUST GenAI**, and copy your **Primary key**.
   - *Do not use Google AI Studio Gemini API (region-blocked in HK), and **never** commit or paste your API key into chat/git.*
2. **Recommended Settings:**
   - **API Base URL:** `https://hkust.azure-api.net/hkust-genai/v1/`
   - **AI Model:** `gemini-2.5-flash-lite` *(best default: `1537 ms` avg, natural HK Cantonese, zero price hallucinations; `gemini-3.8-flash` for densest OCR; `Custom` box supports any model ID)*
   - **Language:** `en (English)` or `yue (Cantonese)` *(single unified setting for both prompts and TTS)*
   - **OCR Model:** `hybrid` *(default)*, `mlkit-zh`, `mlkit-en`, or `vision-ai`
   - **Detection Model (Speed / Accuracy):** `lite0` (Fast), `lite2` (Balanced, default), `ov70` (High Accuracy indoor 70-class), `yolo11n` (Fast COCO), `ssd_mobilenet_v2` (Ultra-light), `yolo` (YOLOv8n), `mlkit`, or `ai` (cloud only). Performance Mode is merged into this selection.
   - **Hybrid Cloud AI Assist:** independent on/off switch (default on) that runs cloud Vision AI in parallel with any selected local model when an API key is configured.
   - **Obstacle Sensitivity / Range:** `0.5×–2.0×` slider (default `1.0×`; also adjustable by voice)
   - **Enlarge View Filter:** `Sharpen (Enhanced Upscale)` *(default)*, `Normal`, `High Contrast`, `Invert Colors`, `Yellow on Black (Low Vision)`
   - **Hands-Free Wake Word:** toggle (`off` by default)
   - **Accessibility & Audio:** Speech speed (`0.8×–2.0×`), Response verbosity (`brief` / `normal` / `detailed`), Earcons (`on`), Volume/headset shortcuts (`on`)
   - **Safety & Power:** Auto-offline fallback (`on`), Stillness power-saver (`on`)
3. Tap **Save Settings** — the main page **SYSTEM STATUS** badges (`Object Detection`, `OCR`, `AI Model`) update automatically.

---

## 5. Accurate File Map

### App (`samples/blind-helper/`)
| File | Role |
|---|---|
| [`BlindHelperEntry.kt`](xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/BlindHelperEntry.kt) | All 14 commands, obstacle & Find-Object Radar loops, prompts, priority TTS, wake word hooks |
| [`TestPhotoStore.kt`](xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/TestPhotoStore.kt) | Local test photo storage for simulator testing |
| [`MainActivity.kt`](app/src/main/java/com/example/xgglassapp/MainActivity.kt) | Host UI, preview + green detection boxes, Volume shortcuts, TalkBack, lifecycle wiring |
| [`SettingsActivity.kt`](app/src/main/java/com/example/xgglassapp/SettingsActivity.kt) | Full Settings screen (AI, OCR, Detection, Perf, Low-Vision, Wake Word, Accessibility, Safety & Power) |
| [`SettingsManager.kt`](app/src/main/java/com/example/xgglassapp/SettingsManager.kt) | Single SharedPreferences source of truth (`blind_helper_settings`) |
| [`Indicator.kt`](app/src/main/java/com/example/xgglassapp/Indicator.kt) | Shared detection-backend badge helper |
| [`ApiHealthWorker.kt`](app/src/main/java/com/example/xgglassapp/ApiHealthWorker.kt) | Background API health check worker |

### Shared Vision-Assist SDK (`kotlin/core` & `kotlin/core-android`)
*(See full signatures in [`docs/vision-assist-sdk-api.md`](../../docs/vision-assist-sdk-api.md); old app-level `AiClient.kt`, `MultilingualTts.kt`, `VoiceRecognizer.kt`, and `OnDeviceObstacleDetector.kt` have been removed.)*
- **AI / OCR / Detection / Depth:** `VisionAiClient`, `AndroidOcrEngine`, `AndroidDetectionEngine`, `AndroidYoloDetector`, `AndroidLiteObjectDetector`, `AndroidDepthEstimator`, `AndroidObjectDetector`, `DepthAnalyzer`
- **Spatial Audio, Safety & Power:** `AndroidSpatialAudioPlayer`, `SpatialAudioPcm` (`EarconType`), `SpatialMath`, `ApproachTracker`, `AndroidMotionMonitor`, `StillnessDetector`, `AndroidHaptics`
- **Targeting, Pointing & Input:** `AndroidObjectLocator`, `ObjectLocatorParser`, `ObjectFinderMath`, `AndroidHandPointerDetector`, `HandPointerMath`, `AndroidWakeWordListener`, `WakeWordMatcher`, `AndroidSpeechRecognizer`, `AndroidMultilingualTts`, `IntentParser`, `RetryPolicy`
- **Image Filters & Quality:** `AndroidImageProcessor`, `LowVisionFilter`, `ImageFilterMath`, `CaptureQuality`
- **Device Adapter:** [`SimulatorGlassesClient.kt`](../../devices/device-simulator/src/main/java/com/xgglass/device/sim/SimulatorGlassesClient.kt) (CameraX `ImageAnalysis` + wired OCR/Detection/Depth/Haptics/TTS)

### Benchmarks & Docs
| File | Role |
|---|---|
| [`blind-helper-progress.md`](../../docs/blind-helper-progress.md) | Status, benchmarks, proposal tracker & remaining checklist (moved to `docs/`) |
| [`docs/vision-assist-sdk-api.md`](../../docs/vision-assist-sdk-api.md) | SDK API reference for all shared vision-assist modules |
| [`devices/device-simulator/docs/ocr.md`](../../devices/device-simulator/docs/ocr.md) | `AndroidOcrEngine` usage & options across all 4 device adapters |
| [`benchmarks/results/benchmark_summary.md`](benchmarks/results/benchmark_summary.md) | 6-model Vision AI benchmark results (`60/60` calls) |

---

## 6. Pre-13-Jan Team Checklist

- [ ] **Real-phone & emulator obstacle benchmarks:** Record FPS, avg latency, and false positives across `Fast (Lite0 INT8 + Depth)`, `Balanced (Lite2 INT8 + Depth)`, `High Accuracy (70-Class OV + Depth)`, and `ML Kit`.
- [ ] **Custom HKUST campus dataset:** Collect 20–30 s `.mp4` clips & photos (stairs, escalators, curbs, blocked walkways, closed/glass doors, campus signs, menus, HKD banknotes, medicine labels) and run `benchmarks/run_model_benchmark.py`.
- [ ] **Real-phone smoke tests for new modes:** Verify wake word, Volume shortcuts, earcons, TTC alerts, drop-off warnings, stillness power-saver, Find-Object Radar, Crosswalk, Banknote/Octopus, and Expiry outdoors & indoors.
- [ ] **Draft & submit Progress Report + Mid-Term Poster:** Finish draft by ~11 Jan, submit by **13 Jan 2027, 23:59** (Canvas + FYPMS).
- [ ] **Prepare Progress Day pitch (27 Jan 2027, LTK):** Print/mount poster before 1:00 PM (up to HKD 200 reimbursed), register at 1:45 PM, ~5-min pitch.
- [ ] **Feb 2027+:** Physical glasses deployment (**Rokid / RayNeo / INMO**), volunteer/NGO usability evaluation, final report & demo video.

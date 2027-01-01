# xg.glass: Unified Smart Glasses Development SDK — Mid-Term Progress Report

> **HKUST Department of Electronic and Computer Engineering · Final Year Project (2026–2027)**  
> *(Markdown mirror of [`PROGRESS_REPORT_DRAFT.docx`](PROGRESS_REPORT_DRAFT.docx), formatted to the official HKUST ECE 2026–2027 Progress Report Guidelines: Calibri 11 pt / 14 pt bold, 1.15 spacing, margins 2.54 / 1.27 / 1.27 / 1.27 cm, Roman TOC / Arabic body / Landscape Gantt chart.)*

| Field | Details |
|---|---|
| **Project ID No.** | **MZ02** |
| **Supervisor** | Professor MENG Zili (`zilim@ust.hk`) |
| **Authors** | CHAU Sai Fung (`SID: 21065388`) · CHEUNG Chin Ho (`SID: 21065338`) · FONG Ka Po (`SID: 21057628`) |
| **Date of report** | **01/01/2027** |
| **Submission Deadlines** | Progress Report (Canvas + FYPMS) & A0 Poster (FYPMS): **13 Jan 2027, 23:59** · Showcase (LTK): **27 Jan 2027** |
| **Repository Snapshot** | `main` @ **`305f184`** (`https://github.com/akazahoko/xg-glass-sdk`) |

### Main objective
This project aims to expand the xg.glasses SDK with vision-assist and multimodal interactive libraries. Which features image enlargement, text recognition, and obstacle detection; To build a sample application with the libraries with complete input to output logic flow; And, to produce a brief documentation guide for references and contributions. The goal of this project is to provide developers with a simple toolkit for smart glasses and speed up the development cycle, while to deliver a visual-aid accessibility tool for visually impaired users.

### Objective statements
- **Objective 1:** “To expand the SDK with vision-assist and multimodal interaction libraries.”
- **Objective 2:** “To build and debug a sample application with the implemented libraries.”
- **Objective 3:** “To test and adjust the AI model's accuracy and user experience.”
- **Objective 4:** “To produce a documentation guide of the SDK.”

> **Safety Notice:** *Blind Helper is an assistive software prototype intended to supplement situational awareness. It does not replace a white cane, guide dog, or personal judgment when navigating.*

---

## TABLE OF CONTENTS

- **SECTION 1 — INTRODUCTION** (`1.1`, `1.2`, `1.2.1`, `1.3`)
- **SECTION 2 — METHODOLOGY — PROGRESS** (`2.1`, `2.1.1`–`2.1.4`, `2.2`, `2.2.1`–`2.2.4`)
- **SECTION 3 — UPDATED PROJECT PLAN** (`3.1` Landscape Gantt Chart, `3.2` Budget)
- **REFERENCES** (`[1]`–`[15]` IEEE sequential)
- **APPENDICES** (`Appendix A` Meeting Minutes 1–6, `Appendix B` Group Members' Contributions, `Appendix C` Deviations from the Proposal)

---

## SECTION 1 — INTRODUCTION

### 1.1 Background and Engineering Problem

Visually impaired individuals face persistent challenges performing everyday navigation, reading, and object-identification tasks due to limited sight. Traditional accessibility tools and infrastructures—white canes, guide dogs, Braille signage, and tactile paving—provide essential independence, yet each carries practical limitations: white canes primarily sense ground-level obstacles within arm's reach, Braille depends on pre-installed infrastructure, and guide dogs require years of intensive training.

Artificial intelligence (AI) vision paired with wearable smart glasses offers a hands-free complement, yet two engineering bottlenecks limit adoption: (1) vendor SDK fragmentation across Rokid, RayNeo, and INMO forces developers to maintain duplicated codebases, and (2) cloud-only AI pipelines suffer 1.1–1.5 s latency, fail in underground MTR stations/basements, risk hallucinating critical text/prices, and rely on global APIs that are region-blocked in Hong Kong without VPNs.

Project **MZ02** bridges both gaps by expanding the **`xg.glass`** universal SDK with reusable, offline-first vision-assist and multimodal libraries (KMP + Android), validated end-to-end by **Blind Helper**—a bilingual (English and Hong Kong Cantonese) assistive reference app.

### 1.2 Objectives

*(Identical to Main objective above.)*

#### 1.2.1 Objective Statements

- **Objective 1:** “To expand the SDK with vision-assist and multimodal interaction libraries.” — *Target:* reusable camera, detection, depth, OCR, spatial math, obstacle policy, fork detection, speech/TTS, stereo audio, haptics, and image-enhancement APIs wired to ≥ 4 device adapters with ≥ 95% unit-test pass rate.
- **Objective 2:** “To build and debug a sample application with the implemented libraries.” — *Target:* thin reference app (`Blind Helper`) exposing ≥ 12 commands (expanded to **16 bilingual commands**) with 0 crash/`SIGSEGV` failures and full unit/CLI test passes.
- **Objective 3:** “To test and adjust the AI model's accuracy and user experience.” — *Target:* benchmark ≥ 5 Vision AI models (≥ 50 calls) on zero-VPN HKUST endpoint and ≥ 3 offline obstacle detectors across 3 walking videos; verify 0 hallucinated menu prices for default VLM and non-zero hazard alerts across all offline tiers.
- **Objective 4:** “To produce a documentation guide of the SDK.” — *Target:* API reference, sample-app guide, bilingual onboarding guide, and mid-term report/poster enabling external developers to build and run an `xg.glass` app cleanly.

### 1.3 Literature Review of Existing Solutions

Literature spans traditional mobility/reading limits (Shin et al. [1], Beudaert [2], Hactl [3]), wearable smart glasses paired with white canes (Gogate et al. [4]), monocular AI obstacle detection with MiDaS (Krupáš et al. [5]), edge-vs-cloud OCR latency (Zhang [6]), egocentric hand tracking (Cho et al. [7]), and modern mobile perception/runtimes (YOLOE/YOLOv8 [8], EfficientDet [9], MiDaS [10], MediaPipe Hands [11], Google ML Kit [12], AndroidX CameraX [13], HKUST GenAI Platform [14], Arm LiteRT YOLO11n & MediaPipe SSD-MobileNetV2 [15]).

| System | Hardware Portability | Offline Obstacle + Depth | HK Cantonese Support | Zero-VPN in HK | Open SDK |
|---|---|---|---|---|---|
| **`xg.glass + Blind Helper` (Ours)** | **4 adapters** (Simulator, Rokid, RayNeo, INMO) | **Yes** (7 local models + calibrated MiDaS + TTC + drop-off + fork) | **Yes** (`yue-Hant-HK` STT, `yue-HK` TTS, EN/ZH UI) | **Yes** (HKUST GenAI) | **Yes** (KMP + Android) |
| Be My Eyes / Be My AI | Phone + select partner frame | No (cloud volunteer / VLM only) | Partial | Partial | No (closed app) |
| Microsoft Seeing AI | Smartphone only | No continuous depth/TTC mode | Partial (limited HK) | Varies | No (closed app) |
| Envision Glasses | Proprietary headset | No (cloud OCR/scene) | Partial (cloud TTS) | Varies | No (closed OS) |
| OrCam MyEye | Proprietary clip-on camera | No (reading/ID focused) | Limited fixed packs | Yes (offline) | No (closed firmware) |

---

## SECTION 2 — METHODOLOGY — PROGRESS

### 2.1 Overview

#### 2.1.1 System Description

The `xg.glass` ecosystem adopts a layered, hardware-agnostic architecture separating pure-Kotlin algorithms (`kotlin/core`) from Android runtimes (`kotlin/core-android`), device adapters (`devices/*`), and a thin reference app (`samples/blind-helper`). Following the 1 January 2027 cleanup, shared language, narration, model-selection, frame-decoding, and overlay helpers live directly in the SDK rather than the sample app.

Key architectural enhancements through **`305f184` (1 January 2027):**

- **7 selectable local detectors + independent hybrid toggle:** Safety-critical obstacle avoidance runs fully on-device across `OV70`, `YOLO11n INT8`, `MediaPipe SSD-MobileNetV2 FP16`, `EfficientDet-Lite0/Lite2 INT8`, `YOLOv8n FP16`, or `ML Kit`. Old Performance Mode is merged into model selection, while **Hybrid Cloud AI Assist** runs in parallel via an independent toggle (`blind_helper_hybrid_cloud`).
- **Floor-calibrated depth, `ObstaclePolicy` & `ForkDetector`:** MiDaS-small monocular depth outputs a calibrated `32×32` metric grid (`DepthCalibrator`) paired with IoU label voting/smoothing (`ObstacleTracker`), hazard-only filtering (`ObstaclePolicy`), guaranteed `#00E676` green alert boxes, and local + cloud fork/split-road detection (`ForkDetector`).
- **Per-stage profiling & smooth camera pipeline:** `StageTimings` records decode, preprocess, inference, and postprocess latencies; `AndroidFrameDecodeCache` shares upright decoded frames across detector and depth; and CameraX binding reuse eliminates 1–2 s unbind/rebind freezes.
- **AI-first interactive tasks & bilingual camera UI:** `Read Text` (Smart Hybrid OCR), `Find Object` (Radar), and `Enlarge View` route AI-first when online via zero-VPN HKUST GenAI with automatic offline fallback. Blind Helper now launches into a full-screen Material 3 `CameraAssistActivity` with landscape layouts, hardware zoom, voice gender, and instant `EN ↔ 繁體中文 (香港)` switching.

#### 2.1.2 System Block Diagram
![Figure 1. Unified xg.glass 3-layer SDK and Blind Helper architecture (HEAD = 305f184)](figures/fig1_sdk_architecture.png)

#### 2.1.3 Components List
- **Input:** `AndroidSpeechRecognizer` (`en-US`/`yue-Hant-HK`), `AndroidWakeWordListener` (13 phrases, `IDLE_PASSIVE` energy gate), CameraX `ImageAnalysis` (`640×480 @ 15 FPS` aligned, reused binding, front-camera mirror), `AndroidFrameDecodeCache` (4 s, 2-entry ref-counted lease), `AndroidMotionMonitor` + `StillnessDetector` (gated by `MotionSensorLocation`).
- **On-device uncompressed assets (`assets/models/`):**
  - `blind_nav_ov.tflite` (`10.52 MB`, 70-class `YOLOE-26n @ 320 px`)
  - `yolo11n_int8.tflite` (`4.38 MB`, Arm LiteRT INT8, `640 px` NCHW COCO [15])
  - `ssd_mobilenet_v2_float16.tflite` (`5.92 MB`) + `ssd_mobilenet_v2_anchors.bin` (`196 KB`, `256 px` raw-SSD [15])
  - `efficientdet_lite2_int8.tflite` (`7.21 MB`, `448 px`) & `efficientdet_lite0_int8.tflite` (`4.35 MB`, `320 px`)
  - `yolov8n_float16.tflite` (`6.13 MB`, `640 px`)
  - `midas_small_256_fp16.tflite` (`31.95 MB`, `256 px` depth + `32×32` metric grid)
  - `hand_landmarker.task` (`7.46 MB`, MediaPipe 21-point with `x86_64` fallback)
- **Cloud & Runtime:** `VisionAiClient` → HKUST GenAI (`hkust.azure-api.net`, `api-key` auth, default `gemini-2.5-flash-lite`); ML Kit Chinese/Latin `16.0.1` + Object Detection `17.0.2`.
- **Safety, Policy & Output:** `SpatialMath`, `DepthCalibrator`, `ObstacleTracker`, `ObstaclePolicy`, `ApproachTracker`, `ForkDetector`, `DetectionModelSelector`, `AssistLanguage`, `ObstacleNarration`, `AndroidMultilingualTts` (voice gender, `onStop()` barge-in), `AndroidSpatialAudioPlayer` (stereo beacons, fork cues, 5 earcons), `AndroidImageProcessor` (5 `LowVisionFilter`s + `2.2×` upscale), `AndroidDetectionOverlay`, `AndroidHaptics`, `UiStrings.kt`.

#### 2.1.4 ECE Knowledge
- **`ELEC 3120 Computer Communication Networks`:** Multi-tier bottlenecks, serialization/latency budgets, JPEG compression, compact JSON VLM payloads, unified `GlassesClient` abstraction.
- **`ELEC 3300 Introduction to Embedded Systems`:** Memory-mapped TFLite, XNNPACK 2–4 thread scheduling, reusable bitmap/buffer pools, `AndroidFrameDecodeCache`, `Channel.CONFLATED`, mutex/ref-counted lifecycle safety.
- **`ELEC 2100 Signals and Systems`:** Low-pass gravity filtering (`StillnessDetector`), `IDLE_PASSIVE` audio energy gate, 2D unsharp masking (`ImageFilterMath`), 4-neighbor gradient blur scoring (`CaptureQuality`), constant-power stereo panning with 6 ms fades (`SpatialAudioPcm`).
- **`ELEC 2600 Probability and Random Processes in Engineering`:** Flatness `cv < 0.16` depth test, floor-plane least-squares calibration (`R² >= 0.6`), multi-frame alert stabilization, confidence/category thresholding in `ObstaclePolicy`, repeated-trial benchmark evaluation.

---

### 2.2 Objective Statement Execution — Progress

This section reports all engineering work completed as of repository snapshot **`main @ 305f184` (1 January 2027)**, organized in concise bullet points for quick review.

#### 2.2.1 Objective 1 — SDK Expansion (`CHAU` T1, `FONG` T2, `CHEUNG` T3)

**Task 1 — Activation, input, and pre-processing (`CHAU Sai Fung`)**
- **Live CameraX streaming & binding reuse:** `ImageAnalysis` [13] configured at `640×480 @ 15 FPS` in RAM (`STRATEGY_KEEP_ONLY_LATEST`, zero disk writes, front-camera mirroring) with `ImageCapture` fallback for local MP4 playback; reusing the existing binding eliminates 1–2 s unbind/rebind freezes.
- **Shared frame decode cache:** `AndroidFrameDecodeCache` (4 s TTL, 2-entry ref-counted lease, `640 px` upright) lets detectors, MiDaS depth, and ML Kit reuse a single JPEG decode and EXIF rotation.
- **Hands-free wake-word gate:** `WakeWordMatcher` (7 EN + 6 Cantonese phrases) paired with `AndroidWakeWordListener` (`IDLE_PASSIVE` energy gate, 12 s timeout, backoff to 3 s, `pauseForStt()`/`resumeAfterStt()` mutex exclusion).
- **Quality, pointing & motion sensing:** `assessCaptureQuality()` with single auto-retry, MediaPipe 21-point `HandLandmarker` [11] (`x86_64` `LinkageError` fallback), and `AndroidMotionMonitor` gated by `DeviceCapabilities.motionSensorLocation` (`HOST_DEVICE` vs `NONE`).

**Task 2 — AI models and perception pipeline (`FONG Ka Po`)**
- **Zero-VPN Cloud VLM client:** `VisionAiClient` targets HKUST GenAI [14] (auto `api-key` vs `Bearer` auth) with resizing, latency telemetry, and multi-turn `ConversationContext` (3 turns, 60 s TTL).
- **7 selectable on-device detectors:** `AndroidDetectionEngine` supports `OV70`, `YOLO11n INT8` [15], `MediaPipe SSD-MobileNetV2 FP16` (raw 2-output anchor/NMS decode in `SsdPostProcessor.decodeRawSsd` [15]), `EfficientDet-Lite0/Lite2 INT8`, `YOLOv8n FP16`, and `ML Kit`.
- **Per-stage profiling & buffer reuse:** `StageTimings` (decode/preprocess/inference/postprocess) across YOLO, Lite/SSD, ML Kit, and MiDaS depth, plus `DetectionResult.frameWidth/frameHeight` and reusable output arrays/tensors.
- **Calibrated depth, tracking & forks:** Floor-plane `DepthCalibrator` (`32×32` metric grid), `ObstacleTracker` (IoU `>= 0.3` voting + EMA smoothing), `ForkDetector` (local `>= 2` depth frames + cloud JSON `fork`/`branches`/`fork_conf >= 0.6`), and `DetectionModelSelector`.
- **Tensor & class fixes:** Shape-based routing in `YoloPostProcessor.selectDetectionTensor()` (fixed `OV70 [1, 106, 2100]` 0-detection bug), official 4-output INT8 Lite0/Lite2 graphs, `196 KB` SSD anchors, and `1.25×` door vs `0.60×` refrigerator weighting.

**Task 3 — Post-processing and multimodal outputs (`CHEUNG Chin Ho`)**
- **Spatial math & `ObstaclePolicy`:** 5 plain sectors (`left / front left / front / front right / right`), meter-based levels with ground/depth/pinhole fusion, and hazard/blocking filtering (`"Obstacle"` / `"障礙物"` when uncertain).
- **Shared SDK helpers:** Extracted `AssistLanguage` (replacing `LanguageHelper`), `ObstacleNarration`, `AndroidImageProcessor.decodeSampledBitmap`, and `AndroidDetectionOverlay` into the SDK.
- **Bilingual TTS & spatial audio:** `AndroidMultilingualTts` (`en-US` / `yue-HK`, voice gender, `0.8×–2.0×` speed, instant `onStop()` barge-in) and `AndroidSpatialAudioPlayer` (stereo `"bib-bib"` & fork beacons, 5 earcons).
- **Low-vision filters & haptics:** `2.2×` progressive upscaling, 5 low-vision filters, and `AndroidHaptics` (`SHORT_TAP`, `WARNING`, `URGENT_DOUBLE`).

**Verification (JDK 21):**
- **Latest post-refactor run (2027-01-01):** `:core:testAndroidHostTest` **104 passed** (up from 83) · `:core-android:testDebugUnitTest` **22 passed** (up from 19) · `:device-simulator` compile + unit tests passed.
- **Full adapter matrix note:** `:app-contract` (4), `:device-rokid` (21), `:device-rayneo-runtime` (10), `:device-inmo-runtime` (20), `:device-even` (34), and `:device-omi` (26) passed prior to the 1 Jan SDK helper extraction; re-run full matrix before release.

#### 2.2.2 Objective 2 — Sample App Building & Debugging (`CHEUNG` T1, `CHAU` T2, `FONG` T3)

**Task 1 — Application skeleton and settings UI (`CHEUNG Chin Ho`)**
- **Full-screen camera launcher & Material 3 rework:** Added `CameraAssistActivity`, reworked `SettingsActivity` and Debug `MainActivity` with Material 3 themes (light/dark/system), `layout-land` landscape layouts, hardware zoom, and single-layer `fitCenter` preview.
- **Unified `SettingsManager` & merged model selector:** Single `blind_helper_settings` store (no hardcoded keys); merged legacy Performance Mode into **Detection Model (Speed / Accuracy)** across 7 local models + cloud `ai`, with an independent **Hybrid Cloud AI Assist** toggle (`blind_helper_hybrid_cloud`) and Debug quick menu.
- **Bilingual UI, controls & safety notices:** Instant `EN ↔ 繁體中文 (香港)` toggle (`UiStrings.kt`), voice gender, unified UI/speech language, Volume/headset shortcuts, TalkBack accessibility headings, Test Photo → Live Camera amber banner, and persistent safety disclaimers.

**Task 2 — 16 bilingual commands (`CHAU Sai Fung`)**
- Core: `speak_welcome`, `describe_scene`, `read_text`, `enlarge_view`, `ask_voice`.
- Navigation & safety: `obstacle_start` (7 local models + indep. Hybrid Cloud JSON `1s/3.5s` + calibrated depth, TTC, drop-off, **fork**, Quiet mode), `obstacle_stop`, `find_object`, `check_crosswalk`.
- Daily life & playback: `check_currency`, `check_expiry`, `identify_item`, `toggle_wake_word` (`IDLE_PASSIVE` gate), `retry_last`, `repeat_last`, `stop_audio`.
- Cautious fork cues emit `LOW`-priority EN/Cantonese speech + stereo beacons (20 s cooldown, 3.5 s `"Path clear"` suppression, paused under urgent hazards).

**Task 3 — Debugging & QA (`FONG Ka Po`)**
- Resolved **35+ QA defects** across `05a51b0`–`305f184`: ART 65K `invokeSuspend` decomposition, stop-time XNNPACK `SIGSEGV`, CameraX `unbindAll()` 1–2 s freeze, P4 fork audit fixes, and CLI `buildConfigField` duplication (**132 passed, 2 skipped** pytest prior to 1 Jan refactor).
- Latest `:xgglass_app_logic:testDebugUnitTest`: **11 passed** (`LanguageHelper` moved to SDK).
- `:app:compileDebugKotlin` & `:app:assembleDebug` succeed for `arm64-v8a`, `armeabi-v7a`, and `x86_64` debug APKs.
- Earlier live E2E runs (`349f831`, `emulator-5554`): 25.0 s + 17.2 s Obstacle Mode runs (~3.2 FPS local, 14/14 valid Cloud JSON, **0 crashes/`SIGSEGV`**); all 7 local models completed 398 sampled frames/mode with 0 detector errors at `305f184`.

#### 2.2.3 Objective 3 — AI Model & UX Evaluations (`FONG` T1, `CHEUNG` T2, `CHAU` T3)

**Table 2b. 6-Model Vision AI Benchmark (HKUST GenAI, 60/60 Calls, Zero VPN, 2026-12-27)**

| Model | Avg ms | Obstacle (`yue`) | Menu OCR (`43 KB 2-col`) | Verdict |
|---|---:|---|---|---|
| **`gemini-2.5-flash-lite`** | **1537** | 1254 ms (`SAFE`) | **1785 ms** — accurate, 0 hallucinations | **Default model** |
| **`gemini-3.8-flash`** | 5792 | 4730 ms (`SAFE`) | **7088 ms** — best dense 2-col accuracy | **Dense OCR** |
| `gemini-2.5-flash` | 3444 | 1557 ms (`SAFE`) | 4384 ms — truncated (thinking tokens) | Needs `max_tokens>=2048` |
| `gpt-4.1-mini` | 2297 | 1470 ms (`SAFE`) | 2696 ms — run-2 price error (`$890`) | Backup |
| `gpt-4o-mini` | 2864 | 2534 ms (`SAFE`) | 2582 ms — fabricated prices + 8.7–14.4k tok | Not recommended |
| `qwen-vl` *(local)* | **516** | **117 ms** (`SAFE`) | 1206 ms — fabricated prices | Never for OCR |
| `deepseek/deepseek-v4-flash` | — | — | HTTP 404 (text-only) | Unsupported |

![Figure 2. 6-Model Vision AI benchmark latency](figures/fig2_vision_ai_benchmark.png)

**Table 2c. 3-Video × 4-Mode Offline Obstacle Benchmark (`emulator-5554`, `x86_64` CPU)**

| Mode | FPS | Local ms | Checks | Depth ms | Urgent | Obs | TTC | Drop-off | Side | Errors |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| **Fast (Lite0 INT8 + Depth)** | **3.40** | 113.7 | 72.7 | 316.3 | 8 | 7 | 2 | 0 | 12 | 0 |
| **Balanced (Lite2 INT8 + Depth)** | 2.50 | 343.3 | 57.3 | 352.7 | 7 | 7 | 2 | 0 | 8 | 0 |
| **High Acc. (OV70 320px + Depth)** | 2.13 | 404.7 | 48.3 | 340.0 | **14** | **12** | 2 | 0 | **18** | 0 |
| **ML Kit (Offline + Depth)** | 3.13 | **81.3** | 68.3 | 337.3 | 14 | 13 | 4 | 0 | 25 | 0 |

![Figure 3. 3-Video x 4-Mode offline obstacle benchmark](figures/fig3_obstacle_benchmark.png)

**Table 2d. Phase 0 + Phase 1 On-Device Accuracy Evaluation (`emulator-5554`, 200 labeled frames)**

| Mode | Metric | Baseline (raw) | After2 (stable) | Delta |
|---|---|---:|---:|---:|
| **`high_accuracy` (OV70)** | Path-blocked F1 | 33.1% | **37.9%** | **+4.9 pp** |
| `high_accuracy` | Path-blocked Precision | 27.3% | **33.3%** | **+6.1 pp** |
| `high_accuracy` | True Wall Recall (depth `wall`) | 0.0% (0/11) | 9.1% (1/11) | **+9.1 pp** |
| `high_accuracy` | Side-Surface Hits (wall frames) | 1/11 | **4/11** | **+27.3 pp** |
| `high_accuracy` | FA Rate (clear) | 37.3% | **29.3%** | **−8.0 pp** |
| `high_accuracy` | Distance Jitter (med `\|Δd\|`) | 0.167 m | **0.145 m** | **−13%** |
| `fast_depth` (Lite0) | Path-blocked F1 | 27.5% | 23.9% | −3.7 pp |
| `fast_depth` | True Wall Recall (depth `wall`) | 0.0% (0/11) | 9.1% (1/11) | **+9.1 pp** |
| `fast_depth` | Distance Jitter (med `\|Δd\|`) | 0.173 m | **0.051 m** | **−71%** |

*Floor-plane `DepthCalibrator` (`12° ± 12°` prior) achieved **93.8%–98.6%** valid frame rate across all 3 campus videos.*

**Table 2e. 7-Model On-Device Benchmark — 3 HKUST Clips (`hkust_emulator`, 398 Frames/Mode, 0 Errors, 2027-01-01)**

| Mode | Det avg / p95 (ms) | Infer (ms) | Pre / Post (ms) | Depth / Total (ms) | Path Prec / Rec (%) | Path F1 raw / stab | Person Rec (%) | Door / Chair (%) | FA Rate clear (%) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| **`ov70`** | 96.5 / 119 | 83.2 | 6.5 / 0.1 | 92.9 / 205.5 | 33.3 / 46.0 | 38.7 / **40.0** | 87.2 | **3.8** / **44.4*** | 30.7 / **28.0** |
| `mlkit` | **21.3 / 29** | **19.6** | 0.0 / 0.0 | 92.2 / **129.6** | 29.7 / 38.0 | 33.3 / 33.3 | 0.0 | 0.0 / 0.0 | 30.0 |
| `yolo` (v8n) | 155.6 / 161 | 104.8 | 27.1 / 2.0 | 91.8 / 263.5 | 27.9 / 34.0 | 30.6 / 30.9 | **92.3** | 0.0 / 22.2 | 29.3 / 28.7 |
| `lite0` | **55.6 / 57** | 44.3 | 3.0 / 0.0 | 91.7 / 163.6 | 23.7 / 28.0 | 25.7 / 25.7 | 76.9 | 0.0 / 22.2 | 30.0 |
| `ssd_mv2` | 78.1 / 82 | 24.7 | 4.1 / **29.4** | 92.0 / 186.0 | 22.4 / 26.0 | 24.1 / 24.1 | 89.7 | 0.0 / 22.2 | 30.0 |
| `lite2` | 147.3 / 150 | 131.7 | 5.6 / 0.0 | 91.8 / 256.2 | 21.1 / 24.0 | 22.4 / 22.4 | 76.9 | 0.0 / 22.2 | 30.0 |
| `yolo11n` | 211.3 / 219 | 133.6 | **67.0** / 2.0 | 92.0 / 321.6 | 20.8 / 22.0 | 21.4 / 21.4 | 89.7 | 0.0 / 22.2 | 28.0 |

*\*`ov70` chair recall is `33.3%` raw / `44.4%` stable. All 7 modes maintained `93.8%–98.6%` floor-calibration validity. Draft labels (`agent-draft`) need manual review.*

![Figure 4. 7-Model per-stage latency breakdown and Path-Blocked F1 vs Person Recall](figures/fig4_7model_benchmark.png)

- **OV70 leads HKUST indoor accuracy:** Highest Path-Blocked F1 (`38.7%` raw / `40.0%` stable), `87.2%` person recall, `44.4%` chair recall, and only non-zero door recall (`3.8%`, `0%` door→fridge confusion).
- **Lite0 is best fast semantic COCO baseline:** `55.6 ms` detect (`163.6 ms` total) vs Lite2 (`147.3 ms`) and YOLOv8n (`155.6 ms`).
- **SSD-MV2 & ML Kit trade-offs:** SSD-MV2 achieves `89.7%` person recall (`24.7 ms` inference) with `29.4 ms` raw-SSD anchor decode overhead; ML Kit is fastest (`21.3 ms`) but emits generic `object` labels (`0.0%` semantic recall).
- **YOLO11n INT8 caveat:** Slow on `x86_64` emulator CPU (`67.0 ms` NCHW preproc + `133.6 ms` inference); requires physical `arm64-v8a` NEON/NPU profiling.

**Task 2 — UX refinements (`CHEUNG Chin Ho`)**
- 5 plain directional sectors + `<Noun> <dir>, <dist>` concise alerts (`1.15×` urgent rate) + Door > Refrigerator priority.
- Guaranteed `#00E676` green alert boxes across all 4 alert paths (`2.6 s` overlay freshness).
- Full-screen `CameraAssistActivity`, landscape layouts, Material 3 themes, hardware zoom, voice gender, and instant `EN ↔ 繁體中文` UI switching.
- Merged 7-model selector + independent parallel Hybrid Cloud AI toggle + Debug quick switcher.
- Interaction earcons, `0.8×–2.0×` TTS speed, verbosity levels, Volume/headset shortcuts, TalkBack fixes, and `LOW`-priority fork cues.

**Task 3 — Edge cases fixed (`CHAU Sai Fung`)**
- Relaxed indoor `TOO_BLURRY` threshold (`sharpness < 5.0` / `meanLuma < 18`) + auto-clear stale test photos with amber banner.
- Reused CameraX binding (no 1–2 s freeze) and gated gravity pitch/stillness power-saver via `MotionSensorLocation`.
- `ObstaclePolicy` clutter suppression, natural-color `SHARPEN` crop sent to VLM for inverted filters, and `ForkDetector` depth-failure reset.
- 2-error auto-offline fallback, `StillnessDetector` depth throttling, corridor-only TTC (`minSpeed = 0.95 m/s`), `IDLE_PASSIVE` wake-word gate, and front-camera mirroring.

#### 2.2.4 Objective 4 — Documentation (`CHAU` T1, `FONG` T2, `CHEUNG` T3)
- Consolidated living docs into **`docs/`** (`docs/vision-assist-sdk-api.md`, `docs/blind-helper-progress.md`, `docs/blind-helper-proposal.md`, `docs/README.md`).
- Added `samples/blind-helper/benchmarks/MODEL_BENCHMARK_METHOD.md` + 7-model CSV/MD/JSONL artifacts.
- Maintained `TEAM_GUIDE.md`, `PROJECT_SUMMARY.md`, `TEAMMATE_GUIDE_ZH.md`, this report (`.docx`/`.md`), and A0 poster (`.pptx`/`.md`) synced to **`305f184`**.
- API refactoring and clean-clone walkthrough scheduled for Feb–May 2027.

---

## SECTION 3 — UPDATED PROJECT PLAN

### 3.1 Project Schedule — Gantt Chart
*(Rendered in **LANDSCAPE** orientation as **Table 2. Project Schedule** in [`PROGRESS_REPORT_DRAFT.docx`](PROGRESS_REPORT_DRAFT.docx), covering Oct 2026 – May 2027 with actual objective/task names and color-coded status bars.)*

### 3.2 Budget

| Items* | Cost (HKD) |
|---|---:|
| Smart glasses hardware samples (loan from supervisor) | `$0.00` |
| HKUST GenAI API (student free quota, HKD 8/month) | `$0.00` |
| Open-source SDKs & models | `$0.00` |
| AI Coding Agents | `$1,000.00` |
| Printed A0 Posters (Mid-Term + Final; up to `$200`/poster reimbursed) | `$400.00` |
| **TOTAL (Gross; net ≈ HKD 1,000.00 after reimbursement)** | **`$1,400.00`** |

---

## REFERENCES

1. `[1]` S. M. Shin, J. Lim, and Y. Choi, “Guide Dog AR: A tactile and auditory assisting device design with the motif of a guide dog for the visually impaired,” *Int. J. Hum.–Comput. Interact.*, vol. 41, no. 11, pp. 6729–6742, 2025, doi: 10.1080/10447318.2024.2383491.
2. `[2]` A. Beudaert, “Fifty shades of Braille: Motivations, challenges and cultural significance in visual impairment,” *J. Consum. Mark.*, vol. 41, no. 3, pp. 357–367, 2024, doi: 10.1108/JCM-12-2023-6477.
3. `[3]` Hactl, “Guide dogs: A new sight on the streets of Hong Kong,” 2016. [Online]. Available: https://www.hactl.com/en/stories/guide-dogs-a-new-sight-on-the-streets-of-hong-kong/ (accessed Sep. 30, 2026).
4. `[4]` P. Gogate *et al.*, “Comparison of the effectiveness of smart vision glasses combined with a white cane versus a white cane alone for indoor and outdoor mobility in blind students,” *Cureus*, vol. 18, no. 8, Art. no. e114262, 2026, doi: 10.7759/cureus.114262.
5. `[5]` M. Krupáš, M. Kot, E. Kajáti, and I. Zolotová, “AI-powered obstacle detection for safer human-machine collaboration,” *Acta Electrotech. Inform.*, vol. 24, no. 3, pp. 23–27, 2024, doi: 10.2478/aei-2024-0011.
6. `[6]` F. Zhang, “MEC-based latency aware optical character recognition and realtime English translation for smart cities,” *Internet Technol. Lett.*, vol. 4, no. 1, Art. no. e168, 2021, doi: 10.1002/itl2.168.
7. `[7]` W. Cho *et al.*, “Temporally enhanced graph convolutional network for hand tracking from an egocentric camera,” *Virtual Reality*, vol. 28, Art. no. 143, 2024, doi: 10.1007/s10055-024-01039-3.
8. `[8]` A. Wang *et al.*, “YOLOE: Real-Time Seeing Anything,” *arXiv:2503.07465*, 2025; and G. Jocher, A. Chaurasia, and J. Qiu, “Ultralytics YOLOv8,” 2023.
9. `[9]` M. Tan, R. Pang, and Q. V. Le, “EfficientDet: Scalable and efficient object detection,” *Proc. IEEE/CVF CVPR*, 2020, pp. 10781–10790.
10. `[10]` R. Ranftl *et al.*, “Towards robust monocular depth estimation: Mixing datasets for zero-shot cross-dataset transfer,” *IEEE TPAMI*, vol. 44, no. 3, pp. 1623–1637, 2022.
11. `[11]` F. Zhang *et al.*, “MediaPipe Hands: On-device real-time hand tracking,” *Proc. CVPR Workshop*, 2020.
12. `[12]` Google Developers, “ML Kit for Android,” https://developers.google.com/ml-kit (accessed Dec. 28, 2026).
13. `[13]` Android Developers, “CameraX Architecture and `ImageAnalysis` Use Case,” https://developer.android.com/media/camera/camerax (accessed Dec. 28, 2026).
14. `[14]` HKUST ITSC, “HKUST Generative AI Platform — OpenAI-Compatible API,” https://hkust.developer.azure-api.net (accessed Dec. 27, 2026).
15. `[15]` Arm Ltd., “`Arm/yolo11n-int8-litert-vivo-x300` (Ultralytics YOLO11n INT8 LiteRT export),” Hugging Face, 2025; and Google MediaPipe, “EfficientDet / SSD-MobileNet-V2 Object Detector Models (Apache-2.0),” https://ai.google.dev/edge/mediapipe/solutions/vision/object_detector (accessed Jan. 1, 2027).

---

## APPENDICES

- **Appendix A — Meeting Minutes:** First (`09/06/2026`) & Second (`21/09/2026`) from proposal, plus Third (`26/10/2026`), Fourth (`23/11/2026`), Fifth (`28/12/2026`), and **Sixth (`01/01/2027` — 7-model benchmark, CameraAssistActivity/Material 3 UI, P4 ForkDetector audit & `docs/` consolidation)** *(confirm exact post-proposal meeting times/dates with teammates before submission)*.
- **Appendix B — Group Members' Contributions:** Three dedicated bullet-point 1-page summaries inside [`PROGRESS_REPORT_DRAFT.docx`](PROGRESS_REPORT_DRAFT.docx) synced to `HEAD = 305f184` — **CHAU Sai Fung (`21065388`)**, **CHEUNG Chin Ho (`21065338`)**, and **FONG Ka Po (`21057628`)**.
- **Appendix C — Deviation(s) from the Proposal and Supporting Reason(s):** (1) Zero-VPN HKUST GenAI endpoint, (2) offline-first 7-model stack + floor-calibrated MiDaS + `ForkDetector` + independent parallel Cloud JSON toggle, (3) AI-first OCR/Find/Locator + `ObstaclePolicy`, (4) 16 bilingual commands + full-screen Material 3 `CameraAssistActivity`, landscape, hardware zoom & `EN/繁體中文` UI toggle, (5) simulator-first QA ahead of Feb 2027 glasses bring-up.

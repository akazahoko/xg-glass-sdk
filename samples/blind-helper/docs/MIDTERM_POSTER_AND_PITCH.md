# MZ02 Mid-Term Poster Blueprint & 5-Minute Pitch Pack

> **Project:** HKUST ECE Final Year Project (**MZ02**) — *xg.glass: Unified Smart Glasses Development SDK* (Reference App: **Blind Helper**)  
> **Supervisor:** Prof. Zili Meng (`zilim@ust.hk`)  
> **Team:** CHAU Sai Fung (`21065388`) · CHEUNG Chin Ho (`21065338`) · FONG Ka Po (`21057628`)  
> **Data Snapshot:** 2027-01-01 (`main` @ `305f184` — 7 selectable local detectors + independent Hybrid Cloud toggle, `CameraAssistActivity` / Material 3 / landscape UI, P0/P1 profiling & frame cache, floor-calibrated metric depth, P4 `ForkDetector`, 7-model emulator benchmark & `docs/` consolidation)  
> **Milestones:** **13 Jan 2027 (23:59)** upload progress report & **A0 vertical poster** (FYPMS) · **25 Jan 2027** poster stands ready (LTK/LTJ communal area) · **27 Jan 2027 (before 1:00 PM)** print & mount poster (up to HKD 200 reimbursed) · **27 Jan 2027 (1:45 PM reg · 2:00–5:30 PM, LTK)** ~5-minute pitch

> **Privacy & Hygiene Note:** Contains zero API keys, secrets, or consumer phone brand/model names. All benchmark citations match [`benchmark_summary.md`](../benchmarks/results/benchmark_summary.md) and [`obstacle_benchmark_summary.md`](../benchmarks/results/obstacle_benchmark_summary.md) verbatim.

---

## Part 1: Mid-Term Poster Blueprint & Copy (Official HKUST ECE Vertical A0)

**Target Format:** Built directly on the **official HKUST ECE Research Poster template** (`poster_template_final_2026.pptx`, **ONE slide only**, template canvas `950 × 1360 mm` / `37.40 × 53.54 in`, **printed in vertical A0 `841 × 1189 mm`**), **3-column grid**, **all graphics ≥ 300 effective DPI** (matte laminated print, budget ≤ HKD 200 reimbursed). Official HKUST ECE banner logo (`Picture 9`) is preserved intact alongside filled Title (`Table 1`) and Metadata (`Table 2`).

**Generated File:** [`MIDTERM_POSTER.pptx`](MIDTERM_POSTER.pptx) (`3610 px` `fig1`, `3436 px` `fig2`, `3600 px` `fig4` 7-model chart, `1066 px` `qr_repo` → `329–402` effective DPI!).

**Visual Design System (Accessible, High-Contrast):**
- **Primary Navy:** `#003366` (headers, table headers, banner background)
- **Accent Gold:** `#B58900` / `#996600` (HKUST accent, callout borders, win badges)
- **Safety Amber:** `#FFF3CD` fill / `#856404` border (matches in-app safety disclaimer banner)
- **Live Box Green:** `#00E676` border on dark previews (matches real-time overlay bounding boxes)
- **Typography:** Sans-serif (e.g., Inter / Noto Sans CJK TC for Cantonese snippets); Title `64–84 pt`, Section Headings `26–32 pt`, Body `16–20 pt`, Captions/Footnotes `12–14 pt`.

### 1.0 Portrait 3-Column Layout Map

```text
+-----------------------------------------------------------------------------+
|  [HEADER BANNER — Full Width, ~12% Height]                                  |
|  HKUST ECE FYP MZ02  |  xg.glass: Unified Smart Glasses Development SDK     |
|  Reference App: Blind Helper (Offline-First Assistive Vision)               |
|  CHAU Sai Fung (21065388) · CHEUNG Chin Ho (21065338) · FONG Ka Po (21057628)|
|  Supervisor: Prof. Zili Meng (zilim@ust.hk)  |  QR -> GitHub Repo / Docs    |
+-------------------------+-------------------------+-------------------------+
|  COLUMN 1 (~32%)        |  COLUMN 2 (~34%)        |  COLUMN 3 (~34%)        |
|                         |                         |                         |
|  [1] PROBLEM &          |  [3] BLIND HELPER       |  [5] BENCHMARK          |
|      MOTIVATION         |      16-COMMAND GRID    |      HIGHLIGHTS         |
|  - Why unified SDK      |  - 16-row compact table |  - Table A: 6-Model     |
|  - Why offline-first    |    + 5 UX upgrades      |    Vision AI (60 calls) |
|  - Why HK localized     |                         |  - Table B: 3-Video     |
|                         |  [4] SAFETY & HK        |    Offline Obstacle     |
|  [2] UNIFIED SDK        |      LOCALIZATION       |    (12/12 runs, 0 errs) |
|      ARCHITECTURE       |  - 3-tier barge-in TTS  |  - Before/After OV70    |
|  - Mermaid flowchart TD |  - Quiet/haptic mode    |    Mini-Banner + Callout|
|  - 4-adapter portability|  - TTC + drop-off       |                         |
|  - Bundled models       |  - Cantonese / HKD /    |  [6] REAL-PHONE SCREEN  |
|  - Obj 1-4 Progress     |    Crosswalk / No VPN   |      PLACEHOLDERS (4x)  |
|                         |                         |                         |
|                         |                         |  [7] NEXT STEPS         |
|                         |                         |      (PHASE C ROADMAP)  |
+-------------------------+-------------------------+-------------------------+
|  [FOOTER BAR — Full Width, ~4% Height]                                      |
|  HKUST ECE Final Year Project MZ02 · Mid-Term Progress Showcase (27 Jan 2027)|
|  Disclaimer: Assistive aid only; does not replace a white cane or guide dog.|
+-----------------------------------------------------------------------------+
```

---

### 1.1 Header Banner Copy

- **Kicker:** `HKUST Department of Electronic & Computer Engineering · Final Year Project MZ02`
- **Main Title:** **`xg.glass`: Unified Smart Glasses Development SDK**
- **Subtitle:** *Write Once, Run Across Smart Glasses — Showcased with **Blind Helper**, an Offline-First Bilingual Assistive App*
- **Authors:** `CHAU Sai Fung (21065388)  |  CHEUNG Chin Ho (21065338)  |  FONG Ka Po (21057628)`
- **Supervisor:** `Prof. Zili Meng (zilim@ust.hk)`
- **Corner Badge:** Real Navy `#003366` QR code (`figures/qr_repo.png`) → `https://github.com/akazahoko/xg-glass-sdk` *(label: "Scan: GitHub Repo & SDK Docs")*

---

### 1.2 Column 1 — Problem & Motivation

**Headline:** **Why Smart Glasses Assistive Apps Need an Offline-First Unified SDK**

- **Fragmented Hardware Ecosystems:** Building for Rokid, RayNeo, and INMO requires separate vendor SDKs, camera pipelines, and audio APIs — forcing teams to rewrite core assistive logic per headset.
- **Cloud-Only Fails Safety & Latency:** Streaming walking video to cloud Vision LLMs yields **~0.5–1.0 checks/s** (~1.1–1.5 s latency), depends on cellular reception, drains data/quota, and risks hallucinations on low-res text.
- **Real-World Price & Language Risks:** On-device generic OCR misread a bilingual HK menu (`HK$1,180` → `HK21,180`, `HK$1,380` → `NKS180`) and spoke **2 min 16 sec** verbatim; meanwhile major cloud APIs are region-blocked in Hong Kong without VPNs.
- **Our Approach:** A **Kotlin Multiplatform + Android unified SDK** combining **real-time offline edge perception** (TFLite object detection, MiDaS depth, ML Kit OCR, MediaPipe hand-pointing) with **zero-VPN HKUST GenAI cloud reasoning** and **bilingual English / HK Cantonese** interaction.

**Key Milestone Snapshot (At a Glance):**
- **4** hardware/simulator adapters wired to one `GlassesClient` contract
- **16** bilingual Blind Helper commands (`EN` ↔ `繁體中文 (香港)` instant UI toggle)
- **269+** automated tests (`104` `:core` + `22` `:core-android` + `11` `:xgglass_app_logic` + `132` CLI pytest; full adapter matrix to be re-run post-refactor)
- **0** crashes / `SIGSEGV` across continuous live E2E runs (`60/60` cloud + `12/12` offline trials)

---

### 1.3 Column 1 — Unified SDK Architecture

**Diagram (Render for Poster — Mermaid `flowchart TD`):**

```mermaid
flowchart TD
    subgraph APP["Reference App Layer (samples/blind-helper)"]
        BH["BlindHelperEntry (16 Commands)"]
        UI["MainActivity + SettingsActivity (TalkBack & Green Overlay)"]
        SM["SettingsManager (SharedPreferences, No Hardcoded Keys)"]
    end

    subgraph ADAPT["Unified Device Adapter Layer (GlassesClient)"]
        SIM["SimulatorGlassesClient (CameraX 30 FPS Live / Video)"]
        ROK["RokidGlassesClient"]
        RAY["RayNeoRuntimeGlassesClient"]
        INM["InmoRuntimeGlassesClient"]
    end

    subgraph ANDROID["Shared Android Runtime (kotlin/core-android)"]
        DET["AndroidDetectionEngine (OV70 / Lite0 / Lite2 / YOLOv8n / ML Kit)"]
        DEP["AndroidDepthEstimator (MiDaS-small 256px, Async 800-900 ms)"]
        OCR["AndroidOcrEngine (ML Kit zh+en / Hybrid / Vision AI)"]
        VLM["VisionAiClient (HKUST GenAI api-key / Bearer HTTP)"]
        AUD["AndroidMultilingualTts + AndroidSpatialAudioPlayer"]
        INP["AndroidWakeWordListener + AndroidSpeechRecognizer"]
        PTR["AndroidObjectLocator + AndroidHandPointerDetector"]
        MOT["AndroidMotionMonitor + AndroidImageProcessor + AndroidHaptics"]
    end

    subgraph CORE["Pure-Kotlin Core Logic (kotlin/core)"]
        SP["SpatialMath + DepthAnalyzer + ApproachTracker"]
        PP["YoloPostProcessor + SsdPostProcessor"]
        FM["ObjectFinderMath + ObjectLocatorParser + HandPointerMath"]
        UX["IntentParser + WakeWordMatcher + ConversationContext + DocumentFramingMath + ColorIdentifierMath"]
        IM["ImageFilterMath + CaptureQuality + StillnessDetector + RetryPolicy"]
    end

    UI --> BH
    SM --> BH
    BH --> SIM
    BH --> ROK
    BH --> RAY
    BH --> INM
    SIM --> DET
    SIM --> DEP
    SIM --> OCR
    ROK --> DET
    RAY --> DET
    INM --> DET
    DET --> VLM
    OCR --> VLM
    BH --> AUD
    BH --> INP
    BH --> PTR
    BH --> MOT
    DET --> PP
    DET --> SP
    DEP --> SP
    PTR --> FM
    INP --> UX
    AUD --> UX
    MOT --> IM
```

**Poster Caption:** One thin `BlindHelperEntry` (`xgglass_app_logic` keeps only 3 files; shared `AssistLanguage`, `ObstacleNarration`, `DetectionModelSelector`, decode & overlay helpers live in the SDK) runs unmodified across **Simulator, Rokid, RayNeo, and INMO** via default-safe `GlassesClient` APIs (`ocrExtract`, `detectorExtraction`, `estimateDepth`, `motionSensorLocation`, `stopAudio`, `triggerHaptic`). Bundled uncompressed on-device assets:
- `blind_nav_ov.tflite` (`10.52 MB`, 70-class `YOLOE-26n @ 320px`)
- `yolo11n_int8.tflite` (`4.38 MB`, Arm LiteRT INT8 COCO `640px` NCHW)
- `ssd_mobilenet_v2_float16.tflite` (`5.92 MB`) + `ssd_mobilenet_v2_anchors.bin` (`196 KB`, `256px` raw-SSD)
- `efficientdet_lite2_int8.tflite` (`7.21 MB`) & `efficientdet_lite0_int8.tflite` (`4.35 MB`)
- `yolov8n_float16.tflite` (`6.13 MB`, 80-class COCO)
- `midas_small_256_fp16.tflite` (`31.95 MB`, `32×32` metric depth grid) & `hand_landmarker.task` (`7.46 MB`)

---

### 1.4 Column 2 — Blind Helper 16-Command Capability Grid

*(Matches exact 16 `UniversalCommand` entries in `BlindHelperEntry.kt`, rendered in a compact 16-row table on the poster.)*

| # | Command Title (`id`) | Mode / Execution | Concise Poster Description |
|---:|---|---|---|
| 1 | **Speak Welcome (Test TTS)** (`speak_welcome`) | Offline | EN / HK Cantonese voice & audio-path sanity check |
| 2 | **Describe Scene** (`describe_scene`) | Cloud + Offline Fallback | Concise layout & obstacle summary; falls back to `OV70` top-3 objects |
| 3 | **Read Text** (`read_text`) | Hybrid (Smart OCR) | Fast ML Kit `zh+en` offline (+ optional Doc Framing); escalates dense/price typos to Vision AI |
| 4 | **Enlarge View (2.2x)** (`enlarge_view`) | Hybrid + Filters | Voice-targeted or MediaPipe finger-pointing crop + 5 low-vision filters & 2-step upscale |
| 5 | **Find Object (Radar)** (`find_object`) | Offline + Cloud Fallback | Live `OV70` tracking + stereo `"bib-bib"` homing (`centeredHits >= 2` lock-on); cloud check after 6 s |
| 6 | **Ask Question (Voice)** (`ask_voice`) | Hybrid (Voice Q&A) | EN/Cantonese STT + intent routing (`FOLLOW_UP`, `HELP`, `SET_QUIET_MODE`, `RETRY`, sensitivity) + Q&A |
| 7 | **Traffic Light / Crosswalk** (`check_crosswalk`) | Cloud + Offline Fallback | HK pedestrian signal & zebra-crossing check with mandatory safety reminder |
| 8 | **Banknote / Price Tag** (`check_currency`) | Cloud + Offline OCR | HKD banknotes (`$10–$1,000`), Octopus screens & tags (+ optional Doc Framing); never guesses |
| 9 | **Expiry / Medicine Label** (`check_expiry`) | Cloud + Offline OCR | Reads `EXP` / `Best Before` / `此日期前最佳` & dosage (+ optional Doc Framing); OCR retry |
| 10 | **Retry / Retake** (`retry_last`) | Hybrid | Re-runs last capture/query (`LastAction`) on user request or bad capture |
| 11 | **Toggle Wake Word** (`toggle_wake_word`) | On-Device | Hands-free `"Hey Glass"` / `"你好眼鏡"` (`IDLE_PASSIVE` energy gate; pauses while speaking) |
| 12 | **Start Obstacle Mode** (`obstacle_start`) | Offline-First + Depth | 7 local models + indep. Hybrid Cloud JSON (`1s/3.5s`), calibrated depth, TTC, drop-off, **fork cues** & Quiet mode |
| 13 | **Stop Obstacle Mode** (`obstacle_stop`) | Local Control | Cleanly stops stream, awaits async depth job, releases TFLite & logs run summary |
| 14 | **Stop Speaking** (`stop_audio`) | Local Control | Instant barge-in cancellation across TTS and active Find-Object Radar |
| 15 | **Identify Item / Color** (`identify_item`) | Hybrid (Close-Up) | Center `55%` crop + offline 12-color HSV ID + Vision AI item/color/text; offline fallback |
| 16 | **Repeat Last Answer** (`repeat_last`) | Local Control | Replays last spoken reply on tap or voice (`"repeat last"`, `"講多次"`) |

**Extra Hands-Free & Eyes-Free UX:** Full-screen `CameraAssistActivity` · Material 3 (light/dark/system) & Landscape · Hardware Zoom · Voice Gender · Merged 7-Model Selector + Independent Hybrid Cloud Toggle · Follow-Up Q&A (`3` turns / `60 s`) · Auto-Connect & Voice Help · Quiet/Haptic-Only Mode · Audio Document-Framing Guide · Close-Up Color/Item ID · Volume shortcuts / TalkBack / Earcons.

---

### 1.5 Column 2 — Safety & HK Localization Highlights

**Safety-First Engineering (`305f184`):**
- **ObstaclePolicy & Guaranteed `#00E676` Green Box:** Pure-Kotlin `ObstaclePolicy` filters alerts to hazards and large blocking obstacles (uncertain → `"Obstacle"` / `"障礙物"`); `pinnedAlertBoxRef` + `2.6 s` overlay freshness guarantee green boxes on **all 4 alert paths**.
- **Floor-Calibrated Depth & Tracker:** `DepthCalibrator` (`32×32` metric grid, **93.8%–98.6%** valid rate) + `ObstacleTracker` IoU voting/EMA (**−71%** `Lite0` jitter) + `MotionSensorLocation` IMU gating (`HOST_DEVICE` on live phone/RayNeo/INMO vs `NONE` on Rokid/video).
- **7 Local Models + Independent Hybrid Cloud:** Pick any local model with optional parallel Cloud JSON (`1.0 s` walk / `3.5 s` still; `1.8 s` same-direction dedupe lets Cloud clarify generic depth alerts immediately).
- **Fork / Split-Road Detection (P4):** `ForkDetector` (`>= 2` consecutive metric depth frames + cloud JSON `fork_conf >= 0.6`) gives cautious `LOW`-priority EN/Cantonese cues, stereo beacons, quiet-mode support, `20 s` cooldown & `3.5 s` `"Path clear"` suppression (resets on depth failure/urgent hazard).
- **P0/P1 Speed & Camera Smoothness:** `StageTimings` per stage, ref-counted `AndroidFrameDecodeCache`, reusable detector buffers & reused CameraX binding (`640×480 @ 15 FPS`, eliminating `1–2 s` unbind/rebind freezes).
- **3-Tier Barge-In, TTC, Drop-Off & Power:** Instant urgent speech cut-in, corridor TTC (`0.95 m/s`, `2.8 s` cooldown), step-down check, stereo `"bib-bib"` beacons, `StillnessDetector` power-saver & 2-error auto-offline fallback.

**Hong Kong Localization:**
- **Zero-VPN AI Endpoint:** Routes directly to **HKUST GenAI API** (`hkust.azure-api.net`) using `api-key` auth (Google AI Studio Gemini API is region-blocked in HK).
- **5 Plain Directions + Fused Distance:** Replaced clock-face phrasing with **`左邊 / 左前 / 正前 / 右前 / 右邊`** (`left / front left / front / front right / right`), fusing 60% MiDaS sector depth + 40% pinhole class height.
- **Bilingual Daily Life:** `yue-HK` / `yue-Hant-HK` TTS & STT, `HKD` banknotes, Octopus reader balances, HK crosswalk signals with mandatory audio-listening reminder, bilingual `此日期前最佳` expiry labels, and 5 low-vision enlarge filters (`Sharpen`, `Normal`, `High Contrast`, `Invert`, `Yellow on Black`).

---

### 1.6 Column 3 — Visual Benchmark Highlights

#### Table A: 6-Model Vision AI Benchmark (`2026-12-27`, 60/60 Calls, HKUST GenAI)
*2 runs × 5 image-tasks per model (`10` calls/model). Source: [`benchmark_summary.md`](../benchmarks/results/benchmark_summary.md).*

| Model | Avg ms | Obstacle (`yue`) | Menu OCR (`menu_wagyu.jpg`) | Cantonese Quality & Verdict |
|---|---:|---:|---|---|
| **`gemini-2.5-flash-lite`** | **1537** | 1254 ms (`SAFE`) | **1785 ms** — accurate `$1,180`/`$780`/`$680`/`+$118`, 0 hallucinations | Natural HK Cantonese — **Best overall default** |
| **`gemini-3.8-flash`** | 5792 | 4730 ms (`SAFE`) | **7088 ms** — both cols + abalone + wine + 4 desk texts | Best HK Cantonese — **Best for dense OCR** |
| `gemini-2.5-flash` | 3444 | 1557 ms (`SAFE`) | 4384 ms — **truncated both runs** (`1020/1024` thinking tokens) | Natural; needs `max_tokens >= 2048` |
| `gpt-4.1-mini` | 2297 | 1470 ms (`SAFE`) | 2696 ms — dish/price errors (`$890`) on run 2 | Good Cantonese; decent backup |
| `gpt-4o-mini` | 2864 | 2534 ms (`SAFE`) | 2582 ms — **fabricated prices** (`$78`/`$198`/`$580`) + 8.7k–14.4k input tok | Written Mandarin — **Not recommended** |
| `qwen-vl` *(local)* | **516** | **117 ms** (`SAFE`) | 1206 ms — **fabricated prices** (`$680` salad, `$60/$80` steak) | Awkward phrasing — **Fast obstacle only; never OCR** |
| `deepseek/deepseek-v4-flash` | — | — | **HTTP 404** (no image input on HKUST endpoint) | Text-only |

#### Table B: 3-Video Offline Obstacle Mode Benchmark (`2026-12-28`, 12/12 Runs, `0` Errors)
*`emulator-5554` (`x86_64` debug APK), `~18 s` active obstacle mode (`power_saver=false`), 3 videos (`x_UO_YQAD_k` 71s, `L_w5Dc2m5XI` 63s, `oL5bVJVoNMQ` 64s, 1280×720 30 fps). Source: [`obstacle_benchmark_summary.md`](../benchmarks/results/obstacle_benchmark_summary.md).*

| Mode | Avg FPS | Avg Local (ms) | Local Checks | Depth Checks | Avg Depth (ms) | Urgent (Obs / TTC) | Drop-off | Side Beacons | Errors |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| **Fast (`Lite0 INT8 + Depth`)** | **3.40** | 113.7 | 72.7 | 18.3 | 316.3 | 8 (7 / 2) | 0 | 12 | 0 |
| **Balanced (`Lite2 INT8 + Depth`)** | 2.50 | 343.3 | 57.3 | 19.7 | 352.7 | 7 (7 / 2) | 0 | 8 | 0 |
| **High Accuracy (`OV70 320px + Depth`)** | 2.13 | 404.7 | 48.3 | 20.0 | 340.0 | **14 (12 / 2)** | 0 | **18** | 0 |
| **ML Kit (`Offline + Depth`)** | 3.13 | **81.3** | 68.3 | 19.7 | 337.3 | 14 (13 / 4) | 0 | 25 | 0 |

*Note: Urgent total reflects per-trial logged urgent events; `emulator-5554` numbers reflect host-CPU `x86_64` debug execution without mobile NPU/GPU delegates. Re-run on a physical `arm64-v8a` phone before final FYP report latency claims.*

#### Table C: 7-Model On-Device Benchmark (`2027-01-01`, `hkust_emulator`, 398 Frames/Mode, 0 Errors)
*Source: [`model_benchmark_hkust_emulator.md`](../benchmarks/results/model_benchmark_hkust_emulator.md) & [`obstacle_accuracy_hkust_emulator.md`](../benchmarks/results/obstacle_accuracy_hkust_emulator.md). Rendered as `figures/fig4_7model_benchmark.png` on the poster.*

| Mode | Det avg / p95 (ms) | Infer (ms) | Pre / Post (ms) | Total (ms) | Path F1 (raw / stab) | Person Rec | Door / Chair Rec | FA Rate (clear) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| **`ov70`** | 96.5 / 119 | 83.2 | 6.5 / 0.1 | 205.5 | 38.7% / **40.0%** | 87.2% | **3.8%** / **44.4%** | 30.7% / **28.0%** |
| `mlkit` | **21.3 / 29** | **19.6** | 0.0 / 0.0 | **129.6** | 33.3% / 33.3% | 0.0% | 0.0% / 0.0% | 30.0% |
| `yolo` (v8n) | 155.6 / 161 | 104.8 | 27.1 / 2.0 | 263.5 | 30.6% / 30.9% | **92.3%** | 0.0% / 22.2% | 29.3% / 28.7% |
| `lite0` | **55.6 / 57** | 44.3 | 3.0 / 0.0 | 163.6 | 25.7% / 25.7% | 76.9% | 0.0% / 22.2% | 30.0% |
| `ssd_mv2` | 78.1 / 82 | 24.7 | 4.1 / **29.4** | 186.0 | 24.1% / 24.1% | 89.7% | 0.0% / 22.2% | 30.0% |
| `lite2` | 147.3 / 150 | 131.7 | 5.6 / 0.0 | 256.2 | 22.4% / 22.4% | 76.9% | 0.0% / 22.2% | 30.0% |
| `yolo11n` | 211.3 / 219 | 133.6 | **67.0** / 2.0 | 321.6 | 21.4% / 21.4% | 89.7% | 0.0% / 22.2% | 28.0% |

*All 7 modes kept **93.8%–98.6%** floor-calibration validity. `x86_64` emulator CPU timings only — re-run `benchmark_models.py` on physical `arm64-v8a` phone before final FYP report claims.*

> **Before vs. After OV70 Fix Mini-Banner:** `0 → 14 Urgent + 18 Beacons` · `1.80 → 2.13 FPS (472.7 → 404.7 ms)` · `Closed Door / Escalator` vs `Refrigerator / Surfboard`
>
> **🏆 CALLOUT BOX — OV70 Tensor Fix & Semantic Win vs COCO / ML Kit**
>
> **Root-Cause Bug Caught by Benchmarking:** Previously, `AndroidYoloDetector` checked the end-to-end layout before standard `4+C`, misrouting `blind_nav_ov.tflite` (`[1, 106, 2100]`) and `yolov8n_float16.tflite` (`[1, 84, 8400]`) to `decodeEndToEnd()` — silently emitting **0 detections across 117 frames**. Pure-Kotlin `YoloPostProcessor.classifyOutputShape()` + `selectDetectionTensor()` fixed both models and sped OV70 up from **1.80 FPS / 472.7 ms → 2.13 FPS / 404.7 ms**, raising alerts from **0 → 14 urgent (12 obs, 2 TTC) & 18 side beacons** with **0 errors**.
>
> **Indoor / Transit Semantic Win (Same 3 Videos):**
> - `L_w5Dc2m5XI`: **OV70 → `escalator` (5), `traffic sign` (3)** vs Lite2 `surfboard`/`chair`/`tv`, Lite0 `chair`
> - `oL5bVJVoNMQ`: **OV70 → `closed door` (8), `shelf` (5)** vs Lite0/Lite2 `train`/`refrigerator`
> - `x_UO_YQAD_k`: **OV70 → `person` (9), `potted plant` (2)** vs ML Kit generic `object` (**36 generic labels** across 3 clips)
>
> **Stability Win:** Extracting `runLocalObstacleStep()` + `cleanupObstacleRun()` fixed ART's 65K `invokeSuspend` limit (`90,356–91,346` instructions) and awaited `depthJob?.join()` (4 s timeout) before closing XNNPACK interpreters, eliminating stop-time `SIGSEGV` crashes (**12/12 `summary=True`**).
>
> **Accuracy Phase 0+1 (`after2`, 200 labeled frames, 93.8–98.6% floor calibration valid rate):** `OV70` Path-blocked F1 **33.1% → 37.9%** (+4.9 pp), Precision **27.3% → 33.3%** (+6.1 pp), clear FA rate **37.3% → 29.3%** (−8.0 pp), True Wall Recall **0% → 9.1%** (+ Side-Surface 1/11 → 4/11), `Lite0` distance jitter **0.173 → 0.051 m** (−71%).

*Visual Chart Suggestion for Graphic Designer:* Place two compact horizontal bar charts beside the tables — (1) **Vision AI Avg Latency (ms)** color-coded green/amber/red for OCR hallucination safety, and (2) **Offline Obstacle FPS vs Urgent Alerts** showing the `Fast (3.40 FPS)` speed option vs `OV70 (14 urgent, 18 beacons)` semantic option.

---

### 1.7 Column 3 — Real-Phone Screenshot Placeholder Checklist

Capture all 4 screenshots at native portrait resolution (`≥1080 px` wide), using **zero API keys / personal info visible** and **no phone brand/model names** in captions:

- [ ] **Screenshot 1 — Live Green Detection Boxes (`[PLACEHOLDER_S1_DETECTION_OVERLAY.png]`):**  
  *Shows:* `MainActivity` Obstacle Mode running on a real indoor/corridor scene with crisp `#00E676` bounding boxes labeled `<label> <conf>% · <dist>m` (ideally `closed door` or `escalator` via `OV70`), `SYSTEM STATUS` badges (`Object Detection`, `OCR`, `AI Model: Ready`), and amber safety banner.  
  *Poster caption:* `"Real-time offline OV70 detection overlay with fused MiDaS + pinhole distance estimates."`
- [ ] **Screenshot 2 — Enlarged Low-Vision Filter (`[PLACEHOLDER_S2_ENLARGE_FILTER.png]`):**  
  *Shows:* `Enlarge View (2.2x)` output displaying a targeted or finger-pointed sign/label rendered with **`Yellow on Black`** (or **`High Contrast`**) progressive 2-step upscale filter inside `ivPreview`.  
  *Poster caption:* `"Targeted / finger-pointed 2.2x enlarge with low-vision Yellow-on-Black enhancement."`
- [ ] **Screenshot 3 — Settings & Safety Controls (`[PLACEHOLDER_S3_SETTINGS.png]`):**  
  *Shows:* `SettingsActivity` scrolled to display **7-Model Detection Selector + Independent Hybrid Cloud Toggle**, **Obstacle Sensitivity (`0.5x–2.0x`)**, **Enlarge View Filter**, **Hands-Free Wake Word**, **Accessibility & Audio** (Speech Speed, Voice Gender, Verbosity, Earcons, Volume Shortcuts), and **Safety & Power** (Auto-Offline Fallback, Stillness Power-Saver). *(Mask/blur API key field completely!)*  
  *Poster caption:* `"Unified SettingsManager controlling 7 local models, hybrid cloud toggle, accessibility & safety."`
- [ ] **Screenshot 4 — HK Localization Demo (`[PLACEHOLDER_S4_HK_DEMO.png]`):**  
  *Shows:* `Blind Helper` Glasses Display output for a Hong Kong scenario — e.g., **HKD banknote / Octopus balance**, **Traffic Light / Crosswalk** with mandatory Cantonese/EN safety reminder, or **bilingual menu Smart OCR** with `[OCR: Vision AI (Online)]` source badge.  
  *Poster caption:* `"HK-localized Smart OCR / crosswalk / HKD mode with Cantonese output and safety reminder."`

---

### 1.8 Column 3 — Next Steps (Phase C Roadmap, Feb–Apr 2027)

1. **Physical Smart Glasses Deployment:** Deploy & debug unmodified `BlindHelperEntry` on **Rokid, RayNeo, and INMO** hardware (BLE/Wi-Fi pairing, real camera FPS vs `photo-fallback`, temple gestures, open-ear speaker routing).
2. **Physical `arm64-v8a` Phone Benchmarks:** Re-run `benchmark_models.py` across all 7 models on real mobile hardware (with CPU/GPU/NPU delegate profiling) to replace emulator `x86_64` latency numbers.
3. **Custom HKUST Campus Dataset:** Capture 20–30 s clips & photos across campus stairs, escalators, curbs, glass doors, wet-floor signs, and bilingual menus; evaluate accuracy, drop-off recall, and TTC timing.
4. **Volunteer & NGO User Evaluation:** Conduct supervised usability sessions with visually impaired/blindfolded volunteers measuring task completion time, latency CDF, false-alarm rate, Cantonese clarity, and System Usability Scale (SUS).
5. **Final SDK Polish & Packaging:** Re-run full device-adapter test matrix, finalize [`docs/vision-assist-sdk-api.md`](../../../docs/vision-assist-sdk-api.md), integration templates, and regression tests (**`137`** latest Kotlin unit tests: `104` core + `22` core-android + `11` xgglass_app_logic; `132` CLI pytest passed, `2` skipped prior to refactor).

---

### 1.9 Pre-Upload & Printing Checklist

- [ ] Export poster PDF (CMYK, `300 DPI` screenshots, embedded fonts, `3 mm` bleed).
- [ ] Verify all 4 screenshot placeholders replaced and **API key field blurred/blank**.
- [ ] Check team names/IDs, `MZ02`, `Prof. Zili Meng`, HKUST ECE logo.
- [ ] Upload to **FYPMS** by **13 Jan 2027, 23:59** (alongside Progress Report on Canvas + FYPMS).
- [ ] Print (keep receipt ≤ **HKD 200** for reimbursement) and mount on **LTK/LTJ stand** before **27 Jan 2027, 1:00 PM**.
- [ ] Bring laptop/phone/power bank + pre-recorded backup demo video for **1:45 PM registration** (**2:00–5:30 PM, LTK**).

---

## Part 2: Timed ~5-Minute Pitch Script (27 Jan 2027, 2:00–5:30 PM, LTK)

### Speaker Split (Aligned to MZ02 Proposal Ownership)

| Speaker | Time Slot | Duration | Section | MZ02 Ownership |
|---|---|---:|---|---|
| **CHAU Sai Fung** (`21065388`) | `0:00–0:45` + `1:45–3:00` | `2:00` | Problem & Vision + Live Demo Walkthrough | Tasks 1.1 & 2.2 (Activation, App Functions, UX) |
| **CHEUNG Chin Ho** (`21065338`) | `0:45–1:45` | `1:00` | Unified SDK Architecture & Offline Stack | Tasks 1.3 & 2.1 (Post-processing, Outputs, Skeleton) |
| **FONG Ka Po** (`21057628`) | `3:00–5:00` | `2:00` | Benchmarks, Engineering Wins & Phase C Roadmap | Tasks 1.2 & 2.3 (AI Models, Benchmarks, Debugging) |

*(Total: **5:00 sharp** — leaves ~2–3 min buffer for examiner Q&A at the poster stand.)*

---

### `0:00–0:45` · Problem & Vision *(Speaker: CHAU Sai Fung)*

- **Stage Cue:** Stand next to Column 1. Point to **Header Banner** → **Problem & Motivation**.
- **Script (~100 words):**
  > "Good afternoon, judges. We are Team MZ02 — Sai Fung, Chin Ho, and Ka Po — supervised by Prof. Zili Meng. Smart glasses promise hands-free independence for visually impaired users, but developers hit three walls today: every headset vendor has a different SDK; cloud-only AI is too slow, offline-fragile, and can hallucinate critical prices; and most global demos ignore Hong Kong Cantonese and local access constraints. Our project, **xg.glass**, is a unified Kotlin SDK built to write assistive smart-glasses apps once and run them offline-first everywhere. To prove it works end-to-end, we built **Blind Helper** — a 16-command bilingual assistive companion."

---

### `0:45–1:45` · Unified SDK Architecture *(Speaker: CHEUNG Chin Ho)*

- **Stage Cue:** Point to **Mermaid Architecture Diagram** in Column 1, sweeping top-to-bottom (`App` → `Adapters` → `core-android` → `core`).
- **Script (~130 words):**
  > "Our SDK separates pure logic from hardware. At the base, `kotlin/core` holds platform-independent math: five-sector spatial directions, MiDaS-plus-pinhole distance fusion, TTC approach tracking, drop-off cliff heuristics, stereo `'bib-bib'` PCM synthesis, bilingual intent parsing, and image filters. Above it, `kotlin/core-android` wraps our offline runtimes — TFLite YOLOv8/YOLOE-26n, EfficientDet-Lite0/Lite2, MiDaS-small depth, ML Kit Chinese/Latin OCR, MediaPipe finger-pointing, wake-word listening, and HKUST GenAI HTTP calls. All four device adapters — **Simulator, Rokid, RayNeo, and INMO** — implement the same `GlassesClient` contract. So `BlindHelperEntry` never talks to vendor APIs directly. For zero-VPN Hong Kong operation, cloud calls hit HKUST GenAI directly, while safety-critical obstacle detection stays completely on-device."

---

### `1:45–3:00` · Live Demo Walkthrough of Blind Helper *(Speaker: CHAU Sai Fung)*

- **Stage Cue:** Hold test device facing a prepared desk prop (water bottle, bilingual HK menu/price tag, mock HKD note, corridor banner). Keep volume clearly audible or mirror preview on laptop/tablet. Point briefly to **16-Command Grid** in Column 2.
- **Script (~155 words):**
  > "Let's walk through **Blind Helper** live — keeping in mind it's an assistive aid, never a replacement for a cane or guide dog. First, notice the hands-free UX: audio-first connect chime, TalkBack support, hardware Volume shortcuts, and wake phrases like `'Hey Glass'` or `'你好眼鏡'`.
  > **[Trigger 1 — Obstacle Mode (~25 s)]:** When I start Obstacle Mode, our `ObstaclePolicy` filters alerts to genuine hazards and large blocking obstacles — saying simply `'Obstacle'` if uncertain instead of guessing. Every alert — Local TTC, Local spatial, MiDaS Depth, or Cloud JSON (running every 1 s walking with 1.8 s same-direction dedupe) — pins a bright green box with label, confidence, and fused distance. Side passersby fire stereo `'bib-bib'` beacons, and urgent speech cuts in instantly.
  > **[Trigger 2 — HK Localization (~25 s)]:** Next, for daily Hong Kong tasks, our app now toggles instantly between English and Traditional Chinese UI. Smart Hybrid OCR, Find-Object Radar, and Enlarge View run AI-first when online for maximum accuracy with automatic offline fallback. We also have dedicated **Crosswalk**, **HKD Banknote / Octopus**, and **Expiry / Medicine** modes outputting natural HK Cantonese.
  > **[Trigger 3 — Enlarge View (~15 s)]:** Finally, **Enlarge View** crops what I ask for — or point at — with 2.2× progressive upscaling and low-vision filters like Yellow on Black."
- **Contingency Rule:** If Wi-Fi drops or live audio gets noisy in LTK, switch immediately to **Demo Mode / cached `test_photo.jpg` / pre-recorded 45 s clip** on laptop and point to **Screenshots 1–4** in Column 3.

---

### `3:00–4:15` · Benchmarks & Engineering Wins *(Speaker: FONG Ka Po)*

- **Stage Cue:** Step to Column 3. Point to **Table A** → **Table B** → **Gold OV70 Callout Box**.
- **Script (~170 words):**
  > "Every engineering choice is backed by data. First, we ran **60 Vision AI calls across 6 models** on HKUST GenAI. **`gemini-2.5-flash-lite`** averaged **1,537 milliseconds** with natural HK Cantonese and zero price hallucinations — our best default. **`gemini-3.8-flash`** nailed dense two-column menus at **7,088 milliseconds**, while `gemini-2.5-flash` truncated both menu runs due to hidden thinking tokens. Critically, `gpt-4o-mini` and local `qwen-vl` **fabricated menu prices** — proving why we never rely on `qwen-vl` for OCR.
  > Second, we benchmarked **all 7 on-device detectors across 3 HKUST walking clips** — **398 frames per mode, zero errors** — alongside 12 live-stream FPS runs on our `x86_64` emulator. **OV70** led indoor accuracy at **40.0% stable path-blocked F1**, **87.2% person recall**, **44.4% chair recall**, and the only non-zero door recall — while our tensor-layout fix lifted live OV70 alerts from **0 to 14 urgent and 18 side beacons** at **2.13 FPS**. **Lite0** was our fastest semantic COCO detector at **55.6 ms**, whereas **ML Kit** hit **21.3 ms** with zero semantic class recall. Floor-calibrated metric depth stayed valid on **93.8% to 98.6%** of frames, cutting `Lite0` distance jitter by **71%** and `OV70` false alarms by **8 percentage points**. We also fixed ART's 65K limit, stop-time `SIGSEGV`, and `1–2 s` CameraX freezes."

---

### `4:15–5:00` · Phase C Roadmap & Closing *(Speaker: FONG Ka Po)*

- **Stage Cue:** Point to **Next Steps (Phase C)** in Column 3 → **Footer**. All three team members step forward slightly for Q&A.
- **Script (~95 words):**
  > "Looking ahead to Phase C, our software foundation is complete — 16 commands, 4 wired adapters, and a passing unit-test suite. Next, we have four concrete goals before the final showcase: first, deploy and debug **physical Rokid, RayNeo, and INMO glasses** over real BLE/Wi-Fi links; second, re-run obstacle benchmarks on **physical `arm64-v8a` phones** to replace emulator CPU timings; third, collect a **custom HKUST campus dataset** of stairs, glass doors, and wet-floor signs; and fourth, run **structured volunteer evaluations** measuring latency CDF, false alarms, and Cantonese usability. Thank you — we're happy to take your questions!"

---

## Part 3: Top 8 Examiner Q&A Prep

*Keep spoken answers under **25–30 seconds** each. Point to the relevant poster block when answering.*

### Q1. How portable is this across physical smart glasses (Rokid, RayNeo, INMO)?
- **Short Answer:** All core logic lives in `kotlin/core` and `kotlin/core-android`, and `BlindHelperEntry` speaks strictly to the `GlassesClient` interface. All 4 adapters (`Simulator`, `Rokid`, `RayNeo`, `INMO`) already override `ocrExtract`, `detectorExtraction`, and `estimateDepth` with safe default implementations. Moving to physical glasses mainly validates transport specifics — BLE/Wi-Fi camera bandwidth, `photo-fallback` vs streaming, temple gestures, and open-ear speaker routing — without rewriting app features.

### Q2. Is offline obstacle detection actually fast and safe enough for walking?
- **Short Answer:** Offline mode is dramatically safer than cloud-only (`~0.5–1.0 checks/s` with network dependency). On an **`x86_64` debug emulator CPU** (no mobile NPU/GPU), `Lite0` already runs at **3.40 FPS (113.7 ms)** and `OV70` at **2.13 FPS (404.7 ms)** with zero errors, async MiDaS depth, stereo side beacons, TTC closing-speed alerts, and drop-off warnings. We explicitly flag the emulator caveat and will benchmark physical `arm64-v8a` hardware next — and our app enforces clearly that it **augments, never replaces, a white cane or guide dog**.

### Q3. How accurate is Hong Kong Cantonese (voice input, TTS, OCR, and Vision AI)?
- **Short Answer:** We treat Cantonese as first-class across the full loop: STT uses `yue-Hant-HK`, TTS selects local `yue-hk-x-yud-local` / `yue-HK` (falling back gracefully to `zh-TW`/`zh` if voice data is missing), and OCR pairs ML Kit `zh+en` with Smart Hybrid escalation. In our 60-call benchmark, `gemini-2.5-flash-lite` delivered very natural HK Cantonese with zero price hallucinations, while `gemini-3.8-flash` achieved the best dense bilingual menu accuracy.

### Q4. Why use HKUST GenAI API instead of calling Google Gemini directly with a VPN?
- **Short Answer:** Direct Google AI Studio Gemini API access is region-blocked in Hong Kong, and requiring visually impaired users to maintain a VPN breaks reliability, latency, and accessibility. HKUST GenAI (`hkust.azure-api.net`) works natively in Hong Kong with **zero VPN**, exposes an OpenAI-compatible interface letting us benchmark Gemini, OpenAI, and Qwen from one `VisionAiClient`, uses automatic `api-key` auth, and provides a free HKD 8/month student quota.

### Q5. What are the limitations of MiDaS-small monocular depth?
- **Short Answer:** MiDaS-small outputs *relative inverse depth*, not calibrated metric LiDAR distance, so glass doors, uniform walls, and camera pitch can skew raw values. We solve the scale ambiguity with **floor-plane geometric calibration (`DepthCalibrator`)**, valid on **93.8%–98.6%** of frames across our 3 campus videos, plus **fused ground-contact + box-depth + FOV-aware pinhole** distance estimation, **consistent meter-based `CLOSE`/`NEAR`/`FAR` levels**, and honest `0.5 m` rounding (suppressing numbers above `3.25 m` or when a huge box contradicts far metres).

### Q9. Does the accelerometer/pitch calibration work on smart glasses?
- **Short Answer:** Yes via `DeviceCapabilities.motionSensorLocation`: for **on-glasses Android OS adapters** (`RayNeo` and `INMO` runtime) and live phone camera (`Simulator`), the host accelerometer shares a rigid frame with the camera (`HOST_DEVICE`), so gravity pitch and stillness power-saver run automatically with a configurable mount tilt offset. For **phone-tethered glasses** (`Rokid`, whose CXR SDK doesn't expose raw IMU) and **video playback**, it reports `NONE` — disabling the wrong phone-desk sensor and using an auto-searched `10°–12° ± 12°` floor-plane pitch prior instead.

### Q6. When should users pick `OV70` (`High Accuracy`) vs `Lite0` (`Fast`)?
- **Short Answer:** It is a clear speed-vs-semantics tradeoff. Choose **`Fast (Lite0 INT8 + Depth)`** on CPU-constrained hardware when reaction speed matters most (**3.40 FPS, 113.7 ms**, basic COCO labels). Choose **`High Accuracy (OV70 320px + Depth)`** when **indoor and transit semantics** matter most (**2.13 FPS, 404.7 ms**, **14 urgent + 18 side beacons**): it recognizes **`closed door`, `escalator`, `shelf`, and `traffic sign`**, whereas COCO mislabels them as `refrigerator`, `train`, or `surfboard` — and `ML Kit` emits generic `object` labels (`36` across 3 videos).

### Q7. How do you handle user privacy and API key security?
- **Short Answer:** First, **zero API keys or secrets are committed to git** — `SettingsManager` stores user-supplied keys locally in Android `SharedPreferences` at runtime, and test photos are gitignored (`benchmarks/images/*`). Second, **Obstacle Mode, Find-Object local tracking, wake-word matching, and ML Kit OCR run on-device** with zero frames leaving the device unless the user explicitly invokes a cloud feature, enables Hybrid OCR escalation, or triggers the 6 s Find-Object cloud fallback.

### Q8. What is your volunteer testing and evaluation plan for Phase C?
- **Short Answer:** After deploying on physical glasses and `arm64-v8a` phones, we plan supervised, consent-based sessions (starting with sighted/blindfolded HKUST volunteers in controlled indoor corridors, expanding toward NGO low-vision participants if scheduling and ethics review allow). Tasks cover corridor obstacle traversal, menu/price reading, HKD/Octopus checks, and targeted 2.2× enlarge. Metrics combine **objective** (end-to-end latency CDF, false-alarm/miss rates, TTC lead time, task completion) and **subjective** (Cantonese naturalness, audio clutter, SUS score).

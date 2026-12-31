# Blind Helper — Progress & Next Steps

> **Last updated:** 2027-01-01 (verified against the current Blind Helper codebase)  
> **Project:** HKUST ECE Final Year Project (**MZ02**) — *xg.glass: Unified Smart Glasses Development SDK*  
> **Reference app:** Blind Helper (`samples/blind-helper/`)  
> **Supervisor:** Prof. Zili Meng (`zilim@ust.hk`)  
> **System proposal:** [`blind-helper-proposal.md`](blind-helper-proposal.md)  
> **SDK vision-assist API:** [`vision-assist-sdk-api.md`](vision-assist-sdk-api.md)  
> **Teammate guide:** [`../samples/blind-helper/TEAM_GUIDE.md`](../samples/blind-helper/TEAM_GUIDE.md)

> **Document remark:** This file replaces `samples/blind-helper/PROGRESS.md`. The old
> line-by-line, file-by-file changelog was intentionally removed to keep the doc readable; commit
> history and `samples/blind-helper/docs/CHANGELOG_2026-12-28_GUIDE.md` retain the detailed record.

## 1. Key Deadlines

| Date | Deliverable |
|---|---|
| **13 Jan 2027, 23:59** | Progress report (Canvas + FYPMS) and mid-term poster (FYPMS) |
| **25 Jan 2027** | Poster stands set up (LTK & LTJ communal area) |
| **27 Jan 2027, before 1:00 PM** | Print & mount poster (up to HKD 200 reimbursed) |
| **27 Jan 2027, 1:45 PM** | Mid-term Progress Day registration & ~5-minute pitch (2:00–5:30 PM, LTK) |

## 2. Current Status

Blind Helper is a bilingual (English / Hong Kong Cantonese) vision-assist Android app built on
the shared xg.glass SDK. It combines on-device vision models with optional vision AI:

- **On-device:** EfficientDet-Lite0/Lite2 INT8, 70-class open-vocab YOLOE-26n, YOLOv8n,
  **YOLO11n INT8**, **MediaPipe SSD-MobileNet-V2 FP16**, ML Kit object detection, MiDaS-small
  monocular depth, MediaPipe hand landmarks, ML Kit OCR. Detector/depth share a short-lived
  decoded-frame cache; obstacle modes are selectable in Settings (see §4 model table).
- **Cloud (optional):** HKUST GenAI OpenAI-compatible endpoint (default
  `gemini-2.5-flash-lite`), with automatic offline fallback. **Never commit API keys.**
- **UI:** full-screen camera launcher (`CameraAssistActivity`), Settings (`SettingsActivity`),
  and Debug/tools page (`MainActivity`) with Material 3 theme, landscape layouts, hardware zoom,
  live detection boxes, and a safety disclaimer.

### Commands (16 total)

| Group | Commands |
|---|---|
| Core | `speak_welcome`, `describe_scene`, `read_text`, `enlarge_view`, `ask_voice` |
| Navigation & safety | `obstacle_start`, `obstacle_stop`, `find_object`, `check_crosswalk` |
| Daily life | `check_currency`, `check_expiry`, `identify_item` |
| Voice & playback | `toggle_wake_word`, `retry_last`, `repeat_last`, `stop_audio` |

Key behaviors:

- **Obstacle Mode:** 5 plain directions (`left / front left / front / front right / right`),
  calibrated metric distance, async MiDaS depth, drop-off detection, TTC approach alerts,
  automatic fork detection (local depth + cloud JSON; no settings toggle or manual command yet),
  stereo side beacons, haptics, stillness power-saver, auto-offline fallback, and frame-synced
  green detection boxes.
- **Read Text:** hybrid offline ML Kit (`zh+en`) with Vision AI upgrade for dense text or
  suspicious prices.
- **Enlarge View:** voice-targeted or finger-pointing crop/upscale with 5 low-vision filters.
- **Hands-free:** wake word (`IDLE_PASSIVE` energy gate), glasses gestures, hardware
  volume/headset shortcuts, earcons, configurable speech rate/verbosity/voice gender.
- **Settings:** single `SettingsManager` source of truth for AI/OCR/detection model (speed/accuracy
  combined)/hybrid cloud toggle/sensitivity, language, theme, camera geometry, wake word,
  accessibility, safety, and power options.

## 3. Code Map

| Area | Location |
|---|---|
| App commands / obstacle & find loops / prompts | `samples/blind-helper/xgglass_app_logic/.../BlindHelperEntry.kt` |
| Camera launcher UI, settings/debug UI, theme and strings | `samples/blind-helper/app/src/main/java/com/example/xgglassapp/` |
| Simulator test-photo store & obstacle evaluator | `samples/blind-helper/xgglass_app_logic/.../TestPhotoStore.kt`, `ObstacleEvalRunner.kt` |
| Shared vision-assist SDK APIs | `kotlin/core/`, `kotlin/core-android/` (see [`vision-assist-sdk-api.md`](vision-assist-sdk-api.md)) |
| Simulator/device adapters | `devices/device-simulator/`, `device-rokid/`, `device-rayneo-runtime/`, `device-inmo-runtime/` |
| Benchmarks & results | `samples/blind-helper/benchmarks/` |
| FYP report/poster drafts | `samples/blind-helper/docs/` |

**2027-01-01 cleanup:** `LanguageHelper` and duplicated preview/overlay/narration helpers were
moved into the SDK (`AssistLanguage`, `ObstacleNarration`, `DetectionModelSelector`,
`AndroidImageProcessor.decodeSampledBitmap`, `AndroidDetectionOverlay`, etc.); the app logic and
UI now consume those shared APIs. See [`vision-assist-sdk-api.md`](vision-assist-sdk-api.md).

## 4. Verification & Measured Results

### Automated checks (latest run, JDK 21)

- `:core:testAndroidHostTest` — **104 passed**
- `:core-android:testDebugUnitTest` — **22 passed**
- `:xgglass_app_logic:testDebugUnitTest` — **11 passed**
- `:app:compileDebugKotlin` — **successful** (sample build also compiled the composite
  `device-simulator` and `device-rokid` modules)
- `:app:assembleDebug` — **successful** (arm64-v8a / armeabi-v7a / x86_64 debug APKs)
- `:device-simulator:compileDebugKotlin` / `:device-simulator:testDebugUnitTest` — **successful**
- The earlier full device-adapter compile/test matrix and CLI tests (`132 passed, 2 skipped`)
  were green before the 2027-01-01 SDK helper extraction; **rerun the full matrix before
  release** since RayNeo/INMO/Even/Omi adapters were not all rebuilt in the latest cleanup.

### Vision AI benchmark (6 models, 60 calls via HKUST GenAI)

Harness: `samples/blind-helper/benchmarks/run_model_benchmark.py`. Full data:
`samples/blind-helper/benchmarks/results/benchmark_summary.md`.

| Model | Avg latency | Obstacle (`obstacle_yue`) | Menu OCR | Verdict |
|---|---:|---:|---|---|
| **`gemini-2.5-flash-lite`** | **1537 ms** | 1254 ms (`SAFE`) | **1785 ms** — accurate prices, 0 hallucinations | Best overall default |
| `gemini-3.8-flash` | 5792 ms | 4730 ms (`SAFE`) | 7088 ms — best accuracy, both columns | Best for dense OCR; too slow for live walking |
| `gemini-2.5-flash` | 3444 ms | 1557 ms (`SAFE`) | Truncated both runs (`1020/1024` thinking tokens) | Needs `max_tokens >= 2048` |
| `gpt-4.1-mini` | 2297 ms | 1470 ms (`SAFE`) | 2696 ms — occasional price/dish errors | Decent backup |
| `gpt-4o-mini` | 2864 ms | 2534 ms (`SAFE`) | Fabricated prices; high token usage | Not recommended |
| `qwen-vl` (HKUST local) | **516 ms** | **117 ms** (`SAFE`) | Fabricated prices | Fast for obstacle checks; never for OCR |
| `deepseek/deepseek-v4-flash` | — | — | HTTP 404 (no image input) | Text-only on this endpoint |

**Key takeaways:** `gemini-2.5-flash-lite` is the default for speed + natural Cantonese + low
hallucination; on-device ML Kit handles fast offline OCR; never trust cloud OCR for
safety-sensitive prices/dates without "unreadable → do not guess" rules.

### Obstacle Mode performance (3 campus-style videos, emulator)

Full data: `samples/blind-helper/benchmarks/results/obstacle_benchmark_summary.md`.

| Mode | Avg FPS | Avg local ms | Urgent | Side beacons |
|---|---:|---:|---:|---:|
| Fast (Lite0 + Depth) | **3.40** | 113.7 | 8 | 12 |
| Balanced (Lite2 + Depth) | 2.50 | 343.3 | 7 | 8 |
| High Accuracy (70-class OV + Depth) | 2.13 | 404.7 | **14** | **18** |
| ML Kit + Depth | 3.13 | **81.3** | 14 | 25 |

### Obstacle accuracy (Phase 0 + Phase 1, 200 labeled frames)

Reports: `samples/blind-helper/benchmarks/results/obstacle_accuracy_baseline_vs_after2.md`.

| Mode | Metric | Baseline | After2 |
|---|---|---:|---:|
| `high_accuracy` | Path-blocked F1 | 33.1% | **37.9%** |
| `high_accuracy` | Path-blocked precision | 27.3% | **33.3%** |
| `high_accuracy` | True wall recall / side-surface hits | 0.0% (0/11) / 1/11 | 9.1% (1/11) / **4/11** |
| `high_accuracy` | False-alert rate (clear) | 37.3% | **29.3%** |
| `fast_depth` | Distance jitter (median `|Δd|`) | 0.173 m | **0.051 m** |
| Both | Floor calibration valid rate | — | **93.8%–98.6%** |

**Remaining accuracy gaps:** stairs/curbs/glass doors are still weak classes; transparent glass
door recall stays low; narrow-corridor pitch search can hit the range limit; real arm64 phone
benchmarks are still needed.

### On-device model options (2027-01-01, selectable in Settings)

All on-device models can now be selected directly in **Settings → Detection Model**; the old
separate Performance Mode was merged into this model selection (each model defines its own
depth cadence/speed profile, and legacy `perf_mode` + `hybrid` migrate to a concrete model).
**Hybrid cloud AI assist is an independent toggle** (`blind_helper_hybrid_cloud`) that runs cloud
Vision AI in parallel with whichever local model is selected, rather than being a model choice
tied to YOLOv8n. For **HKUST indoor** testing (doors, glass doors, pillars, walls, people,
chairs/tables), use a detector + depth combination: COCO models cover people/furniture but have
no `wall`/`pillar`/`door` classes; `ov70` and MiDaS depth/wall rule cover those hazards.

| Setting token | Model / asset | Size | Classes | Runtime input | Why / where to use |
|---|---|---:|---|---|---|
| `ov70` | YOLOE-26n 70-class blind-nav (`blind_nav_ov.tflite` + labels) | 10.5 MB | 70 HK-navigation classes (door, glass door, closed door, pillar, stairs, escalator, lift, railing, turnstile, person, chair, desk, shelf…) | 320×320 FP16/FP32 | **Best first choice for HKUST indoor obstacles** (door/pillar/stairs semantics); slower than Lite0 on CPU. |
| `yolo11n` | YOLO11n INT8 (Arm-optimized LiteRT export, `yolo11n_int8.tflite`) | 4.4 MB | 80 COCO (person, chair, dining table, backpack, suitcase, tv, laptop…) | 640×640 NCHW INT8 | **New fast COCO detector** — newer head, higher COCO mAP than YOLOv8n (~38.8 vs ~37.3), quantized; good for glasses/general phones. No wall/pillar labels → pair with depth/ov70. |
| `ssd_mobilenet_v2` | MediaPipe SSD-MobileNetV2 FP16 (`ssd_mobilenet_v2_float16.tflite` + 196 KB anchors) | 5.9 MB | 80 COCO (90 slots, background at 0) | 256×256 FP32, raw 2-output SSD (anchor decode + NMS in `SsdPostProcessor.decodeRawSsd`) | **Ultra-light official Google baseline** for low-power glasses; faster/lighter architecture than Lite0 on paper but lower accuracy, useful for benchmarking/decode validation. |
| `lite0` | EfficientDet-Lite0 INT8 | 4.4 MB | 80 COCO | 320×320 UINT8 | Fastest established baseline (~29 ms CPU on Pixel 6); default Fast tier / offline fallback. |
| `lite2` | EfficientDet-Lite2 INT8 | 7.2 MB | 80 COCO | 448×448 UINT8 | Balanced COCO accuracy vs speed on stronger devices. |
| `yolo` | YOLOv8n FP16 | 6.1 MB | 80 COCO | 640×640 FP32 | Legacy COCO YOLO baseline / Hybrid default. |
| `mlkit` | Google ML Kit object detection | — | Generic 5 coarse categories | 640px bitmap | Lowest setup/latency fallback, but labels are generic (`object`, `fashion good`). |
| `ai` | Cloud Vision AI (optional) | — | open text | JPEG | Online context/VLM; keep offline fallback enabled. |

Model provenance/licences: `yolo11n_int8.tflite` is the Arm-optimized LiteRT export of
Ultralytics YOLO11n (`Arm/yolo11n-int8-litert-vivo-x300`, AGPL-3.0, 38.84% COCO mAP@0.5:0.95,
22.3 ms p50 on vivo X300); `ssd_mobilenet_v2_float16.tflite` and its anchors extracted from
its `DETECTOR_METADATA` are Google MediaPipe official artifacts (Apache-2.0). Verify
redistribution/licence terms before public release.

**Benchmarking method & commands:** see
[`samples/blind-helper/benchmarks/MODEL_BENCHMARK_METHOD.md`](../samples/blind-helper/benchmarks/MODEL_BENCHMARK_METHOD.md).
Quick cross-model run: `benchmark_models.py --tag hkust_models --modes ov70,yolo11n,ssd_mobilenet_v2,lite0,lite2,yolo,mlkit --score`
(wraps `run_obstacle_eval.py` and writes `model_benchmark_<tag>.md` + `.csv`); live FPS/alerts:
`run_obstacle_benchmark.py --modes high_accuracy,yolo11n,ssd_mobilenet_v2,fast_depth,balanced,mlkit`.
Both record per-stage timings (`detTimings`/`depthTimings`, `trackerMs`, `totalMs`) and the live
summary logs stage averages; `ObstacleEvalRunner` clears the frame decode cache before each model
so decode cost is comparable.

### On-device model benchmark — 3 HKUST walking clips (2027-01-01, emulator)

- **Inputs:** `x_UO_YQAD_k` (71.2 s), `L_w5Dc2m5XI` (63.2 s), `oL5bVJVoNMQ` (63.8 s),
  1280×720 smartphone videos; 398 sampled frames/mode (500 ms steps), 0 detector errors.
- **Device/build:** `emulator-5554`, x86_64 debug APK (CPU XNNPACK, no mobile NPU/GPU), offline
  (`hybridCloud=false`), same clean frame set for every model.
- **Artifacts:** [`model_benchmark_hkust_emulator.csv`](../samples/blind-helper/benchmarks/results/model_benchmark_hkust_emulator.csv)
  (merged latency + accuracy), `model_benchmark_hkust_emulator.md`, `obstacle_accuracy_hkust_emulator.md`,
  and raw per-frame JSONL under `benchmarks/results/eval_hkust_emulator/`.

| Mode | Det avg / p95 (ms) | Infer (ms) | Depth avg (ms) | Total avg (ms) | Path Prec | Path Rec | Path F1 (raw/stable) | Person Rec | Door Rec | Chair Rec | FA Rate (clear) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| `ov70` | 96.5 / 119 | 83.2 | 92.9 | 205.5 | 33.3% | 46.0% | 38.7% / **40.0%** | **87.2%** | **3.8%** | 33.3% / **44.4%** | 30.7% / 28.0% |
| `mlkit` | **21.3 / 29** | 19.6 | 92.2 | **129.6** | 29.7% | 38.0% | 33.3% / 33.3% | 0.0% | 0.0% | 0.0% | 30.0% |
| `yolo` | 155.6 / 161 | 104.8 | 91.8 | 263.5 | 27.9% | 34.0% | 30.6% / 30.9% | **92.3%** | 0.0% | 22.2% | 29.3% |
| `lite0` | 55.6 / 57 | 44.3 | 91.7 | 163.6 | 23.7% | 28.0% | 25.7% | 76.9% | 0.0% | 22.2% | 30.0% |
| `ssd_mobilenet_v2` | 78.1 / 82 | 24.7 | 92.0 | 186.0 | 22.4% | 26.0% | 24.1% | 89.7% | 0.0% | 22.2% | 30.0% |
| `lite2` | 147.3 / 150 | 131.7 | 91.8 | 256.2 | 21.1% | 24.0% | 22.4% | 76.9% | 0.0% | 22.2% | 30.0% |
| `yolo11n` | 211.3 / 219 | 133.6 | 92.0 | 321.6 | 20.8% | 22.0% | 21.4% | 89.7% | 0.0% | 22.2% | 28.0% |

**Findings:** `ov70` is the best accuracy profile on HKUST indoor clips (F1 38.7–40.0%, best
person/door/chair recall) at moderate CPU cost; `lite0` is the fastest semantic COCO detector
(55.6 ms detect, 163.6 ms full pipeline) and best value among Lite models; `ssd_mobilenet_v2`
has strong person recall (89.7%) but 29.4 ms postprocess/anchor-decode overhead and lower F1;
`mlkit` is fastest overall (21.3 ms detect) but produces generic labels with zero semantic
person/door/chair recall (its F1 comes only from depth/policy alerts); `yolo11n` was slower than
expected on x86_64 emulator (67 ms preprocess + 134 ms inference) and lower accuracy on this
subset. All modes kept ~96% floor-calibration validity; false-alert rate stayed ~28–31% on the
`agent-draft` labels (needs spell-checking/relabeling). Emulator numbers are relative only —
really needed: rerun `benchmark_models.py` on the arm64 phone with the same 3 clips.

## 5. MZ02 FYP Proposal Tracker

| Task | Owner | Status | Notes |
|---|---|---|---|
| **1.1** Activation, input & pre-processing | CHAU Sai Fung | Done | CameraX streaming, gestures, speech recognizer, passive wake-word gate, hand pointing, capture quality/retry, JPEG compression in SDK. |
| **1.2** AI models | FONG Ka Po | Done | `VisionAiClient`, OCR engine, detection engine (YOLO/OV70/Lite0/Lite2/ML Kit/Hybrid), depth, TTC, object locator, intent parser. |
| **1.3** Post-processing & outputs | CHEUNG Chin Ho | Done | Multilingual TTS, spatial audio/earcons, low-vision filters/upscale, spatial math, haptics, stop/interrupt. |
| **2.1** Build app skeleton | CHEUNG Chin Ho | Done | Blind Helper app, single `SettingsManager`, settings/debug/camera pages, safety notices, test photo picker. |
| **2.2** Implement functions | CHAU Sai Fung | Done | All 14 commands, gestures, volume shortcuts, wake word, offline fallback, retry/sensitivity, demo mode. |
| **2.3** Debug | FONG Ka Po | Partial | Unit tests + emulator smoke clean; still need real-phone and physical glasses testing. |
| **3.1–3.3** AI eval, UX & edge cases | All | Partial | Vision AI benchmark complete; need real-phone/emulator obstacle FPS checks on device, campus dataset, user evaluation. |
| **4.1–4.3** SDK docs | All | Partial | Core API docs + Blind Helper docs consolidated; final report/demo/docs polish remains. |

## 6. Next Steps

### Before 13 Jan 2027 (Progress Report & Poster)

- [ ] Real-phone (`arm64-v8a`) obstacle benchmarks: Fast / Balanced / High Accuracy / ML Kit
  FPS, latency, accuracy.
- [ ] Record a custom HKUST campus dataset (stairs, escalators, curbs, blocked walkways,
  glass/closed doors, signs, menus, banknotes, medicine labels) and rerun benchmarks.
- [ ] End-to-end real-phone checks: wake word, volume shortcuts, earcons, TTC, drop-off,
  power-saver, Find Object, crosswalk, currency, expiry.
- [ ] Finalize report and poster from the existing drafts in `samples/blind-helper/docs/`,
  including benchmark tables and architecture diagram.
- [ ] Print/mount poster and prepare the 5-minute pitch.

### Obstacle performance, accuracy & forks — code audit (2027-01-01)

Goal: make Obstacle Mode faster/smoother on low-power phones and glasses, reduce false alerts
while raising recall on real hazards, and keep the fork heads-up honest and optional.

| Phase | Status | Done in code | Still to do |
|---|---|---|---|
| **P0 — Measure first** | ✅ Done | Added `StageTimings` to `DetectionResult`/`DepthEstimate` (decode/preprocess/inference/postprocess) in YOLO, Lite/SSD, ML Kit, and depth; obstacle summary logs averages for detect stages, tracker, depth stages, preview, and cloud; `ObstacleEvalRunner` JSONL records `detTimings`, `depthTimings`, `trackerMs`, `totalMs`; unit tests cover selector/raw-SSD decode; 3-clip 7-model emulator benchmark recorded (CSV/MD in §4). | Pull one real-phone (`arm64-v8a`) run to record absolute stage numbers in the report. |
| **P1 — Cut per-frame work** | 🟡 Mostly done | Shared `AndroidFrameDecodeCache` (4 s, 2-entry, ref-counted lease, 640 px upright) lets detector/depth/ML Kit reuse one JPEG decode/EXIF rotation; `DetectionResult.frameWidth/frameHeight` removes per-frame bounds decode in `stabilizeObstacleItems()`; reusable output buffers/arrays/tensors in YOLO/Lite/SSD; `AndroidImageProcessor.decodeSampledBitmap` reuses cached frames when present; depth keyframe cadence and preview throttling unchanged. | Obstacle stream remains `640×480`; live preview stream still decodes its own frames (only shared when the same frame array is cached); further hot-loop allocation reductions in tracker/policy; keep preview overlay fully off the inference path (already separate job) and profile on arm64. |
| **P2 — Adaptive scheduling & budget** | 🟡 Partial | Depth is async on keyframes and halves cadence while stationary; cloud runs `1.0 s` walking / `3.5 s` stationary with `1.8 s` same-direction local dedupe; auto-offline fallback after 2 cloud errors. | Cloud is still time-driven (not gated on empty/low-confidence frames); no explicit thread/delegate budget (YOLO uses 3 XNNPACK threads, Lite 2–4, depth 2; no NNAPI/GPU delegate fallback); `AndroidObjectDetector.init()` eagerly initializes all on-device models instead of only the selected mode. |
| **P3 — Accuracy** | 🟡 Partial | Floor-plane `DepthCalibrator` + 32×32 metric grid, geometry-aware ground/depth/pinhole fusion, `ObstacleTracker` voting/smoothing, calibrated wall rule, drop-off heuristic, door-priority/fridge suppression, motion-source gating. | Replace centre-box heuristics with a walking-corridor polygon + lateral offset; harden `DepthCalibrator` (reject stairs/curb rows, pitch/horizon sanity); improve stairs/curbs/glass doors; detector fine-tune/cascade; tune hysteresis/per-class thresholds; expand/correct ground-truth dataset. |
| **P4 — Fork / split-road** | ✅ Implemented (audited 2027-01-01; needs validation) | `ForkDetector` over metric grid (≥2 consecutive depth frames, reset on depth failure/urgent hazard); cloud VLM `fork`/`branches`/`fork_conf` parsing (≥0.6 confidence, string or array branches); cautious EN/Cantonese LOW-priority speech (never interrupts urgent alerts; retries next frame if speech busy) + left/right/centre stereo beacons; quiet/haptic-only mode support; 20 s cooldown; suppresses immediate "Path clear"/safe display for 3.5 s after fork and near cloud warnings; suppressed under urgent hazards; tests in `ForkDetectorTest` + `VisionAssistCoreTest`. | Validate thresholds on real fork/junction clips; add optional Settings toggle; add manual `check_fork` intent/command if desired (no `KEY_FORK`, `check_fork`, or fork settings UI exists yet). |
| **Real-device validation** | ❌ Pending | Emulator (`x86_64` debug) benchmarks and on-device accuracy runs complete. | Physical `arm64-v8a` phone and glasses runs (CPU/GPU/NPU delegate profiling, camera latency, real forks/stairs/glass doors). |

### Hardware & evaluation (Feb 2027+)

- [ ] Deploy/test on assigned physical glasses (Rokid / RayNeo / INMO): BLE/Wi-Fi pairing,
  camera latency, streaming vs photo fallback, speaker clarity, temple gestures.
- [ ] Structured user evaluation (latency/accuracy CDF, usability with blindfolded volunteers or
  NGO partners).
- [ ] Final report, demo video, and SDK docs review.

## 7. Milestones (Condensed)

- **2026-12-24 → 12-27:** App moved into `samples/blind-helper/`, single `SettingsManager`,
  multilingual TTS/speech recognition, HKUST GenAI integration, OCR/detection engines moved into
  SDK, hybrid on-device + cloud pipeline.
- **2026-12-27 → 12-28:** Core SDK migration complete: offline TFLite models (Lite0/Lite2/
  OV70/YOLOv8n/MiDaS), spatial audio/beacons, object locator/finger pointing, wake word,
  low-vision filters, TTC/drop-off/power-saver/offline fallback, HK daily modes (14 commands at
  that point; later expanded to 16 with `identify_item` and `repeat_last`).
- **2026-12-31:** Obstacle accuracy Phase 0+1: frame-accurate evaluation harness, floor-plane
  depth calibration, compact metric grid, tracker voting/smoothing, motion-source gating, and
  wall-detection refinements.
- **2027-01-01:** Camera-page refresh/settings/debug rework, landscape layouts, hardware zoom,
  live obstacle boxes, Material 3 theme, voice gender, unified UI/speech language, fork
  detection, passive wake-word gate, full-screen camera launcher, SDK helper extraction/cleanup
  (`AssistLanguage`, `ObstacleNarration`, `ModelSelector`, shared image decode/overlay), and docs
  consolidation into `docs/`.
- **2027-01-01 (P0/P1 + models):** per-stage obstacle profiling (`StageTimings`, summary/eval
  logs), shared ref-counted frame decode cache, reusable detector output buffers, removed
  per-frame JPEG bounds decode, and added selectable YOLO11n INT8 + MediaPipe SSD-MobileNet-V2
  FP16 detectors with raw-SSD anchor/NMS decoding and expanded Settings/benchmark modes.
- **2027-01-01 (hybrid + performance UX):** cloud hybrid assist is now an independent
  parallel toggle (`blind_helper_hybrid_cloud`) for every local model; Performance Mode was
  merged into model selection (profiles/depth cadence derived per model, legacy migration
  preserved); added `benchmark_models.py` + `MODEL_BENCHMARK_METHOD.md` multi-model benchmark
  workflow and per-model fresh-decode eval fairness.
- **2027-01-01 (camera smoothness + debug UI):** removed 1–2 s camera freezes by reusing the
  CameraX binding instead of unbind/rebind on stream size changes, aligning preview/obstacle
  streams to 640×480 at 15 FPS, capping analyzer downscale, pre-releasing preview stream before
  obstacle/find, keeping obstacle frames feeding preview, simplifying preview to a single
  `fitCenter` layer (no crop/cross-fade), and added a debug quick model + hybrid-cloud menu on
  the debug page.
- **2027-01-01 (P4 + benchmark audit):** P4 fork audit fixed LOW-priority/non-interrupting fork
  speech, quiet/haptic mode, safe-announcement suppression after fork, cloud branch array
  parsing, center-branch beacon pan, parent-job decoupling, and depth-failure reset; 3-clip
  7-model benchmark recorded as CSV/Markdown/JSONL in `benchmarks/results/`; final audit verified
  all unit/compile/build checks and documented artifacts.

> **Remark:** Historical measurement details and per-file implementation logs from earlier
> iterations are available in git history and `samples/blind-helper/docs/`.

## 8. Known Pitfalls (Already Fixed — Keep in Mind)

- Always use **JDK 21** for Gradle/AGP; Android Studio's bundled JDK may break the build.
- `xg-glass run --sim --local_video` used to duplicate `buildConfigField` lines — fixed in CLI
  scaffold with regression tests.
- YOLO/OV70 output tensors must be classified by shape before post-processing; the previous
  heuristic routed end-to-end tensors incorrectly and produced zero detections.
- MediaPipe hand landmarker JNI is unavailable on x86_64 emulator APKs — catch `LinkageError`
  and fall back to center crop.
- Keep `BlindHelperEntry` obstacle setup/loop decomposed into helpers; a single large
  `invokeSuspend` can exceed ART's 65K compiler limit.
- Stop/cleanup must await in-flight depth jobs before closing TFLite interpreters.
- `AndroidMultilingualTts.stop()` must complete its engine callback; otherwise speech
  interruption can block the TTS mutex.
- CameraX `unbindAll()` + rebind on stream-size changes causes ~1–2 s camera freezes; keep
  preview/obstacle/find streams aligned (640×480) and reuse the existing binding.
- Fork hints must stay low-priority and respect quiet mode; never let them interrupt urgent
  obstacle speech or be immediately contradicted by "Path clear".
- Never commit API keys, local properties, keystores, or personal test media.

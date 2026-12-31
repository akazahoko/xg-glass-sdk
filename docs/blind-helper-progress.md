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

- **On-device:** EfficientDet-Lite0/Lite2 INT8, 70-class open-vocab YOLOE-26n, YOLOv8n, ML Kit
  object detection, MiDaS-small monocular depth, MediaPipe hand landmarks, ML Kit OCR.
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
- **Settings:** single `SettingsManager` source of truth for AI/OCR/detection/perf/sensitivity,
  language, theme, camera geometry, wake word, accessibility, safety, and power options.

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

- `:core:testAndroidHostTest` — **102 passed**
- `:core-android:testDebugUnitTest` — **22 passed**
- `:xgglass_app_logic:testDebugUnitTest` — **9 passed**
- `:app:compileDebugKotlin` — **successful** (sample build also compiled the composite
  `device-simulator` and `device-rokid` modules)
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
| **P0 — Measure first** | ❌ Not started | Only aggregate `Hybrid obstacle summary` (local/depth/cloud counts, avg ms, urgent). | Add per-stage timing (decode / preprocess / inference / postprocess / tracker / depth / cloud / preview) to summary logs and `ObstacleEvalRunner`. |
| **P1 — Cut per-frame work** | 🟡 Partial | Removed per-frame depth `FloatArray` copy; depth keyframe cadence `1.8 s` fast / `1.5 s` balanced / `1.2 s` high; preview decode throttled (`540 px`, ~11 FPS in Debug; camera page uses `1024 px` max at ~15 FPS / low-power `640×480`). | Obstacle stream is still `640×480`; `stabilizeObstacleItems()` still decodes JPEG bounds every frame; detector/depth/preview still decode the same JPEG separately; remaining hot-loop allocation cleanup; keep preview overlay fully off the inference path. |
| **P2 — Adaptive scheduling & budget** | 🟡 Partial | Depth is async on keyframes and halves cadence while stationary; cloud runs `1.0 s` walking / `3.5 s` stationary with `1.8 s` same-direction local dedupe; auto-offline fallback after 2 cloud errors. | Cloud is still time-driven (not gated on empty/low-confidence frames); no explicit thread/delegate budget (YOLO uses 3 XNNPACK threads, Lite 2–4, depth 2; no NNAPI/GPU delegate fallback); `AndroidObjectDetector.init()` eagerly initializes all on-device models instead of only the selected mode. |
| **P3 — Accuracy** | 🟡 Partial | Floor-plane `DepthCalibrator` + 32×32 metric grid, geometry-aware ground/depth/pinhole fusion, `ObstacleTracker` voting/smoothing, calibrated wall rule, drop-off heuristic, door-priority/fridge suppression, motion-source gating. | Replace centre-box heuristics with a walking-corridor polygon + lateral offset; harden `DepthCalibrator` (reject stairs/curb rows, pitch/horizon sanity); improve stairs/curbs/glass doors; detector fine-tune/cascade; tune hysteresis/per-class thresholds; expand/correct ground-truth dataset. |
| **P4 — Fork / split-road** | ✅ Implemented (needs validation) | `ForkDetector` over metric grid (≥2 consecutive depth frames); cloud VLM `fork`/`branches`/`fork_conf` parsing (≥0.6 confidence); cautious EN/Cantonese speech + left/right stereo beacons; 20 s cooldown; suppressed under urgent hazards; tests in `ForkDetectorTest`. | Validate thresholds on real fork/junction clips; add optional Settings toggle; add manual `check_fork` intent/command if desired (no `KEY_FORK`, `check_fork`, or fork settings UI exists yet). |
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
- Never commit API keys, local properties, keystores, or personal test media.

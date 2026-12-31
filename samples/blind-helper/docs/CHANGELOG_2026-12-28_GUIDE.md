# Blind Helper — 2026-12-28 User & Teammate Instruction Guide

> **Date:** 2026-12-28  
> **Commits covered:** `f19ca27` through `202d051` + 5 eyes-free UX upgrades (uncommitted working tree)  
> **App:** `samples/blind-helper/` (**16 commands**, 8 even 2-column rows)  
> **Safety notice:** *Blind Helper is an assistive aid only and does not replace a white cane, guide dog, or personal awareness.*

This guide explains every feature, fix, setting, voice phrase, hardware shortcut, and tooling update landed on **2026-12-28**, verified directly against the source code.

---

## Quick Overview of Today's 10 Commits

| Commit | Summary |
|---|---|
| `f19ca27` | 5 plain directions, MiDaS + pinhole distance fusion, higher non-AI FPS (`NATIVE` 30 FPS, `Channel.CONFLATED`), streamlined `1.15x` vocals & distance-jitter dedupe |
| `b7a524d` | Stereo `"bib-bib"` side beacons across all modes + live green detection boxes (`<label> <conf>% · <dist>m`) on preview |
| `3a145e7` | Phase B: Safety disclaimer banners, `0.5x–2.0x` sensitivity slider, voice-targeted enlarge (`AndroidObjectLocator`), capture quality check + auto-retry |
| `3138c7d` | Hybrid finger-pointing enlarge (MediaPipe Hand Landmarker + Vision AI pointing fallback) |
| `6b8a8cc` | Hands-free wake word (7 EN + 6 Cantonese phrases), manual Retry / Retake, 5 low-vision enlarge filters + progressive 2-step upscale, live voice sensitivity |
| `477996e` | Group A eyes-free UX: stereo earcons, TTS speech speed (`0.8x–2.0x`), response verbosity, volume/headset shortcuts, audio-first connect cue, TalkBack pass |
| `b1703a2` | Group B safety & power: TTC approaching-speed alerts, drop-off/down-stairs heuristic, stillness power-saver, auto-offline fallback, `SAFETY & POWER` toggles |
| `2e96dd7` | Group C HK & daily modes: Find Object (Radar), Traffic Light / Crosswalk, Banknote / Price Tag, Expiry / Medicine Label (**14 commands**) |
| `a01a31a` | Synced docs & new `docs/vision-assist-sdk-api.md`, CLI `--local_video` `buildConfigField` duplicate fix, 3-video × 4-mode obstacle benchmark harness, ART 65K & TFLite `SIGSEGV` stop fix |
| `202d051` | Fixed YOLO/OV70 output tensor layout misclassification (`YoloPostProcessor.classifyOutputShape()`) and refreshed OV70 3-video benchmarks |

### Where to Find Everything in Settings (`SettingsActivity`)

All settings are stored in SharedPreferences `blind_helper_settings` via `SettingsManager` and mirrored in `BlindHelperEntry.userSettings()`. Tap **Settings** on the main screen, change values, then tap **Save Settings**.

| Setting Key | UI Control / Section | Range / Options | Default |
|---|---|---|---|
| `blind_helper_language` | `AI API` → Language spinner | `en (English)`, `yue (Cantonese)` | `en` |
| `blind_helper_ocr_model` | `AI API` → OCR spinner | `hybrid`, `mlkit-zh`, `mlkit-en`, `vision-ai` | `hybrid` |
| `blind_helper_detection_model` | `DETECTION MODEL` | `hybrid`, `yolo`, `mlkit`, `ai` | `hybrid` |
| `blind_helper_perf_mode` | `PERFORMANCE MODE` | `fast_depth`, `balanced`, `high_accuracy` | `balanced` |
| `blind_helper_obstacle_sensitivity` | `OBSTACLE SENSITIVITY / RANGE` | `0.5` – `2.0` (step `0.1`) | `1.0` |
| `blind_helper_enlarge_filter` | `ENLARGE VIEW FILTER / UPSCALE` | `sharpen`, `normal`, `high_contrast`, `invert`, `yellow_on_black` | `sharpen` |
| `blind_helper_wake_word` | `HANDS-FREE WAKE WORD` | `true` / `false` | `false` |
| `blind_helper_speech_rate` | `ACCESSIBILITY & AUDIO` → `SPEECH SPEED` | `0.8` – `2.0` (step `0.1`) | `1.0` |
| `blind_helper_verbosity` | `ACCESSIBILITY & AUDIO` → `RESPONSE DETAIL` | `brief`, `normal`, `detailed` | `normal` |
| `blind_helper_earcons` | `ACCESSIBILITY & AUDIO` → Audio earcons | `true` / `false` | `true` |
| `blind_helper_volume_shortcuts` | `ACCESSIBILITY & AUDIO` → Hardware button shortcuts | `true` / `false` | `true` |
| `blind_helper_offline_fallback` | `SAFETY & POWER` → Auto-offline fallback | `true` / `false` | `true` |
| `blind_helper_power_saver` | `SAFETY & POWER` → Stillness power-saver | `true` / `false` | `true` |
| `blind_helper_auto_connect` | `ACCESSIBILITY & AUDIO` → Auto-connect on launch | `true` / `false` | `false` |
| `blind_helper_quiet_obstacle` | `SAFETY & POWER` → Quiet / haptic-only obstacle alerts | `true` / `false` | `false` |
| `blind_helper_doc_framing` | `ACCESSIBILITY & AUDIO` → Audio document framing guide | `true` / `false` | `false` |

> **All 16 Main-Screen Command Buttons** (displayed after tapping **Connect**):  
> `Speak Welcome (Test TTS)` · `Describe Scene` · `Read Text` · `Enlarge View (2.2x)` · `Find Object (Radar)` · `Identify Item / Color` · `Ask Question (Voice)` · `Repeat Last Answer` · `Traffic Light / Crosswalk` · `Banknote / Price Tag` · `Expiry / Medicine Label` · `Retry / Retake` · `Toggle Wake Word` · `Start Obstacle Mode` · `Stop Obstacle Mode` · `Stop Speaking`

---

## 1. Obstacle Mode Upgrades

### 1.1 Five Plain Directions + Fused Approximate Distances
- **What it does:** Replaces clock-face directions (`10–2 o'clock`) with 5 plain horizontal sectors and fuses monocular depth with object-height geometry so spoken alerts stay intuitive and accurate:
  - Horizontal sector cutoffs (`SpatialMath.toDirection(centerX)`): `LEFT` (`< 0.18`), `FRONT_LEFT` (`< 0.38`), `FRONT` (`0.38–0.62`), `FRONT_RIGHT` (`<= 0.82`), `RIGHT` (`> 0.82`).
  - Distance fusion (`SpatialMath.estimateDistanceMeters`): combines **60% MiDaS sector depth** + **40% class-height pinhole fallback** (falls back cleanly to whichever source is available; ignores high non-walking items where `bottom < 0.42 && area < 0.25`).
  - Non-AI throughput boost (`f19ca27`): offline obstacle modes request `VideoFrameRateTier.NATIVE` (up to 30 FPS live camera) with `Channel.CONFLATED` zero-polling wakeups, reusable bitmaps/buffers, fast EXIF skip, and XNNPACK 2–4 threads. (Hybrid/cloud uses `VideoFrameRateTier.HIGH`, 15 FPS; devices without streaming fall back to `PhotoQuality.LOW` capture every `30 ms`.)
  - Rounded spoken buckets (`formatApproxDistance`, hidden if `> 3.5 m`):
    - EN: `under 1 meter` (`<= 0.85 m`), `1 meter` (`<= 1.25 m`), `1.5 meters` (`<= 1.75 m`), `2 meters` (`<= 2.4 m`), `3 meters` (`<= 3.5 m`)
    - Cantonese: `1米內`, `1米`, `1.5米`, `2米`, `3米`
- **How to turn on / trigger:**
  - **UI button:** `Start Obstacle Mode` / `Stop Obstacle Mode`
  - **Voice (EN):** `"start obstacle"`, `"obstacle mode"` — stop with `"stop obstacle"`, `"stop warning"`
  - **Voice (Cantonese):** `"開障礙"`, `"障礙物偵測"` — stop with `"停止障礙"`, `"停障礙"`, `"關閉障礙"`
  - **Gesture / Hardware:** Glasses **long-press** (or `Simulate Long-press`), or **Volume Down long-press** (when hardware shortcuts are enabled).
- **Settings & defaults:**
  - `blind_helper_detection_model`: default `hybrid` (`hybrid`, `yolo`, `mlkit`, `ai`)
  - `blind_helper_perf_mode`: default `balanced` (`fast_depth` = Lite0 INT8 + Depth `900 ms`, `balanced` = Lite2 INT8 + Depth `800 ms`, `high_accuracy` = 70-class OV `320 px` + Depth `800 ms`)
- **What you'll hear / feel / see:**
  - Short startup cues: `"Obstacle mode on"` / `"障礙偵測開始"` (offline), `"Hybrid obstacle on"` / `"混合障礙偵測開始"` (hybrid), `"Cloud obstacle on"` / `"雲端障礙偵測開始"` (cloud).
  - Directions: `left` / `front left` / `front` / `front right` / `right` (`左邊` / `左前` / `正前` / `右前` / `右邊`).
  - Clear-path cues: `"Path clear"` / `"前方安全"` on first clear check (~3 s after start), after an obstacle clears, and every ~20 s.
- **How to test it quickly:**
  1. Connect the Simulator, tap **Start Obstacle Mode**, and walk (or feed a local `.mp4` with `--local_video`).
  2. Verify logs print `dir=LEFT|FRONT_LEFT|FRONT|FRONT_RIGHT|RIGHT` and `dist=<x.x>m`, and stop prints `Hybrid obstacle summary (...)`.

### 1.2 Streamlined `1.15x` Vocal Alerts & Distance-Jitter Deduplication
- **What it does:** Shortens obstacle callouts to `<Noun> <dir>, <dist>` (EN) or `<方向><距離>有<物件>` (Cantonese) and speaks urgent alerts at **`1.15x`** multiplier on top of your base speech speed (clamped to `0.8x–2.0x`). Direct Android TTS (`QUEUE_FLUSH`, ~100 ms start) and cached voice/rate reduce binder overhead.
  - Stabilization: `1` frame required for `CLOSE`, `2` frames for `NEAR` and depth alerts (`2500 ms` tracking window).
  - Distance-jitter dedupe: same `<label>-<direction>` waits **`2500 ms`** before repeating *unless* the object moves **`>= 0.5 m` closer**, in which case it re-alerts immediately. Different alerts use a **`1100 ms`** cooldown.
  - Haptics: `URGENT_DOUBLE` when `canTriggerHaptics` is true (or `WARNING` vibration on the phone fallback).
  - Expanded localized nouns cover all 70 curated open-vocab classes (e.g., `escalator` / `扶手電梯`, `glass door` / `玻璃門`, `curb` / `路緣`, `wet floor sign` / `小心地滑牌`).
- **How to turn on / trigger:** Active automatically whenever Obstacle Mode runs.
- **Settings & defaults:** Effective rate = `(blind_helper_speech_rate * 1.15).coerceIn(0.8f, 2.0f)` (default `1.0 * 1.15 = 1.15x`).
- **What you'll hear / feel / see:** Crisp warnings like `"Person front, 1.5 meters"` or `"正前1.5米有人"`, with a warning vibration and `AI RESPONSE` line showing `<ENGINE> (<ms>, <DIR>, <dist>, x=<pct>%): <message>`.
- **How to test it quickly:** Hold a chair or person centered in frame (~1.5 m), verify it does not spam continuously every second, then move closer by ~0.5 m+ and confirm it re-alerts right away.

### 1.3 Stereo `"bib-bib"` Side Beacons (All Modes)
- **What it does:** Plays a constant-power stereo double-beep (`780 Hz` normal / `1080 Hz` urgent, `SpatialAudioPcm.generateDirectionalDoubleBeep`) for side passersby/objects independently of urgent speech alerts across **all** modes (`Fast`, `Balanced`, `High Accuracy`, and `ML Kit`).
  - Trigger rules: side position `cx < 0.35` or `cx > 0.65`, size `area >= 0.06` or `height >= 0.28`, excludes high non-walking items (`bottom < 0.40 && area < 0.25`) and excludes whichever urgent object is currently being spoken.
  - Cooldown: **`1.8 s` per side** (`LEFT` and `RIGHT` tracked independently).
- **How to turn on / trigger:** Always active inside Obstacle Mode (no separate toggle). Use headphones or stereo speakers to hear left/right panning.
- **Settings & defaults:** Fixed `1800 ms` per-side cooldown; uses Android `USAGE_ASSISTANCE_SONIFICATION` so beacons mix cleanly alongside TTS.
- **What you'll hear / feel / see:** Double-beep panned left/right matching object position, plus log line `Side beacon (LEFT|RIGHT, pan=<x>, <label>)`.
- **How to test it quickly:** With stereo headphones/speakers in Obstacle Mode, move an object or person into the far left (`x < 35%`) or far right (`x > 65%`) edge of the camera and verify the panned `"bib-bib"` cue and log entry.

### 1.4 Live Green Detection Boxes on Preview
- **What it does:** Stores frame-synced enriched detections (with fused distance) in `BlindHelperEntry.latestDetections` right before invoking `onCapturedImage`, and `MainActivity.drawDetectionBoxes()` draws `#00E676` green rectangles and dark-green label pills onto `ivPreview`.
- **How to turn on / trigger:** Automatic whenever Obstacle Mode or Find Object (Radar) is running. (Stale overlays older than `1500 ms` are ignored; preview rendering is throttled to ~15 FPS / `66 ms`.)
- **Settings & defaults:** None — always on during live detection.
- **What you'll hear / feel / see:** Bright green bounding boxes labeled **`<label> <conf>% · <dist>m`** (distance shown when valid in `0.2–5.0 m`).
- **How to test it quickly:** Start Obstacle Mode pointing at a person/chair and watch the green box and pill follow the object inside `CAMERA INPUT`.

### 1.5 Obstacle Sensitivity Slider (`0.5x–2.0x`) + Live Voice Sensitivity Changes
- **What it does:** Scales proximity distance thresholds in `SpatialMath`, `DepthAnalyzer`, and `ApproachTracker` (`factor = 1 / sensitivity`). Lower values warn only when very close; higher values warn earlier at longer range. Voice commands apply immediately to `runtimeSensitivityOverride` and persist via `onSettingUpdated`.
- **How to turn on / trigger:**
  - **Settings UI:** `OBSTACLE SENSITIVITY / RANGE` slider (`0.5x`–`2.0x`, `0.1x` steps) → tap **Save Settings**.
  - **Voice (EN → set value):**
    - `"less sensitive"`, `"lower sensitivity"`, `"warn closer"` → **`0.7x`**
    - `"normal sensitivity"`, `"reset sensitivity"`, `"default sensitivity"` → **`1.0x`**
    - `"more sensitive"`, `"higher sensitivity"`, `"warn earlier"` → **`1.5x`**
    - `"sensitive"` (alone) → **`1.25x`**
  - **Voice (Cantonese → set value):**
    - `"唔好咁敏感"`, `"近啲先提"`, `"降低敏感"` → **`0.7x`**
    - `"正常敏感"`, `"重設敏感"` → **`1.0x`**
    - `"敏感啲"`, `"早啲提"`, `"提高敏感"` → **`1.5x`**
    - `"敏感"` (alone) → **`1.25x`**
- **Settings & defaults:** Key `blind_helper_obstacle_sensitivity` · range `0.5`–`2.0` · default `1.0` (`Normal (1.0x)`). Labels: `< 0.9` = `Conservative — closer alerts`, `0.9–1.2` = `Normal`, `> 1.2` = `Sensitive — earlier alerts`. Returning from Settings clears `runtimeSensitivityOverride` so saved slider changes always win.
- **What you'll hear / feel / see:** Voice change speaks `"Obstacle sensitivity set to 1.5x."` / `"障礙靈敏度已調校至 1.5 倍。"`. Stop logs include `sens=<x>x`.
- **How to test it quickly:** Say `"more sensitive"` via **Ask Question (Voice)** (or wake word), verify the spoken confirmation, then reopen Settings to confirm the slider persisted at `1.5x`.

### 1.6 Approaching-Speed TTC Urgent Alerts
- **What it does:** `ApproachTracker` tracks per-object distance baselines across frames (`minDeltaTimeMs = 200 ms`, `maxSampleAgeMs = 1600 ms`, safe at 30 FPS) to estimate closing speed and Time-To-Collision (TTC).
  - Triggers when `closingSpeed >= (0.75 / sens)` (clamped `0.45–1.3 m/s`), `currDist <= 4.0 m`, and `ttc <= (2.8 * sens)` (clamped `1.8–4.5 s`).
  - Marked **imminent** when `ttc <= 1.6 s` or `currDist <= 1.2 m`.
  - Suppresses duplicate normal obstacle and `"Path clear"` speech on the same frame.
- **How to turn on / trigger:** Active automatically in Obstacle Mode whenever local detections run.
- **Settings & defaults:** Scaled by `blind_helper_obstacle_sensitivity` (`1.0` default); **`1400 ms`** alert cooldown.
- **What you'll hear / feel / see:**
  - Speech at **`1.25x`** urgency multiplier: `"Fast approaching <noun> <dir>"` / `"<方向>有<物件>快速靠近"`.
  - Urgent high-pitch directional stereo beep (`1080 Hz`) + **`URGENT_DOUBLE`** haptic pulse.
  - Display line: `<ENGINE> TTC=<x.x>s (<DIR>, v=<x.x>m/s): <message>`.
- **How to test it quickly:** Walk quickly toward a person or chair (or play a walking clip where a pedestrian closes in quickly) and look for `approach alert (TTC=...)` in `Logs:`.

### 1.7 Down-Stairs / Drop-Off Cliff Alert
- **What it does:** `DepthAnalyzer.analyzeInverseDepth()` checks lower-center MiDaS inverse-depth bands (`x = 0.30–0.70`, `near = 0.78–0.94`, `ahead = 0.60–0.76`, `mid = 0.45–0.60`) to detect a sudden **non-linear** drop-off ahead while ignoring flat walls and smooth hallways. Emits a `CLOSE` urgent `"drop_off"` `SpatialAlert` when `blockingZone == null` (requires 2 stabilized frames).
- **How to turn on / trigger:** Active automatically in all Obstacle Mode tiers that run MiDaS Depth (`fast_depth`, `balanced`, `high_accuracy`, `mlkit`).
- **Settings & defaults:** Scaled by `blind_helper_obstacle_sensitivity` (`maxRatio = (0.48 * sens).coerceIn(0.36, 0.58)`).
- **What you'll hear / feel / see:** Urgent **`1.15x`** alert: `"Caution, step down or stairs ahead"` / `"小心，正前有落差或落樓梯"`, plus haptic warning and `DEPTH (...)` display line.
- **How to test it quickly:** Point the camera down toward a stair edge or curb drop-off (or verify via unit tests in `VisionAssistCoreTest` covering drop-off vs flat-wall/linear-hallway maps).

### 1.8 Stillness Power-Saver
- **What it does:** `AndroidMotionMonitor` feeds accelerometer samples into `StillnessDetector` (low-pass gravity filter, `motionDeltaThreshold = 0.45`, `stillnessDelayMs = 5000 ms`). After 5 s of standing still (and at least `3 s` after the last obstacle alert), Obstacle Mode **doubles** the MiDaS depth interval (`1800 ms` fast / `1600 ms` balanced & high) and adds a **`380 ms`** loop pause. Movement immediately restores full rate.
- **How to turn on / trigger:** **Settings → `SAFETY & POWER` → `Stillness power-saver`** toggle (enabled by default). Automatically starts on Obstacle Mode start and stops on stop/disconnect/destroy.
- **Settings & defaults:** Key `blind_helper_power_saver` · boolean · default **`true`**.
- **What you'll hear / feel / see:** Silent to the user (no interrupting TTS); logs single transition lines: `Power saver: stationary, reducing obstacle check rate` and `Power saver: movement detected, resuming full rate`.
- **How to test it quickly:** Start Obstacle Mode, leave the phone flat on a desk for > 5 seconds, check `Logs:` for the stationary line, then pick it up and confirm movement resumes full rate. *(Note: the benchmark script sets `blind_helper_power_saver=false` so stationary devices don't throttle benchmarks.)*

### 1.9 Auto-Offline Fallback (After 2 Cloud Errors)
- **What it does:** Keeps core assistive flows working when the network drops:
  - **Cloud Obstacle Mode (`ai` / `VISION_AI`):** after **2 consecutive cloud errors**, atomically switches mid-session to local `BALANCED_LITE2` + MiDaS Depth (resets error counter on any cloud success).
  - **`Describe Scene`:** falls back to `YOLO_OPEN_VOCAB` top 3 objects with plain directions (`includeOcr = false`).
  - **`Ask Question (Voice)`:** falls back to `YOLO_OPEN_VOCAB` top 3 objects **plus** an 80-char `MLKIT_CHINESE` OCR snippet (`includeOcr = true`).
  - **`Read Text`, `Banknote / Price Tag`, `Expiry / Medicine Label`:** retry offline with `MLKIT_CHINESE`.
  - **`Traffic Light / Crosswalk`:** falls back to offline object summary with mandatory crossing safety reminder appended.
- **How to turn on / trigger:** **Settings → `SAFETY & POWER` → `Auto-offline fallback`** toggle (enabled by default).
- **Settings & defaults:** Key `blind_helper_offline_fallback` · boolean · default **`true`**.
- **What you'll hear / feel / see:**
  - Obstacle switch: `"Network lost, switched to offline obstacle mode."` / `"網絡中斷，已自動切換至離線障礙偵測。"`
  - Scene fallback: `"Offline mode: <objects>..."` / `"離線模式：..."`
  - OCR fallback: `"Offline OCR: <text>"` / `"離線讀字：<text>"`
- **How to test it quickly:** With an invalid API key or airplane mode on, tap **Describe Scene** or **Read Text** (or start `ai` Obstacle Mode and wait for 2 cloud failures) and confirm the offline fallback speaks instead of only erroring out.

### 1.10 OV70 Strong-Mode Tensor Fix & ART / TFLite Stop Stability Fix
- **What it does:**
  - **YOLO/OV70 tensor classification fix (`202d051`):** Previously, `AndroidYoloDetector` checked the end-to-end heuristic *before* the standard `4+C` layout check, so `blind_nav_ov.tflite` (`[1, 106, 2100]`) and `yolov8n_float16.tflite` (`[1, 84, 8400]`) were misclassified as end-to-end tensors and silently returned **0 detections**. Extracted pure-Kotlin `YoloPostProcessor.classifyOutputShape()` & `selectDetectionTensor()` checks `STANDARD` first (bounded `END_TO_END` stride `6..64`), restoring full 70-class detection and speeding OV70 from `1.80` to **`2.13 FPS`** (`404.7 ms`). This also fixes Targeted Enlarge, Pointing Enlarge snapping, Find-Object Radar, and Offline Scene Fallback.
  - **ART 65K & TFLite `SIGSEGV` stop fix (`a01a31a`):** Extracted `runLocalObstacleStep()` and `cleanupObstacleRun()` out of `startObstacleModeCommand()` (whose `invokeSuspend` had exceeded ART's 65K compiler limit and aborted `finally`), and now awaits `withTimeoutOrNull(4_000L) { depthJob?.join() }` and `2_000L` for `cloudJob` before calling `AndroidObjectDetector.close()` so stopping mid-inference never crashes native XNNPACK.
- **How to turn on / trigger:** Always built in. Select `High Accuracy (70-Class Open-Vocab 320px + Depth)` under `PERFORMANCE MODE` to use `OV70`.
- **Settings & defaults:** `blind_helper_perf_mode = high_accuracy`; `OV70` uses `confidenceThreshold = 0.28f` inside `AndroidYoloDetector`.
- **What you'll hear / feel / see:** Real transit/indoor labels (`escalator`, `traffic sign`, `closed door`, `shelf`) instead of COCO lookalikes or silence, and clean `Hybrid obstacle summary (...)` logs on every stop with `0` crashes.
- **How to test it quickly:** Run `Start Obstacle Mode` in `High Accuracy` for ~10–15 seconds, tap `Stop Obstacle Mode`, and verify `Logs:` shows `OV70` detections and a `Hybrid obstacle summary` line.

---

## 2. Targeted & Finger-Pointing Enlarge + Low-Vision Filters

### 2.1 Voice-Targeted Object Enlarge (EN & Cantonese)
- **What it does:** Finds a specific object you name, crops around it with padding (`ObjectLocatorParser.padBox`: `margin = 0.08`, `minSpan = 0.15`), and magnifies it to **`800 px` wide (JPEG quality `90`)**.
  - Lookup order (`AndroidObjectLocator.locate`):
    1. Fast on-device **70-class open-vocab** detection with EN/Cantonese alias matching (longest-key specificity prevents `"門"` from matching `"門牌"`, and `"exit sign"` still maps accurately; aliases cover doors/exits, stairs, elevators/escalators, signs, tables, chairs, people, vehicles, bags, pillars, cabinets/counters, trash cans, screens, cups/bottles, toilets/washrooms, and vending machines).
    2. **Vision AI JSON bounding-box fallback** (`detail = "high"`, supports `0..1000` and `0..1` coordinates) when configured with an API key.
    3. **2.2× center crop** fallback (`fallbackCenterFraction = 0.45f`) if no target is located.
- **How to turn on / trigger:**
  - **UI button:** `Enlarge View (2.2x)` (performs fast offline-only hand-pointer check, else 2.2× center crop).
  - **Voice (EN):** `"enlarge <object>"`, `"zoom in on <object>"`, `"zoom in <object>"`, `"zoom <object>"` (e.g., `"enlarge exit sign"`, `"zoom in on water bottle"`).
  - **Voice (Cantonese):** `"放大<物件>"` (e.g., `"放大門牌"`, `"放大出口"`).
- **Settings & defaults:** Uses `blind_helper_enlarge_filter` (default `sharpen`) and `blind_helper_verbosity` (default `normal`).
- **What you'll hear / feel / see:** `CAPTURE` earcon → zoomed image displayed in `ivDisplayImage` → `THINKING` earcon (when online) → concise spoken description of details/text in the zoomed crop (or `"Zoomed in on <label>."` / `"已經搵到並放大<label>。"` in demo/offline mode).
- **How to test it quickly:** Load a sign/door photo with **Pick Test Photo**, trigger **Ask Question (Voice)** (or wake word), say `"enlarge exit sign"` or `"放大門牌"`, and check that `Logs:` prints `targeted crop for "<label>"`.

### 2.2 Hybrid MediaPipe Finger-Pointing + Vision AI Pointing Enlarge
- **What it does:** Detects an extended index finger (while ≥ 2 other fingers are curled, rejecting fists and open palms) using bundled MediaPipe `HandLandmarker` (`hand_landmarker.task`, 21 landmarks). Projects a ray past the fingertip (`PIP → TIP`, factor `0.85`), snaps to the smallest overlapping 70-class object within `0.06` margin (or centers a `0.36` square crop labeled `"pointed area"`). On pointing voice queries, if no hand is detected locally and an API key is present, it falls back to Vision AI pointing-gesture grounding (asking for what the finger points *at*, not the hand itself).
- **How to turn on / trigger:**
  - **Voice (EN):** `"what am i pointing at"`, `"what is this i'm pointing"`, or any enlarge/zoom query containing `"point"`.
  - **Voice (Cantonese):** `"指住"`, `"我指緊"`, `"我指"`.
  - **Direct button (`Enlarge View (2.2x)`):** runs offline MediaPipe pointer check only (zero extra cloud latency).
- **Settings & defaults:** Bundled asset `models/hand_landmarker.task` (`7.46 MB`, uncompressed); no extra setting required.
- **What you'll hear / feel / see:** Crops directly onto the pointed object/area, displays it enlarged, and describes its text or key details (e.g., `targeted crop for "pointed area"` or snapped object label).
- **How to test it quickly:** Use **Pick Test Photo** with a photo of a hand pointing at a menu item or object, say `"what am I pointing at"`, and confirm the displayed crop centers ahead of the fingertip.

### 2.3 Five Low-Vision Filters + Progressive 2-Step Upscaling + Natural-Color VLM Crop
- **What it does:** Applies a chosen display filter inside `AndroidImageProcessor.cropAndUpscale()` to maximize readability for low-vision users:
  1. **`Sharpen (Enhanced Upscale)` (`sharpen`, default):** Contrast `1.15x` + unsharp mask (`amount = 0.85`).
  2. **`Normal` (`normal`):** Natural color (`enhanceContrast = true` in Blind Helper applies `1.25x` contrast + `1.05x` saturation and unsharp mask `0.55`).
  3. **`High Contrast` (`high_contrast`):** Strong contrast `1.75x` + unsharp mask (`amount = 0.65`).
  4. **`Invert Colors` (`invert`):** Negative colors + `1.2x` contrast.
  5. **`Yellow on Black (Low Vision)` (`yellow_on_black`):** Adaptive-threshold high-visibility `#FFEB3B` foreground on `#000000` background (`ImageFilterMath.applyYellowOnBlack`).
  - **Progressive 2-step upscaling:** When `(superResSharpen || filter == SHARPEN) && outW > cropW * 1.8f`, scales in 2 bilinear steps (`crop → midpoint → targetWidth`) to preserve cleaner edges than a single large jump.
  - **Natural-color VLM fallback crop:** When `INVERT` or `YELLOW_ON_BLACK` is selected for the display, Blind Helper automatically generates a separate natural-color **`SHARPEN`** crop to send to Vision AI so monochrome/inverted display filters never confuse the model.
- **How to turn on / trigger:** **Settings → `ENLARGE VIEW FILTER / UPSCALE`** spinner → tap **Save Settings**, then run `Enlarge View (2.2x)`.
- **Settings & defaults:** Key `blind_helper_enlarge_filter` · default **`sharpen`**.
- **What you'll hear / feel / see:** Filtered crop renders in `ivDisplayImage`; logs show `filter=<FILTER>` (e.g., `filter=YELLOW_ON_BLACK`).
- **How to test it quickly:** Switch the filter to `Yellow on Black (Low Vision)`, save, run **Enlarge View (2.2x)** on any text photo, and verify the preview is crisp yellow-on-black while the AI description remains accurate.

---

## 3. Hands-Free Wake Word & Voice/Hardware Controls

### 3.1 Hands-Free Wake Word (All 7 EN & 6 Cantonese Phrases)
- **What it does:** Continuously listens in the background via `AndroidWakeWordListener` (wrapping Android `SpeechRecognizer` with `EXTRA_MAX_RESULTS=5`, `12 s` recognition timeout, backoff up to `3 s`, and `600 ms` post-wake cooldown). Automatically **pauses while Blind Helper is speaking** and inside `AndroidSpeechRecognizer`'s `listenMutex` during active voice queries so listeners never collide.
  - **Trailing commands supported:** Say the wake phrase **and** command in one breath (longest-first case-insensitive match with punctuation stripped) to execute immediately — e.g., `"Hey Glass enlarge exit sign"` or `"你好眼鏡讀字"`. A bare wake phrase opens `Ask Question (Voice)`.
  - **All 7 English wake phrases (`WakeWordMatcher.DEFAULT_WAKE_PHRASES`):**
    1. `"hey blind helper"`
    2. `"hey glasses"`
    3. `"hey glass"`
    4. `"ok glass"`
    5. `"hello glass"`
    6. `"blind helper"`
    7. `"hey helper"`
  - **All 6 Cantonese / Traditional Chinese wake phrases:**
    1. `"你好眼鏡"`
    2. `"喂眼鏡"`
    3. `"眼鏡助手"`
    4. `"盲人助手"`
    5. `"小眼鏡"`
    6. `"開助手"`
- **How to turn on / trigger:**
  - **UI button:** `Toggle Wake Word` (`toggle_wake_word`, immediately starts/stops and persists setting).
  - **Settings UI:** `HANDS-FREE WAKE WORD` → `Listen for "Hey Glass" / "你好眼鏡"` switch → **Save Settings**.
- **Settings & defaults:** Key `blind_helper_wake_word` · boolean · default **`false`**. Starts automatically on connect when `true`; stops on disconnect / `onDestroy()`.
- **What you'll hear / feel / see:** Toggle speaks `"Hands-free wake word on. Say Hey Glass."` / `"語音喚醒已開啟，請講「你好眼鏡」。"` or `"Wake word off."` / `"語音喚醒已關閉。"`. On detection: `SHORT_TAP` haptic + `LISTENING` earcon + log `Wake word "<phrase>" detected`.
- **How to test it quickly:** Tap **Toggle Wake Word**, wait ~1 s, say `"Hey Glass describe what is in front"` (or `"你好眼鏡"`), and confirm the haptic tap, chime, and immediate action.

### 3.2 Manual Retry / Retake
- **What it does:** Re-runs the most recent capture/AI action stored in `lastAction`: `DescribeScene`, `ReadText`, `EnlargeView(target)`, `AskQa(question)`, `FindObject(target)`, `CheckCrosswalk`, `CheckCurrency`, or `CheckExpiry`.
- **How to turn on / trigger:**
  - **UI button:** `Retry / Retake` (`retry_last`).
  - **Voice (EN):** `"try again"`, `"retry"`, `"retake"`, `"redo"`, `"do that again"`, `"repeat that"`, `"scan again"`, `"wrong answer"`, `"not right"`.
  - **Voice (Cantonese):** `"再試"`, `"再嚟"`, `"再影"`, `"重做"`, `"重試"`, `"唔啱"`, `"答錯"`, `"再睇"`.
- **Settings & defaults:** No separate setting; stored in memory for the current session.
- **What you'll hear / feel / see:** Speaks `"Retrying."` / `"再試一次。"` and re-executes the action (or `"Nothing to retry yet."` / `"暫時未有上一個動作可以重試。"` if no action has run yet).
- **How to test it quickly:** Run **Read Text** once, then tap **Retry / Retake** (or say `"retake"`) and confirm `Logs:` shows `retry_last: re-running ReadText`.

### 3.3 Capture Quality Auto-Retry
- **What it does:** Evaluates every live photo capture (before calling OCR/AI) using `AndroidImageProcessor.assessCaptureQuality()` (downsampled to `<= 128 px`, checks mean luma & 4-neighbor gradient sharpness) inside `runWithRetryPrompt(RetryPolicy(maxRetries = 1))`.
  - Thresholds (`classifyCaptureQuality`):
    - **`TOO_DARK`:** `meanLuma < 24`
    - **`OVEREXPOSED`:** `meanLuma > 246`
    - **`TOO_BLURRY`:** `sharpnessScore < 18`
  - Static images loaded via **Pick Test Photo** (`TestPhotoStore`) bypass rejection.
- **How to turn on / trigger:** Automatic on every live photo capture (`Describe Scene`, `Read Text`, `Enlarge View`, `Ask Question`, `Crosswalk`, `Currency`, `Expiry`).
- **Settings & defaults:** Hardcoded `RetryPolicy(maxRetries = 1, promptOnFailure = true)`, `350 ms` pause before retake.
- **What you'll hear / feel / see:**
  - Auto-retry cue: `"Too dark, retaking"` / `"太暗，再影一次"`, `"Too bright, retaking"` / `"太光，再影一次"`, `"Blurry, hold steady"` / `"太矇，請攞穩再影"`.
  - Persistent failure after retry: `ERROR` earcon + actionable advice (move to better light, avoid glare, hold steady).
- **How to test it quickly:** Cover the camera lens, tap **Describe Scene**, and verify it speaks `"Too dark, retaking"`, retries once, and reports that the photo is still too dark.

### 3.4 Hardware Volume & Headset Button Shortcuts
- **What it does:** Intercepts phone/headset buttons (`onKeyDown` / `onKeyLongPress` / `onKeyUp`) while connected so users can control Blind Helper completely eyes-free:
  - **Volume Up / Headset Hook / Media Play-Pause (short press):** `SHORT_TAP` haptic; interrupts speech if speaking, otherwise launches **`Ask Question (Voice)`**.
  - **Volume Down (short press, `!event.isCanceled`):** interrupts speech if speaking, otherwise launches **`Describe Scene`**.
  - **Volume Down (long press):** toggles **Obstacle Mode** (`onLongPress`).
- **How to turn on / trigger:** **Settings → `ACCESSIBILITY & AUDIO` → `Hardware button shortcuts`** toggle (enabled by default). Active only while Simulator/glasses are connected.
- **Settings & defaults:** Key `blind_helper_volume_shortcuts` · boolean · default **`true`**.
- **What you'll hear / feel / see:** Short haptic tap on Volume Up/headset trigger; instant speech cut-in or command execution.
- **How to test it quickly:** Connect Simulator, press **Volume Down** briefly to trigger **Describe Scene**, hold **Volume Down** to start/stop Obstacle Mode, and press **Volume Up** to trigger **Ask Question (Voice)**.

### 3.5 Audio Earcons
- **What it does:** Plays short centered stereo PCM chimes (`SpatialAudioPcm.generateEarcon`, 6 ms fades, `USAGE_ASSISTANCE_SONIFICATION`) so users know app state immediately without waiting for full TTS sentences:
  - **`CAPTURE`** (`1200 → 880 Hz`): photo taken
  - **`THINKING`** (`520 Hz`): Vision AI / OCR request started
  - **`LISTENING`** (`587 → 880 Hz`): mic open (voice ask, wake word, Find Object target prompt)
  - **`READY`** (`523 → 784 Hz`): connected & ready, or Find Object centered lock-on
  - **`ERROR`** (`440 → 311 Hz`): capture/STT/AI failure
- **How to turn on / trigger:** **Settings → `ACCESSIBILITY & AUDIO` → `Audio earcons (capture and listening chimes)`** toggle.
- **Settings & defaults:** Key `blind_helper_earcons` · boolean · default **`true`**.
- **What you'll hear / feel / see:** Crisp non-blocking chimes that mix cleanly alongside TTS.
- **How to test it quickly:** Connect Simulator (hear `READY`), tap **Ask Question (Voice)** (hear `LISTENING`), or tap **Describe Scene** (hear `CAPTURE` → `THINKING`).

### 3.6 TTS Speech Speed (`0.8x–2.0x`)
- **What it does:** Sets base speech rate across all `PlayAudioOptions` and `speakDirectly()` calls. Urgent obstacle alerts apply `1.15x` and TTC alerts apply `1.25x` on top of this base, always clamped to `0.8x–2.0x`.
- **How to turn on / trigger:** **Settings → `ACCESSIBILITY & AUDIO` → `SPEECH SPEED`** slider (`0.8x–2.0x`, `0.1x` steps) → **Save Settings**.
- **Settings & defaults:** Key `blind_helper_speech_rate` · range `0.8`–`2.0` · default **`1.0`** (`Normal (1.0x)`). Labels: `< 1.0` = `Slow`, `1.0–1.1` = `Normal`, `1.2–1.5` = `Fast`, `>= 1.6` = `Very Fast`.
- **What you'll hear / feel / see:** Immediately noticeable tempo change on the next spoken output (`Speak Welcome (Test TTS)`).
- **How to test it quickly:** Set slider to `1.5x`, save, return to main screen, and tap **Speak Welcome (Test TTS)**.

### 3.7 Response Verbosity (`Brief` / `Normal` / `Detailed`)
- **What it does:** Injects EN/Cantonese length guidance into AI prompts for `Describe Scene`, `Enlarge View`, `Ask Question (Voice)`, `Traffic Light / Crosswalk`, `Banknote / Price Tag`, and `Expiry / Medicine Label`:
  - **`Brief` (`brief`):** 1 very short sentence (`< 15 words` / `15字內`), main object or hazard only.
  - **`Normal` (`normal`, default):** 1–2 short sentences.
  - **`Detailed` (`detailed`):** 3–4 clear sentences (spatial layout, approximate distances, colors, readable signs, nearby landmarks).
- **How to turn on / trigger:** **Settings → `ACCESSIBILITY & AUDIO` → `RESPONSE DETAIL`** spinner → **Save Settings**.
- **Settings & defaults:** Key `blind_helper_verbosity` · options `brief`, `normal`, `detailed` · default **`normal`**.
- **What you'll hear / feel / see:** Concise single-line answers in `Brief` vs rich layout walkthroughs in `Detailed`.
- **How to test it quickly:** Pick a busy test photo, run **Describe Scene** in `Brief`, switch to `Detailed`, save, and run **Describe Scene** again to compare length.

### 3.8 TalkBack Accessibility Pass
- **What it does:** Adds `android:accessibilityHeading="true"` on major section headers, `android:accessibilityLiveRegion="polite"` on `tvStatus` and `tvDisplay`, descriptive `contentDescription` on controls, spinners, status badges, preview states, and dynamically rendered command/utility buttons, and toggles `importantForAccessibility` on the preview placeholder.
- **How to turn on / trigger:** Enable Android **TalkBack** in device Accessibility settings; no app toggle needed.
- **Settings & defaults:** Always active in `activity_main.xml`, `activity_settings.xml`, and `MainActivity.kt`.
- **What you'll hear / feel / see:** Smooth heading navigation, automatic polite announcements when status or AI output changes, and clear button labels (`"<Title> button"`).
- **How to test it quickly:** Turn on TalkBack and swipe by **Headings** across both `MainActivity` and `SettingsActivity`.

### 3.9 Audio-First Connect Cue & Safety Notice Banner
- **What it does:**
  - **Audio-first connect cue:** Connecting successfully immediately plays the `READY` earcon, announces `"Blind Helper connected and ready."` / `"Blind Helper 已連線，準備好。"`, and sets `tvStatus.contentDescription = "Blind Helper connected and ready"` (paired with `accessibilityLiveRegion="polite"`).
  - **Safety notice banner:** Persistent high-contrast amber (`#FFF8E1`) notice displayed on both `MainActivity` and `SettingsActivity`: *"Safety notice: Blind Helper is an assistive aid only and does not replace a white cane, guide dog, or personal awareness."*
- **How to turn on / trigger:** Automatic on launch (banner) and on tapping **Connect** (audio-first cue).
- **Settings & defaults:** Always enabled (cannot be disabled).
- **What you'll hear / feel / see:** `READY` chime + spoken ready message on connect; amber banner at top of main screen and bottom of Settings.
- **How to test it quickly:** Tap **Connect** and confirm you hear the 2-tone chime and spoken ready message; visually verify the amber banner on both screens.

---

## 4. Hong Kong & Daily-Life Modes (Group C)

### 4.1 Find Object (Radar)
- **What it does:** Helps locate a specific item by panning slowly. Streams camera (`HIGH`, 640×480; `PhotoQuality.LOW` fallback) with `YOLO_OPEN_VOCAB`, updates live green preview boxes, plays stereo `"bib-bib"` radar beeps whose tempo speeds up as the target centers, speaks coaching prompts every `2.6 s` (or when guidance changes), locks on after **`2` consecutive centered hits**, and runs a **one-shot Vision AI cloud locate** fallback if unseen for `>= 6 s` (when an API key is configured). Scans up to **`25 s`**. Stops Obstacle Mode automatically if it was running.
  - `ObjectFinderMath` guidance bands & beep intervals:
    - `TURN_LEFT` (`< 0.22`) / `TURN_RIGHT` (`> 0.78`): **`1100 ms`** beep interval
    - `SLIGHT_LEFT` (`0.22–0.38`) / `SLIGHT_RIGHT` (`0.62–0.78`): **`750 ms`** beep interval
    - `CENTERED` (`0.38–0.62`): **`450 ms`** urgent beep interval (`1080 Hz`)
- **How to turn on / trigger:**
  - **UI button:** `Find Object (Radar)` (`find_object`; asks `"What should I look for?"` / `"你想搵咩？"` if no target given; tap again to stop).
  - **Voice (EN):** `"find <item>"`, `"where is <item>"`, `"locate <item>"`, `"search for <item>"`, `"look for <item>"` (leading articles like `"my/the/a/an"` stripped).
  - **Voice (Cantonese):** `"幫我搵<物件>"`, `"邊度有<物件>"`, `"搵<物件>"` (leading classifiers `"個/張/支/部/隻"` stripped).
  - **Stop:** `Stop Speaking`, single tap, `Find Object (Radar)` button, or disconnect.
- **Settings & defaults:** Uses `YOLO_OPEN_VOCAB` + optional API key for the 6 s cloud fallback; `maxScanMs = 25_000L`, `centeredHits >= 2`.
- **What you'll hear / feel / see:**
  - Start: `"Searching for <target>. Pan slowly."` / `"開始搵<target>，請慢慢轉動視線。"`
  - Coaching: `"Turn left/right for <target>"`, `"Found <target> straight ahead, about <dist>"` (EN) / `"向左/右轉搵<target>"`, `"搵到<target>，喺你正前，約<dist>"` (Cantonese).
  - Lock-on: `READY` earcon + `SHORT_TAP` haptic + `"Centered on <target>."` / `"已對準<target>。"`.
  - Timeout: `"Could not find <target>. Please try another angle."` / `"暫時搵唔到<target>，請換個角度再試。"`.
- **How to test it quickly:** Place a bottle or chair slightly to one side, tap **Find Object (Radar)**, say `"bottle"` (or `"水樽"`), slowly pan to center it, and listen for the beep interval accelerating (`1100 → 750 → 450 ms`) and the `READY` lock-on chime.

### 4.2 Traffic Light / Crosswalk
- **What it does:** Runs a high-detail Vision AI check tailored for Hong Kong pedestrian crossings: red man, green man, flashing green man, zebra/pedestrian crossings, and oncoming vehicles. Explicitly forbids guessing occluded signals and **always appends a mandatory safety reminder** on demo, success, offline fallback, and failure paths. Falls back to offline `YOLO_OPEN_VOCAB` object detection (`includeOcr = false`) if the cloud request fails.
- **How to turn on / trigger:**
  - **UI button:** `Traffic Light / Crosswalk` (`check_crosswalk`).
  - **Voice (EN):** `"traffic light"`, `"crosswalk"`, `"crossing"`, `"can i cross"`, `"green man"`, `"red light"`.
  - **Voice (Cantonese):** `"紅綠燈"`, `"過馬路"`, `"斑馬線"`, `"綠公仔"`, `"紅公仔"`.
- **Settings & defaults:** Uses configured AI API key (`detail = "high"`), `blind_helper_verbosity`, and `blind_helper_offline_fallback` (default `true`).
- **What you'll hear / feel / see:** Signal status + mandatory reminder: `"Always listen for traffic before crossing."` / `"過馬路前請務必聆聽交通聲響並小心確認。"`.
- **How to test it quickly:** Load a HK crosswalk photo via **Pick Test Photo**, tap **Traffic Light / Crosswalk**, and verify the spoken/displayed response includes both the signal reading and the mandatory reminder.

### 4.3 Banknote / Price Tag
- **What it does:** Runs high-detail Vision AI to identify **HKD banknotes** (`$10`, `$20`, `$50`, `$100`, `$500`, `$1,000`), **Octopus reader balance screens**, and **shelf/menu price tags**. Explicitly instructed **never to guess** blurry, partial, or glared-out digits. Retries offline with **`MLKIT_CHINESE` OCR** if cloud AI fails. *(Note: saying generic `"price"` alone intentionally routes to open `ASK_QA`, not `CHECK_CURRENCY`.)*
- **How to turn on / trigger:**
  - **UI button:** `Banknote / Price Tag` (`check_currency`).
  - **Voice (EN):** `"banknote"`, `"what bill"`, `"what note"`, `"check money"`, `"how much money"`, `"currency"`, `"hkd"`, `"octopus"`, `"price tag"`, `"check price"`.
  - **Voice (Cantonese):** `"銀紙"`, `"紙幣"`, `"八達通"`, `"睇價錢"`, `"幾多錢一張"`.
- **Settings & defaults:** Uses configured AI API key (`detail = "high"`), `blind_helper_verbosity`, and `blind_helper_offline_fallback` (default `true`).
- **What you'll hear / feel / see:** Exact denomination / balance / price (or clear statement that digits are unreadable); falls back to `"Offline OCR: <text>"` / `"離線讀字：<text>"` if network fails.
- **How to test it quickly:** Load a banknote, Octopus screen, or menu price-tag photo with **Pick Test Photo** and tap **Banknote / Price Tag**.

### 4.4 Expiry / Medicine Label
- **What it does:** Runs high-detail Vision AI to find and read **`EXP`**, **`Best Before`**, **`Use By`**, **`此日期前最佳`**, **`此日期或之前食用`**, product names, and medicine dosage instructions. Explicitly instructed **never to guess** unreadable text or dates. Retries offline with **`MLKIT_CHINESE` OCR** if cloud AI fails.
- **How to turn on / trigger:**
  - **UI button:** `Expiry / Medicine Label` (`check_expiry`).
  - **Voice (EN):** `"expiry"`, `"expiration"`, `"expire"`, `"best before"`, `"use by"`, `"medicine"`, `"dosage"`.
  - **Voice (Cantonese):** `"到期"`, `"過期"`, `"食用日期"`, `"食藥"`, `"藥樽"`, `"藥袋"`.
- **Settings & defaults:** Uses configured AI API key (`detail = "high"`), `blind_helper_verbosity`, and `blind_helper_offline_fallback` (default `true`).
- **What you'll hear / feel / see:** Product name, expiry date, and dosage guidance (or explicit unreadable notice); falls back to offline `MLKIT_CHINESE` OCR on failure.
- **How to test it quickly:** Load a food package or medicine bottle photo with **Pick Test Photo** and tap **Expiry / Medicine Label**.

---

## 5. SDK, Docs, CLI & Benchmarks

### 5.1 SDK API Reference & Synced Docs
- **What it does:** Adds [`docs/vision-assist-sdk-api.md`](../../../docs/vision-assist-sdk-api.md) covering all 9 shared SDK areas (`VisionAiClient`, OCR, Detection & Depth, Spatial Audio & Earcons, Targeting/Finding/Pointing, Wake Word & Motion Power-Saver, Image Filters & Capture Quality, Spatial Math/Depth/TTC, and Intent Parsing/Retry Policy). Also syncs `docs/blind-helper-progress.md` (then `samples/blind-helper/PROGRESS.md`), `samples/blind-helper/TEAM_GUIDE.md`, and `devices/device-simulator/docs/ocr.md`.
- **How to test it quickly:** Open [`docs/vision-assist-sdk-api.md`](../../../docs/vision-assist-sdk-api.md) or run the root SDK unit tests:
  ```powershell
  $env:JAVA_HOME = "$env:USERPROFILE\.xg-glass\jdk\jdk-21.0.13.1+2"
  .\gradlew.bat :core:testAndroidHostTest :core-android:testDebugUnitTest
  ```

### 5.2 CLI `xg-glass run --sim --local_video` Fix
- **What it does:** Fixes a `buildConfigField` duplication bug in `tools/xg_glass_cli/scaffold.py` by introducing `_set_build_config_field()`, which replaces the first matching `XG_SIMULATOR` / `XG_SIM_VIDEO_PATH` line, collapses any duplicate matches, or inserts cleanly into `defaultConfig` if missing. Covered by 4 new regression tests in `tools/tests/test_scaffold.py`.
- **How to turn on / trigger:** Automatic whenever running `xg-glass run --sim` or `xg-glass run --sim --local_video C:\path\to\clip.mp4`.
- **How to test it quickly:**
  ```powershell
  Push-Location tools
  python -m pytest -v
  Pop-Location
  ```
  *(Latest recorded result: `132 passed, 2 skipped`.)*

### 5.3 3-Video × 4-Mode Offline Obstacle Benchmark Harness
- **What it does:** Automates repeatable ADB-driven obstacle mode trials across cached 720p H.264 walking videos (stored outside the repo in `%USERPROFILE%\.xg-glass\video_cache\`) and all 4 offline modes, writing raw metrics and markdown summaries.
- **Files:** `samples/blind-helper/benchmarks/run_obstacle_benchmark.py`, `samples/blind-helper/benchmarks/results/obstacle_benchmark_raw.csv`, and `samples/blind-helper/benchmarks/results/obstacle_benchmark_summary.md`.
- **CLI flags:** `--device` (default `emulator-5554`), `--run-seconds` (default `18`), `--modes` (`all` or comma-separated keys), `--videos` (optional `.mp4` overrides), `--out-dir`, `--skip-clean-rebuild`.
- **Refreshed 2026-12-28 Post-Fix Results (`emulator-5554`, `x86_64` debug APK, 12/12 `summary=True`, `0` errors):**

| Mode | Avg FPS | Avg Local (ms) | Depth Checks | Avg Depth (ms) | Urgent | Obs | TTC | Drop-off | Side Beacons | Errors |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| **Fast (Lite0 INT8 + Depth)** | **3.40** | 113.7 | 18.3 | 316.3 | 8 | 7 | 2 | 0 | 12 | 0 |
| **Balanced (Lite2 INT8 + Depth)** | 2.50 | 343.3 | 19.7 | 352.7 | 7 | 7 | 2 | 0 | 8 | 0 |
| **High Accuracy (70-Class OV 320px + Depth)** | 2.13 | 404.7 | 20.0 | 340.0 | **14** | **12** | 2 | 0 | **18** | 0 |
| **ML Kit (Offline + Depth)** | 3.13 | **81.3** | 19.7 | 337.3 | 14 | 13 | 4 | 0 | 25 | 0 |

  *(After the `202d051` tensor fix, `OV70` jumped from 0 alerts / 1.80 FPS to 14 urgent alerts + 18 side beacons / 2.13 FPS with better indoor/transit semantics such as `escalator`, `traffic sign`, `closed door`, and `shelf`. Re-run on a physical `arm64-v8a` Android device before finalizing poster latency claims.)*
- **How to run it quickly:**
  ```powershell
  $env:JAVA_HOME = "$env:USERPROFILE\.xg-glass\jdk\jdk-21.0.13.1+2"
  python samples\blind-helper\benchmarks\run_obstacle_benchmark.py --device emulator-5554 --modes all --run-seconds 18
  ```

---

## 6. Eyes-Free UX Upgrades (Follow-Up, Auto-Connect/Help, Quiet Mode, Doc Framing & Item/Color ID)

These five eyes-free UX upgrades expand Blind Helper from **14 to 16 commands** (`8` even 2-column rows) while keeping all three new Settings toggles **default `false`** to preserve existing benchmark and regression behavior.

### 6.1 Multi-Turn Follow-Up Q&A & Repeat Last Answer
- **What it does:**
  - **Multi-turn Follow-Up Q&A (`ConversationContext`):** Stores the most recent captured photo and up to **`3` conversation turns** for **`60 s`** (`ttlMs = 60_000L`). When you ask a follow-up question, `VisionAiClient.analyzeImage(..., history = ...)` sends the active image on turn 1 plus prior Q&A turns so you can ask about details without retaking the photo. Changing the image or letting the session expire cleanly resets turns (and falls back to `runAskQa` if expired or missing).
  - **Repeat Last Answer (`repeat_last`):** Saves the last spoken reply (`lastSpokenResponse`) across `Describe Scene`, `Read Text`, `Crosswalk`, `Banknote / Price Tag`, `Expiry / Medicine Label`, `Identify Item / Color`, `Ask Question (Voice)`, and Follow-Up Q&A, allowing instant replay with one tap or voice phrase.
- **How to turn on / trigger:**
  - **UI button:** `Repeat Last Answer` (`repeat_last`) for replay; `Ask Question (Voice)` for follow-up queries.
  - **Voice — Follow-Up (`AssistMode.FOLLOW_UP`, EN):** `"follow up"`, `"follow-up"`, `"ask follow up"`, `"more about that"` *(any trailing text becomes the follow-up question)*.
  - **Voice — Follow-Up (Cantonese):** `"繼續問"`, `"追問"`, `"再問"`.
  - **Voice — Repeat Last (`AssistMode.REPEAT_LAST`, EN):** `"repeat last"`, `"repeat answer"`, `"say that again"`, `"what did you say"`, exact `"repeat"`, `"repeat please"`. *(Note: `"repeat that"` intentionally remains mapped to `RETRY` so retake behavior is unchanged.)*
  - **Voice — Repeat Last (Cantonese):** `"講多次"`, `"再講一次"`, `"重讀"`.
- **Settings & defaults:** Always enabled in memory (no toggle; `maxTurns = 3`, `ttlMs = 60_000L`).
- **What you'll hear / feel / see:**
  - **Follow-Up:** `THINKING` earcon (when online) → context-aware spoken reply referencing the previous capture; falls back to capturing a fresh frame if the 60 s session has expired.
  - **Repeat Last:** Replays the exact previous spoken response (or announces there is nothing to repeat yet).
- **How to test it quickly:**
  1. Run **Describe Scene** or **Read Text** on a test photo.
  2. Within 60 s, tap **Ask Question (Voice)** and say `"follow up what color is it"` (or `"追問入面寫咗啲咩"`) — verify it answers using the prior photo without retaking.
  3. Tap **Repeat Last Answer** (or say `"say that again"` / `"講多次"`) — verify the exact last answer is replayed.

### 6.2 Auto-Connect on Launch & Voice Help
- **What it does:**
  - **Auto-Connect on Launch (`swAutoConnect`):** When enabled, `MainActivity.onCreate()` automatically invokes `connectSimulator()` once via `btnConnect.post { ... }` after views, `BlindHelperEntry`, and `SettingsManager` finish initializing — letting low-vision users skip hunting for the Connect button.
  - **Voice Help (`AssistMode.HELP`):** Speaks a concise ~10 s EN/Cantonese cheat sheet covering tap/long-press gestures, hardware Volume shortcuts, wake phrases, and top commands (`read text`, `find object`, `identify color`, `follow up`, `quiet mode`, `repeat`).
- **How to turn on / trigger:**
  - **Auto-Connect Settings UI:** **Settings → `ACCESSIBILITY & AUDIO` → `Auto-connect on launch (skip tapping Connect)`** (`swAutoConnect`) → **Save Settings**.
  - **Voice Help (EN):** `"help"`, `"what can you do"`, `"what can i say"`, `"voice commands"`.
  - **Voice Help (Cantonese):** `"有咩功能"`, `"點用"`, `"功能清單"`.
- **Settings & defaults:** Key `blind_helper_auto_connect` · boolean · default **`false`**.
- **What you'll hear / feel / see:**
  - **Auto-Connect:** App launches directly into connection → `READY` chime + spoken `"Blind Helper connected and ready."` / `"Blind Helper 已連線，準備好。"`.
  - **Voice Help:** Concise spoken walkthrough of gestures, shortcuts, wake phrases, and key commands (interrupted anytime by tap / `Stop Speaking`).
- **How to test it quickly:**
  1. Enable **Auto-connect on launch** in Settings, save, force-close and relaunch the app — confirm it connects automatically without tapping **Connect**.
  2. Trigger **Ask Question (Voice)** and say `"what can you do"` (or `"有咩功能"`) to hear the spoken command guide.

### 6.3 Quiet / Haptic-Only Obstacle Mode
- **What it does:** Suppresses spoken obstacle, clear-path, depth/drop-off, and TTC TTS announcements during Obstacle Mode, replacing speech with directional stereo `"bib-bib"` beeps and distinct haptic pulses while still updating the live display text and logs. Useful in meetings, libraries, quiet MTR carriages, or alongside a conversation.
- **How to turn on / trigger:**
  - **Settings UI:** **Settings → `SAFETY & POWER` → `Quiet / haptic-only obstacle alerts (beeps & vibration, no speech)`** (`swQuietObstacle`) → **Save Settings**.
  - **Voice — Enable Quiet Mode (`quietMode = true`, EN):** `"quiet mode"`, `"silent mode"`, `"haptic only"`, `"mute obstacle"`.
  - **Voice — Enable Quiet Mode (Cantonese):** `"靜音模式"`, `"震動模式"`.
  - **Voice — Restore Speech (`quietMode = false`, EN):** `"voice alerts"`, `"unmute obstacle"`, `"normal audio"`, `"loud mode"`.
  - **Voice — Restore Speech (Cantonese):** `"開返語音"`, `"取消靜音"`.
- **Settings & defaults:** Key `blind_helper_quiet_obstacle` · boolean · default **`false`**. Voice changes update `runtimeQuietOverride` immediately and persist via `onSettingUpdated`; returning from Settings clears `runtimeQuietOverride` so the saved switch always wins.
- **What you'll hear / feel / see:**
  - Voice toggle plays a brief EN/Cantonese confirmation.
  - Inside Obstacle Mode (quiet on): **zero obstacle/clear/depth/TTC TTS**; instead plays directional stereo `"bib-bib"` beep (`AndroidSpatialAudioPlayer.playDirectionalBeep`) plus **`HapticPattern.URGENT_DOUBLE`** (for TTC / `CLOSE` / drop-off alerts) or **`HapticPattern.WARNING`** (for `NEAR` alerts). Display and `Logs:` continue updating normally.
- **How to test it quickly:**
  1. Say `"quiet mode"` (or toggle `swQuietObstacle` in Settings and save).
  2. Start **Obstacle Mode** in front of a person/chair — verify green boxes and log lines appear, directional beeps and vibrations fire, and no obstacle speech is spoken.
  3. Say `"voice alerts"` (or `"開返語音"`) to confirm spoken warnings return immediately.

### 6.4 Audio Document-Framing Guide
- **What it does:** Before capturing for **Read Text**, **Banknote / Price Tag**, or **Expiry / Medicine Label**, opens a temporary `MEDIUM` (`640×480`) stream for up to **`3.5 s`**, detects text block bounds via `AndroidOcrEngine.detectTextBoxes()` + sharpness via `AndroidImageProcessor.assessCaptureQuality()`, and runs pure-Kotlin `DocumentFramingMath.assess(boxes, sharpness)` to guide the user until the document is centered and sharp (`NO_TEXT`, `MOVE_LEFT`, `MOVE_RIGHT`, `MOVE_UP`, `MOVE_DOWN`, `MOVE_BACK`, `MOVE_CLOSER`, `HOLD_STEADY`, or `READY`). Immediately falls back to `captureOrTestPhoto()` when a static test photo is loaded, when streaming is unavailable, or when the toggle is off.
- **How to turn on / trigger:**
  - **Settings UI:** **Settings → `ACCESSIBILITY & AUDIO` → `Audio document framing guide (before Read Text, Banknote, Expiry)`** (`swDocFraming`) → **Save Settings**.
  - Runs automatically inside **`Read Text`**, **`Banknote / Price Tag`**, and **`Expiry / Medicine Label`**.
- **Settings & defaults:** Key `blind_helper_doc_framing` · boolean · default **`false`**. Coaching cadence capped at **1 cue every `1.1 s`**; stops stream cleanly inside `NonCancellable` and returns the ready frame (or best frame seen on `3.5 s` timeout).
- **What you'll hear / feel / see:**
  - Brief EN/Cantonese alignment prompts (e.g., move left/right/up/down, move back if cut off at edges, move closer if text is tiny, hold steady if blurry) before capture proceeds.
- **How to test it quickly:**
  1. Enable **Audio document framing guide** in Settings and save (ensure no static test photo is loaded).
  2. Hold a printed page slightly off-center, tap **Read Text**, listen for directional framing cues, center the page, and confirm OCR proceeds once centered.

### 6.5 Close-Up Color / Item Identifier (`identify_item`)
- **What it does:** Crops the center **`55% × 55%`** of the camera frame (`AndroidImageProcessor.cropCenterForItem`, max `800 px`, JPEG `85`), computes an offline dominant center color across **`12` everyday EN/Cantonese colors** (`ColorIdentifierMath.identifyFromArgbPixels` — center `36% × 36%` RGB → HSV: black/`黑色`, white/`白色`, gray/`灰色`, red/`紅色`, orange/`橙色`, yellow/`黃色`, green/`綠色`, cyan/`淺藍色`, blue/`藍色`, purple/`紫色`, pink/`粉紅色`, brown/`啡色`), and queries Vision AI (`detail = "high"`) to identify the held/centered item, color/pattern, and any visible text or condition. Falls back offline to dominant color + `YOLO_OPEN_VOCAB` when disconnected or on cloud error.
- **How to turn on / trigger:**
  - **UI button:** `Identify Item / Color` (`identify_item`).
  - **Voice (`AssistMode.IDENTIFY_ITEM`, EN):** `"what color"`, `"what colour"`, `"what am i holding"`, `"identify this"`, `"identify item"`. *(Checked after the `ENLARGE` pointing check so `"what am I pointing at"` continues to trigger Enlarge View.)*
  - **Voice (Cantonese):** `"咩色"`, `"咩顏色"`, `"我揸住咩"`, `"呢個係咩"`.
- **Settings & defaults:** Uses configured AI API key (`detail = "high"`), `blind_helper_verbosity`, and `blind_helper_offline_fallback` (default `true`). Supports `Retry / Retake` (`LastAction.IdentifyItem`), `Follow-Up Q&A`, and `Repeat Last Answer`.
- **What you'll hear / feel / see:**
  - `CAPTURE` earcon → cropped close-up displayed in `ivDisplayImage` → `THINKING` earcon (when online) → concise item + color/pattern + visible text description (or offline dominant color + detected label when offline).
- **How to test it quickly:**
  1. Hold a colored bottle, clothing item, or product box in the center of the camera (or pick a test photo).
  2. Tap **Identify Item / Color** (or say `"what color"` / `"我揸住咩"`).
  3. Repeat in airplane mode (or without an API key) to verify the offline dominant color + label fallback works instantaneously.

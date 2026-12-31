# Blind Helper — Benchmarks (Objective 3)

Reusable scripts and instructions for benchmarking Vision AI models (**Part A1**) and Hybrid Obstacle Mode FPS/latency (**Part A2**) for the 13 Jan 2027 progress report and 27 Jan 2027 poster.

---

## 1. Recommended Test Photos (`images/`)

Drop these 6 photos (phone photos from HKUST or local test scenes) into `samples/blind-helper/benchmarks/images/`.  
With `--tasks auto`, filenames determine which task runs automatically:

| Filename | Auto-Matched Task(s) | What to Capture |
|---|---|---|
| `scene_campus.jpg` | `describe_en`, `describe_yue` | General walkway, atrium, or indoor room |
| `menu_bilingual.jpg` | `ocr_yue` | Dense bilingual restaurant menu with HK$ prices |
| `ocr_sign.jpg` | `ocr_yue` | Door label, lift panel, or directional sign |
| `obstacle_clear.jpg` | `obstacle_yue` | Clear open walkway (checks false positives) |
| `obstacle_blocked.jpg` | `obstacle_yue` | Person, bag, chair, or bike blocking the path |
| `obstacle_stairs.jpg` | `obstacle_yue` | Stairs, escalator, curb, or glass door |

*(Any other filename runs all 4 tasks automatically.)*

---

## 2. Part A1 — Vision AI Benchmark (6 Models)

Default models tested:
- `gemini-2.5-flash-lite`
- `gemini-2.5-flash`
- `gemini-3.8-flash`
- `gpt-4o-mini`
- `gpt-4.1-mini`
- `qwen-vl`

*(Note: `deepseek/deepseek-v4-flash` was tested earlier and confirmed text-only on the HKUST GenAI endpoint: `HTTP 404: No endpoints found that support image input`.)*

> **Security:** Never save or commit your API key in any file. Set `HKUST_API_KEY` only in your terminal session.

### PowerShell (Windows)
```powershell
$env:HKUST_API_KEY = "YOUR_HKUST_GENAI_KEY"
python samples\blind-helper\benchmarks\run_model_benchmark.py --runs 2
```

### Bash (macOS / Linux)
```bash
export HKUST_API_KEY="YOUR_HKUST_GENAI_KEY"
python3 samples/blind-helper/benchmarks/run_model_benchmark.py --runs 2
```

### Quick Single-Image Test / Dry Run
```powershell
# Validate resizing and planned call matrix without using API credits:
python samples\blind-helper\benchmarks\run_model_benchmark.py --dry-run --image path\to\menu.jpg --tasks describe_en,describe_yue,ocr_yue,obstacle_yue --runs 1
```

### Outputs (`samples/blind-helper/benchmarks/results/`)
- `benchmark_raw.csv` — every run with HTTP status, latency (ms), payload KB, token counts, `finish_reason`, raw output, and error message.
- `benchmark_summary.md` — Markdown tables ready to copy into the progress report & poster (overall per-model latency/success table + per-task sample outputs to inspect Cantonese naturalness, menu price accuracy, and obstacle false positives).

---

## 3. Part A2 — Hybrid Obstacle Mode FPS & Latency (Emulator / Phone)

1. Launch the simulator with a local walking clip (`.mp4`), e.g.:
   ```powershell
   xg-glass run --sim --local_video "$env:USERPROFILE\.xg-glass\video_cache\yt_7VyDBm8hzaQ.mp4"
   ```
   *(Remember to inspect `git diff samples/blind-helper/app/build.gradle.kts` afterwards, since `xg-glass run --sim` can duplicate `buildConfigField` lines.)*
2. Connect the Simulator, tap **Start Obstacle Mode**, let it run for ~20–30 seconds, then tap **Stop Obstacle Mode**.
3. Pull the exact summary from `logcat`:
   ```powershell
   $adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
   & $adb logcat -d -s BlindHelper | Select-String "Hybrid obstacle summary|Local obstacle|Cloud VLM"
   ```
4. Record `Local checks`, `FPS`, `avg ms`, `urgent count`, `Cloud checks`, `avg Cloud ms`, and the
   appended per-stage averages (`detect decode/preprocess/inference/postprocess`, `tracker`,
   `depth decode/preprocess/inference/postprocess`, `preview`) in `docs/blind-helper-progress.md`.

### On-device model benchmark modes

`run_obstacle_benchmark.py --modes all` now includes six selectable offline detectors:
`fast_depth` (Lite0 INT8), `balanced` (Lite2 INT8), `high_accuracy` (70-class OV70),
`yolo11n` (YOLO11n INT8), `ssd_mobilenet_v2` (MediaPipe SSD-MobileNet-V2 FP16), and `mlkit`.
Pass e.g. `--modes high_accuracy,yolo11n,ssd_mobilenet_v2,fast_depth` for a narrower run.

---

## 4. On-Device Accuracy Evaluation (Phase 0 + Phase 1)

For a complete cross-model comparison protocol (same frames, warm-up/repeats, stage metrics,
accuracy scoring and reporting template), see [`MODEL_BENCHMARK_METHOD.md`](MODEL_BENCHMARK_METHOD.md).

Quick entrypoint:
```bash
python3 samples/blind-helper/benchmarks/benchmark_models.py \
  --tag hkust_models --device emulator-5554 \
  --modes ov70,yolo11n,ssd_mobilenet_v2,lite0,lite2,yolo,mlkit --score
```

`ObstacleEvalRunner` runs the exact on-device detector (`high_accuracy`/`ov70` = OV70, `fast_depth`/`lite0` = Lite0, `balanced`/`lite2` = Lite2, `yolo` = YOLOv8n, `yolo11` = YOLO11n INT8, `ssd` = SSD-MobileNetV2 FP16, `mlkit`), MiDaS depth + floor calibration, `ObstacleTracker` voting/smoothing, and `ObstaclePolicy` pipeline on cached `.mp4` walking videos or `.jpg`/`.jpeg` photos, writing per-frame JSONL logs under `results/eval_<tag>/` including per-stage `detTimings`, `depthTimings`, `trackerMs`, and `totalMs`.

### Run the Evaluator
```powershell
python samples\blind-helper\benchmarks\run_obstacle_eval.py --tag baseline --device emulator-5554 --modes high_accuracy,fast_depth
python samples\blind-helper\benchmarks\run_obstacle_eval.py --tag hkust --device emulator-5554 --modes ov70,yolo11n,ssd_mobilenet_v2,lite0,lite2,yolo,mlkit
```

- **Input staging (SELinux note):** Android blocks `mediaserver` and untrusted apps from reading `/data/local/tmp/xg_eval/*.mp4` directly (`avc: denied`), and `/sdcard/Android/data/<pkg>/files/eval` recreated by `adb shell` gets `shell:ext_data_rw` ownership. `run_obstacle_eval.py` therefore copies pushed inputs into app-private `cache/eval_inputs/` via `adb shell run-as com.example.xgglassapp cp ...`.
- **Video decoding (`MediaCodec` note):** On the Android emulator's H.264 codec, `MediaMetadataRetriever.getScaledFrameAtTime` snaps to IDR keyframes (~5.5 s apart, producing only 36/200 unique frames). `ObstacleEvalRunner` uses sequential `MediaExtractor` + `MediaCodec` (`YUV_420_888` → `NV21` → scaled JPEG) to obtain true 500 ms frame-accurate sampling (200/200 unique 1-second frames).
- **Tape-measured photos:** Pass `--inputs path\to\wall_2.0m.jpg path\to\door_1.5m.jpg` (any filename containing `<dist>m`, e.g. `wall_2.0m.jpg`). `ObstacleEvalRunner` records `gt_distance_m` and `score_obstacle_eval.py` reports MAE, median AE, and % within ±20%.

### Ground-Truth Labels (`labels/obstacle_labels.csv`)
Columns:
```csv
video,t_ms,path_blocked,wall_ahead,nearest_front_class,nearest_front_bucket,objects_in_path,labeler
```
- `path_blocked` / `wall_ahead`: `yes` or `no` (central ~40% walking corridor).
- `nearest_front_bucket`: `<1`, `1-2`, `2-4`, `>4`, or `none`.
- `objects_in_path`: `;`-separated list from `person,door,glass_door,refrigerator,wall,chair,table,pillar,stairs,escalator,shelf,other`.
- Current 200-row CSV uses `labeler=agent-draft` — spot-check wall, door, and glass-door frames manually.

### Score & Compare
```powershell
python samples\blind-helper\benchmarks\score_obstacle_eval.py --tag baseline
python samples\blind-helper\benchmarks\score_obstacle_eval.py --tag after
python samples\blind-helper\benchmarks\score_obstacle_eval.py --compare baseline after
```
Reports are written to `samples/blind-helper/benchmarks/results/obstacle_accuracy_<tag>.md` and `obstacle_accuracy_baseline_vs_after.md`. *(Extracted frames in `eval_frames/` and raw `.mp4` files are gitignored and never committed.)*

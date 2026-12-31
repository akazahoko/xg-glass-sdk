# On-Device Model Benchmark Method (Blind Helper)

Purpose: compare several on-device obstacle detectors (`ov70`, `yolo11n`,
`ssd_mobilenet_v2`, `lite0`, `lite2`, `yolo`, `mlkit`) on the **same HKUST indoor frames**, with
comparable latency/stage breakdowns and accuracy metrics.

> Cloud hybrid assist is an independent switch. For offline model comparison, run with
> `hybridCloud=false` (the default in `benchmark_models.py` / `run_obstacle_benchmark.py`) and
> do not configure an API key.

---

## 1. What we measure

| Dimension | Metric | Source |
|---|---|---|
| Detector speed | mean + p95 `detLatencyMs` | `ObstacleEvalRunner` JSONL |
| Stage split | mean decode / preprocess / inference / postprocess | `detTimings` |
| Depth speed | mean `depthLatencyMs`, `depthTimings` | JSONL |
| Pipeline overhead | `trackerMs`, `totalMs` | JSONL |
| Accuracy | path-blocked precision/recall/F1, wall recall, false-alert rate, per-class recall, distance bucket/jitter | `score_obstacle_eval.py` |
| Live walk behavior (optional) | local FPS, urgent alerts, side beacons, TTC/drop-off counts | `run_obstacle_benchmark.py` logcat summary |

`ObstacleEvalRunner` runs the real on-device pipeline (detector + MiDaS depth + floor calibration
+ `ObstacleTracker` + `ObstaclePolicy`) on sampled video frames (500 ms steps) or photos. Each
selected model gets a fresh JPEG decode for the same frame, then depth shares that cached decode
inside the same run — matching live obstacle mode while keeping detector decode cost comparable
between models.

---

## 2. Dataset & labeling protocol

Use the same input set for every model:

1. **HKUST indoor walking clips** (`15–30 s`, `.mp4`, handheld at chest/glasses height):
   - corridor with people, rows of chairs/tables, closed/glass doors, pillars, lift lobby,
     stairwell/escalator, glass wall/reflective surfaces, wet-floor sign, narrow passage.
2. **Tape-measured photos** for distance checks: e.g. `wall_1.0m.jpg`, `door_1.5m.jpg`,
   `pillar_2.0m.jpg`, `person_2.5m.jpg`.
3. Label sampled 1 s frames in `samples/blind-helper/benchmarks/labels/obstacle_labels.csv`
   (columns already used by the scorer: `video,t_ms,path_blocked,wall_ahead,
   nearest_front_class,nearest_front_bucket,objects_in_path,labeler`). Spot-check labels and
   use the same CSV for all model runs. Include both **blocked** and **clear** frames; clear
   frames measure false-alert rate.
4. Keep raw `.mp4` and extracted frames outside git (they are gitignored).

---

## 3. Controlled run procedure

1. Build/install the debug APK with JDK 21 (`run_obstacle_eval.py` does this).
2. Fix device conditions:
   - same physical device for all models (`arm64-v8a` phone preferred; emulator only for
     relative comparisons);
   - offline / airplane mode, screen brightness fixed, battery sufficiently charged;
   - `blind_helper_power_saver=false` for evaluation; `run_obstacle_eval.py` uses the eval runner
     directly, not the still-power-saver loop;
   - allow the device to cool between long runs; check thermal throttling if results drift.
3. Run all models in **one** `run_obstacle_eval` session so every model sees the exact same
   sampled JPEG frames and depth calibration order:
   ```bash
   python3 samples/blind-helper/benchmarks/benchmark_models.py \
     --tag hkust_models \
     --device emulator-5554 \
     --modes ov70,yolo11n,ssd_mobilenet_v2,lite0,lite2,yolo,mlkit \
     --inputs ~/.xg-glass/video_cache/yt_hkust_corridor.mp4 ~/.xg-glass/video_cache/yt_hkust_lift.mp4 \
     --score
   ```
   Or on existing still photos (no accuracy join if labels only cover videos):
   ```bash
   python3 samples/blind-helper/benchmarks/benchmark_models.py \
     --tag hkust_photos \
     --modes ov70,yolo11n,ssd_mobilenet_v2,lite0,lite2,yolo,mlkit \
     --inputs /tmp/hkust/*.jpg \
     --skip-build --skip-frames
   ```
4. The script writes:
   - `results/eval_<tag>/<input>_<mode>.jsonl` — per-frame detections, alerts, stage timings;
   - `results/model_benchmark_<tag>.md` — latency + stage table + top labels;
   - `results/model_benchmark_<tag>.csv` — one row per mode with latency/stage metrics and
     (with `--score`) merged accuracy metrics for downstream plotting/reporting;
   - with `--score`: `results/obstacle_accuracy_<tag>.md` — accuracy metrics.
5. Repeat the full run **2–3 times** (new `--tag`, e.g. `hkust_models_r2`) and report the median
   of run-level means (or all runs in a table) to smooth emulator/JIT noise. Do one short warmup
   run and discard it if the first run is slower from interpreter loading.

For live app FPS/alert behavior on walking clips use the existing UI benchmark:
```bash
python3 samples/blind-helper/benchmarks/run_obstacle_benchmark.py \
  --device emulator-5554 --modes fast_depth,balanced,high_accuracy,yolo11n,ssd_mobilenet_v2,mlkit
```
That script sets `blind_helper_hybrid_cloud=false` and patches only the selected model (no
legacy performance mode).

---

## 4. Reporting template

Latency table (from `model_benchmark_<tag>.md`):

| Mode | Used model | Frames | Det avg (ms) | Det p95 (ms) | Decode | Preprocess | Inference | Postprocess | Depth avg | Tracker | Total avg | Detections/frame | Top labels |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|

Accuracy table (from `obstacle_accuracy_<tag>.md`):

| Mode | Path-blocked Precision | Recall | F1 | True wall recall | False-alert rate (clear) | Person recall | Door recall | Distance jitter |
|---|---:|---:|---:|---:|---:|---:|---:|---:|

Conclude per use case: e.g. `ov70` for HKUST indoor doors/pillars/stairs despite higher CPU,
`yolo11n`/`lite0` for fast people/furniture detection, `ssd_mobilenet_v2` as lightweight
baseline, `mlkit` only as low-latency generic fallback. Always state device, ABI, debug/release
build, model asset checksums, input clip lengths, frame count, and whether cloud hybrid was off.

---

## 5. Pitfalls to keep fixed

- **Do not rank models from different frame sets.** Use one `benchmark_models.py` run/tag.
- **Cloud hybrid off** for local model comparisons; otherwise cloud calls add network jitter and
  may mask local failures.
- **Stage timings:** first-run JIT/interpreter load inflates decode/preprocess; use warm-up/repeats.
- **Emulator numbers are relative only** (x86_64 host CPU, no mobile NPU/GPU delegates).
- **Score labels are the bottleneck:** `labels/obstacle_labels.csv` must use matching `video` and
  `t_ms` (500 ms sampling) values; re-labeling changes all modes, not just one.
- Distance-bucket/tape-measured photo accuracy needs filenames containing `<dist>m` (e.g.
  `pillar_2.0m.jpg`) as documented in `benchmarks/README.md`.

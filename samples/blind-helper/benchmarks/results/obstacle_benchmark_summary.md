# Blind Helper — Offline Obstacle Mode Benchmark Summary

- **Date:** 2026-12-28 17:43 *(OV70 rows refreshed after YOLO tensor-layout fix)*
- **Device:** `emulator-5554` (Android emulator, x86_64 debug APK)
- **Run duration per trial:** ~18s active obstacle mode (`blind_helper_power_saver=false`)
- **Total runs:** 12 (3 videos × 4 modes)
- **Raw CSV:** [`obstacle_benchmark_raw.csv`](obstacle_benchmark_raw.csv)

## 1. Test Videos

| Video ID | URL | Title | Duration | Resolution / Codec | File Size | Local Cache File |
|---|---|---|---:|---|---:|---|
| `x_UO_YQAD_k` | https://youtu.be/x_UO_YQAD_k | 2026年12月28日 | 71 s | 1280x720 (30 fps, H.264/avc1) | 16.48 MiB | `yt_x_UO_YQAD_k.mp4` |
| `L_w5Dc2m5XI` | https://youtu.be/L_w5Dc2m5XI | 2026年12月28日 | 63 s | 1280x720 (30 fps, H.264/avc1) | 13.73 MiB | `yt_L_w5Dc2m5XI.mp4` |
| `oL5bVJVoNMQ` | https://youtu.be/oL5bVJVoNMQ | 2026年12月28日 | 64 s | 1280x720 (30 fps, H.264/avc1) | 10.28 MiB | `yt_oL5bVJVoNMQ.mp4` |

*(All downloaded `.mp4` files are stored outside the git repo under `%USERPROFILE%\.xg-glass\video_cache\`.)*

## 2. Aggregate 4-Mode Comparison (Mean Across All Videos)

| Mode | Runs | Source | Local FPS | Avg Local Latency (ms) | Local Checks | Depth Checks | Avg Depth Latency (ms) | Urgent Count | Obs Alerts | Depth Alerts | TTC Alerts | Drop-off Alerts | Side Beacons | Errors |
|---|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| Fast (Lite0 INT8 + Depth) | 3 | `stream` | 3.40 | 113.7 | 72.7 | 18.3 | 316.3 | 8 | 7 | 0 | 2 | 0 | 12 | 0 |
| Balanced (Lite2 INT8 + Depth) | 3 | `stream` | 2.50 | 343.3 | 57.3 | 19.7 | 352.7 | 7 | 7 | 0 | 2 | 0 | 8 | 0 |
| High Accuracy (70-Class OV 320px + Depth) | 3 | `stream` | 2.13 | 404.7 | 48.3 | 20.0 | 340.0 | 14 | 12 | 0 | 2 | 0 | 18 | 0 |
| ML Kit (Offline + Depth) | 3 | `stream` | 3.13 | 81.3 | 68.3 | 19.7 | 337.3 | 14 | 13 | 0 | 4 | 0 | 25 | 0 |

## 3. Per-Video Results

| Video | Mode | Elapsed (s) | Source | Local Checks | Local FPS | Avg Local (ms) | Depth Checks | Avg Depth (ms) | Urgent | Obs | Depth | TTC | Drop-off | Side | Top Labels |
|---|---|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|
| `x_UO_YQAD_k` | Fast (Lite0 INT8 + Depth) | 21.1 | `stream` | 66 | 3.1 | 123 | 18 | 357 | 2 | 2 | 0 | 1 | 0 | 5 | person:6, potted plant:2 |
| `x_UO_YQAD_k` | Balanced (Lite2 INT8 + Depth) | 21.9 | `stream` | 54 | 2.4 | 356 | 19 | 369 | 2 | 2 | 0 | 1 | 0 | 2 | person:3, potted plant:2 |
| `x_UO_YQAD_k` | High Accuracy (70-Class OV 320px + Depth) | 23.5 | `stream` | 51 | 2.1 | 409 | 22 | 334 | 2 | 2 | 0 | 1 | 0 | 8 | person:9, potted plant:2 |
| `x_UO_YQAD_k` | ML Kit (Offline + Depth) | 20.6 | `stream` | 64 | 3.1 | 92 | 18 | 337 | 5 | 5 | 0 | 0 | 0 | 7 | object:8, fashion good:2, place:1, plant:1 |
| `L_w5Dc2m5XI` | Fast (Lite0 INT8 + Depth) | 21.4 | `stream` | 73 | 3.3 | 118 | 19 | 300 | 2 | 2 | 0 | 0 | 0 | 3 | chair:5 |
| `L_w5Dc2m5XI` | Balanced (Lite2 INT8 + Depth) | 24.1 | `stream` | 64 | 2.6 | 333 | 21 | 345 | 2 | 2 | 0 | 0 | 0 | 4 | surfboard:3, chair:2, tv:1 |
| `L_w5Dc2m5XI` | High Accuracy (70-Class OV 320px + Depth) | 21.5 | `stream` | 44 | 2.0 | 430 | 19 | 347 | 6 | 5 | 0 | 0 | 0 | 3 | escalator:5, traffic sign:3 |
| `L_w5Dc2m5XI` | ML Kit (Offline + Depth) | 21.5 | `stream` | 69 | 3.2 | 70 | 20 | 321 | 2 | 2 | 0 | 0 | 0 | 5 | object:7 |
| `oL5bVJVoNMQ` | Fast (Lite0 INT8 + Depth) | 20.4 | `stream` | 79 | 3.8 | 100 | 18 | 292 | 4 | 3 | 0 | 1 | 0 | 4 | train:6, refrigerator:2 |
| `oL5bVJVoNMQ` | Balanced (Lite2 INT8 + Depth) | 21.2 | `stream` | 54 | 2.5 | 341 | 19 | 344 | 3 | 3 | 0 | 1 | 0 | 2 | train:3, refrigerator:3 |
| `oL5bVJVoNMQ` | High Accuracy (70-Class OV 320px + Depth) | 21.5 | `stream` | 50 | 2.3 | 375 | 19 | 339 | 6 | 5 | 0 | 1 | 0 | 7 | closed door:8, shelf:5 |
| `oL5bVJVoNMQ` | ML Kit (Offline + Depth) | 22.9 | `stream` | 72 | 3.1 | 82 | 21 | 354 | 7 | 6 | 0 | 4 | 0 | 13 | object:21, home good:2 |

## 4. Key Findings & Tradeoffs (Progress Report / Poster Notes)

- **Throughput & latency ranking (emulator x86_64 CPU, `stream` source):**
  - **Fast (Lite0 INT8 + Depth):** highest end-to-end throughput at **3.40 FPS** (**113.7 ms** avg detection, 72.7 checks / ~21 s), firing 7 obstacle alerts, 2 TTC approach alerts, and 12 side beacons with semantic labels (`person`, `chair`, `potted plant`, `train`, `refrigerator`).
  - **ML Kit (Offline + Depth):** lowest per-frame inference latency (**81.3 ms** avg, **3.13 FPS**), firing the most alerts (13 obstacle, 4 TTC, 25 side beacons), **but** labels are mostly generic (`object:36` across 3 videos, plus coarse categories like `fashion good`, `home good`, `place`, `plant`).
  - **Balanced (Lite2 INT8 + Depth):** **2.50 FPS** (**343.3 ms** avg — ~3.0× slower per frame than Lite0 on CPU), firing 7 obstacle alerts, 2 TTC approach alerts, and 8 side beacons with semantic labels (`person`, `chair`, `potted plant`, `train`, `refrigerator`, `surfboard`, `tv`).
  - **High Accuracy (70-Class OV 320px + Depth):** **2.13 FPS** (**404.7 ms** avg — ~3.6× slower than Lite0), completing 44–51 checks/video with **0 detector errors** — after fixing the YOLO output tensor misclassification bug, OV70 fired **14 urgent alerts (12 obstacle, 2 TTC) and 18 side beacons** with markedly better indoor/transit semantics than COCO (`escalator` & `traffic sign` on `L_w5Dc2m5XI` vs Lite0/Lite2's `chair`/`surfboard`/`tv`, and `closed door` & `shelf` on `oL5bVJVoNMQ` vs Lite0/Lite2's `train`/`refrigerator`).
- **Critical bug fixed by this benchmark (`YoloPostProcessor.kt` / `AndroidYoloDetector.kt`):**
  - Previously, `AndroidYoloDetector` checked `s[1] in 1..500 && s[2] >= 6` *before* the standard `4+C` layout check. Because `blind_nav_ov.tflite` outputs `[1, 106, 2100]` (`4` boxes + `70` classes + `32` seg coeffs) and `yolov8n_float16.tflite` outputs `[1, 84, 8400]`, **both** models were misclassified as NMS-free end-to-end `[1, maxDet, stride]` tensors and fed to `decodeEndToEnd()`, silently returning 0 detections on all 117 frames.
  - Extracting pure-Kotlin `YoloPostProcessor.classifyOutputShape()` + `selectDetectionTensor()` (checking `STANDARD` first and bounding `END_TO_END` stride to `6..64`) fixed both models and simultaneously improved OV70 speed from **1.80 FPS / 472.7 ms** to **2.13 FPS / 404.7 ms**. This fix also unblocks Targeted Enlarge, Pointing Enlarge snapping, Find-Object Radar, and Offline Scene Fallback.
- **Async MiDaS-small depth isolation:** Depth estimation ran consistently at **17.7–19.7 checks per ~21 s** (**316–373 ms** avg) on its independent coroutine interval (`900 ms` in `fast_depth`, `800 ms` otherwise) without blocking foreground object detection. Across these 3 clips, MiDaS triggered 0 depth-only alerts and 0 drop-off alerts (clips did not trigger step-down heuristics at `sens=1.0x`).
- **Stream-bottleneck insight:** Even though ML Kit inference (`81.3 ms`) is ~28% faster than Lite0 (`113.7 ms`), both plateaued at **~3.1–3.4 FPS** on the emulator because JPEG decoding, frame delivery, and preview rendering share the pipeline budget (`source_mode=stream`).
- **Bug fixed during benchmarking (`BlindHelperEntry.kt`):** Prior to this run, `Hybrid obstacle summary` never logged on stop across all 4 modes. Inspection of logcat/bytecode revealed two root causes in `startObstacleModeCommand()`: (1) its `invokeSuspend` had grown to **90,356–91,346 instructions** (exceeding ART's 65K compiler limit), triggering `JobCancellationException` / `NoSuchFieldError` aborts in `finally`; and (2) `AndroidObjectDetector.close()` raced an in-flight `depthJob` in native XNNPACK code (`SIGSEGV`). Extracting `runLocalObstacleStep(...)` + `cleanupObstacleRun(...)` and awaiting `withTimeoutOrNull(4_000L) { depthJob?.join() }` before closing interpreters resolved both issues cleanly (12/12 trials logged `summary=True`, `errs=0`).
- **Mode selection guidance for 13 Jan report & 27 Jan poster:**
  - Recommend **Fast (Lite0 INT8 + Depth)** as the best speed-first profile on CPU-bound devices (**3.40 FPS**, `113.7 ms`, basic COCO labels + TTC/side beacons).
  - Recommend **High Accuracy (70-Class OV 320px + Depth)** when indoor/transit label accuracy matters most (**`closed door`**, **`escalator`**, **`shelf`**, **`traffic sign`** instead of COCO `refrigerator`/`train`/`surfboard`, **14 urgent + 18 side beacons**, **2.13 FPS** on CPU emulator).
  - Recommend **Balanced (Lite2 INT8 + Depth)** as a middle-ground COCO profile when higher-capacity mobile hardware/delegates reduce Lite2's per-frame gap.
  - Keep **ML Kit (Offline + Depth)** as the lightweight zero-model-overhead fallback baseline (fastest latency, coarse labels).
- **Caveat for physical-device reporting:** Emulator numbers reflect host-CPU execution in `x86_64` debug builds without mobile NPU/GPU delegates. Re-run `run_obstacle_benchmark.py` on a physical `arm64-v8a` Android phone before finalizing absolute latency claims on the 27 Jan poster.

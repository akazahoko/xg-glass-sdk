# On-device model benchmark — `hkust_emulator`

All models were run through `ObstacleEvalRunner` on the same sampled frames with a fresh
frame decode per model; depth shares the detector's cached frame inside each model run
(matching the live obstacle pipeline). Latency is wall-clock milliseconds per frame.

| Mode | Used model | Frames | Det avg | Det p95 | Det decode | Det preprocess | Det inference | Det postprocess | Depth avg | Tracker | Total avg | Detections/frame | Top labels |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|
| `lite0` | FAST_LITEx398 | 398 | 55.6 | 57.0 | 0.1 | 3.0 | 44.3 | 0.0 | 91.7 | 0.00 | 163.6 | 0.7 | train:95, person:88, potted plant:29, chair:23, refrigerator:7 |
| `lite2` | BALANCED_LITE2x398 | 398 | 147.3 | 150.0 | 0.0 | 5.6 | 131.7 | 0.0 | 91.8 | 0.00 | 256.2 | 0.7 | person:98, train:70, potted plant:38, chair:29, tv:6 |
| `mlkit` | MLKITx398 | 398 | 21.3 | 29.0 | 0.1 | 0.0 | 19.6 | 0.0 | 92.2 | 0.00 | 129.6 | 1.8 | object:515, home good:161, fashion good:46, plant:5, place:3 |
| `ov70` | YOLO_OPEN_VOCABx398 | 398 | 96.5 | 119.0 | 0.0 | 6.5 | 83.2 | 0.1 | 92.9 | 0.00 | 205.5 | 0.9 | person:141, turnstile:68, escalator:49, door:34, potted plant:18 |
| `ssd_mobilenet_v2` | SSD_MOBILENET_V2x398 | 398 | 78.1 | 82.0 | 0.1 | 4.1 | 24.7 | 29.4 | 92.0 | 0.00 | 186.0 | 0.6 | person:104, train:59, potted plant:24, chair:16, car:5 |
| `yolo` | YOLOx398 | 398 | 155.6 | 161.0 | 0.0 | 27.1 | 104.8 | 2.0 | 91.8 | 0.00 | 263.5 | 0.7 | person:139, train:47, chair:32, potted plant:22, dining table:10 |
| `yolo11n` | YOLO11_NANOx398 | 398 | 211.3 | 219.0 | 0.0 | 67.0 | 133.6 | 2.0 | 92.0 | 0.00 | 321.6 | 0.7 | person:137, chair:32, train:27, potted plant:27, dining table:12 |

## Reading the table

- **Det avg / p95** is the detector call latency (`DetectionResult.latencyMs`); **Det decode** is the
  one-time JPEG decode paid by that model (depth reuse within the same run reports its own decode).
- **Total avg** is the full per-frame eval pipeline (`detect + depth + tracker + JSON`).
- **Accuracy** is not in this table: pair this tag with labeled frames via
  `python3 score_obstacle_eval.py --tag hkust_emulator` (or pass `--score` when running the benchmark).
- Run on the target device (`arm64-v8a` phone/glasses) for absolute latency; emulator numbers
  compare models relative to each other only.

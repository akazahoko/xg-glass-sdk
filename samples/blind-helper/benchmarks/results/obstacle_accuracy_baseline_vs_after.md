# Obstacle Accuracy Comparison: `baseline` → `after`

| Mode | Metric | Baseline | After | Delta |
|---|---|---:|---:|---:|
| `fast_depth` | Path-blocked F1 | 27.5% | 28.6% | +1.0 pp |
| `fast_depth` | Path-blocked Precision | 25.4% | 24.6% | -0.8 pp |
| `fast_depth` | Path-blocked Recall | 30.0% | 34.0% | +4.0 pp |
| `fast_depth` | Wall Recall | 36.4% | 54.5% | +18.2 pp |
| `fast_depth` | False-Alarm Rate (clear) | 29.3% | 34.7% | +5.3 pp |
| `fast_depth` | Door Recall | 0.0% | 0.0% | +0.0 pp |
| `fast_depth` | Fridge Recall | n/a | n/a | n/a |
| `fast_depth` | Person Recall | 79.5% | 79.5% | +0.0 pp |
| `fast_depth` | Chair Recall | 11.1% | 11.1% | +0.0 pp |
| `fast_depth` | Door → Fridge Confusion | 0.0% | 0.0% | +0.0 pp |
| `fast_depth` | Fridge FP Rate | 1.5% | 1.5% | +0.0 pp |
| `fast_depth` | Distance Bucket Acc | 5.8% | 5.8% | +0.0 pp |
| `fast_depth` | Distance Jitter (med |Δd|) | 0.173 m | 0.062 m | -0.110 m |
| `fast_depth` | Det Latency (ms) | 54.4 | 59.6 | +5.2 |
| `fast_depth` | Depth Latency (ms) | 136.5 | 146.2 | +9.7 |
| `high_accuracy` | Path-blocked F1 | 33.1% | 34.5% | +1.5 pp |
| `high_accuracy` | Path-blocked Precision | 27.3% | 27.0% | -0.3 pp |
| `high_accuracy` | Path-blocked Recall | 42.0% | 48.0% | +6.0 pp |
| `high_accuracy` | Wall Recall | 0.0% | 18.2% | +18.2 pp |
| `high_accuracy` | False-Alarm Rate (clear) | 37.3% | 43.3% | +6.0 pp |
| `high_accuracy` | Door Recall | 3.8% | 3.8% | +0.0 pp |
| `high_accuracy` | Fridge Recall | n/a | n/a | n/a |
| `high_accuracy` | Person Recall | 87.2% | 87.2% | +0.0 pp |
| `high_accuracy` | Chair Recall | 33.3% | 33.3% | +0.0 pp |
| `high_accuracy` | Door → Fridge Confusion | 0.0% | 0.0% | +0.0 pp |
| `high_accuracy` | Fridge FP Rate | 0.0% | 0.0% | +0.0 pp |
| `high_accuracy` | Distance Bucket Acc | 6.5% | 5.8% | -0.7 pp |
| `high_accuracy` | Distance Jitter (med |Δd|) | 0.167 m | 0.128 m | -0.039 m |
| `high_accuracy` | Det Latency (ms) | 150.4 | 167.2 | +16.8 |
| `high_accuracy` | Depth Latency (ms) | 139.0 | 149.4 | +10.4 |

## Floor Calibration Valid Rate (`after`)

| Mode | Video | Valid / Total | Rate |
|---|---|---:|---:|
| `fast_depth` | `L_w5Dc2m5XI` | 121/127 | 95.3% |
| `fast_depth` | `oL5bVJVoNMQ` | 120/128 | 93.8% |
| `fast_depth` | `x_UO_YQAD_k` | 141/143 | 98.6% |
| `high_accuracy` | `L_w5Dc2m5XI` | 121/127 | 95.3% |
| `high_accuracy` | `oL5bVJVoNMQ` | 120/128 | 93.8% |
| `high_accuracy` | `x_UO_YQAD_k` | 141/143 | 98.6% |

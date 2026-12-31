# Obstacle Accuracy Evaluation — `after2`

- **Labels:** `obstacle_labels.csv` (200 rows, joined ±250 ms)
- **Note:** Draft labels (`labeler=agent-draft`) should be spot-checked, especially wall/door/fridge frames.

## Summary Metrics

| Mode | Stream | Joined | Path Prec | Path Rec | Path F1 | True Wall Rec | Wall/Obs Rec | Side-Surf Hits | FA Rate (clear) | Dist Bucket Acc | Jitter (med |Δd|) | Det (ms) | Depth (ms) |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| `fast_depth` | raw | 200 | 22.0% | 26.0% | 23.9% | 9.1% (1/11) | 45.5% (5/11) | 4/11 | 30.7% (46/150) | 4.3% (6/138) | 0.098 m (n=161) | 58.9 | 144.8 |
| `fast_depth` | stable | 200 | 22.0% | 26.0% | 23.9% | 9.1% (1/11) | 45.5% (5/11) | 4/11 | 30.7% (46/150) | 5.1% (7/138) | 0.051 m (n=166) | 58.9 | 144.8 |
| `high_accuracy` | raw | 200 | 33.3% | 44.0% | 37.9% | 9.1% (1/11) | 9.1% (1/11) | 4/11 | 29.3% (44/150) | 5.1% (7/138) | 0.297 m (n=158) | 162.5 | 146.0 |
| `high_accuracy` | stable | 200 | 33.3% | 44.0% | 37.9% | 9.1% (1/11) | 9.1% (1/11) | 4/11 | 29.3% (44/150) | 3.6% (5/138) | 0.145 m (n=164) | 162.5 | 146.0 |

## Per-Class Recall & Door/Fridge Confusion

| Mode | Stream | person | door | refrigerator | chair | door→fridge | fridge FP (no fridge) |
|---|---|---:|---:|---:|---:|---:|---:|
| `fast_depth` | raw | 79.5% (31/39) | 0.0% (0/26) | n/a (0/0) | 11.1% (1/9) | 0.0% (0/26) | 1.5% (3/200) |
| `fast_depth` | stable | 79.5% (31/39) | 0.0% (0/26) | n/a (0/0) | 11.1% (1/9) | 0.0% (0/26) | 1.5% (3/200) |
| `high_accuracy` | raw | 87.2% (34/39) | 3.8% (1/26) | n/a (0/0) | 33.3% (3/9) | 0.0% (0/26) | 0.0% (0/200) |
| `high_accuracy` | stable | 87.2% (34/39) | 3.8% (1/26) | n/a (0/0) | 33.3% (3/9) | 0.0% (0/26) | 0.0% (0/200) |

## Floor Calibration Valid Rate (per video)

| Mode | Video | Valid / Total | Rate |
|---|---|---:|---:|
| `fast_depth` | `L_w5Dc2m5XI` | 121/127 | 95.3% |
| `fast_depth` | `oL5bVJVoNMQ` | 120/128 | 93.8% |
| `fast_depth` | `x_UO_YQAD_k` | 141/143 | 98.6% |
| `high_accuracy` | `L_w5Dc2m5XI` | 121/127 | 95.3% |
| `high_accuracy` | `oL5bVJVoNMQ` | 120/128 | 93.8% |
| `high_accuracy` | `x_UO_YQAD_k` | 141/143 | 98.6% |

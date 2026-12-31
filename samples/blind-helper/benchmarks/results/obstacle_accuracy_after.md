# Obstacle Accuracy Evaluation — `after`

- **Labels:** `obstacle_labels.csv` (200 rows, joined ±250 ms)
- **Note:** Draft labels (`labeler=agent-draft`) should be spot-checked, especially wall/door/fridge frames.

## Summary Metrics

| Mode | Stream | Joined | Path Prec | Path Rec | Path F1 | Wall Rec | FA Rate (clear) | Dist Bucket Acc | Jitter (med |Δd|) | Det (ms) | Depth (ms) |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| `fast_depth` | raw | 200 | 24.6% | 34.0% | 28.6% | 54.5% (6/11) | 34.7% (52/150) | 5.1% (7/138) | 0.131 m (n=161) | 59.6 | 146.2 |
| `fast_depth` | stable | 200 | 24.6% | 34.0% | 28.6% | 54.5% (6/11) | 34.7% (52/150) | 5.8% (8/138) | 0.062 m (n=166) | 59.6 | 146.2 |
| `high_accuracy` | raw | 200 | 27.0% | 48.0% | 34.5% | 18.2% (2/11) | 43.3% (65/150) | 7.2% (10/138) | 0.282 m (n=158) | 167.2 | 149.4 |
| `high_accuracy` | stable | 200 | 27.0% | 48.0% | 34.5% | 18.2% (2/11) | 43.3% (65/150) | 5.8% (8/138) | 0.128 m (n=164) | 167.2 | 149.4 |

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

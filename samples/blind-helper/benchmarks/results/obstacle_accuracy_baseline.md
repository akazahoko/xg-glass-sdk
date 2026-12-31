# Obstacle Accuracy Evaluation — `baseline`

- **Labels:** `obstacle_labels.csv` (200 rows, joined ±250 ms)
- **Note:** Draft labels (`labeler=agent-draft`) should be spot-checked, especially wall/door/fridge frames.

## Summary Metrics

| Mode | Stream | Joined | Path Prec | Path Rec | Path F1 | Wall Rec | FA Rate (clear) | Dist Bucket Acc | Jitter (med |Δd|) | Det (ms) | Depth (ms) |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| `fast_depth` | raw | 200 | 25.4% | 30.0% | 27.5% | 36.4% (4/11) | 29.3% (44/150) | 5.8% (8/138) | 0.173 m (n=161) | 54.4 | 136.5 |
| `high_accuracy` | raw | 200 | 27.3% | 42.0% | 33.1% | 0.0% (0/11) | 37.3% (56/150) | 6.5% (9/138) | 0.167 m (n=167) | 150.4 | 139.0 |

## Per-Class Recall & Door/Fridge Confusion

| Mode | Stream | person | door | refrigerator | chair | door→fridge | fridge FP (no fridge) |
|---|---|---:|---:|---:|---:|---:|---:|
| `fast_depth` | raw | 79.5% (31/39) | 0.0% (0/26) | n/a (0/0) | 11.1% (1/9) | 0.0% (0/26) | 1.5% (3/200) |
| `high_accuracy` | raw | 87.2% (34/39) | 3.8% (1/26) | n/a (0/0) | 33.3% (3/9) | 0.0% (0/26) | 0.0% (0/200) |

#!/usr/bin/env python3
"""Score ObstacleEvalRunner JSONL outputs against obstacle_labels.csv.

Stdlib-only Python 3. Supports:
  - Single tag report:  python score_obstacle_eval.py --tag baseline
  - Compare two tags:   python score_obstacle_eval.py --compare baseline after
  - Tape-measured JPGs: reads optional `gt_distance_m` from JSONL entries
"""

from __future__ import annotations

import argparse
import csv
import json
import math
import statistics
import sys
from collections import defaultdict
from pathlib import Path
from typing import Dict, List, Optional, Tuple

SCRIPT_DIR = Path(__file__).resolve().parent
DEFAULT_RESULTS_DIR = SCRIPT_DIR / "results"
DEFAULT_LABELS_CSV = SCRIPT_DIR / "labels" / "obstacle_labels.csv"

FRONTAL_DIRS = {"FRONT", "FRONT_LEFT", "FRONT_RIGHT"}
WALL_ALERT_LABELS = {"wall", "wall_or_door", "close_surface", "obstacle"}
TARGET_CLASSES = ("person", "door", "refrigerator", "chair")
JOIN_TOLERANCE_MS = 250


def normalize_label(raw: str) -> str:
    s = (raw or "").strip().lower().replace("_", " ")
    if s in ("door", "closed door", "glass door"):
        return "door"
    if s in ("fridge", "refrigerator"):
        return "refrigerator"
    if s in ("wall or door",):
        return "wall_or_door"
    if s in ("dining table",):
        return "table"
    return s


def bucket_for_distance(dist_m: Optional[float]) -> str:
    if dist_m is None or not math.isfinite(dist_m):
        return "none"
    if dist_m < 1.0:
        return "<1"
    if dist_m < 2.0:
        return "1-2"
    if dist_m < 4.0:
        return "2-4"
    return ">4"


def box_iou(a: dict, b: dict) -> float:
    al, at, ar, ab = a["l"], a["t"], a["r"], a["b"]
    bl, bt, br, bb = b["l"], b["t"], b["r"], b["b"]
    il = max(al, bl)
    it = max(at, bt)
    ir = min(ar, br)
    ib = min(ab, bb)
    inter = max(0.0, ir - il) * max(0.0, ib - it)
    if inter <= 0.0:
        return 0.0
    area_a = max(0.0, ar - al) * max(0.0, ab - at)
    area_b = max(0.0, br - bl) * max(0.0, bb - bt)
    denom = area_a + area_b - inter
    return inter / denom if denom > 0.0 else 0.0


def load_labels(labels_path: Path) -> List[dict]:
    rows: List[dict] = []
    with labels_path.open("r", encoding="utf-8", newline="") as f:
        reader = csv.DictReader(f)
        for r in reader:
            video = (r.get("video") or "").strip()
            if not video:
                continue
            objs_raw = (r.get("objects_in_path") or "").strip()
            objs = {
                normalize_label(tok)
                for tok in objs_raw.split(";")
                if tok.strip() and tok.strip().lower() != "none"
            }
            # Track raw glass_door as well if needed
            rows.append({
                "video": video,
                "t_ms": int(float(r["t_ms"])),
                "path_blocked": (r.get("path_blocked") or "").strip().lower() == "yes",
                "wall_ahead": (r.get("wall_ahead") or "").strip().lower() == "yes",
                "nearest_front_class": normalize_label(r.get("nearest_front_class") or ""),
                "nearest_front_bucket": (r.get("nearest_front_bucket") or "none").strip().lower(),
                "objects_in_path": objs,
                "labeler": (r.get("labeler") or "").strip(),
            })
    return rows


def load_eval_dir(eval_dir: Path) -> Tuple[Dict[str, Dict[str, List[dict]]], List[dict]]:
    """Returns (by_mode[mode][video] -> sorted frames, photo_entries)."""
    by_mode: Dict[str, Dict[str, List[dict]]] = defaultdict(lambda: defaultdict(list))
    photo_entries: List[dict] = []
    for path in sorted(eval_dir.glob("*.jsonl")):
        with path.open("r", encoding="utf-8") as f:
            for line in f:
                line = line.strip()
                if not line:
                    continue
                rec = json.loads(line)
                mode = rec.get("mode", "unknown")
                video = rec.get("video", path.stem)
                if rec.get("gt_distance_m") is not None:
                    photo_entries.append(rec)
                else:
                    by_mode[mode][video].append(rec)
    for mode in by_mode:
        for video in by_mode[mode]:
            by_mode[mode][video].sort(key=lambda r: int(r["t_ms"]))
    return by_mode, photo_entries


def nearest_frame(frames: List[dict], t_ms: int, tol_ms: int = JOIN_TOLERANCE_MS) -> Optional[dict]:
    best = None
    best_diff = tol_ms + 1
    for fr in frames:
        diff = abs(int(fr["t_ms"]) - t_ms)
        if diff < best_diff:
            best_diff = diff
            best = fr
    return best if best_diff <= tol_ms else None


def extract_items(frame: dict, use_stable: bool) -> List[dict]:
    if use_stable and "stable" in frame and frame["stable"] is not None:
        return frame["stable"]
    return frame.get("detections") or []


def get_frontal_alerts(frame: dict, use_stable: bool) -> List[dict]:
    alerts: List[dict] = []
    for item in extract_items(frame, use_stable):
        al = item.get("alert")
        if al and (al.get("urgent") or al.get("direction") in FRONTAL_DIRS):
            alerts.append({
                "label": (al.get("label") or item.get("label") or "").strip().lower(),
                "direction": al.get("direction"),
                "distM": al.get("distM") if al.get("distM") is not None else item.get("distM"),
                "urgent": bool(al.get("urgent")),
                "source": "det",
            })
    depth = frame.get("depth") or {}
    da = depth.get("depthAlert")
    if da and (da.get("urgent") or da.get("direction") in FRONTAL_DIRS):
        alerts.append({
            "label": (da.get("label") or "").strip().lower(),
            "direction": da.get("direction"),
            "distM": da.get("distM"),
            "urgent": bool(da.get("urgent")),
            "source": "depth",
        })
    return alerts


def nearest_frontal_alert_distance(frame: dict, use_stable: bool) -> Optional[float]:
    dists = []
    for al in get_frontal_alerts(frame, use_stable):
        if al["direction"] in FRONTAL_DIRS and al["distM"] is not None:
            dists.append(float(al["distM"]))
    return min(dists) if dists else None


def compute_metrics(
    labels: List[dict],
    by_mode: Dict[str, Dict[str, List[dict]]],
    mode: str,
    use_stable: bool = False,
) -> dict:
    videos = by_mode.get(mode, {})
    tp = fp = fn = tn = 0
    wall_total = wall_hit = 0
    true_wall_hit = 0
    side_surface_hit = 0
    wall_fa_total = wall_fa_hit = 0

    cls_total = {c: 0 for c in TARGET_CLASSES}
    cls_hit = {c: 0 for c in TARGET_CLASSES}

    door_frames = 0
    door_as_fridge = 0
    no_fridge_frames = 0
    fridge_fp_frames = 0

    bucket_total = 0
    bucket_match = 0
    bucket_exact_or_none = 0

    joined = 0
    for row in labels:
        frames = videos.get(row["video"])
        if not frames:
            continue
        fr = nearest_frame(frames, row["t_ms"])
        if fr is None:
            continue
        joined += 1

        frontal_alerts = get_frontal_alerts(fr, use_stable)
        pred_blocked = len(frontal_alerts) > 0
        if row["path_blocked"] and pred_blocked:
            tp += 1
        elif not row["path_blocked"] and pred_blocked:
            fp += 1
        elif row["path_blocked"] and not pred_blocked:
            fn += 1
        else:
            tn += 1

        frontal_alert_labels = {
            al["label"].replace("_", " ") for al in frontal_alerts if al["direction"] in FRONTAL_DIRS
        }
        frontal_alert_raw = {al["label"] for al in frontal_alerts if al["direction"] in FRONTAL_DIRS}
        wall_hit_flag = any(lbl in WALL_ALERT_LABELS for lbl in (frontal_alert_labels | frontal_alert_raw))
        depth_obj = fr.get("depth") or {}
        depth_alert = depth_obj.get("depthAlert") or {}
        da_label = (depth_alert.get("label") or "").strip().lower()
        da_dir = (depth_alert.get("direction") or "").strip().upper()
        true_wall_flag = da_label in ("wall", "wall_or_door") and da_dir in FRONTAL_DIRS
        side_surface_flag = da_label in ("close_surface", "wall", "wall_or_door") and da_dir in ("LEFT", "RIGHT")

        if row["wall_ahead"]:
            wall_total += 1
            if wall_hit_flag:
                wall_hit += 1
            if true_wall_flag:
                true_wall_hit += 1
            if side_surface_flag:
                side_surface_hit += 1
        if not row["path_blocked"]:
            wall_fa_total += 1
            if pred_blocked:
                wall_fa_hit += 1

        items = extract_items(fr, use_stable)
        det_labels_norm = {normalize_label(it.get("label", "")) for it in items}
        for c in TARGET_CLASSES:
            if c in row["objects_in_path"]:
                cls_total[c] += 1
                if c in det_labels_norm:
                    cls_hit[c] += 1

        has_door = "door" in row["objects_in_path"]
        has_fridge = "refrigerator" in row["objects_in_path"]
        if has_door and not has_fridge:
            door_frames += 1
            if "refrigerator" in det_labels_norm:
                door_as_fridge += 1
        if not has_fridge:
            no_fridge_frames += 1
            if "refrigerator" in det_labels_norm:
                fridge_fp_frames += 1

        # Distance bucket accuracy (only on frames where we have a frontal distance bucket)
        gt_bucket = row["nearest_front_bucket"]
        pred_dist = nearest_frontal_alert_distance(fr, use_stable)
        pred_bucket = bucket_for_distance(pred_dist)
        if gt_bucket in ("<1", "1-2", "2-4", ">4"):
            bucket_total += 1
            if pred_bucket == gt_bucket:
                bucket_match += 1
        if gt_bucket == pred_bucket:
            bucket_exact_or_none += 1

    # Distance jitter across consecutive 500ms frames
    jitter_samples: List[float] = []
    det_lats: List[float] = []
    depth_lats: List[float] = []
    calib_by_video: Dict[str, Tuple[int, int]] = {}
    wall_raw_frames = 0
    total_frames = 0

    for video, frames in sorted(videos.items()):
        c_ok = 0
        c_tot = 0
        for i, fr in enumerate(frames):
            total_frames += 1
            det_lats.append(float(fr.get("detLatencyMs") or 0))
            depth_lats.append(float(fr.get("depthLatencyMs") or 0))
            calib = fr.get("calib")
            if isinstance(calib, dict):
                c_tot += 1
                if calib.get("valid"):
                    c_ok += 1
            depth = fr.get("depth") or {}
            if depth.get("wallAhead"):
                wall_raw_frames += 1
            if i == 0:
                continue
            prev = frames[i - 1]
            if int(fr["t_ms"]) - int(prev["t_ms"]) > 750:
                continue
            prev_items = extract_items(prev, use_stable)
            curr_items = extract_items(fr, use_stable)
            used_prev = set()
            for ci in curr_items:
                cd = ci.get("distM")
                if cd is None:
                    continue
                cl = normalize_label(ci.get("label", ""))
                best_j = -1
                best_iou = 0.3
                for j, pi in enumerate(prev_items):
                    if j in used_prev:
                        continue
                    pd = pi.get("distM")
                    if pd is None:
                        continue
                    if normalize_label(pi.get("label", "")) != cl:
                        continue
                    iou = box_iou(ci["box"], pi["box"])
                    if iou >= best_iou:
                        best_iou = iou
                        best_j = j
                if best_j >= 0:
                    used_prev.add(best_j)
                    jitter_samples.append(abs(float(cd) - float(prev_items[best_j]["distM"])))
        if c_tot > 0:
            calib_by_video[video] = (c_ok, c_tot)

    prec = tp / (tp + fp) if (tp + fp) > 0 else 0.0
    rec = tp / (tp + fn) if (tp + fn) > 0 else 0.0
    f1 = (2 * prec * rec / (prec + rec)) if (prec + rec) > 0 else 0.0

    return {
        "mode": mode,
        "use_stable": use_stable,
        "joined": joined,
        "total_frames": total_frames,
        "tp": tp, "fp": fp, "fn": fn, "tn": tn,
        "precision": prec,
        "recall": rec,
        "f1": f1,
        "wall_total": wall_total,
        "wall_hit": wall_hit,
        "wall_recall": (wall_hit / wall_total) if wall_total > 0 else None,
        "true_wall_hit": true_wall_hit,
        "true_wall_recall": (true_wall_hit / wall_total) if wall_total > 0 else None,
        "side_surface_hit": side_surface_hit,
        "fa_total": wall_fa_total,
        "fa_hit": wall_fa_hit,
        "fa_rate": (wall_fa_hit / wall_fa_total) if wall_fa_total > 0 else None,
        "cls_total": cls_total,
        "cls_hit": cls_hit,
        "cls_recall": {c: (cls_hit[c] / cls_total[c]) if cls_total[c] > 0 else None for c in TARGET_CLASSES},
        "door_frames": door_frames,
        "door_as_fridge": door_as_fridge,
        "door_to_fridge_rate": (door_as_fridge / door_frames) if door_frames > 0 else None,
        "no_fridge_frames": no_fridge_frames,
        "fridge_fp_frames": fridge_fp_frames,
        "fridge_fp_rate": (fridge_fp_frames / no_fridge_frames) if no_fridge_frames > 0 else None,
        "bucket_total": bucket_total,
        "bucket_match": bucket_match,
        "bucket_acc": (bucket_match / bucket_total) if bucket_total > 0 else None,
        "bucket_all_acc": (bucket_exact_or_none / joined) if joined > 0 else None,
        "jitter_n": len(jitter_samples),
        "jitter_median": statistics.median(jitter_samples) if jitter_samples else None,
        "det_latency_ms": statistics.mean(det_lats) if det_lats else 0.0,
        "depth_latency_ms": statistics.mean(depth_lats) if depth_lats else 0.0,
        "calib_by_video": calib_by_video,
        "wall_raw_frames": wall_raw_frames,
    }


def compute_photo_distance_errors(photo_entries: List[dict]) -> Dict[str, dict]:
    by_mode: Dict[str, List[Tuple[str, float, float]]] = defaultdict(list)
    for rec in photo_entries:
        gt = float(rec["gt_distance_m"])
        mode = rec.get("mode", "unknown")
        pred = nearest_frontal_alert_distance(rec, use_stable=False)
        if pred is None:
            depth = rec.get("depth") or {}
            if depth.get("centerDistanceM") is not None:
                pred = float(depth["centerDistanceM"])
        if pred is not None:
            by_mode[mode].append((rec.get("video", ""), gt, pred))
    out = {}
    for mode, rows in by_mode.items():
        errs = [abs(p - g) for _, g, p in rows]
        within20 = sum(1 for _, g, p in rows if g > 0 and abs(p - g) / g <= 0.20)
        out[mode] = {
            "n": len(rows),
            "mae": statistics.mean(errs),
            "median_ae": statistics.median(errs),
            "within_20pct": within20 / len(rows),
            "rows": rows,
        }
    return out


def fmt_pct(v: Optional[float]) -> str:
    return "n/a" if v is None else f"{v * 100:.1f}%"


def fmt_num(v: Optional[float], suffix: str = "") -> str:
    return "n/a" if v is None else f"{v:.3f}{suffix}"


def render_single_report(tag: str, metrics_list: List[dict], photo_errs: Dict[str, dict], labels_count: int) -> str:
    lines = [
        f"# Obstacle Accuracy Evaluation — `{tag}`",
        "",
        f"- **Labels:** `{DEFAULT_LABELS_CSV.name}` ({labels_count} rows, joined ±{JOIN_TOLERANCE_MS} ms)",
        "- **Note:** Draft labels (`labeler=agent-draft`) should be spot-checked, especially wall/door/fridge frames.",
        "",
        "## Summary Metrics",
        "",
        "| Mode | Stream | Joined | Path Prec | Path Rec | Path F1 | True Wall Rec | Wall/Obs Rec | Side-Surf Hits | FA Rate (clear) | Dist Bucket Acc | Jitter (med |Δd|) | Det (ms) | Depth (ms) |",
        "|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|",
    ]
    for m in metrics_list:
        stream = "stable" if m["use_stable"] else "raw"
        lines.append(
            f"| `{m['mode']}` | {stream} | {m['joined']} | {fmt_pct(m['precision'])} | {fmt_pct(m['recall'])} | "
            f"{fmt_pct(m['f1'])} | {fmt_pct(m['true_wall_recall'])} ({m['true_wall_hit']}/{m['wall_total']}) | "
            f"{fmt_pct(m['wall_recall'])} ({m['wall_hit']}/{m['wall_total']}) | "
            f"{m['side_surface_hit']}/{m['wall_total']} | "
            f"{fmt_pct(m['fa_rate'])} ({m['fa_hit']}/{m['fa_total']}) | "
            f"{fmt_pct(m['bucket_acc'])} ({m['bucket_match']}/{m['bucket_total']}) | "
            f"{fmt_num(m['jitter_median'], ' m')} (n={m['jitter_n']}) | "
            f"{m['det_latency_ms']:.1f} | {m['depth_latency_ms']:.1f} |"
        )

    lines += [
        "",
        "## Per-Class Recall & Door/Fridge Confusion",
        "",
        "| Mode | Stream | person | door | refrigerator | chair | door→fridge | fridge FP (no fridge) |",
        "|---|---|---:|---:|---:|---:|---:|---:|",
    ]
    for m in metrics_list:
        stream = "stable" if m["use_stable"] else "raw"
        c_str = [
            f"{fmt_pct(m['cls_recall'][c])} ({m['cls_hit'][c]}/{m['cls_total'][c]})"
            for c in TARGET_CLASSES
        ]
        lines.append(
            f"| `{m['mode']}` | {stream} | "
            + " | ".join(c_str)
            + f" | {fmt_pct(m['door_to_fridge_rate'])} ({m['door_as_fridge']}/{m['door_frames']})"
            + f" | {fmt_pct(m['fridge_fp_rate'])} ({m['fridge_fp_frames']}/{m['no_fridge_frames']}) |"
        )

    calib_rows = [m for m in metrics_list if not m["use_stable"] and m["calib_by_video"]]
    if calib_rows:
        lines += ["", "## Floor Calibration Valid Rate (per video)", ""]
        lines.append("| Mode | Video | Valid / Total | Rate |")
        lines.append("|---|---|---:|---:|")
        for m in calib_rows:
            for video, (ok, tot) in sorted(m["calib_by_video"].items()):
                lines.append(f"| `{m['mode']}` | `{video}` | {ok}/{tot} | {ok / tot * 100:.1f}% |")

    if photo_errs:
        lines += ["", "## Tape-Measured Photo Distance Error", ""]
        lines.append("| Mode | N | MAE (m) | Median AE (m) | Within ±20% |")
        lines.append("|---|---:|---:|---:|---:|")
        for mode, s in sorted(photo_errs.items()):
            lines.append(f"| `{mode}` | {s['n']} | {s['mae']:.3f} | {s['median_ae']:.3f} | {s['within_20pct'] * 100:.1f}% |")

    lines.append("")
    return "\n".join(lines)


def render_compare_report(base_tag: str, after_tag: str, base_metrics: Dict[str, dict], after_metrics: Dict[str, dict]) -> str:
    lines = [
        f"# Obstacle Accuracy Comparison: `{base_tag}` → `{after_tag}`",
        "",
        "| Mode | Metric | Baseline | After | Delta |",
        "|---|---|---:|---:|---:|",
    ]
    modes = sorted(set(base_metrics.keys()) | set(after_metrics.keys()))
    for mode in modes:
        b = base_metrics.get(mode)
        a = after_metrics.get(mode)
        if not b or not a:
            continue
        pairs = [
            ("Path-blocked F1", b["f1"], a["f1"], "pct"),
            ("Path-blocked Precision", b["precision"], a["precision"], "pct"),
            ("Path-blocked Recall", b["recall"], a["recall"], "pct"),
            ("True Wall Recall", b["true_wall_recall"], a["true_wall_recall"], "pct"),
            ("Wall/Obstacle Recall", b["wall_recall"], a["wall_recall"], "pct"),
            ("Side-Surface Hits (wall frames)", b["side_surface_hit"] / max(1, b["wall_total"]), a["side_surface_hit"] / max(1, a["wall_total"]), "pct"),
            ("False-Alarm Rate (clear)", b["fa_rate"], a["fa_rate"], "pct"),
            ("Door Recall", b["cls_recall"]["door"], a["cls_recall"]["door"], "pct"),
            ("Fridge Recall", b["cls_recall"]["refrigerator"], a["cls_recall"]["refrigerator"], "pct"),
            ("Person Recall", b["cls_recall"]["person"], a["cls_recall"]["person"], "pct"),
            ("Chair Recall", b["cls_recall"]["chair"], a["cls_recall"]["chair"], "pct"),
            ("Door → Fridge Confusion", b["door_to_fridge_rate"], a["door_to_fridge_rate"], "pct"),
            ("Fridge FP Rate", b["fridge_fp_rate"], a["fridge_fp_rate"], "pct"),
            ("Distance Bucket Acc", b["bucket_acc"], a["bucket_acc"], "pct"),
            ("Distance Jitter (med |Δd|)", b["jitter_median"], a["jitter_median"], "m"),
            ("Det Latency (ms)", b["det_latency_ms"], a["det_latency_ms"], "ms"),
            ("Depth Latency (ms)", b["depth_latency_ms"], a["depth_latency_ms"], "ms"),
        ]
        for label, bv, av, kind in pairs:
            if kind == "pct":
                bs, as_ = fmt_pct(bv), fmt_pct(av)
                ds = "n/a" if (bv is None or av is None) else f"{(av - bv) * 100:+.1f} pp"
            elif kind == "m":
                bs, as_ = fmt_num(bv, " m"), fmt_num(av, " m")
                ds = "n/a" if (bv is None or av is None) else f"{av - bv:+.3f} m"
            else:
                bs, as_ = f"{bv:.1f}", f"{av:.1f}"
                ds = f"{av - bv:+.1f}"
            lines.append(f"| `{mode}` | {label} | {bs} | {as_} | {ds} |")

    calib_modes = [m for m in after_metrics.values() if m["calib_by_video"]]
    if calib_modes:
        lines += ["", "## Floor Calibration Valid Rate (`after`)", ""]
        lines.append("| Mode | Video | Valid / Total | Rate |")
        lines.append("|---|---|---:|---:|")
        for m in calib_modes:
            for video, (ok, tot) in sorted(m["calib_by_video"].items()):
                lines.append(f"| `{m['mode']}` | `{video}` | {ok}/{tot} | {ok / tot * 100:.1f}% |")
    lines.append("")
    return "\n".join(lines)


def main() -> int:
    parser = argparse.ArgumentParser(description="Score ObstacleEvalRunner JSONL outputs.")
    parser.add_argument("--tag", help="Single tag to score (reads results/eval_<tag>/)")
    parser.add_argument("--compare", nargs=2, metavar=("BASE", "AFTER"), help="Compare two tags")
    parser.add_argument("--labels", type=Path, default=DEFAULT_LABELS_CSV, help="Ground-truth CSV path")
    parser.add_argument("--results-dir", type=Path, default=DEFAULT_RESULTS_DIR, help="Results directory")
    args = parser.parse_args()

    if not args.labels.exists():
        print(f"[score] ERROR: labels CSV missing: {args.labels}", file=sys.stderr)
        return 2
    labels = load_labels(args.labels)

    if args.tag:
        eval_dir = args.results_dir / f"eval_{args.tag}"
        if not eval_dir.exists():
            print(f"[score] ERROR: eval dir missing: {eval_dir}", file=sys.stderr)
            return 2
        by_mode, photo_entries = load_eval_dir(eval_dir)
        metrics_list = []
        for mode in sorted(by_mode.keys()):
            metrics_list.append(compute_metrics(labels, by_mode, mode, use_stable=False))
            has_stable = any(
                fr.get("stable") is not None
                for frames in by_mode[mode].values()
                for fr in frames
            )
            if has_stable:
                metrics_list.append(compute_metrics(labels, by_mode, mode, use_stable=True))
        photo_errs = compute_photo_distance_errors(photo_entries)
        md = render_single_report(args.tag, metrics_list, photo_errs, len(labels))
        out_path = args.results_dir / f"obstacle_accuracy_{args.tag}.md"
        out_path.write_text(md, encoding="utf-8")
        print(md)
        print(f"[score] Wrote {out_path}")

    if args.compare:
        base_tag, after_tag = args.compare
        base_by_mode, _ = load_eval_dir(args.results_dir / f"eval_{base_tag}")
        after_by_mode, after_photos = load_eval_dir(args.results_dir / f"eval_{after_tag}")
        base_m = {m: compute_metrics(labels, base_by_mode, m, use_stable=False) for m in base_by_mode}
        after_m = {}
        for m in after_by_mode:
            has_stable = any(
                fr.get("stable") is not None
                for frames in after_by_mode[m].values()
                for fr in frames
            )
            after_m[m] = compute_metrics(labels, after_by_mode, m, use_stable=has_stable)
        md = render_compare_report(base_tag, after_tag, base_m, after_m)
        out_path = args.results_dir / f"obstacle_accuracy_{base_tag}_vs_{after_tag}.md"
        out_path.write_text(md, encoding="utf-8")
        print(md)
        print(f"[score] Wrote {out_path}")
        if after_photos:
            photo_errs = compute_photo_distance_errors(after_photos)
            if photo_errs:
                print("## Photo distance errors:", photo_errs)

    if not args.tag and not args.compare:
        parser.error("Provide --tag or --compare BASE AFTER")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

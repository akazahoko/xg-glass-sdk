#!/usr/bin/env python3
"""Benchmark several on-device Blind Helper detectors on identical frames.

Thin orchestrator around `run_obstacle_eval.py` + JSONL latency aggregator. Every selected
mode runs the exact ObstacleEvalRunner pipeline (detector + MiDaS depth + tracker + policy) on
the same decoded/sampled frames, with a fresh frame decode per model. Outputs a per-mode
Markdown report and CSV; accuracy scoring can be appended with `--score` (requires
labels/obstacle_labels.csv matching the input videos).

Examples:
  python3 benchmark_models.py --tag hkust_models --device emulator-5554
  python3 benchmark_models.py --tag photos --inputs /tmp/hkust/*.jpg --skip-build --summarize-only
"""

from __future__ import annotations

import argparse
import csv
import importlib.util
import json
import statistics
import subprocess
import sys
from collections import Counter, defaultdict
from pathlib import Path
from typing import Dict, Iterable, List, Optional

SCRIPT_DIR = Path(__file__).resolve().parent
RESULTS_DIR = SCRIPT_DIR / "results"
DEFAULT_MODES = "ov70,yolo11n,ssd_mobilenet_v2,lite0,lite2,yolo,mlkit"
DEFAULT_LABELS = SCRIPT_DIR / "labels" / "obstacle_labels.csv"


def mean_or_none(values: Iterable[Optional[float]]) -> Optional[float]:
    vals = [float(v) for v in values if v is not None]
    return statistics.mean(vals) if vals else None


def percentile_or_none(values: Iterable[Optional[float]], pct: float) -> Optional[float]:
    vals = sorted(float(v) for v in values if v is not None)
    if not vals:
        return None
    idx = min(len(vals) - 1, max(0, round((len(vals) - 1) * pct)))
    return vals[idx]


def fmt(value: Optional[float], digits: int = 1) -> str:
    return "n/a" if value is None else f"{value:.{digits}f}"


def build_summary_rows(tag: str, results_dir: Path = RESULTS_DIR) -> List[Dict[str, object]]:
    eval_dir = results_dir / f"eval_{tag}"
    if not eval_dir.exists():
        raise FileNotFoundError(f"Eval output directory not found: {eval_dir}")

    frames_by_mode: Dict[str, List[dict]] = defaultdict(list)
    for path in sorted(eval_dir.glob("*.jsonl")):
        with path.open("r", encoding="utf-8") as f:
            for line in f:
                line = line.strip()
                if not line:
                    continue
                rec = json.loads(line)
                mode = str(rec.get("mode") or path.stem)
                frames_by_mode[mode].append(rec)
    if not frames_by_mode:
        raise ValueError(f"No JSONL frames found in {eval_dir}")

    rows: List[Dict[str, object]] = []
    for mode in sorted(frames_by_mode.keys()):
        frames = frames_by_mode[mode]
        used = Counter(str(r.get("used_model") or "NONE") for r in frames)
        det_lat = [r.get("detLatencyMs") for r in frames]
        depth_lat = [r.get("depthLatencyMs") for r in frames]
        tracker = [r.get("trackerMs") for r in frames]
        total = [r.get("totalMs") for r in frames]
        det_timings = [r.get("detTimings") or {} for r in frames]
        det_counts = [len(r.get("detections") or []) for r in frames]
        labels: Counter[str] = Counter()
        for rec in frames:
            for item in rec.get("detections") or []:
                label = str(item.get("label") or "").strip().lower()
                if label:
                    labels[label] += 1
        rows.append(
            {
                "mode": mode,
                "used_models": ", ".join(f"{k}x{v}" for k, v in used.most_common()),
                "frames": len(frames),
                "det_avg_ms": mean_or_none(det_lat),
                "det_p95_ms": percentile_or_none(det_lat, 0.95),
                "det_decode_ms": mean_or_none(t.get("decodeMs") for t in det_timings),
                "det_preprocess_ms": mean_or_none(t.get("preprocessMs") for t in det_timings),
                "det_inference_ms": mean_or_none(t.get("inferenceMs") for t in det_timings),
                "det_postprocess_ms": mean_or_none(t.get("postprocessMs") for t in det_timings),
                "depth_avg_ms": mean_or_none(depth_lat),
                "tracker_avg_ms": mean_or_none(tracker),
                "total_avg_ms": mean_or_none(total),
                "detections_per_frame": mean_or_none(det_counts),
                "top_labels": ", ".join(f"{k}:{v}" for k, v in labels.most_common(5)) or "",
            }
        )
    return rows


def render_markdown(rows: List[Dict[str, object]], tag: str) -> str:
    lines: List[str] = [
        f"# On-device model benchmark — `{tag}`",
        "",
        "All models were run through `ObstacleEvalRunner` on the same sampled frames with a fresh",
        "frame decode per model; depth shares the detector's cached frame inside each model run",
        "(matching the live obstacle pipeline). Latency is wall-clock milliseconds per frame.",
        "",
        "| Mode | Used model | Frames | Det avg | Det p95 | Det decode | Det preprocess | Det inference | Det postprocess | Depth avg | Tracker | Total avg | Detections/frame | Top labels |",
        "|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|",
    ]
    for r in rows:
        lines.append(
            "| `{mode}` | {used} | {n} | {det_avg} | {det_p95} | {d_dec} | {d_pre} | {d_inf} | {d_post} | "
            "{depth_avg} | {tracker} | {total_avg} | {det_count} | {labels} |".format(
                mode=r["mode"],
                used=r["used_models"],
                n=r["frames"],
                det_avg=fmt(r["det_avg_ms"]),
                det_p95=fmt(r["det_p95_ms"]),
                d_dec=fmt(r["det_decode_ms"]),
                d_pre=fmt(r["det_preprocess_ms"]),
                d_inf=fmt(r["det_inference_ms"]),
                d_post=fmt(r["det_postprocess_ms"]),
                depth_avg=fmt(r["depth_avg_ms"]),
                tracker=fmt(r["tracker_avg_ms"], 2),
                total_avg=fmt(r["total_avg_ms"]),
                det_count=fmt(r["detections_per_frame"]),
                labels=r["top_labels"] or "—",
            )
        )
    lines += [
        "",
        "## Reading the table",
        "",
        "- **Det avg / p95** is the detector call latency (`DetectionResult.latencyMs`); **Det decode** is the",
        "  one-time JPEG decode paid by that model (depth reuse within the same run reports its own decode).",
        "- **Total avg** is the full per-frame eval pipeline (`detect + depth + tracker + JSON`).",
        "- **Accuracy** is not in this table: pair this tag with labeled frames via",
        f"  `python3 score_obstacle_eval.py --tag {tag}` (or pass `--score` when running the benchmark).",
        "- Run on the target device (`arm64-v8a` phone/glasses) for absolute latency; emulator numbers",
        "  compare models relative to each other only.",
        "",
    ]
    return "\n".join(lines)


def compute_accuracy_map(tag: str, results_dir: Path, labels_path: Path) -> Dict[str, dict]:
    if not labels_path.exists():
        return {}
    spec = importlib.util.spec_from_file_location("score_obstacle_eval", SCRIPT_DIR / "score_obstacle_eval.py")
    if spec is None or spec.loader is None:
        return {}
    scorer = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(scorer)
    eval_dir = results_dir / f"eval_{tag}"
    if not eval_dir.exists():
        return {}
    by_mode, _ = scorer.load_eval_dir(eval_dir)
    labels = scorer.load_labels(labels_path)
    out: Dict[str, dict] = {}
    for mode in by_mode:
        try:
            out[mode] = scorer.compute_metrics(labels, by_mode, mode, use_stable=False)
        except Exception:
            continue
    return out


def write_csv(
    rows: List[Dict[str, object]],
    out_path: Path,
    accuracy: Optional[Dict[str, dict]] = None,
) -> None:
    fieldnames = [
        "mode",
        "used_models",
        "frames",
        "det_avg_ms",
        "det_p95_ms",
        "det_decode_ms",
        "det_preprocess_ms",
        "det_inference_ms",
        "det_postprocess_ms",
        "depth_avg_ms",
        "tracker_avg_ms",
        "total_avg_ms",
        "detections_per_frame",
        "top_labels",
        "path_precision",
        "path_recall",
        "path_f1",
        "true_wall_recall",
        "wall_recall",
        "side_surface_hits",
        "false_alarm_rate",
        "person_recall",
        "door_recall",
        "chair_recall",
        "fridge_fp_rate",
        "door_to_fridge_rate",
        "distance_bucket_acc",
        "jitter_median_m",
        "calib_valid_rate",
    ]
    out_path.parent.mkdir(parents=True, exist_ok=True)
    with out_path.open("w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=fieldnames, lineterminator="\n")
        writer.writeheader()
        for r in rows:
            mode = str(r["mode"])
            acc = (accuracy or {}).get(mode)
            record = {k: r.get(k, "") for k in fieldnames}
            if acc:
                calib = acc.get("calib_by_video") or {}
                c_ok = sum(v[0] for v in calib.values())
                c_tot = sum(v[1] for v in calib.values())
                cls = acc.get("cls_recall") or {}
                record.update(
                    {
                        "path_precision": acc.get("precision"),
                        "path_recall": acc.get("recall"),
                        "path_f1": acc.get("f1"),
                        "true_wall_recall": acc.get("true_wall_recall"),
                        "wall_recall": acc.get("wall_recall"),
                        "side_surface_hits": f"{acc.get('side_surface_hit')}/{acc.get('wall_total')}",
                        "false_alarm_rate": acc.get("fa_rate"),
                        "person_recall": cls.get("person"),
                        "door_recall": cls.get("door"),
                        "chair_recall": cls.get("chair"),
                        "fridge_fp_rate": acc.get("fridge_fp_rate"),
                        "door_to_fridge_rate": acc.get("door_to_fridge_rate"),
                        "distance_bucket_acc": acc.get("bucket_acc"),
                        "jitter_median_m": acc.get("jitter_median"),
                        "calib_valid_rate": (c_ok / c_tot) if c_tot else None,
                    }
                )
            writer.writerow(record)


def main() -> int:
    parser = argparse.ArgumentParser(description="Benchmark several on-device detectors on the same frames.")
    parser.add_argument("--device", default="emulator-5554", help="ADB serial (default: emulator-5554)")
    parser.add_argument("--tag", required=True, help="Output tag (results/eval_<tag>/, model_benchmark_<tag>.md/.csv)")
    parser.add_argument("--modes", default=DEFAULT_MODES, help=f"Comma-separated eval modes (default: {DEFAULT_MODES})")
    parser.add_argument("--inputs", nargs="*", help="Explicit .mp4/.jpg paths (defaults: run_obstacle_eval.py videos)")
    parser.add_argument("--skip-build", action="store_true", help="Skip Gradle build / APK install")
    parser.add_argument("--skip-frames", action="store_true", help="Do not pull extracted frames")
    parser.add_argument("--timeout-s", type=int, default=1800, help="Timeout waiting for EVAL_DONE")
    parser.add_argument("--results-dir", type=Path, default=RESULTS_DIR, help="Results directory")
    parser.add_argument("--summarize-only", action="store_true", help="Only summarize existing eval_<tag> JSONL")
    parser.add_argument("--score", action="store_true", help="Also run score_obstacle_eval.py and merge accuracy into CSV")
    parser.add_argument("--labels", type=Path, default=DEFAULT_LABELS, help="Labels CSV for accuracy scoring")
    args = parser.parse_args()

    if not args.summarize_only:
        cmd: List[str] = [
            sys.executable,
            str(SCRIPT_DIR / "run_obstacle_eval.py"),
            "--tag",
            args.tag,
            "--device",
            args.device,
            "--modes",
            args.modes,
            "--timeout-s",
            str(args.timeout_s),
        ]
        if args.inputs:
            cmd.extend(["--inputs", *args.inputs])
        if args.skip_build:
            cmd.append("--skip-build")
        if args.skip_frames:
            cmd.append("--skip-frames")
        print("[benchmark] Running:", " ".join(cmd), flush=True)
        rc = subprocess.call(cmd)
        if rc != 0:
            print(f"[benchmark] ERROR: run_obstacle_eval.py exited with {rc}", file=sys.stderr)
            return rc

    rows = build_summary_rows(args.tag, args.results_dir)
    report = render_markdown(rows, args.tag)
    out_md = args.results_dir / f"model_benchmark_{args.tag}.md"
    out_md.parent.mkdir(parents=True, exist_ok=True)
    out_md.write_text(report, encoding="utf-8")
    print(report)
    print(f"[benchmark] Wrote {out_md}", flush=True)

    accuracy = None
    if args.score and not args.summarize_only:
        score_cmd = [
            sys.executable,
            str(SCRIPT_DIR / "score_obstacle_eval.py"),
            "--tag",
            args.tag,
            "--results-dir",
            str(args.results_dir),
            "--labels",
            str(args.labels),
        ]
        rc = subprocess.call(score_cmd)
        if rc != 0:
            print(f"[benchmark] WARN: accuracy scoring exited with {rc}", file=sys.stderr)
        accuracy = compute_accuracy_map(args.tag, args.results_dir, args.labels)

    out_csv = args.results_dir / f"model_benchmark_{args.tag}.csv"
    write_csv(rows, out_csv, accuracy=accuracy)
    print(f"[benchmark] Wrote {out_csv}", flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

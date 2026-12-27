#!/usr/bin/env python3
"""
Reusable multi-model Vision AI benchmark for Blind Helper (HKUST FYP MZ02).

Uses only Python stdlib + optional Pillow (for JPEG resizing/compression).
Never prints, logs, or saves API keys.

Usage examples:
  # Dry run (validates images and resize sizes without API calls):
  python run_model_benchmark.py --dry-run --image path/to/menu.jpg

  # Full live benchmark (PowerShell):
  $env:HKUST_API_KEY = "YOUR_KEY"
  python run_model_benchmark.py --runs 2
"""

from __future__ import annotations

import argparse
import base64
import csv
import io
import json
import os
import statistics
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

try:
    from PIL import Image, ImageOps

    HAS_PIL = True
except ImportError:
    HAS_PIL = False

DEFAULT_BASE_URL = "https://hkust.azure-api.net/hkust-genai/v1/chat/completions"

DEFAULT_MODELS = [
    "gemini-2.5-flash-lite",
    "gemini-2.5-flash",
    "gemini-3.8-flash",
    "gpt-4o-mini",
    "gpt-4.1-mini",
    "qwen-vl",
]

IMAGE_EXTENSIONS = {".jpg", ".jpeg", ".png", ".webp"}

TASKS: dict[str, dict[str, Any]] = {
    "describe_en": {
        "label": "Describe Scene (EN)",
        "max_width": 640,
        "quality": 80,
        "detail": "low",
        "max_tokens": 1024,
        "skip_if_under_bytes": 0,
        "system_prompt": (
            "You are an assistive guide inside smart glasses for a blind user. "
            "Be concise, clear, and safety-focused. Do not use markdown or bullet symbols."
        ),
        "user_prompt": (
            "Describe what is in front of me in 1 to 2 short sentences. "
            "Mention the main objects, layout, and any obstacles."
        ),
    },
    "describe_yue": {
        "label": "Describe Scene (Cantonese)",
        "max_width": 640,
        "quality": 80,
        "detail": "low",
        "max_tokens": 1024,
        "skip_if_under_bytes": 0,
        "system_prompt": (
            "你係一對智能眼鏡入面嘅視障輔助助手。請用自然香港廣東話（繁體中文）簡潔清晰咁回答，"
            "唔好用任何 markdown 符號或者項目符號，以安全為先。"
        ),
        "user_prompt": "用一至兩句短句子描述我前面見到嘅嘢，講出主要物件、位置同任何障礙物。",
    },
    "ocr_yue": {
        "label": "Smart OCR / Menu (Cantonese)",
        "max_width": 800,
        "quality": 80,
        "detail": "high",
        "max_tokens": 1024,
        "skip_if_under_bytes": 160_000,
        "system_prompt": (
            "你係視障人士嘅智能讀字助手。請直接睇相片核對文字同價錢（特別留意 HK$ 銀碼唔好讀錯），"
            "用自然香港廣東話（繁體中文）做一個 10 至 15 秒講完嘅精簡重點讀出或摘要，唔好用 markdown 符號。"
            "如果相片有大量項目（例如餐牌），講出標題、主要項目同價錢範圍，最後提醒用戶可以用語音問問題查詢細節。"
        ),
        "user_prompt": (
            "請讀出畫面入面清晰嘅文字同價錢；如果文字好多，講出 10 至 15 秒精簡摘要。"
            "如果睇唔到清晰文字，講「畫面入面睇唔到清晰文字。」"
        ),
    },
    "obstacle_yue": {
        "label": "Obstacle Check (Cantonese)",
        "max_width": 384,
        "quality": 75,
        "detail": "low",
        "max_tokens": 512,
        "skip_if_under_bytes": 0,
        "system_prompt": (
            "你係智能眼鏡入面嘅實時行路障礙物助手。只報告你清晰見到、直接擋住前面行路路徑嘅實體障礙物"
            "或者環境危險（例如樓梯、路緣、濕滑地面、斑馬線、玻璃門、企或坐喺路中間嘅人、行李袋、單車/車輛）。"
            "絕對唔好靠估或者虛構睇唔到嘅車同單車。如果前面條路暢通，或者唔肯定，只回覆「SAFE」。"
            "如果有清晰障礙物，只用十個字以內講出物件同方向（前面、左邊、右邊），用廣東話繁體字。"
        ),
        "user_prompt": "檢查呢格畫面有冇清晰擋路嘅障礙物、樓梯、路緣或者人。唔肯定就答 SAFE。",
    },
}

ALL_TASK_NAMES = list(TASKS.keys())

CSV_FIELDS = [
    "timestamp",
    "model",
    "task",
    "image",
    "run",
    "ok",
    "http_status",
    "latency_ms",
    "payload_kb",
    "prompt_tokens",
    "completion_tokens",
    "finish_reason",
    "response_text",
    "error",
]


def parse_args() -> argparse.Namespace:
    script_dir = Path(__file__).resolve().parent
    parser = argparse.ArgumentParser(
        description="Benchmark Vision AI models on Blind Helper tasks."
    )
    parser.add_argument(
        "--models",
        default=",".join(DEFAULT_MODELS),
        help="Comma-separated list of model IDs (default: 6 vision models).",
    )
    parser.add_argument(
        "--tasks",
        default="auto",
        help=(
            "Comma-separated tasks from "
            f"[{','.join(ALL_TASK_NAMES)}] or 'auto' (filename prefix matching)."
        ),
    )
    parser.add_argument(
        "--runs",
        type=int,
        default=2,
        help="Number of timed runs per model x task x image (default: 2).",
    )
    parser.add_argument(
        "--images-dir",
        type=Path,
        default=script_dir / "images",
        help="Directory to scan for test images when --image is not provided.",
    )
    parser.add_argument(
        "--image",
        action="append",
        type=Path,
        default=None,
        help="Explicit image path (repeatable).",
    )
    parser.add_argument(
        "--out-dir",
        type=Path,
        default=script_dir / "results",
        help="Directory where benchmark_raw.csv and benchmark_summary.md are written.",
    )
    parser.add_argument(
        "--base-url",
        default=DEFAULT_BASE_URL,
        help=f"OpenAI-compatible chat completions URL (default: {DEFAULT_BASE_URL}).",
    )
    parser.add_argument(
        "--api-key",
        default="",
        help="API key override (prefer HKUST_API_KEY environment variable).",
    )
    parser.add_argument(
        "--timeout",
        type=int,
        default=45,
        help="HTTP request timeout in seconds (default: 45).",
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Validate images, JPEG compression sizes, and matrix without API calls.",
    )
    return parser.parse_args()


def collect_images(args: argparse.Namespace) -> list[Path]:
    if args.image:
        paths = [p.resolve() for p in args.image]
        missing = [str(p) for p in paths if not p.is_file()]
        if missing:
            raise FileNotFoundError(f"Missing image file(s): {', '.join(missing)}")
        return paths

    images_dir: Path = args.images_dir.resolve()
    if not images_dir.is_dir():
        return []
    return sorted(
        p for p in images_dir.iterdir() if p.is_file() and p.suffix.lower() in IMAGE_EXTENSIONS
    )


def tasks_for_image(image_path: Path, requested_tasks: str) -> list[str]:
    req = requested_tasks.strip().lower()
    if req != "auto":
        names = [t.strip() for t in req.split(",") if t.strip()]
        invalid = [t for t in names if t not in TASKS]
        if invalid:
            raise ValueError(
                f"Unknown task(s): {', '.join(invalid)}. Valid: {', '.join(ALL_TASK_NAMES)}"
            )
        return names

    stem = image_path.stem.lower()
    if stem.startswith(("menu_", "ocr_")):
        return ["ocr_yue"]
    if stem.startswith("obstacle_"):
        return ["obstacle_yue"]
    if stem.startswith("scene_"):
        return ["describe_en", "describe_yue"]
    return list(ALL_TASK_NAMES)


def compress_to_jpeg(
    image_path: Path,
    max_width: int,
    quality: int,
    skip_if_under_bytes: int = 0,
) -> tuple[bytes, str, str]:
    """Return (image_bytes, mime_type, note)."""
    raw_bytes = image_path.read_bytes()
    ext = image_path.suffix.lower()
    raw_mime = {
        ".jpg": "image/jpeg",
        ".jpeg": "image/jpeg",
        ".png": "image/png",
        ".webp": "image/webp",
    }.get(ext, "image/jpeg")

    if not HAS_PIL:
        return raw_bytes, raw_mime, "raw (Pillow unavailable)"

    if (
        skip_if_under_bytes > 0
        and ext in {".jpg", ".jpeg"}
        and len(raw_bytes) <= skip_if_under_bytes
    ):
        return raw_bytes, "image/jpeg", "original JPEG kept"

    with Image.open(io.BytesIO(raw_bytes)) as img:
        img = ImageOps.exif_transpose(img)
        if img.mode not in ("RGB", "L"):
            img = img.convert("RGB")
        elif img.mode == "L":
            img = img.convert("RGB")
        orig_w, orig_h = img.size
        if orig_w > max_width:
            new_h = max(1, round(orig_h * (max_width / orig_w)))
            resample = Image.Resampling.LANCZOS if hasattr(Image, "Resampling") else Image.LANCZOS
            img = img.resize((max_width, new_h), resample)
        buf = io.BytesIO()
        img.save(buf, format="JPEG", quality=quality, optimize=True)
        out_bytes = buf.getvalue()
        return out_bytes, "image/jpeg", f"{orig_w}x{orig_h} -> {img.size[0]}x{img.size[1]} q{quality}"


def build_headers(base_url: str, api_key: str) -> dict[str, str]:
    headers = {"Content-Type": "application/json"}
    if "azure-api.net" in base_url.lower():
        headers["api-key"] = api_key
    else:
        headers["Authorization"] = f"Bearer {api_key}"
    return headers


def extract_text_content(message_content: Any) -> str:
    if isinstance(message_content, str):
        return message_content.strip()
    if isinstance(message_content, list):
        parts: list[str] = []
        for item in message_content:
            if isinstance(item, dict) and item.get("type") == "text":
                parts.append(str(item.get("text", "")))
            elif isinstance(item, str):
                parts.append(item)
        return " ".join(p.strip() for p in parts if p.strip())
    return ""


def call_vision_api(
    base_url: str,
    api_key: str,
    model: str,
    task_cfg: dict[str, Any],
    image_bytes: bytes,
    mime_type: str,
    timeout: int,
) -> dict[str, Any]:
    b64 = base64.b64encode(image_bytes).decode("ascii")
    payload = {
        "model": model,
        "max_tokens": task_cfg["max_tokens"],
        "messages": [
            {"role": "system", "content": task_cfg["system_prompt"]},
            {
                "role": "user",
                "content": [
                    {"type": "text", "text": task_cfg["user_prompt"]},
                    {
                        "type": "image_url",
                        "image_url": {
                            "url": f"data:{mime_type};base64,{b64}",
                            "detail": task_cfg["detail"],
                        },
                    },
                ],
            },
        ],
    }

    body = json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(
        base_url,
        data=body,
        headers=build_headers(base_url, api_key),
        method="POST",
    )

    t0 = time.perf_counter()
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw_resp = resp.read().decode("utf-8", errors="replace")
            latency_ms = round((time.perf_counter() - t0) * 1000)
            status = getattr(resp, "status", 200)
    except urllib.error.HTTPError as exc:
        latency_ms = round((time.perf_counter() - t0) * 1000)
        err_body = exc.read().decode("utf-8", errors="replace")[:300].replace("\n", " ")
        return {
            "ok": False,
            "http_status": exc.code,
            "latency_ms": latency_ms,
            "prompt_tokens": "",
            "completion_tokens": "",
            "finish_reason": "",
            "response_text": "",
            "error": f"HTTP {exc.code}: {err_body}",
        }
    except Exception as exc:
        latency_ms = round((time.perf_counter() - t0) * 1000)
        return {
            "ok": False,
            "http_status": "",
            "latency_ms": latency_ms,
            "prompt_tokens": "",
            "completion_tokens": "",
            "finish_reason": "",
            "response_text": "",
            "error": f"{type(exc).__name__}: {exc}",
        }

    try:
        data = json.loads(raw_resp)
    except json.JSONDecodeError as exc:
        return {
            "ok": False,
            "http_status": status,
            "latency_ms": latency_ms,
            "prompt_tokens": "",
            "completion_tokens": "",
            "finish_reason": "",
            "response_text": "",
            "error": f"Invalid JSON: {exc}",
        }

    choices = data.get("choices") or []
    usage = data.get("usage") or {}
    finish_reason = ""
    text = ""
    error = ""
    if choices:
        choice0 = choices[0] or {}
        finish_reason = str(choice0.get("finish_reason") or "")
        message = choice0.get("message") or {}
        text = extract_text_content(message.get("content"))
        if not text:
            error = f"Empty response (finish_reason={finish_reason or 'unknown'})"
    else:
        error = "No choices in response"

    return {
        "ok": bool(text),
        "http_status": status,
        "latency_ms": latency_ms,
        "prompt_tokens": usage.get("prompt_tokens", ""),
        "completion_tokens": usage.get("completion_tokens", ""),
        "finish_reason": finish_reason,
        "response_text": text,
        "error": error,
    }


def md_escape(text: str, max_len: int = 240) -> str:
    clean = " ".join(text.replace("|", "\\|").splitlines()).strip()
    if len(clean) > max_len:
        clean = clean[: max_len - 1].rstrip() + "…"
    return clean or "—"


def write_summary_md(
    out_path: Path,
    rows: list[dict[str, Any]],
    models: list[str],
    base_url: str,
    runs: int,
) -> None:
    lines: list[str] = [
        "# Blind Helper — Multi-Model Vision AI Benchmark Summary",
        "",
        f"- **Generated:** {datetime.now(timezone.utc).strftime('%Y-%m-%d %H:%M UTC')}",
        f"- **Endpoint:** `{base_url}`",
        f"- **Runs per model × task × image:** `{runs}`",
        f"- **Total API calls:** `{len(rows)}`",
        "",
        "## 1. Overall Per-Model Summary",
        "",
        "| Model | Success | Avg Latency (ms) | Min / Max (ms) | Avg Completion Tokens |",
        "|---|---:|---:|---:|---:|",
    ]

    for model in models:
        m_rows = [r for r in rows if r["model"] == model]
        if not m_rows:
            continue
        ok_rows = [r for r in m_rows if r["ok"]]
        latencies = [int(r["latency_ms"]) for r in ok_rows if r["latency_ms"] != ""]
        comp_tokens = [
            int(r["completion_tokens"])
            for r in ok_rows
            if r["completion_tokens"] not in ("", None)
        ]
        success_str = f"{len(ok_rows)}/{len(m_rows)}"
        if latencies:
            avg_lat = f"{round(statistics.mean(latencies))}"
            min_max = f"{min(latencies)} / {max(latencies)}"
        else:
            avg_lat = "—"
            min_max = "—"
        avg_tok = f"{round(statistics.mean(comp_tokens))}" if comp_tokens else "—"
        lines.append(f"| `{model}` | {success_str} | {avg_lat} | {min_max} | {avg_tok} |")

    lines.extend(["", "## 2. Per-Task Latency & Sample Responses", ""])
    tasks_seen = []
    for r in rows:
        if r["task"] not in tasks_seen:
            tasks_seen.append(r["task"])

    for task in tasks_seen:
        label = TASKS[task]["label"]
        lines.extend(
            [
                f"### {label} (`{task}`)",
                "",
                "| Model | Image | Success | Avg ms | Sample Output (or Error) |",
                "|---|---|---:|---:|---|",
            ]
        )
        t_rows = [r for r in rows if r["task"] == task]
        pairs: list[tuple[str, str]] = []
        for r in t_rows:
            pair = (r["model"], r["image"])
            if pair not in pairs:
                pairs.append(pair)
        for model, image in pairs:
            p_rows = [r for r in t_rows if r["model"] == model and r["image"] == image]
            ok_rows = [r for r in p_rows if r["ok"]]
            latencies = [int(r["latency_ms"]) for r in ok_rows if r["latency_ms"] != ""]
            avg_ms = str(round(statistics.mean(latencies))) if latencies else "—"
            sample = ok_rows[0]["response_text"] if ok_rows else p_rows[0]["error"]
            lines.append(
                f"| `{model}` | `{image}` | {len(ok_rows)}/{len(p_rows)} | {avg_ms} | {md_escape(sample)} |"
            )
        lines.append("")

    out_path.write_text("\n".join(lines) + "\n", encoding="utf-8")


def main() -> int:
    args = parse_args()
    if args.runs < 1:
        print("Error: --runs must be >= 1", file=sys.stderr)
        return 1

    models = [m.strip() for m in args.models.split(",") if m.strip()]
    if not models:
        print("Error: --models cannot be empty", file=sys.stderr)
        return 1

    try:
        images = collect_images(args)
    except FileNotFoundError as exc:
        print(f"Error: {exc}", file=sys.stderr)
        return 1

    if not images:
        print(
            f"No test images found in {args.images_dir}. "
            "Add images there or pass --image path/to/file.jpg.",
            file=sys.stderr,
        )
        return 1

    api_key = (args.api_key or os.environ.get("HKUST_API_KEY") or "").strip()
    if not args.dry_run and not api_key:
        print(
            "Error: Missing API key. Set HKUST_API_KEY in your shell or pass --api-key.",
            file=sys.stderr,
        )
        return 1

    # Build execution matrix and pre-compress each (image, task) once.
    plan: list[tuple[Path, str, bytes, str, str]] = []
    try:
        for img_path in images:
            for task_name in tasks_for_image(img_path, args.tasks):
                cfg = TASKS[task_name]
                img_bytes, mime, note = compress_to_jpeg(
                    img_path,
                    max_width=cfg["max_width"],
                    quality=cfg["quality"],
                    skip_if_under_bytes=cfg["skip_if_under_bytes"],
                )
                plan.append((img_path, task_name, img_bytes, mime, note))
    except Exception as exc:
        print(f"Error preparing images: {exc}", file=sys.stderr)
        return 1

    total_calls = len(models) * len(plan) * args.runs
    auth_mode = "api-key" if "azure-api.net" in args.base_url.lower() else "Bearer"
    print(f"Endpoint: {args.base_url} (auth header: {auth_mode})")
    print(f"Pillow available: {HAS_PIL}")
    print(f"Models ({len(models)}): {', '.join(models)}")
    print(f"Runs per item: {args.runs}")
    print(f"Planned API calls: {total_calls}")
    print()

    if args.dry_run:
        print("DRY RUN — Image x Task matrix (no API calls made):")
        for img_path, task_name, img_bytes, mime, note in plan:
            cfg = TASKS[task_name]
            kb = round(len(img_bytes) / 1024, 1)
            print(
                f"  - {img_path.name} | {task_name} | {kb} KB ({mime}, detail={cfg['detail']}, "
                f"max_tokens={cfg['max_tokens']}) | {note}"
            )
        print(f"\nDry run OK ({len(plan)} image-task pairs x {len(models)} models x {args.runs} runs = {total_calls} calls).")
        return 0

    args.out_dir.mkdir(parents=True, exist_ok=True)
    csv_path = args.out_dir / "benchmark_raw.csv"
    md_path = args.out_dir / "benchmark_summary.md"

    rows: list[dict[str, Any]] = []
    idx = 0
    for model in models:
        for img_path, task_name, img_bytes, mime, _note in plan:
            cfg = TASKS[task_name]
            payload_kb = round(len(img_bytes) / 1024, 1)
            for run_num in range(1, args.runs + 1):
                idx += 1
                res = call_vision_api(
                    base_url=args.base_url,
                    api_key=api_key,
                    model=model,
                    task_cfg=cfg,
                    image_bytes=img_bytes,
                    mime_type=mime,
                    timeout=args.timeout,
                )
                row = {
                    "timestamp": datetime.now(timezone.utc).isoformat(timespec="seconds"),
                    "model": model,
                    "task": task_name,
                    "image": img_path.name,
                    "run": run_num,
                    "ok": res["ok"],
                    "http_status": res["http_status"],
                    "latency_ms": res["latency_ms"],
                    "payload_kb": payload_kb,
                    "prompt_tokens": res["prompt_tokens"],
                    "completion_tokens": res["completion_tokens"],
                    "finish_reason": res["finish_reason"],
                    "response_text": res["response_text"],
                    "error": res["error"],
                }
                rows.append(row)
                status_tag = "OK" if res["ok"] else "ERR"
                preview = res["response_text"] if res["ok"] else res["error"]
                preview = " ".join(preview.splitlines())[:80]
                print(
                    f"[{idx}/{total_calls}] {status_tag} {model} | {task_name} | "
                    f"{img_path.name} (r{run_num}) | {res['latency_ms']} ms | {preview}"
                )

    with csv_path.open("w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=CSV_FIELDS)
        writer.writeheader()
        writer.writerows(rows)

    write_summary_md(md_path, rows, models, args.base_url, args.runs)
    print(f"\nSaved raw results: {csv_path}")
    print(f"Saved summary:     {md_path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

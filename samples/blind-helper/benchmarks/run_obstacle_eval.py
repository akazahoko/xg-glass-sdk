#!/usr/bin/env python3
"""Run on-device ObstacleEvalRunner on an Android emulator or phone.

Builds and installs the debug APK (unless --skip-build), pushes the 3 cached
walking videos (or explicit --inputs) to /sdcard/Android/data/<pkg>/files/eval/,
launches MainActivity with --ez eval_run true, polls logcat for EVAL_DONE, and
pulls eval/out -> results/eval_<tag>/ and eval/frames -> eval_frames/.
"""

from __future__ import annotations

import argparse
import os
import subprocess
import sys
import time
from pathlib import Path
from typing import List, Optional

SCRIPT_DIR = Path(__file__).resolve().parent
SAMPLE_DIR = SCRIPT_DIR.parent
DEFAULT_RESULTS_DIR = SCRIPT_DIR / "results"
DEFAULT_FRAMES_DIR = SCRIPT_DIR / "eval_frames"
DEFAULT_VIDEO_CACHE = Path.home() / ".xg-glass" / "video_cache"
DEFAULT_JDK21 = Path.home() / ".xg-glass" / "jdk" / "jdk-21.0.13.1+2"

PACKAGE_NAME = "com.example.xgglassapp"
MAIN_ACTIVITY = f"{PACKAGE_NAME}/.MainActivity"
DEVICE_EVAL_DIR = f"/sdcard/Android/data/{PACKAGE_NAME}/files/eval"
DEVICE_INPUT_DIR = "/data/local/tmp/xg_eval"
APK_X86_64 = SAMPLE_DIR / "app" / "build" / "outputs" / "apk" / "debug" / "app-x86_64-debug.apk"
APK_ARM64 = SAMPLE_DIR / "app" / "build" / "outputs" / "apk" / "debug" / "app-arm64-v8a-debug.apk"

DEFAULT_INPUTS = [
    DEFAULT_VIDEO_CACHE / "yt_oL5bVJVoNMQ.mp4",
    DEFAULT_VIDEO_CACHE / "yt_L_w5Dc2m5XI.mp4",
    DEFAULT_VIDEO_CACHE / "yt_x_UO_YQAD_k.mp4",
]


def find_adb() -> str:
    candidates = [
        Path(os.environ.get("LOCALAPPDATA", "")) / "Android" / "Sdk" / "platform-tools" / "adb.exe",
        Path(os.environ.get("ANDROID_HOME", "")) / "platform-tools" / "adb.exe",
        Path(os.environ.get("ANDROID_SDK_ROOT", "")) / "platform-tools" / "adb.exe",
    ]
    for c in candidates:
        if c.exists():
            return str(c)
    return "adb"


def find_java_home() -> Optional[str]:
    if DEFAULT_JDK21.exists():
        return str(DEFAULT_JDK21)
    return os.environ.get("JAVA_HOME")


def run_cmd(cmd: List[str], *, cwd: Optional[Path] = None, env: Optional[dict] = None, check: bool = True) -> subprocess.CompletedProcess:
    return subprocess.run(
        cmd,
        cwd=str(cwd) if cwd else None,
        env=env,
        text=True,
        encoding="utf-8",
        errors="replace",
        capture_output=True,
        check=check,
    )


def adb(adb_bin: str, serial: str, *args: str, check: bool = True) -> subprocess.CompletedProcess:
    return run_cmd([adb_bin, "-s", serial, *args], check=check)


def build_debug_apk() -> None:
    env = os.environ.copy()
    java_home = find_java_home()
    if java_home:
        env["JAVA_HOME"] = java_home
    gradlew = SAMPLE_DIR / ("gradlew.bat" if os.name == "nt" else "gradlew")
    print("[eval] Building debug APK...", flush=True)
    res = run_cmd([str(gradlew), ":xgglass_app_logic:compileDebugKotlin", ":app:assembleDebug"], cwd=SAMPLE_DIR, env=env, check=False)
    if res.returncode != 0:
        print(res.stdout, file=sys.stderr)
        print(res.stderr, file=sys.stderr)
        raise RuntimeError(f"Gradle build failed with exit code {res.returncode}")
    print("[eval] APK build succeeded.", flush=True)


def select_apk(adb_bin: str, serial: str) -> Path:
    abi_res = adb(adb_bin, serial, "shell", "getprop", "ro.product.cpu.abi", check=False)
    abi = (abi_res.stdout or "").strip()
    if "arm64" in abi and APK_ARM64.exists():
        return APK_ARM64
    if APK_X86_64.exists():
        return APK_X86_64
    if APK_ARM64.exists():
        return APK_ARM64
    raise FileNotFoundError("No debug APK found under app/build/outputs/apk/debug/")


def main() -> int:
    parser = argparse.ArgumentParser(description="Run on-device ObstacleEvalRunner via adb.")
    parser.add_argument("--device", default="emulator-5554", help="ADB serial (default: emulator-5554)")
    parser.add_argument("--tag", required=True, help="Output tag (e.g. baseline, after)")
    parser.add_argument("--modes", default="high_accuracy,fast_depth", help="Comma-separated modes")
    parser.add_argument("--inputs", nargs="*", help="Explicit .mp4/.jpg paths (defaults to 3 cached videos)")
    parser.add_argument("--skip-build", action="store_true", help="Skip Gradle build and APK install")
    parser.add_argument("--skip-frames", action="store_true", help="Do not pull eval/frames")
    parser.add_argument("--timeout-s", type=int, default=1800, help="Timeout waiting for EVAL_DONE (default 1800s)")
    args = parser.parse_args()

    adb_bin = find_adb()
    inputs = [Path(p) for p in args.inputs] if args.inputs else DEFAULT_INPUTS
    for p in inputs:
        if not p.exists():
            print(f"[eval] ERROR: input file missing: {p}", file=sys.stderr)
            return 2

    if not args.skip_build:
        build_debug_apk()
        apk_path = select_apk(adb_bin, args.device)
        print(f"[eval] Installing {apk_path.name} on {args.device}...", flush=True)
        res = adb(adb_bin, args.device, "install", "-r", str(apk_path), check=False)
        if res.returncode != 0:
            print(res.stdout + res.stderr, file=sys.stderr)
            return 1

    print(f"[eval] Preparing {DEVICE_INPUT_DIR} and app cache/eval_inputs...", flush=True)
    adb(adb_bin, args.device, "shell", "rm", "-rf", DEVICE_EVAL_DIR, check=False)
    adb(adb_bin, args.device, "shell", "rm", "-rf", DEVICE_INPUT_DIR, check=False)
    adb(adb_bin, args.device, "shell", "mkdir", "-p", DEVICE_INPUT_DIR, check=True)
    adb(adb_bin, args.device, "shell", "chmod", "755", DEVICE_INPUT_DIR, check=True)
    adb(adb_bin, args.device, "shell", "run-as", PACKAGE_NAME, "rm", "-rf", "cache/eval_inputs", check=False)
    adb(adb_bin, args.device, "shell", "run-as", PACKAGE_NAME, "mkdir", "-p", "cache/eval_inputs", check=True)

    for p in inputs:
        print(f"[eval] Pushing {p.name} ({p.stat().st_size / (1024 * 1024):.1f} MiB)...", flush=True)
        remote = f"{DEVICE_INPUT_DIR}/{p.name}"
        adb(adb_bin, args.device, "push", str(p), remote)
        adb(adb_bin, args.device, "shell", "chmod", "644", remote, check=True)
        cp_res = adb(
            adb_bin,
            args.device,
            "shell",
            "run-as",
            PACKAGE_NAME,
            "cp",
            remote,
            f"cache/eval_inputs/{p.name}",
            check=False,
        )
        if cp_res.returncode != 0:
            print(f"[eval] ERROR: run-as cp failed for {p.name}", file=sys.stderr)
            print(cp_res.stdout, file=sys.stderr)
            print(cp_res.stderr, file=sys.stderr)
            return 5

    # Stop app cleanly and clear logcat before launch.
    adb(adb_bin, args.device, "shell", "am", "force-stop", PACKAGE_NAME)
    adb(adb_bin, args.device, "logcat", "-c")

    print(f"[eval] Launching {MAIN_ACTIVITY} with modes={args.modes}...", flush=True)
    adb(
        adb_bin,
        args.device,
        "shell",
        "am",
        "start",
        "-n",
        MAIN_ACTIVITY,
        "--ez",
        "eval_run",
        "true",
        "--es",
        "eval_modes",
        args.modes,
    )

    deadline = time.time() + args.timeout_s
    seen_progress = set()
    done_line = ""
    while time.time() < deadline:
        time.sleep(5)
        log_res = adb(adb_bin, args.device, "logcat", "-d", "-s", "ObstacleEval:I", check=False)
        text = log_res.stdout or ""
        for line in text.splitlines():
            s = line.strip()
            if "EVAL_PROGRESS" in s and s not in seen_progress:
                seen_progress.add(s)
                print(f"  {s}", flush=True)
            if "EVAL_DONE" in s:
                done_line = s
        if done_line:
            print(f"[eval] {done_line}", flush=True)
            break
    else:
        print("[eval] ERROR: timed out waiting for EVAL_DONE", file=sys.stderr)
        return 3

    if "status=ok" not in done_line or "frames=0 " in done_line:
        print(f"[eval] ERROR: eval failed or produced 0 frames: {done_line}", file=sys.stderr)
        return 4

    out_dest = DEFAULT_RESULTS_DIR / f"eval_{args.tag}"
    if out_dest.exists():
        for f in out_dest.glob("*.jsonl"):
            f.unlink()
    out_dest.mkdir(parents=True, exist_ok=True)
    print(f"[eval] Pulling JSONL outputs -> {out_dest}...", flush=True)
    # List files on device and pull each to avoid adb nested-directory quirks.
    list_out = adb(adb_bin, args.device, "shell", "ls", f"{DEVICE_EVAL_DIR}/out", check=False)
    for fname in (list_out.stdout or "").split():
        fname = fname.strip()
        if fname.endswith(".jsonl"):
            adb(adb_bin, args.device, "pull", f"{DEVICE_EVAL_DIR}/out/{fname}", str(out_dest / fname))

    if not args.skip_frames:
        DEFAULT_FRAMES_DIR.mkdir(parents=True, exist_ok=True)
        print(f"[eval] Pulling frames -> {DEFAULT_FRAMES_DIR}...", flush=True)
        list_frames = adb(adb_bin, args.device, "shell", "ls", f"{DEVICE_EVAL_DIR}/frames", check=False)
        pulled = 0
        for fname in (list_frames.stdout or "").split():
            fname = fname.strip()
            if fname.endswith(".jpg") or fname.endswith(".jpeg"):
                adb(adb_bin, args.device, "pull", f"{DEVICE_EVAL_DIR}/frames/{fname}", str(DEFAULT_FRAMES_DIR / fname))
                pulled += 1
        print(f"[eval] Pulled {pulled} frames.", flush=True)

    return 0


if __name__ == "__main__":
    raise SystemExit(main())

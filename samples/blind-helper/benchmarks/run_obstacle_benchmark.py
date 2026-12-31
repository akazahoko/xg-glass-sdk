#!/usr/bin/env python3
"""Automated emulator benchmark for Blind Helper offline obstacle modes.

Temporarily points XG_SIM_VIDEO_PATH at /data/local/tmp/xg_glass_sim_video.mp4,
builds and installs the x86_64 debug APK, pushes each test video, runs all 4
offline obstacle detection modes on the emulator via UI automation, parses
logcat metrics, and writes CSV + Markdown summary reports.

Always restores samples/blind-helper/app/build.gradle.kts, restores the user's
SharedPreferences keys (preserving ai_api_key and all other keys without ever
printing secrets), and rebuilds/reinstalls the clean debug APK in `finally`.
"""

from __future__ import annotations

import argparse
import base64
import csv
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from collections import Counter, defaultdict
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path
from typing import Dict, List, Optional, Tuple


SCRIPT_DIR = Path(__file__).resolve().parent
SAMPLE_DIR = SCRIPT_DIR.parent
REPO_ROOT = SAMPLE_DIR.parent.parent
BUILD_GRADLE = SAMPLE_DIR / "app" / "build.gradle.kts"
APK_X86_64 = SAMPLE_DIR / "app" / "build" / "outputs" / "apk" / "debug" / "app-x86_64-debug.apk"
DEFAULT_RESULTS_DIR = SCRIPT_DIR / "results"
DEFAULT_VIDEO_CACHE = Path.home() / ".xg-glass" / "video_cache"
DEFAULT_JDK21 = Path.home() / ".xg-glass" / "jdk" / "jdk-21.0.13.1+2"

PACKAGE_NAME = "com.example.xgglassapp"
MAIN_ACTIVITY = f"{PACKAGE_NAME}/.MainActivity"
PREFS_REL = "shared_prefs/blind_helper_settings.xml"
DEVICE_VIDEO_PATH = "/data/local/tmp/xg_glass_sim_video.mp4"
UI_DUMP_PATH = "/data/local/tmp/xg_bench_uidump.xml"

GRADLE_TARGET_EMPTY = 'buildConfigField("String", "XG_SIM_VIDEO_PATH", "\\"\\"")'
GRADLE_TARGET_SIM = (
    f'buildConfigField("String", "XG_SIM_VIDEO_PATH", "\\"{DEVICE_VIDEO_PATH}\\"")'
)

DEFAULT_VIDEOS = [
    ("x_UO_YQAD_k", DEFAULT_VIDEO_CACHE / "yt_x_UO_YQAD_k.mp4", "https://youtu.be/x_UO_YQAD_k"),
    ("L_w5Dc2m5XI", DEFAULT_VIDEO_CACHE / "yt_L_w5Dc2m5XI.mp4", "https://youtu.be/L_w5Dc2m5XI"),
    ("oL5bVJVoNMQ", DEFAULT_VIDEO_CACHE / "yt_oL5bVJVoNMQ.mp4", "https://youtu.be/oL5bVJVoNMQ"),
]


@dataclass(frozen=True)
class BenchmarkMode:
    key: str
    display_name: str
    detection_model: str
    expected_engine_tag: str


MODES: List[BenchmarkMode] = [
    BenchmarkMode(
        key="fast_depth",
        display_name="Fast (Lite0 INT8 + Depth)",
        detection_model="lite0",
        expected_engine_tag="LITE0",
    ),
    BenchmarkMode(
        key="balanced",
        display_name="Balanced (Lite2 INT8 + Depth)",
        detection_model="lite2",
        expected_engine_tag="LITE2",
    ),
    BenchmarkMode(
        key="high_accuracy",
        display_name="High Accuracy (70-Class OV 320px + Depth)",
        detection_model="ov70",
        expected_engine_tag="OV70",
    ),
    BenchmarkMode(
        key="yolo11n",
        display_name="YOLO11n INT8 (On-device + Depth)",
        detection_model="yolo11n",
        expected_engine_tag="YOLO11",
    ),
    BenchmarkMode(
        key="ssd_mobilenet_v2",
        display_name="SSD-MobileNetV2 FP16 (On-device + Depth)",
        detection_model="ssd_mobilenet_v2",
        expected_engine_tag="SSD",
    ),
    BenchmarkMode(
        key="mlkit",
        display_name="ML Kit (Offline + Depth)",
        detection_model="mlkit",
        expected_engine_tag="MLKit",
    ),
]


SUMMARY_RE = re.compile(
    r"Hybrid obstacle summary \((?P<elapsed_s>[\d.]+)s,\s*(?P<source_mode>[^,]+),\s*"
    r"model=(?P<model>[^,]+),\s*profile=(?P<profile>[^,]+),\s*"
    r"hybridCloud=(?P<hybrid_cloud>true|false),\s*sens=(?P<sens>[\d.]+)x\):\s*"
    r"Local=(?P<local_checks>\d+)\s*checks\s*\(~?(?P<local_fps>[\d.]+)\s*FPS,\s*"
    r"avg\s*(?P<avg_local_ms>\d+)\s*ms,\s*(?P<urgent_count>\d+)\s*urgent\),\s*"
    r"Depth=(?P<depth_checks>\d+)\s*checks\s*\(avg\s*(?P<avg_depth_ms>\d+)\s*ms\),\s*"
    r"Cloud=(?P<cloud_checks>\d+)\s*checks\s*\(avg\s*(?P<avg_cloud_ms>\d+)\s*ms\)"
)
LOCAL_OBSTACLE_RE = re.compile(
    r"(?P<engine>OV70|LITE2|YOLO11|YOLO|LITE0|SSD|MLKit)\s+obstacle\s+\((?P<ms>\d+)\s*ms,\s*"
    r"dir=(?P<dir>[^,]+),\s*x=(?P<x>-?\d+)%,\s*dist=(?P<dist>[^,]+),\s*"
    r"level=(?P<level>[^,]+),\s*pan=(?P<pan>[-\d.]+),\s*(?P<label>[^)]+)\):\s*(?P<msg>.*)"
)
APPROACH_RE = re.compile(
    r"(?P<engine>OV70|LITE2|YOLO11|YOLO|LITE0|SSD|MLKit)\s+approach alert\s+\("
    r"TTC=(?P<ttc>[\d.]+)s,\s*v=(?P<v>[-\d.]+)m/s,\s*dir=(?P<dir>[^,]+),\s*"
    r"pan=(?P<pan>[-\d.]+),\s*(?P<label>[^)]+)\):\s*(?P<msg>.*)"
)
DEPTH_RE = re.compile(
    r"DEPTH\s+\((?P<ms>\d+)\s*ms,\s*dir=(?P<dir>[^,]+),\s*dist=(?P<dist>[^,]+),\s*"
    r"flat=(?P<flat>true|false)\):\s*(?P<msg>.*)"
)
SIDE_BEACON_RE = re.compile(
    r"Side beacon\s+\((?P<side>LEFT|RIGHT),\s*pan=(?P<pan>[-\d.]+),\s*(?P<label>[^)]+)\)"
)
BOUNDS_RE = re.compile(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]")


def find_adb() -> str:
    local_app_data = os.environ.get("LOCALAPPDATA", "")
    candidate = Path(local_app_data) / "Android" / "Sdk" / "platform-tools" / "adb.exe"
    if candidate.exists():
        return str(candidate)
    return "adb"


def find_java_home() -> Optional[str]:
    if DEFAULT_JDK21.exists():
        return str(DEFAULT_JDK21)
    env_jh = os.environ.get("JAVA_HOME")
    if env_jh and Path(env_jh).exists():
        return env_jh
    return None


def run_cmd(
    cmd: List[str],
    *,
    cwd: Optional[Path] = None,
    env: Optional[Dict[str, str]] = None,
    input_bytes: Optional[bytes] = None,
    check: bool = True,
    capture: bool = True,
) -> subprocess.CompletedProcess:
    return subprocess.run(
        cmd,
        cwd=str(cwd) if cwd else None,
        env=env,
        input=input_bytes,
        check=check,
        stdout=subprocess.PIPE if capture else None,
        stderr=subprocess.PIPE if capture else None,
    )


def adb_cmd(adb: str, serial: str, *args: str, input_bytes: Optional[bytes] = None, check: bool = True) -> subprocess.CompletedProcess:
    return run_cmd([adb, "-s", serial, *args], input_bytes=input_bytes, check=check)


def adb_shell(adb: str, serial: str, cmd: str, *, input_bytes: Optional[bytes] = None, check: bool = True) -> subprocess.CompletedProcess:
    return adb_cmd(adb, serial, "shell", cmd, input_bytes=input_bytes, check=check)


def build_debug_apk() -> None:
    env = os.environ.copy()
    java_home = find_java_home()
    if java_home:
        env["JAVA_HOME"] = java_home
        env["PATH"] = str(Path(java_home) / "bin") + os.pathsep + env.get("PATH", "")
    gradlew = SAMPLE_DIR / ("gradlew.bat" if os.name == "nt" else "gradlew")
    print(f"[build] Running {gradlew.name} :app:assembleDebug (JAVA_HOME={env.get('JAVA_HOME', 'default')})")
    proc = run_cmd([str(gradlew), ":app:assembleDebug"], cwd=SAMPLE_DIR, env=env, check=False)
    if proc.returncode != 0:
        out = proc.stdout.decode("utf-8", errors="replace")[-3000:]
        err = proc.stderr.decode("utf-8", errors="replace")[-3000:]
        raise RuntimeError(f"Gradle build failed (rc={proc.returncode}):\nSTDOUT:\n{out}\nSTDERR:\n{err}")
    if not APK_X86_64.exists():
        raise FileNotFoundError(f"Expected APK not found: {APK_X86_64}")
    print(f"[build] Built {APK_X86_64.name} ({APK_X86_64.stat().st_size / (1024 * 1024):.1f} MiB)")


def install_apk(adb: str, serial: str) -> None:
    print(f"[install] Installing {APK_X86_64.name} on {serial}...")
    proc = adb_cmd(adb, serial, "install", "-r", "-d", str(APK_X86_64), check=False)
    if proc.returncode != 0:
        err = (proc.stderr or b"").decode("utf-8", errors="replace")
        out = (proc.stdout or b"").decode("utf-8", errors="replace")
        raise RuntimeError(f"APK install failed: {out} {err}")
    for perm in ("android.permission.CAMERA", "android.permission.RECORD_AUDIO"):
        adb_shell(adb, serial, f"pm grant {PACKAGE_NAME} {perm}", check=False)


def read_prefs_xml_bytes(adb: str, serial: str) -> bytes:
    """Reads blind_helper_settings.xml bytes without ever logging its contents."""
    proc = adb_cmd(adb, serial, "shell", "-T", f"run-as {PACKAGE_NAME} cat {PREFS_REL}", check=False)
    if proc.returncode != 0 or not proc.stdout.strip():
        return b"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n</map>\n"
    return proc.stdout


def write_prefs_xml_bytes(adb: str, serial: str, xml_bytes: bytes) -> None:
    """Writes blind_helper_settings.xml safely via base64 stdin without printing contents."""
    encoded = base64.b64encode(xml_bytes) + b"\n"
    proc = adb_cmd(
        adb,
        serial,
        "shell",
        "-T",
        f"run-as {PACKAGE_NAME} sh -c 'base64 -d > {PREFS_REL}'",
        input_bytes=encoded,
        check=False,
    )
    if proc.returncode != 0:
        raise RuntimeError(f"Failed to update {PREFS_REL} (rc={proc.returncode})")


def read_pref_string_values(xml_bytes: bytes, keys: List[str]) -> Dict[str, Optional[str]]:
    root = ET.fromstring(xml_bytes)
    found: Dict[str, Optional[str]] = {k: None for k in keys}
    for elem in root:
        if elem.tag == "string" and elem.attrib.get("name") in found:
            found[elem.attrib["name"]] = elem.text or ""
    return found


def patch_prefs(adb: str, serial: str, updates: Dict[str, Optional[str]]) -> None:
    """Patch or remove specific <string> entries in blind_helper_settings.xml.

    Preserves every other entry (including ai_api_key and rokid_secret) verbatim.
    If a value is None, the key is removed if present.
    Never prints preference values.
    """
    raw = read_prefs_xml_bytes(adb, serial)
    root = ET.fromstring(raw)

    by_name: Dict[str, ET.Element] = {}
    for elem in list(root):
        name = elem.attrib.get("name")
        if name:
            by_name[name] = elem

    for key, val in updates.items():
        if val is None:
            if key in by_name:
                root.remove(by_name[key])
        else:
            if key in by_name:
                by_name[key].tag = "string"
                by_name[key].text = val
            else:
                el = ET.SubElement(root, "string", {"name": key})
                el.text = val

    xml_out = ET.tostring(root, encoding="utf-8", xml_declaration=True)
    write_prefs_xml_bytes(adb, serial, xml_out)


def dump_ui_xml(adb: str, serial: str) -> Optional[ET.Element]:
    dump_proc = adb_shell(adb, serial, f"uiautomator dump --compressed {UI_DUMP_PATH}", check=False)
    if dump_proc.returncode != 0:
        err = (dump_proc.stdout + dump_proc.stderr).decode("utf-8", errors="ignore").strip()
        if err:
            print(f"[ui-warn] uiautomator dump failed: {err[:120]}")
    proc = adb_shell(adb, serial, f"cat {UI_DUMP_PATH}", check=False)
    if proc.returncode != 0 or b"<hierarchy" not in proc.stdout:
        # Fallback without --compressed
        adb_shell(adb, serial, f"uiautomator dump {UI_DUMP_PATH}", check=False)
        proc = adb_shell(adb, serial, f"cat {UI_DUMP_PATH}", check=False)
        if proc.returncode != 0 or b"<hierarchy" not in proc.stdout:
            return None
    text = proc.stdout.decode("utf-8", errors="ignore")
    start = text.find("<hierarchy")
    if start < 0:
        return None
    try:
        return ET.fromstring(text[start:])
    except ET.ParseError:
        return None


def parse_bounds(bounds: str) -> Optional[Tuple[int, int, int, int]]:
    m = BOUNDS_RE.match(bounds.strip())
    if not m:
        return None
    return int(m.group(1)), int(m.group(2)), int(m.group(3)), int(m.group(4))


def get_screen_size(adb: str, serial: str) -> Tuple[int, int]:
    proc = adb_shell(adb, serial, "wm size", check=False)
    txt = proc.stdout.decode("utf-8", errors="ignore")
    m = re.search(r"(\d+)x(\d+)", txt)
    if m:
        return int(m.group(1)), int(m.group(2))
    return 1080, 2400


def find_node(
    root: ET.Element,
    *,
    text: Optional[str] = None,
    text_contains: Optional[str] = None,
    resource_id: Optional[str] = None,
    clickable_only: bool = False,
) -> Optional[Tuple[int, int, int, int, ET.Element]]:
    for node in root.iter("node"):
        if clickable_only and node.attrib.get("clickable") != "true":
            continue
        if resource_id and resource_id not in node.attrib.get("resource-id", ""):
            continue
        ntext = node.attrib.get("text", "")
        cdesc = node.attrib.get("content-desc", "")
        if text is not None and ntext.strip().lower() != text.strip().lower():
            continue
        if text_contains is not None:
            needle = text_contains.lower()
            if needle not in ntext.lower() and needle not in cdesc.lower():
                continue
        b = parse_bounds(node.attrib.get("bounds", ""))
        if b and b[2] > b[0] and b[3] > b[1]:
            return b[0], b[1], b[2], b[3], node
    return None


def tap_center(adb: str, serial: str, bounds: Tuple[int, int, int, int]) -> None:
    cx = (bounds[0] + bounds[2]) // 2
    cy = (bounds[1] + bounds[3]) // 2
    adb_shell(adb, serial, f"input tap {cx} {cy}")


def swipe_vertical(adb: str, serial: str, width: int, height: int, *, down: bool = True) -> None:
    x = width // 2
    if down:
        y1, y2 = int(height * 0.72), int(height * 0.30)
    else:
        y1, y2 = int(height * 0.30), int(height * 0.72)
    adb_shell(adb, serial, f"input swipe {x} {y1} {x} {y2} 300")
    time.sleep(0.6)


def find_and_tap_button(
    adb: str,
    serial: str,
    label: str,
    screen_w: int,
    screen_h: int,
    *,
    resource_id: Optional[str] = None,
    timeout_s: float = 20.0,
) -> bool:
    deadline = time.time() + timeout_s
    scroll_attempts = 0
    direction_down = True
    while time.time() < deadline:
        root = dump_ui_xml(adb, serial)
        if root is None:
            time.sleep(0.8)
            continue
        found = find_node(root, text=label, resource_id=resource_id)
        if found is None and resource_id:
            # Also match by resource_id alone (e.g., uppercased button text "CONNECT")
            found = find_node(root, resource_id=resource_id)
        if found is not None:
            x1, y1, x2, y2, _ = found
            cy = (y1 + y2) // 2
            if int(screen_h * 0.08) <= cy <= int(screen_h * 0.90):
                tap_center(adb, serial, (x1, y1, x2, y2))
                return True
            swipe_vertical(adb, serial, screen_w, screen_h, down=(cy > screen_h // 2))
            continue
        if scroll_attempts < 6:
            swipe_vertical(adb, serial, screen_w, screen_h, down=direction_down)
            scroll_attempts += 1
            if scroll_attempts == 3:
                direction_down = False
        else:
            time.sleep(0.6)
    return False


def dismiss_permission_if_shown(adb: str, serial: str) -> None:
    for _ in range(2):
        root = dump_ui_xml(adb, serial)
        if root is None:
            return
        for allow_text in ("While using the app", "Allow", "Only this time"):
            found = find_node(root, text=allow_text)
            if found is not None:
                tap_center(adb, serial, found[:4])
                time.sleep(0.8)
                break
        else:
            return


def wait_for_connected(adb: str, serial: str, timeout_s: float = 20.0) -> bool:
    deadline = time.time() + timeout_s
    while time.time() < deadline:
        root = dump_ui_xml(adb, serial)
        if root is not None:
            if find_node(root, text_contains="Status: connected") is not None:
                return True
            if find_node(root, text="Start Obstacle Mode") is not None:
                return True
            if find_node(root, text="Disconnect") is not None:
                return True
        dismiss_permission_if_shown(adb, serial)
        time.sleep(0.8)
    return False


def parse_logcat(log_text: str) -> Dict[str, object]:
    summary_match = None
    local_obstacle_count = 0
    local_obstacle_ms: List[int] = []
    depth_alert_count = 0
    ttc_alert_count = 0
    dropoff_alert_count = 0
    side_beacon_count = 0
    detector_error_count = 0
    depth_error_count = 0
    label_counter: Counter[str] = Counter()
    engine_tags: Counter[str] = Counter()
    alert_samples: List[str] = []

    for line in log_text.splitlines():
        if "MainActivity" not in line:
            continue
        sm = SUMMARY_RE.search(line)
        if sm:
            summary_match = sm.groupdict()
            continue

        if "Local detector error" in line:
            detector_error_count += 1
            continue
        if "Depth estimator error" in line:
            depth_error_count += 1
            continue

        lm = LOCAL_OBSTACLE_RE.search(line)
        if lm:
            local_obstacle_count += 1
            local_obstacle_ms.append(int(lm.group("ms")))
            label = lm.group("label").strip().lower()
            label_counter[label] += 1
            engine_tags[lm.group("engine")] += 1
            if len(alert_samples) < 5:
                alert_samples.append(lm.group(0))
            continue

        am = APPROACH_RE.search(line)
        if am:
            ttc_alert_count += 1
            label = am.group("label").strip().lower()
            label_counter[label] += 1
            engine_tags[am.group("engine")] += 1
            if len(alert_samples) < 5:
                alert_samples.append(am.group(0))
            continue

        dm = DEPTH_RE.search(line)
        if dm:
            depth_alert_count += 1
            msg = dm.group("msg")
            if any(tok in msg.lower() for tok in ("step down", "stairs ahead")) or (
                "落差" in msg or "落樓梯" in msg
            ):
                dropoff_alert_count += 1
            if len(alert_samples) < 5:
                alert_samples.append(dm.group(0))
            continue

        bm = SIDE_BEACON_RE.search(line)
        if bm:
            side_beacon_count += 1
            label = bm.group("label").strip().lower()
            label_counter[label] += 1
            continue

    top_labels = ", ".join(f"{lbl}:{cnt}" for lbl, cnt in label_counter.most_common(6))
    top_engine = engine_tags.most_common(1)[0][0] if engine_tags else ""

    res: Dict[str, object] = {
        "summary_found": summary_match is not None,
        "elapsed_s": float(summary_match["elapsed_s"]) if summary_match else 0.0,
        "source_mode": summary_match["source_mode"].strip() if summary_match else "",
        "parsed_model": summary_match["model"].strip() if summary_match else "",
        "parsed_profile": summary_match["profile"].strip() if summary_match else "",
        "parsed_hybrid_cloud": summary_match["hybrid_cloud"].strip() if summary_match else "",
        "sensitivity": summary_match["sens"].strip() if summary_match else "",
        "local_checks": int(summary_match["local_checks"]) if summary_match else 0,
        "local_fps": float(summary_match["local_fps"]) if summary_match else 0.0,
        "avg_local_ms": int(summary_match["avg_local_ms"]) if summary_match else 0,
        "urgent_count": int(summary_match["urgent_count"]) if summary_match else 0,
        "depth_checks": int(summary_match["depth_checks"]) if summary_match else 0,
        "avg_depth_ms": int(summary_match["avg_depth_ms"]) if summary_match else 0,
        "cloud_checks": int(summary_match["cloud_checks"]) if summary_match else 0,
        "avg_cloud_ms": int(summary_match["avg_cloud_ms"]) if summary_match else 0,
        "local_obstacle_alerts": local_obstacle_count,
        "depth_alerts": depth_alert_count,
        "ttc_approach_alerts": ttc_alert_count,
        "dropoff_alerts": dropoff_alert_count,
        "side_beacons": side_beacon_count,
        "detector_errors": detector_error_count,
        "depth_errors": depth_error_count,
        "observed_engine": top_engine,
        "top_labels": top_labels,
        "label_counts": dict(label_counter),
        "alert_samples": alert_samples,
    }
    return res


def probe_video_metadata(video_path: Path) -> Dict[str, str]:
    size_bytes = video_path.stat().st_size
    size_mb = f"{size_bytes / (1024 * 1024):.2f}"
    meta = {
        "file_name": video_path.name,
        "file_bytes": str(size_bytes),
        "file_mb": size_mb,
        "resolution": "unknown",
        "duration_s": "unknown",
    }
    try:
        proc = run_cmd(
            [
                "ffprobe",
                "-v",
                "error",
                "-select_streams",
                "v:0",
                "-show_entries",
                "stream=width,height:format=duration",
                "-of",
                "csv=p=0:s=,",
                str(video_path),
            ],
            check=False,
        )
        if proc.returncode == 0:
            lines = [ln.strip() for ln in proc.stdout.decode("utf-8", errors="ignore").splitlines() if ln.strip()]
            for ln in lines:
                if "," in ln:
                    w, h = ln.split(",")[:2]
                    if w.isdigit() and h.isdigit():
                        meta["resolution"] = f"{w}x{h}"
                else:
                    try:
                        meta["duration_s"] = f"{float(ln):.1f}"
                    except ValueError:
                        pass
    except FileNotFoundError:
        pass
    return meta


def probe_emulator_video_metadata(adb: str, serial: str) -> Dict[str, str]:
    """Use Android's media_metadata or dumpsys media info if ffprobe isn't installed."""
    # Fallback metadata handled by known map or CSV caller
    return {}


KNOWN_VIDEO_META: Dict[str, Dict[str, str]] = {
    "x_UO_YQAD_k": {
        "title": "2026年12月28日",
        "duration_s": "71",
        "resolution": "1280x720 (30 fps, H.264/avc1)",
    },
    "L_w5Dc2m5XI": {
        "title": "2026年12月28日",
        "duration_s": "63",
        "resolution": "1280x720 (30 fps, H.264/avc1)",
    },
    "oL5bVJVoNMQ": {
        "title": "2026年12月28日",
        "duration_s": "64",
        "resolution": "1280x720 (30 fps, H.264/avc1)",
    },
}


def run_single_benchmark(
    adb: str,
    serial: str,
    video_id: str,
    video_url: str,
    video_path: Path,
    mode: BenchmarkMode,
    run_seconds: int,
    screen_w: int,
    screen_h: int,
) -> Dict[str, object]:
    print(f"\n=== Video: {video_id} | Mode: {mode.display_name} ===")
    adb_shell(adb, serial, f"am force-stop {PACKAGE_NAME}", check=False)
    time.sleep(0.5)

    patch_prefs(
        adb,
        serial,
        {
            "blind_helper_detection_model": mode.detection_model,
            "blind_helper_hybrid_cloud": "false",
            "blind_helper_power_saver": "false",
        },
    )

    adb_cmd(adb, serial, "logcat", "-c", check=False)
    adb_shell(adb, serial, f"am start -W -n {MAIN_ACTIVITY}")
    time.sleep(3.0)

    if not find_and_tap_button(adb, serial, "Connect", screen_w, screen_h, resource_id="btnConnect", timeout_s=25.0):
        raise RuntimeError(f"Could not find Connect button for {video_id} / {mode.key}")

    dismiss_permission_if_shown(adb, serial)
    if not wait_for_connected(adb, serial, timeout_s=25.0):
        raise RuntimeError(f"Simulator failed to connect for {video_id} / {mode.key}")

    time.sleep(1.0)
    if not find_and_tap_button(adb, serial, "Start Obstacle Mode", screen_w, screen_h, timeout_s=20.0):
        raise RuntimeError(f"Could not find Start Obstacle Mode button for {video_id} / {mode.key}")

    print(f"[run] Running obstacle mode for {run_seconds}s...")
    time.sleep(run_seconds)

    stopped = find_and_tap_button(adb, serial, "Stop Obstacle Mode", screen_w, screen_h, timeout_s=20.0)
    if not stopped:
        print("[warn] Could not tap Stop Obstacle Mode; falling back to force-stop (may omit summary)")

    # Poll logcat up to 8s for the Hybrid obstacle summary line after stopping
    log_text = ""
    poll_deadline = time.time() + 8.0
    time.sleep(2.0)
    while True:
        proc = adb_cmd(adb, serial, "logcat", "-d", "-v", "time", "-s", "MainActivity:I", check=False)
        log_text = proc.stdout.decode("utf-8", errors="replace")
        if "Hybrid obstacle summary" in log_text or time.time() >= poll_deadline:
            break
        time.sleep(0.8)

    adb_shell(adb, serial, f"am force-stop {PACKAGE_NAME}", check=False)
    time.sleep(1.0)

    parsed = parse_logcat(log_text)
    if not parsed["summary_found"]:
        print("[warn] Hybrid obstacle summary not found! All matching MainActivity lines:")
        for ln in log_text.splitlines():
            if any(k in ln.lower() for k in ("summary", "error", "obstacle", "depth", "approach", "side beacon", "stopped", "已停止", "local=", "stream")):
                print("  ", ln)
        print("[warn] Last 15 MainActivity lines:")
        for ln in log_text.splitlines()[-15:]:
            print("  ", ln)

    row: Dict[str, object] = {
        "timestamp": datetime.now().isoformat(timespec="seconds"),
        "video_id": video_id,
        "video_url": video_url,
        "video_file": video_path.name,
        "mode_key": mode.key,
        "mode_name": mode.display_name,
        "detection_model": mode.detection_model,
        "expected_engine": mode.expected_engine_tag,
        **{k: v for k, v in parsed.items() if k not in ("label_counts", "alert_samples")},
    }
    row["_label_counts"] = parsed["label_counts"]
    row["_alert_samples"] = parsed["alert_samples"]

    print(
        f"[result] summary={row['summary_found']} src={row['source_mode']} "
        f"engine={row['observed_engine']} elapsed={row['elapsed_s']}s "
        f"local={row['local_checks']} ({row['local_fps']} FPS, avg {row['avg_local_ms']} ms, urgent={row['urgent_count']}) "
        f"depth={row['depth_checks']} (avg {row['avg_depth_ms']} ms) "
        f"alerts(obs={row['local_obstacle_alerts']}, depth={row['depth_alerts']}, ttc={row['ttc_approach_alerts']}, drop={row['dropoff_alerts']}, side={row['side_beacons']}) "
        f"errs(det={row['detector_errors']}, dep={row['depth_errors']})"
    )
    return row


def write_csv(rows: List[Dict[str, object]], csv_path: Path) -> None:
    csv_path.parent.mkdir(parents=True, exist_ok=True)
    fieldnames = [
        "timestamp",
        "video_id",
        "video_url",
        "video_file",
        "mode_key",
        "mode_name",
        "detection_model",
        "expected_engine",
        "observed_engine",
        "summary_found",
        "source_mode",
        "elapsed_s",
        "parsed_model",
        "parsed_profile",
        "parsed_hybrid_cloud",
        "sensitivity",
        "local_checks",
        "local_fps",
        "avg_local_ms",
        "urgent_count",
        "depth_checks",
        "avg_depth_ms",
        "cloud_checks",
        "avg_cloud_ms",
        "local_obstacle_alerts",
        "depth_alerts",
        "ttc_approach_alerts",
        "dropoff_alerts",
        "side_beacons",
        "detector_errors",
        "depth_errors",
        "top_labels",
    ]
    with csv_path.open("w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=fieldnames)
        writer.writeheader()
        for r in rows:
            writer.writerow({k: r.get(k, "") for k in fieldnames})


def write_summary_md(
    rows: List[Dict[str, object]],
    video_infos: List[Dict[str, str]],
    md_path: Path,
    run_seconds: int,
    serial: str,
) -> None:
    md_path.parent.mkdir(parents=True, exist_ok=True)
    lines: List[str] = []
    lines.append("# Blind Helper — Offline Obstacle Mode Benchmark Summary")
    lines.append("")
    lines.append(f"- **Date:** {datetime.now().strftime('%Y-%m-%d %H:%M')}")
    lines.append(f"- **Device:** `{serial}` (Android emulator, x86_64 debug APK)")
    lines.append(f"- **Run duration per trial:** ~{run_seconds}s active obstacle mode (`blind_helper_power_saver=false`)")
    lines.append(f"- **Total runs:** {len(rows)} ({len(video_infos)} videos × {len({r['mode_key'] for r in rows})} modes)")
    lines.append(f"- **Raw CSV:** [`obstacle_benchmark_raw.csv`](obstacle_benchmark_raw.csv)")
    lines.append("")
    lines.append("## 1. Test Videos")
    lines.append("")
    lines.append("| Video ID | URL | Title | Duration | Resolution / Codec | File Size | Local Cache File |")
    lines.append("|---|---|---|---:|---|---:|---|")
    for vi in video_infos:
        lines.append(
            f"| `{vi['video_id']}` | {vi['url']} | {vi['title']} | {vi['duration_s']} s | "
            f"{vi['resolution']} | {vi['file_mb']} MiB | `{vi['file_name']}` |"
        )
    lines.append("")
    lines.append("*(All downloaded `.mp4` files are stored outside the git repo under `%USERPROFILE%\\.xg-glass\\video_cache\\`.)*")
    lines.append("")

    # Aggregate 4-mode table
    lines.append("## 2. Aggregate 4-Mode Comparison (Mean Across All Videos)")
    lines.append("")
    lines.append(
        "| Mode | Runs | Source | Local FPS | Avg Local Latency (ms) | Local Checks | "
        "Depth Checks | Avg Depth Latency (ms) | Urgent Count | Obs Alerts | Depth Alerts | "
        "TTC Alerts | Drop-off Alerts | Side Beacons | Errors |"
    )
    lines.append("|---|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|")

    by_mode: Dict[str, List[Dict[str, object]]] = defaultdict(list)
    mode_order = [m.key for m in MODES]
    mode_names = {m.key: m.display_name for m in MODES}
    for r in rows:
        by_mode[str(r["mode_key"])].append(r)

    agg_stats: Dict[str, Dict[str, float]] = {}
    for mk in mode_order:
        items = by_mode.get(mk, [])
        if not items:
            continue
        n = len(items)
        avg_fps = sum(float(x["local_fps"]) for x in items) / n
        avg_local_ms = sum(float(x["avg_local_ms"]) for x in items) / n
        avg_local_checks = sum(int(x["local_checks"]) for x in items) / n
        avg_depth_checks = sum(int(x["depth_checks"]) for x in items) / n
        avg_depth_ms = sum(float(x["avg_depth_ms"]) for x in items) / n
        tot_urgent = sum(int(x["urgent_count"]) for x in items)
        tot_obs = sum(int(x["local_obstacle_alerts"]) for x in items)
        tot_depth = sum(int(x["depth_alerts"]) for x in items)
        tot_ttc = sum(int(x["ttc_approach_alerts"]) for x in items)
        tot_drop = sum(int(x["dropoff_alerts"]) for x in items)
        tot_side = sum(int(x["side_beacons"]) for x in items)
        tot_err = sum(int(x["detector_errors"]) + int(x["depth_errors"]) for x in items)
        sources = "/".join(sorted({str(x["source_mode"] or "?") for x in items}))
        agg_stats[mk] = {
            "fps": avg_fps,
            "local_ms": avg_local_ms,
            "depth_ms": avg_depth_ms,
            "urgent": tot_urgent,
            "obs": tot_obs,
            "depth": tot_depth,
            "ttc": tot_ttc,
            "drop": tot_drop,
            "side": tot_side,
        }
        lines.append(
            f"| {mode_names.get(mk, mk)} | {n} | `{sources}` | {avg_fps:.2f} | {avg_local_ms:.1f} | "
            f"{avg_local_checks:.1f} | {avg_depth_checks:.1f} | {avg_depth_ms:.1f} | "
            f"{tot_urgent} | {tot_obs} | {tot_depth} | {tot_ttc} | {tot_drop} | {tot_side} | {tot_err} |"
        )
    lines.append("")

    # Per-video breakdown
    lines.append("## 3. Per-Video Results")
    lines.append("")
    lines.append(
        "| Video | Mode | Elapsed (s) | Source | Local Checks | Local FPS | Avg Local (ms) | "
        "Depth Checks | Avg Depth (ms) | Urgent | Obs | Depth | TTC | Drop-off | Side | Top Labels |"
    )
    lines.append("|---|---|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|")
    for r in rows:
        lines.append(
            f"| `{r['video_id']}` | {r['mode_name']} | {float(r['elapsed_s']):.1f} | `{r['source_mode']}` | "
            f"{r['local_checks']} | {float(r['local_fps']):.1f} | {r['avg_local_ms']} | "
            f"{r['depth_checks']} | {r['avg_depth_ms']} | {r['urgent_count']} | "
            f"{r['local_obstacle_alerts']} | {r['depth_alerts']} | {r['ttc_approach_alerts']} | "
            f"{r['dropoff_alerts']} | {r['side_beacons']} | {r['top_labels'] or '—'} |"
        )
    lines.append("")

    # Key findings
    lines.append("## 4. Key Findings & Tradeoffs (Progress Report / Poster Notes)")
    lines.append("")
    if agg_stats:
        fastest = max(agg_stats.items(), key=lambda kv: kv[1]["fps"])
        slowest = min(agg_stats.items(), key=lambda kv: kv[1]["fps"])
        lines.append(
            f"- **Throughput range (emulator CPU):** `{mode_names.get(fastest[0], fastest[0])}` achieved the highest mean throughput "
            f"at **{fastest[1]['fps']:.2f} FPS** ({fastest[1]['local_ms']:.0f} ms/frame avg), while "
            f"`{mode_names.get(slowest[0], slowest[0])}` ran at **{slowest[1]['fps']:.2f} FPS** ({slowest[1]['local_ms']:.0f} ms/frame avg)."
        )
    lines.append(
        "- **Async MiDaS-small depth isolation:** Depth estimation runs asynchronously on its own coroutine interval (`900 ms` in `fast_depth`, "
        "`800 ms` otherwise) so monocular depth latency does not block the foreground object detector loop."
    )
    lines.append(
        "- **Mode selection guidance:**\n"
        "  - Use **Fast (Lite0 INT8 + Depth)** on lower-end phones or crowded streets where response speed and TTC warnings matter most.\n"
        "  - Use **Balanced (Lite2 INT8 + Depth)** as the default daily profile for stronger obstacle recall with responsive frame rates.\n"
        "  - Use **High Accuracy (70-Class OV 320px + Depth)** when broader indoor/outdoor hazard labels (stairs, poles, doors, furniture) outweigh frame-rate cost.\n"
        "  - Use **ML Kit (Offline + Depth)** as a lightweight zero-model-overhead fallback baseline."
    )
    lines.append(
        "- **Caveat for physical-device reporting:** Emulator numbers reflect host-CPU execution in `x86_64` debug builds without mobile NPU/GPU delegates. "
        "Re-run on a physical `arm64-v8a` Android phone before finalizing absolute latency claims on the 27 Jan poster."
    )
    lines.append("")
    md_path.write_text("\n".join(lines), encoding="utf-8")


def main() -> int:
    parser = argparse.ArgumentParser(description="Benchmark Blind Helper offline obstacle modes on Android emulator.")
    parser.add_argument("--device", default="emulator-5554", help="ADB device serial (default: emulator-5554)")
    parser.add_argument("--run-seconds", type=int, default=18, help="Seconds to run obstacle mode per trial (default: 18)")
    parser.add_argument("--modes", default="all", help="Comma-separated mode keys or 'all'")
    parser.add_argument("--videos", nargs="*", help="Optional explicit .mp4 paths (overrides default 3 YouTube cache clips)")
    parser.add_argument("--out-dir", type=Path, default=DEFAULT_RESULTS_DIR, help="Output directory for CSV/MD results")
    parser.add_argument("--skip-clean-rebuild", action="store_true", help="Skip clean APK rebuild/reinstall in finally (still restores build.gradle.kts)")
    args = parser.parse_args()

    adb = find_adb()
    serial = args.device

    # Select videos
    videos: List[Tuple[str, Path, str]] = []
    if args.videos:
        for vp in args.videos:
            p = Path(vp)
            if not p.exists():
                raise FileNotFoundError(f"Video not found: {p}")
            vid = p.stem.removeprefix("yt_")
            videos.append((vid, p, f"local:{p.name}"))
    else:
        for vid, p, url in DEFAULT_VIDEOS:
            if not p.exists():
                raise FileNotFoundError(f"Cached video missing: {p}")
            videos.append((vid, p, url))

    # Select modes
    if args.modes.strip().lower() == "all":
        selected_modes = list(MODES)
    else:
        wanted = {m.strip() for m in args.modes.split(",") if m.strip()}
        selected_modes = [m for m in MODES if m.key in wanted]
        if not selected_modes:
            raise ValueError(f"No valid modes matched: {args.modes}")

    # Verify emulator reachable
    dev_proc = adb_cmd(adb, serial, "get-state", check=False)
    if dev_proc.returncode != 0 or b"device" not in dev_proc.stdout:
        raise RuntimeError(f"ADB device {serial} is not online: {dev_proc.stdout} {dev_proc.stderr}")

    screen_w, screen_h = get_screen_size(adb, serial)
    print(f"[init] Device {serial} online ({screen_w}x{screen_h})")

    # Snapshot original prefs (only the 3 keys we touch, never print secrets)
    orig_prefs_raw = read_prefs_xml_bytes(adb, serial)
    orig_keys = read_pref_string_values(
        orig_prefs_raw,
        [
            "blind_helper_detection_model",
            "blind_helper_hybrid_cloud",
            "blind_helper_perf_mode",
            "blind_helper_power_saver",
        ],
    )
    print(f"[init] Captured original presence for benchmarked preference keys (secrets untouched & unlogged)")

    # Snapshot exact build.gradle.kts bytes to preserve CRLF/LF identically
    orig_gradle_bytes = BUILD_GRADLE.read_bytes()
    orig_gradle_text = orig_gradle_bytes.decode("utf-8")
    count = orig_gradle_text.count(GRADLE_TARGET_EMPTY)
    if count != 1:
        raise RuntimeError(
            f"Expected exactly 1 occurrence of XG_SIM_VIDEO_PATH empty line in {BUILD_GRADLE}, found {count}"
        )
    patched_gradle_bytes = orig_gradle_text.replace(GRADLE_TARGET_EMPTY, GRADLE_TARGET_SIM, 1).encode("utf-8")

    rows: List[Dict[str, object]] = []
    video_infos: List[Dict[str, str]] = []
    for vid, vpath, vurl in videos:
        meta = probe_video_metadata(vpath)
        known = KNOWN_VIDEO_META.get(vid, {})
        video_infos.append(
            {
                "video_id": vid,
                "url": vurl,
                "title": known.get("title", vid),
                "duration_s": known.get("duration_s", meta["duration_s"]),
                "resolution": known.get("resolution", meta["resolution"]),
                "file_mb": meta["file_mb"],
                "file_name": meta["file_name"],
            }
        )

    try:
        # 1) Patch build.gradle.kts, build & install simulator-video APK
        print("[gradle] Temporarily setting XG_SIM_VIDEO_PATH to", DEVICE_VIDEO_PATH)
        BUILD_GRADLE.write_bytes(patched_gradle_bytes)
        build_debug_apk()
        install_apk(adb, serial)

        # 2) Run each video x each mode
        for vid, vpath, vurl in videos:
            print(f"\n[push] Pushing {vpath.name} ({vpath.stat().st_size / (1024 * 1024):.2f} MiB) -> {DEVICE_VIDEO_PATH}")
            adb_cmd(adb, serial, "push", str(vpath), DEVICE_VIDEO_PATH)
            for mode in selected_modes:
                row = run_single_benchmark(
                    adb=adb,
                    serial=serial,
                    video_id=vid,
                    video_url=vurl,
                    video_path=vpath,
                    mode=mode,
                    run_seconds=args.run_seconds,
                    screen_w=screen_w,
                    screen_h=screen_h,
                )
                rows.append(row)
                # Write incrementally so partial results are never lost
                write_csv(rows, args.out_dir / "obstacle_benchmark_raw.csv")

        write_summary_md(
            rows=rows,
            video_infos=video_infos,
            md_path=args.out_dir / "obstacle_benchmark_summary.md",
            run_seconds=args.run_seconds,
            serial=serial,
        )
        print(f"\n[done] Wrote {args.out_dir / 'obstacle_benchmark_raw.csv'}")
        print(f"[done] Wrote {args.out_dir / 'obstacle_benchmark_summary.md'}")
    finally:
        # Always restore exact original preference keys (preserving ai_api_key etc.)
        try:
            patch_prefs(adb, serial, orig_keys)
            print("[cleanup] Restored original benchmarked preference keys in blind_helper_settings.xml")
        except Exception as exc:
            print(f"[cleanup-warn] Failed to restore preference keys: {exc}", file=sys.stderr)

        # Always restore exact original build.gradle.kts bytes
        BUILD_GRADLE.write_bytes(orig_gradle_bytes)
        print("[cleanup] Restored samples/blind-helper/app/build.gradle.kts to exact original bytes")

        # Clean temporary device video/dump files
        adb_shell(adb, serial, f"rm -f {DEVICE_VIDEO_PATH} {UI_DUMP_PATH}", check=False)

        if not args.skip_clean_rebuild:
            print("[cleanup] Rebuilding & reinstalling clean debug APK (XG_SIM_VIDEO_PATH=\"\")...")
            build_debug_apk()
            install_apk(adb, serial)
            print("[cleanup] Clean debug APK installed on", serial)

    return 0


if __name__ == "__main__":
    raise SystemExit(main())

# Blind Helper — Benchmarks (Objective 3)

Reusable scripts and instructions for benchmarking Vision AI models (**Part A1**) and Hybrid Obstacle Mode FPS/latency (**Part A2**) for the 13 Jan 2027 progress report and 27 Jan 2027 poster.

---

## 1. Recommended Test Photos (`images/`)

Drop these 6 photos (phone photos from HKUST or local test scenes) into `samples/blind-helper/benchmarks/images/`.  
With `--tasks auto`, filenames determine which task runs automatically:

| Filename | Auto-Matched Task(s) | What to Capture |
|---|---|---|
| `scene_campus.jpg` | `describe_en`, `describe_yue` | General walkway, atrium, or indoor room |
| `menu_bilingual.jpg` | `ocr_yue` | Dense bilingual restaurant menu with HK$ prices |
| `ocr_sign.jpg` | `ocr_yue` | Door label, lift panel, or directional sign |
| `obstacle_clear.jpg` | `obstacle_yue` | Clear open walkway (checks false positives) |
| `obstacle_blocked.jpg` | `obstacle_yue` | Person, bag, chair, or bike blocking the path |
| `obstacle_stairs.jpg` | `obstacle_yue` | Stairs, escalator, curb, or glass door |

*(Any other filename runs all 4 tasks automatically.)*

---

## 2. Part A1 — Vision AI Benchmark (6 Models)

Default models tested:
- `gemini-2.5-flash-lite`
- `gemini-2.5-flash`
- `gemini-3.8-flash`
- `gpt-4o-mini`
- `gpt-4.1-mini`
- `qwen-vl`

*(Note: `deepseek/deepseek-v4-flash` was tested earlier and confirmed text-only on the HKUST GenAI endpoint: `HTTP 404: No endpoints found that support image input`.)*

> **Security:** Never save or commit your API key in any file. Set `HKUST_API_KEY` only in your terminal session.

### PowerShell (Windows)
```powershell
$env:HKUST_API_KEY = "YOUR_HKUST_GENAI_KEY"
python samples\blind-helper\benchmarks\run_model_benchmark.py --runs 2
```

### Bash (macOS / Linux)
```bash
export HKUST_API_KEY="YOUR_HKUST_GENAI_KEY"
python3 samples/blind-helper/benchmarks/run_model_benchmark.py --runs 2
```

### Quick Single-Image Test / Dry Run
```powershell
# Validate resizing and planned call matrix without using API credits:
python samples\blind-helper\benchmarks\run_model_benchmark.py --dry-run --image path\to\menu.jpg --tasks describe_en,describe_yue,ocr_yue,obstacle_yue --runs 1
```

### Outputs (`samples/blind-helper/benchmarks/results/`)
- `benchmark_raw.csv` — every run with HTTP status, latency (ms), payload KB, token counts, `finish_reason`, raw output, and error message.
- `benchmark_summary.md` — Markdown tables ready to copy into the progress report & poster (overall per-model latency/success table + per-task sample outputs to inspect Cantonese naturalness, menu price accuracy, and obstacle false positives).

---

## 3. Part A2 — Hybrid Obstacle Mode FPS & Latency (Emulator / Phone)

1. Launch the simulator with a local walking clip (`.mp4`), e.g.:
   ```powershell
   xg-glass run --sim --local_video "$env:USERPROFILE\.xg-glass\video_cache\yt_7VyDBm8hzaQ.mp4"
   ```
   *(Remember to inspect `git diff samples/blind-helper/app/build.gradle.kts` afterwards, since `xg-glass run --sim` can duplicate `buildConfigField` lines.)*
2. Connect the Simulator, tap **Start Obstacle Mode**, let it run for ~20–30 seconds, then tap **Stop Obstacle Mode**.
3. Pull the exact summary from `logcat`:
   ```powershell
   $adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
   & $adb logcat -d -s BlindHelper | Select-String "Hybrid obstacle summary|Local obstacle|Cloud VLM"
   ```
4. Record `Local checks`, `FPS`, `avg ms`, `urgent count`, `Cloud checks`, and `avg Cloud ms` in `PROGRESS.md`.

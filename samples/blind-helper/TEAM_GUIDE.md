# Blind Helper — Quick Guide for Teammates

> **Last updated:** 2026-12-25  
> **Repo:** `https://github.com/akazahoko/xg-glass-sdk` → folder **`samples/blind-helper/`**  
> **Deadlines:** **13 Jan 2027 (23:59)** Progress Report & Poster | **27 Jan 2027** Progress Day (register 1:45 PM, LTK)

## 1. What is Blind Helper?
An assistive smart-glasses app for blind / low-vision users. The glasses camera sees what's ahead, AI understands it, and the app **speaks clear answers** in **English** or **Hong Kong Cantonese**.

---

## 2. What Already Works Today ✅
- **Describe Scene** — Takes a photo and speaks 1–2 short sentences about what's in front of you.
- **Read Text (`mode_ocr`, Hybrid)** — Fast offline **Google ML Kit OCR (Chinese + English)** first; automatically falls back to Vision AI if needed.
- **Enlarge View 2.2× (`mode_enlarge`)** — Zooms into the center of the view, shows the enlarged image on screen, and speaks the details.
- **Ask Question (Voice)** — Speak a question or command (*"read text"*, *"zoom"*, *"start/stop obstacle"*, *"讀字"*, *"放大"*, *"開/停障礙物"*) in EN or Cantonese.
- **Real-time Obstacle Mode (`mode_obstacles`)** — Checks ~1 frame/sec with non-blocking speech, stays silent when `SAFE`, warns only about real blocking people/objects (zero false car/bike alerts in our latest test).
- **Hands-free Gestures** — Single tap = Describe Scene, Double tap = Read Text, Long press = Start/Stop Obstacle Mode.
- **English & Hong Kong Cantonese TTS** — Local HK voice (`yue-HK`) and `en-US` working smoothly on the Simulator.
- **Easy Simulator Testing** — **`Pick Test Photo`** (for menus/signs) and **`--local_video`** (for walking videos).

*(For exact latency numbers, OCR audit, and technical details, see [`PROGRESS.md`](PROGRESS.md).)*

---

## 3. How to Run It on Your PC (5-Minute Setup)
1. **Pull `main`** from GitHub Desktop (or `git clone https://github.com/akazahoko/xg-glass-sdk.git`).
2. **Install once:**
   - Android Studio with **Android SDK Platform 36** + an Emulator (or Android phone with USB debugging).
   - Enable **Windows Hypervisor Platform** (Windows only, needed for the emulator).
   - Install the CLI: `pip install -e tools/` (from repo root).
3. **Run on the Simulator:**
   ```powershell
   cd samples/blind-helper
   xg-glass run --sim
   ```
   *(To test with a walking video: `xg-glass run --sim --local_video C:\path\to\video.mp4`)*
4. **Get your free HKUST AI API key** *(no VPN needed!)*:
   - Go to **`https://hkust.developer.azure-api.net`**, sign in with HKUST login, subscribe to **HKUST GenAI**, and copy your **Primary key**.
   - **NEVER commit or send your API key in chat.**
5. **Enter settings inside the app:** expand **▶ AI Settings**, paste your key, and tap **Apply Settings**:
   - **API Base URL:** `https://hkust.azure-api.net/hkust-genai/v1/`
   - **Model:** `gemini-2.5-flash-lite` *(fastest; try `deepseek/deepseek-v4-flash` or `gpt-4o-mini` to compare)*
   - **Language (`en / yue`):** `en` for English, `yue` for Cantonese

---

## 4. What Is Still Needed (Suggested Team Split)

### Code & AI Improvements
- [ ] **Hybrid On-Device Object Detection** *(biggest upgrade, \$0 cost)* — Add **YOLO11n/YOLOv8n (TFLite)** or **Google ML Kit Object Detection** running locally at **15–30 FPS** for fast vehicles/people/blocking objects, while keeping Cloud AI for stairs, curbs, and scene descriptions.
- [ ] **Smart OCR Summarization** — Our menu test showed ML Kit misreads tiny prices (`HK$1,180 → HK21,180`) and reads 2+ mins of raw text. Send long/dense menus to Vision AI to fix prices and speak a **10–15 s summary**.
- [ ] **Smarter Enlarge View** — Let users crop around a **requested object** (not just the center), matching [`doc/proposal-system.md`](../../doc/proposal-system.md).
- [ ] **Haptic Alerts + Interrupt Speech** — Vibrate phone/glasses on obstacle warnings and let a quick tap stop long TTS playback immediately.
- [ ] **Real Glasses Port** — Test on the assigned glasses (**Rokid / RayNeo / INMO**) once Prof. Meng confirms the model.

### Testing & Deliverables (Before 13 Jan & 27 Jan)
- [ ] **Record 3–5 short HKUST videos** (20–30 s `.mp4`): stairs, blocked walkways, doors, campus signs, menus, HKD banknotes.
- [ ] **Model Benchmark Table** — Compare **`gemini-2.5-flash-lite`** vs **`gemini-2.5-flash`** vs **`deepseek/deepseek-v4-flash`** vs **`gpt-4o-mini`** (latency, false alarms, OCR/price accuracy, Cantonese quality).
- [ ] **Mid-term Progress Report & Poster** — Draft by ~11 Jan, submit by **13 Jan 23:59**; print & pitch on **27 Jan**.
- [ ] **Final Phase (Feb+)** — Hardware testing, user evaluation (blindfolded volunteers / NGO feedback), safety disclaimer, final report & demo video.

---

## 5. Where Key Files Live
| File | What it does |
|---|---|
| [`BlindHelperEntry.kt`](xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/BlindHelperEntry.kt) | All commands, prompts, Obstacle Mode, gestures |
| [`AiClient.kt`](xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/AiClient.kt) | Image compression + HKUST / OpenAI-compatible AI calls |
| [`MultilingualTts.kt`](xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/MultilingualTts.kt) | English (`en-US`) & HK Cantonese (`yue-HK`) speech |
| [`VoiceRecognizer.kt`](xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/VoiceRecognizer.kt) | Speech-to-text for Voice Q&A & voice commands |
| [`SimulatorGlassesClient.kt`](../../devices/device-simulator/src/main/java/com/xgglass/device/sim/SimulatorGlassesClient.kt) | Simulator camera/video + **Google ML Kit OCR** |
| [`PROGRESS.md`](PROGRESS.md) | Full dev log, latency numbers & OCR accuracy audit |

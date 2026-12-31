# Blind Helper (HKUST ECE FYP)

An assistive smart-glasses Android app built with [`xg-glass-sdk`](https://github.com/hkust-spark/xg-glass-sdk). It captures what the user sees, analyzes it with a multimodal AI model, and speaks clear guidance aloud in **English** or **Hong Kong Cantonese**.

> 👥 **New teammate? Start here:** [`TEAM_GUIDE.md`](TEAM_GUIDE.md)  
> 📋 **Development status, benchmarks & next steps:** see [`blind-helper-progress.md`](../../docs/blind-helper-progress.md) (moved to `docs/`).

## Features

- **Describe Scene** — Captures a photo and speaks a concise 1–2 sentence description of objects, layout, and obstacles.
- **Read Text (`mode_ocr`, Hybrid)** — Tries fast, offline **Google ML Kit Chinese + Latin OCR** first (via `SimulatorGlassesClient.ocrExtract()`); automatically falls back to Vision AI (`detail: "high"`) if no text is found or the device doesn't support it.
- **Enlarge View 2.2× (`mode_enlarge`)** — Crops and smoothly upscales the center of the view, displays it on screen, and speaks zoomed-in details (also triggered via voice *"enlarge"*, *"zoom"*, *"放大"*).
- **Ask Question (Voice)** — Listens with Android Speech Recognition (`en-US` / `yue-Hant-HK`), routes voice commands, or answers spoken questions about the current view.
- **Start / Stop Obstacle Mode (`mode_obstacles`)** — Streams video frames continuously with **non-blocking TTS**, repeat suppression, anti-hallucination prompting, and effective `checks/s` + latency logging.
- **Hands-free Glasses Gestures** — Single tap → Describe Scene; double tap → Read Text; long press → toggle Obstacle Mode.
- **English & Hong Kong Cantonese TTS** — Uses `MultilingualTts` (`en-US` and `yue-HK` / `zh-HK`) with automatic voice selection and WAV playback fallback.
- **Simulator Test Photo & Demo Mode** — Includes **`Pick Test Photo` / `Clear Test Photo`** buttons for testing menus/signs, plus graceful Demo Mode when no API key is configured.

## Supported Devices

Configured in `xg-glass.yaml`:
- `simulator` (Android Emulator / phone camera for development)
- `rokid` (real smart glasses adapter)

## Setup for Teammates

1. Clone this repository (`https://github.com/akazahoko/xg-glass-sdk`) and go to `samples/blind-helper`:
   ```powershell
   git clone https://github.com/akazahoko/xg-glass-sdk.git
   cd xg-glass-sdk/samples/blind-helper
   ```
   *(The project references the SDK root at `../..` in `xg-glass.yaml` and `settings.gradle.kts`.)*

2. Prerequisites:
   - Android Studio with **Android SDK Platform 36** and an Emulator (or Android phone with USB debugging).
   - **JDK 21** (required for Gradle / AGP; the `xg-glass` CLI installs a managed JDK 21 under `~/.xg-glass/jdk/`).
   - Python 3.9+ with the `xg-glass` CLI (`pip install -e ../../tools`).

3. Build & run on the Simulator:
   ```powershell
   xg-glass build
   xg-glass run --sim
   ```

## AI Settings (In-App)

## AI Settings (In-App)

All settings live in a single `SettingsManager` (`app/src/main/java/.../SettingsManager.kt`, persisted under the `blind_helper_settings` key) — the one source of truth shared by the settings UI, the logic module, and background tools. The settings UI shows friendly labels but persists the exact raw tokens the logic reads (e.g. `en` / `yue` for language). Nothing else in the app touches SharedPreferences for settings.

Expand **▶ AI Settings** inside the app and enter your own key (stored locally in Android `SharedPreferences` — **never commit API keys to Git**):

- **API Base URL:** `https://hkust.azure-api.net/hkust-genai/v1/` *(uses `api-key` header automatically for `azure-api.net`, or `Authorization: Bearer` for OpenAI/DeepSeek endpoints)*
- **Model:** `gemini-2.5-flash-lite` *(also tested with `gemini-2.5-flash`; supports `deepseek/deepseek-v4-flash`, `gpt-4o-mini`, `qwen-vl`, etc.)*
- **API Key:** Your personal HKUST GenAI API Primary Key (from `hkust.developer.azure-api.net`)
- **Language (`en / yue`):** `en` for English, `yue` for Hong Kong Cantonese

Tap **Apply Settings** after making changes.

## Project Structure

- `xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/BlindHelperEntry.kt` — App commands, prompts, Obstacle Mode loop, and settings.
- `xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/AiClient.kt` — Image compression, OpenAI-compatible HTTP client, and latency timing.
- `xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/MultilingualTts.kt` — English (`en-US`) & Cantonese (`yue-HK`) speech synthesis.
- `app/` — Android host app UI, permissions, and manifest.
- `xg-glass.yaml` — SDK path, entry class, and target devices (`[rokid, simulator]`).

# Blind Helper — Development Progress & Next Steps

> **Last updated:** 2027-01-01 (camera/settings/debug UI refresh, landscape, hardware zoom, obstacle boxes, Material 3)  
> **Git `HEAD`:** 2027-01-01 changes on top of `40febdd` (`main`)  
> **Project:** HKUST ECE Final Year Project (**MZ02**) — *xg.glass: Unified Smart Glasses Development SDK* (reference app: **Blind Helper** for visually impaired users)  
> **Supervisor:** Prof. Zili Meng (`zilim@ust.hk`)  
> **System proposal:** [`../../doc/proposal-system.md`](../../doc/proposal-system.md)

## 1. Key Deadlines

| Date | Deliverable |
|---|---|
| **13 Jan 2027, 23:59** | **Progress report** (Canvas + FYPMS) and **mid-term poster** (FYPMS) |
| **25 Jan 2027** | Poster stands set up (LTK & LTJ communal area) |
| **27 Jan 2027, before 1:00 PM** | Print & mount poster (up to HKD 200 reimbursed) |
| **27 Jan 2027, 1:45 PM** | Mid-term Progress Day registration & ~5-minute poster pitch (2:00–5:30 PM, LTK) |

---

## 2. Everything Built & Changed (2026-12-24 to 2026-12-25)

### Environment & Project Structure
- Set up Android Studio (SDK Platform 36.1, Build Tools 36.0.0, Emulator API 37 with **WHPX** hardware acceleration), managed **JDK 21** (`~/.xg-glass/jdk/`), and `yt-dlp` for video-based simulator testing.
- Moved the app into the team repository at **`samples/blind-helper/`** following the repo's `samples/` convention, with relative SDK references pointing to `../..`.
- Configured [`xg-glass.yaml`](xg-glass.yaml) with **`devices: [rokid, simulator]`** (removed **Omi**, which has no camera or speaker).
- Note on AI access in Hong Kong: Google AI Studio's free Gemini API is **region-blocked in HK**. We use the **HKUST GenAI API** (`https://hkust.azure-api.net/hkust-genai/v1/`, no VPN required) with the `api-key` header, giving access to Gemini, OpenAI, DeepSeek, and Qwen vision models from one OpenAI-compatible endpoint.

### Added / Modified Files

#### `samples/blind-helper/`
- [`xgglass_app_logic/.../MultilingualTts.kt`](xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/MultilingualTts.kt) *(new)*
  - Fixes the SDK's English-only `playAudio(Tts(...))` limitation.
  - Selects local Hong Kong Cantonese (`yue-hk-x-yud-local`, `yue-HK`) when Language is `yue` and `en-US` when Language is `en`.
  - Synthesizes speech to a temp WAV file and plays via `AudioSource.RawBytes`, with fallback to direct `TextToSpeech.speak()`.
- [`xgglass_app_logic/.../AiClient.kt`](xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/AiClient.kt) *(new)*
  - Lightweight OpenAI-compatible HTTP client using built-in `HttpURLConnection` + `org.json` (zero extra Gradle dependencies).
  - Auto-selects `api-key` header for `azure-api.net` (HKUST GenAI API) and `Authorization: Bearer` for direct DeepSeek/OpenAI.
  - Compresses JPEGs (configurable `maxWidth`: `640 px` default, `384 px` for Obstacle Mode) before Base64 upload.
  - Measures and logs per-request latency (ms) and resolved model name.
  - Defaults to `gemini-2.5-flash-lite` with `max_tokens = 1024` (prevents thinking-token truncation) and surfaces `finish_reason` on empty responses.
  - Automatically maps legacy `deepseek-flash` setting to `deepseek/deepseek-v4-flash` on HKUST Azure.
- [`xgglass_app_logic/.../VoiceRecognizer.kt`](xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/VoiceRecognizer.kt) *(new)*
  - Wraps Android `SpeechRecognizer` on `Dispatchers.Main` for single-utterance listening in **`en-US`** or **`yue-Hant-HK`**.
  - Maps recognition error codes to clear messages and always cancels/destroys the recognizer cleanly.
- [`xgglass_app_logic/.../TestPhotoStore.kt`](xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/TestPhotoStore.kt) *(new)*
  - Stores an optional local JPEG (`files/test_photo.jpg`) for simulator testing of menus, signs, and labels without changing the SDK camera layer.
- [`xgglass_app_logic/.../BlindHelperEntry.kt`](xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/BlindHelperEntry.kt) *(rewritten from `ExampleAppEntry.kt`)*
  - **Settings (`▶ AI Settings`):** `API Base URL`, `Model`, `API Key`, `Language (en / yue)`. All values are persisted by the single `SettingsManager` (key `blind_helper_settings`), so the UI and the logic module read the same configuration.
  - **`Speak Welcome (Test TTS)`:** EN / Cantonese speech check.
  - **`Describe Scene`:** 1–2 concise spoken sentences describing objects, layout, and obstacles (with Demo Mode fallback when API key is blank).
  - **`Read Text` (`mode_ocr`, Hybrid):** tries fast on-device `client.ocrExtract()` first; falls back to Vision AI (`detail = "high"`) if no text is found or device returns unsupported.
  - **`Enlarge View (2.2x)` (`mode_enlarge`):** crops center `45% × 45%`, smoothly upscales to `640 px` wide, displays it via `client.displayImage()`, and speaks zoomed-in details without clearing the displayed image.
  - **`Ask Question (Voice)`:** listens via `VoiceRecognizer`, routes voice commands (*"read text"*, *"enlarge/zoom"*, *"start/stop obstacle"*, *"讀字"*, *"放大"*, *"開/停障礙物"*), or answers spoken questions about the camera image.
  - **`Start / Stop Obstacle Mode` (`mode_obstacles`):** streams frames continuously, uses `384 px` JPEGs + `max_tokens = 512`, runs TTS **non-blocking** so AI keeps checking the next frame, suppresses duplicate warnings for 5 s, stays quiet on `SAFE`, forbids guessing cars/bikes, explicitly watches for blocking people/objects, and logs effective `checks/s` + avg latency on stop.
  - **Gesture hooks:** `onTap(count)` (single tap → Describe Scene; double tap → Read Text) and `onLongPress()` (toggle Obstacle Mode).
- [`app/src/main/java/com/example/xgglassapp/MainActivity.kt`](app/src/main/java/com/example/xgglassapp/MainActivity.kt)
  - Initializes `MultilingualTts`, `VoiceRecognizer`, and `TestPhotoStore`.
  - Wires `GlassesEvent.Tap` and `GlassesEvent.LongPress` using `collect` (not `collectLatest`) so log events never cancel gesture handling.
  - Adds **`Pick Test Photo`** and **`Clear Test Photo`** buttons in `SIMULATOR` mode and displays saved test photo on connect.
  - Removed `OmiGlassesClient` and updated `LOG_TAG` to `BlindHelper`.
- [`app/src/main/AndroidManifest.xml`](app/src/main/AndroidManifest.xml) — renamed label to `Blind Helper`, pointed `com.xgglass.app_entry_class` to `BlindHelperEntry`, added `RECORD_AUDIO` and `<queries>` for `RecognitionService`.
- [`app/src/main/res/layout/activity_main.xml`](app/src/main/res/layout/activity_main.xml) — wrapped layout in a `ScrollView` so expanded AI Settings and buttons are never clipped.
- [`app/build.gradle.kts`](app/build.gradle.kts) — removed `xgglass-device-omi`, cleaned duplicate `buildConfigField` lines, and reset temporary `XG_SIM_VIDEO_PATH` to `""`.
- [`settings.gradle.kts`](settings.gradle.kts) — renamed root project to `blind-helper` and removed Omi substitution.
- [`.gitignore`](.gitignore) — ignores `*.keystore`, `*.jks`, `.env`, `.DS_Store`.

#### Settings cleanup — single `SettingsManager` + one merged language setting (2026-12-27)
Settings, tools and functions no longer touch settings independently. [`SettingsManager`](app/src/main/java/com/example/xgglassapp/SettingsManager.kt) is the single source of truth: it owns every setting under the canonical `AIApiSettings` keys (`ai_api_base_url`, `ai_api_model`, `ai_api_key`, `blind_helper_language`, `blind_helper_ocr_model`, `selected_device`, `ray_neo_ip`, `rokid_secret`), and `SettingsActivity` / `MainActivity` only read/write through it. The logic module consumes the same configuration through `UniversalAppContext.settings`.

- **`getAllSettings()` / `saveAllSettings()` key contract.** Both methods use the canonical `AIApiSettings` keys (`ai_api_base_url`, `ai_api_model`, `ai_api_key`) as the **map keys** of the returned `Map<String, String>`, so `AIApiSettings.baseUrl(model)(settings)` / `apiKey(settings)` resolve correctly when the host builds a `UniversalAppContext`. Defaults are stored separately from keys.
- **Model language + TTS response language merged** into the single `blind_helper_language` setting. The old `response_language` control was removed; `MultilingualTts`, `VoiceRecognizer`, `OnDeviceObstacleDetector` and the model prompt all read the one value, so the UI, tools and functions can never disagree about the language in use.
- **Label vs. raw-token spinners:** the UI shows friendly labels (`yue (Cantonese)`) but persists the exact token the logic reads (`yue`) via `languageRaw()` / `ocrModelRaw()`. Selecting on the display label alone stuck the language at `en`; fixed by selecting on the raw value.
- **Language plumbing in the tools:** `VoiceRecognizer.listenOnce(modelLanguage)` and `OnDeviceObstacleDetector.detect(jpegBytes, modelLanguage)` now take the model language (`String?`) instead of a `cantonese` boolean, deriving the `yue-Hant-HK`/`en-US` tag and the Cantonese-vs-English branch locally via [`LanguageHelper`](xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/LanguageHelper.kt).
- **`ApiHealthWorker`** reads `api_url` via `SettingsManager` (now `ai_api_base_url`).

#### Settings page — label→raw-token spinner fix (2026-12-27)
The model language was stuck at `en` even when the user chose `yue (Cantonese)`. Cause: `setupSpinner` matched the spinner's **display label** against the value stored in `SettingsManager`, but the language is stored as the raw token `yue` while the UI shows `yue (Cantonese)`. `indexOf("yue")` never matched, so the spinner always selected index 0 (`en (English)`) and re-saved `en` on every tap.

Fixed by making `setupSpinner` take a `(display label, raw value)` pair list and selecting on the **raw value**. `saveSettings` now persists the raw token via `languageRaw(...)` / `ocrModelRaw(...)`, and the OCR model (which has the same label/raw mismatch, e.g. `mlkit-zh (ML Kit offline zh)` vs `mlkit-zh`) is handled by the same mechanism. The TTS response-language dropdown was also removed — model language and TTS response language are now the single `blind_helper_language` setting, so a separate control is redundant.

#### Settings page — separate "Detection Model" control (2026-12-27)
The obstacle monitor was previously deriving its strategy from the OCR-model setting (`resolveDetectionModel` read `blind_helper_ocr_model`). OCR and object detection are now genuinely separate concerns (OCR still picks `OcrModel`; obstacle mode picks `DetectionModel`), so the settings page gained a second spinner, **Detection Model**, next to OCR Model, offering `AI Vision`, `Hybrid`, and `ML Kit (Obstacle / Object Detection)` (raw tokens `ai` / `hybrid` / `mlkit`).

- [`SettingsActivity.kt`](app/src/main/java/com/example/xgglassapp/SettingsActivity.kt) — new `spDetectionModel` view (init, load, save, `detectionModelRaw()` label→raw conversion).
- [`SettingsManager.kt`](app/src/main/java/com/example/xgglassapp/SettingsManager.kt) — new `blind_helper_detection_model` key with `getDetectionModel()` / `setDetectionModel()`, included in `getAllSettings()` / `saveAllSettings()`, default `hybrid`.
- [`BlindHelperEntry.kt`](xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/BlindHelperEntry.kt) — `resolveDetectionModel` now reads the dedicated `blind_helper_detection_model` key, falling back to the legacy `blind_helper_ocr_model` value so existing installs that stored `vision-ai` in the OCR key keep working.

The default stays `hybrid`, matching the previous effective behaviour (OCR default `hybrid` → obstacle monitor `HYBRID`).

#### Settings page — main-page status indicators (2026-12-27)
The main page is where the user actually reads the backend at a glance, so the **SYSTEM STATUS** section (below `tvStatus`) now carries three badges:

- **Object Detection** — `tvDetBackend` + `tvDetBackendHint` ("All object detection runs on-device."), resolved from `settingsManager.getDetectionModel()` (`ai` / `hybrid` / `mlkit`), with the same colour coding as the settings page.
- **OCR** — `tvOcrBackend` + `tvOcrBackendHint` ("Text recognition runs on-device."), resolved from `settingsManager.getOcrModel()` (`hybrid` / `mlkit-zh` / `mlkit-en` / `vision-ai`).
- **AI Model** — `tvAiModelBadge` + `tvAiModelHint` ("Gemini 2.5 Flash Lite connected."), resolved from the configured `ai_api_base_url` / `ai_api_model` plus a background HTTP probe (`probeAiOnline`), so the badge reports available / unavailable / offline.

- [`activity_main.xml`](app/src/main/res/layout/activity_main.xml) — new `SYSTEM STATUS` heading + the three rows (weight-1 label + badge, `padding="6dp"`, 12sp), each with its own hint line.
- [`MainActivity.kt`](app/src/main/java/com/example/xgglassapp/MainActivity.kt) — `renderStatusBadges()` paints all three from the shared [`Indicator.kt`](app/src/main/java/com/example/xgglassapp/Indicator.kt) helpers; the AI badge alone is painted inside `scope.launch { }` because `probeAiOnline` is suspend. `onCreate()` and `onResume()` both call it (the latter covers returning from SettingsActivity), and all three are re-rendered after a settings save.
- [`Indicator.kt`](app/src/main/java/com/example/xgglassapp/Indicator.kt) *(new)* — shared badge component: `BadgeSpec(label, hint, color, textColor)`, `detectionBackend(raw)`, `ocrBackend(raw)`, `aiAvailability(url, hasApiKey, online)`, and the `renderBadge` / `renderDetectionBackend` / `renderOcrBackend` / `renderAiAvailability` painters. The resolvers match the raw tokens `BlindHelperEntry` / `OnDeviceObstacleDetector` consume, so the badge can never disagree with the backend actually running.
- **Import gotcha:** the helpers are top-level functions, so they are imported as plain package members (`import com.example.xgglassapp.renderDetectionBackend`), not as `Indicator.renderX`.

The settings page keeps its own BACKEND badge as a read-only reflection of the same shared helper (see below).

#### Settings page — backend indicator as a read-only reflection (2026-12-27)
The main page is now the user-facing surface for the status badges, so the settings page no longer duplicates the logic — it renders the same shared `Indicator.renderDetectionBackend(tv, tvHint, raw)` helper onto its own `tvBackend` / `tvBackendHint` badge, with identical colour coding and sizing.

- [`SettingsActivity.kt`](app/src/main/java/com/example/xgglassapp/SettingsActivity.kt) — removed the inline `BackendIndicator` data class and the `when`-based `setupBackendIndicator()`; `loadSettings()` now calls the shared `renderDetectionBackend(tvBackend, tvBackendHint, settingsManager.getDetectionModel())` helper. The `android.graphics.Color` import is no longer needed.

---

#### `devices/device-simulator/`
- [`build.gradle.kts`](../../devices/device-simulator/build.gradle.kts) — added bundled on-device OCR dependency `com.google.mlkit:text-recognition-chinese:16.0.1`.
- [`SimulatorGlassesClient.kt`](../../devices/device-simulator/src/main/java/com/xgglass/device/sim/SimulatorGlassesClient.kt) — upgraded teammate's placeholder `ocrExtract()` (`String(data, UTF_8)`) to real on-device **Google ML Kit Chinese + Latin OCR**, returning `"zh"` when CJK characters are present and `"en"` otherwise, and releasing `ocrRecognizer` on `disconnect()`.
- [`docs/ocr.md`](../../devices/device-simulator/docs/ocr.md) — updated docs to reflect real ML Kit implementation.

### Hybrid On-Device Object Detection *(Implemented 2026-12-26 — ready for simulator/device benchmarking)*
Cloud-only VLM (~1 check/s) is borderline for slow walking and too slow for fast-moving cars/bikes.

| Approach | Speed | Cost | Pros | Cons |
|---|---|---|---|---|
| **Cloud VLM only** *(previous)* | ~0.8–1.2 FPS | Low (HKUST credit) | Understands stairs, curbs, wet floors, Cantonese naturally | Too slow for fast hazards; needs internet; occasional hallucinations |
| **On-device YOLO / ML Kit Object Detection** | **~15–30 FPS (<50 ms)** | **\$0 (free)** | Real-time warnings, offline, zero API cost | Fixed trained classes only (misses stairs/curbs/glass doors); +5–15 MB APK; higher battery use |
| **Hybrid** *(implemented via ML Kit)* | **15–30 FPS + ~3.5 s cloud context** | **\$0 safety + low API** | Instant local alerts + haptics for blocking people/objects + Cloud VLM for stairs/curbs/descriptions | Optional future upgrade to custom YOLOv8n/YOLO11n TFLite if finer classes are needed |

- **SDK layer** (`kotlin/core` + `kotlin/core-android`):
  - [`VisionModels.kt`](../../kotlin/core/src/commonMain/kotlin/com/xgglass/core/VisionModels.kt) — `DetectorBackend` (`MLKIT_DEFAULT` / `YOLO_TFLITE` / `VISION_AI`), `BoundingBoxNorm`, `DetectedItem`, `DetectionFrameResult`, `PointedObjectResult`, `DepthEstimate`, `HapticPattern`.
  - [`DetectionResult.kt`](../../kotlin/core/src/commonMain/kotlin/com/xgglass/core/DetectionResult.kt) — `DetectionModel` (`MLKIT` / `VISION_AI` / `HYBRID`), `DetectionOptions` (`model`, `aiBaseUrl`, `aiModel`, `aiApiKey`, `minAreaRatio`, `minHeightRatio`, `maxResults`, `languageHint`), and `DetectionResult` (`items` / `usedModel` / `latencyMs`).
  - [`GlassesClient.detectorExtraction(data, options)`](../../kotlin/core/src/commonMain/kotlin/com/xgglass/core/GlassesClient.kt) — new interface method with a **default implementation** returning `GlassesError.Unsupported`, so every device adapter stays source-compatible; the simulator and other on-device-capable clients override it.
  - [`AndroidObjectDetector.kt`](../../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidObjectDetector.kt) — ML Kit binding: `ObjectDetectorOptions.Builder().setDetectorMode(STREAM_MODE).enableMultipleObjects().enableClassification()`, `ObjectDetection.getClient(...)`, `suspendCancellableCoroutine<List<DetectedObject>>`, `InputImage.fromBitmap(bitmap, 0)` (second arg is `rotationDegrees`, 0 = no rotation), `bitmap.recycle()`.
  - [`AndroidDetectionEngine.kt`](../../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidDetectionEngine.kt) — dispatches on `DetectionModel`: `MLKIT` → `AndroidObjectDetector.detect(...)`, `VISION_AI` → `runVisionAi(...)`, `HYBRID` → offline ML Kit first, upgrade to Vision AI when no objects or a `suspiciousPriceRegex` match.
  - Device adapters ([`SimulatorGlassesClient.kt`](../../devices/device-simulator/src/main/java/com/xgglass/device/sim/SimulatorGlassesClient.kt), [`RokidGlassesClient.kt`](../../devices/device-rokid/src/main/java/com/xgglass/device/rokid/RokidGlassesClient.kt), [`RayNeoRuntimeGlassesClient.kt`](../../devices/device-rayneo-runtime/src/main/java/com/xgglass/device/rayneo/runtime/RayNeoRuntimeGlassesClient.kt), [`InmoRuntimeGlassesClient.kt`](../../devices/device-inmo-runtime/src/main/java/com/xgglass/device/inmo/runtime/InmoRuntimeGlassesClient.kt) — each overrides `detectorExtraction(data, options)` to call `AndroidDetectionEngine.detect(data, options)`.
- **App layer:**
  - [`xgglass_app_logic/.../OnDeviceObstacleDetector.kt`](xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/OnDeviceObstacleDetector.kt) *(rewritten)* — now delegates each frame to `ctx.client.detectorExtraction(jpegBytes, options)` and anchors the hazard logic (`Zone`, `HazardAlert`, `ObstacleResult`, `selectTopHazard`, `stabilizeHazard`, `formatWarning`) on the SDK `DetectionResult.items`, converting normalized 0–1 boxes to pixel space using the image `width`/`height`.
  - [`xgglass_app_logic/.../BlindHelperEntry.kt`](xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/BlindHelperEntry.kt) — obstacle-mode loop calls `OnDeviceObstacleDetector.detect(frameBytes, buildObstacleOptions(ctx.settings), ctx.client, ctx)`; `buildObstacleOptions` resolves `DetectionModel` from the OCR-model setting (`vision-ai`/`ai` → `VISION_AI`, `hybrid` → `HYBRID`, default `MLKIT`) and fills `aiBaseUrl`/`aiModel`/`aiApiKey` from `AIApiSettings`.
  - Verified compilation via `./gradlew :xgglass_app_logic:compileDebugKotlin :app:compileDebugKotlin`.

### SDK-Level OCR & Vision AI Integration (2026-12-26)
- [`xgglass_app_logic/.../OnDeviceObstacleDetector.kt`](xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/OnDeviceObstacleDetector.kt) *(new)*
  - Real-time on-device **Google ML Kit Object Detection** (`STREAM_MODE`, multiple objects + classification) running offline at \$0 API cost.
  - Estimates proximity from bounding-box area/height ratios and horizontal walking zone (`LEFT` / `CENTER` / `RIGHT`), generating concise EN/Cantonese alerts and triggering `vibrateUrgent()` haptic feedback.
- [`xgglass_app_logic/.../BlindHelperEntry.kt`](xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/BlindHelperEntry.kt)
  - **Hybrid Obstacle Mode (`startObstacleModeCommand`):** runs `OnDeviceObstacleDetector` on every incoming frame (~50 ms loop floor, works offline without an API key) alongside asynchronous Cloud VLM context checks every ~3.5 s (for stairs, curbs, wet floors, crosswalks), logging separate local (`checks`, `FPS`, `avg ms`, `urgent`) and cloud (`checks`, `avg ms`) summaries on stop.
  - **Smart OCR (`readTextCommand`):** keeps fast offline ML Kit OCR for short, clean text (`<= 150` chars); routes dense text (`> 150` chars) or suspicious price typos (`SUSPICIOUS_PRICE_REGEX`) to Vision AI (`detail = "high"`) for price verification and a 10–15 s spoken summary + Voice Q&A prompt, with a 160-char offline preview fallback when offline or if AI fails.
- [`xgglass_app_logic/build.gradle.kts`](xgglass_app_logic/build.gradle.kts), [`app/src/main/AndroidManifest.xml`](app/src/main/AndroidManifest.xml), & [`MainActivity.kt`](app/src/main/java/com/example/xgglassapp/MainActivity.kt) — added `com.google.mlkit:object-detection:17.0.2`, `VIBRATE` permission, and `OnDeviceObstacleDetector.init(applicationContext)`.
- Verified compilation via `./gradlew :xgglass_app_logic:compileDebugKotlin :app:compileDebugKotlin`.

### SDK-Level OCR & Vision AI Integration (2026-12-26)
- [`kotlin/core/.../OcrResult.kt`](../../kotlin/core/src/commonMain/kotlin/com/xgglass/core/OcrResult.kt) & [`GlassesClient.kt`](../../kotlin/core/src/commonMain/kotlin/com/xgglass/core/GlassesClient.kt)
  - Added `OcrModel` (`MLKIT_CHINESE`, `MLKIT_LATIN`, `VISION_AI`, `HYBRID`), `OcrOptions`, and `ocrExtract(data, options)` overload, plus optional `usedModel` and `latencyMs` on `OcrResult`.
- [`kotlin/core-android/.../VisionAiClient.kt`](../../kotlin/core-android/src/main/java/com/xgglass/core/android/VisionAiClient.kt) *(new)* & [`AndroidOcrEngine.kt`](../../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidOcrEngine.kt) *(new)*
  - Moved the OpenAI-compatible Vision AI HTTP client (`VisionAiClient`) into the SDK (`core-android`), handling JPEG compression, HKUST Azure `api-key` vs `Bearer` headers, and latency timing.
  - Implemented `AndroidOcrEngine` supporting offline ML Kit (`MLKIT_CHINESE` with mixed `zh+en` detection, `MLKIT_LATIN`), online Vision AI (`VISION_AI`), and `HYBRID` (offline ML Kit first with Vision AI upgrade/fallback).
- **Device adapters wired to `AndroidOcrEngine`:** [`SimulatorGlassesClient.kt`](../../devices/device-simulator/src/main/java/com/xgglass/device/sim/SimulatorGlassesClient.kt), [`RokidGlassesClient.kt`](../../devices/device-rokid/src/main/java/com/xgglass/device/rokid/RokidGlassesClient.kt), [`RayNeoRuntimeGlassesClient.kt`](../../devices/device-rayneo-runtime/src/main/java/com/xgglass/device/rayneo/runtime/RayNeoRuntimeGlassesClient.kt), and [`InmoRuntimeGlassesClient.kt`](../../devices/device-inmo-runtime/src/main/java/com/xgglass/device/inmo/runtime/InmoRuntimeGlassesClient.kt).
- **App updates ([`MainActivity.kt`](app/src/main/java/com/example/xgglassapp/MainActivity.kt), [`BlindHelperEntry.kt`](xgglass_app_logic/src/main/java/com/example/xgglassapp/logic/BlindHelperEntry.kt)):**
  - Added a `Spinner` dropdown for **OCR Model** (`Hybrid`, `ML Kit Offline zh+en`, `ML Kit Offline en`, `Vision AI Online`).
  - Displays OCR source badge (`[OCR: ML Kit Offline (zh+en) · ...]` or `[OCR: Vision AI (Online) · ...]`) in the **Glasses Display** box and logs.
  - Removed redundant app-level `AiClient.kt` in favor of SDK `VisionAiClient`.

### Phase A SDK Migration & Wiring (2026-12-27)
- **Core SDK APIs (`kotlin/core/`):**
  - Extended `AudioSource.Tts(text, languageTag = null)` for language-aware TTS without breaking existing callers.
  - Added `DeviceCapabilities.canTriggerHaptics`, `GlassesClient.stopAudio()`, and `GlassesClient.triggerHaptic(HapticPattern)`.
  - Fixed `IntentParser.parse()` (added `"停障礙"` / `"read this"` / `"讀出"`, narrowed `DESCRIBE_SCENE` so `"what is the price?"` routes to `ASK_QA`, fixed `ENLARGE` target extraction for both English and Cantonese).
  - Fixed `SpatialMath.toSpatialAlert()` sensitivity scaling direction (`factor = 1f / sensitivity.coerceIn(0.5f, 2.0f)`) and center-overlap urgency logic.
  - Added unit tests in `kotlin/core/src/commonTest/kotlin/com/xgglass/core/VisionAssistCoreTest.kt`.
- **Core-Android & Simulator Adapter:**
  - Aligned `kotlin/core-android/build.gradle.kts` ML Kit Object Detection dependency to `17.0.2`.
  - Hardened `AndroidMultilingualTts.kt` temp WAV cleanup (`finally`) and bare `"en"` → `"en-US"` locale mapping.
  - Wired `SimulatorGlassesClient.kt` to advertise `canTriggerHaptics = true`, honor `AudioSource.Tts.languageTag`, and implement `stopAudio()` + `triggerHaptic()`.
- **App migrated onto shared SDK (`samples/blind-helper/`):**
  - Switched `BlindHelperEntry.kt` and `MainActivity.kt` to SDK `AndroidSpeechRecognizer`, `AndroidMultilingualTts`, `AndroidObjectDetector`, `SpatialMath`, `IntentParser`, `AndroidImageProcessor`, and `AndroidHaptics`.
  - Added **`Stop Speaking`** command and **tap-to-interrupt TTS** inside `onTap()`.
  - Removed duplicate app-level `VoiceRecognizer.kt`, `MultilingualTts.kt`, and `OnDeviceObstacleDetector.kt` (and removed redundant `object-detection` dependency from `xgglass_app_logic/build.gradle.kts`).
- **Docs:** Updated `devices/device-simulator/docs/ocr.md` to reflect `AndroidOcrEngine` across Simulator, Rokid, RayNeo, and INMO.

### Completed Milestones Through `HEAD = 2e96dd7` (2026-12-27 to 2026-12-28)

All phases below are implemented, built under JDK 21, and smoke-tested on `emulator-5554` (`84` passing unit tests: `70` in `:core:testAndroidHostTest` + `14` in `:core-android:testDebugUnitTest`; zero crashes).

#### Phase A — Core SDK Migration & Wiring (`cf89533` / `cff0ffa` / `c92b1f0`–`f19ca27`)
- Migrated Blind Helper's vision-assist building blocks into `kotlin/core` and `kotlin/core-android`, deleting duplicate app-level `AiClient.kt`, `MultilingualTts.kt`, `VoiceRecognizer.kt`, and `OnDeviceObstacleDetector.kt` (`xgglass_app_logic/` now holds only `BlindHelperEntry.kt`, `LanguageHelper.kt`, and `TestPhotoStore.kt`).
- Added offline TFLite detectors and monocular depth to the SDK (`AndroidYoloDetector`, `AndroidLiteObjectDetector`, `AndroidDepthEstimator`, `DepthAnalyzer`, `YoloPostProcessor`, `SsdPostProcessor`), bundled uncompressed under `samples/blind-helper/app/src/main/assets/models/`:
  - `blind_nav_ov.tflite` (`10.52 MB`) + `blind_nav_labels.txt` (curated 70-class open-vocab `YOLOE-26n @ 320px`)
  - `efficientdet_lite2_int8.tflite` (`7.21 MB`, 4-output INT8 `448×448`, Balanced default)
  - `efficientdet_lite0_int8.tflite` (`4.35 MB`, 4-output INT8 `320×320`, Fast tier)
  - `yolov8n_float16.tflite` (`6.13 MB`, 80-class COCO fallback)
  - `midas_small_256_fp16.tflite` (`31.95 MB`, MiDaS-small `256×256` inverse depth)
- Upgraded `SimulatorGlassesClient` live streaming to CameraX `ImageAnalysis` (`640×480` RAM frames, `STRATEGY_KEEP_ONLY_LATEST`, front-camera mirroring, up to `30 FPS` `NATIVE` tier) with `ImageCapture` fallback.
- Replaced clock-face phrasing with **5 plain directions** (`LEFT`, `FRONT_LEFT`, `FRONT`, `FRONT_RIGHT`, `RIGHT`), fused MiDaS sector depth (60%) + pinhole height fallback (40%) into `SpatialMath.estimateDistanceMeters()`, enabled `Channel.CONFLATED` zero-polling wakeups, `1.15×` urgent TTS rate, distance-jitter deduplication, 3-tier priority speech with barge-in, and frame-synced green detection boxes (`<label> <conf>% · <dist>m`) in `MainActivity`.
- Fixed `SettingsActivity` `Custom` AI model input and `MainActivity.probeAiOnline()` (`/models` probe on `Dispatchers.IO` with `api-key`/`Bearer` auth).

#### Phase B — Targeting, Spatial Beacons, Sensitivity & Safety UX (`b7a524d` / `3a145e7`)
- **`AndroidSpatialAudioPlayer` + `SpatialAudioPcm`:** Constant-power stereo L/C/R `"bib-bib"` beacons active across all obstacle modes (`Fast`, `Balanced`, `High Accuracy`, `ML Kit`).
- **`AndroidObjectLocator` + `ObjectLocatorParser`:** Local-first 70-class EN/Cantonese target matching with Vision AI JSON bounding-box fallback for voice-targeted `enlarge_view`.
- **Obstacle sensitivity slider:** `0.5×–2.0×` `SeekBar` in Settings wired into both `SpatialMath` and `GlassesClient.estimateDepth(data, sensitivity)` across Simulator, Rokid, RayNeo, and INMO.
- **Capture quality & auto-retry:** `AndroidImageProcessor.assessCaptureQuality()` + `classifyCaptureQuality()` inside `runWithRetryPrompt(RetryPolicy(maxRetries = 1))` retries dark, overexposed, or blurry live captures once automatically.
- **Safety disclaimer:** High-contrast amber banner on both `MainActivity` and `SettingsActivity`.

#### Phase C (Early) — Hybrid Egocentric Finger-Pointing (`3138c7d`)
- Added `HandPointerMath` (`kotlin/core`), `AndroidHandPointerDetector` (`kotlin/core-android`), and bundled `hand_landmarker.task` (`7.46 MB`, MediaPipe 21-point hand landmarker).
- Wired hybrid pointing enlarge (`AndroidObjectLocator.locatePointedTarget()` with Vision AI pointing fallback) and EN/Cantonese pointing voice intents (`"what am I pointing at?"`, `"我指住咩"`).

#### Proposal Audit Gaps — Wake Word, Manual Retry & Low-Vision Filters (`6b8a8cc`)
- **Hands-free wake word:** `WakeWordMatcher` (`7` EN + `6` Cantonese/ZH default wake phrases), `AndroidWakeWordListener` (continuous recognition with `AndroidSpeechRecognizer` pause/resume inside `listenMutex`), `Toggle Wake Word` command, and `swWakeWord` Settings toggle.
- **Manual retry & spoken sensitivity:** `Retry / Retake` command (`retry_last` re-running `LastAction`), `AssistMode.RETRY`, and `AssistMode.SET_SENSITIVITY` (updates `runtimeSensitivityOverride`, persists via `onSettingUpdated`, confirms in EN/Cantonese).
- **Low-vision enlarge filters & progressive upscaling:** `LowVisionFilter` (`NORMAL`, `SHARPEN`, `HIGH_CONTRAST`, `INVERT`, `YELLOW_ON_BLACK`), `ImageFilterMath` (`applyUnsharpMask`, `applyYellowOnBlack`), 2-step progressive upscaling in `AndroidImageProcessor`, `spEnlargeFilter` in Settings, and a natural-color `SHARPEN` crop sent to the VLM when display uses `INVERT` / `YELLOW_ON_BLACK`.

#### Group A — Eyes-Free Usability (`477996e`)
- Centered stereo interaction **earcons** (`EarconType`: `CAPTURE`, `THINKING`, `LISTENING`, `READY`, `ERROR`) via `SpatialAudioPcm.generateEarcon()` and `AndroidSpatialAudioPlayer.playEarcon()`, gated by `swEarcons`.
- Configurable **TTS speech speed** (`0.8×–2.0×`, `sbSpeechRate`) and **response verbosity** (`BRIEF` / `NORMAL` / `DETAILED`, `spVerbosity`) injected into `describe_scene`, `enlarge_view`, and `ask_voice` prompts.
- Hardware **Volume / headset shortcuts** (`swVolumeShortcuts`): Volume Up / Headset Hook / Play-Pause interrupts speech or triggers voice ask; Volume Down interrupts or describes scene (long press toggles Obstacle Mode).
- Audio-first connection announcement (`announceConnected()`) and TalkBack accessibility pass (`accessibilityHeading`, `accessibilityLiveRegion="polite"`, descriptive `contentDescription`s).

#### Group B — High-Value Safety & Power Upgrades (`b1703a2`)
- **Approaching-speed TTC alerts:** `ApproachTracker` tracks per-object distance baselines across 30 FPS frames (`minDeltaTimeMs = 200L`, `maxSampleAgeMs = 1_600L`), triggering `1.25×` urgent TTS + urgent directional stereo beep + `URGENT_DOUBLE` haptic (`1.4 s` cooldown).
- **Drop-off / step-down heuristic:** `DepthAnalyzer` inspects lower-center floor bands (`x in 0.30..0.70`, `near = 0.78..0.94`, `ahead = 0.60..0.76`, `mid = 0.45..0.60`) to populate `hasDropOffAhead`/`dropOffConfidence` and emit urgent `"drop_off"` alerts when no close blocking wall is present.
- **Stillness power-saver:** `StillnessDetector` + `AndroidMotionMonitor` (low-pass gravity filter, `5 s` stillness threshold) doubles the depth interval and pauses `380 ms` per loop while stationary (with `3 s` post-alert guard), gated by `swPowerSaver`.
- **Auto-offline fallback:** `runOfflineSceneFallback()` (`YOLO_OPEN_VOCAB` top 3 objects + optional 80-char `MLKIT_CHINESE` OCR snippet), `MLKIT_CHINESE` retry for `VISION_AI`/`HYBRID` OCR, and automatic `VISION_AI` obstacle switch to local `BALANCED_LITE2` + Depth after 2 consecutive cloud errors, gated by `swOfflineFallback`.

#### Group C — Hong Kong & Daily-Life Modes (`2e96dd7`)
- **Find Object (Radar) (`find_object`):** Voice-prompted target if blank, streams `HIGH` (`640×480`) with `PhotoQuality.LOW` fallback and `Channel.CONFLATED` up to `25 s` using `YOLO_OPEN_VOCAB` + `ObjectFinderMath` (`TURN_LEFT` / `SLIGHT_LEFT` / `CENTERED` / `SLIGHT_RIGHT` / `TURN_RIGHT`, `beepIntervalMs`), stereo `"bib-bib"` beacons, `centeredHits >= 2` lock-on (`READY` earcon + `SHORT_TAP`), one-shot `AndroidObjectLocator.locate()` cloud fallback after `6 s` unseen, and `stopFindObject()` cleanup. Expanded EN/Cantonese aliases in `ObjectLocatorParser` (incl. `toilet`/`washroom`/`restroom`, `vending machine`, `水樽`, `門口`, `出口`, `扶手電梯`).
- **Traffic Light / Crosswalk (`check_crosswalk`):** High-detail Vision AI HK pedestrian signal check with mandatory safety reminder on every path + offline scene fallback.
- **Banknote / Price Tag (`check_currency`):** High-detail Vision AI for HKD banknotes, Octopus balance screens, and price tags (explicit never-guess instructions + offline `MLKIT_CHINESE` OCR fallback).
- **Expiry / Medicine Label (`check_expiry`):** High-detail Vision AI for `EXP`/`Best Before`/`Use By`/`此日期前最佳`/`此日期或之前食用` and dosage labels (explicit never-guess instructions + offline `MLKIT_CHINESE` OCR fallback).
- **Total commands:** **14 commands** (7 even rows).
- **Unit tests (JDK 21, `2e96dd7`):** **84 tests passed** (`70` `:core:testAndroidHostTest` + `14` `:core-android:testDebugUnitTest`, 0 failures/errors/skipped).

---

## 2.5 MZ02 FYP Proposal Tracker (4 Objectives / 12 Tasks)

| Task | Owner | Status | Notes |
|---|---|---|---|
| **1.1** Activation, input & pre-processing | CHAU Sai Fung | ✅ Done | CameraX `ImageAnalysis`, gestures, `AndroidSpeechRecognizer`, `AndroidWakeWordListener` + `WakeWordMatcher`, `AndroidHandPointerDetector` + `HandPointerMath`, `CaptureQuality` + `RetryPolicy`, and JPEG compression all done in SDK. |
| **1.2** AI models | FONG Ka Po | ✅ Done | `VisionAiClient`, `AndroidOcrEngine`, `AndroidDetectionEngine` (YOLOv8n, 70-class OV `YOLOE-26n`, EfficientDet-Lite0/Lite2, ML Kit, Hybrid), `AndroidDepthEstimator` (`DepthAnalyzer` incl. drop-off), `ApproachTracker`, `AndroidObjectLocator`, `ObjectFinderMath`, and `IntentParser` all done. |
| **1.3** Post-processing & outputs | CHEUNG Chin Ho | ✅ Done | `AndroidMultilingualTts`, `AndroidSpatialAudioPlayer` + `SpatialAudioPcm` (directional beacons + `EarconType` chimes), `AndroidImageProcessor` (5 `LowVisionFilter`s + progressive upscale), `SpatialMath`, `AndroidHaptics`, `stopAudio()`, and `triggerHaptic()` all done. |
| **2.1** Build app skeleton | CHEUNG Chin Ho | ✅ Done | `samples/blind-helper/` structure, single `SettingsManager` + `SettingsActivity` (AI/OCR/Detection/Perf/Sensitivity/Enlarge/Wake Word/Accessibility & Audio/Safety & Power), main-page `SYSTEM STATUS` badges, safety banners, test photo picker. |
| **2.2** Implement functions | CHAU Sai Fung | ✅ Done | All **14 commands** (incl. Find-Object Radar, HK Crosswalk, Banknote/Octopus, Expiry/Medicine, Retry/Retake, Toggle Wake Word), gestures, Volume shortcuts, tap-to-interrupt TTS, TalkBack pass, stillness power-saver, auto-offline fallback, and Demo Mode done. |
| **2.3** Debug | FONG Ka Po | 🟡 Partial | Emulator smoke test clean (`84` unit tests passing, zero crashes at `2e96dd7`); `xg-glass run --sim` `buildConfigField` duplication bug fixed in `tools/xg_glass_cli/scaffold.py` (`132` pytest passed, `2` skipped). Still need real-phone and physical glasses testing. |
| **3.1–3.3** AI eval, UX & edge cases | All | 🟡 Partial | Initial 6-model Vision AI benchmark (60 calls) complete in `benchmarks/results/benchmark_summary.md`. Need real-phone/emulator obstacle FPS benchmarks (`Fast`/`Balanced`/`High Accuracy`/`ML Kit`), custom HKUST campus `.mp4` & photo dataset, and volunteer UX evaluation. |
| **4.1–4.3** SDK docs | All | 🟡 Partial | `devices/device-simulator/docs/ocr.md`, `PROGRESS.md`, `TEAM_GUIDE.md`, and new [`docs/vision-assist-sdk-api.md`](../../docs/vision-assist-sdk-api.md) synced to `2e96dd7`. Final polish & review for final report still remaining. |

---

## 3. Measured Test Results & Key Findings (For Report & Poster)

### A. Model Thinking-Token Truncation
| Model | Latency | Result on `Describe Scene` (`max_tokens = 220`) |
|---|---|---|
| `gemini-2.5-flash` | `1931 ms` | Truncated after 6 chars (`你前面正對住`) — hidden thinking tokens exhausted `max_tokens`. Obstacle Mode (`80` tokens) returned empty choices. |
| `gemini-2.5-flash-lite` | **`1477 ms`** | Complete natural Cantonese description (`你前面有一張電視櫃，上面放咗一部電視機，電視機左邊有一個綠色嘅小方塊。`). |

**Fix applied:** Raised `max_tokens` to `1024` (Describe/Read/Enlarge/Voice Q&A) and `512` (Obstacle Mode), and switched default model to `gemini-2.5-flash-lite`.

### B. Obstacle Mode v1 vs v2 (Tested on YouTube Short `7VyDBm8hzaQ`)
| Version | Config | Avg AI Latency | Effective Rate | Accuracy Observation |
|---|---|---|---|---|
| **v1** | `640 px`, blocking TTS, `1.5 s` floor, example list incl. cars/bikes | `1146 ms` (`872–1519 ms`) | ~0.4–0.6 checks/s | False positives (`前面有車輛` / `前面有單車`) from prompt priming on yellow lines/cobblestones. |
| **v2 (Quick Win)** | `384 px`, **non-blocking TTS**, `800 ms` floor, strict anti-hallucination prompt | `1107 ms` (`940–1084 ms` steady state) | ~0.5–1.0 checks/s *(~1/s while speaking)* | **Zero false car/bike alerts!** Accurately detected the person sitting on the curb (`前面有個人坐住。`). |

*(Note: `Enlarge View (2.2x)` also worked in `1545 ms`: `畫面中央有幾個人著住長褸，行緊喺一條鋪滿石磚同埋有落葉嘅街度。`)*

### C. On-Device ML Kit OCR Accuracy Audit (Bilingual 2-Column Menu, 43 KB JPEG)
- **Latency:** `4228 ms` (first cold ML Kit model load on x86_64 emulator CPU; expected ~150–400 ms warmed up on a real phone).
- **Volume:** Extracted `1148 chars`, raw Cantonese TTS WAV was `6.5 MB` (~**2 min 16 sec** of continuous speech).
- **What worked well (~75–80% readable):**
  - Preserved 2-column reading order cleanly (left set, then right set).
  - Accurate on title (`熊本和牛夏至饗宴(一人前`, `Kumamoto Wagyu Summer Feast (One Person)`) and member prices (`HK$680 net`, `HK$800 net`).
- **Critical errors caught (small font + 43 KB low-res JPEG):**
  - **Price typos (high risk for blind users!):**
    - `HK$1,180` → `HK21,180`
    - `HK$780` → `HKS780`
    - `HK$1,380` → `NKS180`
    - `HK$980` → `HK2980`
    - `HK$118` → `HKS138`
  - **Small Chinese character errors:** `鐵板孔雀鮑魚` → `鹼板孔雀熱鱼`, `高菜山椒魚苗炒飯` → `高蘭山收魚炒飯`, `味噌汁` → `味喇汁`.
  - **UX problem:** Reading **1,148 characters verbatim (2m16s)** is far too slow and overwhelming for a blind user.

### D. 6-Model Vision AI Benchmark (2026-12-27, 60 Calls via HKUST GenAI)
- **Harness:** [`benchmarks/run_model_benchmark.py`](benchmarks/run_model_benchmark.py) (reusable stdlib + Pillow script, `2` runs × `5` image-tasks = `10` calls/model, `60/60` succeeded).
- **Full results:** [`benchmarks/results/benchmark_summary.md`](benchmarks/results/benchmark_summary.md) & [`benchmarks/results/benchmark_raw.csv`](benchmarks/results/benchmark_raw.csv).
- **Test inputs:** `20261227_200744.jpg` (desk/fine text scene, all 4 tasks, gitignored) and `menu_wagyu.jpg` (43 KB bilingual 2-column menu, `ocr_yue`, gitignored).

| Model | Avg Latency (ms) | Obstacle (`obstacle_yue`) | Menu OCR (`menu_wagyu.jpg`) | Cantonese Quality | Verdict |
|---|---:|---:|---|---|---|
| **`gemini-2.5-flash-lite`** | **1537 ms** | 1254 ms (`SAFE`) | **1785 ms** — accurate `$1,180`/`$780`/`$680`/`+$118`, 0 hallucinations (missed right col) | Very natural HK Cantonese | **Best overall default** |
| **`gemini-3.8-flash`** | 5792 ms | 4730 ms (`SAFE`) | **7088 ms** — **best accuracy:** both cols (`$780` left, `$980` right + abalone, `+$118`) + all 4 desk texts | Best HK Cantonese + UX prompt | **Best for High-Accuracy OCR**, too slow for live walking |
| **`gemini-2.5-flash`** | 3444 ms | 1557 ms (`SAFE`) | **4384 ms — truncated on both runs** (`finish_reason=length`, `1020/1024` thinking tokens) | Natural HK Cantonese | Needs `max_tokens >= 2048` due to thinking tokens |
| **`gpt-4.1-mini`** | 2297 ms | 1470 ms (`SAFE`) | **2696 ms** — `$1,180`/`$680` run 1; dish/price errors (`$890`) run 2 | Good Cantonese | Decent backup, weaker on dense menus |
| **`gpt-4o-mini`** | 2864 ms | 2534 ms (`SAFE`) | **2582 ms — fabricated dish prices** (`$78`, `$198`, `$580`) + **8,696–14,363** prompt tokens | Written Mandarin + bullets | **Not recommended** (cost + price hallucinations) |
| **`qwen-vl`** *(HKUST local)* | **516 ms** | **117 ms** (`SAFE`) | **1206 ms — fabricated dish prices** (`$680` salad, `$380` sushi, `$60/$80` steak) | Awkward phrasing (`玩偶`) | **Ultra-fast (~117 ms)** for cloud obstacle checks, **not for OCR** |
| *(Earlier run)* `deepseek/deepseek-v4-flash` | — | — | **HTTP 404** (no image input support on HKUST endpoint) | — | Text-only on HKUST GenAI |

**Key takeaways:**
1. **Default choice justified by data:** `gemini-2.5-flash-lite` gives the best balance of speed (`1.5 s`), natural HK Cantonese, and zero price hallucinations.
2. **Task-specific routing opportunity:** Pair `gemini-2.5-flash-lite` (scene/Q&A) with optional `gemini-3.8-flash` (dense 2-column OCR) and on-device ML Kit (+ fast `qwen-vl` ~117 ms or Flash-Lite) for obstacle mode.
3. **Safety & truncation findings:** `gpt-4o-mini` and `qwen-vl` fabricated menu prices on a real 43 KB photo (high risk for blind users), and `gemini-2.5-flash` truncated both menu runs even at `max_tokens = 1024` due to hidden thinking tokens.

---

## 4. What To Do Next (Remaining Checklist as of `2e96dd7`)

### Implemented Since 2026-12-26 (No Longer Pending)
- [x] Hybrid on-device object detection + monocular depth (`Fast` Lite0 INT8, `Balanced` Lite2 INT8, `High Accuracy` 70-class OV `YOLOE-26n`, `ML Kit`, `HYBRID`, async MiDaS-small Depth).
- [x] Smart OCR summarization & price verification (`AndroidOcrEngine.HYBRID`).
- [x] Voice-targeted & finger-pointing enlarge (`AndroidObjectLocator`, MediaPipe `AndroidHandPointerDetector`, 5 `LowVisionFilter`s + progressive upscaling).
- [x] Haptics, tap-to-interrupt TTS, stereo `"bib-bib"` beacons, earcons, TTS speed/verbosity, Volume/headset shortcuts, TalkBack pass, wake word, manual retry + spoken sensitivity.
- [x] Safety & power upgrades (`ApproachTracker` TTC alerts, `DepthAnalyzer` drop-off heuristic, `StillnessDetector` power-saver, auto-offline fallback, safety disclaimer banners).
- [x] Hong Kong & daily-life modes (`Find Object (Radar)`, `Traffic Light / Crosswalk`, `Banknote / Price Tag`, `Expiry / Medicine Label`) — **14 commands**, **84 passing unit tests**.
- [x] Initial 6-model Vision AI benchmark (60/60 calls in `benchmarks/results/benchmark_summary.md`).
- [x] SDK API reference doc ([`../../docs/vision-assist-sdk-api.md`](../../docs/vision-assist-sdk-api.md)) and cleaned `ocr.md`.

### Before 13 Jan 2027 (Progress Report & Mid-Term Poster)
- [ ] **Real-phone & emulator obstacle benchmarks:** Measure and log `Fast (Lite0 INT8 + Depth)`, `Balanced (Lite2 INT8 + Depth)`, `High Accuracy (70-Class Open-Vocab 320px + Depth)`, and `ML Kit` FPS/latency/accuracy using `yt_7VyDBm8hzaQ.mp4` and real phone `logcat` summaries.
- [ ] **Custom HKUST campus dataset:** Record 20–30 s `.mp4` clips & photos (stairs, escalators, curbs, blocked walkways, closed/glass doors, campus signs, menus, HKD banknotes, medicine labels) and run `benchmarks/run_model_benchmark.py`.
- [ ] **End-to-end real-phone testing of Group A/B/C:** Verify wake word, Volume/headset shortcuts, earcons, TTC alerts, drop-off warnings, stillness power-saver, Find-Object Radar, Crosswalk, Banknote/Octopus, and Expiry modes outdoors/indoors.
- [x] **Fix tooling nit:** Fixed `xg-glass run --sim --local_video` duplicating `buildConfigField` lines in `app/build.gradle.kts` (`tools/xg_glass_cli/scaffold.py`, regression tests in `tools/tests/test_scaffold.py`, `132 passed, 2 skipped`).
- [ ] **Mid-term Progress Report & Poster:** Pull benchmark tables/charts and architecture diagram into report & poster; submit by **13 Jan 2027, 23:59** (Canvas + FYPMS); print & pitch on **27 Jan 2027** (LTK).

### Phase C / Hardware & Evaluation (Feb 2027+)
- [ ] **Physical glasses deployment & debugging:** Test on assigned hardware (**Rokid / RayNeo / INMO**) — BLE/Wi-Fi pairing, real camera latency, `photo-fallback` vs streaming, speaker clarity, and temple gesture mapping.
- [ ] **Structured user evaluation:** Latency CDF, accuracy, and usability survey with blindfolded volunteers or NGO partners.
- [ ] **Final report, demo video & SDK docs review.**

---

## 5. Obstacle Accuracy Phase 0 + Phase 1 (2026-12-31)
- Added on-device frame-accurate `MediaCodec` evaluation harness (`ObstacleEvalRunner.kt`, `benchmarks/run_obstacle_eval.py`, `benchmarks/score_obstacle_eval.py`) and 200-frame draft ground-truth CSV (`benchmarks/labels/obstacle_labels.csv`, `labeler=agent-draft`).
- Implemented Phase 1 accuracy fixes: `CameraGeometry` + floor-plane `DepthCalibrator`, calibrated 32×32 `metricGrid` + wall detection rule in `DepthAnalyzer`, geometry-aware ground/depth/pinhole distance fusion in `SpatialMath`, `ObstacleTracker` (IoU matching, confidence voting, 2-frame distance-jump gate), `door`/`closed door` merge without ×1.25/×0.60 fridge bias in `YoloPostProcessor`, `AndroidCameraGeometry` + gravity pitch from `AndroidMotionMonitor`, and `user_height_cm` / `camera_position` Settings UI.
- Verified baseline → after (`emulator-5554`, 398 timestamps / 200 unique frames, `benchmarks/results/obstacle_accuracy_baseline_vs_after.md`):
  - **Floor calibration valid rate:** **93.8%–98.6%** across all 3 campus videos.
  - **Wall Recall:** `fast_depth` `36.4% → 54.5%` (+18.2 pp); `high_accuracy` `0.0% → 18.2%` (+18.2 pp).
  - **Path-blocked F1:** `fast_depth` `27.5% → 28.6%` (+1.0 pp); `high_accuracy` `33.1% → 34.5%` (+1.5 pp).
  - **Distance Jitter (med `|Δd|`):** `fast_depth` `0.173 m → 0.062 m` (-64%); `high_accuracy` `0.167 m → 0.128 m` (-23%).
  - **Live smoke test:** 70.7 s Obstacle Mode run on `emulator-5554` (`~3.8 FPS`, `avg 239 ms`), clean `Hybrid obstacle summary`, zero crashes/`SIGSEGV`.
- Next: spot-check draft labels, test on a real arm64 phone (with gravity pitch + tape-measured photos like `wall_2.0m.jpg`), and tighten un-prioritized pitch search in narrow corridors (`oL5bVJVoNMQ` hit the 30° rail).

### 2026-12-31 (2) — Glasses-Ready Motion Source & Metric Distance Consistency (`after2`)
- Added `MotionSensorLocation` (`NONE`, `HOST_DEVICE`) to `DeviceCapabilities`: live Simulator / RayNeo runtime / INMO runtime report `HOST_DEVICE`; video playback and phone-tethered Rokid report `NONE`.
- Gated gravity pitch and stillness power-saver on `HOST_DEVICE` (no more fake `0°` emulator/desk tilt or flip-flopping power-saver on video playback); falls back to `12° ± 12°` (phone chest) / `10° ± 12°` (glasses) priors with user-tunable `camera_position` (`auto`/`phone_chest`/`glasses`) and `camera_pitch_offset` (`-30°..30°`).
- Updated `SpatialMath.toSpatialAlert()` to derive `CLOSE`/`NEAR`/`FAR` from calibrated metres (suppressing distance when a huge box contradicts far metres) and updated `formatShortObstacleDistance()` to round honestly to `0.5 m` up to `3 m` (omitting `> 3.25 m`).
- Relaxed calibrated wall rule to `60%` within `±20%`, split `True Wall Recall` vs `Wall/Obstacle Recall` + `Side-Surface Hits` in `score_obstacle_eval.py`, and re-ran `--tag after2` (`high_accuracy`: Path F1 **`37.9%` (+4.9 pp)**, Prec **`33.3%` (+6.1 pp)**, FA clear **`29.3%` (−8.0 pp)**, True Wall `9.1%` + Side-Surf `4/11`; `fast_depth`: Jitter **`0.051 m` (−71%)**).

---

## 6. Obstacle Performance, Accuracy & Fork Detection Plan (2027-01-01)

### Goal
Make Obstacle Mode **faster and smoother on low-power phones/glasses**, **reduce false alerts while raising recall on the hazards that matter**, and add an honest **path-fork (分叉路) heads-up**.

### Current bottlenecks (verified in code)
- Local detector runs every frame; **MiDaS depth runs concurrently** every ~0.8–0.9 s; **cloud VLM** every ~1 s while walking; **preview** decodes JPEGs and draws overlays at up to ~15 FPS.
- Redundant per-frame work: JPEG decoded by detector + depth + preview; `stabilizeObstacleItems()` re-parses JPEG bounds each frame; depth result copies `FloatArray` every frame; detector/depth use 2–4 XNNPACK threads each.
- `high_accuracy` Path-blocked F1 is **37.9%**, True Wall recall **9.1%**; distance jitter improved to ~0.05 m but hazard classes (stairs/curbs/glass doors) and side-vs-path discrimination still need work.

### Phased plan

**P0 — Measure first**
- Add per-stage timing (decode / preprocess / inference / postprocess / tracker / depth / cloud / preview) to the obstacle summary log and `ObstacleEvalRunner`.

**P1 — Cut per-frame work (largest immediate win)**
- Lower the obstacle stream resolution (e.g. 384×288 / 320×240) and JPEG quality.
- Decode/resize once per frame and share with detector + depth + preview; cache width/height/rotation.
- Remove hot-loop allocations (depth `FloatArray` copy, output arrays, regex/formatting in the frame loop).
- Coalesce/throttle the preview overlay (~5–8 FPS, smaller decode) and keep it off the inference path.

**P2 — Adaptive scheduling & resource budget**
- Detector highest priority on newest frame; depth on keyframes (1.5–2.5 s) or only when needed; cloud only on empty/low-confidence frames every 3–5 s.
- Stop concurrent CPU oversubscription (thread budget, NNAPI/GPU delegate with CPU fallback); load only the models the selected mode needs.
- Honest tiers: `Fast` (Lite0/ML Kit + keyframe depth), `Balanced` (Lite2 + depth ~1.5–2 s + selective cloud), `High Accuracy` (OV70/heavier at lower cadence + cloud verification).

**P3 — Accuracy**
- Correct/expand the ground-truth set (campus corridors, doors/glass doors, stairs, curbs, street, dark/blur, forks).
- Replace centre-box logic with a projected **walking-corridor polygon**; estimate lateral offset in metres.
- Harden `DepthCalibrator` (reject stairs/curb rows, horizon/pitch sanity), improve stairs/drop-off and distance fusion.
- Fine-tune/quantize a lightweight blind-navigation detector (stairs/curbs/glass doors/drop-offs); cascade fast detector → selective heavy/cloud verifier.
- Tune notification hysteresis, severity tiers, per-class thresholds, false-alert budget.

**P4 — Fork / split-road (分叉路) detection**
- **Feasible, but not a current model class.** Use three complementary signals:
  1. **Cloud VLM** (semantic, latency ~0.5–5 s): extend the obstacle JSON to return `fork`/`branches`/`fork_conf`.
  2. **Offline depth/topology heuristic** (new `ForkDetector`): blocked centre + open left/right corridor in the metric grid, confirmed over ≥2 depth frames.
  3. **Future:** a small segmentation/path-topology model fine-tuned on campus fork clips (best real-time reliability, post-midterm).
- Notification UX: cautious wording ("前方似乎有分叉路…"), left/right stereo beacons, one-shot per approach (20 s cooldown), never override urgent obstacle/drop-off alerts; optional `Fork / junction alerts` toggle and a manual `check_fork` command.

### Implemented in this commit (2027-01-01)
- **`ForkDetector`** (`kotlin/core`): pure-Kotlin offline fork heuristic from the calibrated 32×32 metric grid, with `ForkDetectorTest`.
- **Cloud fork reporting**: obstacle VLM prompt now requests `fork`/`branches`/`fork_conf`; `ObstaclePolicy` parses them (`CloudObstacleParsed.isFork/forkBranches/forkConfidence`).
- **Fork notification** in Obstacle Mode: local depth heuristic (≥2 consecutive frames) + cloud fork (≥0.6 confidence) → cautious speech + left/right stereo beacons, throttled and gated behind urgent alerts.
- **Perf quick wins**: removed the per-frame `FloatArray` copy in `AndroidDepthEstimator`; increased depth keyframe cadence (`fast 1.8 s / balanced 1.5 s / high 1.2 s`); throttled preview decode (`540 px`, ~11 FPS).

### Still to do (next)
- [ ] Per-stage timing instrumentation + real arm64 phone benchmarks (`Fast`/`Balanced`/`High Accuracy`/`ML Kit`).
- [ ] Lower obstacle stream resolution + shared frame decode/metadata + remaining hot-loop allocation cleanup.
- [ ] Thread/delegate budget and adaptive depth/cloud scheduling.
- [ ] Corrected/expanded accuracy dataset + walking-corridor polygon + detector fine-tune.
- [ ] Validate `ForkDetector` thresholds on real forks (tune grid region/confidence, add cloud confirmation and settings toggle).

---

## 7. Daily-Tool Capture Fix, Voice Obstacle Hard Switch & Full-Screen Camera Page (2027-01-01)

- **Capture loop fixes (Daily Tools + all capture commands):**
  - Added `CaptureIssue.NO_CONTENT` with luma standard-deviation blank-frame detection in `AndroidImageProcessor.assessCaptureQuality()` / `classifyCaptureQuality()`. Empty, undecodable, or featureless placeholder frames are now treated as “no image captured”, never as “too blurry”.
  - Rewrote the retry loop in `BlindHelperEntry.captureOrTestPhoto()`: capture failures no longer consume the single quality retry, a previously captured valid image is preserved if the retry fails, and generic capture failures are spoken instead of being silent.
  - `captureGuidedDocumentPhoto()` now skips unusable stream frames before OCR/sharpness guidance, and `DocumentFramingMath`’s blur threshold (`5f`) matches the capture-quality acceptance threshold so it no longer coaches “hold steady” on frames the capture layer would accept.
- **Voice hard switch to obstacle mode (EN + Cantonese):**
  - Expanded `IntentParser` with explicit obstacle start/stop phrases (`switch to obstacle mode`, `turn on obstacle mode`, `walking mode`, `turn off obstacle mode`, `obstacle mode off`; `轉去障礙物模式`, `切換到障礙模式`, `開啟障礙物模式`, `進入避障模式`, `行路模式`, `停用障礙物模式`, `關閉避障模式`, etc.).
  - Voice `OBSTACLE_START` now calls `switchToObstacleMode()`: cancels active speech/audio, stops Find-Object, waits out any pending stop, then starts obstacle mode immediately.
- **New full-screen camera page (current page preserved):**
  - Added `CameraAssistActivity` + `activity_camera_assist.xml`: full-frame camera input (`fitCenter`, never cropped), semi-transparent AI response overlay at the top, and a large `🎤 Voice Command` / `🎤 語音指令` button at the bottom. Reached from the new **Full-Screen Camera & Voice / 全螢幕鏡頭與語音** button on `MainActivity`.
  - `CameraAssistActivity` owns its own simulator client/preview stream; `SimulatorGlassesClient` now lets explicit command streams preempt the idle preview stream, and `MainActivity` reconnects its client after returning from the new page.

### 2027-01-01 — Full-screen camera page polish
- **“OK Glass” auto-start:** `CameraAssistActivity` now runs the wake-word listener while open with `ok glass` / `okay glass` (plus the standard EN/YUE wake phrases). A wake match auto-starts the voice command flow, or directly executes any trailing command (`ok glass read text`); it pauses during TTS/commands and uses the same mic mutex as `AndroidSpeechRecognizer`.
- **Refined bottom UI:** replaced the wide text button with a centered circular microphone button (`ImageButton` + `bg_voice_circle` + large `ic_mic`), added an “OK Glass” hint, and added four quick-access buttons (Describe, Read, Zoom, Obstacle toggle) with vector icons.
- **Smoother preview UX:** preview stream raised to `HIGH` (15 fps), single-consumer conflated decode pipeline drops stale frames if the decoder is busy, and two stacked `ImageView`s cross-fade each new frame (130 ms) so camera motion looks fluid even if the background pipeline is occasionally slow.

### 2027-01-01 — Light / Dark / Follow-Phone Theme
- Added **Theme mode** setting in `SettingsActivity` (`Auto (follow phone)`, `Light`, `Dark`) persisted by `SettingsManager` as `blind_helper_theme_mode` (default `auto`).
- Added `ThemeManager` + `BlindHelperApp` Application class to apply `AppCompatDelegate` night mode (`MODE_NIGHT_FOLLOW_SYSTEM` / `MODE_NIGHT_NO` / `MODE_NIGHT_YES`) before activities start; saving Settings applies the new mode immediately.
- Added a full dark color palette in `values-night/colors.xml` and replaced hardcoded layout/drawable colors with theme-aware resources (`screen_background`, `text_primary`, `text_hint`, card/log strokes, banners, preview background, badges). Fixes invisible text when the phone is in dark mode (and when light mode is forced while the phone is dark), and keeps light mode working when the system is dark.

### 2027-01-01 — Camera page: stop button, camera quality & Find quick action
- **Stop / interrupt button:** the circular voice button now switches to a red stop button (`bg_stop_circle` + `ic_stop`) while the AI is processing or speaking (monitored via `entry.isSpeaking()` / `isListeningForVoice()`). Tapping it cancels the active action and interrupts TTS/audio; it returns to the microphone when idle.
- **Camera tuning for smoother, sharper preview:** preview stream now requests `1280×960` at `VideoFrameRateTier.NATIVE` (30 fps on camera/video) instead of `640×480 @ HIGH`; `SimulatorGlassesClient` now supports resolution-aware ImageAnalysis binding and raises stream JPEG quality from `60` to `86`. The UI pipeline uses a conflated 30 fps decoder, no opaque black layers, no still-frame flash while the preview stream is live, and a short 55 ms cross-fade (avoiding ghosting/double-exposure).
- **Find quick action:** added a fifth quick-access button `尋物` / `Find` with a search icon wired to `find_object`, alongside Describe / Read / Zoom / Obstacle.

### 2027-01-01 — Full view page as launcher + battery optimizations
- **Full-screen camera page is now the launcher (`MAIN/LAUNCHER`).** Top-right corner now has **Settings / 設定** (opens `SettingsActivity`) and **Debug / 調試** (opens the original `MainActivity` with auto-connect and its debug/simulator tools). `CameraAssistActivity` releases its camera client before opening the debug page and reconnects automatically on return; `MainActivity` pauses its wake-word listener while paused and reconnects when resumed.
- **Battery optimizations:** normal preview lowered from `1280×960 @ 30 fps` to `1024×768 @ 15 fps` (stream JPEG 84) with ~15 fps UI updates and 55 ms cross-fade; automatic **low-power preview** (`PowerManager` power-save mode, charging check, or ≤20% battery) switches to `640×480 @ 8 fps` with animation disabled and slower UI updates. Preview/wake-word/decoder are all stopped on `onPause`, battery changes are monitored via a sticky `ACTION_BATTERY_CHANGED` receiver, and battery-saver mode skips per-frame cross-fade animation.

### 2027-01-01 — Voice gender, unified UI/speech language, pointing & remaining diffs vs `40febdd`

**SDK (`kotlin/core`, `kotlin/core-android`)**
- **TTS voice preference:** [`Audio.kt`](../../kotlin/core/src/commonMain/kotlin/com/xgglass/core/Audio.kt) adds `AudioSource.Tts.voiceGender` (`"male"`/`"female"`). [`AndroidMultilingualTts.kt`](../../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidMultilingualTts.kt) infers voice gender from engine voice names (EN + Cantonese Google TTS codes such as `yud`/`yue`/`yuf` male, `jar`/`yuc` female, plus explicit `male`/`female` markers), picks the best installed local/female/male voice per locale, and caches gender alongside language. New `AndroidMultilingualTtsVoiceGenderTest` (3 tests). `SimulatorGlassesClient` forwards `voiceGender` to `AndroidMultilingualTts`.
- **Fork detection:** new [`ForkDetector.kt`](../../kotlin/core/src/commonMain/kotlin/com/xgglass/core/ForkDetector.kt) + `ForkDetectorTest` (5 tests: two-side fork, single open branch, open corridor, uncalibrated/no grid, wall/drop-off suppression); [`ObstaclePolicy.kt`](../../kotlin/core/src/commonMain/kotlin/com/xgglass/core/ObstaclePolicy.kt) parses `fork` / `branches` / `fork_conf` (`CloudObstacleParsed.isFork/forkBranches/forkConfidence`), including safe responses.
- **Capture quality:** [`ImageProcessingModels.kt`](../../kotlin/core/src/commonMain/kotlin/com/xgglass/core/ImageProcessingModels.kt) adds `CaptureIssue.NO_CONTENT` with optional `lumaStdDev`; `AndroidImageProcessor` computes luma standard deviation (blank/featureless frames → `NO_CONTENT`). [`DocumentFramingMath.kt`](../../kotlin/core/src/commonMain/kotlin/com/xgglass/core/DocumentFramingMath.kt) blur threshold aligned to `5f`.
- **Voice intents:** [`IntentModels.kt`](../../kotlin/core/src/commonMain/kotlin/com/xgglass/core/IntentModels.kt) adds broad EN/Cantonese obstacle start/stop phrases (`switch to obstacle mode`, `walking mode`, `turn off obstacle mode`, `轉去障礙物模式`, `切換到障礙模式`, `停用障礙模式`, etc.); quiet mode still takes precedence. Tests added in `VisionAssistCoreTest.kt`.
- **EXIF orientation:** [`VisionAiClient.kt`](../../kotlin/core-android/src/main/java/com/xgglass/core/android/VisionAiClient.kt) reads EXIF rotation and bakes upright orientation before resizing/upload/crop so Vision AI and crop coordinates match the display.
- **Pointing targeting:** [`AndroidObjectLocator.kt`](../../kotlin/core-android/src/main/java/com/xgglass/core/android/AndroidObjectLocator.kt) refines the finger-pointing prompt and only accepts non-null Vision AI parses (falls through to on-device fallback). `BlindHelperEntry.runEnlargeView` now uses cloud-first pointing with on-device fallback for both pointing voice commands and the Enlarge button tap, logging the located box or center-crop fallback.
- **Perf:** removed per-frame `FloatArray.copyOf()` in `AndroidDepthEstimator`; obstacle depth keyframe cadence changed to `fast 1.8 s / balanced 1.5 s / high_accuracy 1.2 s`.

**App & Simulator (`samples/blind-helper`, `devices/device-simulator`)**
- **Unified UI + speech language:** `SettingsActivity` language section now has one **Language (UI & Speech)** spinner (`en`/`zh`); `SettingsManager` keeps `blind_helper_ui_language` and `blind_helper_language` in sync (`zh` ↔ `yue`, `en` ↔ `en`) with a broad `isChineseLanguage()` normalizer, and `getLanguage()` derives speech language from UI language.
- **Speech voice setting:** new `Speech Voice` (`female`/`male`, key `blind_helper_voice_gender`, default `female`) in Settings and `BlindHelperEntry` user settings; passed through direct simulator TTS, WAV synthesis, and direct `speakDirectly()`.
- **Settings page refresh:** reorganized sections (Language & OCR, Appearance with **Theme mode**, Speech & Accessibility with voice gender, etc.), updated `activity_settings.xml`, `UiStrings.kt` (EN/中文), theme-aware colors; `values-night/themes.xml` removed (night palette in `values-night/colors.xml`), `values/themes.xml`/`colors.xml` and drawables (`bg_*`) use shared color resources.
- **Debug page refresh:** `MainActivity` is now the Debug page reached from the launcher; top **Settings / Debug** tab bar, new **Full-Screen Camera & Voice** button, removed duplicated inline quick model spinners/status-badge probing (now on main camera page/settings), pauses wake-word listener in `onPause`, reconnects its simulator client after returning from `CameraAssistActivity`, preview decode throttled to `540 px` every `90 ms`. `activity_main.xml` rewritten to match; `AndroidManifest.xml` makes `CameraAssistActivity` the `MAIN/LAUNCHER` activity (`BlindHelperApp` set as `android:name`).
- **Voice/capture plumbing in `BlindHelperEntry`:** `isListeningForVoice()` and `handleVoiceText()` (trailing command after “OK Glass”), capture retry rewrite with best-candidate selection and spoken generic failures, `captureOrTestPhoto` keeps a valid earlier photo if a retry fails, doc framing ignores `NO_CONTENT`/undecodable frames, `switchToObstacleMode()` hard switch, cloud+local fork alert wiring.
- **Simulator camera:** explicit command/video streams now preempt an active idle preview stream; `ensureCameraUseCase` accepts requested resolution with cached bound dimensions; stream JPEG quality raised to `84`; dimensions reset on `disconnect()`.
- **Build config:** `XG_SIM_VIDEO_PATH` reset to `""`.

**New files added in this round:** `ForkDetector.kt`, `ForkDetectorTest.kt`, `AndroidMultilingualTtsVoiceGenderTest.kt`, `BlindHelperApp.kt`, `ThemeManager.kt`, `CameraAssistActivity.kt`, `activity_camera_assist.xml`, `values-night/colors.xml`, `res/color/tab_item_text.xml`, and new drawables (`bg_bottom_tab_item/pill`, `bg_overlay_button/panel`, `bg_quick_action`, `bg_safety_notice`, `bg_status_box`, `bg_stop_circle`, `bg_tab_segment`, `bg_voice_circle`, `ic_describe/find/mic/read_text/settings/stop/warning/zoom`).

---

## 8. Camera UI Refresh, Settings/Debug Rework, Landscape & Hardware Zoom (2027-01-01)

### Full-screen camera page
- **Main page polish:** safety notice restored at the very top; removed the “Camera & Voice” title; gear icon at top-right opens Settings.
- **Camera layout:** preview fills the screen (`centerCrop`); quick actions, wake hint, and main mic button combined into one bottom floating island.
- **Obstacle feedback:** obstacle quick-action button changes to an active red/orange background while obstacle mode is running; detected obstacles are drawn on the live camera preview with green boxes, labels, confidence, and estimated distance.
- **Pinch-to-zoom:** implemented with hardware zoom (`GlassesClient.setCameraZoom(linearZoom)` → CameraX `CameraControl.setLinearZoom`) instead of digital `ImageView` scaling; zoom preference is preserved across camera rebinds.
- **Landscape mode:** added `layout-land` variants for camera, settings, and debug pages; camera keeps the same stacked island compacted for landscape; settings/debug use two-column layouts. Orientation uses `screenOrientation="user"` to respect the phone’s rotation setting.

### Settings page
- **Auto-save:** removed the bottom Save Settings button; every setting except AI API URL/key saves immediately on change. Removed the idle status line and the top Settings toolbar/back banner.
- **AI API:** added a dedicated **Save API** button with a rounded status box showing not-checked, missing, checking, online, or offline/HTTP error state.
- **Unified language:** merged UI language and speech/AI language into one **Language (UI & Speech)** setting (`en` ↔ `en`, `zh` ↔ `yue`), kept in sync by `SettingsManager`.
- **Speech voice gender:** added Female/Male voice selection (`blind_helper_voice_gender`), wired through `BlindHelperEntry` and SDK TTS; added Cantonese Google TTS voice-code mappings (`jar`/`yuc` female, `yud`/`yue`/`yuf` male) and unit tests.
- **Reorganized menu:** settings grouped into Material 3 card sections — Connection & Device, AI & Language, Speech & Accessibility, Vision & Obstacle Detection, Safety/Power/Camera, Appearance — with back arrow and bottom pill tabs.
- **Navigation cleanup:** Settings and Debug share a bottom pill tab switch (`Settings` / `Debug`) with page transition animation disabled; Debug page has a back arrow to the camera, its Settings button/system status card removed, and quick actions moved below the camera preview.

### Debug page
- **Compact command navigation:** quick-access commands replaced vertical collapsible groups with a horizontally scrollable category chip row (Quick, Navigation & Safety, Daily Tools, Voice & Session, More Commands) and one selected command page.

### Material 3 & shared UI
- Switched theme to `Theme.Material3.DayNight.NoActionBar`, refreshed light/dark tonal palettes, pill-shaped tonal buttons, rounded cards/notices/status boxes, pill tab controls, and updated vector icons.
- Fixed `Widget.XgGlassApp.PillTab` style inheritance and removed unsupported XML `android:selected` attributes (selected state is set programmatically).

### Additional SDK / workspace updates included in this push
- Added `PassiveVoiceGate` + `WakeWordListeningMode.IDLE_PASSIVE` in `kotlin/core` and updated `AndroidWakeWordListener` to use a lightweight local audio-energy gate before starting the speech recognizer; `CameraAssistActivity` and `BlindHelperEntry` use `IDLE_PASSIVE`; `docs/vision-assist-sdk-api.md` updated.
- Added `GlassesClient.setCameraZoom(linearZoom)` API and simulator hardware zoom implementation.

# Blind Helper — Development Progress & Next Steps

> **Last updated:** 2026-12-27  
> **Project:** HKUST ECE Final Year Project (FYP) — *AI Vision Glasses for Visually Impaired Users*  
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

---

## 2.5 MZ02 FYP Proposal Tracker (4 Objectives / 12 Tasks)

| Task | Owner | Status | Notes |
|---|---|---|---|
| **1.1** Activation, input & pre-processing | CHAU Sai Fung | 🟡 Partial | Camera/stream/gestures, `AndroidSpeechRecognizer`, and JPEG compression done in SDK. Hand-pointer, wake-word, and `RetryPolicy` UX loop still TODO (Phase C). |
| **1.2** AI models | FONG Ka Po | 🟡 Partial | `VisionAiClient`, `AndroidOcrEngine`, `AndroidObjectDetector`, and `IntentParser` done in SDK. Object-targeted 2D bbox lookup (Phase B) and 2D-to-3D depth (Phase C) still TODO. |
| **1.3** Post-processing & outputs | CHEUNG Chin Ho | 🟡 Partial | `AndroidMultilingualTts`, `AndroidImageProcessor`, `SpatialMath`, `AndroidHaptics`, `stopAudio()`, and `triggerHaptic()` done. Stereo spatial audio panning (Phase B) still TODO. |
| **2.1** Build app skeleton | CHEUNG Chin Ho | ✅ Done | `samples/blind-helper/` structure, `SettingsManager` + `SettingsActivity`, OCR dropdown, test photo picker. |
| **2.2** Implement functions | CHAU Sai Fung | 🟡 Partial | All 5 core modes + gestures + tap-to-interrupt TTS + Demo Mode done. Target-object enlarge, configurable obstacle sensitivity/range, retry prompt, and safety disclaimer still TODO. |
| **2.3** Debug | FONG Ka Po | 🟡 Partial | Core bugs fixed; need end-to-end emulator smoke test after Phase A, fix `xg-glass run --sim` duplicating `buildConfigField`, and test on physical glasses. |
| **3.1–3.3** AI eval, UX & edge cases | All | 🟡 Partial | Initial 6-model Vision AI benchmark table (60 calls) complete in `benchmarks/results/benchmark_summary.md`. Need Part A2 Hybrid Obstacle benchmarks, custom HKUST `.mp4` dataset, volunteer UX eval, and edge-case testing. |
| **4.1–4.3** SDK docs | All | 🟡 Partial | `ocr.md` updated for `AndroidOcrEngine`; still need API reference docs for `VisionAiClient`, `AndroidObjectDetector`, `SpatialMath`, `IntentParser`, and final review. |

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

## 4. What To Do Next (Prioritized Roadmap)

### Priority 1 — Hybrid On-Device Object Detection *(Implemented 2026-12-26 — ready for simulator/device benchmarking)*
Cloud-only VLM (~1 check/s) is borderline for slow walking and too slow for fast-moving cars/bikes.

| Approach | Speed | Cost | Pros | Cons |
|---|---|---|---|---|
| **Cloud VLM only** *(previous)* | ~0.8–1.2 FPS | Low (HKUST credit) | Understands stairs, curbs, wet floors, Cantonese naturally | Too slow for fast hazards; needs internet; occasional hallucinations |
| **On-device YOLO / ML Kit Object Detection** | **~15–30 FPS (<50 ms)** | **\$0 (free)** | Real-time warnings, offline, zero API cost | Fixed trained classes only (misses stairs/curbs/glass doors); +5–15 MB APK; higher battery use |
| **Hybrid** *(implemented via ML Kit)* | **15–30 FPS + ~3.5 s cloud context** | **\$0 safety + low API** | Instant local alerts + haptics for blocking people/objects + Cloud VLM for stairs/curbs/descriptions | Optional future upgrade to custom YOLOv8n/YOLO11n TFLite if finer classes are needed |

### Priority 2 — Smart OCR Summarization & Price Verification *(Implemented 2026-12-26 — ready for testing)*
- Implemented in `readTextCommand()` (`BlindHelperEntry.kt`):
  - Keeps fast offline **ML Kit OCR** for short signs/labels (`<= 150 chars`).
  - Routes long/dense text (`> 150 chars`) or suspicious price typos to **Vision AI** (`detail = "high"`) to verify prices and speak a **10–15 s summary** + prompt for **`Ask Question (Voice)`**, with a 160-char offline preview fallback.

### Priority 3 — Model Benchmark Table *(Initial 6-model benchmark completed 2026-12-27 — expand with campus obstacle/sign photos)*
Run the exact same test images and walking clips across:
- `gemini-2.5-flash-lite`
- `gemini-2.5-flash`
- `deepseek/deepseek-v4-flash`
- `gpt-4o-mini`
- `qwen-vl`

Record: **avg latency (ms)**, **false-positive rate**, **price/OCR accuracy**, and **Cantonese naturalness**.

### Priority 4 — Custom HKUST Test Dataset
Record 20–30 s phone videos (`.mp4`) around campus/HK streets covering:
- Stairs / escalators / curbs
- People & bags blocking walkways
- Crosswalks & vehicles
- Bilingual signs, lift panels, menus, and HKD banknotes

Run via: `xg-glass run --sim --local_video C:\path\to\clip.mp4`

### Priority 5 — Hardware Port & User Evaluation (Feb 2027+)
- Deploy `samples/blind-helper` to assigned physical glasses (**Rokid / RayNeo / INMO**).
- Verify BLE/Wi-Fi pairing, real camera latency, speaker clarity, and temple gesture mapping.
- Conduct structured evaluation (latency CDF, accuracy, usability survey with blindfolded volunteers or NGO partners) and include a clear **safety disclaimer** (assistive aid, not a replacement for a cane or guide dog).

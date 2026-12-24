# OCR Function - Simulator Adapter

## Overview

The [`SimulatorGlassesClient`](../../src/main/java/com/xgglass/device/sim/SimulatorGlassesClient.kt) implements an `ocrExtract` function that performs Optical Character Recognition on captured images. **This feature is only available in the simulator adapter** - hardware-based glasses do not implement this feature yet and return `GlassesError.Unsupported`.

---

## Current Implementation (Simulator)

### Behavior

The current simulator implementation uses **on-device Google ML Kit OCR (Chinese + Latin)** (`com.google.mlkit:text-recognition-chinese:16.0.1`):

- Decodes the JPEG/PNG `ByteArray` into an Android `Bitmap`
- Runs ML Kit `TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())` on-device (offline, no API key required)
- Returns extracted text and simple language detection (`"zh"` when CJK characters are present, otherwise `"en"`)
- Maps failures to `GlassesError.Transport` errors

```kotlin
override suspend fun ocrExtract(data: ByteArray): Result<OcrResult>
```

### Example Usage

```kotlin
// Capture a photo and perform OCR
val photo = client.capturePhoto(captureOptions)
        .orThrow() // or handle result manually

// Perform OCR on the captured image bytes
val ocrResult = client.ocrExtract(photo.data)
        .onSuccess { result ->
            println("Detected text: ${result.text}")
            println("Language: ${result.language}")
        }
        .onFailure { error ->
            println("OCR failed: ${error.message}")
        }
```

### `OcrResult` Data Class

The [`OcrResult`](https://github.com/hkust-spark/xg-glass-sdk/blob/main/kotlin/core/src/commonMain/kotlin/com/xgglass/core/OcrResult.kt) data class contains:

| Field | Type | Description |
|-------|------|-------------|
| `text` | String | The extracted text from the image (UTF-8 decoded bytes) |
| `language` | String | Detected language code (currently fixed to `"en"` for simulator) |

---

## Future Implementation: ML Kit Integration

### Goal

Replace the current dummy UTF-8 decoding with actual machine learning-based OCR using **Google ML Kit**. This will provide realistic text detection and language recognition for simulator testing.

### Proposed Architecture

```
Simulator OCR Pipeline:
┌─────────────────┐       ┌──────────────────┐       ┌─────────────────┐
│   Image Bytes   │─────▶ │   Decode PNG/JPG │─────▶ │ Convert RGB to  │
│         (input) │       │   Bitmap/Canvas  │       │   NV21/YUV      │
└─────────────────┘       └──────────────────┘       └─────────────────┘
                                                                      │
                                                                      ▼
┌─────────────────┐       ┌──────────────────┐       ┌─────────────────┐
│  Android ML Kit │◀─────│   OCR Inference   │◀─────│   Text Detection │
│    on Simulated │─────▶│  (Mocked Behavior) │─────▶│  & Language ID  │
│       Runtime    │       └──────────────────┘       └─────────────────┘
└─────────────────┘
```

### Implementation Steps

#### Phase 1: Infrastructure Setup

- [ ] Install Android ML Kit OCR and Text Recognition dependencies in `build.gradle.kts`:
  ```kotlin
  implementation("com.google.android.gms:play-services-mlkit-text-recognition:17.0.0")
  implementation("com.google.android.gms:play-services-mlkit-base:18.1.0")
  ```

- [ ] Create a separate helper function for ML Kit initialization (simulated)

#### Phase 2: Simulated OCR Logic

- [ ] Detect image format from bytes (PNG/JPG/WEBP)
- [ ] Mock ML Kit inference with realistic delays (~200-500ms simulated latency)
- [ ] Generate synthetic text results based on placeholder patterns or partial real OCR
- [ ] Support multiple language detection simulation

#### Phase 3: Real Implementation Path

When moving to hardware (e.g., future Meta validation):

- [ ] Replace mocked ML Kit with actual Google ML Kit inference
- [ ] Integrate into the GlassesClient abstraction layer
- [ ] Test on real devices with different camera input pipelines

---

## Limitations & Considerations

### Current Simulator Limitations

1. **Not Real OCR**: The current implementation decodes bytes as UTF-8 strings. It does NOT perform actual optical character recognition.
2. **No Image Parsing**: Does not parse PNG/JPEG images to extract actual visual content.
3. **Fixed Language**: Always returns `"en"` (English).
4. **Not Suitable for Production Testing**: This is developer-focused dummy functionality only.

### Why ML Kit?

- Officially recommended solution from Google for Android devices
- Supports multiple languages (>90 supported)
- Runs efficiently on mobile devices (including emulators)
- Well-maintained and actively developed

---

## Related APIs

- [`GlassesClient.ocrExtract()`](../../../kotlin/core/src/commonMain/kotlin/com/xgglass/core/GlassesClient.kt#L26-L40) - Base interface for OCR functionality
- [`OcrResult`](../../../kotlin/core/src/commonMain/kotlin/com/xgglass/core/OcrResult.kt) - Result data class

---

## Migration Notes

When migrating to ML Kit:

- **Backward Compatible**: The function signature remains unchanged
- **Migration Timeline**: Planned for next major release after initial testing
- **Error Handling**: Will expand from `Transport` errors to include unsupported formats and device capability issues

---

**Status**: Experimental (Simulator Only)  
**Author**: xg.glass development team  
**Last Updated**: 2026-10-26

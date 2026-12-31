# Blind Helper — System Proposal (Design Summary)

> **Status:** Design reference.  
> **Original location:** `doc/proposal-system.md` (moved here during the docs consolidation).  
> **Current implementation:** See [`blind-helper-progress.md`](blind-helper-progress.md) and
> [`../samples/blind-helper/TEAM_GUIDE.md`](../samples/blind-helper/TEAM_GUIDE.md).

## Purpose

Blind Helper is an assistive smart-glasses system for visually impaired users. It captures the
wearer's view, analyzes it with on-device models and/or a vision AI model, and returns concise
spoken, visual, or haptic feedback in English or Hong Kong Cantonese.

## Processing Pipeline

```text
Camera capture
  -> on-device / cloud vision analysis
  -> optional post-processing (crop, upscale, OCR, distance fusion)
  -> text-to-speech + optional display / haptics / stereo beacons
```

If capture or AI confidence is insufficient, the system prompts the user to retake the image and
retries instead of guessing.

## Core Capabilities

| Capability | Original mode | What it does | Implemented as |
|---|---|---|---|
| **Image enlargement** | `mode_enlarge` | Crops and upscales a pointed-to or voice-targeted region for low-vision viewing, with filters and optional spoken description. | `enlarge_view` |
| **Optical character recognition** | `mode_ocr` | Reads signs, menus, labels, and documents, with language-aware speech output. | `read_text` (hybrid ML Kit + Vision AI) |
| **Obstacle detection** | `mode_obstacles` | Continuously watches for blocking objects, hazards, drop-offs, approaching objects, and forks, and warns through speech + audio/haptics. | `obstacle_start` / `obstacle_stop` |

The implemented app expands these modes into 14 commands (scene description, voice Q&A, find-object
radar, HK crosswalk/currency/expiry checks, item/color identification, retry, wake word, and
playback controls). See [`blind-helper-progress.md`](blind-helper-progress.md) for the full list
and current status.

## Example Scenarios

| User request | Activation | Expected response |
|---|---|---|
| "Make that street sign clearer" | Voice + pointing | Cropped, upscaled view on screen + spoken description; retry if the target is not found. |
| "Read this menu" | Voice / button | Spoken and displayed text with a clear failure/retry message when unreadable. |
| "Warn me near stairs" | Voice / button | Continuous obstacle monitoring with spoken direction/distance warnings and haptics when close. |

## Functional Requirements

- **Camera:** real-time frames or photo capture with auto-exposure.
- **Vision models:** on-device object detection, monocular depth, OCR, and optional cloud vision
  AI for open-ended scene understanding and verification.
- **Outputs:** TTS, display/image display where supported, stereo audio cues, haptics, and
  headset/volume controls.
- **Error handling:** graceful offline fallback, capture retry, and explicit "unreadable / do not
  guess" behavior for safety-sensitive readings.
- **Accessibility:** bilingual EN / Hong Kong Cantonese operation and TalkBack-friendly UI.

> **Remark:** This summary keeps the original proposal's scope and pipeline but removes duplicated
> file-level implementation notes. Detailed engineering status, benchmarks, and open tasks live in
> [`blind-helper-progress.md`](blind-helper-progress.md).

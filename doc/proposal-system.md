# System Proposal: AI Vision Glasses for Visually Impaired Users

## Purpose
An assistive system that helps visually impaired users interact with their visual environment through three core capabilities: **image enlargement**, **optical character recognition (OCR)**, and **obstacle detection**. The system processes real-time camera inputs, uses AI vision models, and delivers multimodal feedback (visual, audio, tactile).

## Architecture Overview

### User Activation
- Voice commands or physical action button triggers the app
- User specifies desired mode(s) and arguments via natural language or touch interface

### Processing Pipeline
```
📷 Camera Capture → 🧠 AI Vision Model → 🔧 Optional Post-processing → 🗣️ Text-to-Speech → 
   ↩️ Multimodal Output (Display, Audio, Haptics)
```

**Error Handling:** If the AI model fails or produces invalid results, system prompts user to retake input and retry.

---

## Core Features

### 1. Image Enlargement (`mode_enlarge`)
- **Purpose**: Provide clearer views of distant objects
- **Workflow**: 
  1. User points at/describes target object
  2. System captures image, identifies object coordinates
  3. AI processes image (cropping, edge detection)
  4. Image is upsampled via interpolation
  5. Result displayed on screen device

### 2. Optical Character Recognition (`mode_ocr`)
- **Purpose**: Read text from signs, documents, packaging, etc.
- **Workflow**:
  1. User requests OCR (by voice or button press)
  2. System captures image and detects text regions via ML Kit/OCR model
  3. Extracted text converted to speech/text display
  4. Language context preserved for natural pronunciation

### 3. Obstacle Detection (`mode_obstacles`)
- **Purpose**: Warn of objects in path or elevated surfaces
- **Workflow**:
  1. Continuous image analysis with object detection models
  2. Classifies objects (pedestrians, furniture, stairs) and estimates distances
  3. Issues audio/haptic alerts when obstacles enter safety thresholds
- **Arguments**: User can specify alert sensitivity or distance ranges

---

## Example Scenarios

| Scenario | Activation | Mode | Arguments | Output | Error Handling |
|----------|-----------|------|-----------|--------|----------------|
| "Make that street sign clearer" | Voice | `mode_enlarge` | Pointed object direction | Cropped, upscaled image on screen + description | Retry capture if object not detected |
| "Read this menu" | Button/voice | `mode_ocr` | None or context | Spoken/screend text with section headers | Notify failure and suggest retaking angle |
| "Warning me near stairs ahead" | Voice | `mode_obstacles` | Range, sensitivity | Haptic buzz when within distance threshold | Continuous monitoring if active |

---

## Technical Requirements
- **Camera**: Real-time video stream with auto-exposure
- **AI Models**: OCR engine (e.g., ML Kit), object detection model
- **Output Devices**: Screen display, TTS for audio, haptic feedback module
- **Error Policy**: Graceful fallback to retry mode if confidence < threshold

---

_This document is intended for LLM knowledge retrieval and system documentation._

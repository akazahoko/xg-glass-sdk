package com.xgglass.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * A minimal, unified API for AI glasses.
 *
 * Design goals:
 * - Keep app developers on a stable API surface
 * - Hide transport differences (Frame BLE messages vs Rokid Wi‑Fi P2P sync)
 * - Provide observability via state + events
 */
interface GlassesClient {
    val model: GlassesModel
    val capabilities: DeviceCapabilities

    /** Connection lifecycle state. */
    val state: StateFlow<ConnectionState>

    /** Non-fatal events (logs, warnings, tap events, etc.). */
    val events: Flow<GlassesEvent>

    /** Establish connection to the glasses (and any required side-channels like Wi‑Fi P2P). */
    suspend fun connect(): Result<Unit>

    /** Tear down connection and release resources. Safe to call multiple times. */
    suspend fun disconnect()

    /** Capture a photo and return JPEG bytes (plus metadata when available). */
    suspend fun capturePhoto(options: CaptureOptions = CaptureOptions()): Result<CapturedImage>

    /** Display text on the glasses. */
    suspend fun display(text: String, options: DisplayOptions = DisplayOptions()): Result<Unit>

    /**
     * Display an encoded PNG/JPEG image on the glasses.
     *
     * The default implementation keeps third-party clients source-compatible:
     * devices that do not implement image display report [GlassesError.Unsupported].
     */
    suspend fun displayImage(
        image: DisplayImage,
        options: DisplayImageOptions = DisplayImageOptions(),
    ): Result<Unit> = Result.failure(
        GlassesError.Unsupported("${model.name} does not support displayImage; check DeviceCapabilities.canDisplayImages")
    )

    /**
     * Play audio on the glasses.
     *
     * - [AudioSource.Tts]: text → on-device TTS. Requires [DeviceCapabilities.canPlayTts].
     * - [AudioSource.RawBytes]: encoded/PCM bytes → direct playback. Requires [DeviceCapabilities.canPlayAudioBytes].
     *
     * Returns [GlassesError.Unsupported] when the device does not support the requested source type.
     */
    suspend fun playAudio(
        source: AudioSource,
        options: PlayAudioOptions = PlayAudioOptions(),
    ): Result<Unit>

    /**
     * Stop any currently playing TTS or raw audio immediately (for example, tap-to-interrupt).
     *
     * The default implementation is a no-op for adapters that do not expose audio cancellation.
     */
    suspend fun stopAudio(): Result<Unit> = Result.success(Unit)

    /**
     * Adjust the camera hardware zoom level.
     *
     * @param linearZoom 0.0 = minimum hardware zoom (usually 1x), 1.0 = maximum hardware zoom.
     * Implementations should use the device camera's hardware zoom control rather than cropping
     * or digitally scaling frames. Returns [GlassesError.Unsupported] when hardware zoom is unavailable.
     */
    suspend fun setCameraZoom(linearZoom: Float): Result<Unit> = Result.failure(
        GlassesError.Unsupported(
            "${model.name} does not support hardware camera zoom"
        )
    )

    /**
     * Trigger haptic feedback on the glasses or companion device.
     *
     * Returns [GlassesError.Unsupported] when the device does not advertise
     * [DeviceCapabilities.canTriggerHaptics].
     */
    suspend fun triggerHaptic(
        pattern: HapticPattern = HapticPattern.WARNING,
    ): Result<Unit> = Result.failure(
        GlassesError.Unsupported(
            "${model.name} does not support haptics; check DeviceCapabilities.canTriggerHaptics"
        )
    )

    /**
     * Start microphone capture and return a session that streams audio chunks.
     *
     * Notes:
     * - This is an "audio stream" primitive. Apps can choose to save to WAV/AAC or stream to ASR.
     * - Implementations may require permissions (e.g. RECORD_AUDIO); the host app is responsible.
     */
    suspend fun startMicrophone(options: MicrophoneOptions = MicrophoneOptions()): Result<MicrophoneSession>

    /**
     * Start camera frame streaming and return a session that emits video frames.
     *
     * The default implementation keeps existing clients binary/source-compatible: devices that do
     * not implement video streaming report [GlassesError.Unsupported].
     */
    suspend fun startVideoStream(options: VideoStreamOptions = VideoStreamOptions()): Result<VideoStreamSession> =
        Result.failure(
            GlassesError.Unsupported(
                "${model.name} does not support startVideoStream; check DeviceCapabilities.canStreamVideo"
            )
        )
    
    /**
     * Extract text from an image or video frame using optical character recognition.
     *
     * @param data Image or video frame data (JPEG, PNG, etc.)
     * @return Result containing extracted text and language information
     */
    suspend fun ocrExtract(data: ByteArray): Result<OcrResult>

    /**
     * Extract text from an image or video frame using the specified [OcrOptions].
     *
     * Implementations that support model selection (offline ML Kit, online Vision AI, or hybrid)
     * override this method; legacy implementations fall back to [ocrExtract].
     */
    suspend fun ocrExtract(data: ByteArray, options: OcrOptions): Result<OcrResult> =
        ocrExtract(data)

    /**
     * Extract objects from an image or video frame.
     *
     * @param data Image or video frame data (JPEG, PNG, etc.)
     * @param options Detection options, including the [DetectionModel] strategy.
     * @return Result containing the detected objects and the model that produced them.
     */
    suspend fun detectorExtraction(
        data: ByteArray,
        options: DetectionOptions = DetectionOptions(),
    ): Result<DetectionResult> =
        Result.failure(
            GlassesError.Unsupported(
                "${model.name} does not support detectorExtraction; check DeviceCapabilities.canDetectObjects"
            )
        )

    /**
     * Estimate scene proximity / depth from an encoded image (JPEG/PNG) using on-device
     * monocular depth estimation (e.g. MiDaS-small) when supported.
     */
    suspend fun estimateDepth(data: ByteArray): Result<DepthEstimate> =
        Result.failure(GlassesError.Unsupported("estimateDepth is not supported on this device"))

    /**
     * Estimate scene proximity / depth with an explicit [sensitivity] multiplier (`0.5..2.0`).
     * Higher values warn earlier at longer distances.
     */
    suspend fun estimateDepth(data: ByteArray, sensitivity: Float): Result<DepthEstimate> =
        estimateDepth(data)
}

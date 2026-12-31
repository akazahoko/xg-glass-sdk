package com.xgglass.core

import kotlin.math.sqrt

/**
 * How the wake-word listener spends time while waiting for the wake phrase.
 *
 * - [ACTIVE]: continuously restarts Android's speech recognizer. Best wake latency, but the
 *   recognizer (and therefore the microphone / speech service) is active almost constantly.
 * - [IDLE_PASSIVE]: keeps only a lightweight local audio energy gate open while idle. The full
 *   speech recognizer is started only after voice activity is detected, then released again.
 */
enum class WakeWordListeningMode {
    ACTIVE,
    IDLE_PASSIVE,
}

/**
 * Tuning for [WakeWordListeningMode.IDLE_PASSIVE].
 *
 * The gate calibrates the ambient noise floor for [calibrationMs], then requires
 * [minSpeechMs] of audio above the adaptive threshold before waking the speech recognizer.
 * Audio is processed on-device only and is never stored.
 */
data class PassiveListeningConfig(
    val sampleRateHz: Int = 16_000,
    val frameDurationMs: Int = 20,
    val calibrationMs: Long = 400L,
    val speechThresholdMultiplier: Float = 3.0f,
    val minSpeechMs: Long = 120L,
    val minThresholdRms: Float = 0.008f,
    val maxThresholdRms: Float = 0.4f,
    val activeListenTimeoutMs: Long = 8_000L,
    val fallbackToActive: Boolean = true,
)

/**
 * Pure-Kotlin adaptive energy voice-activity gate used by the Android passive wake-word listener.
 *
 * Feed it fixed-size PCM16 frames (mono, 16-bit). [processSamples] returns `true` exactly once
 * when sustained voice activity is detected. Call [onSpeechHandled] after the follow-up
 * recognition window so the gate can arm again without a full recalibration.
 */
class PassiveVoiceGate(
    private val config: PassiveListeningConfig = PassiveListeningConfig(),
) {
    private val frameMs: Long = config.frameDurationMs.coerceAtLeast(1).toLong()
    private val calibrationFrames: Int =
        maxOf(1, (config.calibrationMs.coerceAtLeast(0L) / frameMs).toInt())

    private var calibrated: Boolean = false
    private var calibrationFramesSeen: Int = 0
    private var calibrationRmsSum: Double = 0.0
    private var noiseFloorRms: Float = MIN_NOISE_FLOOR
    private var thresholdRms: Float = config.minThresholdRms.coerceAtLeast(MIN_NOISE_FLOOR)
    private var speechRunMs: Long = 0L
    private var triggered: Boolean = false

    /** RMS (normalised 0..1 full-scale) of the most recently processed frame. */
    var lastFrameRms: Float = 0f
        private set

    /** Current adaptive trigger threshold, useful for logs/diagnostics. */
    val currentThresholdRms: Float
        get() = thresholdRms

    /** True once the initial noise calibration has completed. */
    val isCalibrated: Boolean
        get() = calibrated

    /** True after a trigger until [onSpeechHandled] or [reset] is called. */
    val isTriggered: Boolean
        get() = triggered

    fun reset() {
        calibrated = false
        calibrationFramesSeen = 0
        calibrationRmsSum = 0.0
        noiseFloorRms = MIN_NOISE_FLOOR
        thresholdRms = config.minThresholdRms.coerceAtLeast(MIN_NOISE_FLOOR)
        speechRunMs = 0L
        triggered = false
        lastFrameRms = 0f
    }

    fun onSpeechHandled() {
        triggered = false
        speechRunMs = 0L
    }

    fun processSamples(samples: ShortArray, count: Int = samples.size): Boolean {
        val n = minOf(count, samples.size)
        if (n <= 0) return false
        var sumSquares = 0.0
        for (i in 0 until n) {
            val sample = samples[i].toDouble()
            sumSquares += sample * sample
        }
        val rms = (sqrt(sumSquares / n) / 32768.0).toFloat()
        lastFrameRms = rms

        if (!calibrated) {
            calibrationRmsSum += rms
            calibrationFramesSeen += 1
            if (calibrationFramesSeen >= calibrationFrames) {
                noiseFloorRms = (calibrationRmsSum / calibrationFramesSeen)
                    .toFloat()
                    .coerceAtLeast(MIN_NOISE_FLOOR)
                thresholdRms = thresholdFor(noiseFloorRms)
                calibrated = true
            }
            return false
        }

        if (triggered) return false

        if (rms >= thresholdRms) {
            speechRunMs += frameMs
            if (speechRunMs >= config.minSpeechMs.coerceAtLeast(frameMs)) {
                triggered = true
                return true
            }
        } else {
            // Decay instead of hard reset so short gaps inside speech do not break detection.
            speechRunMs = (speechRunMs - frameMs).coerceAtLeast(0L)
            if (rms < thresholdRms * 0.75f) {
                // Slowly track ambient noise changes while idle.
                noiseFloorRms = (noiseFloorRms * 0.98f + rms * 0.02f)
                    .coerceAtLeast(MIN_NOISE_FLOOR)
                thresholdRms = thresholdFor(noiseFloorRms)
            }
        }
        return false
    }

    private fun thresholdFor(noiseFloor: Float): Float {
        val multiplier = config.speechThresholdMultiplier.coerceAtLeast(1.2f)
        val minThreshold = config.minThresholdRms.coerceAtLeast(MIN_NOISE_FLOOR)
        val maxThreshold = config.maxThresholdRms.coerceAtLeast(minThreshold)
        return (noiseFloor * multiplier).coerceIn(minThreshold, maxThreshold)
    }

    private companion object {
        const val MIN_NOISE_FLOOR = 0.0005f
    }
}

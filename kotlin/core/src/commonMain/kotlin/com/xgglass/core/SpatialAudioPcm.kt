package com.xgglass.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure-Kotlin generator for stereo directional double-beep ("bib-bib") spatial beacons.
 *
 * Uses constant-power stereo panning so listeners can immediately perceive whether a
 * passerby or obstacle is on their left (`pan = -1`), ahead (`pan = 0`), or right (`pan = +1`).
 */
object SpatialAudioPcm {
    fun generateDirectionalDoubleBeep(
        pan: Float,
        urgent: Boolean = false,
        sampleRateHz: Int = 44_100,
    ): ShortArray {
        val clampedPan = pan.coerceIn(-1f, 1f)
        val angle = ((clampedPan + 1f) * 0.25f) * PI
        val leftGain = cos(angle).toFloat()
        val rightGain = sin(angle).toFloat()

        val freqHz = if (urgent) 1080.0 else 780.0
        val beepMs = if (urgent) 50 else 60
        val gapMs = if (urgent) 45 else 55
        val amplitude = if (urgent) 0.60f else 0.45f

        val beepSamples = (sampleRateHz * beepMs) / 1000
        val gapSamples = (sampleRateHz * gapMs) / 1000
        val fadeSamples = ((sampleRateHz * 8) / 1000).coerceAtMost(beepSamples / 2)
        val totalFrames = beepSamples * 2 + gapSamples

        // Interleaved stereo: [L0, R0, L1, R1, ...]
        val out = ShortArray(totalFrames * 2)

        fun writeBeep(startFrame: Int) {
            for (i in 0 until beepSamples) {
                val env = when {
                    fadeSamples > 0 && i < fadeSamples -> i.toFloat() / fadeSamples
                    fadeSamples > 0 && i >= beepSamples - fadeSamples ->
                        ((beepSamples - 1 - i).toFloat() / fadeSamples).coerceAtLeast(0f)
                    else -> 1f
                }
                val sample = sin(2.0 * PI * freqHz * i / sampleRateHz).toFloat() * amplitude * env
                val left = (sample * leftGain * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                val right = (sample * rightGain * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                val idx = (startFrame + i) * 2
                out[idx] = left
                out[idx + 1] = right
            }
        }

        writeBeep(0)
        writeBeep(beepSamples + gapSamples)
        return out
    }
}

package com.xgglass.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class EarconType {
    CAPTURE,
    THINKING,
    LISTENING,
    READY,
    ERROR,
}

/**
 * Pure-Kotlin generator for stereo directional double-beep ("bib-bib") spatial beacons
 * and centered audio earcons for eyes-free interaction feedback.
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

    /**
     * Generates a short, centered stereo earcon chime for eyes-free UI feedback.
     */
    fun generateEarcon(
        type: EarconType,
        sampleRateHz: Int = 44_100,
    ): ShortArray {
        data class Tone(val freqHz: Double, val durationMs: Int, val amplitude: Float)
        val gapMs: Int
        val tones: List<Tone>
        when (type) {
            EarconType.CAPTURE -> {
                gapMs = 10
                tones = listOf(Tone(1200.0, 25, 0.34f), Tone(880.0, 30, 0.32f))
            }
            EarconType.THINKING -> {
                gapMs = 0
                tones = listOf(Tone(520.0, 55, 0.26f))
            }
            EarconType.LISTENING -> {
                gapMs = 20
                tones = listOf(Tone(587.0, 55, 0.34f), Tone(880.0, 75, 0.36f))
            }
            EarconType.READY -> {
                gapMs = 25
                tones = listOf(Tone(523.0, 65, 0.34f), Tone(784.0, 95, 0.38f))
            }
            EarconType.ERROR -> {
                gapMs = 30
                tones = listOf(Tone(440.0, 80, 0.38f), Tone(311.0, 110, 0.40f))
            }
        }

        val gapSamples = (sampleRateHz * gapMs) / 1000
        val toneSampleCounts = tones.map { (sampleRateHz * it.durationMs) / 1000 }
        val totalFrames = toneSampleCounts.sum() + gapSamples * (tones.size - 1).coerceAtLeast(0)
        val out = ShortArray(totalFrames * 2)
        val centerGain = cos(PI * 0.25).toFloat()

        var cursorFrame = 0
        tones.forEachIndexed { index, tone ->
            val count = toneSampleCounts[index]
            val fadeSamples = ((sampleRateHz * 6) / 1000).coerceAtMost(count / 2)
            for (i in 0 until count) {
                val env = when {
                    fadeSamples > 0 && i < fadeSamples -> i.toFloat() / fadeSamples
                    fadeSamples > 0 && i >= count - fadeSamples ->
                        ((count - 1 - i).toFloat() / fadeSamples).coerceAtLeast(0f)
                    else -> 1f
                }
                val sample = sin(2.0 * PI * tone.freqHz * i / sampleRateHz).toFloat() * tone.amplitude * env
                val value = (sample * centerGain * Short.MAX_VALUE).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
                val idx = (cursorFrame + i) * 2
                out[idx] = value
                out[idx + 1] = value
            }
            cursorFrame += count
            if (index < tones.lastIndex) {
                cursorFrame += gapSamples
            }
        }
        return out
    }
}

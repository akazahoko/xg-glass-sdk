package com.xgglass.core.android

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.xgglass.core.EarconType
import com.xgglass.core.SpatialAudioPcm
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Non-blocking stereo directional double-beep ("bib-bib") beacon and earcon player.
 *
 * Uses [AudioAttributes.USAGE_ASSISTANCE_SONIFICATION] so side-passerby audio cues and
 * short interaction chimes mix smoothly alongside TTS voice alerts without interrupting speech.
 */
object AndroidSpatialAudioPlayer {
    private const val SAMPLE_RATE_HZ = 44_100
    private val isPlaying = AtomicBoolean(false)
    private val isEarconPlaying = AtomicBoolean(false)

    suspend fun playDirectionalBeep(pan: Float, urgent: Boolean = false) {
        if (!isPlaying.compareAndSet(false, true)) return
        try {
            val pcm = SpatialAudioPcm.generateDirectionalDoubleBeep(
                pan = pan,
                urgent = urgent,
                sampleRateHz = SAMPLE_RATE_HZ,
            )
            playStereoPcm(pcm)
        } finally {
            isPlaying.set(false)
        }
    }

    suspend fun playEarcon(type: EarconType) {
        if (!isEarconPlaying.compareAndSet(false, true)) return
        try {
            val pcm = SpatialAudioPcm.generateEarcon(
                type = type,
                sampleRateHz = SAMPLE_RATE_HZ,
            )
            playStereoPcm(pcm)
        } finally {
            isEarconPlaying.set(false)
        }
    }

    private suspend fun playStereoPcm(pcm: ShortArray) {
        if (pcm.isEmpty()) return
        var track: AudioTrack? = null
        try {
            withContext(Dispatchers.IO) {
                val byteCount = pcm.size * 2
                val audioTrack = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE_HZ)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(byteCount)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track = audioTrack
                audioTrack.write(pcm, 0, pcm.size)
                audioTrack.play()
                val durationMs = ((pcm.size / 2L) * 1000L) / SAMPLE_RATE_HZ + 40L
                kotlinx.coroutines.delay(durationMs)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // Audio cue failure must never disrupt navigation or commands.
        } finally {
            runCatching { track?.stop() }
            runCatching { track?.release() }
        }
    }
}

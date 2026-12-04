package com.bsg.littlelearners.core.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.bsg.littlelearners.core.common.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

enum class SoundEffect { TAP, SUCCESS, TRY_AGAIN, LISTEN_START, LISTEN_STOP, REWARD }

/**
 * Original sound effects synthesised at runtime (soft sine chimes with a decay envelope), so no
 * third-party audio files – and no licensing questions – are needed.
 */
@Singleton
class SoundEffectPlayer @Inject constructor(
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val cache = HashMap<SoundEffect, ShortArray>()

    fun play(effect: SoundEffect) {
        scope.launch(Dispatchers.IO) {
            val pcm = synchronized(cache) { cache.getOrPut(effect) { render(effect) } }
            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build(),
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(pcm.size * 2)
                    .build()
            }.getOrNull() ?: return@launch
            try {
                track.write(pcm, 0, pcm.size)
                track.play()
                delay(pcm.size * 1000L / SAMPLE_RATE + 50)
            } finally {
                runCatching { track.stop() }
                track.release()
            }
        }
    }

    private fun render(effect: SoundEffect): ShortArray = when (effect) {
        SoundEffect.TAP -> notes(listOf(880.0), 0.06, 0.25)
        SoundEffect.SUCCESS -> notes(listOf(C5, E5, G5, C6), 0.11, 0.35)
        SoundEffect.TRY_AGAIN -> notes(listOf(G4, E4), 0.16, 0.25)
        SoundEffect.LISTEN_START -> notes(listOf(E5, A5), 0.08, 0.25)
        SoundEffect.LISTEN_STOP -> notes(listOf(A5, E5), 0.08, 0.25)
        SoundEffect.REWARD -> notes(listOf(C5, E5, G5, C6, E6, G6), 0.09, 0.35)
    }

    /** Renders consecutive sine notes, each with a fast attack and exponential decay. */
    private fun notes(frequencies: List<Double>, noteSeconds: Double, volume: Double): ShortArray {
        val perNote = (SAMPLE_RATE * noteSeconds).toInt()
        val tail = (SAMPLE_RATE * 0.15).toInt()
        val out = ShortArray(perNote * frequencies.size + tail)
        frequencies.forEachIndexed { n, freq ->
            val length = perNote + tail
            for (i in 0 until length) {
                val idx = n * perNote + i
                if (idx >= out.size) break
                val t = i.toDouble() / SAMPLE_RATE
                val attack = min(1.0, i / (SAMPLE_RATE * 0.005))
                val envelope = attack * exp(-t * 9)
                val sample = sin(2 * PI * freq * t) * envelope * volume + 0.3 * sin(4 * PI * freq * t) * envelope * volume * 0.3
                val mixed = out[idx] + (sample * Short.MAX_VALUE).toInt()
                out[idx] = mixed.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
        return out
    }

    companion object {
        private const val SAMPLE_RATE = 22_050
        private const val E4 = 329.63
        private const val G4 = 392.0
        private const val C5 = 523.25
        private const val E5 = 659.25
        private const val G5 = 783.99
        private const val A5 = 880.0
        private const val C6 = 1046.5
        private const val E6 = 1318.5
        private const val G6 = 1568.0
    }
}

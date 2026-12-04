package com.bsg.littlelearners.core.speech

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.bsg.littlelearners.core.common.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.sqrt

class MicrophonePermissionException : Exception("RECORD_AUDIO permission not granted")
class MicrophoneUnavailableException(message: String) : Exception(message)

/** 100 ms of 16-bit mono PCM with its normalised loudness. */
class AudioFrame(val samples: ShortArray, val level: Float)

/**
 * Captures microphone audio into memory for an on-device recognizer.
 *
 * Privacy guarantees enforced here:
 *  - Recording only starts when a collector subscribes (an explicit tap on the mic button) and
 *    stops as soon as the collector is cancelled; there is no background recording.
 *  - Frames are never written to disk or retained after the recognizer consumes them.
 */
@Singleton
class MicrophoneRecorder @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun hasMicrophone(): Boolean = context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)

    @SuppressLint("MissingPermission") // checked at the start of the flow
    fun frames(sampleRate: Int = SAMPLE_RATE): Flow<AudioFrame> = flow {
        if (!hasPermission()) throw MicrophonePermissionException()
        val frameSize = sampleRate / 10
        val minBuffer = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuffer <= 0) throw MicrophoneUnavailableException("Unsupported audio format")
        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            max(minBuffer, frameSize * 2 * 4),
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw MicrophoneUnavailableException("Microphone could not be opened")
        }
        try {
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                throw MicrophoneUnavailableException("Microphone is in use by another app")
            }
            val buffer = ShortArray(frameSize)
            while (currentCoroutineContext().isActive) {
                val read = record.read(buffer, 0, buffer.size)
                if (read < 0) throw MicrophoneUnavailableException("Microphone read error $read")
                if (read > 0) emit(AudioFrame(buffer.copyOf(read), levelOf(buffer, read)))
            }
        } finally {
            runCatching { record.stop() }
            record.release()
        }
    }.flowOn(ioDispatcher)

    companion object {
        const val SAMPLE_RATE = 16_000

        /** RMS loudness mapped to 0..1 with a square-root curve so quiet voices still animate. */
        fun levelOf(buffer: ShortArray, length: Int): Float {
            if (length == 0) return 0f
            var sum = 0.0
            for (i in 0 until length) {
                val s = buffer[i].toDouble()
                sum += s * s
            }
            val rms = sqrt(sum / length) / Short.MAX_VALUE
            return sqrt(rms).toFloat().coerceIn(0f, 1f)
        }
    }
}

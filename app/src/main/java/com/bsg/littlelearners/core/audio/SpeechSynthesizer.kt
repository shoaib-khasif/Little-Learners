package com.bsg.littlelearners.core.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.util.Log
import com.bsg.littlelearners.domain.model.AppLanguage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Text-to-speech restricted to **offline voices**. A voice is only used when
 * `isNetworkConnectionRequired == false` and its data is installed; otherwise the language is
 * reported unavailable and the UI falls back to bundled audio or a visual prompt.
 */
@Singleton
class SpeechSynthesizer @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private var tts: TextToSpeech? = null
    private var ready: CompletableDeferred<Boolean>? = null

    private suspend fun engine(): TextToSpeech? = withContext(Dispatchers.Main) {
        val deferred = ready ?: CompletableDeferred<Boolean>().also { d ->
            ready = d
            tts = runCatching {
                TextToSpeech(context) { status -> d.complete(status == TextToSpeech.SUCCESS) }
            }.getOrElse { d.complete(false); null }
        }
        val ok = withTimeoutOrNull(INIT_TIMEOUT_MS) { deferred.await() } ?: false
        if (ok) tts else null
    }

    suspend fun isAvailable(language: AppLanguage): Boolean = offlineVoice(language) != null

    private suspend fun offlineVoice(language: AppLanguage): Voice? {
        val engine = engine() ?: return null
        return withContext(Dispatchers.Main) {
            runCatching {
                engine.voices.orEmpty()
                    .filter { voice ->
                        voice.locale.language.equals(language.code, ignoreCase = true) &&
                            !voice.isNetworkConnectionRequired &&
                            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in voice.features
                    }
                    .sortedWith(compareByDescending<Voice> { it.locale.country == countryFor(language) }.thenByDescending { it.quality })
                    .firstOrNull()
            }.onFailure { Log.w(TAG, "Could not list TTS voices", it) }.getOrNull()
        }
    }

    /** @return false when no offline voice exists for [language] (nothing is spoken). */
    suspend fun speak(text: String, language: AppLanguage): Boolean {
        if (text.isBlank()) return false
        val voice = offlineVoice(language) ?: return false
        val engine = engine() ?: return false
        return withContext(Dispatchers.Main) {
            engine.voice = voice
            engine.setSpeechRate(CHILD_SPEECH_RATE)
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ll-${text.hashCode()}") == TextToSpeech.SUCCESS
        }
    }

    fun stop() {
        tts?.stop()
    }

    private fun countryFor(language: AppLanguage) = when (language) {
        AppLanguage.EN -> "US"
        AppLanguage.UR -> "PK"
    }

    companion object {
        private const val TAG = "SpeechSynthesizer"
        private const val INIT_TIMEOUT_MS = 4_000L
        /** Slightly slower than normal speech for young listeners. */
        private const val CHILD_SPEECH_RATE = 0.85f
    }
}

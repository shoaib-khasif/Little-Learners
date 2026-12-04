package com.bsg.littlelearners.core.speech

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import com.bsg.littlelearners.domain.engine.SpeechHypothesis
import com.bsg.littlelearners.domain.model.AppLanguage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Android's **on-device** recognizer (`SpeechRecognizer.createOnDeviceSpeechRecognizer`).
 *
 * The regular `createSpeechRecognizer` + `EXTRA_PREFER_OFFLINE` is only a hint and may stream audio
 * to a cloud service, so it is never used. This provider is enabled only on API 33+, where
 * `checkRecognitionSupport` lets us verify that the language model is actually *installed* on the
 * device. We never call `triggerModelDownload` (that needs the network).
 *
 * In practice this is how Urdu voice input can work on devices whose recognition service ships an
 * offline Urdu model; on devices without one, Urdu voice activities fall back to listen-and-select.
 */
@Singleton
class AndroidOnDeviceSpeechProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) : SpeechRecognitionProvider {

    override val engineName: String = "Android on-device recognizer"

    private var cachedInstalled: List<String>? = null

    override suspend fun isAvailable(language: AppLanguage): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val serviceAvailable = withContext(Dispatchers.Main) { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }
        if (!serviceAvailable) return false
        val installed = cachedInstalled ?: installedOnDeviceLanguages().also { cachedInstalled = it }
        return installed.any { tag -> tag.substringBefore('-').substringBefore('_').equals(language.code, ignoreCase = true) }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun installedOnDeviceLanguages(): List<String> = withContext(Dispatchers.Main) {
        withTimeoutOrNull(3_000) {
            suspendCancellableCoroutine { cont ->
                val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                cont.invokeOnCancellation { recognizer.destroy() }
                recognizer.checkRecognitionSupport(
                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH),
                    context.mainExecutor,
                    object : RecognitionSupportCallback {
                        override fun onSupportResult(support: RecognitionSupport) {
                            recognizer.destroy()
                            if (cont.isActive) cont.resume(support.installedOnDeviceLanguages)
                        }

                        override fun onError(error: Int) {
                            recognizer.destroy()
                            if (cont.isActive) cont.resume(emptyList())
                        }
                    },
                )
            }
        } ?: emptyList()
    }

    override fun listen(request: SpeechRequest, finishSignal: StateFlow<Boolean>): Flow<SpeechEvent> = callbackFlow {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            trySend(SpeechEvent.Error(SpeechErrorType.UNAVAILABLE)); close(); awaitClose { }; return@callbackFlow
        }
        val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { trySend(SpeechEvent.Ready) }
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) { trySend(SpeechEvent.Level(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))) }
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    ?.takeIf { it.isNotBlank() }?.let { trySend(SpeechEvent.Partial(it)) }
            }

            override fun onResults(results: Bundle?) {
                val texts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                val scores = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                val hypotheses = texts.mapIndexed { i, text ->
                    // -1 (or missing) means "no confidence available".
                    SpeechHypothesis(text, scores?.getOrNull(i)?.takeIf { it >= 0f })
                }
                trySend(if (hypotheses.isEmpty()) SpeechEvent.Error(SpeechErrorType.NO_MATCH) else SpeechEvent.Result(hypotheses))
                close()
            }

            override fun onError(error: Int) {
                trySend(SpeechEvent.Error(mapError(error)))
                close()
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, request.language.bcp47)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_500L)
            putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(request.expectedPhrases.take(MAX_BIASING)))
        }
        recognizer.startListening(intent)
        val finishJob = launch {
            finishSignal.first { it }
            recognizer.stopListening()
        }
        awaitClose {
            finishJob.cancel()
            recognizer.cancel()
            recognizer.destroy()
        }
    }.flowOn(Dispatchers.Main)

    private fun mapError(error: Int): SpeechErrorType = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH -> SpeechErrorType.NO_MATCH
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SpeechErrorType.NO_SPEECH
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechErrorType.PERMISSION
        SpeechRecognizer.ERROR_AUDIO -> SpeechErrorType.AUDIO
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> SpeechErrorType.BUSY
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER,
        -> SpeechErrorType.UNAVAILABLE
        else -> SpeechErrorType.OTHER
    }

    companion object {
        private const val MAX_BIASING = 50
    }
}

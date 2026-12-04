package com.bsg.littlelearners.core.speech

import android.content.Context
import android.util.Log
import com.bsg.littlelearners.core.common.IoDispatcher
import com.bsg.littlelearners.domain.engine.AnswerEvaluator
import com.bsg.littlelearners.domain.engine.AnswerNormalizer
import com.bsg.littlelearners.domain.engine.NumberWords
import com.bsg.littlelearners.domain.engine.SpeechHypothesis
import com.bsg.littlelearners.domain.model.AppLanguage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Installs the bundled Vosk model from APK assets into private no-backup storage on first use and
 * keeps one loaded [Model] in memory (≈ 70 MB on disk, ~300 MB RAM while loaded per Vosk docs).
 *
 * Only English is bundled: Vosk publishes no Urdu model (checked against alphacephei.com/vosk/models).
 */
@Singleton
class VoskModelManager @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val mutex = Mutex()
    private var model: Model? = null

    fun isBundled(language: AppLanguage): Boolean =
        language == AppLanguage.EN && runCatching { context.assets.list(ASSET_DIR)?.contains("am") == true }.getOrDefault(false)

    suspend fun model(): Model = mutex.withLock {
        model ?: withContext(ioDispatcher) {
            LibVosk.setLogLevel(LogLevel.WARNINGS)
            Model(install().absolutePath)
        }.also { model = it }
    }

    private fun install(): File {
        val target = File(context.noBackupFilesDir, "vosk/$MODEL_NAME")
        val marker = File(target, ".installed")
        if (!marker.exists()) {
            target.deleteRecursively()
            copyAssetDir(ASSET_DIR, target)
            marker.writeText(MODEL_NAME)
        }
        return target
    }

    private fun copyAssetDir(assetPath: String, target: File) {
        val children = context.assets.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            target.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input -> target.outputStream().use { input.copyTo(it) } }
        } else {
            target.mkdirs()
            children.forEach { copyAssetDir("$assetPath/$it", File(target, it)) }
        }
    }

    companion object {
        const val ASSET_DIR = "vosk/en-us"
        const val MODEL_NAME = "vosk-model-small-en-us-0.15"
    }
}

/**
 * Fully offline English recognition with Vosk (Apache-2.0) using a **runtime grammar** made of the
 * question's accepted answers and options plus "[unk]". Constraining the vocabulary greatly improves
 * accuracy for short child answers compared with free dictation; anything outside the grammar comes
 * back as "[unk]", which the evaluator treats as UNCLEAR (not wrong).
 */
@Singleton
class VoskSpeechProvider @Inject constructor(
    private val modelManager: VoskModelManager,
    private val recorder: MicrophoneRecorder,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : SpeechRecognitionProvider {

    override val engineName: String = "Vosk (bundled, offline)"

    override suspend fun isAvailable(language: AppLanguage): Boolean = recorder.hasMicrophone() && modelManager.isBundled(language)

    override fun listen(request: SpeechRequest, finishSignal: StateFlow<Boolean>): Flow<SpeechEvent> = flow {
        if (!recorder.hasPermission()) {
            emit(SpeechEvent.Error(SpeechErrorType.PERMISSION)); return@flow
        }
        val model = try {
            modelManager.model()
        } catch (e: Exception) {
            Log.e(TAG, "Vosk model failed to load", e)
            emit(SpeechEvent.Error(SpeechErrorType.UNAVAILABLE)); return@flow
        }
        val recognizer = Recognizer(model, MicrophoneRecorder.SAMPLE_RATE.toFloat(), grammarJson(request.expectedPhrases))
        try {
            recognizer.setWords(true)
            emit(SpeechEvent.Ready)
            val start = System.currentTimeMillis()
            var speechStarted = false
            var lastPartial = ""
            var outcome: SpeechEvent? = null
            try {
                recorder.frames().takeWhile { outcome == null }.collect { frame ->
                    emit(SpeechEvent.Level(frame.level))
                    if (recognizer.acceptWaveForm(frame.samples, frame.samples.size)) {
                        // End of an utterance. Ignore empty segments (leading silence).
                        parseResult(recognizer.result)?.let { outcome = SpeechEvent.Result(listOf(it)) }
                    } else {
                        val partial = parsePartial(recognizer.partialResult)
                        if (partial.isNotBlank() && partial != lastPartial) {
                            speechStarted = true
                            lastPartial = partial
                            emit(SpeechEvent.Partial(partial.replace(AnswerEvaluator.UNK_TOKEN, "…")))
                        }
                    }
                    val elapsed = System.currentTimeMillis() - start
                    val timedOut = elapsed > request.maxDurationMs || (!speechStarted && elapsed > request.noSpeechTimeoutMs)
                    if (outcome == null && (finishSignal.value || timedOut)) {
                        outcome = parseResult(recognizer.finalResult)?.let { SpeechEvent.Result(listOf(it)) }
                            ?: SpeechEvent.Error(SpeechErrorType.NO_SPEECH)
                    }
                }
            } catch (_: MicrophonePermissionException) {
                outcome = SpeechEvent.Error(SpeechErrorType.PERMISSION)
            } catch (e: MicrophoneUnavailableException) {
                Log.w(TAG, e.message ?: "microphone unavailable")
                outcome = SpeechEvent.Error(SpeechErrorType.AUDIO)
            }
            outcome?.let { emit(it) }
        } finally {
            recognizer.close()
        }
    }.flowOn(ioDispatcher)

    companion object {
        private const val TAG = "VoskSpeechProvider"
        private val json = Json { ignoreUnknownKeys = true }

        /**
         * Builds the Vosk grammar. Vosk's vocabulary is words, so digits are spelled out ("7" ->
         * "seven") and punctuation removed. Out-of-vocabulary words are ignored by Vosk.
         */
        fun grammarJson(phrases: List<String>): String {
            val spoken = phrases.asSequence()
                .map { phrase ->
                    AnswerNormalizer.tokens(phrase).joinToString(" ") { token ->
                        token.toIntOrNull()?.takeIf { it in 0..100 }?.let(NumberWords::toEnglishWords) ?: token
                    }
                }
                .filter { it.isNotBlank() && it.all { c -> c.code < 0x0600 } } // Latin script only
                .distinct()
                .toList()
            return JsonArray((spoken + AnswerEvaluator.UNK_TOKEN).map(::JsonPrimitive)).toString()
        }

        /** Parses `{"result":[{"conf":0.9,"word":"lion"}],"text":"lion"}`. */
        fun parseResult(resultJson: String): SpeechHypothesis? = runCatching {
            val obj = json.parseToJsonElement(resultJson).jsonObject
            val text = obj["text"]?.jsonPrimitive?.content.orEmpty().trim()
            if (text.isEmpty()) return@runCatching null
            val confidences = obj["result"]?.jsonArray
                ?.mapNotNull { word ->
                    val w = word.jsonObject
                    if (w["word"]?.jsonPrimitive?.content == AnswerEvaluator.UNK_TOKEN) null
                    else w["conf"]?.jsonPrimitive?.doubleOrNull
                }
                .orEmpty()
            SpeechHypothesis(
                text = text,
                confidence = confidences.takeIf { it.isNotEmpty() }?.average()?.toFloat(),
                constrained = true,
            )
        }.getOrNull()

        fun parsePartial(partialJson: String): String = runCatching {
            json.parseToJsonElement(partialJson).jsonObject["partial"]?.jsonPrimitive?.content.orEmpty()
        }.getOrDefault("")
    }
}

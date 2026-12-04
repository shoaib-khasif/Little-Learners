package com.bsg.littlelearners.core.speech

import com.bsg.littlelearners.domain.engine.SpeechHypothesis
import com.bsg.littlelearners.domain.model.AppLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Why a listening attempt ended without a transcript. */
enum class SpeechErrorType {
    /** Nothing was said before the timeout. Treated as UNCLEAR, never as wrong. */
    NO_SPEECH,
    /** Something was said but the engine produced no transcript. Treated as UNCLEAR. */
    NO_MATCH,
    PERMISSION,
    AUDIO,
    BUSY,
    /** The engine/model for this language is not on the device. */
    UNAVAILABLE,
    OTHER,
}

sealed interface SpeechEvent {
    data object Ready : SpeechEvent
    /** Microphone input level 0..1 for the listening animation. */
    data class Level(val level: Float) : SpeechEvent
    data class Partial(val text: String) : SpeechEvent
    data class Result(val hypotheses: List<SpeechHypothesis>) : SpeechEvent
    data class Error(val type: SpeechErrorType) : SpeechEvent
}

data class SpeechRequest(
    val language: AppLanguage,
    /** Answers we expect (accepted answers + options). Used as a grammar or as biasing hints. */
    val expectedPhrases: List<String>,
    val maxDurationMs: Long = 8_000,
    val noSpeechTimeoutMs: Long = 5_000,
)

/**
 * A speech recognition engine that runs **entirely on the device**. Implementations must never
 * send audio off-device; an implementation that cannot guarantee that must report itself
 * unavailable. Raw audio is processed in memory only and is never written to storage.
 */
interface SpeechRecognitionProvider {
    /** Shown to parents in the speech status panel. */
    val engineName: String

    /** True only when recognition for [language] is verified to work offline on this device. */
    suspend fun isAvailable(language: AppLanguage): Boolean

    /**
     * Cold flow: collecting starts the microphone, cancelling the collector stops it immediately
     * (the "cancel" button). Setting [finishSignal] to true asks the engine to stop listening and
     * return what it heard so far (the "done" button). The flow completes after one
     * [SpeechEvent.Result] or [SpeechEvent.Error].
     */
    fun listen(request: SpeechRequest, finishSignal: StateFlow<Boolean>): Flow<SpeechEvent>
}

data class SpeechCapability(val language: AppLanguage, val available: Boolean, val engineName: String?)

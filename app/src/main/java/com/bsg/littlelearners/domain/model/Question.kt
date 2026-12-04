package com.bsg.littlelearners.domain.model

/**
 * What the child sees for a question. Any combination may be set; the renderer shows
 * [text] (big letters/words), [emoji] repeated [count] times, and/or a [colorHex] swatch.
 */
data class QuestionVisual(
    val text: String? = null,
    val emoji: String? = null,
    val count: Int = 1,
    val colorHex: String? = null,
) {
    val isEmpty: Boolean get() = text == null && emoji == null && colorHex == null
}

/** A tappable answer. For listen-and-select questions options are pictures ([visual]). */
data class AnswerOption(
    val id: String,
    val label: String,
    val visual: QuestionVisual? = null,
)

/**
 * A fully generated, language-resolved question. Nothing here leaks the answer to the child
 * except for activities whose purpose is repetition (LISTEN_REPEAT, RECITE_RHYME, SPEAK_SENTENCE).
 */
data class LearningQuestion(
    /** Stable key of the underlying item ("c:<contentId>" or "n:<number>") for revision tracking. */
    val itemKey: String,
    val categoryId: String,
    val activity: ActivityType,
    val inputMode: InputMode,
    val language: AppLanguage,
    val instruction: String,
    /** Visual stimulus, or null when the stimulus is audio only (IDENTIFY_SOUND). */
    val visual: QuestionVisual?,
    /** Text with a "___" gap for completion activities. */
    val clozeText: String? = null,
    /** Text the speaker button reads aloud (the stimulus for listen activities, otherwise the instruction). */
    val speakText: String,
    /** Canonical expected answer, shown when the answer is revealed. */
    val correctAnswer: String,
    /** Every spoken form accepted as correct (includes [correctAnswer]). */
    val acceptedAnswers: List<String>,
    val options: List<AnswerOption>,
    val correctOptionId: String,
    /** Optional bundled audio asset for the stimulus (played in preference to TTS). */
    val audioAsset: String? = null,
)

/** Input to the question generator. */
data class SessionRequest(
    val categoryId: String,
    val language: AppLanguage,
    val difficulty: Difficulty = Difficulty.EASY,
    val size: SessionSize = SessionSize.TEN,
    val numberRange: NumberRange = NumberRange.ONE_TO_TEN,
    val mode: SessionMode = SessionMode.PRACTICE,
    /** Item keys answered incorrectly before; used in [SessionMode.REVISION]. */
    val revisionKeys: Set<String> = emptySet(),
    /** Whether a verified on-device speech recognizer exists for the content language. */
    val voiceAvailable: Boolean = false,
    /** Whether audio stimuli can be played (offline TTS voice or bundled audio). */
    val audioAvailable: Boolean = true,
)

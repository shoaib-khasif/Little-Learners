package com.bsg.littlelearners.domain.engine

import com.bsg.littlelearners.domain.model.LearningQuestion

/** Final outcome of one question in a session. */
enum class QuestionOutcome { CORRECT_FIRST_TRY, CORRECT_AFTER_RETRY, REVEALED, SKIPPED }

/** What the UI should do after an answer was evaluated. */
sealed interface AnswerStep {
    /** Correct – celebrate, then allow moving on. */
    data class Correct(val firstTry: Boolean) : AnswerStep
    /** Wrong but attempts remain – encourage another try. */
    data class TryAgain(val attemptsLeft: Int, val nearMiss: Boolean) : AnswerStep
    /** Out of attempts – show the answer kindly, then move on (no penalty screen). */
    data object Revealed : AnswerStep
    /** We couldn't hear – doesn't use up an attempt. Suggest tapping after repeated failures. */
    data class Unclear(val consecutive: Int, val suggestTapFallback: Boolean) : AnswerStep
}

data class QuestionRecord(
    val question: LearningQuestion,
    val outcome: QuestionOutcome,
    val attempts: Int,
    val unclearCount: Int,
)

data class SessionSummary(
    val total: Int,
    val attempted: Int,
    val correct: Int,
    val correctFirstTry: Int,
    val revealed: Int,
    val skipped: Int,
    val retryCount: Int,
    val unclearCount: Int,
    val bestStreak: Int,
    val records: List<QuestionRecord>,
) {
    val isPerfect: Boolean get() = total > 0 && correctFirstTry == total
    val missedItemKeys: Set<String> get() = records.filter { it.outcome == QuestionOutcome.REVEALED }.map { it.question.itemKey }.toSet()
}

/**
 * Session lifecycle state machine. Pure Kotlin (no Android), so it is fully unit-tested.
 *
 * Rules:
 *  - A question allows [maxAttempts] wrong answers before the answer is revealed.
 *  - UNCLEAR results never consume an attempt (children must not be penalised for noise or a
 *    recognizer failure). After [unclearBeforeTapHint] consecutive unclear results the UI is told
 *    to offer tapping instead.
 */
class SessionEngine(
    val questions: List<LearningQuestion>,
    private val maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
    private val unclearBeforeTapHint: Int = 2,
) {
    var index: Int = 0
        private set
    private var attemptsOnCurrent = 0
    private var unclearOnCurrent = 0
    private var consecutiveUnclear = 0
    private var resolvedCurrent: QuestionOutcome? = null
    private var retryCount = 0
    private var unclearCount = 0
    private var streak = 0
    var bestStreak = 0
        private set
    private val records = ArrayList<QuestionRecord>()

    val total: Int get() = questions.size
    val isComplete: Boolean get() = index >= questions.size
    val current: LearningQuestion? get() = questions.getOrNull(index)
    val currentStreak: Int get() = streak
    val isCurrentResolved: Boolean get() = resolvedCurrent != null
    val correctSoFar: Int get() = records.count { it.outcome == QuestionOutcome.CORRECT_FIRST_TRY || it.outcome == QuestionOutcome.CORRECT_AFTER_RETRY }

    fun submit(result: EvaluationResult): AnswerStep {
        check(!isComplete) { "Session already complete" }
        check(resolvedCurrent == null) { "Question already resolved; call next()" }
        return when (result.state) {
            EvaluationState.CORRECT -> {
                consecutiveUnclear = 0
                attemptsOnCurrent++
                val firstTry = attemptsOnCurrent == 1
                streak++
                bestStreak = maxOf(bestStreak, streak)
                resolve(if (firstTry) QuestionOutcome.CORRECT_FIRST_TRY else QuestionOutcome.CORRECT_AFTER_RETRY)
                AnswerStep.Correct(firstTry)
            }
            EvaluationState.RETRY -> {
                consecutiveUnclear = 0
                attemptsOnCurrent++
                retryCount++
                streak = 0
                if (attemptsOnCurrent >= maxAttempts) {
                    resolve(QuestionOutcome.REVEALED)
                    AnswerStep.Revealed
                } else {
                    AnswerStep.TryAgain(maxAttempts - attemptsOnCurrent, result.reason == EvaluationReason.NEAR_MISS)
                }
            }
            EvaluationState.UNCLEAR -> {
                unclearCount++
                unclearOnCurrent++
                consecutiveUnclear++
                AnswerStep.Unclear(consecutiveUnclear, consecutiveUnclear >= unclearBeforeTapHint)
            }
        }
    }

    fun skip() {
        check(!isComplete)
        if (resolvedCurrent == null) resolve(QuestionOutcome.SKIPPED)
        streak = 0
    }

    /** Moves to the next question. @return true when the session is now complete. */
    fun next(): Boolean {
        check(!isComplete)
        if (resolvedCurrent == null) resolve(QuestionOutcome.SKIPPED)
        index++
        attemptsOnCurrent = 0
        unclearOnCurrent = 0
        consecutiveUnclear = 0
        resolvedCurrent = null
        return isComplete
    }

    fun summary(): SessionSummary {
        val outcomes = records.map { it.outcome }
        val correct = outcomes.count { it == QuestionOutcome.CORRECT_FIRST_TRY || it == QuestionOutcome.CORRECT_AFTER_RETRY }
        return SessionSummary(
            total = questions.size,
            attempted = outcomes.count { it != QuestionOutcome.SKIPPED },
            correct = correct,
            correctFirstTry = outcomes.count { it == QuestionOutcome.CORRECT_FIRST_TRY },
            revealed = outcomes.count { it == QuestionOutcome.REVEALED },
            skipped = outcomes.count { it == QuestionOutcome.SKIPPED },
            retryCount = retryCount,
            unclearCount = unclearCount,
            bestStreak = bestStreak,
            records = records.toList(),
        )
    }

    private fun resolve(outcome: QuestionOutcome) {
        resolvedCurrent = outcome
        records += QuestionRecord(questions[index], outcome, attemptsOnCurrent, unclearOnCurrent)
    }

    companion object {
        const val DEFAULT_MAX_ATTEMPTS = 3
    }
}

package com.bsg.littlelearners.domain.engine

import com.bsg.littlelearners.domain.model.ActivityType
import com.bsg.littlelearners.domain.model.Difficulty
import kotlin.math.max
import kotlin.math.min

/** The three outcomes required by the spec. */
enum class EvaluationState { CORRECT, RETRY, UNCLEAR }

/** Why a state was chosen – stored with attempts and used to pick feedback wording. */
enum class EvaluationReason {
    EXACT_MATCH,
    CONTAINED_MATCH,
    SENTENCE_MATCH,
    CORRECT_OPTION,
    NEAR_MISS,
    MISMATCH,
    WRONG_OPTION,
    NO_SPEECH,
    LOW_CONFIDENCE,
}

/**
 * One recognizer hypothesis. [confidence] is 0..1, or null when the engine doesn't report one.
 * [constrained] is true when the recognizer was limited to a grammar of expected phrases (Vosk):
 * such engines snap any sound to the nearest phrase, so a low-confidence *match* is not trusted.
 */
data class SpeechHypothesis(val text: String, val confidence: Float? = null, val constrained: Boolean = false)

data class EvaluationResult(
    val state: EvaluationState,
    val reason: EvaluationReason,
    /** What we heard (best hypothesis, raw), for parent history. */
    val heardText: String? = null,
    /** Transcript similarity 0..1 to the closest accepted answer. */
    val similarity: Float = 0f,
    /**
     * Phoneme-level pronunciation score 0..1. Deliberately separate from transcript matching:
     * a correct transcript says WHAT the child said, not HOW WELL it was pronounced. Null when no
     * pronunciation scorer is available (see [PronunciationScorer]).
     */
    val pronunciationScore: Float? = null,
)

/**
 * Pronunciation scoring is a separate concern from transcript matching. No offline phoneme
 * scorer for children's English/Urdu with a compatible licence has been validated yet, so the
 * app ships [Unavailable]; the evaluator never fabricates a score.
 */
fun interface PronunciationScorer {
    fun score(expectedText: String, heardText: String): Float?

    object Unavailable : PronunciationScorer {
        override fun score(expectedText: String, heardText: String): Float? = null
    }
}

/**
 * Decides CORRECT / RETRY / UNCLEAR for spoken and tapped answers.
 *
 * Design principles (children aged 3–6):
 *  - **Never penalise unclear audio.** Silence, a recognizer that returned nothing, an out-of-grammar
 *    "[unk]" token, or a low-confidence non-matching transcript are UNCLEAR, not wrong. UNCLEAR does
 *    not consume an attempt in the session.
 *  - **Be generous with matches.** A match on ANY hypothesis in the n-best list counts, as does the
 *    answer appearing inside a short carrier phrase ("it's a lion"). Low confidence does not
 *    downgrade a match – if the recognizer heard the right word we accept it.
 *  - **Sentences/rhymes are matched at word level** with a difficulty-dependent threshold, since a
 *    recognizer will rarely transcribe a child's whole sentence perfectly.
 *  - Only a confident, non-matching transcript is RETRY (with NEAR_MISS when it is close, so the
 *    feedback can say "almost!").
 */
class AnswerEvaluator(
    private val pronunciationScorer: PronunciationScorer = PronunciationScorer.Unavailable,
) {

    fun evaluateSelection(selectedOptionId: String, correctOptionId: String): EvaluationResult =
        if (selectedOptionId == correctOptionId) {
            EvaluationResult(EvaluationState.CORRECT, EvaluationReason.CORRECT_OPTION, similarity = 1f)
        } else {
            EvaluationResult(EvaluationState.RETRY, EvaluationReason.WRONG_OPTION)
        }

    fun evaluateSpeech(
        hypotheses: List<SpeechHypothesis>,
        acceptedAnswers: List<String>,
        activity: ActivityType = ActivityType.SPEAK_ANSWER,
        difficulty: Difficulty = Difficulty.EASY,
    ): EvaluationResult {
        val heard = hypotheses
            .map { it.copy(text = it.text.replace(UNK_TOKEN, " ")) }
            .map { it to AnswerNormalizer.tokens(it.text) }
            .filter { it.second.isNotEmpty() }
        val rawBest = hypotheses.firstOrNull()?.text?.replace(UNK_TOKEN, "")?.trim()?.ifEmpty { null }

        if (heard.isEmpty()) {
            return EvaluationResult(EvaluationState.UNCLEAR, EvaluationReason.NO_SPEECH, heardText = rawBest)
        }

        val accepted = acceptedAnswers.map(AnswerNormalizer::tokens).filter { it.isNotEmpty() }.distinct()
        require(accepted.isNotEmpty()) { "Question has no accepted answers" }

        var bestSimilarity = 0f
        for ((hyp, tokens) in heard) {
            for (answer in accepted) {
                val match = matchKind(tokens, answer, activity, difficulty)
                if (match != null && hyp.constrained && (hyp.confidence ?: 1f) < CONSTRAINED_MATCH_MIN_CONFIDENCE) {
                    // A grammar-constrained engine "matched" but isn't confident: likely noise snapped
                    // onto the expected phrase. Ask again rather than praising or penalising.
                    return EvaluationResult(EvaluationState.UNCLEAR, EvaluationReason.LOW_CONFIDENCE, hyp.text)
                }
                if (match != null) {
                    return EvaluationResult(
                        state = EvaluationState.CORRECT,
                        reason = match,
                        heardText = hyp.text,
                        similarity = 1f,
                        pronunciationScore = pronunciationScorer.score(answer.joinToString(" "), hyp.text),
                    )
                }
                bestSimilarity = max(bestSimilarity, characterSimilarity(tokens.joinToString(" "), answer.joinToString(" ")))
            }
        }

        val top = heard.first().first
        val confidence = top.confidence
        if (confidence != null && confidence < UNCLEAR_CONFIDENCE_THRESHOLD) {
            // We heard *something* but the recognizer isn't sure what – don't call it wrong.
            return EvaluationResult(EvaluationState.UNCLEAR, EvaluationReason.LOW_CONFIDENCE, top.text, bestSimilarity)
        }
        val reason = if (bestSimilarity >= NEAR_MISS_SIMILARITY) EvaluationReason.NEAR_MISS else EvaluationReason.MISMATCH
        return EvaluationResult(EvaluationState.RETRY, reason, top.text, bestSimilarity)
    }

    private fun matchKind(
        heard: List<String>,
        answer: List<String>,
        activity: ActivityType,
        difficulty: Difficulty,
    ): EvaluationReason? {
        if (heard == answer) return EvaluationReason.EXACT_MATCH

        // Answer inside a short carrier phrase: "it is a lion", "this is red".
        if (heard.size <= answer.size + MAX_CARRIER_WORDS && containsSublist(heard, answer)) {
            return EvaluationReason.CONTAINED_MATCH
        }

        // Multi-word answers (sentences, rhyme lines): word-level similarity.
        val isSentenceLike = answer.size >= 3 ||
            activity == ActivityType.SPEAK_SENTENCE || activity == ActivityType.RECITE_RHYME
        if (isSentenceLike && answer.size >= 2) {
            val wordSim = 1f - wordEditDistance(heard, answer).toFloat() / max(heard.size, answer.size)
            if (wordSim >= sentenceThreshold(difficulty)) return EvaluationReason.SENTENCE_MATCH
        }
        return null
    }

    companion object {
        /** Below this confidence a non-matching transcript is treated as UNCLEAR rather than wrong. */
        const val UNCLEAR_CONFIDENCE_THRESHOLD = 0.35f
        /** Minimum word confidence for a match produced by a grammar-constrained recognizer. */
        const val CONSTRAINED_MATCH_MIN_CONFIDENCE = 0.5f
        /** Character similarity at which a wrong answer is reported as "almost". */
        const val NEAR_MISS_SIMILARITY = 0.6f
        /** Extra words tolerated around a correct short answer. */
        const val MAX_CARRIER_WORDS = 4
        /** Vosk emits this token for speech outside the grammar. */
        const val UNK_TOKEN = "[unk]"

        fun sentenceThreshold(difficulty: Difficulty): Float = when (difficulty) {
            Difficulty.EASY -> 0.6f
            Difficulty.MEDIUM -> 0.75f
            Difficulty.HARD -> 0.85f
        }

        internal fun containsSublist(haystack: List<String>, needle: List<String>): Boolean {
            if (needle.isEmpty() || needle.size > haystack.size) return false
            for (i in 0..haystack.size - needle.size) {
                if (haystack.subList(i, i + needle.size) == needle) return true
            }
            return false
        }

        internal fun characterSimilarity(a: String, b: String): Float {
            if (a.isEmpty() && b.isEmpty()) return 1f
            val maxLen = max(a.length, b.length)
            return 1f - levenshtein(a, b).toFloat() / maxLen
        }

        internal fun levenshtein(a: CharSequence, b: CharSequence): Int {
            var prev = IntArray(b.length + 1) { it }
            var cur = IntArray(b.length + 1)
            for (i in 1..a.length) {
                cur[0] = i
                for (j in 1..b.length) {
                    val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                    cur[j] = min(min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
                }
                val t = prev; prev = cur; cur = t
            }
            return prev[b.length]
        }

        internal fun wordEditDistance(a: List<String>, b: List<String>): Int {
            var prev = IntArray(b.size + 1) { it }
            var cur = IntArray(b.size + 1)
            for (i in 1..a.size) {
                cur[0] = i
                for (j in 1..b.size) {
                    // Treat near-identical words (one typo in a long word) as equal: recognizers
                    // often confuse inflections ("sheeps"/"sheep").
                    val same = a[i - 1] == b[j - 1] ||
                        (min(a[i - 1].length, b[j - 1].length) >= 4 && levenshtein(a[i - 1], b[j - 1]) <= 1)
                    cur[j] = min(min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + if (same) 0 else 1)
                }
                val t = prev; prev = cur; cur = t
            }
            return prev[b.size]
        }
    }
}

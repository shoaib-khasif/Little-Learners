package com.bsg.littlelearners.domain.engine

import com.bsg.littlelearners.domain.model.ActivityType
import com.bsg.littlelearners.domain.model.Difficulty
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AnswerEvaluatorTest {

    private val evaluator = AnswerEvaluator()
    private fun speak(text: String, conf: Float? = null, constrained: Boolean = false) = listOf(SpeechHypothesis(text, conf, constrained))

    // ------------------------------------------------------------------ English

    @Test fun `exact english answer is correct`() {
        val r = evaluator.evaluateSpeech(speak("Lion"), listOf("Lion"))
        assertEquals(EvaluationState.CORRECT, r.state)
        assertEquals(EvaluationReason.EXACT_MATCH, r.reason)
    }

    @Test fun `answer inside a short carrier phrase is correct`() {
        val r = evaluator.evaluateSpeech(speak("it is a lion"), listOf("Lion"))
        assertEquals(EvaluationState.CORRECT, r.state)
        assertEquals(EvaluationReason.CONTAINED_MATCH, r.reason)
    }

    @Test fun `alternative accepted answers are correct`() {
        assertEquals(EvaluationState.CORRECT, evaluator.evaluateSpeech(speak("mommy"), listOf("Mother", "mom", "mommy")).state)
    }

    @Test fun `spoken number word matches digit answer`() {
        assertEquals(EvaluationState.CORRECT, evaluator.evaluateSpeech(speak("twenty three"), listOf("23")).state)
        assertEquals(EvaluationState.CORRECT, evaluator.evaluateSpeech(speak("seven"), listOf("7")).state)
    }

    @Test fun `any hypothesis in the n-best list can match`() {
        val hyps = listOf(SpeechHypothesis("bear"), SpeechHypothesis("pear"))
        assertEquals(EvaluationState.CORRECT, evaluator.evaluateSpeech(hyps, listOf("pear")).state)
    }

    @Test fun `confident wrong answer is RETRY not UNCLEAR`() {
        val r = evaluator.evaluateSpeech(speak("dog", conf = 0.9f), listOf("cat"))
        assertEquals(EvaluationState.RETRY, r.state)
        assertEquals(EvaluationReason.MISMATCH, r.reason)
    }

    @Test fun `close wrong answer is reported as a near miss`() {
        val r = evaluator.evaluateSpeech(speak("elefant"), listOf("elephant"))
        assertEquals(EvaluationState.RETRY, r.state)
        assertEquals(EvaluationReason.NEAR_MISS, r.reason)
    }

    @Test fun `silence is UNCLEAR`() {
        assertEquals(EvaluationReason.NO_SPEECH, evaluator.evaluateSpeech(emptyList(), listOf("cat")).reason)
        assertEquals(EvaluationState.UNCLEAR, evaluator.evaluateSpeech(speak("   "), listOf("cat")).state)
    }

    @Test fun `vosk unk token alone is UNCLEAR`() {
        assertEquals(EvaluationState.UNCLEAR, evaluator.evaluateSpeech(speak("[unk]", constrained = true), listOf("cat")).state)
    }

    @Test fun `low confidence non match is UNCLEAR so the child is not penalised`() {
        val r = evaluator.evaluateSpeech(speak("dog", conf = 0.2f), listOf("cat"))
        assertEquals(EvaluationState.UNCLEAR, r.state)
        assertEquals(EvaluationReason.LOW_CONFIDENCE, r.reason)
    }

    @Test fun `low confidence match from an unconstrained engine is still accepted`() {
        assertEquals(EvaluationState.CORRECT, evaluator.evaluateSpeech(speak("cat", conf = 0.2f), listOf("cat")).state)
    }

    @Test fun `low confidence match from a grammar constrained engine is UNCLEAR`() {
        assertEquals(EvaluationState.UNCLEAR, evaluator.evaluateSpeech(speak("cat", conf = 0.3f, constrained = true), listOf("cat")).state)
        assertEquals(EvaluationState.CORRECT, evaluator.evaluateSpeech(speak("cat", conf = 0.9f, constrained = true), listOf("cat")).state)
    }

    @Test fun `sentences are matched at word level depending on difficulty`() {
        val answer = listOf("Twinkle twinkle little star")
        val heard = speak("twinkle twinkle star")
        assertEquals(EvaluationState.CORRECT, evaluator.evaluateSpeech(heard, answer, ActivityType.RECITE_RHYME, Difficulty.EASY).state)
        assertEquals(EvaluationState.RETRY, evaluator.evaluateSpeech(heard, answer, ActivityType.RECITE_RHYME, Difficulty.HARD).state)
    }

    @Test fun `long rambling transcript containing the answer is not accepted`() {
        val r = evaluator.evaluateSpeech(speak("i do not know maybe it is a dog or a lion or a cat"), listOf("lion"))
        assertEquals(EvaluationState.RETRY, r.state)
    }

    @Test fun `transcript matching never invents a pronunciation score`() {
        assertNull(evaluator.evaluateSpeech(speak("lion"), listOf("lion")).pronunciationScore)
    }

    // ------------------------------------------------------------------ Urdu

    @Test fun `urdu exact answer is correct`() {
        assertEquals(EvaluationState.CORRECT, evaluator.evaluateSpeech(speak("شیر"), listOf("شیر")).state)
    }

    @Test fun `urdu answer with arabic code points and diacritics is correct`() {
        assertEquals(EvaluationState.CORRECT, evaluator.evaluateSpeech(speak("سُرْخ"), listOf("سرخ")).state)
        assertEquals(EvaluationState.CORRECT, evaluator.evaluateSpeech(speak("نيلا"), listOf("نیلا")).state)
        assertEquals(EvaluationState.CORRECT, evaluator.evaluateSpeech(speak("كتا"), listOf("کتا")).state)
    }

    @Test fun `urdu number words match digits`() {
        assertEquals(EvaluationState.CORRECT, evaluator.evaluateSpeech(speak("پانچ"), listOf("5")).state)
        assertEquals(EvaluationState.CORRECT, evaluator.evaluateSpeech(speak("۵"), listOf("5")).state)
        assertEquals(EvaluationState.CORRECT, evaluator.evaluateSpeech(speak("اکیس"), listOf("21")).state)
    }

    @Test fun `urdu sentence with full stop matches`() {
        assertEquals(
            EvaluationState.CORRECT,
            evaluator.evaluateSpeech(speak("بلی پیاری ہے"), listOf("بلی پیاری ہے۔"), ActivityType.SPEAK_SENTENCE).state,
        )
    }

    @Test fun `wrong urdu word is RETRY`() {
        assertEquals(EvaluationState.RETRY, evaluator.evaluateSpeech(speak("بلی"), listOf("کتا")).state)
    }

    @Test fun `urdu alternatives are accepted`() {
        assertEquals(EvaluationState.CORRECT, evaluator.evaluateSpeech(speak("ماں"), listOf("امی", "ماں", "امّی")).state)
    }

    // ------------------------------------------------------------------ tap

    @Test fun `tapping the correct option is correct and a wrong option is retry`() {
        assertEquals(EvaluationState.CORRECT, evaluator.evaluateSelection("c:1", "c:1").state)
        val wrong = evaluator.evaluateSelection("c:2", "c:1")
        assertEquals(EvaluationState.RETRY, wrong.state)
        assertEquals(EvaluationReason.WRONG_OPTION, wrong.reason)
    }
}

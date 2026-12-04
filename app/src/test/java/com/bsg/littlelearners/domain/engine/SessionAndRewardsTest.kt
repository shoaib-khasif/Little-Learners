package com.bsg.littlelearners.domain.engine

import com.bsg.littlelearners.TestData
import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.model.SessionRequest
import com.bsg.littlelearners.domain.model.SessionSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SessionEngineTest {

    private fun engine(n: Int = 5) = SessionEngine(
        QuestionGenerator(Random(1)).generate(
            SessionRequest("animals", AppLanguage.EN, size = SessionSize.FIVE), TestData.simpleCategory(), TestData.simpleItems(),
        ).take(n)
    )

    private val correct = EvaluationResult(EvaluationState.CORRECT, EvaluationReason.EXACT_MATCH)
    private val wrong = EvaluationResult(EvaluationState.RETRY, EvaluationReason.MISMATCH)
    private val near = EvaluationResult(EvaluationState.RETRY, EvaluationReason.NEAR_MISS)
    private val unclear = EvaluationResult(EvaluationState.UNCLEAR, EvaluationReason.NO_SPEECH)

    @Test fun `correct first try`() {
        val e = engine()
        assertEquals(AnswerStep.Correct(firstTry = true), e.submit(correct))
        assertTrue(e.isCurrentResolved)
    }

    @Test fun `wrong answers count down attempts then reveal`() {
        val e = engine()
        assertEquals(AnswerStep.TryAgain(2, nearMiss = false), e.submit(wrong))
        assertEquals(AnswerStep.TryAgain(1, nearMiss = true), e.submit(near))
        assertEquals(AnswerStep.Revealed, e.submit(wrong))
        e.next()
        val s = e.summary()
        assertEquals(1, s.revealed)
        assertEquals(3, s.retryCount)
        assertEquals(setOf(e.questions[0].itemKey), s.missedItemKeys)
    }

    @Test fun `unclear audio never uses up an attempt`() {
        val e = engine()
        repeat(10) { e.submit(unclear) }
        assertFalse(e.isCurrentResolved)
        assertEquals(AnswerStep.Correct(firstTry = true), e.submit(correct))
        e.next()
        assertEquals(10, e.summary().unclearCount)
    }

    @Test fun `repeated unclear results suggest tapping`() {
        val e = engine()
        assertEquals(AnswerStep.Unclear(1, suggestTapFallback = false), e.submit(unclear))
        assertEquals(AnswerStep.Unclear(2, suggestTapFallback = true), e.submit(unclear))
    }

    @Test fun `correct after a retry is recorded as such`() {
        val e = engine()
        e.submit(wrong)
        assertEquals(AnswerStep.Correct(firstTry = false), e.submit(correct))
        e.next()
        assertEquals(QuestionOutcome.CORRECT_AFTER_RETRY, e.summary().records.single().outcome)
    }

    @Test fun `next without answering records a skip and the session completes`() {
        val e = engine(2)
        assertFalse(e.next())
        assertTrue(e.next())
        assertTrue(e.isComplete)
        val s = e.summary()
        assertEquals(2, s.skipped)
        assertEquals(0, s.attempted)
    }

    @Test fun `streaks are tracked`() {
        val e = engine(5)
        repeat(3) { e.submit(correct); e.next() }
        e.submit(wrong)
        assertEquals(3, e.bestStreak)
        assertEquals(0, e.currentStreak)
    }

    @Test(expected = IllegalStateException::class)
    fun `answering a resolved question is rejected`() {
        val e = engine()
        e.submit(correct)
        e.submit(correct)
    }
}

class RewardsTest {

    private fun summary(vararg outcomes: QuestionOutcome, bestStreak: Int = 0): SessionSummary {
        val q = QuestionGenerator(Random(1)).generate(
            SessionRequest("animals", AppLanguage.EN, size = SessionSize.FIVE), TestData.simpleCategory(), TestData.simpleItems(),
        ).first()
        val records = outcomes.map { QuestionRecord(q, it, 1, 0) }
        return SessionSummary(
            total = outcomes.size,
            attempted = outcomes.count { it != QuestionOutcome.SKIPPED },
            correct = outcomes.count { it == QuestionOutcome.CORRECT_FIRST_TRY || it == QuestionOutcome.CORRECT_AFTER_RETRY },
            correctFirstTry = outcomes.count { it == QuestionOutcome.CORRECT_FIRST_TRY },
            revealed = outcomes.count { it == QuestionOutcome.REVEALED },
            skipped = outcomes.count { it == QuestionOutcome.SKIPPED },
            retryCount = 0, unclearCount = 0, bestStreak = bestStreak, records = records,
        )
    }

    @Test fun `all correct first time earns three stars`() {
        assertEquals(3, RewardsCalculator.starsFor(summary(*Array(5) { QuestionOutcome.CORRECT_FIRST_TRY })))
    }

    @Test fun `mixed results earn two stars`() {
        val s = summary(QuestionOutcome.CORRECT_FIRST_TRY, QuestionOutcome.CORRECT_FIRST_TRY, QuestionOutcome.CORRECT_AFTER_RETRY, QuestionOutcome.REVEALED)
        assertEquals(2, RewardsCalculator.starsFor(s))
    }

    @Test fun `finishing a session always earns at least one star`() {
        assertEquals(1, RewardsCalculator.starsFor(summary(*Array(5) { QuestionOutcome.REVEALED })))
    }

    @Test fun `a session with nothing attempted earns nothing`() {
        assertEquals(0, RewardsCalculator.starsFor(summary(QuestionOutcome.SKIPPED, QuestionOutcome.SKIPPED)))
    }

    @Test fun `mastery is bounded`() {
        assertEquals(0f, RewardsCalculator.mastery(0, 0))
        assertEquals(1f, RewardsCalculator.mastery(12, 10))
        assertEquals(0.5f, RewardsCalculator.mastery(5, 10))
    }

    private val stats = ProfileStats(
        sessionsCompleted = 1, totalStars = 12, categoriesPlayed = setOf("animals"), languagesPlayed = setOf("en"),
        voiceCorrectAnswers = 0, categoryMastery = mapOf("animals" to 0.9f), categoryBestStars = mapOf("animals" to 2),
    )

    @Test fun `achievements unlock from stats and the session`() {
        val categories = TestData.categories().map { it.first }
        val defs = AchievementCatalog.all(categories)
        val unlocked = AchievementEvaluator.newlyUnlocked(
            defs, emptySet(), stats,
            summary(*Array(5) { QuestionOutcome.CORRECT_FIRST_TRY }, bestStreak = 5),
        ).map { it.id }.toSet()
        assertTrue("first_session" in unlocked)
        assertTrue("perfect_session" in unlocked)
        assertTrue("streak_5" in unlocked)
        assertTrue("stars_10" in unlocked)
        assertTrue("sticker_animals" in unlocked)
        assertTrue("trophy_animals" in unlocked)
        assertFalse("stars_25" in unlocked)
        assertFalse("bilingual" in unlocked)
    }

    @Test fun `already unlocked achievements are not unlocked again`() {
        val defs = AchievementCatalog.badges
        val again = AchievementEvaluator.newlyUnlocked(defs, setOf("first_session"), stats, summary(QuestionOutcome.CORRECT_FIRST_TRY))
        assertFalse(again.any { it.id == "first_session" })
    }

    @Test fun `catalog has a sticker and trophy for every category`() {
        val categories = TestData.categories().map { it.first }
        val defs = AchievementCatalog.all(categories)
        assertEquals(21, defs.count { it.type == AchievementType.STICKER })
        assertEquals(21, defs.count { it.type == AchievementType.TROPHY })
        assertEquals(defs.size, defs.map { it.id }.toSet().size)
    }

    @Test fun `feedback is always encouraging`() {
        val provider = FeedbackProvider(Random(3))
        listOf(AnswerStep.Correct(true), AnswerStep.TryAgain(1, false), AnswerStep.Unclear(1, false), AnswerStep.Revealed).forEach { step ->
            AppLanguage.entries.forEach { lang ->
                val text = provider.forStep(step, lang, "Lion").message.lowercase()
                assertFalse(text.contains("wrong"))
                assertFalse(text.contains("غلط"))
            }
        }
    }
}

package com.bsg.littlelearners.domain.engine

import com.bsg.littlelearners.TestData
import com.bsg.littlelearners.domain.model.ActivityType
import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.model.Difficulty
import com.bsg.littlelearners.domain.model.InputMode
import com.bsg.littlelearners.domain.model.NumberRange
import com.bsg.littlelearners.domain.model.SessionMode
import com.bsg.littlelearners.domain.model.SessionRequest
import com.bsg.littlelearners.domain.model.SessionSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class QuestionGeneratorTest {

    private val generator = QuestionGenerator(Random(42))

    private fun request(
        size: SessionSize = SessionSize.FIVE,
        language: AppLanguage = AppLanguage.EN,
        voice: Boolean = true,
        audio: Boolean = true,
        difficulty: Difficulty = Difficulty.EASY,
        range: NumberRange = NumberRange.ONE_TO_TEN,
        mode: SessionMode = SessionMode.PRACTICE,
        revision: Set<String> = emptySet(),
        categoryId: String = "animals",
    ) = SessionRequest(categoryId, language, difficulty, size, range, mode, revision, voice, audio)

    @Test fun `generates the requested number of questions for 5 10 and 20`() {
        val category = TestData.simpleCategory()
        SessionSize.entries.forEach { size ->
            assertEquals(size.count, generator.generate(request(size), category, TestData.simpleItems()).size)
        }
    }

    @Test fun `no item repeats until the pool is exhausted and never twice in a row`() {
        val items = TestData.simpleItems()
        val questions = generator.generate(request(SessionSize.TWENTY), TestData.simpleCategory(), items)
        assertEquals(items.size, questions.take(items.size).map { it.itemKey }.toSet().size)
        questions.zipWithNext().forEach { (a, b) -> assertNotEquals(a.itemKey, b.itemKey) }
    }

    @Test fun `repeated items get a different activity where possible`() {
        val items = TestData.simpleItems().take(4)
        val questions = generator.generate(request(SessionSize.FIVE), TestData.simpleCategory(), items)
        val repeated = questions.groupBy { it.itemKey }.filterValues { it.size > 1 }
        repeated.values.forEach { qs -> assertEquals(qs.size, qs.map { it.activity }.toSet().size) }
    }

    @Test fun `options always contain the correct answer exactly once and are distinct`() {
        repeat(20) {
            generator.generate(request(SessionSize.TEN, difficulty = Difficulty.MEDIUM), TestData.simpleCategory(), TestData.simpleItems()).forEach { q ->
                assertEquals(1, q.options.count { it.id == q.correctOptionId })
                assertEquals(q.options.size, q.options.map { AnswerNormalizer.normalize(it.label) }.toSet().size)
                assertEquals(QuestionGenerator.optionCount(Difficulty.MEDIUM), q.options.size)
            }
        }
    }

    @Test fun `prompt and visual never reveal the answer for recall activities`() {
        repeat(20) {
            generator.generate(request(SessionSize.TEN), TestData.simpleCategory(), TestData.simpleItems()).forEach { q ->
                if (q.activity == ActivityType.IDENTIFY_IMAGE || q.activity == ActivityType.SPEAK_ANSWER) {
                    assertFalse(q.instruction.contains(q.correctAnswer, ignoreCase = true))
                    assertFalse(q.visual?.text?.equals(q.correctAnswer, ignoreCase = true) == true)
                }
            }
        }
    }

    @Test fun `voice activities fall back to tap when speech is unavailable`() {
        val questions = generator.generate(request(SessionSize.TWENTY, voice = false), TestData.simpleCategory(), TestData.simpleItems())
        assertTrue(questions.all { it.inputMode == InputMode.TAP })
        assertTrue(questions.none { it.activity == ActivityType.SPEAK_ANSWER })
    }

    @Test fun `voice questions keep tap options as a fallback`() {
        val questions = generator.generate(request(SessionSize.TWENTY), TestData.simpleCategory(activities = listOf(ActivityType.SPEAK_ANSWER)), TestData.simpleItems())
        assertTrue(questions.all { it.inputMode == InputMode.VOICE && it.options.size >= 3 })
    }

    @Test fun `urdu sessions use urdu answers`() {
        val questions = generator.generate(request(language = AppLanguage.UR), TestData.simpleCategory(), TestData.simpleItems())
        val urdu = TestData.simpleItems().map { it.answer.ur }.toSet()
        assertTrue(questions.all { it.correctAnswer in urdu && it.language == AppLanguage.UR })
    }

    @Test fun `revision mode only asks previously missed items`() {
        val keys = setOf("c:100", "c:102")
        val questions = generator.generate(request(SessionSize.FIVE, mode = SessionMode.REVISION, revision = keys), TestData.simpleCategory(), TestData.simpleItems())
        assertTrue(questions.all { it.itemKey in keys })
    }

    @Test fun `number sessions respect every preset and a custom range`() {
        val numbers = TestData.categories().first { it.first.isNumberGenerator }.first
        (NumberRange.PRESETS + NumberRange(37, 44)).forEach { range ->
            val questions = generator.generate(request(SessionSize.TWENTY, range = range, categoryId = numbers.id), numbers, emptyList())
            assertEquals(20, questions.size)
            questions.forEach { q ->
                val n = q.itemKey.removePrefix("n:").toInt()
                assertTrue("$n not in $range", n in range.min..range.max)
            }
        }
    }

    @Test fun `hard number distractors are close to the answer`() {
        val (options, correct) = generator.numberOptions(50, 4, Difficulty.HARD, 1, 100)
        val value = correct.removePrefix("n:").toInt()
        assertTrue(options.all { kotlin.math.abs(it.label.toInt() - value) <= 4 })
    }

    @Test fun `counting questions show exactly the counted number of objects`() {
        val (category, items) = TestData.categories().first { it.first.id == "counting_objects" }
        generator.generate(request(SessionSize.TEN, categoryId = category.id), category, items).forEach { q ->
            assertEquals(ActivityType.COUNT_OBJECTS, q.activity)
            assertEquals(q.correctAnswer.toInt(), q.visual?.count)
        }
    }

    @Test fun `listen and find questions hide the visual`() {
        val q = generator.generate(request(SessionSize.TWENTY), TestData.simpleCategory(activities = listOf(ActivityType.IDENTIFY_SOUND)), TestData.simpleItems())
        assertTrue(q.all { it.visual == null && it.options.all { o -> o.visual != null } })
    }

    @Test fun `without audio listen activities become picture questions`() {
        val q = generator.generate(request(SessionSize.TEN, audio = false), TestData.simpleCategory(activities = listOf(ActivityType.IDENTIFY_SOUND)), TestData.simpleItems())
        assertTrue(q.none { it.activity == ActivityType.IDENTIFY_SOUND })
    }

    @Test fun `empty content produces an empty session rather than fake questions`() {
        assertTrue(generator.generate(request(), TestData.simpleCategory(), emptyList()).isEmpty())
    }

    @Test fun `random mix draws from several categories without repeating items`() {
        val questions = generator.generateMixed(request(SessionSize.TWENTY), TestData.categories())
        assertEquals(20, questions.size)
        assertEquals(20, questions.map { it.categoryId + it.itemKey }.toSet().size)
        assertTrue(questions.map { it.categoryId }.toSet().size > 3)
    }

    // ------------------------------------------------------------------ the real bundled content

    @Test fun `bundled content has all 21 categories`() {
        assertEquals(21, TestData.content.categories.size)
    }

    @Test fun `every bundled category generates full sessions in each supported language with and without voice`() {
        TestData.categories().forEach { (category, items) ->
            val languages = category.fixedLanguage?.let { listOf(it) } ?: AppLanguage.entries
            languages.forEach { language ->
                listOf(true, false).forEach { voice ->
                    val questions = generator.generate(
                        request(SessionSize.TEN, language = language, voice = voice, categoryId = category.id), category, items,
                    )
                    assertEquals("${category.id}/$language/voice=$voice", 10, questions.size)
                    questions.forEach { q ->
                        assertTrue("${category.id}: no options", q.options.size >= 2)
                        assertEquals("${category.id}: correct option", 1, q.options.count { it.id == q.correctOptionId })
                        assertTrue("${category.id}: no accepted answers", q.acceptedAnswers.isNotEmpty())
                        assertTrue("${category.id}: blank instruction", q.instruction.isNotBlank())
                    }
                }
            }
        }
    }
}

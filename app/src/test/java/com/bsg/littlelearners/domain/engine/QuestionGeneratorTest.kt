package com.bsg.littlelearners.domain.engine

import com.bsg.littlelearners.TestData
import com.bsg.littlelearners.domain.model.ActivityType
import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.model.Category
import com.bsg.littlelearners.domain.model.CategoryGroup
import com.bsg.littlelearners.domain.model.ContentItem
import com.bsg.littlelearners.domain.model.Difficulty
import com.bsg.littlelearners.domain.model.InputMode
import com.bsg.littlelearners.domain.model.LocalizedText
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

    @Test fun `numbers without audio count objects instead of a trivial same-digit match`() {
        val numbers = TestData.categories().first { it.first.isNumberGenerator }.first
        val questions = generator.generate(
            request(SessionSize.TWENTY, audio = false, categoryId = numbers.id, range = NumberRange.ONE_TO_TEN), numbers, emptyList(),
        )
        // Within 1-10 COUNT_OBJECTS is always a valid substitute, so the digit should never be shown
        // as the question and then repeated, unchanged, among the tap options.
        assertTrue(questions.none { it.activity == ActivityType.IDENTIFY_IMAGE })
        assertTrue(questions.any { it.activity == ActivityType.COUNT_OBJECTS })
        questions.filter { it.activity == ActivityType.COUNT_OBJECTS }.forEach { q ->
            assertEquals(q.correctAnswer.toInt(), q.visual?.count)
            assertEquals(q.correctAnswer, q.visual?.count?.toString())
            assertTrue(q.visual?.text == null)
        }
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

    // ------------------------------------------------------------------ PRONOUNCE_LETTER (hear + tap, no speaking)

    private fun letterCategory(language: AppLanguage?) = Category(
        id = "letters", group = CategoryGroup.FOUNDATIONAL, title = LocalizedText("Letters", "حروف"),
        description = LocalizedText("", ""), emoji = "🔤", colorHex = "#FF7043", displayOrder = 1,
        fixedLanguage = language, generator = null, activities = listOf(ActivityType.PRONOUNCE_LETTER),
        prompt = LocalizedText("Which letter is this?", "یہ کون سا حرف ہے؟"),
    )

    /** B/D/P are grouped as commonly confused in CONFUSABLE_EN; M and H are not. */
    private fun englishLetterItems() = listOf("B", "D", "P", "M", "H").mapIndexed { i, letter ->
        ContentItem(id = (i + 1).toLong(), categoryId = "letters", answer = LocalizedText(letter, letter), emoji = "🍎", displayEn = letter, displayUr = letter)
    }

    /** Urdu items where the glyph (displayUr) and the letter's spoken name (answer) deliberately differ. */
    private fun urduLetterItems() = listOf(
        "ب" to "بے", "پ" to "پے", "ت" to "تے", "م" to "میم", "و" to "واؤ",
    ).mapIndexed { i, (glyph, name) ->
        ContentItem(id = (i + 1).toLong(), categoryId = "letters", answer = LocalizedText(name, name), displayEn = glyph, displayUr = glyph)
    }

    @Test fun `pronounce-letter questions never show the character and never require speaking`() {
        val questions = generator.generate(request(SessionSize.FIVE, categoryId = "letters"), letterCategory(AppLanguage.EN), englishLetterItems())
        assertTrue(questions.all { it.visual == null })
        assertTrue(questions.all { it.inputMode == InputMode.TAP })
        assertTrue(questions.all { it.activity == ActivityType.PRONOUNCE_LETTER })
    }

    @Test fun `pronounce-letter stays tap-only even when voice recognition is available`() {
        val questions = generator.generate(request(SessionSize.FIVE, categoryId = "letters", voice = true), letterCategory(AppLanguage.EN), englishLetterItems())
        assertTrue(questions.all { it.inputMode == InputMode.TAP })
    }

    @Test fun `pronounce-letter options show the letter text, not an emoji picture`() {
        val questions = generator.generate(request(SessionSize.FIVE, categoryId = "letters"), letterCategory(AppLanguage.EN), englishLetterItems())
        questions.forEach { q ->
            assertTrue(q.options.all { it.visual == null })
            assertTrue(q.options.all { it.label in listOf("B", "D", "P", "M", "H") })
        }
    }

    @Test fun `urdu letter options show the glyph, not the letter's spoken name`() {
        val items = urduLetterItems()
        val questions = generator.generate(request(SessionSize.TWENTY, categoryId = "letters"), letterCategory(AppLanguage.UR), items)
        questions.forEach { q ->
            val glyph = items.first { it.key == q.correctOptionId }.display(AppLanguage.UR)
            assertTrue(q.options.any { it.id == q.correctOptionId && it.label == glyph })
            // speakText (what the speaker icon reads aloud) is the letter's NAME, not the bare glyph.
            assertNotEquals(glyph, q.speakText)
        }
    }

    @Test fun `hard difficulty prefers a commonly confused letter as a distractor`() {
        val items = englishLetterItems()
        val b = items.first { it.answer.en == "B" }
        val (options, _) = generator.letterOptions(b, items, AppLanguage.EN, count = 3, difficulty = Difficulty.HARD)
        val distractorLabels = options.filter { it.id != b.key }.map { it.label }
        assertTrue(distractorLabels.containsAll(listOf("D", "P")))
    }

    @Test fun `easy difficulty still produces valid distinct options without forcing confusable letters`() {
        val items = englishLetterItems()
        val b = items.first { it.answer.en == "B" }
        repeat(20) {
            val (options, correct) = generator.letterOptions(b, items, AppLanguage.EN, count = 3, difficulty = Difficulty.EASY)
            assertEquals(3, options.size)
            assertEquals(1, options.count { it.id == correct })
        }
    }

    @Test fun `without any audio, pronounce-letter falls back to showing the glyph instead of a blank card`() {
        val questions = generator.generate(
            request(SessionSize.FIVE, categoryId = "letters", audio = false), letterCategory(AppLanguage.EN), englishLetterItems(),
        )
        assertTrue(questions.all { it.activity == ActivityType.IDENTIFY_IMAGE })
        assertTrue(questions.all { it.visual?.text != null })
    }
}

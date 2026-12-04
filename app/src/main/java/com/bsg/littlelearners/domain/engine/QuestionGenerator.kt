package com.bsg.littlelearners.domain.engine

import com.bsg.littlelearners.domain.model.ActivityType
import com.bsg.littlelearners.domain.model.AnswerOption
import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.model.Category
import com.bsg.littlelearners.domain.model.ContentItem
import com.bsg.littlelearners.domain.model.Difficulty
import com.bsg.littlelearners.domain.model.InputMode
import com.bsg.littlelearners.domain.model.LearningQuestion
import com.bsg.littlelearners.domain.model.LocalizedText
import com.bsg.littlelearners.domain.model.NumberRange
import com.bsg.littlelearners.domain.model.QuestionVisual
import com.bsg.littlelearners.domain.model.SessionMode
import com.bsg.littlelearners.domain.model.SessionRequest
import kotlin.math.abs
import kotlin.random.Random

/**
 * Generates sessions for ANY category from its configuration + bundled items. There is no
 * per-category code path: categories differ only in data (activities list, prompts, item fields).
 *
 * Guarantees:
 *  - Questions never reveal the answer, except repetition activities (listen & repeat, rhymes,
 *    sentences) whose purpose is to model the answer.
 *  - No item repeats until every item in the pool has been used once ("no unnecessary
 *    repetition"); when the session is longer than the pool, a repeated item gets a different
 *    activity where possible and never appears twice in a row.
 *  - Voice activities degrade to listen-and-select / tap variants when on-device speech
 *    recognition is not available for the content language.
 */
class QuestionGenerator(private val random: Random = Random.Default) {

    fun generate(request: SessionRequest, category: Category, items: List<ContentItem>): List<LearningQuestion> {
        val language = category.contentLanguage(request.language)
        var pool = itemsFor(category, items, request.numberRange, language)
        if (request.mode == SessionMode.REVISION && request.revisionKeys.isNotEmpty()) {
            pool.filter { it.key in request.revisionKeys }.takeIf { it.isNotEmpty() }?.let { pool = it }
        }
        if (pool.isEmpty()) return emptyList()

        val order = buildOrder(pool, request.size.count)
        val distractorPool = itemsFor(category, items, request.numberRange, language)
        val usedActivities = HashMap<String, MutableSet<ActivityType>>()
        var previous: ActivityType? = null
        return order.mapNotNull { item ->
            val activity = chooseActivity(category, item, language, request.difficulty, usedActivities[item.key].orEmpty(), previous)
                ?: return@mapNotNull null
            usedActivities.getOrPut(item.key) { mutableSetOf() } += activity
            previous = activity
            buildQuestion(category, item, activity, language, distractorPool, request)
        }
    }

    /** Random practice across several categories. */
    fun generateMixed(
        request: SessionRequest,
        sources: List<Pair<Category, List<ContentItem>>>,
    ): List<LearningQuestion> {
        val prepared = sources.mapNotNull { (category, items) ->
            val language = category.contentLanguage(request.language)
            val pool = itemsFor(category, items, NumberRange.ONE_TO_TEN, language)
            if (pool.size >= MIN_POOL_FOR_OPTIONS) Triple(category, language, pool) else null
        }
        if (prepared.isEmpty()) return emptyList()
        val usedKeys = HashSet<String>()
        val result = ArrayList<LearningQuestion>()
        var previousCategory: String? = null
        var guard = 0
        while (result.size < request.size.count && guard++ < request.size.count * 20) {
            val candidates = prepared.filter { it.first.id != previousCategory }.ifEmpty { prepared }
            val (category, language, pool) = candidates.random(random)
            val item = pool.filter { it.key !in usedKeys }.randomOrNull(random) ?: continue
            val activity = chooseActivity(category, item, language, request.difficulty, emptySet(), null) ?: continue
            usedKeys += item.key
            previousCategory = category.id
            result += buildQuestion(category, item, activity, language, pool, request)
        }
        return result
    }

    // ---------------------------------------------------------------- pool & ordering

    internal fun itemsFor(category: Category, items: List<ContentItem>, range: NumberRange, language: AppLanguage): List<ContentItem> =
        if (category.isNumberGenerator) numberItems(category.id, range)
        else items.filter { it.isAvailableIn(language) }

    private fun numberItems(categoryId: String, range: NumberRange): List<ContentItem> =
        (range.min..range.max).map { n ->
            ContentItem(
                id = n.toLong(),
                categoryId = categoryId,
                answer = LocalizedText(n.toString(), n.toString()),
                altEn = listOf(NumberWords.toEnglishWords(n)),
                altUr = listOf(NumberWords.toUrduWords(n)),
                emoji = COUNTING_EMOJI[n % COUNTING_EMOJI.size],
                displayEn = n.toString(),
                displayUr = n.toString(),
                count = n,
                numberValue = n,
            )
        }

    internal fun buildOrder(pool: List<ContentItem>, size: Int): List<ContentItem> {
        val result = ArrayList<ContentItem>(size)
        while (result.size < size) {
            val pass = pool.shuffled(random).toMutableList()
            if (result.isNotEmpty() && pass.size > 1 && pass.first().key == result.last().key) {
                pass.add(pass.removeAt(0))
            }
            result += pass.take(size - result.size)
        }
        return result
    }

    private fun chooseActivity(
        category: Category,
        item: ContentItem,
        language: AppLanguage,
        difficulty: Difficulty,
        usedForItem: Set<ActivityType>,
        previous: ActivityType?,
    ): ActivityType? {
        val applicable = category.activities.filter { isApplicable(it, item, language, difficulty) }
        if (applicable.isEmpty()) return null
        val fresh = applicable.filter { it !in usedForItem }.ifEmpty { applicable }
        val varied = fresh.filter { it != previous }.ifEmpty { fresh }
        return varied.random(random)
    }

    internal fun isApplicable(activity: ActivityType, item: ContentItem, language: AppLanguage, difficulty: Difficulty): Boolean =
        when (activity) {
            ActivityType.COUNT_OBJECTS -> item.emoji != null && (item.count ?: 0) in 1..maxCount(difficulty)
            ActivityType.COMPLETE_WORD -> item.question(language)?.contains(BLANK) == true
            ActivityType.PRONOUNCE_LETTER, ActivityType.RECITE_RHYME, ActivityType.SPEAK_SENTENCE -> item.display(language) != null
            ActivityType.IDENTIFY_SOUND -> pictureOf(item, language) != null
            ActivityType.IDENTIFY_IMAGE, ActivityType.SPEAK_ANSWER -> !visualOf(item, language).isEmpty
            ActivityType.LISTEN_REPEAT -> true
        }

    // ---------------------------------------------------------------- question building

    private fun buildQuestion(
        category: Category,
        item: ContentItem,
        requested: ActivityType,
        language: AppLanguage,
        pool: List<ContentItem>,
        request: SessionRequest,
    ): LearningQuestion {
        val answer = item.answer(language)
        val accepted = (listOf(answer) + item.alternatives(language)).filter { it.isNotBlank() }.distinct()
        val optionCount = optionCount(request.difficulty)
        val voice = request.voiceAvailable && requested.usesVoice

        // Resolve the activity actually presented (graceful degradation when voice/audio is missing).
        var activity = requested
        if (requested.usesVoice && !voice) activity = tapFallbackFor(requested, item, language, request.audioAvailable)
        if (activity == ActivityType.IDENTIFY_SOUND && !request.audioAvailable) activity = ActivityType.IDENTIFY_IMAGE
        // No speaker available at all: fall back to showing the glyph so the child isn't left
        // with a blank card. For English (where the glyph IS the answer) this becomes a simple
        // "find the same letter" match below; for Urdu (glyph != letter name) it becomes a real
        // glyph -> name matching exercise.
        if (activity == ActivityType.PRONOUNCE_LETTER && !request.audioAvailable) activity = ActivityType.IDENTIFY_IMAGE

        // A picture question whose picture IS the answer text ("A" -> options "A","B") would be a
        // giveaway. Turn it into hear-and-find when audio exists. Without audio, numbers have a much
        // better tap-only alternative (count the objects) than a trivial "find the identical digit"
        // match, so prefer that; only fall back to the trivial match when nothing else applies.
        var matching = false
        val visualText = visualOf(item, language).text
        if (activity == ActivityType.IDENTIFY_IMAGE && visualText != null && sameText(visualText, answer)) {
            activity = when {
                request.audioAvailable -> ActivityType.IDENTIFY_SOUND
                category.isNumberGenerator && isApplicable(ActivityType.COUNT_OBJECTS, item, language, request.difficulty) -> ActivityType.COUNT_OBJECTS
                else -> { matching = true; activity }
            }
        }

        val inputMode = if (voice && activity == requested) InputMode.VOICE else InputMode.TAP
        val instruction = when {
            matching -> INSTR_MATCH[language]
            activity == ActivityType.IDENTIFY_IMAGE || activity == ActivityType.SPEAK_ANSWER ->
                category.prompt[language].ifBlank { INSTRUCTIONS.getValue(activity)[language] }
            else -> INSTRUCTIONS.getValue(activity)[language]
        }

        // Cloze fallback for spoken sentences/rhymes: hide the last word.
        if ((requested == ActivityType.RECITE_RHYME || requested == ActivityType.SPEAK_SENTENCE) && inputMode == InputMode.TAP &&
            activity == ActivityType.COMPLETE_WORD
        ) {
            return lineClozeQuestion(category, item, language, pool, optionCount)
        }

        val (options, correctId) = when (activity) {
            ActivityType.COUNT_OBJECTS -> numberOptions(item.count ?: 1, optionCount, request.difficulty, 1, maxCount(request.difficulty))
            ActivityType.IDENTIFY_SOUND -> pictureOptions(item, pool, language, optionCount)
            ActivityType.PRONOUNCE_LETTER -> letterOptions(item, pool, language, optionCount, request.difficulty)
            else -> if (category.isNumberGenerator) numberOptions(item.numberValue ?: 0, optionCount, request.difficulty, request.numberRange.min, request.numberRange.max)
            else labelOptions(item, pool, language, optionCount)
        }

        val visual: QuestionVisual? = when (activity) {
            ActivityType.IDENTIFY_SOUND, ActivityType.PRONOUNCE_LETTER -> null
            ActivityType.COUNT_OBJECTS -> QuestionVisual(emoji = item.emoji, count = item.count ?: 1)
            ActivityType.COMPLETE_WORD -> item.emoji?.let { QuestionVisual(emoji = it) }
            ActivityType.LISTEN_REPEAT -> visualOf(item, language).let { v -> if (v.text == null) v.copy(text = answer) else v }
            else -> visualOf(item, language)
        }

        val stimulusIsAnswer = activity in setOf(
            ActivityType.IDENTIFY_SOUND, ActivityType.LISTEN_REPEAT, ActivityType.PRONOUNCE_LETTER,
            ActivityType.RECITE_RHYME, ActivityType.SPEAK_SENTENCE,
        )
        val speakText = if (stimulusIsAnswer) answer else listOfNotNull(instruction, item.question(language)?.replace(BLANK, "…")).joinToString(" ")

        return LearningQuestion(
            itemKey = item.key,
            categoryId = category.id,
            activity = activity,
            inputMode = inputMode,
            language = language,
            instruction = instruction,
            visual = visual,
            clozeText = if (activity == ActivityType.COMPLETE_WORD) item.question(language) else null,
            speakText = speakText,
            correctAnswer = if (activity == ActivityType.COUNT_OBJECTS) (item.count ?: 1).toString() else answer,
            acceptedAnswers = if (activity == ActivityType.COUNT_OBJECTS) countAccepted(item.count ?: 1) else accepted,
            options = options,
            correctOptionId = correctId,
            audioAsset = item.audio(language),
        )
    }

    private fun tapFallbackFor(activity: ActivityType, item: ContentItem, language: AppLanguage, audio: Boolean): ActivityType = when (activity) {
        ActivityType.SPEAK_ANSWER -> ActivityType.IDENTIFY_IMAGE
        ActivityType.COUNT_OBJECTS -> ActivityType.COUNT_OBJECTS
        ActivityType.LISTEN_REPEAT, ActivityType.PRONOUNCE_LETTER ->
            if (audio && pictureOf(item, language) != null) ActivityType.IDENTIFY_SOUND else ActivityType.IDENTIFY_IMAGE
        ActivityType.RECITE_RHYME, ActivityType.SPEAK_SENTENCE ->
            if ((item.display(language) ?: item.answer(language)).trim().split(Regex("\\s+")).size >= 2) ActivityType.COMPLETE_WORD
            else ActivityType.IDENTIFY_IMAGE
        else -> activity
    }

    private fun lineClozeQuestion(
        category: Category,
        item: ContentItem,
        language: AppLanguage,
        pool: List<ContentItem>,
        optionCount: Int,
    ): LearningQuestion {
        val line = item.display(language) ?: item.answer(language)
        val words = line.trim().split(Regex("\\s+"))
        val lastWord = words.last().trimEnd { !it.isLetterOrDigit() }
        val cloze = words.dropLast(1).joinToString(" ") + " $BLANK"
        val distractorWords = pool.asSequence()
            .filter { it.key != item.key }
            .mapNotNull { (it.display(language) ?: it.answer(language)).trim().split(Regex("\\s+")).lastOrNull()?.trimEnd { c -> !c.isLetterOrDigit() } }
            .filter { it.isNotBlank() && !sameText(it, lastWord) }
            .distinctBy(AnswerNormalizer::normalize)
            .shuffled(random)
            .take(optionCount - 1)
            .toList()
        val options = (distractorWords.map { AnswerOption(id = "w:$it", label = it) } + AnswerOption(id = OPTION_CORRECT, label = lastWord)).shuffled(random)
        return LearningQuestion(
            itemKey = item.key,
            categoryId = category.id,
            activity = ActivityType.COMPLETE_WORD,
            inputMode = InputMode.TAP,
            language = language,
            instruction = INSTRUCTIONS.getValue(ActivityType.COMPLETE_WORD)[language],
            visual = item.emoji?.let { QuestionVisual(emoji = it) },
            clozeText = cloze,
            speakText = words.dropLast(1).joinToString(" "),
            correctAnswer = lastWord,
            acceptedAnswers = listOf(lastWord),
            options = options,
            correctOptionId = OPTION_CORRECT,
        )
    }

    // ---------------------------------------------------------------- options

    private fun labelOptions(item: ContentItem, pool: List<ContentItem>, language: AppLanguage, count: Int): Pair<List<AnswerOption>, String> {
        val answer = item.answer(language)
        val distractors = pool.asSequence()
            .filter { it.key != item.key && !sameText(it.answer(language), answer) }
            .distinctBy { AnswerNormalizer.normalize(it.answer(language)) }
            .shuffled(random).take(count - 1)
            .map { AnswerOption(id = it.key, label = it.answer(language)) }
            .toList()
        val options = (distractors + AnswerOption(id = item.key, label = answer)).shuffled(random)
        return options to item.key
    }

    /**
     * Options for PRONOUNCE_LETTER (now a hear-it/tap-it activity, never spoken): shows the
     * glyph/display text ([letterGlyph]), not the emoji picture used elsewhere, since the child is
     * matching a sound to a written letter. On MEDIUM/HARD, distractors are preferentially letters
     * that are commonly confused with the answer (shape or sound), per [CONFUSABLE_EN]/[CONFUSABLE_UR];
     * on EASY they are unrelated letters, which is easier to tell apart.
     */
    internal fun letterOptions(item: ContentItem, pool: List<ContentItem>, language: AppLanguage, count: Int, difficulty: Difficulty): Pair<List<AnswerOption>, String> {
        val mineGlyph = letterGlyph(item, language)
        val confusable = if (difficulty == Difficulty.EASY) emptySet() else confusableGroupFor(language)[mineGlyph].orEmpty()
        val candidates = pool.asSequence()
            .filter { it.key != item.key }
            .map { it to letterGlyph(it, language) }
            .filter { (_, glyph) -> !sameText(glyph, mineGlyph) }
            .distinctBy { (_, glyph) -> AnswerNormalizer.normalize(glyph) }
            .toList()
        val preferred = candidates.filter { (_, glyph) -> confusable.any { sameText(it, glyph) } }.shuffled(random)
        val rest = candidates.shuffled(random)
        val chosen = (preferred + rest).distinctBy { it.first.key }.take(count - 1)
        val options = (chosen.map { (c, glyph) -> AnswerOption(id = c.key, label = glyph) } + AnswerOption(id = item.key, label = mineGlyph)).shuffled(random)
        return options to item.key
    }

    /** The written letter: its display glyph (e.g. "A", "ب"), falling back to the answer text. */
    private fun letterGlyph(item: ContentItem, language: AppLanguage): String = item.display(language) ?: item.answer(language)

    private fun confusableGroupFor(language: AppLanguage): Map<String, Set<String>> = if (language == AppLanguage.EN) CONFUSABLE_EN else CONFUSABLE_UR

    private fun pictureOptions(item: ContentItem, pool: List<ContentItem>, language: AppLanguage, count: Int): Pair<List<AnswerOption>, String> {
        val mine = pictureOf(item, language)
        val distractors = pool.asSequence()
            .filter { it.key != item.key && pictureOf(it, language) != null && pictureOf(it, language) != mine }
            .distinctBy { pictureOf(it, language) }
            .shuffled(random).take(count - 1)
            .map { AnswerOption(id = it.key, label = it.answer(language), visual = pictureOf(it, language)) }
            .toList()
        val options = (distractors + AnswerOption(id = item.key, label = item.answer(language), visual = mine)).shuffled(random)
        return options to item.key
    }

    /**
     * Numeric options. On HARD the distractors are close to the answer (±1..3), which is harder to
     * tell apart; otherwise they are spread across the range.
     */
    internal fun numberOptions(value: Int, count: Int, difficulty: Difficulty, min: Int, max: Int): Pair<List<AnswerOption>, String> {
        val candidates = (min..max).filter { it != value }
        val chosen = if (difficulty == Difficulty.HARD) {
            candidates.sortedBy { abs(it - value) }.take(count + 2).shuffled(random).take(count - 1)
        } else {
            candidates.shuffled(random).take(count - 1)
        }
        val options = (chosen + value).shuffled(random).map { AnswerOption(id = "n:$it", label = it.toString()) }
        return options to "n:$value"
    }

    private fun countAccepted(n: Int): List<String> = listOf(n.toString(), NumberWords.toEnglishWords(n), NumberWords.toUrduWords(n))

    // ---------------------------------------------------------------- visuals

    /** What to draw for an item: big text (display/question) + emoji + colour swatch. */
    internal fun visualOf(item: ContentItem, language: AppLanguage): QuestionVisual = QuestionVisual(
        text = item.display(language) ?: item.question(language)?.takeIf { BLANK !in it },
        // Generated numbers carry a counting emoji for COUNT_OBJECTS only; a numeral is shown alone.
        emoji = item.emoji.takeIf { item.numberValue == null },
        count = 1,
        colorHex = item.visualHex,
    )

    /** A picture that can stand in for the item in hear-and-find options (no text if a real picture exists). */
    private fun pictureOf(item: ContentItem, language: AppLanguage): QuestionVisual? = when {
        item.numberValue != null -> QuestionVisual(text = item.numberValue.toString())
        item.emoji != null -> QuestionVisual(emoji = item.emoji)
        item.visualHex != null -> QuestionVisual(colorHex = item.visualHex)
        item.display(language) != null -> QuestionVisual(text = item.display(language))
        else -> null
    }

    private fun sameText(a: String, b: String) = AnswerNormalizer.normalize(a) == AnswerNormalizer.normalize(b)

    companion object {
        const val BLANK = "___"
        const val OPTION_CORRECT = "correct"
        private const val MIN_POOL_FOR_OPTIONS = 3

        fun optionCount(difficulty: Difficulty) = when (difficulty) {
            Difficulty.EASY -> 3
            Difficulty.MEDIUM -> 4
            Difficulty.HARD -> 4
        }

        fun maxCount(difficulty: Difficulty) = when (difficulty) {
            Difficulty.EASY -> 10
            Difficulty.MEDIUM -> 15
            Difficulty.HARD -> 20
        }

        private val COUNTING_EMOJI = listOf("🍎", "⭐", "🎈", "🐟", "🌸", "🚗", "🍌", "⚽", "🐥", "🍪")

        /** Letters that look or sound alike, used as preferred HARD/MEDIUM distractors. */
        private fun confusableGroups(vararg groups: List<String>): Map<String, Set<String>> {
            val map = HashMap<String, Set<String>>()
            groups.forEach { group -> val set = group.toSet(); group.forEach { letter -> map[letter] = set - letter } }
            return map
        }

        private val CONFUSABLE_EN: Map<String, Set<String>> = confusableGroups(
            listOf("B", "D", "P"), listOf("C", "S"), listOf("E", "F"), listOf("M", "N"),
            listOf("G", "J"), listOf("K", "Q"), listOf("U", "V", "W"), listOf("I", "Y"),
            listOf("O", "Q"), listOf("T", "Z"),
        )

        /** Urdu letters grouped by shared base shape, differing only by dots – the classic confusion. */
        private val CONFUSABLE_UR: Map<String, Set<String>> = confusableGroups(
            listOf("ب", "پ", "ت", "ٹ", "ث"), listOf("ج", "چ", "ح", "خ"), listOf("د", "ڈ", "ذ"),
            listOf("ر", "ڑ", "ز", "ژ"), listOf("س", "ش"), listOf("ص", "ض"), listOf("ط", "ظ"),
            listOf("ع", "غ"), listOf("ف", "ق"), listOf("ک", "گ"), listOf("م", "ن", "ں"),
            listOf("ہ", "ھ", "ء"), listOf("ی", "ے"),
        )

        private val INSTR_MATCH = LocalizedText("Find the same one!", "ایک جیسا تلاش کریں!")

        val INSTRUCTIONS: Map<ActivityType, LocalizedText> = mapOf(
            ActivityType.IDENTIFY_IMAGE to LocalizedText("What is this? Tap the answer!", "یہ کیا ہے؟ صحیح جواب چنیں!"),
            ActivityType.SPEAK_ANSWER to LocalizedText("What is this? Say it!", "یہ کیا ہے؟ بول کر بتائیں!"),
            ActivityType.LISTEN_REPEAT to LocalizedText("Listen and say it with me!", "سنیں اور میرے ساتھ بولیں!"),
            ActivityType.COUNT_OBJECTS to LocalizedText("How many can you count?", "آپ کتنے گن سکتے ہیں؟"),
            ActivityType.IDENTIFY_SOUND to LocalizedText("Listen! Which one is it?", "سنیں! یہ کون سا ہے؟"),
            ActivityType.COMPLETE_WORD to LocalizedText("What goes in the gap?", "خالی جگہ میں کیا آئے گا؟"),
            ActivityType.PRONOUNCE_LETTER to LocalizedText("Listen! Which letter is this?", "سنیں! یہ کون سا حرف ہے؟"),
            ActivityType.RECITE_RHYME to LocalizedText("Listen, then sing this line!", "سنیں، پھر یہ مصرع گائیں!"),
            ActivityType.SPEAK_SENTENCE to LocalizedText("Say this sentence!", "یہ جملہ بولیں!"),
        )
    }
}

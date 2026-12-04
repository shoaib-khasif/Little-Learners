package com.bsg.littlelearners.domain.engine

/**
 * Number word tables for English and Urdu (0–100).
 *
 * Urdu (like Hindi) number names are irregular for every value 1–99, so they cannot be composed
 * from tens + units the way English can; each value is listed explicitly. Common spelling variants
 * a speech recognizer or a parent might produce are listed as extra keys.
 */
object NumberWords {

    private val EN_UNITS = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
    )
    private val EN_TENS = mapOf(
        "twenty" to 20, "thirty" to 30, "forty" to 40, "fourty" to 40, "fifty" to 50,
        "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90,
    )

    /** Words a recognizer outputs instead of a digit word, only trusted when they are the whole answer. */
    val EN_SINGLE_TOKEN_HOMOPHONES = mapOf(
        "to" to 2, "too" to 2, "for" to 4, "fore" to 4, "ate" to 8, "won" to 1, "free" to 3, "tree" to 3,
    )

    private val UR_WORDS: List<String> = listOf(
        "صفر", "ایک", "دو", "تین", "چار", "پانچ", "چھ", "سات", "آٹھ", "نو", "دس",
        "گیارہ", "بارہ", "تیرہ", "چودہ", "پندرہ", "سولہ", "سترہ", "اٹھارہ", "انیس", "بیس",
        "اکیس", "بائیس", "تئیس", "چوبیس", "پچیس", "چھبیس", "ستائیس", "اٹھائیس", "انتیس", "تیس",
        "اکتیس", "بتیس", "تینتیس", "چونتیس", "پینتیس", "چھتیس", "سینتیس", "اڑتیس", "انتالیس", "چالیس",
        "اکتالیس", "بیالیس", "تینتالیس", "چوالیس", "پینتالیس", "چھیالیس", "سینتالیس", "اڑتالیس", "انچاس", "پچاس",
        "اکیاون", "باون", "ترپن", "چون", "پچپن", "چھپن", "ستاون", "اٹھاون", "انسٹھ", "ساٹھ",
        "اکسٹھ", "باسٹھ", "تریسٹھ", "چونسٹھ", "پینسٹھ", "چھیاسٹھ", "سڑسٹھ", "اڑسٹھ", "انہتر", "ستر",
        "اکہتر", "بہتر", "تہتر", "چوہتر", "پچہتر", "چھہتر", "ستتر", "اٹھتر", "اناسی", "اسی",
        "اکیاسی", "بیاسی", "تراسی", "چوراسی", "پچاسی", "چھیاسی", "ستاسی", "اٹھاسی", "نواسی", "نوے",
        "اکانوے", "بانوے", "ترانوے", "چورانوے", "پچانوے", "چھیانوے", "ستانوے", "اٹھانوے", "ننانوے", "سو",
    )

    private val UR_VARIANTS = mapOf(
        "چھے" to 6, "چھہ" to 6, "بائس" to 22, "تیئس" to 23, "اکیانوے" to 91,
    )

    /** Urdu word -> value. Keys are already in the normalized form produced by [AnswerNormalizer]. */
    val urduWordToValue: Map<String, Int> by lazy {
        val map = HashMap<String, Int>()
        UR_WORDS.forEachIndexed { value, word -> map[AnswerNormalizer.normalizeUrduLetters(word)] = value }
        UR_VARIANTS.forEach { (word, value) -> map.putIfAbsent(AnswerNormalizer.normalizeUrduLetters(word), value) }
        map
    }

    fun englishUnit(word: String): Int? = EN_UNITS.indexOf(word).takeIf { it >= 0 }
    fun englishTens(word: String): Int? = EN_TENS[word]

    /** Spoken English form of [n] (0..100), e.g. 42 -> "forty two". Used for speech grammars and TTS. */
    fun toEnglishWords(n: Int): String {
        require(n in 0..100)
        if (n == 100) return "one hundred"
        if (n < 20) return EN_UNITS[n]
        val tens = n / 10 * 10
        val tensWord = EN_TENS.entries.first { it.value == tens && it.key != "fourty" }.key
        return if (n % 10 == 0) tensWord else "$tensWord ${EN_UNITS[n % 10]}"
    }

    /** Spoken Urdu form of [n] (0..100). */
    fun toUrduWords(n: Int): String {
        require(n in 0..100)
        return if (n == 100) "سو" else UR_WORDS[n]
    }
}

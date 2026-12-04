package com.bsg.littlelearners.domain.engine

import java.text.Normalizer
import java.util.Locale

/**
 * Converts free text (recognizer transcripts, accepted answers, tapped labels) into a canonical
 * token list so that equivalent answers compare equal. The same function is applied to BOTH the
 * child's answer and the expected answers, which keeps the comparison symmetric: any lossy step
 * (e.g. "دو" -> "2") affects both sides identically.
 *
 * Steps (order matters):
 *  1. Unicode NFKC – folds Arabic presentation forms (U+FB50..U+FEFF) into base letters.
 *  2. Lower-case (locale independent).
 *  3. Eastern Arabic-Indic (۰-۹) and Arabic-Indic (٠-٩) digits -> ASCII digits.
 *  4. Urdu letter unification – Arabic code points that look identical to Urdu letters are mapped
 *     to the Urdu code point (ي/ى -> ی, ك -> ک, ه/ة/ۀ -> ہ, أ/إ/ٱ/آ -> ا). Recognizers, keyboards
 *     and content files mix these freely.
 *  5. Remove harakat/diacritics (U+064B..U+065F, U+0670 superscript alef, Quranic marks
 *     U+06D6..U+06ED), tatweel (U+0640) and zero-width joiners (U+200C/U+200D).
 *  6. Punctuation and symbols (Unicode categories P* and S*, which includes Urdu ۔ ، ؟) -> space.
 *  7. Collapse whitespace and tokenize.
 *  8. Number words -> digits ("twenty one" -> "21", "اکیس" -> "21", single-token "for" -> "4").
 */
object AnswerNormalizer {

    private val WHITESPACE = Regex("\\s+")
    private val PUNCT_OR_SYMBOL = Regex("[\\p{P}\\p{S}]")

    fun normalize(text: String): String = tokens(text).joinToString(" ")

    fun tokens(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        var s = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
        s = mapDigits(s)
        s = normalizeUrduLetters(s)
        s = PUNCT_OR_SYMBOL.replace(s, " ")
        val raw = s.trim().split(WHITESPACE).filter { it.isNotEmpty() }
        return convertNumberWords(raw)
    }

    /** Steps 4 and 5 only; exposed so the Urdu number table can be keyed consistently. */
    fun normalizeUrduLetters(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                'ي', 'ى' -> sb.append('ی')            // ي ى -> ی
                'ك' -> sb.append('ک')                      // ك -> ک
                'ه', 'ة', 'ۀ' -> sb.append('ہ')  // ه ة ۀ -> ہ
                'أ', 'إ', 'ٱ', 'آ' -> sb.append('ا') // أ إ ٱ آ -> ا
                'ـ', '‌', '‍' -> Unit                 // tatweel, ZWNJ, ZWJ
                else -> if (!isDiacritic(ch)) sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun isDiacritic(ch: Char): Boolean {
        val c = ch.code
        return c in 0x064B..0x065F || c == 0x0670 || c in 0x06D6..0x06ED
    }

    private fun mapDigits(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            val c = ch.code
            sb.append(
                when (c) {
                    in 0x06F0..0x06F9 -> '0' + (c - 0x06F0)
                    in 0x0660..0x0669 -> '0' + (c - 0x0660)
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    /**
     * Collapses runs of number words into a single digit token. English numbers are composed
     * (tens + units, "hundred"); Urdu numbers are looked up whole, with "ایک سو"/"سو" handled.
     * "and"/"a" are only consumed when they sit inside a number ("one hundred and five", "a hundred").
     */
    private fun convertNumberWords(tokens: List<String>): List<String> {
        if (tokens.size == 1) {
            NumberWords.EN_SINGLE_TOKEN_HOMOPHONES[tokens[0]]?.let { return listOf(it.toString()) }
        }
        val out = ArrayList<String>(tokens.size)
        var i = 0
        while (i < tokens.size) {
            val consumed = parseEnglishNumber(tokens, i) ?: parseUrduNumber(tokens, i)
            if (consumed != null) {
                out += consumed.first.toString()
                i += consumed.second
            } else {
                out += tokens[i]
                i++
            }
        }
        return out
    }

    /** @return (value, tokensConsumed) or null if no English number starts at [start]. */
    private fun parseEnglishNumber(tokens: List<String>, start: Int): Pair<Int, Int>? {
        if (tokens[start] == "a" && tokens.getOrNull(start + 1) == "hundred") return 100 to 2

        var i = start
        var hundreds = 0 // 0 or N*100 once "hundred" was read
        var rest = 0     // value below one hundred
        var seen = false
        fun isNumberWord(t: String?) =
            t != null && (NumberWords.englishUnit(t) != null || NumberWords.englishTens(t) != null)

        while (i < tokens.size) {
            val t = tokens[i]
            val unit = NumberWords.englishUnit(t)
            val tens = NumberWords.englishTens(t)
            val canTakeAnything = !seen || (hundreds > 0 && rest == 0)
            when {
                // first word, or the word after "hundred": "seven", "[one hundred] five"
                unit != null && canTakeAnything -> { rest = unit; seen = true; i++ }
                tens != null && canTakeAnything -> { rest = tens; seen = true; i++ }
                // "twenty" followed by "one".."nine"
                unit != null && unit in 1..9 && rest >= 20 && rest % 10 == 0 -> { rest += unit; i++ }
                // "one hundred"
                t == "hundred" && seen && hundreds == 0 && rest in 1..9 -> { hundreds = rest * 100; rest = 0; i++ }
                // "one hundred and five"
                t == "and" && hundreds > 0 && rest == 0 && isNumberWord(tokens.getOrNull(i + 1)) -> i++
                else -> break
            }
        }
        return if (seen) (hundreds + rest) to (i - start) else null
    }

    private fun parseUrduNumber(tokens: List<String>, start: Int): Pair<Int, Int>? {
        val first = NumberWords.urduWordToValue[tokens[start]] ?: return null
        // "ایک سو" / "دو سو" (we only support up to 100, so only "ایک سو" is meaningful)
        if (first == 1 && tokens.getOrNull(start + 1) == AnswerNormalizer.normalizeUrduLetters("سو")) {
            return 100 to 2
        }
        return first to 1
    }
}

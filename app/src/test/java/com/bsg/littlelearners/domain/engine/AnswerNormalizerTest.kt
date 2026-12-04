package com.bsg.littlelearners.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class AnswerNormalizerTest {

    private fun n(s: String) = AnswerNormalizer.normalize(s)

    @Test fun `english case punctuation and whitespace are normalised`() {
        assertEquals("thank you", n("  Thank   YOU! "))
        assertEquals("it s a lion", n("It's a lion."))
    }

    @Test fun `english number words become digits`() {
        assertEquals("5", n("five"))
        assertEquals("21", n("twenty one"))
        assertEquals("21", n("twenty-one"))
        assertEquals("40", n("forty"))
        assertEquals("99", n("ninety nine"))
        assertEquals("100", n("one hundred"))
        assertEquals("100", n("a hundred"))
        assertEquals("105", n("one hundred and five"))
        assertEquals("i see 3 apples", n("I see three apples"))
    }

    @Test fun `teen numbers are not merged with following numbers`() {
        assertEquals("15 6", n("fifteen six"))
    }

    @Test fun `single token homophones only convert when they are the whole answer`() {
        assertEquals("4", n("for"))
        assertEquals("2", n("too"))
        assertEquals("for apple", n("for apple"))
    }

    @Test fun `digits in arabic scripts become ascii`() {
        assertEquals("7", n("۷"))
        assertEquals("12", n("١٢"))
    }

    @Test fun `urdu arabic lookalike letters are unified`() {
        assertEquals(n("نیلا"), n("نيلا"))         // Arabic yeh -> Farsi/Urdu yeh
        assertEquals(n("کتا"), n("كتا"))           // Arabic kaf -> keheh
        assertEquals(n("گائے"), n("گائے"))
        assertEquals(n("ہاتھی"), n("هاتھی"))       // Arabic heh -> heh goal
    }

    @Test fun `urdu diacritics tatweel and zero width joiners are removed`() {
        assertEquals("سرخ", n("سُرْخ"))
        assertEquals("سرخ", n("ســرخ"))
        assertEquals("سرخ", n("س‌رخ"))
    }

    @Test fun `urdu punctuation is stripped`() {
        assertEquals(n("بلی پیاری ہے"), n("بلی پیاری ہے۔"))
        assertEquals(n("یہ کیا ہے"), n("یہ کیا ہے؟"))
    }

    @Test fun `urdu number words become digits`() {
        assertEquals("1", n("ایک"))
        assertEquals("20", n("بیس"))
        assertEquals("21", n("اکیس"))
        assertEquals("49", n("انچاس"))
        assertEquals("99", n("ننانوے"))
        assertEquals("100", n("ایک سو"))
        assertEquals("100", n("سو"))
        assertEquals("6", n("چھے"))
    }

    @Test fun `do-chashmi heh is preserved so distinct words stay distinct`() {
        // "بھ" must not collapse into "به" style spellings.
        assertEquals("بھائی", n("بھائی"))
    }

    @Test fun `english number word tables round trip`() {
        for (i in 0..100) assertEquals(i.toString(), n(NumberWords.toEnglishWords(i)))
    }

    @Test fun `urdu number word tables round trip`() {
        for (i in 0..100) assertEquals(i.toString(), n(NumberWords.toUrduWords(i)))
    }
}

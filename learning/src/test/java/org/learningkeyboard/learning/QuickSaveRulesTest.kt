package org.learningkeyboard.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.learningkeyboard.learning.QuickSaveRules.NOT_IN_DICTIONARY

class QuickSaveRulesTest {

    private val dictionary = mapOf("exhausted" to 120, "exhaust" to 110, "the" to 222, "paris" to NOT_IN_DICTIONARY)
    private val frequencyOf: (String) -> Int = { dictionary[it] ?: NOT_IN_DICTIONARY }

    @Test fun wordShape() {
        assertTrue(QuickSaveRules.isWordShaped("exhausted"))
        assertTrue(QuickSaveRules.isWordShaped("don't"))
        assertTrue(QuickSaveRules.isWordShaped("well-known"))
        assertTrue(QuickSaveRules.isWordShaped("مرهق"))
        assertFalse(QuickSaveRules.isWordShaped("ok"))
        assertFalse(QuickSaveRules.isWordShaped("abc123"))
        assertFalse(QuickSaveRules.isWordShaped("www.example.com"))
        assertFalse(QuickSaveRules.isWordShaped("me@mail"))
    }

    @Test fun names() {
        assertTrue(QuickSaveRules.looksLikeName("Paris", 150, NOT_IN_DICTIONARY))
        assertFalse(QuickSaveRules.looksLikeName("Exhausted", NOT_IN_DICTIONARY, 120))
        assertFalse(QuickSaveRules.looksLikeName("NASA", 150, NOT_IN_DICTIONARY))
        assertFalse(QuickSaveRules.looksLikeName("exhausted", 120, 120))
        // a capitalized typo is not a name
        assertFalse(QuickSaveRules.looksLikeName("Briliant", NOT_IN_DICTIONARY, NOT_IN_DICTIONARY))
    }


    @Test fun fixesMisspelling() {
        assertEquals("exhausted", QuickSaveRules.pickSpellingFix("exausted", listOf("exausted", "exhausted"), frequencyOf))
        assertEquals("exhausted", QuickSaveRules.pickSpellingFix("Exhuasted", listOf("exhausted"), frequencyOf))
        val longWords: (String) -> Int = { if (it == "misunderstanding") 97 else NOT_IN_DICTIONARY }
        assertEquals("misunderstanding",
            QuickSaveRules.pickSpellingFix("missudnstanding", listOf("misunderstanding"), longWords))
    }

    @Test fun prefersTheWordALearnerMeant() {
        // frequencies from the app's English dictionary; the keyboard listed "porches" first
        val dict = mapOf("porches" to 79, "purchase" to 131, "purchases" to 105, "perches" to 60, "punches" to 92)
        val freq: (String) -> Int = { dict[it] ?: NOT_IN_DICTIONARY }
        assertEquals("purchase", QuickSaveRules.pickSpellingFix("Purches", listOf("porches", "perches", "punches", "purchase"), freq))
        val dict2 = mapOf("beautiful" to 129, "bountiful" to 70)
        assertEquals("beautiful", QuickSaveRules.pickSpellingFix("beutiful", listOf("bountiful", "beautiful")) { dict2[it] ?: NOT_IN_DICTIONARY })
        val dict3 = mapOf("receive" to 135, "relieve" to 110)
        assertEquals("receive", QuickSaveRules.pickSpellingFix("recieve", listOf("relieve", "receive")) { dict3[it] ?: NOT_IN_DICTIONARY })
        val dict4 = mapOf("exhausted" to 108, "existed" to 118, "weird" to 117, "wired" to 104)
        val freq4: (String) -> Int = { dict4[it] ?: NOT_IN_DICTIONARY }
        assertEquals("exhausted", QuickSaveRules.pickSpellingFix("exausted", listOf("existed", "exhausted"), freq4))
        assertEquals("weird", QuickSaveRules.pickSpellingFix("wierd", listOf("wired", "weird"), freq4))
    }

    @Test fun learnerMisspellings() {
        // frequencies from the app's English dictionary
        val dict = mapOf(
            "address" to 132, "dress" to 123, "finally" to 143, "final" to 155, "finale" to 116,
            "library" to 135, "libra" to 60, "surprise" to 122, "supreme" to 112, "you're" to 160, "your" to 156,
        )
        val freq: (String) -> Int = { dict[it] ?: NOT_IN_DICTIONARY }
        fun fix(typed: String) = QuickSaveRules.pickSpellingFix(typed, dict.keys.toList(), freq)
        assertEquals("address", fix("adress")) // a doubled letter written once
        assertEquals("finally", fix("finaly"))
        assertEquals("library", fix("libary")) // a missing letter
        assertEquals("surprise", fix("suprise"))
        assertEquals("you're", fix("youre")) // a missing apostrophe
    }

    @Test fun neighbourKeys() {
        assertTrue(QuickSaveRules.areNeighbourKeys('a', 'q'))
        assertTrue(QuickSaveRules.areNeighbourKeys('a', 'w'))
        assertTrue(QuickSaveRules.areNeighbourKeys('w', 's'))
        assertTrue(QuickSaveRules.areNeighbourKeys('n', 'm'))
        assertFalse(QuickSaveRules.areNeighbourKeys('a', 'e'))
        assertFalse(QuickSaveRules.areNeighbourKeys('q', 'z'))
    }


    @Test fun noFixWhenTooFarOrUnknown() {
        assertNull(QuickSaveRules.pickSpellingFix("xyzzy", listOf("exhausted"), frequencyOf))
        assertNull(QuickSaveRules.pickSpellingFix("exausted", listOf("exausteds"), frequencyOf))
    }

    @Test fun arabicCommonWords() {
        assertTrue(QuickSaveRules.isArabic("مرهق"))
        assertFalse(QuickSaveRules.isArabic("tired"))
        assertTrue(QuickSaveRules.isCommonArabic("في"))
        assertTrue(QuickSaveRules.isCommonArabic("إن"))
        assertFalse(QuickSaveRules.isCommonArabic("مرهق"))
    }

    @Test fun editDistanceCountsSwapAsOne() {
        assertEquals(1, QuickSaveRules.editDistance("teh", "the"))
        assertEquals(1, QuickSaveRules.editDistance("exausted", "exhausted"))
        assertEquals(0, QuickSaveRules.editDistance("word", "word"))
    }

    @Test fun ignoreTrackerMutesAfterTwo() {
        val t = IgnoreTracker()
        t.onIgnored("Exhausted")
        assertFalse(t.isMuted("exhausted"))
        t.onIgnored("exhausted")
        assertTrue(t.isMuted("exhausted"))
    }

    @Test fun wordsInLinksAreFound() {
        fun inLink(text: String, word: String) = text.indexOf(word).let { QuickSaveRules.isInsideLink(text, it, it + word.length) }
        assertTrue(inLink("see https://x.com ", "com"))
        assertTrue(inLink("hi @friend", "friend"))
        assertTrue(inLink("mail me at a.b@c.org", "org"))
        assertTrue(inLink("#throwback", "throwback"))
        assertFalse(inLink("i was tired. then", "tired"))
        assertFalse(inLink("it's mine", "mine"))
        assertFalse(inLink("i was tired/sleepy", "tired"))
        assertFalse(inLink("Purchase: soon", "Purchase"))
    }

    @Test fun lastWordOfText() {
        assertEquals("purchase", QuickSaveRules.lastWord("i want to purchase"))
        assertEquals("purchase", QuickSaveRules.lastWord("i want to purchase. "))
        assertNull(QuickSaveRules.lastWord("see https://x.com"))
        assertNull(QuickSaveRules.lastWord(""))
    }

    @Test fun ignoreTrackerForgetsNextDay() {
        var day = 1L
        val t = IgnoreTracker(today = { day })
        t.onIgnored("exhausted")
        t.onIgnored("exhausted")
        assertTrue(t.isMuted("exhausted"))
        day = 2L
        assertFalse(t.isMuted("exhausted"))
    }

    @Test fun typingSlipsAreToldFromSpellingMistakes() {
        assertTrue(QuickSaveRules.isTypingSlip("hhello", "hello")) // doubled letter
        assertTrue(QuickSaveRules.isTypingSlip("hrllo", "hello")) // neighbouring key
        assertTrue(QuickSaveRules.isTypingSlip("hlelo", "hello")) // swapped letters
        assertTrue(QuickSaveRules.isTypingSlip("hellpo", "hello")) // extra key next to the right one
        assertFalse(QuickSaveRules.isTypingSlip("purches", "purchase")) // spelling mistake
        assertFalse(QuickSaveRules.isTypingSlip("hallo", "hello")) // a vowel, not a neighbouring key
        assertFalse(QuickSaveRules.isTypingSlip("helo", "hello")) // missing letter
    }

    @Test fun obscureWords() {
        assertTrue(QuickSaveRules.isObscure(28)) // hallo
        assertFalse(QuickSaveRules.isObscure(56)) // serendipity
        assertFalse(QuickSaveRules.isObscure(NOT_IN_DICTIONARY))
    }
}

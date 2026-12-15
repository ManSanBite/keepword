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
        assertTrue(QuickSaveRules.looksLikeName("Paris", NOT_IN_DICTIONARY))
        assertFalse(QuickSaveRules.looksLikeName("Exhausted", 120))
        assertFalse(QuickSaveRules.looksLikeName("NASA", NOT_IN_DICTIONARY))
        assertFalse(QuickSaveRules.looksLikeName("exhausted", 120))
    }

    @Test fun commonWords() {
        assertTrue(QuickSaveRules.isCommon(222))
        assertFalse(QuickSaveRules.isCommon(120))
        assertFalse(QuickSaveRules.isCommon(NOT_IN_DICTIONARY))
    }

    @Test fun fixesMisspelling() {
        assertEquals("exhausted", QuickSaveRules.pickSpellingFix("exausted", listOf("exausted", "exhausted"), frequencyOf))
        assertEquals("exhausted", QuickSaveRules.pickSpellingFix("Exhuasted", listOf("exhausted"), frequencyOf))
    }

    @Test fun noFixWhenTooFarOrUnknown() {
        assertNull(QuickSaveRules.pickSpellingFix("xyzzy", listOf("exhausted"), frequencyOf))
        assertNull(QuickSaveRules.pickSpellingFix("exausted", listOf("exausteds"), frequencyOf))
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
}

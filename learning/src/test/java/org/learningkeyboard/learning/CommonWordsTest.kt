package org.learningkeyboard.learning

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CommonWordsTest {

    // the real lists shipped in the app
    private val english = File("src/main/assets/learning/common_en.txt").inputStream().use { CommonWords.load(it) }
    private val arabic = File("src/main/assets/learning/common_ar.txt").inputStream().use { CommonWords.load(it) }

    @Test fun everydayChatWordsAreCommon() {
        for (word in listOf("hello", "Hello", "tired", "the", "work", "I'm", "tomorrow", "weather")) {
            assertTrue(word, english.isCommon(word))
        }
    }

    @Test fun wordsWorthLearningAreNot() {
        for (word in listOf("exhausted", "serendipity", "brilliant", "hallo", "kitty", "reluctant")) {
            assertFalse(word, english.isCommon(word))
        }
    }

    @Test fun veryCommonIsTheTopFewHundred() {
        assertTrue(english.isVeryCommon("because"))
        assertFalse(english.isVeryCommon("purchase")) // a misspelled "purchase" is still offered
        assertFalse(english.isVeryCommon("hello"))
    }

    @Test fun arabicIgnoresLetterForms() {
        assertTrue(arabic.isCommon("في"))
        assertTrue(arabic.isCommon("إلى"))
        assertTrue(arabic.isCommon("الى"))
    }
}

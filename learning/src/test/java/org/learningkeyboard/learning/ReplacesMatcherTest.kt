package org.learningkeyboard.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.learningkeyboard.words.SavedWord
import org.learningkeyboard.words.Tone

class ReplacesMatcherTest {

    private val exhausted = SavedWord(
        id = 1, text = "exhausted", language = "en", tone = Tone.NEUTRAL,
        topics = listOf("feelings"), replaces = listOf("very tired", "so tired"),
        explanations = emptyMap(),
    )
    private val matcher = ReplacesMatcher(listOf(exhausted))

    @Test fun matchesPhraseAtEndOfSentence() {
        assertEquals("exhausted", matcher.findMatch("I am SO tired")?.word?.text)
    }

    @Test fun ignoresPhraseInsideAnotherWord() {
        assertNull(matcher.findMatch("I am also tired"))
    }

    @Test fun noMatchForUnrelatedText() {
        assertNull(matcher.findMatch("see you tomorrow"))
    }

    @Test fun normalizesArabic() {
        assertEquals("انا متعب", TextNormalizer.normalize("أنا  مُتْعَب"))
    }
}

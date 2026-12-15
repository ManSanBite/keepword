package org.learningkeyboard.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WordReplacerTest {

    // the real thesaurus shipped in the app
    private val thesaurus = Thesaurus.load(
        File("src/main/assets/learning/thesaurus_en.tsv").inputStream(),
        File("src/main/assets/learning/exceptions_en.tsv").inputStream(),
    )
    private val dictionary = setOf(
        "exhaust", "exhausts", "exhausted", "exhausting", "tired", "tiring", "clever", "cleverer", "smart",
        "smarter", "superb", "brilliant", "purchase", "purchased", "purchasing", "purchases", "buy", "bought",
    )
    private val replacer = WordReplacer(thesaurus) { it in dictionary }

    private fun replace(typed: String, vararg saved: String) = replacer.replacementFor(typed, replacer.savedForms(saved.toList()))

    @Test fun assetsAreNotGzipped() {
        // the Android build unpacks .gz assets, so the keyboard could not find a .gz name on the phone
        val assets = File("src/main/assets/learning").list().orEmpty()
        assertTrue(assets.none { it.endsWith(".gz") })
        assertTrue("thesaurus_en.tsv" in assets && "exceptions_en.tsv" in assets)
    }

    @Test fun savedBaseFormFitsAsAdjective() {
        // saved "exhaust", typed "tired": the sentence needs "exhausted"
        assertEquals("exhausted", replace("tired", "exhaust"))
    }

    @Test fun savedAdjective() {
        assertEquals("exhausted", replace("tired", "exhausted"))
    }

    @Test fun ingForm() {
        assertEquals("exhausting", replace("tiring", "exhaust"))
    }

    @Test fun keepsCapitalLetter() {
        assertEquals("Exhausted", replace("Tired", "exhausted"))
    }

    @Test fun comparativeForm() {
        assertEquals("cleverer", replace("smarter", "clever"))
    }

    @Test fun verbForms() {
        assertNull(replace("bought", "purchase")) // irregular typed forms are skipped for now
        assertEquals("purchasing", replace("buying", "purchase"))
    }

    @Test fun rareSenseIsIgnored() {
        // "spent" is nearly always the verb "spend", not "exhausted"
        assertNull(replace("spent", "exhausted"))
    }

    @Test fun noOfferForUnrelatedOrSameWord() {
        assertNull(replace("happy", "exhausted"))
        assertNull(replace("exhausted", "exhausted"))
        assertNull(replace("tired"))
    }

    @Test fun madeUpFormsAreNotOffered() {
        val strict = WordReplacer(thesaurus) { it == "exhaust" }
        assertNull(strict.replacementFor("tiring", strict.savedForms(listOf("exhaust"))))
    }
}

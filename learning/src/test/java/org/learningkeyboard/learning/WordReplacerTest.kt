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

    private fun find(text: String, vararg saved: String) =
        replacer.findInText(text, replacer.savedForms(saved.toList()))?.let { text.substring(it.start, it.end) + "->" + it.replacement }

    @Test fun findsWordInTheMiddleOfTheSentence() {
        assertEquals("tired->exhausted", find("yesterday i came back from home and i was tired from work and slept early", "exhausted"))
    }

    @Test fun particleChangesTheMeaning() {
        assertNull(find("i'm tired of you", "exhausted"))
        assertEquals("tired->exhausted", find("i'm tired", "exhausted"))
    }

    @Test fun wordBeforeDecidesTheWordType() {
        // after "to" the word must be a verb: "tired" can't be one here, so nothing fits
        assertEquals("buying->purchasing", find("i was buying food", "purchase"))
        assertNull(find("i want to tired", "exhausted"))
    }

    @Test fun capitalInsideSentenceIsAName() {
        assertNull(find("we met Smart yesterday", "clever"))
        assertEquals("Smart->Clever", find("Smart move", "clever"))
    }

    @Test fun skipsTurnedDownMatches() {
        val forms = replacer.savedForms(listOf("exhausted"))
        assertNull(replacer.findInText("i was tired", forms) { typed, _ -> typed == "tired" })
    }

    @Test fun leavesLinksAndNamesAlone() {
        assertNull(find("see @smart and https://smart.com", "clever"))
        assertEquals("tired->exhausted", find("i was tired from work @friend see you https://x.com", "exhausted"))
    }

    @Test fun firstWordOfCutTextIsOnlyContext() {
        val forms = replacer.savedForms(listOf("clever"))
        assertNull(replacer.findInText("Smart yesterday", forms, isWholeText = false))
    }
}

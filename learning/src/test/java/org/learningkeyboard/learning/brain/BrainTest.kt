// SPDX-License-Identifier: GPL-3.0-only
// The phone's brain must behave like the model lab. The expected answers in src/test/resources/brain
// were produced by the lab's own JavaScript and Python (brain-lab/factory/parity.js, fit/judge_fixture.py).
package org.learningkeyboard.learning.brain

import java.io.File
import kotlin.math.abs
import kotlin.math.ln
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrainTest {
    private fun asset(name: String) = File("src/main/assets/brain/$name")
    private fun fixture(name: String) = javaClass.getResource("/brain/$name")!!.readText()
    private fun <T> JSONArray.map(f: (Int) -> T): List<T> = List(length()) { f(it) }

    private val library by lazy { Card.library(asset("library.json").readText()) }
    private val all by lazy { CardSet(library) }
    private val frequencies by lazy {
        asset("freq.tsv").readLines().filter { '\t' in it }.associate { it.substringBefore('\t') to it.substringAfter('\t').toDouble() }
    }
    private val spelling by lazy { SpellingList(asset("spelling.txt").readText().trim().split('\n').map { it.split(' ') }) }
    private val judge by lazy {
        val model = File.createTempFile("brain", ".onnx").apply { deleteOnExit() }
        model.outputStream().use { out -> (0..1).forEach { i -> asset("model-$i.bin").inputStream().use { it.copyTo(out) } } }
        Judge(OrtModel(model.path), WordPieces(asset("vocab.txt").readText().split('\n')), frequencies,
            JudgeSettings.from(asset("judge.json").readText()))
    }
    private val brain by lazy { Brain(library, judge, spelling) { it in frequencies } }

    @Test fun wordRulesMatchTheLab() {
        val scans = JSONObject(fixture("parity.json")).getJSONArray("scans")
        val wrong = ArrayList<String>()
        for (i in 0 until scans.length()) {
            val case = scans.getJSONObject(i)
            val message = case.getString("m")
            val expected = case.getJSONArray("found").let { found ->
                found.map { found.getJSONArray(it) }.map { "${it.getString(0)} ${it.getInt(1)} ${it.getInt(2)} ${it.getString(3)} ${it.getDouble(4)}" }
            }.sorted()
            val got = Matcher.scan(message, all, allCards = true).map { "${it.cardId} ${it.start} ${it.end} ${it.insert} ${it.score}" }.sorted()
            if (expected != got) wrong += "$message\n  lab:   $expected\n  phone: $got"
        }
        assertTrue("${wrong.size} of ${scans.length()} messages differ:\n" + wrong.take(10).joinToString("\n"), wrong.isEmpty())
    }

    @Test fun typoShortlistMatchesTheLab() {
        val typos = JSONObject(fixture("parity.json")).getJSONArray("typos")
        for (i in 0 until typos.length()) {
            val case = typos.getJSONObject(i)
            val message = case.getString("m")
            val expected = case.getJSONArray("found").let { found ->
                found.map { found.getJSONArray(it) }.map { "${it.getInt(0)} ${it.getString(1)} ${it.getString(2)}" }
            }
            val got = Typos.find(message, all, spelling, { it in frequencies }).map { t ->
                "${t.start} ${t.typed} " + t.candidates.joinToString(" ") { c -> "${c.word}:" + if (c.cost % 1.0 == 0.0) c.cost.toInt() else c.cost }
            }
            assertEquals(message, expected, got)
        }
    }

    @Test fun judgeScoresMatchTheLab() {
        val cases = JSONArray(fixture("judge-cases.json"))
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val got = judge.score(c.getString("m"), c.getInt("start"), c.getInt("end"), c.getString("insert"))
            assertTrue("${c.getString("m")}: lab ${c.getDouble("score")}, phone $got", abs(got - c.getDouble("score")) < 0.03)
        }
    }

    @Test fun offersASavedWordWhereItFits() {
        val offer = brain.offers("I am so tired after work today.", setOf("exhausted")).single()
        assertNull(offer.typo)
        assertEquals("so tired", offer.typed)
        assertEquals("exhausted", offer.swap!!.display)
        assertTrue(brain.explain(offer.swap!!).isNotBlank())
    }

    @Test fun staysQuietWhereTheWordDoesNotFit() {
        assertEquals(emptyList<Offer>(), brain.offers("I am tired of having the same argument with you.", setOf("exhaust")))
        assertEquals(emptyList<Offer>(), brain.offers("My hair is short now.", setOf("brief")))
    }

    @Test fun offersFirstToLastAndRemembersSkips() {
        val message = "The meeting was short and I am so tired."
        val saved = setOf("exhaust", "brief")
        val offers = brain.offers(message, saved)
        assertEquals(listOf("brief", "exhausted"), offers.map { it.swap!!.display })
        assertEquals(listOf("exhausted"), brain.offers(message, saved, skipped = setOf(offers[0].key)).map { it.swap!!.display })
    }

    @Test fun correctsATypoThatHidesASavedWord() {
        val offer = brain.offers("im so hangry since yesterday.", setOf("starving")).single()
        assertEquals("hungry", offer.typo)
        assertEquals("hangry", offer.typed)
        assertEquals("starving", offer.swap!!.display)
    }

    /** A judge that is always [sure] about a swap, so the bars can be tested without the model. */
    private fun brainSure(sure: Double): Brain {
        val model = LanguageModel { rows -> ModelAnswer(FloatArray(rows.size), FloatArray(rows.size) { ln(sure / (1 - sure)).toFloat() }) }
        val settings = JudgeSettings.from("""{"names":["judge"],"mu":[0],"sd":[1],"w":[0,1],"threshold":0.7}""")
        val pieces = WordPieces(asset("vocab.txt").readText().split('\n'))
        return Brain(library, Judge(model, pieces, frequencies, settings), spelling) { it in frequencies }
    }

    @Test fun learnedWordsAndFewerSuggestionsNeedASurerJudge() {
        val message = "I am so tired after work today."
        val saved = setOf("exhausted")
        assertEquals(1, brainSure(0.8).offers(message, saved).size)
        assertEquals(0, brainSure(0.8).offers(message, saved, learned = saved).size)
        assertEquals(0, brainSure(0.8).offers(message, saved, extraSure = 0.15).size)
        assertEquals(1, brainSure(0.9).offers(message, saved, extraSure = 0.15, learned = saved).size)
    }

    @Test fun everyWordAndPairHasArabic() {
        val missing = library.filter { it.arabic.isBlank() || !it.whyForArabic.keys.containsAll(it.whyFor.keys) }.map { it.word }
        assertEquals(emptyList<String>(), missing)
    }

    @Test fun aWordOutsideTheLibraryIsNeverOffered() {
        assertEquals(emptyList<Offer>(), brain.offers("I am so tired after work today.", setOf("serendipity")))
    }
}

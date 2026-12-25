// SPDX-License-Identifier: GPL-3.0-only
// The language model on the phone (DistilBERT, 8-bit): does this word fit this sentence?
// Same steps as the model lab (judge-worker.js, fit/pairs.py, fit/train_top.py). Never uses the network.
package org.learningkeyboard.learning.brain

import java.text.Normalizer
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln
import org.json.JSONObject

/** BERT word pieces. */
class WordPieces(vocabulary: List<String>) {
    private val words = vocabulary
    private val ids = HashMap<String, Int>(vocabulary.size * 2).apply { vocabulary.forEachIndexed { i, w -> if (w.isNotEmpty()) put(w, i) } }

    fun id(token: String): Int = ids.getValue(token)
    fun word(id: Int): String = words[id]

    fun encode(text: String): List<Int> {
        val clean = MARKS.replace(Normalizer.normalize(text.lowercase(Locale.ROOT).replace('’', '\''), Normalizer.Form.NFD), "")
        val out = ArrayList<Int>()
        for (match in WORDS.findAll(clean)) {
            val word = match.value
            var start = 0
            val pieces = ArrayList<Int>()
            while (start < word.length) {
                var end = word.length
                var found: Int? = null
                while (end > start) {
                    found = ids[(if (start > 0) "##" else "") + word.substring(start, end)]
                    if (found != null) break
                    end--
                }
                if (found == null) { pieces.clear(); pieces.add(id("[UNK]")); break }
                pieces.add(found)
                start = end
            }
            out.addAll(pieces)
        }
        return out
    }

    private companion object {
        val MARKS = Regex("\\p{Mn}+")
        // letters and digits run together; every other visible character stands alone
        val WORDS = Regex("[a-z0-9]+|[^\\s\\u00A0a-z0-9]")
    }
}

/** One row for the model. All rows of a call have the same length. */
class ModelRow(val ids: IntArray, val pos: Int, val target: Int, val old: FloatArray, val new: FloatArray)

/** What the model answers for each row: the log-probability of `target` at `pos`, and the judge's own score. */
class ModelAnswer(val score: FloatArray, val judge: FloatArray)

fun interface LanguageModel {
    fun run(rows: List<ModelRow>): ModelAnswer
}

/** The final one-line formula on top of the model's signals, and the bar a swap must pass (judge.json). */
class JudgeSettings(
    private val names: List<String>,
    private val mean: DoubleArray,
    private val spread: DoubleArray,
    private val weights: DoubleArray,
    val threshold: Double,
    /** How well a spelling fix must fit to be shown; a very likely slip may score lower. */
    val typoBar: Double = -8.0,
    val likelyTypoBar: Double = -12.0,
    /** Choosing a spelling: how much each slip counts against it, and how much a common word counts for it. */
    val slipCost: Double = 2.0,
    val commonWordWeight: Double = 0.0,
) {
    /** [signal] is only asked for the signals this formula uses, so the others cost nothing. */
    fun probability(signal: (String) -> Double): Double {
        var z = weights[0]
        names.forEachIndexed { i, n -> z += weights[i + 1] * (signal(n) - mean[i]) / spread[i] }
        return 1 / (1 + exp(-z))
    }

    companion object {
        fun from(json: String): JudgeSettings {
            val o = JSONObject(json)
            fun numbers(key: String) = o.getJSONArray(key).let { a -> DoubleArray(a.length()) { a.getDouble(it) } }
            val names = o.getJSONArray("names").let { a -> List(a.length()) { a.getString(it) } }
            return JudgeSettings(names, numbers("mu"), numbers("sd"), numbers("w"), o.getDouble("threshold"),
                o.optDouble("typoBar", -8.0), o.optDouble("likelyTypoBar", -12.0),
                o.optDouble("slipCost", 2.0), o.optDouble("commonWordWeight", 0.0))
        }
    }
}

/** A close spelling the sentence prefers: [value] = how well it fits minus the size of the slip. */
data class SpellingPick(val word: String, val cost: Double, val value: Double)

class Judge(
    private val model: LanguageModel,
    private val pieces: WordPieces,
    private val logFrequency: Map<String, Double>,
    private val settings: JudgeSettings,
) {
    val threshold: Double get() = settings.threshold

    /** Is the model sure enough of a spelling to show it? */
    fun sureSpelling(pick: SpellingPick?): Boolean = Typos.sure(pick, settings.typoBar, settings.likelyTypoBar)

    // the same sentence is asked about again on every key press, so answers are remembered
    private val fits = object : LinkedHashMap<String, Double>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Double>?) = size > 400
    }
    private val verdicts = object : LinkedHashMap<String, Double>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Double>?) = size > 400
    }

    private fun endsSentence(ids: List<Int>) = ids.isNotEmpty() && pieces.word(ids.last()).let { it.isNotEmpty() && it in ".!?" }

    /** How strongly the sentence predicts [word] in the gap between [left] and [right]. */
    fun fit(left: String, word: String, right: String): Double = fits.getOrPut("$left\u0001$word\u0001$right") {
        val l = pieces.encode(left).takeLast(FIT_CONTEXT)
        val t = pieces.encode(word)
        var r = pieces.encode(right).take(FIT_CONTEXT)
        if (!endsSentence(r)) r = r + pieces.id(".")
        val mask = pieces.id("[MASK]")
        val ids = (listOf(pieces.id("[CLS]")) + l + List(t.size) { mask } + r + pieces.id("[SEP]")).toIntArray()
        val none = FloatArray(ids.size)
        val answer = model.run(t.indices.map { ModelRow(ids, 1 + l.size + it, t[it], none, none) })
        answer.score.sumOf { it.toDouble() } / t.size
    }

    /** The judge's own reading of the sentence with the old words and with the new ones, side by side. */
    private fun sideBySide(left: String, old: String, new: String, right: String): Double {
        val cls = pieces.id("[CLS]")
        val sep = pieces.id("[SEP]")
        val l = pieces.encode(left).takeLast(PAIR_CONTEXT)
        var r = pieces.encode(right).take(PAIR_CONTEXT)
        if (!endsSentence(r)) r = r + pieces.id(".")
        val a = pieces.encode(old)
        val b = pieces.encode(new)
        val ids = (listOf(cls) + l + a + r + sep + l + b + r + sep).toIntArray()
        val oldAt = 1 + l.size
        val newAt = oldAt + a.size + r.size + 1 + l.size
        fun span(from: Int, length: Int) = FloatArray(ids.size).also { m -> for (i in from until from + length) m[i] = 1f / length }
        return model.run(listOf(ModelRow(ids, 0, 0, span(oldAt, a.size), span(newAt, b.size)))).judge[0].toDouble()
    }

    /** average log frequency of the words: saved words are rarer than plain ones, so correct for it */
    private fun rarity(s: String): Double {
        val found = RARITY_WORDS.findAll(s.lowercase(Locale.ROOT)).map { logFrequency[it.value] ?: UNKNOWN_FREQUENCY }.toList()
        return if (found.isEmpty()) 0.0 else found.average()
    }

    /** 0..1: how sure the judge is that [insert] fits as well as the words at [start] until [end]. */
    fun score(text: String, start: Int, end: Int, insert: String): Double {
        val left = text.substring(0, start)
        val right = text.substring(end)
        val old = text.substring(start, end)
        val new = insert.trim()
        return verdicts.getOrPut("$left\u0001$new\u0001$old\u0001$right") {
            settings.probability { signal ->
                when (signal) {
                    "judge" -> {
                        val p = 1 / (1 + exp(-sideBySide(left, old, new, right)))
                        ln((p + 1e-6) / (1 - p + 1e-6))
                    }
                    "word" -> fit(left, new, right) - fit(left, old, right)
                    "rarity" -> rarity(new) - rarity(old)
                    "old" -> fit(left, old, right)
                    else -> error("unknown signal $signal")
                }
            }
        }
    }

    /**
     * Which close spelling did the typist mean? Weighs how well it fits against how big the slip is
     * and how common the word is.
     */
    fun choose(text: String, start: Int, end: Int, candidates: List<Typos.Candidate>): SpellingPick? =
        candidates.map {
            val fits = fit(text.substring(0, start), it.word, text.substring(end))
            val common = settings.commonWordWeight * (logFrequency[it.word] ?: UNKNOWN_FREQUENCY)
            SpellingPick(it.word, it.cost, fits - settings.slipCost * it.cost + common)
        }.maxByOrNull { it.value }

    private companion object {
        const val FIT_CONTEXT = 40
        const val PAIR_CONTEXT = 32
        val UNKNOWN_FREQUENCY = ln(1e-8)
        val RARITY_WORDS = Regex("[a-z']+")
    }
}

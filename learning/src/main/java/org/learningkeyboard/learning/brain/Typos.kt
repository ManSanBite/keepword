// SPDX-License-Identifier: GPL-3.0-only
// Misspelled words that hide a word some saved card replaces ("hangry" may be "hungry").
// Port of engine.js findTypos()/typoUses(). This only shortlists: the judge picks the spelling.
package org.learningkeyboard.learning.brain

import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/** English words in tiers, most common first. */
class SpellingList(tiers: List<List<String>>) {
    private val tierOf = HashMap<String, Int>()
    private val byLength = HashMap<Int, MutableList<String>>()

    init {
        tiers.forEachIndexed { t, list -> list.forEach { if (it.isNotEmpty()) tierOf.getOrPut(it) { t } } }
        tierOf.keys.forEach { byLength.getOrPut(it.length) { mutableListOf() }.add(it) }
    }

    operator fun contains(word: String) = word in tierOf
    internal fun tier(word: String) = tierOf.getValue(word)
    internal fun ofLength(n: Int): List<String> = byLength[n] ?: emptyList()
}

object Typos {
    data class Candidate(val word: String, val cost: Double)
    data class Typo(val start: Int, val end: Int, val typed: String, val candidates: List<Candidate>)

    // chat spellings that are style, not mistakes
    private val NOT_TYPOS = words("""im ive ill dont didnt doesnt cant wont isnt arent wasnt werent havent hasnt couldnt wouldnt shouldnt
        youre theyre thats whats hes shes lets aint gimme lemme dunno okey okie wat dat tht wit wif hav gud nite tmr tmrw tomo abt juz oso""")

    // swaps Arabic speakers often make cost less; so do a missing vowel and the key next door
    private val CHEAP = words("bp pb ei ie ou uo ao oa vf fv ea ae ck kc sz zs")
    private const val VOWELS = "aeiou"
    private val NEIGHBOURS: Set<String> = run {
        val offsets = doubleArrayOf(0.0, 0.25, 0.75)
        val keys = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
            .flatMapIndexed { y, row -> row.mapIndexed { x, k -> Triple(k, x + offsets[y], y) } }
        buildSet {
            for (a in keys) for (b in keys) if (a.first != b.first && hypot(a.second - b.second, (a.third - b.third).toDouble()) < 1.3) add("${a.first}${b.first}")
        }
    }
    private val TRIPLE = Regex("(.)\\1\\1")
    private val AT_SENTENCE_START = Regex("(^|[.!?\\n])\\s*$")

    internal fun distance(a: String, b: String, limit: Int): Double {
        val n = a.length
        val m = b.length
        if (abs(n - m) > limit) return limit + 1.0
        val d = Array(n + 1) { DoubleArray(m + 1) }
        for (i in 0..n) d[i][0] = i.toDouble()
        for (j in 1..m) d[0][j] = j.toDouble()
        for (i in 1..n) {
            var rowMin = Double.MAX_VALUE
            for (j in 1..m) {
                val pair = "${a[i - 1]}${b[j - 1]}"
                val sub = if (a[i - 1] == b[j - 1]) 0.0 else if (pair in CHEAP) 0.5 else if (pair in NEIGHBOURS) 0.7 else 1.0
                val ins = if (b[j - 1] in VOWELS || (j > 1 && b[j - 1] == b[j - 2])) 0.5 else 1.0
                val del = if (i > 1 && a[i - 1] == a[i - 2]) 0.5 else 1.0
                var v = min(min(d[i - 1][j] + del, d[i][j - 1] + ins), d[i - 1][j - 1] + sub)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = min(v, d[i - 2][j - 2] + 0.5)
                d[i][j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > limit) return limit + 1.0
        }
        // people rarely get the first letter wrong, so changing it costs extra
        val first = if (a[0] != b[0] && "${a[0]}${b[0]}" !in CHEAP) 0.5 else 0.0
        return d[n][m] + first
    }

    private fun closeWords(typed: String, list: SpellingList, max: Int): List<Candidate> {
        val limit = if (typed.length <= 4) 1 else 2
        val found = ArrayList<Candidate>()
        for (length in typed.length - limit..typed.length + limit) for (w in list.ofLength(length)) {
            val cost = distance(typed, w, limit)
            if (cost <= limit) found.add(Candidate(w, cost))
        }
        return found.sortedWith(compareBy<Candidate> { it.cost }.thenBy { list.tier(it.word) }.thenBy { it.word }).take(max)
    }

    /** [known]: extra "this is a real word" check. [typing]: cursor of a word still being typed. */
    fun find(message: String, cards: CardSet, list: SpellingList, known: (String) -> Boolean, typing: Int? = null): List<Typo> {
        val text = normalizeText(message)
        val toks = tokenize(text)
        val present = toks.map { it.w }.toSet()
        val targets = HashSet<String>()
        val cues = HashSet<String>()
        for (card in cards.cards) {
            for (t in card.triggers) for (w in t.toks) if (w.length > 2 && w !in Matcher.INTENSIFIERS) targets.add(w)
            // a topic word matters too ("meetnig" hides "short" → brief), if this card has a word to replace here
            if (card.triggers.any { t -> t.toks.all { it in present } }) cues.addAll(card.cues)
        }
        val out = ArrayList<Typo>()
        for (t in toks) {
            val w = t.w
            // short words and "sooo" are left alone
            if (w.length < 4 || '\'' in w || TRIPLE.containsMatchIn(w) || w in NOT_TYPOS || w in Matcher.CASUAL) continue
            if (w in list || known(w)) continue
            if (w.endsWith("in") && (w + "g") in list) continue // "guessin" is "guessing" said casually
            if (typing == t.end && t.end == text.length) continue
            if (t.raw.first().isUpperCase() && !AT_SENTENCE_START.containsMatchIn(text.substring(0, t.start))) continue // probably a name
            val candidates = closeWords(w, list, 6)
            if (candidates.any { it.word in targets || stem(it.word) in cues }) out.add(Typo(t.start, t.end, t.raw, candidates))
        }
        return out
    }

    /** The message with one typo corrected, keeping a capital letter. */
    fun fix(message: String, typo: Typo, word: String): String {
        val text = normalizeText(message)
        val fixed = if (typo.typed.first().isUpperCase()) capitalize(word) else word
        return text.substring(0, typo.start) + fixed + text.substring(typo.end)
    }

    /**
     * Is the model sure enough of a spelling to show it? A very likely slip (letters swapped, a vowel or
     * doubled letter) may score lower. Cut-offs measured in the lab (judge.json).
     */
    fun sure(pick: SpellingPick?, bar: Double = -8.0, likelyBar: Double = -12.0): Boolean =
        pick != null && (pick.value >= bar || (pick.cost <= 0.5 && pick.value >= likelyBar))

    /**
     * What correcting one typo would give: swaps on the corrected word itself, and swaps elsewhere that
     * the typo was hiding (marked `elsewhere`). Positions are those of the corrected text.
     */
    fun uses(message: String, typo: Typo, word: String, cards: CardSet, skip: Set<String>): Pair<String, List<Suggestion>> {
        val text = normalizeText(message)
        val fixed = fix(text, typo, word)
        val shift = word.length - (typo.end - typo.start)
        val already = Matcher.scan(text, cards, skip, allCards = true)
            .map { it.key + "@" + (if (it.start > typo.start) it.start + shift else it.start) }.toSet()
        val uses = Matcher.scan(fixed, cards, skip, allCards = true).mapNotNull { h ->
            val onWord = h.start < typo.start + word.length && h.end > typo.start
            if (onWord || (h.key + "@" + h.start) !in already) h.copy(elsewhere = !onWord) else null
        }
        return fixed to uses
    }

    internal fun lower(s: String) = s.lowercase(Locale.ROOT)
}

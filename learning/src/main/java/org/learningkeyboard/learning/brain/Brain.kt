// SPDX-License-Identifier: GPL-3.0-only
// The whole brain: saved words + message -> what to offer, first to last.
// Same decisions as the model lab's update() (app.js): rules shortlist, the judge decides, quiet if unsure.
package org.learningkeyboard.learning.brain

import java.util.Locale

/**
 * Something worth offering in a message.
 * @property start,end the part of the message it is about (the word to replace, or the typo)
 * @property typo the spelling the typist probably meant, or null if this is not a typo
 * @property swap the saved word that could go in (positions in [fixed] for a typo), or null
 * @property fixed the message with the typo corrected, or the message itself
 */
data class Offer(
    val start: Int,
    val end: Int,
    val typed: String,
    val typo: String?,
    val swap: Suggestion?,
    val fixed: String,
) {
    /** What identifies this offer, so "skip" is remembered while the message is being written. */
    val key: String get() = if (typo != null) "typo:" + typed.lowercase(Locale.ROOT) else swap!!.key
}

class Brain(
    private val library: List<Card>,
    private val judge: Judge,
    private val spelling: SpellingList,
    private val isWord: (String) -> Boolean = { false },
) {
    private val byForm: Map<String, Card> = HashMap<String, Card>().apply {
        // the basic word wins over another card's inflected form
        library.forEach { put(it.word.lowercase(Locale.ROOT), it) }
        library.forEach { card -> card.allForms.forEach { getOrPut(it) { card } } }
    }
    private var savedKey: Set<String>? = null
    private var active = CardSet(emptyList())

    /** The library card for a word the learner typed or saved, in any of its forms. */
    fun cardFor(word: String): Card? = byForm[word.trim().lowercase(Locale.ROOT)]

    private fun cardsFor(saved: Set<String>): CardSet {
        if (saved != savedKey) {
            savedKey = saved.toSet()
            active = CardSet(saved.mapNotNull(::cardFor).distinctBy { it.id })
        }
        return active
    }

    /** The explanation for a swap: why the saved word is better than what was typed. */
    fun explain(swap: Suggestion): String = byForm[swap.word.lowercase(Locale.ROOT)]?.let { Matcher.explain(it, swap) } ?: ""

    /** The saved word's meaning and tone, for the learner who wants more than the one line. */
    fun about(swap: Suggestion): String {
        val card = byForm[swap.word.lowercase(Locale.ROOT)] ?: return ""
        val tone = when (card.tone) {
            "formal" -> " Formal: for emails and formal messages."
            "casual" -> " Casual: for chat, not formal emails."
            else -> ""
        }
        return "“${card.word}”: ${card.meaning.trimEnd('.')}.$tone"
    }

    /**
     * Everything worth offering in [message], first to last.
     * @param saved the learner's saved words
     * @param skipped offer keys the learner said no to
     * @param typing cursor position of a word still being typed (typos there are left alone)
     * @param stale returns true once the message has changed, so slow work can stop early
     */
    fun offers(message: String, saved: Set<String>, skipped: Set<String> = emptySet(), typing: Int? = null,
               stale: () -> Boolean = { false }): List<Offer> {
        val cards = cardsFor(saved)
        if (cards.cards.isEmpty()) return emptyList()
        val text = normalizeText(message)

        val passed = ArrayList<Pair<Suggestion, Double>>()
        for (s in Matcher.scan(text, cards, skipped, allCards = true)) {
            if (stale()) return emptyList()
            val sure = judge.score(text, s.start, s.end, s.insert)
            if (sure >= judge.threshold) passed.add(s to sure)
        }
        val swaps = Matcher.pick(passed, { it.first.start until it.first.end }, { it.second })
            .map { (s, _) -> Offer(s.start, s.end, text.substring(s.start, s.end), null, s, text) }

        val typos = ArrayList<Offer>()
        for (t in Typos.find(text, cards, spelling, isWord, typing)) {
            if (stale()) return emptyList()
            if ("typo:" + t.typed.lowercase(Locale.ROOT) in skipped) continue
            val pick = judge.choose(text, t.start, t.end, t.candidates) ?: continue
            if (!Typos.sure(pick)) continue
            val (fixed, uses) = Typos.uses(text, t, pick.word, cards, skipped)
            if (uses.isEmpty()) continue // only typos that lead to one of the learner's words
            // a swap on the corrected word wins over one the typo was hiding elsewhere
            val best = uses.map { it to judge.score(fixed, it.start, it.end, it.insert) }
                .filter { it.second >= judge.threshold }
                .sortedWith(compareBy<Pair<Suggestion, Double>> { it.first.elsewhere }.thenByDescending { it.second })
                .firstOrNull()?.first
            if (best == null && uses.all { it.elsewhere }) continue
            typos.add(Offer(t.start, t.end, t.typed, fixed.substring(t.start, t.start + pick.word.length), best, fixed))
        }
        return (typos + swaps).sortedBy { it.start }
    }
}

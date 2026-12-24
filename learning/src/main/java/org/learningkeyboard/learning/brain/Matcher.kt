// SPDX-License-Identifier: GPL-3.0-only
// The word rules: where in a message could a saved word go? Port of engine.js analyze()/scan().
// These only shortlist; the language model (Judge.kt) decides what is shown.
package org.learningkeyboard.learning.brain

import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/** One possible swap. [start]..[end] is the part of the message that [insert] would replace. */
data class Suggestion(
    val cardId: String,
    val word: String,          // the saved word
    val display: String,       // the form shown ("exhausted")
    val predict: Boolean,      // true: a next-word suggestion, nothing is replaced
    val score: Double,
    val trigger: String,       // the plain words the rule matched, to pick the explanation
    val replaced: String,
    val start: Int,
    val end: Int,
    val insert: String,
    val elsewhere: Boolean = false,  // for typos: a swap the typo was hiding somewhere else
) {
    val key: String get() = cardId + ":" + replaced.lowercase(Locale.ROOT)
}

/** A compiled set of cards, indexed by the last word of each trigger so a scan stays fast. */
class CardSet(val cards: List<Card>) {
    private val byLastWord = HashMap<String, MutableList<Int>>()

    init {
        cards.forEachIndexed { i, card ->
            (card.triggers + card.after).map { it.toks.last() }.distinct()
                .forEach { byLastWord.getOrPut(it) { mutableListOf() }.add(i) }
        }
    }

    internal fun endingWith(word: String): List<Card> = byLastWord[word]?.map { cards[it] } ?: emptyList()
    fun byId(id: String): Card? = cards.firstOrNull { it.id == id }
}

object Matcher {
    private const val THRESHOLD = 0.5
    private const val REPLACE_WEIGHT = 0.6
    private const val PREDICT_WEIGHT = 0.4
    private const val INTENSIFIER_BONUS = 0.15
    private const val CUE_BONUS = 0.12
    private const val CUE_MAX = 0.3

    internal val INTENSIFIERS = words("very really so soo sooo super extremely incredibly totally rly")
    // "so hungry that I ate…", "so tired I can't": the "so" belongs to what follows
    private val SO = Regex("^so+$")
    private val RESULT = words("that i he she we they it you im i'm ive i've my the")
    private val NEGATORS = words("not never no hardly barely nor wun dun aint nvr")
    private val DETERMINERS = words("a an the this that these those my your his her its our their new flat spare another every each no any some")
    private val AUX_PP = words("have has had having been be is am are was were get gets got being")
    private val BASE_CUE = words("to can could will would should must might may do does did dont didnt cant wont let lets i you we they please")
    private val PRONOUN_OBJ = words("it them him me us")

    // set phrases: the plain word stays as it is before these words ("Happy birthday", "big brother")
    private val FIXED_AFTER: Map<String, Set<String>> = mapOf(
        "happy" to words("birthday bday new eid anniversary holidays hour ending returns xmas christmas diwali easter lunar chinese journey deepavali ramadan friday weekend graduation valentines mothers fathers"),
        "big" to words("brother sister deal fan bang"), "short" to words("hair term cut story"),
        "good" to words("morning afternoon evening night luck bye"), "hot" to words("dog chocolate"),
        "little" to words("brother sister bit"), "cold" to words("war feet"),
        "calm" to words("down"), "want" to words("to"), "rush" to words("hour"), "chance" to words("of"), "fear" to words("factor"),
    )
    // before one of these, a noun card's word is really a verb ("I trip", "to fix")
    private val BEFORE_VERB = words("i we they to dont don't cant can't will would should could lets let's didnt didn't")
    private val HARD_WORK = words("work works worked working try tried trying")
    private val PERSON_OBJ = words("me him her them us you") // "it worries me" is the verb
    private val DOING = words("do does did doing")            // "do checks" is the noun
    private val BEG = words("beg begs begged begging")
    private val BEG_THEN = words("for with to")
    internal val CASUAL = words("lol lmao lmfao haha hahaha omg gonna wanna gotta ya u ur bro dude tbh idk btw yeah yep nope hey cuz coz im ok okay pls plz thx kinda sorta yo mate")
    private val FORMAL = words("dear sir madam regards sincerely kindly furthermore therefore hereby regarding attached request appreciate mr mrs ms dr colleagues accordingly")

    private val LAUGH = Regex("^(ha){2,}h?$")
    private val LOL = Regex("^lo+l$")
    private val SHOUT = Regex("!!|\\?\\?")
    private val LOWER_I = Regex("\\bi\\b")
    private val AN = Regex("^(hour|honest|honou?r|heir)", RegexOption.IGNORE_CASE)
    private val VOWEL_START = Regex("^[aeiou]", RegexOption.IGNORE_CASE)
    private val A_SOUND = Regex("^(uni|use|usu|ura|eu|one|once)", RegexOption.IGNORE_CASE)

    private fun isEmoji(cp: Int) = cp in 0x1F000..0x1FAFF || cp in 0x2600..0x27BF || cp in 0x2300..0x23FF ||
        cp in 0x2B00..0x2BFF || cp == 0xA9 || cp == 0xAE || cp == 0x203C || cp == 0x2049

    /** casual, neutral or formal, from the words of the whole message */
    fun tone(text: String): String {
        val toks = tokenize(normalizeText(text)).map { it.w }
        var casual = 0
        var formal = 0
        toks.forEachIndexed { i, w ->
            if (w in CASUAL || LAUGH.containsMatchIn(w) || LOL.containsMatchIn(w)) casual++
            if (w in FORMAL) formal++
            if (w == "would" && toks.getOrNull(i + 1) == "like") formal++
            if (w == "please" && toks.getOrNull(i + 1) == "find") formal++
        }
        if (text.indices.any { isEmoji(text.codePointAt(it)) }) casual++
        if (SHOUT.containsMatchIn(text)) casual++
        if (LOWER_I.containsMatchIn(text)) casual++
        return if (casual > formal) "casual" else if (formal > casual) "formal" else "neutral"
    }

    private fun tonePenalty(cardTone: String, messageTone: String): Double = when (cardTone) {
        "casual" -> if (messageTone == "formal") 0.45 else 0.0
        "formal" -> when (messageTone) { "casual" -> 0.4; "neutral" -> 0.45; else -> 0.0 } // formal words only in formal messages
        else -> 0.0
    }

    private fun isNegation(w: String) = w in NEGATORS || w.endsWith("n't")

    private fun needsAn(w: String) = AN.containsMatchIn(w) || (VOWEL_START.containsMatchIn(w) && !A_SOUND.containsMatchIn(w))

    private fun chooseForm(forms: List<String>, prevWord: String?): String {
        if (forms.size == 1) return forms[0]
        val p = prevWord?.let(::bare) ?: ""
        if ("pp" in forms && p in AUX_PP) return "pp"
        if ("base" in forms && (p.isEmpty() || p in BASE_CUE)) return "base"
        return if ("past" in forms) "past" else forms[0]
    }

    private fun endsWith(toks: List<Token>, seq: List<String>): Boolean =
        seq.size <= toks.size && seq.indices.all { toks[toks.size - seq.size + it].w == seq[it] }

    /** The swaps that could be offered with the cursor at [cursor], best first. */
    fun at(text: String, cursor: Int, set: CardSet, predict: Boolean = true, tone: String = tone(text),
           all: List<Token> = tokenize(text)): List<Suggestion> {
        val before = all.filter { it.start < cursor }.map {
            if (it.end <= cursor) it else Token(it.w.take(cursor - it.start), it.raw.take(cursor - it.start), it.start, cursor)
        }
        val lastBreak = charArrayOf('.', '!', '?', '\n').maxOf { text.lastIndexOf(it, cursor - 1) }
        val sentStart = lastBreak + 1
        val sent = before.filter { it.start >= sentStart }
        val last = sent.lastOrNull() ?: return emptyList()
        val gap = text.substring(last.end, cursor)
        if (gap.isNotBlank()) return emptyList()
        val after = all.filter { it.start >= cursor }
        return set.endingWith(last.w)
            .mapNotNull { evaluate(text, cursor, it, sent, last, after, all, gap.isNotEmpty(), predict, tone) }
            .sortedByDescending { it.score }
    }

    private fun evaluate(
        text: String, cursor: Int, card: Card, sent: List<Token>, last: Token, afterToks: List<Token>,
        all: List<Token>, hasSpace: Boolean, predict: Boolean, tone: String,
    ): Suggestion? {
        // 1. find the moment
        var hit: Trigger? = null
        var isPredict = false
        for (t in card.triggers) {
            if (endsWith(sent, t.toks) && (hit == null || t.toks.size > hit.toks.size)) hit = t
        }
        if (hit == null && hasSpace && predict) {
            for (a in card.after) if (endsWith(sent, a.toks) && (hit == null || a.toks.size > hit.toks.size)) { hit = a; isPredict = true }
        }
        if (hit == null) return null

        val idx = sent.size - hit.toks.size
        var spanIdx = if (isPredict) sent.size else idx
        val weight = hit.rule.weight ?: if (isPredict) PREDICT_WEIGHT else REPLACE_WEIGHT
        var score = weight

        // 2. absorb intensifiers: "so tired" → "exhausted"
        var absorbed = false
        if (!isPredict && card.intense) {
            while (spanIdx > 0 && bare(sent[spanIdx - 1].w) in INTENSIFIERS) { spanIdx--; absorbed = true }
            if (absorbed) score += INTENSIFIER_BONUS
        }
        val follower = afterToks.firstOrNull()
        if (!isPredict && sent.size - spanIdx > 1 && SO.matches(bare(sent[spanIdx].w)) && !SO.matches(bare(sent[spanIdx + 1].w)) &&
            follower != null && bare(follower.w) in RESULT && text.substring(last.end, follower.start).isBlank()) spanIdx++
        val prev = sent.getOrNull(spanIdx - 1)
        val prevW = prev?.let { bare(it.w) } ?: ""
        val next = afterToks.firstOrNull()
        val nextW = next?.let { bare(it.w) } ?: ""

        // 3. blocking rules
        val lastW = bare(last.w)
        if (!isPredict) {
            if (card.blockAtStart && spanIdx == 0) return null
            if (prev != null && isNegation(prev.w) && (card.intense || (weight < REPLACE_WEIGHT && card.pos == "adj"))) return null
            if (hit.rule.verb && hit.forms.any { it == "base" || it == "s" } && prev != null && prevW in DETERMINERS) return null
            if (card.pos == "noun" && prev != null && prev.w in BEFORE_VERB) return null
            if (card.pos == "adj" && lastW == "hard" && prev != null && prevW in HARD_WORK) return null
            if (card.pos == "noun" && next != null && nextW in PERSON_OBJ && lastW.endsWith("s")) return null
            if (hit.rule.verb && hit.forms == listOf("s") && prevW in DOING) return null
            // "I miss you so bad" means "so much": "awful" would not fit
            if (card.pos == "adj" && lastW == "bad" && (prevW in PERSON_OBJ || prevW == "it")) return null
            if (lastW in BEG && next != null && nextW !in BEG_THEN) return null
        }
        if (prev != null && prevW in card.blockBefore) return null
        if (next != null && nextW in card.blockAfter) return null
        if (!isPredict && next != null && FIXED_AFTER[lastW]?.contains(nextW) == true) return null
        val spanTok = sent.getOrNull(spanIdx) ?: last
        val firstIdx = all.indexOfFirst { it.start == spanTok.start }
        val lastIdx = all.indexOfFirst { it.start == last.start }
        for (i in max(0, firstIdx - 4) until min(all.size, lastIdx + 5)) if (stem(all[i].w) in card.blockCues) return null

        // 4. context cues
        val span = sent.drop(spanIdx).map { it.start }.toSet()
        val seen = HashSet<String>()
        for (t in all) {
            if (t.start in span) continue
            val s = stem(t.w)
            if (s in card.cues) seen.add(s)
        }
        if (seen.isNotEmpty()) score += min(CUE_MAX, seen.size * CUE_BONUS)

        // 5. tone, 6. no repeats
        score -= tonePenalty(card.tone, tone)
        if (all.any { it.start !in span && it.w in card.allForms }) return null
        score = round(max(0.0, min(1.0, score)) * 1000) / 1000
        if (score < THRESHOLD) return null

        // 7. the replacement, in the right form
        val form = chooseForm(hit.forms, prev?.w)
        val literal = hit.rule.literal
        var out = if (literal != null) {
            if (hit.rule.verb) Morphology.inflect(literal, "verb").getValue(form) else literal
        } else card.forms[form] ?: card.forms.getValue("base")
        var display = out
        var start = if (isPredict) cursor else sent[spanIdx].start
        var end = if (isPredict) cursor else last.end
        if (!isPredict && sent[spanIdx].raw.first().isUpperCase()) { out = capitalize(out); display = out }
        if (!isPredict && prev != null && (prevW == "a" || prevW == "an")) {
            val article = if (needsAn(out)) "an" else "a"
            if (article != prevW) {
                start = prev.start
                out = (if (prev.raw.startsWith("A")) capitalize(article) else article) + " " + out
            }
        }
        if (card.separable && next != null && nextW in PRONOUN_OBJ && cursor <= next.start &&
            text.substring(cursor, next.start).isBlank()) {
            val parts = out.split(" ")
            out = parts[0] + " " + next.raw + " " + parts.drop(1).joinToString(" ")
            end = next.end
        }
        return Suggestion(
            cardId = card.id, word = card.word, display = display, predict = isPredict, score = score,
            trigger = hit.rule.phrase,
            replaced = if (isPredict) "" else text.substring(sent[spanIdx].start, last.end),
            start = start, end = end, insert = if (isPredict) "$out " else out,
        )
    }

    /**
     * Every swap anywhere in the message. With [allCards], every card that could fit each place
     * (for the judge to choose between); otherwise the best rule score wins each place.
     * [typing]: cursor position of a word still being typed, which is left out.
     */
    fun scan(text: String, set: CardSet, skip: Set<String> = emptySet(), typing: Int? = null, allCards: Boolean = false): List<Suggestion> {
        val message = normalizeText(text)
        val tone = tone(message)
        val toks = tokenize(message)
        val hits = ArrayList<Suggestion>()
        for (t in toks) {
            if (typing != null && t.end == typing && t.end == message.length) continue
            val found = at(message, t.end, set, predict = false, tone = tone, all = toks)
            for (s in if (allCards) found else found.take(1)) if (s.key !in skip) hits.add(s)
        }
        return if (allCards) hits else pick(hits) { it.score }
    }

    /** Overlapping finds keep the higher rank; the result reads first to last. */
    fun <T> pick(hits: List<T>, range: (T) -> IntRange, rank: (T) -> Double): List<T> {
        val chosen = ArrayList<T>()
        for (h in hits.sortedWith(compareByDescending<T> { rank(it) }.thenBy { range(it).first })) {
            val r = range(h)
            if (chosen.none { r.first < range(it).last + 1 && range(it).first < r.last + 1 }) chosen.add(h)
        }
        return chosen.sortedBy { range(it).first }
    }

    fun pick(hits: List<Suggestion>, rank: (Suggestion) -> Double): List<Suggestion> =
        pick(hits, { it.start until it.end }, rank)

    /** The message after accepting a suggestion. */
    fun apply(text: String, s: Suggestion): String = normalizeText(text).let { it.substring(0, s.start) + s.insert + it.substring(s.end) }

    /** The line shown after the word is used: why it is better than what was typed. */
    fun explain(card: Card, s: Suggestion): String {
        card.whyFor[s.trigger]?.let { return it }
        if (card.why.isNotEmpty()) return card.why
        if (card.meaning.isEmpty()) return ""
        return "“${card.word}” means ${card.meaning.trimEnd('.')}."
    }
}

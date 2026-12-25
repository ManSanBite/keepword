// SPDX-License-Identifier: GPL-3.0-only
// Word cards: what a saved word can replace, and when it must stay quiet. Port of engine.js compile().
package org.learningkeyboard.learning.brain

import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

class Card(
    val id: String,
    val word: String,
    val pos: String,                       // adj, verb, noun, adv
    val tone: String,                      // casual, neutral, formal
    val intense: Boolean,
    val blockAtStart: Boolean,
    val meaning: String,
    val why: String,
    val whyFor: Map<String, String>,       // "tired" → why the saved word is better than it
    val arabic: String,                    // the saved word's meaning in Arabic
    val whyForArabic: Map<String, String>, // the same explanations as whyFor, in Arabic
    triggerRules: List<String>,
    afterRules: List<String>,
    cueWords: List<String>,
    blockBeforeWords: List<String>,
    blockAfterWords: List<String>,
    blockCueWords: List<String>,
    formOverrides: Map<String, String>,
    separableWord: Boolean,
) {
    val forms: Map<String, String> = Morphology.inflect(word, pos, formOverrides)
    internal val triggers: List<Trigger> = triggerRules.mapNotNull(::parseRule).flatMap(::expand)
    internal val after: List<Trigger> = afterRules.mapNotNull(::parseRule)
        .map { Trigger(it.phrase.split(Regex("\\s+")), listOf(it.asForm), it) }
    internal val allForms: Set<String> = forms.values.map { it.lowercase(Locale.ROOT) }.toSet()
    internal val cues: Set<String> = cueWords.map(::stem).toSet()
    internal val blockBefore: Set<String> = blockBeforeWords.toSet()
    internal val blockAfter: Set<String> = blockAfterWords.toSet()
    internal val blockCues: Set<String> = blockCueWords.map(::stem).toSet()
    internal val separable: Boolean = pos == "verb" && word.trim().contains(Regex("\\s")) && separableWord

    companion object {
        private fun strings(o: Any?, splitOn: Regex): List<String> = when (o) {
            is JSONArray -> (0 until o.length()).map { o.getString(it) }
            is String -> o.split(splitOn)
            else -> emptyList()
        }

        private fun wordList(o: Any?): List<String> =
            strings(o, Regex("[\\s,]+")).map { normalizeText(it).lowercase(Locale.ROOT).trim() }.filter { it.isNotEmpty() }

        private fun map(o: JSONObject?): Map<String, String> =
            o?.keys()?.asSequence()?.associateWith { o.getString(it) } ?: emptyMap()

        fun from(o: JSONObject): Card {
            val tone = o.optString("tone", "neutral")
            val word = o.getString("word")
            return Card(
                id = o.optString("id").ifEmpty { word },
                word = word,
                pos = o.optString("pos", "adj"),
                tone = if (tone in listOf("casual", "neutral", "formal")) tone else "neutral",
                intense = o.optBoolean("intense"),
                blockAtStart = o.optBoolean("blockAtStart"),
                meaning = o.optString("meaning"),
                why = o.optString("why"),
                whyFor = map(o.optJSONObject("whyFor")),
                arabic = o.optString("ar"),
                whyForArabic = map(o.optJSONObject("whyForAr")),
                triggerRules = strings(o.opt("triggers"), Regex("\n")),
                afterRules = strings(o.opt("after"), Regex("\n")),
                cueWords = wordList(o.opt("cues")),
                blockBeforeWords = wordList(o.opt("blockBefore")),
                blockAfterWords = wordList(o.opt("blockAfter")),
                blockCueWords = wordList(o.opt("blockCues")),
                formOverrides = map(o.optJSONObject("forms")),
                separableWord = o.optBoolean("separable", true),
            )
        }

        /** The library shipped with the keyboard (library.json). */
        fun library(json: String): List<Card> {
            val cards = JSONObject(json).getJSONArray("cards")
            return (0 until cards.length()).map { from(cards.getJSONObject(it)) }
        }
    }
}

/**
 * One "replaces" line: `tired -> pp`, `~tire`, `~think [base,s]`, `funny @0.4`, `excited to => eager to`.
 */
internal class Rule(
    val weight: Double?,
    val asForm: String,
    val literal: String?,
    val verb: Boolean,
    val only: List<String>?,
    val phrase: String,
)

internal class Trigger(val toks: List<String>, val forms: List<String>, val rule: Rule)

private val LITERAL = Regex("=>\\s*(.+)$")
private val WEIGHT = Regex("@\\s*([0-9.]+)")
private val ONLY = Regex("\\[([^\\]]*)\\]")
private val AS_FORM = Regex("->\\s*(\\w+)\\s*$")

internal fun parseRule(line: String): Rule? {
    var s = line.trim()
    if (s.isEmpty() || s.startsWith("#")) return null
    var weight: Double? = null
    var asForm = "base"
    var literal: String? = null
    var verb = false
    var only: List<String>? = null
    LITERAL.find(s)?.let { literal = it.groupValues[1].trim(); s = s.substring(0, it.range.first).trim() }
    WEIGHT.find(s)?.let { weight = it.groupValues[1].toDouble(); s = s.replaceFirst(it.value, "").trim() }
    ONLY.find(s)?.let { m -> only = m.groupValues[1].split(Regex("[\\s,]+")).filter { it.isNotEmpty() }; s = s.replaceFirst(m.value, "").trim() }
    AS_FORM.find(s)?.let { asForm = it.groupValues[1]; s = s.substring(0, it.range.first).trim() }
    if (s.startsWith("~")) { verb = true; s = s.substring(1).trim() }
    val phrase = normalizeText(s).lowercase(Locale.ROOT)
    return if (phrase.isEmpty()) null else Rule(weight, asForm, literal, verb, only, phrase)
}

/** The concrete word sequences a rule matches, each with the form(s) it maps to. */
private fun expand(rule: Rule): List<Trigger> {
    if (!rule.verb) return listOf(Trigger(rule.phrase.split(Regex("\\s+")), listOf(rule.asForm), rule))
    val forms = Morphology.inflect(rule.phrase, "verb")
    val byText = LinkedHashMap<String, MutableList<String>>()
    for (k in listOf("base", "s", "past", "pp", "ing")) {
        if (rule.only != null && k !in rule.only) continue
        byText.getOrPut(forms.getValue(k)) { mutableListOf() }.add(k)
    }
    return byText.map { (text, keys) -> Trigger(text.split(Regex("\\s+")), keys, rule) }
}

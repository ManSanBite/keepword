// SPDX-License-Identifier: GPL-3.0-only
// Text helpers and English word forms. A line-by-line port of the model lab's engine.js:
// keep the two in step (BrainParityTest compares them).
package org.learningkeyboard.learning.brain

import java.util.Locale

data class Token(val w: String, val raw: String, val start: Int, val end: Int)

private val APOSTROPHES = Regex("[\u2018\u2019\u02BC`]")
private val WORD = Regex("[A-Za-z]+(?:'[A-Za-z]+)*")

fun normalizeText(s: String): String = APOSTROPHES.replace(s, "'")

fun tokenize(text: String): List<Token> =
    WORD.findAll(text).map { Token(it.value.lowercase(Locale.ROOT), it.value, it.range.first, it.range.last + 1) }.toList()

internal fun words(s: String): Set<String> = s.split(Regex("\\s+")).filter { it.isNotEmpty() }.toSet()

internal fun bare(w: String): String = w.replace("'", "")

internal fun stem(word: String): String {
    val w = bare(word)
    return when {
        w.length > 4 && w.endsWith("ies") -> w.dropLast(3) + "y"
        w.length > 5 && w.endsWith("ing") -> w.dropLast(3)
        w.length > 4 && w.endsWith("ed") -> w.dropLast(2)
        w.length > 4 && w.endsWith("es") -> w.dropLast(2)
        w.length > 3 && w.endsWith("s") && !w.endsWith("ss") -> w.dropLast(1)
        else -> w
    }
}

internal fun capitalize(w: String): String = w.replaceFirstChar { it.uppercaseChar() }

/** The forms of a word or phrase. Phrasal verbs inflect their first word: figure out → figured out. */
object Morphology {
    private val IRREGULAR: Map<String, Pair<String, String>> = (
        "be was been|have had had|do did done|go went gone|get got got|make made made|take took taken|see saw seen|" +
            "come came come|know knew known|think thought thought|give gave given|find found found|tell told told|" +
            "feel felt felt|leave left left|keep kept kept|begin began begun|break broke broken|bring brought brought|" +
            "buy bought bought|catch caught caught|choose chose chosen|drive drove driven|eat ate eaten|fall fell fallen|" +
            "fight fought fought|fly flew flown|forget forgot forgotten|forgive forgave forgiven|grow grew grown|" +
            "hear heard heard|hide hid hidden|hold held held|hurt hurt hurt|lead led led|lose lost lost|meet met met|" +
            "pay paid paid|put put put|ride rode ridden|rise rose risen|run ran run|say said said|sell sold sold|" +
            "send sent sent|set set set|shake shook shaken|shut shut shut|sing sang sung|sit sat sat|sleep slept slept|" +
            "speak spoke spoken|spend spent spent|stand stood stood|steal stole stolen|swim swam swum|teach taught taught|" +
            "tear tore torn|throw threw thrown|understand understood understood|wake woke woken|wear wore worn|win won won|" +
            "write wrote written|seek sought sought|bear bore borne|cut cut cut|let let let|read read read|mean meant meant|" +
            "build built built|lend lent lent|deal dealt dealt|draw drew drawn|show showed shown|hit hit hit|cost cost cost|" +
            "quit quit quit|spread spread spread|strive strove striven|forbid forbade forbidden|undertake undertook undertaken"
        ).split("|").map { it.split(" ") }.associate { it[0] to (it[1] to it[2]) }

    private val PREFIXES = listOf("over", "under", "with", "for", "mis", "out", "re", "up")
    private val STRESS_FINAL = words("prefer admit commit regret occur refer control forget begin permit submit omit upset compel expel propel equip patrol enrol fulfil distil instil appal transfer deter incur confer rebel")
    private val VOWEL_GROUP = Regex("[aeiouy]+")
    private val CVC = Regex("[^aeiou][aeiou][^aeiouwxy]$")
    private val TWO_VOWELS = Regex("[aeiou]{2}[^aeiou]$")

    private fun doubles(w: String) = CVC.containsMatchIn(w) && !TWO_VOWELS.containsMatchIn(w) &&
        (VOWEL_GROUP.findAll(w).count() == 1 || w in STRESS_FINAL)

    private fun irregular(w: String): Pair<String, String>? {
        IRREGULAR[w]?.let { return it }
        for (p in PREFIXES) {
            if (!w.startsWith(p)) continue
            IRREGULAR[w.substring(p.length)]?.let { return (p + it.first) to (p + it.second) }
        }
        return null
    }

    private fun consonantY(w: String) = w.length >= 2 && w.endsWith("y") && w[w.length - 2] !in "aeiou"

    private fun verbForms(w: String): LinkedHashMap<String, String> {
        val irr = irregular(w)
        val s = when {
            w == "be" -> "is"
            w == "have" -> "has"
            Regex("(s|x|z|ch|sh)$").containsMatchIn(w) || w == "go" || w == "do" -> w + "es"
            consonantY(w) -> w.dropLast(1) + "ies"
            else -> w + "s"
        }
        val ed = when {
            w.endsWith("e") -> w + "d"
            consonantY(w) -> w.dropLast(1) + "ied"
            doubles(w) -> w + w.last() + "ed"
            else -> w + "ed"
        }
        val ing = when {
            w == "be" -> "being"
            w.endsWith("ie") -> w.dropLast(2) + "ying"
            w.endsWith("e") && !Regex("(ee|ye|oe)$").containsMatchIn(w) -> w.dropLast(1) + "ing"
            doubles(w) -> w + w.last() + "ing"
            else -> w + "ing"
        }
        return linkedMapOf("base" to w, "s" to s, "past" to (irr?.first ?: ed), "pp" to (irr?.second ?: ed), "ing" to ing)
    }

    fun plural(w: String): String {
        val irregular = mapOf("man" to "men", "woman" to "women", "child" to "children", "person" to "people",
            "foot" to "feet", "tooth" to "teeth", "mouse" to "mice")
        irregular[w]?.let { return it }
        return when {
            Regex("(s|x|z|ch|sh)$").containsMatchIn(w) -> w + "es"
            consonantY(w) -> w.dropLast(1) + "ies"
            else -> w + "s"
        }
    }

    fun inflect(word: String, pos: String, overrides: Map<String, String> = emptyMap()): Map<String, String> {
        val clean = word.trim().lowercase(Locale.ROOT)
        val parts = clean.split(Regex("\\s+"))
        val head = parts[0]
        val tail = parts.drop(1).joinToString(" ")
        fun join(h: String) = if (tail.isEmpty()) h else "$h $tail"
        val forms = LinkedHashMap<String, String>()
        when (pos) {
            "verb" -> verbForms(head).forEach { (k, v) -> forms[k] = join(v) }
            "noun" -> {
                forms["base"] = clean
                forms["pl"] = if (tail.isEmpty()) plural(clean) else clean
            }
            else -> forms["base"] = clean
        }
        forms.putAll(overrides)
        return forms
    }
}

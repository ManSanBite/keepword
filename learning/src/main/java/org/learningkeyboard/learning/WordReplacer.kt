package org.learningkeyboard.learning

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

/**
 * Finds a saved word that can replace a word the user typed, in the grammar form that fits.
 *
 * Example: the user saved "exhaust". They type "tired" (an adjective). The thesaurus says
 * "exhausted" can replace "tired", and "exhausted" is a form of the saved "exhaust", so the
 * answer is "exhausted". For "tiring" the answer is "exhausting".
 *
 * Phase 1 works on single words with the WordNet thesaurus (English only). It does not read
 * the sentence yet, so it can not tell two meanings of the same word apart; Phase 2 adds that.
 *
 * @param isKnownWord tells if the keyboard dictionary knows a word; a made-up form is never offered
 */
class WordReplacer(private val thesaurus: Thesaurus, private val isKnownWord: (String) -> Boolean) {

    /** How a typed word relates to a dictionary entry: its lemma, part of speech and form. */
    data class Analysis(val lemma: String, val pos: Char, val form: Form)

    enum class Form { BASE, S, ED, ING, ER, EST, IRREGULAR }

    /** All surface forms of the saved words, mapped to the saved word. Rebuild when saved words change. */
    class SavedForms(val byForm: Map<String, String>)

    fun savedForms(savedWords: Collection<String>): SavedForms {
        val map = HashMap<String, String>()
        for (saved in savedWords) {
            val s = saved.lowercase()
            if (s.contains(' ')) continue
            map[s] = s
            for (a in analyze(s)) {
                if (a.lemma !in map) map[a.lemma] = s
                for (form in Form.entries) {
                    if (form == Form.BASE || form == Form.IRREGULAR) continue
                    inflect(a.lemma, a.pos, form)?.let { if (it !in map) map[it] = s }
                }
            }
        }
        return SavedForms(map)
    }

    /**
     * The saved word, in the right form, that can replace [typed], or null.
     * Keeps the typed word's capital first letter.
     */
    fun replacementFor(typed: String, saved: SavedForms): String? {
        if (saved.byForm.isEmpty() || typed.length < 2) return null
        val word = typed.lowercase()
        if (saved.byForm.containsKey(word)) return null // already one of the saved words
        val analyses = likelyAnalyses(word)
        for (a in analyses) {
            for (related in thesaurus.related(a.lemma, a.pos)) {
                val out = when (a.form) {
                    Form.BASE -> related
                    Form.IRREGULAR -> continue
                    else -> inflect(related, a.pos, a.form) ?: continue
                }
                if (out != word && saved.byForm.containsKey(out)) {
                    return if (typed.first().isUpperCase()) out.replaceFirstChar { it.uppercaseChar() } else out
                }
            }
        }
        return null
    }

    /**
     * Analyses of a typed word, keeping only parts of speech in which the word is commonly used:
     * "spent" is nearly always the verb "spend", so its rare adjective sense ("exhausted") is dropped.
     */
    fun likelyAnalyses(word: String): List<Analysis> {
        val all = analyze(word)
        if (all.size < 2) return all
        val weights = all.map { thesaurus.count(it.lemma, it.pos) + 1 }
        val max = weights.max()
        return all.filterIndexed { i, _ -> weights[i] * 4 >= max }
    }

    /** Every way [word] can be a form of a thesaurus entry (like WordNet's morphy). */
    fun analyze(word: String): List<Analysis> {
        val result = LinkedHashSet<Analysis>()
        for (pos in POS) if (thesaurus.has(word, pos)) result += Analysis(word, pos, Form.BASE)
        thesaurus.irregular(word).forEach { (lemma, pos) -> result += Analysis(lemma, pos, Form.IRREGULAR) }
        for ((suffix, replacement, pos, form) in DETACH_RULES) {
            if (!word.endsWith(suffix) || word.length <= suffix.length + 1) continue
            val stem = word.dropLast(suffix.length)
            val candidates = buildList {
                add(stem + replacement)
                // stopped -> stop, bigger -> big
                if (replacement.isEmpty() && stem.length > 2 && stem.last() == stem[stem.length - 2]) add(stem.dropLast(1))
            }
            for (lemma in candidates) if (thesaurus.has(lemma, pos)) result += Analysis(lemma, pos, form)
        }
        return result.toList()
    }

    /** Regular inflection, checked against the keyboard dictionary. Irregular lemmas are skipped. */
    fun inflect(lemma: String, pos: Char, form: Form): String? {
        if (form == Form.BASE) return lemma
        if (pos == 'v' && form !in VERB_FORMS) return null
        if (pos == 'a' && form !in ADJECTIVE_FORMS) return null
        if (pos == 'r') return null
        if (thesaurus.hasIrregularForms(lemma, pos) && form != Form.S && form != Form.ING) return null
        val consonantY = lemma.length > 1 && lemma.last() == 'y' && lemma[lemma.length - 2] !in VOWELS
        val options = when (form) {
            Form.S -> listOf(
                when {
                    lemma.endsWith("s") || lemma.endsWith("x") || lemma.endsWith("z")
                        || lemma.endsWith("ch") || lemma.endsWith("sh") -> lemma + "es"
                    consonantY -> lemma.dropLast(1) + "ies"
                    else -> lemma + "s"
                }
            )
            Form.ED, Form.ER, Form.EST -> {
                val suffix = when (form) { Form.ED -> "ed"; Form.ER -> "er"; else -> "est" }
                when {
                    lemma.endsWith("e") -> listOf(lemma + suffix.drop(1))
                    consonantY -> listOf(lemma.dropLast(1) + "i" + suffix)
                    else -> listOf(lemma + suffix, lemma + lemma.last() + suffix)
                }
            }
            Form.ING -> when {
                lemma.endsWith("ie") -> listOf(lemma.dropLast(2) + "ying")
                lemma.endsWith("e") && !lemma.endsWith("ee") && !lemma.endsWith("ye") && !lemma.endsWith("oe") ->
                    listOf(lemma.dropLast(1) + "ing")
                else -> listOf(lemma + "ing", lemma + lemma.last() + "ing")
            }
            else -> emptyList()
        }
        return options.firstOrNull(isKnownWord)
    }

    private data class Rule(val suffix: String, val replacement: String, val pos: Char, val form: Form)

    companion object {
        private val POS = charArrayOf('a', 'v', 'r')
        private val VOWELS = setOf('a', 'e', 'i', 'o', 'u')
        private val VERB_FORMS = setOf(Form.S, Form.ED, Form.ING)
        private val ADJECTIVE_FORMS = setOf(Form.ER, Form.EST)
        private val DETACH_RULES = listOf(
            Rule("ies", "y", 'v', Form.S), Rule("es", "e", 'v', Form.S), Rule("es", "", 'v', Form.S), Rule("s", "", 'v', Form.S),
            Rule("ied", "y", 'v', Form.ED), Rule("ed", "e", 'v', Form.ED), Rule("ed", "", 'v', Form.ED),
            Rule("ying", "ie", 'v', Form.ING), Rule("ing", "e", 'v', Form.ING), Rule("ing", "", 'v', Form.ING),
            Rule("ier", "y", 'a', Form.ER), Rule("er", "", 'a', Form.ER), Rule("er", "e", 'a', Form.ER),
            Rule("iest", "y", 'a', Form.EST), Rule("est", "", 'a', Form.EST), Rule("est", "e", 'a', Form.EST),
        )
    }
}

/** The on-phone thesaurus: for each word and part of speech, the words that can replace it. */
class Thesaurus private constructor(
    private val entries: Map<String, Entry>,
    private val irregularForms: Map<String, List<Pair<String, Char>>>,
    private val lemmasWithIrregularForms: Set<String>,
) {
    private class Entry(val count: Int, val related: List<String>)

    fun has(lemma: String, pos: Char) = entries.containsKey(key(lemma, pos))
    fun count(lemma: String, pos: Char) = entries[key(lemma, pos)]?.count ?: 0
    fun related(lemma: String, pos: Char): List<String> = entries[key(lemma, pos)]?.related ?: emptyList()
    fun irregular(form: String): List<Pair<String, Char>> = irregularForms[form] ?: emptyList()
    fun hasIrregularForms(lemma: String, pos: Char) = key(lemma, pos) in lemmasWithIrregularForms

    companion object {
        private fun key(lemma: String, pos: Char) = "$lemma|$pos"

        /**
         * Reads the files built by tools/build_thesaurus.py. They are plain text because the Android
         * build unpacks .gz assets, so a .gz name is not found on the phone. Takes a moment: call it off the UI thread.
         */
        fun load(thesaurus: InputStream, exceptions: InputStream): Thesaurus {
            val entries = HashMap<String, Entry>(32_000)
            lines(thesaurus) { line ->
                val parts = line.split('\t')
                if (parts.size == 3) {
                    val related = if (parts[2].isEmpty()) emptyList() else parts[2].split(',')
                    entries[parts[0]] = Entry(parts[1].toIntOrNull() ?: 0, related)
                }
            }
            val irregular = HashMap<String, MutableList<Pair<String, Char>>>()
            val lemmas = HashSet<String>()
            lines(exceptions) { line ->
                val parts = line.split('\t')
                val lemmaAndPos = parts.getOrNull(1)?.split('|')
                if (parts.size == 2 && lemmaAndPos?.size == 2 && lemmaAndPos[1].isNotEmpty()) {
                    irregular.getOrPut(parts[0]) { ArrayList(1) } += lemmaAndPos[0] to lemmaAndPos[1][0]
                    lemmas += parts[1]
                }
            }
            return Thesaurus(entries, irregular, lemmas)
        }

        /** For tests: entries as "lemma|pos" to (count, related words). */
        fun of(entries: Map<String, Pair<Int, List<String>>>, irregular: Map<String, String> = emptyMap()): Thesaurus =
            Thesaurus(
                entries.mapValues { Entry(it.value.first, it.value.second) },
                irregular.entries.groupBy({ it.key }) { val (l, p) = it.value.split('|'); l to p[0] },
                irregular.values.toSet(),
            )

        private inline fun lines(input: InputStream, block: (String) -> Unit) {
            BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { r ->
                while (true) {
                    val line = r.readLine() ?: break
                    if (line.isEmpty() || line.startsWith("#")) continue
                    block(line)
                }
            }
        }
    }
}

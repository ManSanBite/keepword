package org.learningkeyboard.learning

/**
 * Rules for the "+ word" quick-save button: which typed words are worth offering, and how
 * to pick a spelling fix. The keyboard supplies the dictionary facts (word frequencies and
 * spelling suggestions); these rules only decide. No network, no Android.
 *
 * Frequencies are the keyboard dictionary's 0 to 255 scale; [NOT_IN_DICTIONARY] means the
 * main dictionary does not know the word.
 */
object QuickSaveRules {
    const val NOT_IN_DICTIONARY = -1

    /**
     * Words at or above this frequency are everyday words (roughly the most common 2,000),
     * so they are not offered. A first guess; tune it on a phone.
     */
    const val COMMON_WORD_MIN_FREQUENCY = 160

    /** Shortest word worth offering. */
    const val MIN_LENGTH = 3

    /** A spelling fix may differ from what was typed by at most this many letters. */
    const val MAX_FIX_DISTANCE = 2

    /** After the button is ignored this many times for a word, that word is not offered again. */
    const val IGNORES_BEFORE_MUTE = 2

    /** Letters only (any script), plus an inner apostrophe or hyphen. No digits, links or emoji. */
    fun isWordShaped(word: String): Boolean {
        if (word.length < MIN_LENGTH) return false
        if (!word.first().isLetter() || !word.last().isLetter()) return false
        return word.all { it.isLetter() || it == '\'' || it == '’' || it == '-' }
    }

    /** True for a name such as "Paris": capitalized, and only the capitalized form is a known word. */
    fun looksLikeName(word: String, lowerCaseFrequency: Int): Boolean =
        word.first().isUpperCase() && word.drop(1).any { it.isLowerCase() } && lowerCaseFrequency == NOT_IN_DICTIONARY

    fun isCommon(frequency: Int): Boolean = frequency >= COMMON_WORD_MIN_FREQUENCY

    /**
     * Picks the spelling fix for [typed] from the dictionary's suggestions, best first.
     * A fix must be a known word ([frequencyOf] not [NOT_IN_DICTIONARY]), word-shaped and close
     * to what was typed. Returns null if none qualifies.
     */
    fun pickSpellingFix(typed: String, suggestionsBestFirst: List<String>, frequencyOf: (String) -> Int): String? {
        val t = typed.lowercase()
        return suggestionsBestFirst.asSequence()
            .map { it.lowercase() }
            .filter { it != t && isWordShaped(it) }
            .filter { frequencyOf(it) != NOT_IN_DICTIONARY }
            .firstOrNull { editDistance(t, it) <= MAX_FIX_DISTANCE }
    }

    /** Levenshtein distance; swapping two neighbouring letters counts as one change. */
    fun editDistance(a: String, b: String): Int {
        val rows = a.length + 1
        val cols = b.length + 1
        val d = Array(rows) { IntArray(cols) }
        for (i in 0 until rows) d[i][0] = i
        for (j in 0 until cols) d[0][j] = j
        for (i in 1 until rows) {
            for (j in 1 until cols) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    v = minOf(v, d[i - 2][j - 2] + 1)
                }
                d[i][j] = v
            }
        }
        return d[a.length][b.length]
    }
}

/** Counts how often the quick-save button was ignored per word, so it stops offering it. In memory only. */
class IgnoreTracker(private val ignoresBeforeMute: Int = QuickSaveRules.IGNORES_BEFORE_MUTE) {
    private val counts = HashMap<String, Int>()

    fun onIgnored(word: String) {
        val k = word.lowercase()
        counts[k] = (counts[k] ?: 0) + 1
    }

    fun isMuted(word: String): Boolean = (counts[word.lowercase()] ?: 0) >= ignoresBeforeMute
}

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
     * Words at or above this frequency are everyday words, so they are not offered.
     * In HeliBoard's English (US) dictionary, 126 is the frequency of the 3,000th most common
     * word ("apartment"); "weather" (132) is not offered, "brilliant" (115) is.
     */
    const val COMMON_WORD_MIN_FREQUENCY = 126

    /**
     * A misspelled word shows the user is still learning it, so its fix is offered unless it is one
     * of the few hundred most common words. 150 is about the 400th word ("because" is 160).
     */
    const val VERY_COMMON_WORD_MIN_FREQUENCY = 150

    /** Shortest word worth offering. */
    const val MIN_LENGTH = 3

    /** A spelling fix may differ from what was typed by at most this many letters (more for long words). */
    fun maxFixDistance(length: Int): Int = maxOf(2, (length + 1) / 3)

    /** After the button is ignored this many times for a word, that word is not offered again. */
    const val IGNORES_BEFORE_MUTE = 2

    /** A letter (any script), an apostrophe or a hyphen. */
    fun isWordChar(c: Char): Boolean = c.isLetter() || c == '\'' || c == '’' || c == '-'

    /** Letters only (any script), plus an inner apostrophe or hyphen. No digits, links or emoji. */
    fun isWordShaped(word: String, minLength: Int = MIN_LENGTH): Boolean {
        if (word.length < minLength) return false
        if (!word.first().isLetter() || !word.last().isLetter()) return false
        return word.all(::isWordChar)
    }

    /**
     * True for a name such as "Paris": capitalized, and the dictionary knows only the capitalized form.
     * A capitalized typo such as "Briliant" is not a name: the dictionary knows neither form.
     */
    fun looksLikeName(word: String, frequency: Int, lowerCaseFrequency: Int): Boolean =
        word.first().isUpperCase() && word.drop(1).any { it.isLowerCase() }
            && frequency != NOT_IN_DICTIONARY && lowerCaseFrequency == NOT_IN_DICTIONARY

    fun isArabic(word: String): Boolean = word.any { it in '\u0600'..'\u06FF' }

    /** Arabic everyday and function words, never offered (there is no Arabic dictionary in the app yet). */
    fun isCommonArabic(word: String): Boolean = TextNormalizer.normalize(word) in arabicCommonWords

    private val arabicCommonWords: Set<String> = (
        "في من على الى إلى عن مع هذا هذه ذلك تلك هو هي هم هن انا أنا انت أنت انتي أنتي نحن انتم أنتم " +
        "كان كانت يكون تكون كانوا ليس ليست لم لن لا ما ماذا لماذا كيف متى اين أين اي أي كل بعض " +
        "او أو ثم بل لكن لكن قد لقد ان أن إن انه أنه إنه الذي التي الذين اللي يا اذا إذا لو حتى " +
        "عند عندي عندك عنده بين قبل بعد فوق تحت هنا هناك الان الآن اليوم امس أمس بكرة غدا غداً " +
        "نعم لا ايوه اه آه طيب تمام شكرا شكراً مرحبا السلام عليكم وعليكم ان شاء الله الله الحمد لله " +
        "و ف ب ل ك به بها بهم له لها لهم لي لك منه منها فيه فيها عليه عليها اني إني انك إنك " +
        "جدا جداً كثير قليل شي شيء حاجة واحد اثنين كمان برضه بس مش مو هيك كده كذا ايش شو وين " +
        "يعني والله ابي أبي ابغى أبغى عايز عاوز بدي اريد أريد"
    ).split(' ').filter { it.isNotBlank() }.map { TextNormalizer.normalize(it) }.toSet()

    fun isCommon(frequency: Int): Boolean = frequency >= COMMON_WORD_MIN_FREQUENCY

    fun isVeryCommon(frequency: Int): Boolean = frequency >= VERY_COMMON_WORD_MIN_FREQUENCY

    /**
     * Picks the spelling fix for [typed] from the dictionary's suggestions.
     * A fix must be a known word ([frequencyOf] not [NOT_IN_DICTIONARY]), word-shaped and close
     * to what was typed. Among those, the one with the lowest [fixCost] wins: learners mostly get
     * the start of a word right and mix up vowels or neighbouring keys, so "purches" is "purchase",
     * not "porches". Returns null if none qualifies.
     */
    fun pickSpellingFix(typed: String, suggestions: List<String>, frequencyOf: (String) -> Int): String? {
        val t = typed.lowercase()
        return suggestions.asSequence()
            .map { it.lowercase() }
            .distinct()
            .filter { it != t && isWordShaped(it) && editDistance(t, it) <= maxFixDistance(t.length) }
            .map { it to frequencyOf(it) }
            .filter { it.second != NOT_IN_DICTIONARY }
            .minByOrNull { (word, frequency) -> fixCost(t, word, frequency) }
            ?.first
    }

    /**
     * How unlikely it is that [typed] was meant to be [word]: [spellingCost] less a little for
     * more common words (up to 0.5 for the most common).
     */
    fun fixCost(typed: String, word: String, frequency: Int): Double =
        spellingCost(typed, word) - 0.5 * frequency.coerceIn(0, 255) / 255.0

    /**
     * Edit distance with learner-friendly costs. A changed vowel, a neighbouring key, or a missing or
     * extra vowel or "h" costs less than other changes. A change in the first third of the word costs more
     * and one in the last third less, since the start of a word is rarely wrong.
     */
    fun spellingCost(typed: String, word: String): Double {
        val a = typed.lowercase()
        val b = word.lowercase()
        fun weight(i: Int) = when {
            a.isEmpty() -> 1.0
            i * 3 < a.length -> 1.5
            i * 3 >= a.length * 2 -> 0.6
            else -> 1.0
        }
        val d = Array(a.length + 1) { DoubleArray(b.length + 1) }
        for (i in 1..a.length) d[i][0] = d[i - 1][0] + insertCost(a[i - 1]) * weight(i - 1)
        for (j in 1..b.length) d[0][j] = d[0][j - 1] + insertCost(b[j - 1]) * weight(0)
        for (i in 1..a.length) {
            val w = weight(i - 1)
            for (j in 1..b.length) {
                val sub = if (a[i - 1] == b[j - 1]) 0.0 else substituteCost(a[i - 1], b[j - 1]) * w
                var v = minOf(
                    d[i - 1][j] + insertCost(a[i - 1]) * w,
                    d[i][j - 1] + insertCost(b[j - 1]) * w,
                    d[i - 1][j - 1] + sub,
                )
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    // two letters swapped; swapped vowels ("wierd") are the most common
                    val swap = if (a[i - 1] in VOWELS && a[i - 2] in VOWELS) 0.5 else 0.7
                    v = minOf(v, d[i - 2][j - 2] + swap * w)
                }
                d[i][j] = v
            }
        }
        return d[a.length][b.length]
    }

    private const val VOWELS = "aeiouy"

    // a missing or extra vowel or silent "h" ("exausted") is a cheap mistake
    private fun insertCost(c: Char) = if (c in VOWELS || c == 'h') 0.6 else 1.0

    private fun substituteCost(x: Char, y: Char) = when {
        x in VOWELS && y in VOWELS -> 0.6
        areNeighbourKeys(x, y) -> 0.6
        else -> 1.0
    }

    private val qwertyRows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")

    /** True if [x] and [y] touch on a QWERTY keyboard (same row next to each other, or the row above or below). */
    fun areNeighbourKeys(x: Char, y: Char): Boolean {
        fun pos(c: Char): Pair<Int, Int>? {
            for ((row, keys) in qwertyRows.withIndex()) keys.indexOf(c).let { if (it >= 0) return row to it }
            return null
        }
        val (rx, cx) = pos(x) ?: return false
        val (ry, cy) = pos(y) ?: return false
        return when (kotlin.math.abs(rx - ry)) {
            0 -> kotlin.math.abs(cx - cy) == 1
            // each row sits about half a key to the right of the one above
            1 -> if (rx < ry) cy == cx || cy == cx - 1 else cx == cy || cx == cy - 1
            else -> false
        }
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

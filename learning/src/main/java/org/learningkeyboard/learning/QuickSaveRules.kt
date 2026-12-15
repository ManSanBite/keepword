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
            .firstOrNull { editDistance(t, it) <= maxFixDistance(t.length) }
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

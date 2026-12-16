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
     * A word the dictionary knows but rates below this is obscure ("hallo", "hullo"), so it is
     * more likely a slip for a nearby word than a word the user meant.
     */
    const val OBSCURE_WORD_MAX_FREQUENCY = 50

    /** A known but obscure word is treated as a typo only if a fix costs at most this ([spellingCost]). */
    const val OBSCURE_WORD_MAX_FIX_COST = 1.0

    /** Shortest word worth offering. */
    const val MIN_LENGTH = 3

    /** A spelling fix may differ from what was typed by at most this many letters (more for long words). */
    fun maxFixDistance(length: Int): Int = maxOf(2, (length + 1) / 3)

    /** After the button is ignored this many times for a word, that word is not offered again that day. */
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

    /**
     * True if the word at [start] until [end] in [text] is part of a link, email, @name or #tag
     * ("com" in "https://x.com", "friend" in "@friend"): the text between the spaces around it has
     * '@', '#' or "//" in it, or a '.' between two letters or digits.
     */
    fun isInsideLink(text: CharSequence, start: Int, end: Int): Boolean {
        var from = start
        while (from > 0 && !text[from - 1].isWhitespace()) from--
        var to = end
        while (to < text.length && !text[to].isWhitespace()) to++
        for (i in from until to) {
            val c = text[i]
            if (c == '@' || c == '#') return true
            if (c == '/' && i + 1 < to && text[i + 1] == '/') return true // "https://", "//cdn"
            if (c == '.' && i > from && i + 1 < to && text[i - 1].isLetterOrDigit() && text[i + 1].isLetterOrDigit()) return true
        }
        return false
    }

    /** The word at the end of [text] (spaces and punctuation after it are allowed), or null if none or in a link. */
    fun lastWord(text: CharSequence): String? {
        var end = text.length
        while (end > 0 && !text[end - 1].isLetter()) {
            if (text.length - end > 3) return null
            end--
        }
        var start = end
        while (start > 0 && isWordChar(text[start - 1])) start--
        val word = text.substring(start, end).trimStart('\'', '’', '-')
        return word.takeIf { isWordShaped(it, minLength = 2) && !isInsideLink(text, start, end) }
    }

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

    fun isObscure(frequency: Int): Boolean = frequency in 0 until OBSCURE_WORD_MAX_FREQUENCY

    /**
     * True if [typed] is [word] with one slip of the finger: a letter doubled or added next to its
     * own key, a neighbouring key hit instead, or two letters swapped. Such a slip says nothing about
     * whether the user knows the word ("hhello"), unlike a spelling mistake ("purches").
     */
    fun isTypingSlip(typed: String, word: String): Boolean {
        val a = typed.lowercase()
        val b = word.lowercase()
        if (editDistance(a, b) != 1) return false
        if (a.length == b.length) {
            val diff = a.indices.filter { a[it] != b[it] }
            return when (diff.size) {
                1 -> areNeighbourKeys(a[diff[0]], b[diff[0]])
                2 -> diff[1] == diff[0] + 1 && a[diff[0]] == b[diff[1]] && a[diff[1]] == b[diff[0]]
                else -> false
            }
        }
        if (a.length != b.length + 1) return false // a missing letter is a spelling mistake
        // one extra letter in what was typed: a double ("hhello") or a neighbour of the letter beside it
        val i = a.indices.first { it >= b.length || a[it] != b[it] }
        val extra = a[i]
        val before = a.getOrNull(i - 1)
        val after = a.getOrNull(i + 1)
        return extra == before || extra == after
            || (before != null && areNeighbourKeys(extra, before)) || (after != null && areNeighbourKeys(extra, after))
    }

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
     * more common words (up to 0.8 for the most common).
     */
    fun fixCost(typed: String, word: String, frequency: Int): Double =
        spellingCost(typed, word) - 0.8 * frequency.coerceIn(0, 255) / 255.0

    /**
     * Edit distance with learner-friendly costs. A changed vowel, a neighbouring key, a doubled or
     * undoubled letter, a missing vowel, "h" or apostrophe cost less than other changes, and a missing
     * letter less than an extra one (learners leave letters out more than they add them). A change in
     * the first third of the word costs a little more and one in the last third less, since the start
     * of a word is rarely wrong.
     */
    fun spellingCost(typed: String, word: String): Double {
        val a = typed.lowercase()
        val b = word.lowercase()
        fun weight(i: Int) = when {
            a.isEmpty() -> 1.0
            i * 3 < a.length -> 1.3
            i * 3 >= a.length * 2 -> 0.6
            else -> 1.0
        }
        // cost of the word's letter b[j] not being typed
        fun missing(j: Int): Double = when {
            b[j] == '\'' || b[j] == '’' -> 0.2
            (j > 0 && b[j - 1] == b[j]) || (j + 1 < b.length && b[j + 1] == b[j]) -> 0.4
            b[j] in VOWELS || b[j] == 'h' -> 0.6
            else -> 0.9
        }
        // cost of the typed letter a[i] not being in the word
        fun extra(i: Int): Double = when {
            (i > 0 && a[i - 1] == a[i]) || (i + 1 < a.length && a[i + 1] == a[i]) -> 0.4
            a[i] in VOWELS || a[i] == 'h' -> 0.8
            else -> 1.0
        }
        val d = Array(a.length + 1) { DoubleArray(b.length + 1) }
        for (i in 1..a.length) d[i][0] = d[i - 1][0] + extra(i - 1) * weight(i - 1)
        for (j in 1..b.length) d[0][j] = d[0][j - 1] + missing(j - 1) * weight(0)
        for (i in 1..a.length) {
            val w = weight(i - 1)
            for (j in 1..b.length) {
                val sub = if (a[i - 1] == b[j - 1]) 0.0 else substituteCost(a[i - 1], b[j - 1]) * w
                var v = minOf(
                    d[i - 1][j] + extra(i - 1) * w,
                    d[i][j - 1] + missing(j - 1) * w,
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

/**
 * Counts how often the quick-save button was ignored per word, so it stops offering it for the rest
 * of the day. In memory only. [today] gives the local day number.
 */
class IgnoreTracker(
    private val ignoresBeforeMute: Int = QuickSaveRules.IGNORES_BEFORE_MUTE,
    private val today: () -> Long = {
        val now = System.currentTimeMillis()
        (now + java.util.TimeZone.getDefault().getOffset(now)) / 86_400_000L
    },
) {
    private val counts = HashMap<String, Int>()
    private var day = today()

    private fun startNewDay() {
        val d = today()
        if (d != day) {
            day = d
            counts.clear()
        }
    }

    fun onIgnored(word: String) {
        startNewDay()
        val k = word.lowercase()
        counts[k] = (counts[k] ?: 0) + 1
    }

    fun isMuted(word: String): Boolean {
        startNewDay()
        return (counts[word.lowercase()] ?: 0) >= ignoresBeforeMute
    }
}

package org.learningkeyboard.learning

import java.io.InputStream

/**
 * The everyday words of a language, most common first (assets learning/common_<lang>.txt, built by
 * tools/build_common_words.py from wordfreq). The "+ word" button skips them: a learner already
 * knows them. Words are compared after [TextNormalizer.normalize].
 *
 * The keyboard dictionary's own frequencies come from written text, so it ranks chat words such
 * as "hello" and "tired" low; this list mixes subtitles, chat and social media.
 */
class CommonWords(private val ranks: Map<String, Int>) {

    /** 0 for the most common word; null if the word is not in the list. */
    fun rank(word: String): Int? = ranks[TextNormalizer.normalize(word)]

    /** In the list: an everyday word. */
    fun isCommon(word: String): Boolean = rank(word) != null

    /** Among the [VERY_COMMON_RANKS] most common words. */
    fun isVeryCommon(word: String): Boolean = (rank(word) ?: Int.MAX_VALUE) < VERY_COMMON_RANKS

    companion object {
        /**
         * A misspelled word shows it is still being learned, so its fix is offered unless the fix is
         * one of this many most common words.
         */
        const val VERY_COMMON_RANKS = 500

        val EMPTY = CommonWords(emptyMap())

        fun load(input: InputStream): CommonWords {
            val ranks = HashMap<String, Int>(4096)
            input.bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.filter { it.isNotBlank() && !it.startsWith("#") }
                    .forEach { ranks.putIfAbsentCompat(TextNormalizer.normalize(it), ranks.size) }
            }
            return CommonWords(ranks)
        }

        // HashMap.putIfAbsent needs API 24
        private fun HashMap<String, Int>.putIfAbsentCompat(key: String, value: Int) {
            if (key !in this) this[key] = value
        }
    }
}

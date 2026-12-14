package org.learningkeyboard.learning

/**
 * Step 1 of matching: make typed text comparable.
 * Lowercases, unifies Arabic letter forms and removes Arabic diacritics and tatweel.
 */
object TextNormalizer {
    private val arabicDiacritics = Regex("[\\u064B-\\u0652\\u0670\\u0640]")
    private val whitespace = Regex("\\s+")

    fun normalize(input: String): String = input
        .lowercase()
        .replace(arabicDiacritics, "")
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
        .replace('ى', 'ي')
        .replace('ة', 'ه')
        .replace(whitespace, " ")
        .trim()
}

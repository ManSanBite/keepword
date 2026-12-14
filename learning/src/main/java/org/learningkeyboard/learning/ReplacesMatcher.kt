package org.learningkeyboard.learning

import org.learningkeyboard.words.SavedWord

/**
 * The simplest matcher (Phase 1): find a saved word whose `replaces` list
 * contains a phrase at the end of what the user is typing.
 * Returns at most one result, as the design asks: never more than one highlight.
 */
class ReplacesMatcher(private val savedWords: List<SavedWord>) {

    data class Match(val word: SavedWord, val replacedPhrase: String)

    fun findMatch(typedText: String): Match? {
        val text = TextNormalizer.normalize(typedText)
        if (text.isEmpty()) return null
        return savedWords.asSequence()
            .flatMap { word -> word.replaces.asSequence().map { word to it } }
            .filter { (_, phrase) -> endsWithPhrase(text, TextNormalizer.normalize(phrase)) }
            .maxByOrNull { (_, phrase) -> phrase.length }
            ?.let { (word, phrase) -> Match(word, phrase) }
    }

    private fun endsWithPhrase(text: String, phrase: String): Boolean {
        if (phrase.isEmpty() || !text.endsWith(phrase)) return false
        val start = text.length - phrase.length
        return start == 0 || text[start - 1] == ' '
    }
}

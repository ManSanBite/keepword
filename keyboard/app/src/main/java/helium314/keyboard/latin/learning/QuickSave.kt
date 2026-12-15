// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: this whole file is ours. It connects HeliBoard to the learning features.
package helium314.keyboard.latin.learning

import android.content.Context
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.DictionaryFacilitator
import helium314.keyboard.latin.InputStyle
import helium314.keyboard.latin.LastComposedWord
import helium314.keyboard.latin.NgramContext
import helium314.keyboard.latin.common.ComposedData
import helium314.keyboard.latin.settings.SettingsValuesForSuggestion
import helium314.keyboard.latin.suggestions.Suggest
import org.learningkeyboard.learning.IgnoreTracker
import org.learningkeyboard.learning.QuickSaveRules
import org.learningkeyboard.words.SavedWordStore

/**
 * What the "+ word" button offers.
 * @property typed the word as it is in the message (never changed by us)
 * @property saveAs the word that will be saved: [typed] in lowercase, or its spelling fix
 * @property isSpellingFix true if [saveAs] fixes the spelling of [typed]
 */
data class QuickSaveCandidate(
    val typed: String,
    val saveAs: String,
    val isSpellingFix: Boolean,
    val language: String,
) {
    /** Set when the user tapped the button, so it does not count as ignored. */
    var handled = false

    /** Set when the button was on screen; only then can it be ignored. */
    var shown = false
}

/**
 * Decides, after each finished word, whether to offer the "+ word" button, and counts uses of
 * saved words. Called from LatinIME on the UI thread whenever suggestions are shown.
 */
object QuickSave {
    private const val TAG = "QuickSave"

    private val ignores = IgnoreTracker()
    private var lastSeen: LastComposedWord? = null
    private var current: QuickSaveCandidate? = null

    @JvmStatic
    fun store(context: Context): SavedWordStore = SavedWordStore.get(context)

    /**
     * Returns the word to offer for the last finished word, or null.
     * Only does work when a new word was finished; otherwise returns the earlier answer.
     */
    @JvmStatic
    fun candidateFor(
        context: Context, last: LastComposedWord, facilitator: DictionaryFacilitator, noLearning: Boolean,
        countUses: Boolean,
    ): QuickSaveCandidate? {
        if (last === lastSeen) return current?.takeUnless { it.handled }
        // muted by what was typed, so an ignored fix for a typo does not mute the correct word
        current?.let { if (it.shown && !it.handled) ignores.onIgnored(it.typed) }
        lastSeen = last
        val committed = last.mCommittedWord?.toString()?.trim().orEmpty()
        if (noLearning || committed.isEmpty()) {
            current = null
            return null
        }
        val store = store(context)
        // a finished saved word is a real use of it (not counted where the text box asks not to learn)
        if (countUses) store.recordUse(committed)
        current = try {
            decide(committed, facilitator, store)
        } catch (e: Exception) {
            Log.w(TAG, "could not check word", e)
            null
        }
        return current
    }

    /** The user tapped the button: save the word. Returns true if it was newly saved. */
    @JvmStatic
    fun save(context: Context, candidate: QuickSaveCandidate, keepTypedSpelling: Boolean): Boolean {
        candidate.handled = true
        val word = if (keepTypedSpelling) candidate.typed.lowercase() else candidate.saveAs
        // the user kept a spelling the dictionary does not know: mark it to check later
        return store(context).add(word, candidate.language, needsSpellingCheck = keepTypedSpelling && candidate.isSpellingFix)
    }

    private fun decide(word: String, facilitator: DictionaryFacilitator, store: SavedWordStore): QuickSaveCandidate? {
        if (!QuickSaveRules.isWordShaped(word)) return null
        val locale = facilitator.currentLocale
        val lower = word.lowercase(locale)
        if (store.contains(lower) || ignores.isMuted(lower)) return null

        val language = locale.language.ifEmpty { "en" }
        if (QuickSaveRules.isArabic(word)) {
            // no Arabic dictionary in the app yet: skip everyday words, no spelling fix
            if (QuickSaveRules.isCommonArabic(word)) return null
            return QuickSaveCandidate(word, lower, isSpellingFix = false, "ar")
        }

        val frequency = facilitator.getMainDictionaryFrequency(word)
        val lowerFrequency = if (lower == word) frequency else facilitator.getMainDictionaryFrequency(lower)
        if (QuickSaveRules.looksLikeName(word, frequency, lowerFrequency)) return null
        val best = maxOf(frequency, lowerFrequency)

        if (best != QuickSaveRules.NOT_IN_DICTIONARY) {
            // a known word: offer it unless it is an everyday word
            if (QuickSaveRules.isCommon(best)) return null
            return QuickSaveCandidate(word, lower, isSpellingFix = false, language)
        }
        // unknown to the main dictionary: known elsewhere (the user's own words) means slang, not a typo
        if (facilitator.isValidSpellingWord(word) || facilitator.isValidSpellingWord(lower)) {
            return QuickSaveCandidate(word, lower, isSpellingFix = false, language)
        }
        val fix = findSpellingFix(lower, facilitator)
        if (fix != null) {
            // a misspelling shows the word is still being learned, so only the most common words are skipped
            if (store.contains(fix) || QuickSaveRules.isVeryCommon(facilitator.getMainDictionaryFrequency(fix))) return null
            return QuickSaveCandidate(word, fix, isSpellingFix = true, language)
        }
        // unknown and no fix found: most likely a typo, so never offer to save it
        return null
    }

    /**
     * Long-press on a suggestion: offer to save that word on purpose, even an everyday word.
     * Returns null if it is already saved or is not a word.
     */
    @JvmStatic
    fun candidateForSuggestion(context: Context, suggestion: String, language: String): QuickSaveCandidate? {
        val word = suggestion.trim()
        if (!QuickSaveRules.isWordShaped(word, minLength = 2) || store(context).contains(word)) return null
        return QuickSaveCandidate(word, word.lowercase(), isSpellingFix = false, language)
    }

    /** Asks the keyboard's own dictionaries for the best spelling, the same way its spell checker does. */
    private fun findSpellingFix(word: String, facilitator: DictionaryFacilitator): String? {
        val keyboard = KeyboardSwitcher.getInstance().keyboard ?: return null
        val results = facilitator.getSuggestionResults(
            ComposedData.createForWord(word), NgramContext.getEmptyPrevWordsContext(0), keyboard,
            SettingsValuesForSuggestion(false, false), Suggest.SESSION_ID_TYPING, InputStyle.TYPING
        )
        val words = results.map { it.word }
        Log.d(TAG, "spelling candidates for '$word': ${words.take(8)}")
        return QuickSaveRules.pickSpellingFix(word, words) { facilitator.getMainDictionaryFrequency(it) }
    }
}

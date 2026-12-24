// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: this whole file is ours. It connects HeliBoard to the learning features.
package helium314.keyboard.latin.learning

import android.content.Context
import java.io.IOException
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.DictionaryFacilitator
import helium314.keyboard.latin.InputStyle
import helium314.keyboard.latin.LastComposedWord
import helium314.keyboard.latin.NgramContext
import helium314.keyboard.latin.RichInputConnection
import helium314.keyboard.latin.common.ComposedData
import helium314.keyboard.latin.settings.SettingsValuesForSuggestion
import helium314.keyboard.latin.suggestions.Suggest
import org.learningkeyboard.learning.CommonWords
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
    private const val LINK_LOOKBACK = 100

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
        context: Context, last: LastComposedWord, connection: RichInputConnection, facilitator: DictionaryFacilitator,
        noLearning: Boolean, countUses: Boolean,
    ): QuickSaveCandidate? {
        if (last !== lastSeen) {
            // muted by what was typed, so an ignored fix for a typo does not mute the correct word
            current?.let { if (it.shown && !it.handled) ignores.onIgnored(it.typed) }
            lastSeen = last
            current = newCandidate(context, last, connection, facilitator, noLearning, countUses)
        }
        val candidate = current?.takeUnless { it.handled } ?: return null
        // only while the word is still right before the cursor: not after sending, deleting or moving away
        val expected = (last.mCommittedWord?.toString() ?: "") + (last.mSeparatorString ?: "")
        return if (connection.getTextBeforeCursor(expected.length, 0)?.toString() == expected) candidate else null
    }

    private fun newCandidate(
        context: Context, last: LastComposedWord, connection: RichInputConnection, facilitator: DictionaryFacilitator,
        noLearning: Boolean, countUses: Boolean,
    ): QuickSaveCandidate? {
        val committed = last.mCommittedWord?.toString()?.trim().orEmpty()
        if (noLearning || committed.isEmpty()) return null
        val store = store(context)
        // a finished saved word is a real use of it (not counted where the text box asks not to learn)
        if (countUses) store.recordUse(committed)
        return try {
            decide(context, committed, facilitator, store)?.takeUnless { isInLink(committed, last, connection) }
        } catch (e: Exception) {
            Log.w(TAG, "could not check word", e)
            null
        }
    }

    /** True for "com" in "https://x.com" or "friend" in "@friend": not a word being learned. */
    private fun isInLink(committed: String, last: LastComposedWord, connection: RichInputConnection): Boolean {
        val separator = last.mSeparatorString ?: ""
        val before = connection.getTextBeforeCursor(LINK_LOOKBACK + separator.length, 0) ?: return false
        val end = before.length - separator.length
        return end >= committed.length && QuickSaveRules.isInsideLink(before, end - committed.length, end)
    }

    /** The user tapped the button: save the word. Returns true if it was newly saved. */
    @JvmStatic
    fun save(context: Context, candidate: QuickSaveCandidate, keepTypedSpelling: Boolean): Boolean {
        candidate.handled = true
        val word = if (keepTypedSpelling) candidate.typed.lowercase() else candidate.saveAs
        // the user kept a spelling the dictionary does not know: mark it to check later
        return store(context).add(word, candidate.language, needsSpellingCheck = keepTypedSpelling && candidate.isSpellingFix)
    }

    /** What to tell the learner after saving: a warning for formal words, or that the library lacks it. */
    fun noteFor(context: Context, word: String, language: String): String? {
        if (language != "en" || !BrainHost.supported) return null
        val card = BrainHost.cardFor(context, word) ?: return context.getString(R.string.learning_note_not_in_library, word.lowercase())
        return if (card.tone == "formal") context.getString(R.string.learning_note_formal, word.lowercase()) else null
    }

    private fun decide(context: Context, word: String, facilitator: DictionaryFacilitator, store: SavedWordStore): QuickSaveCandidate? {
        if (!QuickSaveRules.isWordShaped(word)) return null
        val locale = facilitator.currentLocale
        val lower = word.lowercase(locale)
        if (store.contains(lower) || ignores.isMuted(lower)) return null

        if (QuickSaveRules.isArabic(word)) {
            // skip everyday words; no spelling fix for Arabic yet
            if (QuickSaveRules.isCommonArabic(word) || commonWords(context, "ar").isCommon(word)) return null
            return QuickSaveCandidate(word, lower, isSpellingFix = false, "ar")
        }
        val language = locale.language.ifEmpty { "en" }
        val common = commonWords(context, language)
        if (common.isCommon(lower)) return null

        val frequency = facilitator.getMainDictionaryFrequency(word)
        val lowerFrequency = if (lower == word) frequency else facilitator.getMainDictionaryFrequency(lower)
        if (QuickSaveRules.looksLikeName(word, frequency, lowerFrequency)) return null
        val best = maxOf(frequency, lowerFrequency)

        if (best != QuickSaveRules.NOT_IN_DICTIONARY && !QuickSaveRules.isObscure(best)) {
            // a known word that is not an everyday word
            return QuickSaveCandidate(word, lower, isSpellingFix = false, language)
        }
        // a word the user added to their personal dictionary is slang they meant, not a typo
        if (facilitator.isInUserDictionary(word) || facilitator.isInUserDictionary(lower)) {
            return QuickSaveCandidate(word, lower, isSpellingFix = false, language)
        }
        val fix = findSpellingFix(lower, facilitator)
            ?.takeIf { best == QuickSaveRules.NOT_IN_DICTIONARY || QuickSaveRules.spellingCost(lower, it) <= QuickSaveRules.OBSCURE_WORD_MAX_FIX_COST }
        if (fix == null) {
            // an obscure but real word with no close everyday word: offer it as typed
            return if (best != QuickSaveRules.NOT_IN_DICTIONARY) QuickSaveCandidate(word, lower, isSpellingFix = false, language) else null
        }
        if (store.contains(fix)) return null
        // a slip on an everyday word ("hhello", or the rare real word "hallo") is not a word being learned;
        // a real spelling mistake is, so then only the most common words are skipped ("purches" offers "purchase")
        val slip = best != QuickSaveRules.NOT_IN_DICTIONARY || QuickSaveRules.isTypingSlip(lower, fix)
        if (if (slip) common.isCommon(fix) else common.isVeryCommon(fix)) return null
        return QuickSaveCandidate(word, fix, isSpellingFix = true, language)
    }

    private val commonWordsByLanguage = HashMap<String, CommonWords>()

    /** The language's everyday words; empty if the app has no list for it. Small: read on first use. */
    private fun commonWords(context: Context, language: String): CommonWords = commonWordsByLanguage.getOrPut(language) {
        try {
            context.assets.open("learning/common_$language.txt").use { CommonWords.load(it) }
        } catch (e: IOException) {
            CommonWords.EMPTY
        }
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

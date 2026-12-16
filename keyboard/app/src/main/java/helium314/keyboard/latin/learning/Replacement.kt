// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: this whole file is ours. Offers a saved word in place of a word the user typed.
package helium314.keyboard.latin.learning

import android.content.Context
import helium314.keyboard.latin.DictionaryFacilitator
import helium314.keyboard.latin.RichInputConnection
import helium314.keyboard.latin.suggestions.PunctuationSuggestions
import helium314.keyboard.latin.suggestions.SuggestedWords
import helium314.keyboard.latin.utils.ExecutorUtils
import helium314.keyboard.latin.utils.Log
import org.learningkeyboard.learning.Thesaurus
import org.learningkeyboard.learning.WordReplacer

/** Words of context shown on each side of the word when the user reviews an offer. */
private const val CONTEXT_WORDS = 3

/**
 * A saved word offered in place of a word the user typed, anywhere before the cursor.
 * @property typed the word in the text that would be replaced
 * @property replacement the saved word in the form that fits ("exhausted" for saved "exhaust")
 * @property savedWord the saved word itself, for counting the use
 * @property isComposing true if [typed] is the word still being typed
 * @property after the text between [typed] and the cursor (empty for the last word)
 * @property contextBefore a few words before [typed], shown when the user reviews the offer
 */
data class ReplacementOffer(
    val typed: String,
    val replacement: String,
    val savedWord: String,
    val isComposing: Boolean,
    val after: String,
    val contextBefore: String,
) {
    /** A few words after [typed], shown when the user reviews the offer. */
    val contextAfter: String get() = after.trimStart().split(' ').take(CONTEXT_WORDS).joinToString(" ")
}

/** Finds [ReplacementOffer]s and applies them. English only for now (the thesaurus is English). UI thread. */
object Replacement {
    private const val TAG = "Replacement"

    /** How much of the text before the cursor is searched. */
    private const val SCAN_CHARS = 300


    @Volatile private var thesaurus: Thesaurus? = null
    @Volatile private var loading = false
    private var facilitator: DictionaryFacilitator? = null
    private val replacer by lazy {
        WordReplacer(thesaurus!!) { word -> (facilitator?.getMainDictionaryFrequency(word) ?: -1) >= 0 }
    }
    private var savedForms: WordReplacer.SavedForms? = null
    private var savedFormsVersion = -1

    // offers the user closed with X ("typed|replacement"); forgotten when the text box is empty again
    private val dismissed = HashSet<String>()

    @JvmStatic
    fun offerFor(
        context: Context, suggestedWords: SuggestedWords, connection: RichInputConnection,
        facilitator: DictionaryFacilitator, noLearning: Boolean
    ): ReplacementOffer? {
        // a new message: offers closed with X may come back (checked first, since an empty box shows no suggestions)
        if (connection.getTextBeforeCursor(1, 0).isNullOrEmpty()) dismissed.clear()
        if (noLearning || suggestedWords is PunctuationSuggestions) return null
        if (facilitator.currentLocale.language != "en") return null.also { Log.d(TAG, "not English: ${facilitator.currentLocale}") }
        val store = QuickSave.store(context)
        if (store.snapshot().isEmpty()) return null.also { Log.d(TAG, "no saved words") }
        if (!facilitator.hasAtLeastOneInitializedMainDictionary()) return null.also { Log.d(TAG, "no main dictionary") }
        if (thesaurus == null) {
            Log.d(TAG, "thesaurus not loaded yet")
            startLoading(context)
            return null
        }
        this.facilitator = facilitator
        return try {
            if (savedForms == null || savedFormsVersion != store.version) {
                savedFormsVersion = store.version
                savedForms = replacer.savedForms(store.snapshot())
            }
            val forms = savedForms ?: return null
            val text = connection.getTextBeforeCursor(SCAN_CHARS, 0)?.toString().orEmpty()
            val match = replacer.findInText(text, forms, isWholeText = text.length < SCAN_CHARS) { typed, out ->
                dismissKey(typed, out) in dismissed
            }
                ?: return null
            val composing = !suggestedWords.isPrediction && match.end == text.length
                    && suggestedWords.typedWordInfo?.word == text.substring(match.start)
            val before = text.substring(0, match.start).trimEnd().split(' ').takeLast(CONTEXT_WORDS).joinToString(" ")
            ReplacementOffer(text.substring(match.start, match.end), match.replacement,
                forms.byForm[match.replacement.lowercase()] ?: match.replacement, composing, text.substring(match.end), before)
        } catch (e: Exception) {
            Log.w(TAG, "could not look for a replacement", e)
            null
        }
    }

    /** The user closed the review bar: do not offer this again for this text. */
    @JvmStatic
    fun dismiss(offer: ReplacementOffer) {
        dismissed += dismissKey(offer.typed, offer.replacement)
    }

    private fun dismissKey(typed: String, replacement: String) = "${typed.lowercase()}|${replacement.lowercase()}"

    /** True if the text before the cursor is still as it was when [offer] was made. */
    @JvmStatic
    fun stillMatches(offer: ReplacementOffer, connection: RichInputConnection): Boolean {
        val expected = offer.typed + offer.after
        return connection.getTextBeforeCursor(expected.length, 0)?.toString() == expected
    }

    /**
     * Swaps a finished word for the saved word, touching only that word, so the text after it
     * (and any links or mentions in it) stays as it is. Check [stillMatches] and finish any word
     * being typed first.
     */
    @JvmStatic
    fun applyToFinishedWord(context: Context, offer: ReplacementOffer, connection: RichInputConnection) {
        val cursor = connection.expectedSelectionStart
        val start = cursor - offer.typed.length - offer.after.length
        if (start < 0) return
        connection.beginBatchEdit()
        connection.setSelection(start, start + offer.typed.length)
        connection.commitText(offer.replacement, 1)
        val newCursor = cursor + offer.replacement.length - offer.typed.length
        connection.setSelection(newCursor, newCursor)
        connection.endBatchEdit()
        QuickSave.store(context).recordUse(offer.savedWord)
    }

    private fun startLoading(context: Context) {
        if (loading) return
        loading = true
        val assets = context.applicationContext.assets
        ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute {
            try {
                thesaurus = assets.open("learning/thesaurus_en.tsv").use { entries ->
                    assets.open("learning/exceptions_en.tsv").use { exceptions -> Thesaurus.load(entries, exceptions) }
                }
                Log.i(TAG, "thesaurus loaded")
            } catch (e: Exception) {
                Log.e(TAG, "could not load the thesaurus", e)
                loading = false // try again on a later word
            }
        }
    }
}

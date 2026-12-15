// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: this whole file is ours. Offers a saved word in place of a word the user typed.
package helium314.keyboard.latin.learning

import android.content.Context
import helium314.keyboard.latin.DictionaryFacilitator
import helium314.keyboard.latin.LastComposedWord
import helium314.keyboard.latin.RichInputConnection
import helium314.keyboard.latin.suggestions.PunctuationSuggestions
import helium314.keyboard.latin.suggestions.SuggestedWords
import helium314.keyboard.latin.utils.ExecutorUtils
import helium314.keyboard.latin.utils.Log
import org.learningkeyboard.learning.Thesaurus
import org.learningkeyboard.learning.WordReplacer

/**
 * A saved word offered in place of a word the user typed.
 * @property typed the word in the text that would be replaced
 * @property replacement the saved word in the form that fits ("exhausted" for saved "exhaust")
 * @property savedWord the saved word itself, for counting the use
 * @property isComposing true if [typed] is still being typed; false if it was finished with [separator]
 */
data class ReplacementOffer(
    val typed: String,
    val replacement: String,
    val savedWord: String,
    val isComposing: Boolean,
    val separator: String,
)

/** Finds [ReplacementOffer]s and applies them. English only for now (the thesaurus is English). UI thread. */
object Replacement {
    private const val TAG = "Replacement"

    @Volatile private var thesaurus: Thesaurus? = null
    @Volatile private var loading = false
    private var facilitator: DictionaryFacilitator? = null
    private val replacer by lazy {
        WordReplacer(thesaurus!!) { word -> (facilitator?.getMainDictionaryFrequency(word) ?: -1) >= 0 }
    }
    private var savedForms: WordReplacer.SavedForms? = null
    private var savedFormsVersion = -1

    // the last lookup, so a refresh of the same word costs nothing
    private var lastWord: String? = null
    private var lastResult: String? = null

    @JvmStatic
    fun offerFor(
        context: Context, suggestedWords: SuggestedWords, last: LastComposedWord, connection: RichInputConnection,
        facilitator: DictionaryFacilitator, noLearning: Boolean
    ): ReplacementOffer? {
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
                lastWord = null
            }
            val forms = savedForms ?: return null

            // the word being typed, or else the word just finished (still right before the cursor)
            val composing = if (!suggestedWords.isPrediction) suggestedWords.typedWordInfo?.word else null
            val word: String
            val separator: String
            if (!composing.isNullOrEmpty()) {
                word = composing
                separator = ""
            } else {
                word = last.mCommittedWord?.toString().orEmpty()
                separator = last.mSeparatorString ?: ""
                if (word.isEmpty() || word.contains(' ')) return null.also { Log.d(TAG, "no finished word: '$word'") }
                val before = connection.getTextBeforeCursor(word.length + separator.length, 0)?.toString()
                if (before != word + separator) return null.also { Log.d(TAG, "text before cursor '$before' is not '$word$separator'") }
            }
            if (word != lastWord) {
                lastWord = word
                lastResult = replacer.replacementFor(word, forms)
                Log.d(TAG, "'$word' -> ${lastResult ?: "no saved word fits"} (saved: ${store.snapshot().size})")
            }
            val out = lastResult ?: return null
            ReplacementOffer(word, out, forms.byForm[out.lowercase()] ?: out, !composing.isNullOrEmpty(), separator)
        } catch (e: Exception) {
            Log.w(TAG, "could not look for a replacement", e)
            null
        }
    }

    /**
     * Swaps a finished word for the saved word in the text, keeping the space after it.
     * Returns false if the text before the cursor changed since the offer was made.
     */
    @JvmStatic
    fun applyToFinishedWord(context: Context, offer: ReplacementOffer, connection: RichInputConnection): Boolean {
        val expected = offer.typed + offer.separator
        if (connection.getTextBeforeCursor(expected.length, 0)?.toString() != expected) return false
        connection.replaceTextAtCursor(expected, offer.replacement + offer.separator, 1)
        QuickSave.store(context).recordUse(offer.savedWord)
        return true
    }

    private fun startLoading(context: Context) {
        if (loading) return
        loading = true
        val assets = context.applicationContext.assets
        ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute {
            try {
                thesaurus = assets.open("learning/thesaurus_en.tsv.gz").use { entries ->
                    assets.open("learning/exceptions_en.tsv.gz").use { exceptions -> Thesaurus.load(entries, exceptions) }
                }
                Log.i(TAG, "thesaurus loaded")
            } catch (e: Exception) {
                Log.e(TAG, "could not load the thesaurus", e)
                loading = false // try again on a later word
            }
        }
    }
}

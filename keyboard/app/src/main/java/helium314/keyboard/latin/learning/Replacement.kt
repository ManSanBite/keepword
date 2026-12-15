// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: this whole file is ours. Offers a saved word in place of a word the user typed.
package helium314.keyboard.latin.learning

import android.content.Context
import android.util.Log
import helium314.keyboard.latin.DictionaryFacilitator
import helium314.keyboard.latin.LastComposedWord
import helium314.keyboard.latin.RichInputConnection
import helium314.keyboard.latin.suggestions.PunctuationSuggestions
import helium314.keyboard.latin.suggestions.SuggestedWords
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

/** Finds [ReplacementOffer]s. English only for now (the thesaurus is English). Called on the UI thread. */
object Replacement {
    private const val TAG = "Replacement"

    @Volatile private var thesaurus: Thesaurus? = null
    private var loading = false
    private var facilitator: DictionaryFacilitator? = null
    private val replacer by lazy {
        WordReplacer(thesaurus!!) { word -> (facilitator?.getMainDictionaryFrequency(word) ?: -1) >= 0 }
    }
    private var savedForms: WordReplacer.SavedForms? = null
    private var savedFormsVersion = -1

    @JvmStatic
    fun offerFor(
        context: Context, suggestedWords: SuggestedWords, last: LastComposedWord, connection: RichInputConnection,
        facilitator: DictionaryFacilitator, noLearning: Boolean
    ): ReplacementOffer? {
        if (noLearning || suggestedWords is PunctuationSuggestions) return null
        if (facilitator.currentLocale.language != "en") return null
        val store = QuickSave.store(context)
        if (store.snapshot().isEmpty()) return null
        if (!facilitator.hasAtLeastOneInitializedMainDictionary()) return null
        if (thesaurus == null) {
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

            val composing = if (!suggestedWords.isPrediction) suggestedWords.typedWordInfo?.word else null
            if (!composing.isNullOrEmpty()) {
                val out = replacer.replacementFor(composing, forms) ?: return null
                return ReplacementOffer(composing, out, forms.byForm[out.lowercase()] ?: out, true, "")
            }
            val committed = last.mCommittedWord?.toString().orEmpty()
            if (committed.isEmpty() || committed.contains(' ')) return null
            val separator = last.mSeparatorString ?: ""
            val expected = committed + separator
            val before = connection.getTextBeforeCursor(expected.length, 0)?.toString()
            if (before != expected) return null
            val out = replacer.replacementFor(committed, forms) ?: return null
            ReplacementOffer(committed, out, forms.byForm[out.lowercase()] ?: out, false, separator)
        } catch (e: Exception) {
            Log.w(TAG, "could not look for a replacement", e)
            null
        }
    }

    private fun startLoading(context: Context) {
        if (loading) return
        loading = true
        val assets = context.applicationContext.assets
        Thread {
            try {
                thesaurus = Thesaurus.load(
                    assets.open("learning/thesaurus_en.tsv.gz"), assets.open("learning/exceptions_en.tsv.gz")
                )
            } catch (e: Exception) {
                Log.e(TAG, "could not load the thesaurus", e)
            }
        }.start()
    }
}

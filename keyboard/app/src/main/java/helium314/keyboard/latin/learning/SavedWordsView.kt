// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: this whole file is ours. The "Saved words" page of the tools panel.
package helium314.keyboard.latin.learning

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.dpToPx
import helium314.keyboard.latin.utils.prefs
import org.learningkeyboard.learning.QuickSaveRules

/**
 * Lists the saved words with an X to delete each, and offers to save the word just typed, the word on
 * the clipboard (even an everyday word that the "+ word" button skips), or a new word typed in the app.
 */
@SuppressLint("ViewConstructor")
class SavedWordsView(context: Context, private val lastTypedWord: () -> String?, private val onAddNew: () -> Unit,
                     onBack: () -> Unit) : LinearLayout(context) {
    private val store = QuickSave.store(context)
    private val textColor = Settings.getValues().mColors.get(ColorType.KEY_TEXT)
    private val keyColor = Settings.getValues().mColors.get(ColorType.KEY_BACKGROUND)
    private val header = text("").apply { setOnClickListener { onBack() } }
    private val actions = LinearLayout(context)
    private val actionsScroll = HorizontalScrollView(context).apply { addView(actions) }
    private val list = LinearLayout(context).apply { orientation = VERTICAL }

    init {
        orientation = VERTICAL
        val gap = 8.dpToPx(resources)
        setPadding(gap, gap, gap, gap)
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, 40.dpToPx(resources)))
        addView(actionsScroll)
        addView(ScrollView(context).apply { addView(list) }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        refresh()
    }

    private fun refresh() {
        val words = store.snapshot().sorted()
        header.text = context.getString(R.string.learning_saved_words_title, words.size)
        actions.removeAllViews()
        addOffer(lastTypedWord(), R.string.learning_saved_words_add_typed)
        addOffer(copiedWord(), R.string.learning_saved_words_add_copied)
        actions.addView(pill(context.getString(R.string.learning_saved_words_add_new)) { onAddNew() })
        list.removeAllViews()
        if (words.isEmpty()) list.addView(text(context.getString(R.string.learning_saved_words_empty)))
        for (word in words) {
            val row = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(text(label(word)), LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            row.addView(text("✕").apply {
                contentDescription = context.getString(R.string.learning_saved_words_delete, word)
                setOnClickListener {
                    store.remove(word)
                    refresh()
                }
            })
            list.addView(row)
        }
        addExplanationSwitch()
    }

    /** The word, with a mark if it is formal or if the library cannot suggest it. */
    private fun label(word: String): CharSequence {
        if (!BrainHost.supported || QuickSaveRules.isArabic(word)) return word
        val card = BrainHost.cardFor(context, word) ?: return context.getString(R.string.learning_saved_words_no_card, word)
        val first = if (card.tone == "formal") context.getString(R.string.learning_saved_words_formal, word) else word
        if (card.arabic.isEmpty()) return first
        // the Arabic meaning on a smaller second line
        return SpannableString("$first\n${card.arabic}").apply {
            setSpan(RelativeSizeSpan(0.85f), first.length + 1, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    /** "Why" lines after a swap can be turned off. */
    private fun addExplanationSwitch() {
        val prefs = context.prefs()
        val on = prefs.getBoolean(Replacement.PREF_SHOW_EXPLANATIONS, true)
        list.addView(text(context.getString(if (on) R.string.learning_explanations_on else R.string.learning_explanations_off)).apply {
            background = GradientDrawable().apply {
                cornerRadius = 18.dpToPx(resources).toFloat()
                setColor(keyColor)
            }
            setOnClickListener {
                prefs.edit().putBoolean(Replacement.PREF_SHOW_EXPLANATIONS, !on).apply()
                refresh()
            }
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
    }

    /** A button that saves [word], if it is a word that is not saved yet. */
    private fun addOffer(word: String?, label: Int) {
        val w = word?.lowercase() ?: return
        if (store.contains(w)) return
        actions.addView(pill(context.getString(label, w)) {
            store.add(w, if (QuickSaveRules.isArabic(w)) "ar" else "en")
            refresh()
        })
    }

    private fun pill(label: String, onTap: () -> Unit) = text(label).apply {
        background = GradientDrawable().apply {
            cornerRadius = 18.dpToPx(resources).toFloat()
            setColor(keyColor)
        }
        setOnClickListener { onTap() }
        maxLines = 1
        layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginEnd = 8.dpToPx(resources) }
    }

    /** The copied text, if it is a single word. */
    private fun copiedWord(): String? {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
            ?: return null
        return text.takeIf { it.length <= MAX_COPIED_LENGTH && QuickSaveRules.isWordShaped(it, minLength = 2) }
    }

    private fun text(label: CharSequence) = TextView(context).apply {
        text = label
        textDirection = TEXT_DIRECTION_LTR // an Arabic second line stays under its word
        setTextColor(textColor)
        textSize = 16f
        gravity = Gravity.CENTER_VERTICAL
        val pad = 12.dpToPx(resources)
        setPadding(pad, pad / 2, pad, pad / 2)
    }

    private companion object {
        const val MAX_COPIED_LENGTH = 40
    }
}

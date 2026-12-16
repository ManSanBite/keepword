// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: this whole file is ours. The "Saved words" page of the tools panel.
package helium314.keyboard.latin.learning

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.dpToPx
import org.learningkeyboard.learning.QuickSaveRules

/**
 * Lists the saved words with an X to delete each, and offers to save the word just typed or the
 * word on the clipboard, even an everyday word that the "+ word" button skips.
 */
@SuppressLint("ViewConstructor")
class SavedWordsView(context: Context, private val lastTypedWord: () -> String?, onBack: () -> Unit) : LinearLayout(context) {
    private val store = QuickSave.store(context)
    private val textColor = Settings.getValues().mColors.get(ColorType.KEY_TEXT)
    private val keyColor = Settings.getValues().mColors.get(ColorType.KEY_BACKGROUND)
    private val header = text("").apply { setOnClickListener { onBack() } }
    private val actions = LinearLayout(context)
    private val list = LinearLayout(context).apply { orientation = VERTICAL }

    init {
        orientation = VERTICAL
        val gap = 8.dpToPx(resources)
        setPadding(gap, gap, gap, gap)
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, 40.dpToPx(resources)))
        addView(actions)
        addView(ScrollView(context).apply { addView(list) }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        refresh()
    }

    private fun refresh() {
        val words = store.snapshot().sorted()
        header.text = context.getString(R.string.learning_saved_words_title, words.size)
        actions.removeAllViews()
        addOffer(lastTypedWord(), R.string.learning_saved_words_add_typed)
        addOffer(copiedWord(), R.string.learning_saved_words_add_copied)
        list.removeAllViews()
        if (words.isEmpty()) list.addView(text(context.getString(R.string.learning_saved_words_empty)))
        for (word in words) {
            val row = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(text(word), LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            row.addView(text("✕").apply {
                contentDescription = context.getString(R.string.learning_saved_words_delete, word)
                setOnClickListener {
                    store.remove(word)
                    refresh()
                }
            })
            list.addView(row)
        }
    }

    /** A button that saves [word], if it is a word that is not saved yet. */
    private fun addOffer(word: String?, label: Int) {
        if (word == null || store.contains(word)) return
        actions.addView(text(context.getString(label, word.lowercase())).apply {
            background = GradientDrawable().apply {
                cornerRadius = 18.dpToPx(resources).toFloat()
                setColor(keyColor)
            }
            setOnClickListener {
                store.add(word.lowercase(), if (QuickSaveRules.isArabic(word)) "ar" else "en")
                refresh()
            }
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginEnd = 8.dpToPx(resources) })
    }

    /** The copied text, if it is a single word. */
    private fun copiedWord(): String? {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
            ?: return null
        return text.takeIf { it.length <= MAX_COPIED_LENGTH && QuickSaveRules.isWordShaped(it, minLength = 2) }
    }

    private fun text(label: String) = TextView(context).apply {
        text = label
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

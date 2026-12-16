// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: Gboard-like tools panel. The grid button on the toolbar opens it over the keys:
// big labelled tiles (emoji, text editing, one-handed, ...) instead of a row of tiny icons.
package helium314.keyboard.latin.learning

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.R
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.dpToPx
import helium314.keyboard.latin.utils.getCodeForToolbarKey

/** One tile: [icon] is a [KeyboardIconsSet] name, [code] the key code it sends. */
private class Tile(val label: Int, val icon: String, val code: () -> Int, val show: () -> Boolean = { true })

/** Code of the tile that opens the saved words page instead of sending a key. */
private const val SAVED_WORDS = Int.MIN_VALUE

private val tiles = listOf(
    Tile(R.string.learning_tool_saved_words, ToolbarKey.SELECT_WORD.name, { SAVED_WORDS }),
    Tile(R.string.learning_tool_emoji, ToolbarKey.EMOJI.name, { getCodeForToolbarKey(ToolbarKey.EMOJI) }),
    Tile(R.string.learning_tool_clipboard, ToolbarKey.CLIPBOARD.name, { getCodeForToolbarKey(ToolbarKey.CLIPBOARD) }),
    Tile(R.string.learning_tool_text_editing, ToolbarKey.DPAD.name, { getCodeForToolbarKey(ToolbarKey.DPAD) }),
    Tile(R.string.learning_tool_numbers, ToolbarKey.NUMPAD.name, { getCodeForToolbarKey(ToolbarKey.NUMPAD) }),
    Tile(R.string.learning_tool_one_handed, ToolbarKey.ONE_HANDED.name, { getCodeForToolbarKey(ToolbarKey.ONE_HANDED) }),
    Tile(R.string.learning_tool_split, ToolbarKey.SPLIT.name, { getCodeForToolbarKey(ToolbarKey.SPLIT) }),
    Tile(R.string.learning_tool_next_language, KeyboardIconsSet.NAME_LANGUAGE_SWITCH_KEY, { KeyCode.LANGUAGE_SWITCH },
        { RichInputMethodManager.isInitialized() && RichInputMethodManager.canSwitchLanguage() }),
    Tile(R.string.learning_tool_undo, ToolbarKey.UNDO.name, { getCodeForToolbarKey(ToolbarKey.UNDO) }),
    Tile(R.string.learning_tool_voice, ToolbarKey.VOICE.name, { getCodeForToolbarKey(ToolbarKey.VOICE) },
        { Settings.getValues().mShowsVoiceInputKey }),
    Tile(R.string.learning_tool_incognito, ToolbarKey.INCOGNITO.name, { getCodeForToolbarKey(ToolbarKey.INCOGNITO) }),
    Tile(R.string.learning_tool_autocorrect, ToolbarKey.AUTOCORRECT.name, { getCodeForToolbarKey(ToolbarKey.AUTOCORRECT) }),
    Tile(R.string.learning_tool_settings, ToolbarKey.SETTINGS.name, { getCodeForToolbarKey(ToolbarKey.SETTINGS) }),
)

@SuppressLint("ViewConstructor")
class ToolsPanel(context: Context, private val lastTypedWord: () -> String?, private val onTile: (Int) -> Unit) : FrameLayout(context) {
    init {
        isClickable = true // keep touches away from the keys underneath
        Settings.getValues().mColors.setBackground(this, ColorType.MAIN_BACKGROUND)
        showTiles()
    }

    /** Shows the tiles (the panel's first page). */
    fun showTiles() {
        removeAllViews()
        val gap = 6.dpToPx(resources)
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(gap, gap, gap, gap)
        }
        tiles.filter { it.show() }.chunked(2).forEach { pair ->
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEach { row.addView(tileView(it), LinearLayout.LayoutParams(0, 48.dpToPx(resources), 1f).apply { setMargins(gap, gap, gap, gap) }) }
            if (pair.size == 1) row.addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
            column.addView(row)
        }
        addView(ScrollView(context).apply { addView(column) }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun tileView(tile: Tile): View {
        val colors = Settings.getValues().mColors
        val textColor = colors.get(ColorType.KEY_TEXT)
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(14.dpToPx(resources), 0, 10.dpToPx(resources), 0)
            background = GradientDrawable().apply {
                cornerRadius = 24.dpToPx(resources).toFloat()
                setColor(colors.get(ColorType.KEY_BACKGROUND))
            }
            val icon = ImageView(context).apply {
                setImageDrawable(KeyboardIconsSet.instance.getNewDrawable(tile.icon, context)?.mutate()?.apply { setTint(textColor) })
            }
            addView(icon, LinearLayout.LayoutParams(22.dpToPx(resources), 22.dpToPx(resources)))
            addView(TextView(context).apply {
                setText(tile.label)
                setTextColor(textColor)
                textSize = 15f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(12.dpToPx(resources), 0, 0, 0)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            contentDescription = context.getString(tile.label)
            setOnClickListener {
                val code = tile.code()
                if (code != SAVED_WORDS) return@setOnClickListener onTile(code)
                removeAllViews()
                addView(SavedWordsView(context, lastTypedWord) { showTiles() })
            }
        }
    }
}

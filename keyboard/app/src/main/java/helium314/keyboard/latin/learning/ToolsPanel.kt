// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: Gboard-like tools panel. The grid button on the toolbar opens it over the keys:
// a few big labelled cards, with the rarely used tools behind "More".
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
import androidx.core.content.ContextCompat
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.R
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.dpToPx
import helium314.keyboard.latin.utils.getCodeForToolbarKey

/** What the panel asks the keyboard to do. */
interface ToolsPanelActions {
    fun onToolKey(code: Int)
    fun onResizeKeyboard()
    /** Opens a page of the app (a [helium314.keyboard.settings.SettingsDestination]). */
    fun onOpenPage(page: String)
    /** Saved-word suggestions were paused or started again. */
    fun onSuggestionsPaused()
}

/** A card: [icon] is a [KeyboardIconsSet] name or one of our drawables. */
private class Tile(
    val label: Int,
    val icon: String? = null,
    val drawable: Int = 0,
    val show: () -> Boolean = { true },
    val tap: ToolsPanel.() -> Unit,
)

private fun key(label: Int, toolbarKey: ToolbarKey, show: () -> Boolean = { true }) =
    Tile(label, icon = toolbarKey.name, show = show) { actions.onToolKey(getCodeForToolbarKey(toolbarKey)) }

/** The tools people reach for. */
private val mainTiles = listOf(
    Tile(R.string.learning_tool_saved_words, drawable = R.drawable.learning_ic_book) { showSavedWords() },
    Tile(R.string.learning_tool_height, drawable = R.drawable.learning_ic_height) { actions.onResizeKeyboard() },
    Tile(R.string.learning_tool_colours, drawable = R.drawable.ic_settings_appearance) {
        actions.onOpenPage(helium314.keyboard.settings.SettingsDestination.KeyboardColours)
    },
    key(R.string.learning_tool_emoji, ToolbarKey.EMOJI),
    key(R.string.learning_tool_clipboard, ToolbarKey.CLIPBOARD),
    key(R.string.learning_tool_voice, ToolbarKey.VOICE) { Settings.getValues().mShowsVoiceInputKey },
    key(R.string.learning_tool_text_editing, ToolbarKey.DPAD),
    key(R.string.learning_tool_settings, ToolbarKey.SETTINGS),
)

/** Still there, behind "More". */
private val moreTiles = listOf(
    key(R.string.learning_tool_one_handed, ToolbarKey.ONE_HANDED),
    key(R.string.learning_tool_numbers, ToolbarKey.NUMPAD),
    Tile(R.string.learning_tool_next_language, icon = KeyboardIconsSet.NAME_LANGUAGE_SWITCH_KEY,
        show = { RichInputMethodManager.isInitialized() && RichInputMethodManager.canSwitchLanguage() }) { actions.onToolKey(KeyCode.LANGUAGE_SWITCH) },
    key(R.string.learning_tool_undo, ToolbarKey.UNDO),
    key(R.string.learning_tool_split, ToolbarKey.SPLIT),
    key(R.string.learning_tool_incognito, ToolbarKey.INCOGNITO),
    key(R.string.learning_tool_autocorrect, ToolbarKey.AUTOCORRECT),
)

private const val COLUMNS = 3

@SuppressLint("ViewConstructor")
class ToolsPanel(context: Context, private val lastTypedWord: () -> String?, internal val actions: ToolsPanelActions) : FrameLayout(context) {
    init {
        isClickable = true // keep touches away from the keys underneath
        Settings.getValues().mColors.setBackground(this, ColorType.MAIN_BACKGROUND)
    }

    /** Shows the cards (the panel's first page). Call before showing the panel. */
    fun showTiles(more: Boolean = false) {
        removeAllViews()
        val gap = 4.dpToPx(resources)
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(gap, gap, gap, gap)
        }
        val toggle = Tile(if (more) R.string.learning_tool_less else R.string.learning_tool_more, drawable = R.drawable.learning_ic_more) {
            showTiles(!more)
        }
        val paused = LearningPrefs.paused(context)
        val pause = Tile(if (paused) R.string.learning_tool_resume else R.string.learning_tool_pause,
            drawable = if (paused) R.drawable.learning_ic_play else R.drawable.learning_ic_pause) {
            LearningPrefs.setPaused(context, !paused)
            actions.onSuggestionsPaused()
            showTiles(more)
        }
        val tiles = (if (more) mainTiles + pause + moreTiles else mainTiles).filter { it.show() } + toggle
        tiles.chunked(COLUMNS).forEach { line ->
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            line.forEach { row.addView(tileView(it), LinearLayout.LayoutParams(0, 68.dpToPx(resources), 1f).apply { setMargins(gap, gap, gap, gap) }) }
            repeat(COLUMNS - line.size) {
                row.addView(View(context), LinearLayout.LayoutParams(0, 0, 1f).apply { setMargins(gap, 0, gap, 0) })
            }
            column.addView(row)
        }
        addView(ScrollView(context).apply { addView(column) }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    internal fun showSavedWords() {
        removeAllViews()
        addView(SavedWordsView(context, lastTypedWord, { actions.onOpenPage(helium314.keyboard.settings.SettingsDestination.SavedWords) }) { showTiles() },
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun tileView(tile: Tile): View {
        val colors = Settings.getValues().mColors
        val textColor = colors.get(ColorType.KEY_TEXT)
        val accent = colors.get(ColorType.ACTION_KEY_BACKGROUND)
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            val pad = 4.dpToPx(resources)
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                cornerRadius = 18.dpToPx(resources).toFloat()
                setColor(colors.get(ColorType.KEY_BACKGROUND))
            }
            val image = if (tile.icon != null) KeyboardIconsSet.instance.getNewDrawable(tile.icon, context)
                else ContextCompat.getDrawable(context, tile.drawable)
            addView(ImageView(context).apply { setImageDrawable(image?.mutate()?.apply { setTint(accent) }) },
                LinearLayout.LayoutParams(24.dpToPx(resources), 24.dpToPx(resources)))
            addView(TextView(context).apply {
                setText(tile.label)
                setTextColor(textColor)
                textSize = 12.5f
                maxLines = 2
                gravity = Gravity.CENTER
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, 4.dpToPx(resources), 0, 0)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            contentDescription = context.getString(tile.label)
            setOnClickListener { tile.tap(this@ToolsPanel) }
        }
    }
}

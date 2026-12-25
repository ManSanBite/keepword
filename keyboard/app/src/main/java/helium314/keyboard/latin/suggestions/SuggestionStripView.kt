/*
 * Copyright (C) 2011 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */
package helium314.keyboard.latin.suggestions

import kotlin.math.roundToInt
import helium314.keyboard.latin.utils.FoldableUtils
import helium314.keyboard.latin.settings.findIndexOfDefaultSetting
import helium314.keyboard.latin.settings.createPrefKeyForBooleanSettings
import helium314.keyboard.latin.learning.ToolsPanelActions
import helium314.keyboard.keyboard.KeepwordColors
import androidx.core.view.updateLayoutParams
import androidx.core.content.edit
import android.content.res.Configuration
import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.text.style.StyleSpan
import android.util.AttributeSet
import android.util.TypedValue
import android.view.GestureDetector
import android.view.GestureDetector.SimpleOnGestureListener
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.View.OnLongClickListener
import android.view.ViewGroup
import android.widget.FrameLayout
import android.view.accessibility.AccessibilityEvent
import android.widget.ImageButton
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import androidx.core.view.doOnNextLayout
import androidx.core.view.isVisible
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Colors
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.settings.DebugSettings
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.ToolbarMode
import helium314.keyboard.latin.utils.addPinnedKey
import helium314.keyboard.latin.utils.createToolbarKey
import helium314.keyboard.latin.utils.dpToPx
import helium314.keyboard.latin.utils.getEnabledToolbarKeys
import helium314.keyboard.latin.utils.getPinnedToolbarKeys
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.removeFirst
import helium314.keyboard.latin.utils.removePinnedKey
import helium314.keyboard.latin.utils.setToolbarButtonsActivatedStateOnPrefChange
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.min
import androidx.core.view.isGone
import helium314.keyboard.latin.utils.onClickToolbarKey
import helium314.keyboard.latin.utils.onLongClickToolbarKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import helium314.keyboard.latin.learning.QuickSave
import helium314.keyboard.latin.learning.ToolsPanel
import helium314.keyboard.latin.learning.QuickSaveCandidate
import helium314.keyboard.latin.learning.Replacement
import helium314.keyboard.latin.learning.ReplacementOffer
import helium314.keyboard.latin.learning.LearningPrefs
import org.learningkeyboard.words.UsageStats

@SuppressLint("InflateParams")
class SuggestionStripView(context: Context, attrs: AttributeSet?, defStyle: Int) :
    RelativeLayout(context, attrs, defStyle), View.OnClickListener, OnLongClickListener, OnSharedPreferenceChangeListener {

    /** Construct a [SuggestionStripView] for showing suggestions to be picked by the user. */
    constructor(context: Context, attrs: AttributeSet?) : this(context, attrs, R.attr.suggestionStripViewStyle)

    interface Listener {
        fun pickSuggestionManually(word: SuggestedWordInfo?)
        fun onCodeInput(primaryCode: Int, x: Int, y: Int, isKeyRepeat: Boolean)
        fun removeSuggestion(word: String?)
        fun removeExternalSuggestions()
        fun onSwipeDownOnToolbar()
        // learning-keyboard: the user tapped a saved word (or a spelling fix) offered for a word in the message
        fun replaceWithSavedWord(offer: ReplacementOffer, useSavedWord: Boolean)
        // learning-keyboard: ask again what could be offered, after saving a word
        fun refreshSavedWordOffer()
        // learning-keyboard: the word right before the cursor, for the saved words page
        fun lastTypedWord(): String?
        // learning-keyboard: open a page of the app (a SettingsDestination)
        fun openAppPage(page: String)
    }

    private val moreSuggestionsContainer: View
    private val wordViews = ArrayList<TextView>()
    private val debugInfoViews = ArrayList<TextView>()
    // learning-keyboard: saved-word highlight and the "+ word" quick-save button
    private val originalWordBackgrounds = HashMap<TextView, Drawable?>()
    private val savedWordBackgrounds = HashMap<TextView, Drawable>() // made once per word view
    private val offerBackgrounds = HashMap<TextView, Drawable>() // learning-keyboard
    private var quickSaveCandidate: QuickSaveCandidate? = null
    private var showingSavedFeedback = false
    private var replacementOffer: ReplacementOffer? = null
    private val dividerViews = ArrayList<View>()

    init {
        val inflater = LayoutInflater.from(context)
        inflater.inflate(R.layout.suggestions_strip, this)
        moreSuggestionsContainer = inflater.inflate(R.layout.more_suggestions, null)

        val colors = Settings.getValues().mColors
        colors.setBackground(this, ColorType.STRIP_BACKGROUND)
        repeat(SuggestedWords.MAX_SUGGESTIONS) {
            val word = TextView(context, null, R.attr.suggestionWordStyle)
            word.contentDescription = resources.getString(R.string.spoken_empty_suggestion)
            word.setOnClickListener(this)
            word.setOnLongClickListener(this)
            colors.setBackground(word, ColorType.STRIP_BACKGROUND)
            originalWordBackgrounds[word] = word.background // learning-keyboard: restored when a word is not saved
            wordViews.add(word)
            val divider = inflater.inflate(R.layout.suggestion_divider, null)
            dividerViews.add(divider)
            val info = TextView(context, null, R.attr.suggestionWordStyle)
            info.setTextColor(colors.get(ColorType.KEY_TEXT))
            info.setTextSize(TypedValue.COMPLEX_UNIT_DIP, DEBUG_INFO_TEXT_SIZE_IN_DIP)
            debugInfoViews.add(info)
        }

        DEBUG_SUGGESTIONS = context.prefs().getBoolean(DebugSettings.PREF_SHOW_SUGGESTION_INFOS, Defaults.PREF_SHOW_SUGGESTION_INFOS)
    }

    // toolbar views, drawables and setup
    private val toolbar: ViewGroup = findViewById(R.id.toolbar)
    private val toolbarContainer: View = findViewById(R.id.toolbar_container)
    private val pinnedKeys: ViewGroup = findViewById(R.id.pinned_keys)
    private val suggestionsStrip: ViewGroup = findViewById(R.id.suggestions_strip)
    private val toolbarExpandKey = findViewById<ImageButton>(R.id.suggestions_strip_toolbar_key)
    private val quickSaveView: TextView = findViewById(R.id.learning_quick_save) // learning-keyboard
    private val incognitoIcon = KeyboardIconsSet.instance.getNewDrawable(ToolbarKey.INCOGNITO.name, context)
    private val toolbarArrowIcon = KeyboardIconsSet.instance.getNewDrawable(KeyboardIconsSet.NAME_TOOLBAR_KEY, context)
    private val defaultToolbarBackground: Drawable = toolbarExpandKey.background
    private val enabledToolKeyBackground = GradientDrawable()
    private var direction = 1 // 1 if LTR, -1 if RTL

    private val toolbarKeyLayoutParams = LinearLayout.LayoutParams(
        resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_edge_key_width),
        LinearLayout.LayoutParams.MATCH_PARENT
    )

    init {
        val colors = Settings.getValues().mColors

        // expand key
        // weird way of setting size (default is config_suggestions_strip_edge_key_width)
        // but better not change it or people will complain
        val toolbarHeight = min(toolbarExpandKey.layoutParams.height, resources.getDimension(R.dimen.config_suggestions_strip_height).toInt())
        toolbarExpandKey.layoutParams.height = toolbarHeight
        toolbarExpandKey.layoutParams.width = toolbarHeight // we want it square
        colors.setBackground(toolbarExpandKey, ColorType.STRIP_BACKGROUND) // necessary because background is re-used for defaultToolbarBackground
        colors.setColor(toolbarExpandKey, ColorType.TOOL_BAR_EXPAND_KEY)
        colors.setColor(toolbarExpandKey.background, ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND)

        // background indicator for pinned keys
        val color = colors.get(ColorType.TOOL_BAR_KEY_ENABLED_BACKGROUND) or -0x1000000 // ignore alpha (in Java this is more readable 0xFF000000)
        enabledToolKeyBackground.colors = intArrayOf(color, Color.TRANSPARENT)
        enabledToolKeyBackground.gradientType = GradientDrawable.RADIAL_GRADIENT
        enabledToolKeyBackground.gradientRadius = resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_height) / 2.1f

        val mToolbarMode = if (isGone) ToolbarMode.HIDDEN else Settings.getValues().mToolbarMode
        if (mToolbarMode == ToolbarMode.TOOLBAR_KEYS) {
            setToolbarVisibility(true)
        }

        // toolbar keys setup (no need to hide them any more when locked, because then suggestion strip is gone anyway
        for (key in getEnabledToolbarKeys(context.prefs())) {
            val button = createToolbarKey(context, key)
            button.layoutParams = toolbarKeyLayoutParams
            setupKey(button, colors)
            toolbar.addView(button)
        }
        for (pinnedKey in getPinnedToolbarKeys(context.prefs())) {
            val button = createToolbarKey(context, pinnedKey)
            button.layoutParams = toolbarKeyLayoutParams
            setupKey(button, colors)
            pinnedKeys.addView(button)
            val pinnedKeyInToolbar = toolbar.findViewWithTag<View>(pinnedKey)
            if (pinnedKeyInToolbar != null && Settings.getValues().mQuickPinToolbarKeys)
                pinnedKeyInToolbar.background = enabledToolKeyBackground
        }
        // learning-keyboard: stretch the toolbar to the full width, so its keys spread out evenly like Gboard's.
        // HeliBoard set a minimum width once, at the first layout, which was 0 after a keyboard reload
        // (e.g. after changing a setting), leaving the keys bunched up on one side.
        (toolbarContainer as? android.widget.HorizontalScrollView)?.isFillViewport = true

        updateKeys()
        setupQuickSaveView(colors) // learning-keyboard
    }

    private lateinit var listener: Listener
    private var suggestedWords = SuggestedWords.emptyInstance
    private var startIndexOfMoreSuggestions = 0
    private var isExternalSuggestionVisible = false // Required to disable the more suggestions if other suggestions are visible
    private val layoutHelper = SuggestionStripLayoutHelper(context, attrs, defStyle, wordViews, dividerViews, debugInfoViews)
    private val moreSuggestionsView = moreSuggestionsContainer.findViewById<MoreSuggestionsView>(R.id.more_suggestions_view).apply {
        val slidingListener = object : SimpleOnGestureListener() {
            override fun onScroll(down: MotionEvent?, me: MotionEvent, deltaX: Float, deltaY: Float): Boolean {
                if (down == null) return false
                val dy = me.y - down.y
                val dx = me.x - down.x

                if (Settings.getValues().mToolbarSwipeDownToHide && dy > 50.dpToPx(resources) && abs(dy) > abs(dx)) {
                    listener.onSwipeDownOnToolbar()
                    return true
                }

                return if (!isExternalSuggestionVisible && toolbarContainer.visibility != VISIBLE && deltaY > 0 && dy < (-10).dpToPx(resources)) showMoreSuggestions()
                else false
            }
        }
        gestureDetector = GestureDetector(context, slidingListener)
    }

    // public stuff

    val isShowingMoreSuggestionPanel get() = moreSuggestionsView.isShowingInParent

    /** A connection back to the input method. */
    fun setListener(newListener: Listener, inputView: View) {
        listener = newListener
        moreSuggestionsView.listener = newListener
        moreSuggestionsView.mainKeyboardView = inputView.findViewById(R.id.keyboard_view)
    }

    fun setRtl(isRtlLanguage: Boolean) {
        val newLayoutDirection: Int
        if (!Settings.getValues().mVarToolbarDirection)
            newLayoutDirection = LAYOUT_DIRECTION_LOCALE
        else {
            newLayoutDirection = if (isRtlLanguage) LAYOUT_DIRECTION_RTL else LAYOUT_DIRECTION_LTR
            direction = if (isRtlLanguage) -1 else 1
            toolbarExpandKey.scaleX = (if (toolbarContainer.visibility != VISIBLE) 1f else -1f) * direction
        }
        layoutDirection = newLayoutDirection
        suggestionsStrip.layoutDirection = newLayoutDirection
    }

    fun setToolbarVisibility(toolbarVisible: Boolean) {
        pinnedKeys.isVisible = !toolbarVisible
        suggestionsStrip.isVisible = !toolbarVisible
        toolbarContainer.isVisible = toolbarVisible

        if (DEBUG_SUGGESTIONS) {
            for (view in debugInfoViews) {
                view.visibility = suggestionsStrip.visibility
            }
        }

        toolbarExpandKey.scaleX = (if (toolbarVisible) -1f else 1f) * direction
        if (!toolbarVisible) hideToolsPanel() // learning-keyboard
        updateExpandKeyIcon() // learning-keyboard
        updateQuickSaveVisibility() // learning-keyboard
    }

    // learning-keyboard: Gboard-like toolbar. With the toolbar open, the button at its start is a grid that
    // opens the tools panel over the keys (and an X while the panel is open). Only when typing brings the
    // suggestions back by itself (auto hide), otherwise the button keeps closing the toolbar as before.
    private var toolsPanel: ToolsPanel? = null
    private val gridMode get() = Settings.getValues().mAutoHideToolbar

    private fun updateExpandKeyIcon() {
        if (Settings.getValues().mIncognitoModeEnabled) return // updateKeys shows the incognito icon
        val name = when {
            toolsPanel?.isVisible == true -> ToolbarKey.CLOSE_HISTORY.name
            toolbarContainer.isVisible && gridMode -> null
            else -> KeyboardIconsSet.NAME_TOOLBAR_KEY
        }
        if (name == null) {
            toolbarExpandKey.setImageResource(R.drawable.learning_ic_grid)
            toolbarExpandKey.scaleX = 1f
        } else {
            toolbarExpandKey.setImageDrawable(KeyboardIconsSet.instance.getNewDrawable(name, context))
            if (name != KeyboardIconsSet.NAME_TOOLBAR_KEY) toolbarExpandKey.scaleX = 1f
        }
    }

    private fun showToolsPanel() {
        val wrapper = rootView.findViewById<ViewGroup>(R.id.keyboard_view_wrapper) ?: return
        val keysHeight = wrapper.height
        val panel = toolsPanel?.takeIf { it.parent === wrapper } ?: ToolsPanel(context, listener::lastTypedWord, toolActions).also {
            (toolsPanel?.parent as? ViewGroup)?.removeView(toolsPanel)
            wrapper.addView(it, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, keysHeight))
            toolsPanel = it
        }
        panel.updateLayoutParams<ViewGroup.LayoutParams> { height = keysHeight }
        // its cards stay above the navigation bar, like the keys (see KeyboardSwitcher.keepAboveNavigationBar)
        panel.setPadding(0, 0, 0, wrapper.findViewById<View>(R.id.keyboard_view)?.paddingBottom ?: 0)
        panel.showTiles()
        panel.isVisible = true
        panel.bringToFront()
        updateExpandKeyIcon()
    }

    fun hideToolsPanel() {
        val panel = toolsPanel ?: return
        if (!panel.isVisible) return
        panel.isVisible = false
        updateExpandKeyIcon()
    }

    private val toolActions = object : ToolsPanelActions {
        override fun onSuggestionsPaused() = listener.refreshSavedWordOffer()
        override fun onToolKey(code: Int) {
            hideToolsPanel()
            listener.onCodeInput(code, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, false)
        }

        override fun onResizeKeyboard() {
            hideToolsPanel()
            showHeightBar()
        }

        override fun onOpenPage(page: String) {
            hideToolsPanel()
            listener.openAppPage(page)
        }
    }

    /** "Shorter" and "Taller" above the keys, which change at once. Done, or typing, closes it. */
    private fun showHeightBar() {
        clear()
        isExternalSuggestionVisible = true
        updateQuickSaveVisibility()
        val color = Settings.getValues().mColors.get(ColorType.SUGGESTED_WORD)
        fun part(label: String) = TextView(context, null, R.attr.suggestionWordStyle).apply {
            text = label
            setTextColor(color)
            textSize = 15f
            maxLines = 1
            gravity = Gravity.CENTER
        }
        val value = part(heightText(readHeight()))
        fun button(label: String, description: Int, onTap: () -> Unit) = part(label).apply {
            background = savedWordPill(SAVED_WORD_PILL_COLOR)
            contentDescription = context.getString(description)
            setOnClickListener {
                AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_PRESS)
                onTap()
            }
            minWidth = 48.dpToPx(resources)
        }
        val row = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            addView(part(context.getString(R.string.learning_height_label)), LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
            val step = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, 32.dpToPx(resources)).apply { marginEnd = 4.dpToPx(resources) }
            addView(button("−", R.string.learning_height_smaller) { value.text = heightText(changeHeight(-1)) }, step)
            addView(value, LinearLayout.LayoutParams(52.dpToPx(resources), LayoutParams.MATCH_PARENT))
            addView(button("+", R.string.learning_height_bigger) { value.text = heightText(changeHeight(1)) }, step)
            addView(button(context.getString(R.string.learning_done), R.string.learning_done) { hideLearningNote() },
                LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, 32.dpToPx(resources)).apply { marginEnd = 8.dpToPx(resources) })
        }
        learningNote = row // stays until Done or the next key
        removeCallbacks(hideNoteLater)
        suggestionsStrip.addView(row)
        setToolbarVisibility(false)
    }

    private fun heightText(scale: Float) = "${(scale * 100).roundToInt()}%"

    private fun readHeight(): Float = Settings.readHeightScale(context.prefs(),
        Settings.getValues().mDisplayOrientation == Configuration.ORIENTATION_LANDSCAPE, FoldableUtils.isFolded)

    /** One step of 5% shorter (-1) or taller (1), between 70% and 140%. */
    private fun changeHeight(step: Int): Float {
        val landscape = Settings.getValues().mDisplayOrientation == Configuration.ORIENTATION_LANDSCAPE
        val scale = ((readHeight() * 20).roundToInt() + step).coerceIn(14, 28) / 20f
        val key = createPrefKeyForBooleanSettings(Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX,
            findIndexOfDefaultSetting(landscape, FoldableUtils.isFolded), 2)
        context.prefs().edit { putFloat(key, scale) }
        post { KeyboardSwitcher.getInstance().reloadKeyboard() }
        return scale
    }

    fun setSuggestions(suggestions: SuggestedWords, isRtlLanguage: Boolean) {
        if (learningNote != null) { suggestedWords = suggestions; return } // learning-keyboard: let the line be read
        clear()
        setRtl(isRtlLanguage)
        suggestedWords = suggestions
        startIndexOfMoreSuggestions = layoutHelper.layoutAndReturnStartIndexOfMoreSuggestions(
            context, suggestedWords, suggestionsStrip, this
        )
        isExternalSuggestionVisible = false
        updateKeys()
        applySavedWordHighlights() // learning-keyboard
        applyReplacementOffer() // learning-keyboard
        updateQuickSaveVisibility() // learning-keyboard
    }

    // learning-keyboard: onClose runs when the close button is tapped
    @JvmOverloads
    fun setExternalSuggestionView(view: View?, addCloseButton: Boolean, onClose: (() -> Unit)? = null) {
        clear()
        learningNote = null // learning-keyboard
        isExternalSuggestionVisible = true
        updateQuickSaveVisibility() // learning-keyboard: no quick-save button over clipboard or inline suggestions

        if (addCloseButton) {
            val wrapper = LinearLayout(context)
            suggestionsStrip.doOnNextLayout {
                wrapper.layoutParams = LinearLayout.LayoutParams(suggestionsStrip.width - 30.dpToPx(resources), LayoutParams.MATCH_PARENT)
            }
            wrapper.addView(view)
            suggestionsStrip.addView(wrapper)

            val closeButton = createToolbarKey(context, ToolbarKey.CLOSE_HISTORY)
            closeButton.layoutParams = toolbarKeyLayoutParams
            setupKey(closeButton, Settings.getValues().mColors)
            closeButton.setOnClickListener {
                onClose?.invoke()
                listener.removeExternalSuggestions()
            }
            suggestionsStrip.addView(closeButton)
        } else {
            suggestionsStrip.addView(view)
        }

        if (Settings.getValues().mAutoHideToolbar) setToolbarVisibility(false)
    }

    fun setMoreSuggestionsHeight(remainingHeight: Int) {
        layoutHelper.setMoreSuggestionsHeight(remainingHeight)
    }

    fun dismissMoreSuggestionsPanel() {
        moreSuggestionsView.dismissPopupKeysPanel()
    }

    // learning-keyboard: start of the learning features in the suggestion bar

    /** The word the "+ word" button should offer, or null to hide it. Call before [setSuggestions]. */
    fun setQuickSaveCandidate(candidate: QuickSaveCandidate?) {
        if (showingSavedFeedback) return // let the "Saved" check mark finish
        if (candidate === quickSaveCandidate) return
        quickSaveCandidate = candidate
        if (candidate != null) {
            quickSaveView.text = resources.getString(R.string.learning_quick_save_label, candidate.saveAs)
            quickSaveView.contentDescription = resources.getString(R.string.learning_quick_save_description, candidate.saveAs)
            quickSaveView.isEnabled = true
        }
    }

    private fun setupQuickSaveView(colors: Colors) {
        val radius = 16.dpToPx(resources).toFloat()
        quickSaveView.background = GradientDrawable().apply {
            cornerRadius = radius
            setColor(SAVED_WORD_HIGHLIGHT_COLOR and 0x00FFFFFF or (0x40 shl 24))
            setStroke(2.dpToPx(resources), SAVED_WORD_HIGHLIGHT_COLOR)
        }
        quickSaveView.setTextColor(colors.get(ColorType.SUGGESTED_WORD))
        quickSaveView.setOnClickListener { onQuickSaveTapped(keepTypedSpelling = false) }
        quickSaveView.setOnLongClickListener {
            onQuickSaveTapped(keepTypedSpelling = true)
            true
        }
    }

    private fun onQuickSaveTapped(keepTypedSpelling: Boolean) {
        val candidate = quickSaveCandidate ?: return
        AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_PRESS)
        QuickSave.save(context, candidate, keepTypedSpelling)
        showingSavedFeedback = true
        val saved = if (keepTypedSpelling) candidate.typed else candidate.saveAs
        val note = QuickSave.noteFor(context, saved, candidate.language) // formal word, or not in the library
        quickSaveView.isEnabled = false
        quickSaveView.text = if (keepTypedSpelling && candidate.isSpellingFix)
            resources.getString(R.string.learning_quick_save_kept_spelling, candidate.typed.lowercase())
        else resources.getString(R.string.learning_quick_save_done)
        applySavedWordHighlights()
        applyReplacementOffer()
        postDelayed({
            showingSavedFeedback = false
            quickSaveCandidate = null
            updateQuickSaveVisibility()
            note?.let { showLearningNote(it) }
            listener.refreshSavedWordOffer()
        }, SAVED_FEEDBACK_MILLIS)
    }

    private fun updateQuickSaveVisibility() {
        val show = (quickSaveCandidate != null || showingSavedFeedback) && !isExternalSuggestionVisible
                && !toolbarContainer.isVisible && suggestionsStrip.isVisible
        // mark the word shown even when the button was already showing for an earlier word
        if (show) quickSaveCandidate?.shown = true
        if (quickSaveView.isVisible == show) return
        quickSaveView.isVisible = show
        // the suggestions get narrower or wider: lay them out again once the new width is known
        suggestionsStrip.doOnNextLayout { post { relayoutSuggestions() } }
    }

    private fun relayoutSuggestions() {
        // learning-keyboard: an empty bar is laid out too, so that an offer can go in one of its slots
        if (isExternalSuggestionVisible || (suggestedWords.isEmpty() && replacementOffer == null)) return
        suggestionsStrip.removeAllViews()
        if (DEBUG_SUGGESTIONS) removeAllDebugInfoViews()
        startIndexOfMoreSuggestions = layoutHelper.layoutAndReturnStartIndexOfMoreSuggestions(
            context, suggestedWords, suggestionsStrip, this
        )
        applySavedWordHighlights()
        applyReplacementOffer()
    }

    /** A saved word to offer in place of a typed word, or null. Call before [setSuggestions]. */
    fun setReplacementOffer(offer: ReplacementOffer?) {
        replacementOffer = offer
    }

    /** The brain answered after the bar was drawn: draw it again with (or without) the offer. */
    fun showReplacementOffer(offer: ReplacementOffer?) {
        if (offer == replacementOffer) return
        val appeared = offer != null && replacementOffer == null
        val gone = offer == null
        replacementOffer = offer
        if (learningNote != null || isExternalSuggestionVisible) return // leave what is being read
        if (gone && suggestedWords.isEmpty()) clear() else relayoutSuggestions()
        // the toolbar would hide it; only step in when there is something new to show
        if (appeared && Settings.getValues().mAutoHideToolbar) setToolbarVisibility(false)
    }

    private var learningNote: View? = null
    private val hideNoteLater = Runnable { hideLearningNote() }

    /**
     * One short line in the bar, after a saved word is used or saved. It leaves by itself, or at the
     * next key press. Tapping it shows [more] (meaning and tone). With an Arabic version, a small
     * button switches between the two languages; the choice is remembered.
     */
    fun showLearningNote(line: String, more: String = "", lineArabic: String = "", moreArabic: String = "") {
        if (line.isBlank()) return
        clear()
        isExternalSuggestionVisible = true
        updateQuickSaveVisibility()
        val color = Settings.getValues().mColors.get(ColorType.SUGGESTED_WORD)
        var arabic = lineArabic.isNotBlank() && LearningPrefs.explainArabic(context)
        var detail = false
        val text = TextView(context, null, R.attr.suggestionWordStyle).apply {
            setTextColor(color)
            textSize = 13f
            setSingleLine(false)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
        }
        val language = TextView(context, null, R.attr.suggestionWordStyle).apply {
            setTextColor(Settings.getValues().mColors.get(ColorType.ACTION_KEY_BACKGROUND))
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = savedWordPill(Settings.getValues().mColors.get(ColorType.KEY_BACKGROUND))
            contentDescription = context.getString(R.string.learning_explain_other_language)
            layoutParams = LinearLayout.LayoutParams(44.dpToPx(resources), LayoutParams.MATCH_PARENT)
            isVisible = lineArabic.isNotBlank()
        }
        fun show() {
            val shown = if (arabic) (if (detail) moreArabic else lineArabic) else (if (detail) more else line)
            text.text = shown
            text.textDirection = if (arabic) TEXT_DIRECTION_RTL else TEXT_DIRECTION_LTR
            text.gravity = Gravity.CENTER_VERTICAL or (if (arabic) Gravity.RIGHT else Gravity.LEFT)
            language.text = if (arabic) "EN" else "ع"
        }
        fun stay() {
            removeCallbacks(hideNoteLater)
            postDelayed(hideNoteLater, NOTE_MILLIS)
        }
        show()
        if (more.isNotBlank()) text.setOnClickListener {
            detail = !detail
            if (detail) UsageStats.get(context).count(UsageStats.Event.EXPLAINED)
            show()
            stay()
        }
        language.setOnClickListener {
            arabic = !arabic
            LearningPrefs.setExplainArabic(context, arabic)
            show()
            stay()
        }
        val view = LinearLayout(context).apply {
            addView(text)
            addView(language)
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            alpha = 0f
            animate().alpha(1f).duration = 250
        }
        learningNote = view
        suggestionsStrip.addView(view)
        if (Settings.getValues().mAutoHideToolbar) setToolbarVisibility(false)
        removeCallbacks(hideNoteLater)
        postDelayed(hideNoteLater, NOTE_MILLIS)
    }

    /** Back to the normal suggestions. */
    fun hideLearningNote() {
        if (learningNote == null) return
        learningNote = null
        removeCallbacks(hideNoteLater)
        setSuggestions(suggestedWords, layoutDirection == LAYOUT_DIRECTION_RTL)
    }

    /** "tired → exhausted", or only the new word if the slot is too narrow for both. */
    private fun showOfferLabel(slot: TextView, offer: ReplacementOffer) {
        val room = (suggestionsStrip.width / 3 - 24.dpToPx(resources)).toFloat() // one slot, inside the pill
        slot.textScaleX = 1f
        var label = offer.label
        if (room > 0 && slot.paint.measureText(label) * 0.7f > room) label = offer.shortLabel
        val width = slot.paint.measureText(label)
        if (room > 0 && width > room) slot.textScaleX = (room / width).coerceAtLeast(0.7f)
        slot.text = label
        slot.contentDescription = offer.label
    }

    /**
     * Shows the replacement offer in the first suggestion slot (the side away from the save button),
     * with the saved-word color. The middle slot, which space bar autocorrect uses, is left alone.
     */
    private fun applyReplacementOffer() {
        val offer = replacementOffer ?: return
        if (isExternalSuggestionVisible || suggestedWords is PunctuationSuggestions) return
        // never the middle slot, and never the slot showing the typed word: tapping that is how
        // the user stops an autocorrect
        val center = wordViews.getOrNull(layoutHelper.centerPositionInStrip())
        val slot = wordViews.firstOrNull { view ->
            view.parent === suggestionsStrip && view !== center
                && (view.tag as? Int)?.let { it < suggestedWords.size && suggestedWords.getInfo(it).isKindOf(SuggestedWordInfo.KIND_TYPED) } != true
        } ?: return
        showOfferLabel(slot, offer)
        Replacement.shown(context, offer)
        slot.tag = offer
        slot.isEnabled = true
        slot.setTextColor(KeepwordColors.ON_GOLD)
        slot.background = offerBackground(slot)
    }

    /** The solid gold chip of an offer, inset like the saved-word highlight. */
    private fun offerBackground(wordView: TextView): Drawable = offerBackgrounds.getOrPut(wordView) {
        LayerDrawable(arrayOf<Drawable>(savedWordPill(SAVED_WORD_HIGHLIGHT_COLOR))).apply {
            val h = 4.dpToPx(resources)
            val v = 5.dpToPx(resources)
            setLayerInset(0, h, v, h, v)
        }
    }

    /**
     * Shows where the word would go, "…i am so [tired] today", with a button for each change and an X
     * to skip it. Typing on also closes it.
     */
    private fun showReplacementReview(offer: ReplacementOffer) {
        val text = SpannableStringBuilder()
        val twoButtons = offer.spelling != null && offer.saved != null // then there is only room for the word itself
        if (!twoButtons && offer.contextBefore.isNotEmpty()) text.append("…").append(offer.contextBefore).append(' ')
        val start = text.length
        text.append(offer.offer.typed)
        text.setSpan(BackgroundColorSpan(SAVED_WORD_PILL_COLOR), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        text.setSpan(StyleSpan(Typeface.BOLD), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (!twoButtons && offer.contextAfter.isNotEmpty()) text.append(' ').append(offer.contextAfter).append("…")

        val color = Settings.getValues().mColors.get(ColorType.SUGGESTED_WORD)
        fun part(label: CharSequence) = TextView(context, null, R.attr.suggestionWordStyle).apply {
            this.text = label
            setTextColor(color)
            maxLines = 1
        }
        val preview = part(text).apply {
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
        }
        fun confirm(label: String, useSavedWord: Boolean) = part(label).apply {
            background = savedWordPill(SAVED_WORD_HIGHLIGHT_COLOR)
            setTextColor(KeepwordColors.ON_GOLD)
            setOnClickListener { listener.replaceWithSavedWord(offer, useSavedWord) }
        }
        val row = LinearLayout(context).apply {
            addView(preview)
            offer.spelling?.let { addView(confirm("✓ $it", false)) }
            offer.saved?.let { saved ->
                addView(confirm(offer.elsewhere?.let { "✓ $it → $saved" } ?: "✓ $saved", true))
            }
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        setExternalSuggestionView(row, true) { Replacement.dismiss(context, offer) }
    }

    private fun savedWordPill(color: Int = SAVED_WORD_PILL_COLOR) = GradientDrawable().apply {
        cornerRadius = 14.dpToPx(resources).toFloat()
        setColor(color)
    }

    /** Shows the learner's saved words in their own color among the normal suggestions. */
    private fun applySavedWordHighlights() {
        val store = QuickSave.store(context)
        for (wordView in wordViews) {
            val original = originalWordBackgrounds[wordView]
            val index = wordView.tag as? Int
            val isSaved = index != null && index < suggestedWords.size && wordView.parent != null
                    && suggestedWords !is PunctuationSuggestions && store.contains(suggestedWords.getWord(index))
            val background = if (isSaved) savedWordBackground(wordView) else original
            if (wordView.background !== background) wordView.background = background
        }
    }

    private fun savedWordBackground(wordView: TextView): Drawable = savedWordBackgrounds.getOrPut(wordView) {
        val original = originalWordBackgrounds[wordView]
        val pill = savedWordPill()
        val layers = if (original != null) arrayOf(original, pill) else arrayOf<Drawable>(pill)
        LayerDrawable(layers).apply {
            val pillIndex = layers.size - 1
            val h = 4.dpToPx(resources)
            val v = 6.dpToPx(resources)
            setLayerInset(pillIndex, h, v, h, v)
        }
    }

    // learning-keyboard: end of the learning features in the suggestion bar

    // overrides: necessarily public, but not used from outside

    override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
        setToolbarButtonsActivatedStateOnPrefChange(pinnedKeys, key)
        setToolbarButtonsActivatedStateOnPrefChange(toolbar, key)
        if (key == Settings.PREF_ALWAYS_INCOGNITO_MODE)
            GlobalScope.launch { delay(10); withContext(Dispatchers.Main) { updateKeys() } }
    }

    override fun onVisibilityChanged(view: View, visibility: Int) {
        super.onVisibilityChanged(view, visibility)
        // workaround for a bug with inline suggestions views that just keep showing up otherwise, https://github.com/HeliBorg/HeliBoard/pull/386
        if (view === this)
            suggestionsStrip.visibility = visibility
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        dismissMoreSuggestionsPanel()
        hideToolsPanel() // learning-keyboard
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        // Called by the framework when the size is known. Show the important notice if applicable.
        // This may be overridden by showing suggestions later, if applicable.
    }

    override fun dispatchPopulateAccessibilityEvent(event: AccessibilityEvent): Boolean {
        // Don't populate accessibility event with suggested words and voice key.
        return true
    }

    override fun onInterceptTouchEvent(motionEvent: MotionEvent): Boolean {
        // Detecting sliding up finger to show MoreSuggestionsView.
        return moreSuggestionsView.shouldInterceptTouchEvent(motionEvent)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(motionEvent: MotionEvent): Boolean {
        moreSuggestionsView.touchEvent(motionEvent)
        return true
    }

    override fun onClick(view: View) {
        val tag = view.tag
        if (tag is ToolbarKey) {
            onClickToolbarKey(view) { listener.onCodeInput(it, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, false) }
            return
        }
        AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_PRESS)
        if (view === toolbarExpandKey) {
            // learning-keyboard: grid button opens the tools panel, X closes it
            when {
                toolsPanel?.isVisible == true -> hideToolsPanel()
                toolbarContainer.isVisible && gridMode -> showToolsPanel()
                else -> setToolbarVisibility(toolbarContainer.visibility != VISIBLE)
            }
        }

        if (tag is ReplacementOffer) { // learning-keyboard
            showReplacementReview(tag)
            return
        }
        // tag for word views is set in SuggestionStripLayoutHelper (setupWordViewsTextAndColor, layoutPunctuationSuggestions)
        if (tag is Int) {
            if (tag >= suggestedWords.size) {
                return
            }
            val wordInfo = suggestedWords.getInfo(tag)
            listener.pickSuggestionManually(wordInfo)
        }
    }

    override fun onLongClick(view: View): Boolean {
        if (view.tag is ToolbarKey) {
            onLongClickToolbarKey(view)
            return true
        }
        AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(this, HapticEvent.KEY_LONG_PRESS)
        return if (view is TextView && wordViews.contains(view)) {
            onLongClickSuggestion(view)
        } else {
            showMoreSuggestions()
        }
    }

    // actually private stuff

    private fun onLongClickToolbarKey(view: View) {
        val tag = view.tag as? ToolbarKey ?: return
        if (!Settings.getValues().mQuickPinToolbarKeys || view.parent === pinnedKeys) {
            onLongClickToolbarKey(view) { code, isRepeat -> listener.onCodeInput(code, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, isRepeat) }
        } else if (view.parent === toolbar) {
            AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(this, HapticEvent.KEY_LONG_PRESS)
            val pinnedKeyView = pinnedKeys.findViewWithTag<View>(tag)
            if (pinnedKeyView == null) {
                addKeyToPinnedKeys(tag)
                toolbar.findViewWithTag<View>(tag).background = enabledToolKeyBackground
                addPinnedKey(context.prefs(), tag)
            } else {
                removePinnedKey(context.prefs(), tag)
                toolbar.findViewWithTag<View>(tag).background = defaultToolbarBackground.constantState?.newDrawable(resources)
                pinnedKeys.removeView(pinnedKeyView)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility") // no need for View#performClick, we only return false mostly anyway
    private fun onLongClickSuggestion(wordView: TextView): Boolean {
        if (wordView.tag is ReplacementOffer) return true // learning-keyboard: no delete icon on the user's saved word
        var showIcon = true
        if (wordView.tag is Int) {
            val index = wordView.tag as Int
            val type = suggestedWords.getInfo(index).sourceDict
            if (type == Dictionary.DICTIONARY_USER_TYPED || type == Dictionary.DICTIONARY_HARDCODED)
                showIcon = false
        }
        if (showIcon) {
            val icon = KeyboardIconsSet.instance.getNewDrawable(KeyboardIconsSet.NAME_BIN, context)!!
            Settings.getValues().mColors.setColor(icon, ColorType.REMOVE_SUGGESTION_ICON)
            val w = icon.intrinsicWidth
            val h = icon.intrinsicHeight
            wordView.setCompoundDrawablesWithIntrinsicBounds(icon, null, null, null)
            wordView.ellipsize = TextUtils.TruncateAt.END
            val downOk = AtomicBoolean(false)
            wordView.setOnTouchListener { _, motionEvent ->
                if (motionEvent.action == MotionEvent.ACTION_UP && downOk.get()) {
                    val x = motionEvent.x
                    val y = motionEvent.y
                    if (0 < x && x < w && 0 < y && y < h) {
                        removeSuggestion(wordView)
                        wordView.cancelLongPress()
                        wordView.isPressed = false
                        return@setOnTouchListener true
                    }
                } else if (motionEvent.action == MotionEvent.ACTION_DOWN) {
                    val x = motionEvent.x
                    val y = motionEvent.y
                    if (0 < x && x < w && 0 < y && y < h) {
                        downOk.set(true)
                    }
                }
                false
            }
        }
        // learning-keyboard: long-press offers to save this suggestion with the "+ word" button
        (wordView.tag as? Int)?.takeIf { it < suggestedWords.size && suggestedWords !is PunctuationSuggestions }?.let { index ->
            val language = Settings.getValues().mLocale.language
            QuickSave.candidateForSuggestion(context, suggestedWords.getWord(index), language)?.let {
                setQuickSaveCandidate(it)
                updateQuickSaveVisibility()
            }
        }
        if (DebugFlags.DEBUG_ENABLED && (isShowingMoreSuggestionPanel || !showMoreSuggestions())) {
            showSourceDict(wordView)
            return true
        }
        return showMoreSuggestions()
    }

    private fun showMoreSuggestions(): Boolean {
        if (suggestedWords.size <= startIndexOfMoreSuggestions) {
            return false
        }
        if (!moreSuggestionsView.show(
                suggestedWords, startIndexOfMoreSuggestions, moreSuggestionsContainer, layoutHelper, this
        ))
            return false
        for (i in 0..<startIndexOfMoreSuggestions) {
            wordViews[i].isPressed = false
        }
        return true
    }

    private fun showSourceDict(wordView: TextView) {
        val word = wordView.text.toString()
        val index = wordView.tag as? Int ?: return
        val suggestedWords = suggestedWords
        if (index >= suggestedWords.size) return
        val info = suggestedWords.getInfo(index)
        if (info.word != word) return

        if (isShowingMoreSuggestionPanel) {
            moreSuggestionsView.dismissPopupKeysPanel()
        }
        var text = info.sourceDict.mDictType + ":" + info.sourceDict.mLocale
        if (index == 1 && suggestedWords.typedWordInfo != null && suggestedWords.typedWordInfo.sourceDict.mDictType != Dictionary.TYPE_USER_TYPED) {
            val dict = suggestedWords.typedWordInfo.sourceDict
            text += "\n${suggestedWords.typedWordInfo.word}: ${dict.mDictType}:${dict.mLocale}"
        }
        KeyboardSwitcher.getInstance().showToast(text, true)
    }

    private fun removeSuggestion(wordView: TextView) {
        val word = wordView.text.toString()
        listener.removeSuggestion(word)
        moreSuggestionsView.dismissPopupKeysPanel()
        // show suggestions, but without the removed word
        val newSuggestedWords = SuggestedWords(
            suggestedWords.filter { it.word != word },
            suggestedWords.rawSuggestions?.filter { it.word != word },
            suggestedWords.typedWordInfo, suggestedWords.typedWordValid, suggestedWords.willAutoCorrect,
            suggestedWords.isObsoleteSuggestions, suggestedWords.inputStyle, suggestedWords.sequenceNumber
        )
        setSuggestions(newSuggestedWords, direction != 1)
        suggestionsStrip.isVisible = true

        // Show the toolbar if no suggestions are left and the "Auto show toolbar" setting is enabled
        if (this.suggestedWords.isEmpty() && Settings.getValues().mAutoShowToolbar) {
            setToolbarVisibility(true)
        }
    }

    private fun clear() {
        suggestionsStrip.removeAllViews()
        if (DEBUG_SUGGESTIONS) removeAllDebugInfoViews()
        if (!toolbarContainer.isVisible)
            suggestionsStrip.isVisible = true
        dismissMoreSuggestionsPanel()
        for (word in wordViews) {
            word.setOnTouchListener(null)
        }
    }

    private fun removeAllDebugInfoViews() {
        for (debugInfoView in debugInfoViews) {
            val parent = debugInfoView.parent
            if (parent is ViewGroup) {
                parent.removeView(debugInfoView)
            }
        }
    }

    fun updateVoiceKey() {
        val show = Settings.getValues().mShowsVoiceInputKey
        toolbar.findViewWithTag<View>(ToolbarKey.VOICE)?.isVisible = show
        pinnedKeys.findViewWithTag<View>(ToolbarKey.VOICE)?.isVisible = show
    }

    private fun updateKeys() {
        updateVoiceKey()
        val settingsValues = Settings.getValues()

        val toolbarIsExpandable = settingsValues.mToolbarMode == ToolbarMode.EXPANDABLE
        if (settingsValues.mIncognitoModeEnabled) {
            toolbarExpandKey.setImageDrawable(incognitoIcon)
            toolbarExpandKey.isVisible = true
        } else {
            toolbarExpandKey.setImageDrawable(toolbarArrowIcon)
            toolbarExpandKey.isVisible = toolbarIsExpandable
        }

        toolbarExpandKey.setOnClickListener(if (!toolbarIsExpandable) null else this)
        pinnedKeys.visibility = suggestionsStrip.visibility
        isExternalSuggestionVisible = false
        updateExpandKeyIcon() // learning-keyboard
    }

    private fun addKeyToPinnedKeys(pinnedKey: ToolbarKey) {
        val original = toolbar.findViewWithTag<ImageButton>(pinnedKey) ?: return
        // copy the original key to a new ImageButton
        val copy = ImageButton(context, null, R.attr.suggestionWordStyle)
        copy.tag = pinnedKey
        copy.scaleType = original.scaleType
        copy.scaleX = original.scaleX
        copy.scaleY = original.scaleY
        copy.contentDescription = original.contentDescription
        copy.setImageDrawable(original.drawable)
        copy.layoutParams = original.layoutParams
        copy.isActivated = original.isActivated
        setupKey(copy, Settings.getValues().mColors)
        pinnedKeys.addView(copy)
    }

    private fun setupKey(view: ImageButton, colors: Colors) {
        view.setOnClickListener(this)
        view.setOnLongClickListener(this)
        (view.layoutParams as LinearLayout.LayoutParams).weight = 1f
        colors.setColor(view, ColorType.TOOL_BAR_KEY)
        colors.setBackground(view, ColorType.STRIP_BACKGROUND)
    }

    companion object {
        @JvmField
        var DEBUG_SUGGESTIONS = false
        private const val DEBUG_INFO_TEXT_SIZE_IN_DIP = 6.5f
        // learning-keyboard: the app's highlight color for saved words (soft yellow)
        private const val SAVED_WORD_HIGHLIGHT_COLOR = 0xFFFFD166.toInt()
        private const val SAVED_WORD_PILL_COLOR = 0x66FFD166
        private const val NOTE_MILLIS = 5000L // learning-keyboard
        private const val SAVED_FEEDBACK_MILLIS = 1000L
        private val TAG = SuggestionStripView::class.java.simpleName
    }
}

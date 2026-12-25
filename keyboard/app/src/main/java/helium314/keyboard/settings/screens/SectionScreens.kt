// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: settings organized like Gboard's. The first page lists sections; each section shows
// the settings people usually change first, then an "Advanced" part with the rest of that topic.
// The settings themselves are HeliBoard's (from the SettingsContainer); only where they are shown changes.
package helium314.keyboard.settings.screens

import android.os.Build
import org.learningkeyboard.words.SavedWordStore
import helium314.keyboard.settings.preferences.SettingsCard
import helium314.keyboard.settings.preferences.PreferenceCategory
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import helium314.keyboard.keyboard.KeyboardActionListener
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.NextScreenIcon
import helium314.keyboard.latin.utils.SubtypeLocaleUtils.displayName
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.ToolbarMode
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.locale
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.LearningSettings
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsDestination
import helium314.keyboard.settings.SettingsWithoutKey
import helium314.keyboard.settings.preferences.Preference

/**
 * The first settings page: the few things people change, in cards. The rest is one tap further,
 * under "More settings", so the page does not overwhelm.
 */
@Composable
fun SectionsHomeScreen(onClickBack: () -> Unit, navigate: (String) -> Unit) {
    val ctx = LocalContext.current
    @Suppress("UNUSED_VARIABLE")
    val prefsVersion = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()?.value
    var showMore by rememberSaveable { mutableStateOf(false) }
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.learning_basic_settings_title),
        settings = emptyList(),
    ) {
        Scaffold(contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) { innerPadding ->
            Column(Modifier.verticalScroll(rememberScrollState()).then(Modifier.padding(innerPadding))
                .padding(horizontal = 14.dp, vertical = 6.dp)) {
                @Composable
                fun row(title: Int, icon: Int, route: String, description: String? = null) = Preference(
                    name = stringResource(title),
                    description = description,
                    onClick = { navigate(route) },
                    icon = icon
                ) { NextScreenIcon() }
                SettingsCard {
                    val count = SavedWordStore.get(ctx).snapshot().size
                    row(R.string.learning_tool_saved_words, R.drawable.learning_ic_book, SettingsDestination.SavedWords,
                        stringResource(R.string.learning_saved_words_count, count))
                    row(R.string.learning_browse_title, R.drawable.learning_ic_add_words, SettingsDestination.BrowseWords)
                    row(R.string.learning_progress_title, R.drawable.learning_ic_chart, SettingsDestination.Progress)
                }
                PreferenceCategory(stringResource(R.string.learning_group_typing))
                SettingsCard {
                    row(R.string.language_and_layouts_title, R.drawable.ic_settings_languages, SettingsDestination.Languages,
                        SubtypeSettings.getEnabledSubtypes(true).joinToString(", ") { it.displayName() })
                    row(R.string.settings_screen_preferences, R.drawable.ic_settings_preferences, SettingsDestination.Preferences)
                    row(R.string.learning_section_corrections, R.drawable.ic_settings_correction, SettingsDestination.TextCorrection)
                    row(R.string.learning_section_glide, R.drawable.ic_settings_gesture, SettingsDestination.GestureTyping)
                }
                PreferenceCategory(stringResource(R.string.learning_group_look))
                SettingsCard {
                    row(R.string.learning_colours_title, R.drawable.ic_settings_appearance, SettingsDestination.KeyboardColours)
                    row(R.string.learning_section_theme, R.drawable.ic_settings_layout, SettingsDestination.Appearance)
                }
                SettingsCard {
                    Preference(
                        name = stringResource(if (showMore) R.string.learning_fewer_settings else R.string.learning_more_settings),
                        description = if (showMore) null else stringResource(R.string.learning_more_settings_summary),
                        onClick = { showMore = !showMore },
                        icon = R.drawable.learning_ic_more,
                    )
                    AnimatedVisibility(showMore) {
                        Column {
                            row(R.string.learning_section_emoji, R.drawable.sym_keyboard_smiley_lxx, SettingsDestination.Emoji)
                            row(R.string.settings_screen_toolbar, R.drawable.ic_settings_toolbar, SettingsDestination.Toolbar)
                            row(R.string.learning_section_clipboard, R.drawable.sym_keyboard_clipboard_lxx, SettingsDestination.Clipboard)
                            row(R.string.dictionary_settings_category, R.drawable.ic_dictionary, SettingsDestination.Dictionaries)
                            row(R.string.settings_screen_advanced, R.drawable.ic_settings_advanced, SettingsDestination.Advanced)
                            row(R.string.settings_screen_about, R.drawable.ic_settings_about, SettingsDestination.About)
                        }
                    }
                }
            }
        }
    }
}

/** A section: [main] first; [advanced] stays hidden until "Show more options" is tapped. */
@Composable
private fun SectionScreen(title: Int, onClickBack: () -> Unit, main: List<Any?>, advanced: List<Any?>) {
    val advancedShown = advanced.filterNotNull()
    var showAll by rememberSaveable { mutableStateOf(false) }
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(title),
        settings = main + if (advancedShown.isEmpty() || !showAll) emptyList() else listOf(R.string.learning_section_advanced) + advanced,
        footer = if (advancedShown.isEmpty() || showAll) null else {
            {
                SettingsCard {
                    Preference(name = stringResource(R.string.learning_show_more_options), onClick = { showAll = true },
                        icon = R.drawable.learning_ic_more)
                }
            }
        }
    )
}

/** Reads the prefs, and recomposes the screen when one changes (so settings that depend on others appear). */
@Composable
private fun sectionPrefs() = LocalContext.current.let { ctx ->
    @Suppress("UNUSED_VARIABLE")
    val prefsVersion = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()?.value
    ctx.prefs()
}

private val localesWithLocalizedNumberRow = listOf("ar", "bn", "ckb", "fa", "gu", "hi", "kn", "mr", "ne", "th", "ur")

@Composable
fun PreferencesSection(onClickBack: () -> Unit) {
    val prefs = sectionPrefs()
    val vibrate = prefs.getBoolean(Settings.PREF_VIBRATE_ON, Defaults.PREF_VIBRATE_ON)
    val hints = prefs.getBoolean(Settings.PREF_SHOW_HINTS, Defaults.PREF_SHOW_HINTS)
    val numberRow = prefs.getBoolean(Settings.PREF_SHOW_NUMBER_ROW, Defaults.PREF_SHOW_NUMBER_ROW)
    val hSwipe = Settings.readHorizontalSpaceSwipe(prefs)
    val vSwipe = Settings.readVerticalSpaceSwipe(prefs)
    val split = listOf(Settings.PREF_ENABLE_SPLIT_KEYBOARD, Settings.PREF_ENABLE_SPLIT_KEYBOARD_LANDSCAPE,
        Settings.PREF_ENABLE_SPLIT_KEYBOARD_FOLDED, Settings.PREF_ENABLE_SPLIT_KEYBOARD_FOLDED_LANDSCAPE)
        .any { prefs.getBoolean(it, Defaults.PREF_ENABLE_SPLIT_KEYBOARD) }
    SectionScreen(R.string.settings_screen_preferences, onClickBack,
        main = listOf(
            Settings.PREF_SHOW_NUMBER_ROW,
            LearningSettings.LANGUAGE_SWITCH,
            Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX,
            if (AudioAndHapticFeedbackManager.getInstance().hasVibrator()) Settings.PREF_VIBRATE_ON else null,
            Settings.PREF_SOUND_ON,
        ),
        advanced = listOf(
            Settings.PREF_SHOW_EMOJI_KEY,
            LearningSettings.SYSTEM_LANGUAGES,
            Settings.PREF_POPUP_ON,
            Settings.PREF_SHOW_HINTS,
            if (hints) Settings.PREF_POPUP_KEYS_HINT_ORDER else null,
            Settings.PREF_POPUP_KEYS_ORDER,
            Settings.PREF_SHOW_POPUP_HINTS,
            Settings.PREF_SHOW_TLD_POPUP_KEYS,
            Settings.PREF_MORE_POPUP_KEYS,
            Settings.PREF_REMOVE_REDUNDANT_POPUPS,
            Settings.PREF_KEY_LONGPRESS_TIMEOUT,
            if (vibrate) Settings.PREF_VIBRATION_DURATION_SETTINGS else null,
            if (vibrate) Settings.PREF_VIBRATE_IN_DND_MODE else null,
            if (prefs.getBoolean(Settings.PREF_SOUND_ON, Defaults.PREF_SOUND_ON)) Settings.PREF_KEYPRESS_SOUND_VOLUME else null,
            if (SubtypeSettings.getEnabledSubtypes(true).any { it.locale().language in localesWithLocalizedNumberRow })
                Settings.PREF_LOCALIZED_NUMBER_ROW else null,
            if (hints && numberRow) Settings.PREF_SHOW_NUMBER_ROW_HINTS else null,
            if (!numberRow) Settings.PREF_SHOW_NUMBER_ROW_IN_SYMBOLS else null,
            Settings.PREF_LANGUAGE_SWITCH_KEY,
            Settings.PREF_SAVE_SUBTYPE_PER_APP,
            Settings.PREF_SHOW_DPAD_KEY,
            Settings.PREF_SPACE_HORIZONTAL_SWIPE,
            Settings.PREF_SPACE_VERTICAL_SWIPE,
            if (hSwipe == KeyboardActionListener.SwipeAction.SWITCH_LANGUAGE || vSwipe == KeyboardActionListener.SwipeAction.SWITCH_LANGUAGE)
                Settings.PREF_LANGUAGE_SWIPE_DISTANCE else null,
            if (vSwipe == KeyboardActionListener.SwipeAction.TOUCHPAD_MODE) Settings.PREF_TOUCHPAD_SENSITIVITY else null,
            if (vSwipe == KeyboardActionListener.SwipeAction.TOUCHPAD_MODE) Settings.PREF_TOUCHPAD_EDGE_SCROLL else null,
            Settings.PREF_DELETE_SWIPE,
            Settings.PREF_SPACE_TO_CHANGE_LANG,
            Settings.PREFS_LONG_PRESS_SYMBOLS_FOR_NUMPAD,
            Settings.PREF_ABC_AFTER_SYMBOL_SPACE,
            Settings.PREF_ABC_AFTER_NUMPAD_SPACE,
            Settings.PREF_CUSTOM_CURRENCY_KEY,
            Settings.PREF_TIMESTAMP_FORMAT,
            LearningSettings.FLOATING_KEYBOARD,
            Settings.PREF_ENABLE_SPLIT_KEYBOARD,
            if (split) Settings.PREF_SPLIT_SPACER_SCALE_PREFIX else null,
            Settings.PREF_BOTTOM_ROW_SCALE_PREFIX,
            Settings.PREF_BOTTOM_PADDING_SCALE_PREFIX,
            Settings.PREF_SIDE_PADDING_SCALE_PREFIX,
        )
    )
}

@Composable
fun ThemeSection(onClickBack: () -> Unit) {
    val prefs = sectionPrefs()
    val dayNight = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
            && prefs.getBoolean(Settings.PREF_THEME_DAY_NIGHT, Defaults.PREF_THEME_DAY_NIGHT)
    SectionScreen(R.string.learning_section_theme, onClickBack,
        main = listOf(
            Settings.PREF_THEME_COLORS,
            Settings.PREF_THEME_KEY_BORDERS,
        ),
        advanced = listOf(
            if (dayNight) Settings.PREF_THEME_COLORS_NIGHT else null,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Settings.PREF_THEME_DAY_NIGHT else null,
            LearningSettings.PREF_SETTINGS_MATCH_KEYBOARD,
            Settings.PREF_THEME_STYLE,
            Settings.PREF_ICON_STYLE,
            Settings.PREF_ACCENT_SHIFTED_ICON,
            Settings.PREF_CUSTOM_ICON_NAMES,
            Settings.PREF_NAVBAR_COLOR,
            SettingsWithoutKey.BACKGROUND_IMAGE,
            SettingsWithoutKey.BACKGROUND_IMAGE_LANDSCAPE,
            if (prefs.getBoolean(Settings.PREF_THEME_KEY_BORDERS, Defaults.PREF_THEME_KEY_BORDERS)) Settings.PREF_KEY_GAP_SCALE_PREFIX else null,
            Settings.PREF_SPACE_BAR_TEXT,
            SettingsWithoutKey.CUSTOM_FONT,
            Settings.PREF_FONT_SCALE,
            if (prefs.getBoolean(Settings.PREF_SHOW_HINTS, Defaults.PREF_SHOW_HINTS)) Settings.PREF_HINT_FONT_SCALE else null,
        )
    )
}

@Composable
fun CorrectionsSection(onClickBack: () -> Unit) {
    val prefs = sectionPrefs()
    val autocorrect = prefs.getBoolean(Settings.PREF_AUTO_CORRECTION, Defaults.PREF_AUTO_CORRECTION)
    val suggestionsVisible = Settings.readToolbarMode(prefs).let { it == ToolbarMode.SUGGESTION_STRIP || it == ToolbarMode.EXPANDABLE }
    val suggestions = suggestionsVisible && prefs.getBoolean(Settings.PREF_SHOW_SUGGESTIONS, Defaults.PREF_SHOW_SUGGESTIONS)
    val gesture = prefs.getBoolean(Settings.PREF_GESTURE_INPUT, Defaults.PREF_GESTURE_INPUT)
    SectionScreen(R.string.learning_section_corrections, onClickBack,
        main = listOf(
            if (suggestionsVisible) Settings.PREF_SHOW_SUGGESTIONS else null,
            Settings.PREF_AUTO_CORRECTION,
            Settings.PREF_AUTO_CAP,
        ),
        advanced = listOf(
            Settings.PREF_KEY_USE_DOUBLE_SPACE_PERIOD,
            Settings.PREF_BLOCK_POTENTIALLY_OFFENSIVE,
            SettingsWithoutKey.EDIT_PERSONAL_DICTIONARY,
            if (autocorrect) Settings.PREF_MORE_AUTO_CORRECTION else null,
            if (autocorrect) Settings.PREF_AUTOCORRECT_SHORTCUTS else null,
            if (autocorrect) Settings.PREF_AUTOCORRECT_CAPITALIZED_SUGGESTION else null,
            if (autocorrect) Settings.PREF_AUTO_CORRECT_CONFIDENCE else null,
            if (autocorrect) Settings.PREF_BACKSPACE_REVERTS_AUTOCORRECT else null,
            if (suggestions) Settings.PREF_ALWAYS_SHOW_SUGGESTIONS else null,
            if (suggestions && prefs.getBoolean(Settings.PREF_ALWAYS_SHOW_SUGGESTIONS, Defaults.PREF_ALWAYS_SHOW_SUGGESTIONS))
                Settings.PREF_ALWAYS_SHOW_SUGGESTIONS_EXCEPT_WEB_TEXT else null,
            if (suggestions) Settings.PREF_CENTER_SUGGESTION_TEXT_TO_ENTER else null,
            Settings.PREF_KEY_USE_PERSONALIZED_DICTS,
            Settings.PREF_BIGRAM_PREDICTIONS,
            Settings.PREF_SUGGEST_PUNCTUATION,
            if (prefs.getBoolean(Settings.PREF_SUGGEST_PUNCTUATION, Defaults.PREF_SUGGEST_PUNCTUATION)) Settings.PREF_PUNCTUATION_SUGGESTIONS else null,
            Settings.PREF_USE_CONTACTS,
            Settings.PREF_USE_APPS,
            if (prefs.getBoolean(Settings.PREF_KEY_USE_PERSONALIZED_DICTS, Defaults.PREF_KEY_USE_PERSONALIZED_DICTS))
                Settings.PREF_ADD_TO_PERSONAL_DICTIONARY else null,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Settings.PREF_SPELLCHECK_SUGGEST else null,
            Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION,
            Settings.PREF_AUTOSPACE_AFTER_SUGGESTION,
            if (gesture) Settings.PREF_AUTOSPACE_BEFORE_GESTURE_TYPING else null,
            if (gesture) Settings.PREF_AUTOSPACE_AFTER_GESTURE_TYPING else null,
            Settings.PREF_SHIFT_REMOVES_AUTOSPACE,
            Settings.PREF_URL_DETECTION,
        )
    )
}

@Composable
fun GlideSection(onClickBack: () -> Unit) {
    val prefs = sectionPrefs()
    val gesture = prefs.getBoolean(Settings.PREF_GESTURE_INPUT, Defaults.PREF_GESTURE_INPUT)
    val floatingPreview = prefs.getBoolean(Settings.PREF_GESTURE_FLOATING_PREVIEW_TEXT, Defaults.PREF_GESTURE_FLOATING_PREVIEW_TEXT)
    val loadLib = if (BuildConfig.BUILD_TYPE != "nouserlib") SettingsWithoutKey.LOAD_GESTURE_LIB else null
    SectionScreen(R.string.learning_section_glide, onClickBack,
        main = listOf(Settings.PREF_GESTURE_INPUT),
        advanced = listOf(
            if (gesture) Settings.PREF_GESTURE_PREVIEW_TRAIL else null,
            if (gesture) Settings.PREF_GESTURE_FLOATING_PREVIEW_TEXT else null,
            if (gesture && floatingPreview) Settings.PREF_GESTURE_FLOATING_PREVIEW_DYNAMIC else null,
            if (gesture) Settings.PREF_GESTURE_SPACE_AWARE else null,
            if (gesture) Settings.PREF_GESTURE_FAST_TYPING_COOLDOWN else null,
            if (gesture && (prefs.getBoolean(Settings.PREF_GESTURE_PREVIEW_TRAIL, Defaults.PREF_GESTURE_PREVIEW_TRAIL) || floatingPreview))
                Settings.PREF_GESTURE_TRAIL_FADEOUT_DURATION else null,
            loadLib,
        )
    )
}

@Composable
fun EmojiSection(onClickBack: () -> Unit) {
    val prefs = sectionPrefs()
    SectionScreen(R.string.learning_section_emoji, onClickBack,
        main = listOf(
            Settings.PREF_SHOW_EMOJI_KEY,
            Settings.PREF_SUGGEST_EMOJIS,
        ),
        advanced = listOf(
            Settings.PREF_INLINE_EMOJI_SEARCH,
            Settings.PREF_SHOW_EMOJI_DESCRIPTIONS,
            Settings.PREF_ABC_AFTER_EMOJI,
            if (prefs.getInt(Settings.PREF_EMOJI_MAX_SDK, 0) >= 24) Settings.PREF_EMOJI_SKIN_TONE else null,
            SettingsWithoutKey.CUSTOM_EMOJI_FONT,
            Settings.PREF_EMOJI_FONT_SCALE,
            if (prefs.getFloat(Settings.PREF_EMOJI_FONT_SCALE, Defaults.PREF_EMOJI_FONT_SCALE) != 1f) Settings.PREF_EMOJI_KEY_FIT else null,
            Settings.PREF_EMOJI_MAX_SDK,
            Settings.PREF_ENABLE_EMOJI_ALT_PHYSICAL_KEY,
        )
    )
}

@Composable
fun ToolbarSection(onClickBack: () -> Unit) {
    val prefs = sectionPrefs()
    val mode = Settings.readToolbarMode(prefs)
    SectionScreen(R.string.settings_screen_toolbar, onClickBack,
        main = listOf(
            Settings.PREF_TOOLBAR_MODE,
            if (mode == ToolbarMode.EXPANDABLE || mode == ToolbarMode.TOOLBAR_KEYS) Settings.PREF_TOOLBAR_KEYS else null,
        ),
        advanced = listOf(
            if (mode == ToolbarMode.HIDDEN) Settings.PREF_TOOLBAR_HIDING_GLOBAL else null,
            if (mode != ToolbarMode.HIDDEN) Settings.PREF_TOOLBAR_SWIPE_DOWN_TO_HIDE else null,
            if (mode == ToolbarMode.EXPANDABLE || mode == ToolbarMode.SUGGESTION_STRIP) Settings.PREF_PINNED_TOOLBAR_KEYS else null,
            if (mode == ToolbarMode.EXPANDABLE) Settings.PREF_QUICK_PIN_TOOLBAR_KEYS else null,
            if (mode == ToolbarMode.EXPANDABLE) Settings.PREF_AUTO_SHOW_TOOLBAR else null,
            if (mode == ToolbarMode.EXPANDABLE) Settings.PREF_AUTO_HIDE_TOOLBAR else null,
            Settings.PREF_TOOLBAR_CUSTOM_KEY_CODES,
            if (mode != ToolbarMode.HIDDEN) Settings.PREF_SHOW_ONLY_TOOLBAR_WITH_HARDWARE_KEYBOARD else null,
            if (mode != ToolbarMode.HIDDEN) Settings.PREF_VARIABLE_TOOLBAR_DIRECTION else null,
        )
    )
}

@Composable
fun ClipboardSection(onClickBack: () -> Unit) {
    val prefs = sectionPrefs()
    val history = prefs.getBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, Defaults.PREF_ENABLE_CLIPBOARD_HISTORY)
    SectionScreen(R.string.learning_section_clipboard, onClickBack,
        main = listOf(
            Settings.PREF_ENABLE_CLIPBOARD_HISTORY,
            Settings.PREF_SUGGEST_CLIPBOARD_CONTENT,
        ),
        advanced = listOf(
            if (history) Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME else null,
            if (history) Settings.PREF_CLIPBOARD_HISTORY_PINNED_FIRST else null,
            if (history) Settings.PREF_CLIPBOARD_USE_FILES else null,
            if (history && prefs.getBoolean(Settings.PREF_CLIPBOARD_USE_FILES, Defaults.PREF_CLIPBOARD_USE_FILES))
                Settings.PREF_CLIPBOARD_FILES_SIZE_LIMIT else null,
            Settings.PREF_ABC_AFTER_CLIP,
            Settings.PREF_CLIPBOARD_TOOLBAR_KEYS,
        )
    )
}

/** What is left over: privacy, hardware keyboards, backup. */
@Composable
fun AdvancedSection(onClickBack: () -> Unit) {
    val prefs = sectionPrefs()
    SectionScreen(R.string.settings_screen_advanced, onClickBack,
        main = listOf(
            Settings.PREF_ALWAYS_INCOGNITO_MODE,
            SettingsWithoutKey.BACKUP_RESTORE,
        ),
        advanced = listOf(
            LearningSettings.SECONDARY_LAYOUTS,
            Settings.PREF_ENABLE_HARDWARE_KEYBOARD,
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) Settings.PREF_SHOW_SETUP_WIZARD_ICON else null,
            if (BuildConfig.DEBUG || prefs.getBoolean(helium314.keyboard.latin.settings.DebugSettings.PREF_SHOW_DEBUG_SETTINGS, Defaults.PREF_SHOW_DEBUG_SETTINGS))
                SettingsWithoutKey.DEBUG_SETTINGS else null,
        ),
    )
}

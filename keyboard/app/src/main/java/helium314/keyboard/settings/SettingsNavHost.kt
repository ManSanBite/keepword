// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.settings.SettingsSubtype.Companion.toSettingsSubtype
import helium314.keyboard.latin.settings.getTransitionAnimationScale
import helium314.keyboard.settings.screens.AboutScreen
import helium314.keyboard.settings.screens.ColorsScreen
import helium314.keyboard.settings.screens.DebugScreen
import helium314.keyboard.settings.screens.DictionaryScreen
import helium314.keyboard.settings.screens.LanguageScreen
import helium314.keyboard.settings.screens.SectionsHomeScreen // learning-keyboard
import helium314.keyboard.settings.screens.PreferencesSection // learning-keyboard
import helium314.keyboard.settings.screens.ThemeSection // learning-keyboard
import helium314.keyboard.settings.screens.CorrectionsSection // learning-keyboard
import helium314.keyboard.settings.screens.GlideSection // learning-keyboard
import helium314.keyboard.settings.screens.EmojiSection // learning-keyboard
import helium314.keyboard.settings.screens.ToolbarSection // learning-keyboard
import helium314.keyboard.settings.screens.ClipboardSection // learning-keyboard
import helium314.keyboard.settings.screens.AdvancedSection // learning-keyboard
import helium314.keyboard.settings.screens.KeyboardColoursScreen
import helium314.keyboard.settings.screens.MainSettingsScreen
import helium314.keyboard.settings.screens.SavedWordsScreen
import helium314.keyboard.settings.screens.BrowseWordsScreen
import helium314.keyboard.settings.screens.ProgressScreen
import helium314.keyboard.settings.screens.PersonalDictionariesScreen
import helium314.keyboard.settings.screens.PersonalDictionaryScreen
import helium314.keyboard.settings.screens.SecondaryLayoutScreen
import helium314.keyboard.settings.screens.SubtypeScreen
import helium314.keyboard.settings.screens.gesturedata.GestureDataScreen
import helium314.keyboard.settings.screens.gesturedata.ReviewScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

@Composable
fun SettingsNavHost(
    onClickBack: () -> Unit,
    startDestination: String? = null,
) {
    val navController = rememberNavController()
    val dir = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    val target = SettingsDestination.navTarget.collectAsState()

    // duration does not change when system setting changes, but that's rare enough to not care
    val duration = (250 * getTransitionAnimationScale(LocalContext.current)).toInt()
    val animation = tween<IntOffset>(durationMillis = duration)

    fun goBack() {
        if (!navController.popBackStack()) onClickBack()
    }

    NavHost(
        navController = navController,
        startDestination = startDestination ?: SettingsDestination.Settings,
        enterTransition = { slideInHorizontally(initialOffsetX = { +it * dir }, animationSpec = animation) },
        exitTransition = { slideOutHorizontally(targetOffsetX = { -it * dir }, animationSpec = animation) },
        popEnterTransition = { slideInHorizontally(initialOffsetX = { -it * dir }, animationSpec = animation) },
        popExitTransition = { slideOutHorizontally(targetOffsetX = { +it * dir }, animationSpec = animation) }
    ) {
        // learning-keyboard: sections like Gboard's settings, each with its own advanced part (SectionScreens.kt).
        // HeliBoard's own screens for these topics are replaced by the sections; its full list stays under MoreSettings.
        composable(SettingsDestination.Settings) {
            SectionsHomeScreen(onClickBack = ::goBack, navigate = { navController.navigate(it) })
        }
        composable(SettingsDestination.SavedWords) {
            SavedWordsScreen(onClickBack = ::goBack, onBrowse = { navController.navigate(SettingsDestination.BrowseWords) }) // learning-keyboard
        }
        composable(SettingsDestination.BrowseWords) {
            BrowseWordsScreen(onClickBack = ::goBack) // learning-keyboard
        }
        composable(SettingsDestination.Progress) {
            ProgressScreen(onClickBack = ::goBack) // learning-keyboard
        }
        composable(SettingsDestination.KeyboardColours) {
            KeyboardColoursScreen(onClickBack = ::goBack) // learning-keyboard
        }
        composable(SettingsDestination.Emoji) {
            EmojiSection(onClickBack = ::goBack)
        }
        composable(SettingsDestination.Clipboard) {
            ClipboardSection(onClickBack = ::goBack)
        }
        composable(SettingsDestination.MoreSettings) {
            MainSettingsScreen(
                onClickAbout = { navController.navigate(SettingsDestination.About) },
                onClickTextCorrection = { navController.navigate(SettingsDestination.TextCorrection) },
                onClickPreferences = { navController.navigate(SettingsDestination.Preferences) },
                onClickToolbar = { navController.navigate(SettingsDestination.Toolbar) },
                onClickGestureTyping = { navController.navigate(SettingsDestination.GestureTyping) },
                onClickDataGathering = { navController.navigate(SettingsDestination.DataGathering) },
                onClickAdvanced = { navController.navigate(SettingsDestination.Advanced) },
                onClickAppearance = { navController.navigate(SettingsDestination.Appearance) },
                onClickLanguage = { navController.navigate(SettingsDestination.Languages) },
                onClickLayouts = { navController.navigate(SettingsDestination.Layouts) },
                onClickDictionaries = { navController.navigate(SettingsDestination.Dictionaries) },
                onClickBack = ::goBack,
            )
        }
        composable(SettingsDestination.About) {
            AboutScreen(onClickBack = ::goBack)
        }
        composable(SettingsDestination.TextCorrection) {
            CorrectionsSection(onClickBack = ::goBack) // learning-keyboard
        }
        composable(SettingsDestination.Preferences) {
            PreferencesSection(onClickBack = ::goBack) // learning-keyboard
        }
        composable(SettingsDestination.Toolbar) {
            ToolbarSection(onClickBack = ::goBack) // learning-keyboard
        }
        composable(SettingsDestination.GestureTyping) {
            GlideSection(onClickBack = ::goBack) // learning-keyboard
        }
        composable(SettingsDestination.DataGathering) {
            GestureDataScreen(onClickBack = ::goBack)
        }
        composable(SettingsDestination.DataReview) {
            ReviewScreen(onClickBack = ::goBack)
        }
        composable(SettingsDestination.Advanced) {
            AdvancedSection(onClickBack = ::goBack) // learning-keyboard
        }
        composable(SettingsDestination.Debug) {
            DebugScreen(onClickBack = ::goBack)
        }
        composable(SettingsDestination.Appearance) {
            ThemeSection(onClickBack = ::goBack) // learning-keyboard
        }
        composable(SettingsDestination.PersonalDictionary + "{locale}") {
            val locale = it.arguments?.getString("locale")?.takeIf { loc -> loc.isNotBlank() }?.constructLocale()
            PersonalDictionaryScreen(
                onClickBack = ::goBack,
                locale = locale
            )
        }
        composable(SettingsDestination.PersonalDictionaries) {
            PersonalDictionariesScreen(onClickBack = ::goBack)
        }
        composable(SettingsDestination.Languages) {
            LanguageScreen(onClickBack = ::goBack)
        }
        composable(SettingsDestination.Dictionaries) {
            DictionaryScreen(onClickBack = ::goBack)
        }
        composable(SettingsDestination.Layouts) {
            SecondaryLayoutScreen(onClickBack = ::goBack)
        }
        composable(SettingsDestination.Colors + "{theme}") {
            ColorsScreen(isNight = false, theme = it.arguments?.getString("theme"), onClickBack = ::goBack)
        }
        composable(SettingsDestination.ColorsNight + "{theme}") {
            ColorsScreen(isNight = true, theme = it.arguments?.getString("theme"), onClickBack = ::goBack)
        }
        composable(SettingsDestination.Subtype + "{subtype}") {
            SubtypeScreen(initialSubtype = it.arguments?.getString("subtype")!!.toSettingsSubtype(), onClickBack = ::goBack)
        }
    }
    if (target.value != SettingsDestination.Settings/* && target.value != navController.currentBackStackEntry?.destination?.route*/)
        navController.navigate(route = target.value)
}

object SettingsDestination {
    const val Settings = "settings"
    const val MoreSettings = "more_settings" // learning-keyboard
    const val SavedWords = "learning_saved_words" // learning-keyboard
    const val KeyboardColours = "learning_colours" // learning-keyboard
    const val BrowseWords = "learning_browse" // learning-keyboard
    const val Progress = "learning_progress" // learning-keyboard
    const val Emoji = "learning_emoji" // learning-keyboard
    const val Clipboard = "learning_clipboard" // learning-keyboard
    const val About = "about"
    const val TextCorrection = "text_correction"
    const val Preferences = "preferences"
    const val Toolbar = "toolbar"
    const val GestureTyping = "gesture_typing"
    const val DataGathering = "data_gathering" // remove when data gathering phase is done (end of 2026 latest)
    const val DataReview = "data_review" // remove when data gathering phase is done (end of 2026 latest)
    const val Advanced = "advanced"
    const val Debug = "debug"
    const val Appearance = "appearance"
    const val Colors = "colors/"
    const val ColorsNight = "colors_night/"
    const val PersonalDictionaries = "personal_dictionaries"
    const val PersonalDictionary = "personal_dictionary/"
    const val Languages = "languages"
    const val Subtype = "subtype/"
    const val Layouts = "layouts"
    const val Dictionaries = "dictionaries"
    val navTarget = MutableStateFlow(Settings)

    private val navScope = CoroutineScope(Dispatchers.Default)
    fun navigateTo(target: String) {
        if (navTarget.value == target) {
            // triggers recompose twice, but that's ok as it's a rare event
            navTarget.value = Settings
            navScope.launch { delay(10); navTarget.value = target }
        } else
            navTarget.value = target
        navScope.launch { delay(50); navTarget.value = Settings }
    }
}

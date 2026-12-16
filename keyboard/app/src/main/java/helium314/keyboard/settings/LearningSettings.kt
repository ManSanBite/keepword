// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: settings of our own, registered in the SettingsContainer like HeliBoard's
// (so they show up in search and in the section screens).
package helium314.keyboard.settings

import android.content.Context
import androidx.compose.ui.platform.LocalContext
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.preferences.SwitchPreference

object LearningSettings {
    const val LANGUAGE_SWITCH = "learning_language_switch"
    const val SYSTEM_LANGUAGES = "learning_system_languages_setting"
    const val FLOATING_KEYBOARD = "learning_floating_keyboard"
    /** Stored: the settings screens use the keyboard's colours. */
    const val PREF_SETTINGS_MATCH_KEYBOARD = "learning_settings_match_keyboard"
    const val SECONDARY_LAYOUTS = "learning_secondary_layouts"
}

fun createLearningSettings(context: Context) = listOf(
    Setting(context, LearningSettings.LANGUAGE_SWITCH, R.string.learning_language_switch) {
        LanguageSwitchPreference()
    },
    Setting(context, LearningSettings.SYSTEM_LANGUAGES, R.string.learning_system_languages, R.string.learning_system_languages_summary) {
        SystemLanguagesPreference()
    },
    Setting(context, LearningSettings.FLOATING_KEYBOARD, R.string.learning_floating_keyboard, R.string.learning_floating_keyboard_summary) {
        // HeliBoard keeps this per screen width (see isFloatingKeyboardEnabled)
        val width = LocalContext.current.resources.displayMetrics.widthPixels
        SwitchPreference(
            name = it.title,
            key = Settings.PREF_FLOATING_ENABLED_PREFIX + width,
            default = false,
            description = it.description,
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, LearningSettings.PREF_SETTINGS_MATCH_KEYBOARD, R.string.learning_settings_match_keyboard,
        R.string.learning_settings_match_keyboard_summary) {
        SwitchPreference(it, false)
    },
    Setting(context, LearningSettings.SECONDARY_LAYOUTS, R.string.settings_screen_secondary_layouts) {
        Preference(name = it.title, onClick = { SettingsDestination.navigateTo(SettingsDestination.Layouts) })
    },
)

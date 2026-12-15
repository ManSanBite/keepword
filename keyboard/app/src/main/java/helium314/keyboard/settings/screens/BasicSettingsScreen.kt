// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: the first settings page, with only the settings people usually change.
// Everything else is under "More settings" (HeliBoard's MainSettingsScreen).
package helium314.keyboard.settings.screens

import android.os.Build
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
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.JniUtils
import helium314.keyboard.latin.utils.NextScreenIcon
import helium314.keyboard.latin.utils.SubtypeLocaleUtils.displayName
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.LanguageSwitchPreference
import helium314.keyboard.settings.SystemLanguagesPreference
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsWithoutKey
import helium314.keyboard.settings.preferences.Preference

private val basicSettings = listOf(
    Settings.PREF_THEME_COLORS,
    Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX,
    Settings.PREF_SHOW_NUMBER_ROW,
    Settings.PREF_SHOW_EMOJI_KEY,
    LANGUAGE_SWITCH,
    Settings.PREF_VIBRATE_ON,
    Settings.PREF_SOUND_ON,
    Settings.PREF_AUTO_CORRECTION,
    Settings.PREF_ENABLE_CLIPBOARD_HISTORY,
)

/** Not a stored setting: [LanguageSwitchPreference] sets the globe key and space bar settings. */
private const val LANGUAGE_SWITCH = "learning_language_switch"

@Composable
fun BasicSettingsScreen(
    onClickLanguage: () -> Unit,
    onClickMore: () -> Unit,
    onClickBack: () -> Unit,
) {
    // read the change counter so this screen recomposes when a setting changes
    @Suppress("UNUSED_VARIABLE")
    val prefsVersion = (LocalContext.current.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()?.value
    val prefs = LocalContext.current.prefs()
    val dayNightMode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
            && prefs.getBoolean(Settings.PREF_THEME_DAY_NIGHT, Defaults.PREF_THEME_DAY_NIGHT)
    val swipeSetting = when {
        JniUtils.sHaveGestureLib -> Settings.PREF_GESTURE_INPUT
        BuildConfig.BUILD_TYPE != "nouserlib" -> SettingsWithoutKey.LOAD_GESTURE_LIB
        else -> null
    }
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.learning_basic_settings_title),
        settings = emptyList(),
    ) {
        Scaffold(contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) { innerPadding ->
            Column(Modifier.verticalScroll(rememberScrollState()).then(Modifier.padding(innerPadding))) {
                Preference(
                    name = stringResource(R.string.language_and_layouts_title),
                    description = SubtypeSettings.getEnabledSubtypes(true).joinToString(", ") { it.displayName() },
                    onClick = onClickLanguage,
                    icon = R.drawable.ic_settings_languages
                ) { NextScreenIcon() }
                (basicSettings + swipeSetting).forEach { key ->
                    if (key == LANGUAGE_SWITCH) {
                        LanguageSwitchPreference()
                        SystemLanguagesPreference()
                    }
                    else if (key != null) SettingsActivity.settingsContainer[key]?.Preference()
                    // with auto day/night on, the night colours are used whenever the phone is dark,
                    // so changing only "Colors" seemed to do nothing at night
                    if (key == Settings.PREF_THEME_COLORS && dayNightMode)
                        SettingsActivity.settingsContainer[Settings.PREF_THEME_COLORS_NIGHT]?.Preference()
                }
                Preference(
                    name = stringResource(R.string.learning_more_settings),
                    description = stringResource(R.string.learning_more_settings_summary),
                    onClick = onClickMore,
                    icon = R.drawable.ic_settings_advanced
                ) { NextScreenIcon() }
            }
        }
    }
}

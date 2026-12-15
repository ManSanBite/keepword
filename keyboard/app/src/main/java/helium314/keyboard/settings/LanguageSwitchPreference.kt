// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: one "Language switch" choice for the Basic page. It sets HeliBoard's own
// settings (globe key, space bar swipe), so "More settings" keeps showing the same values.
package helium314.keyboard.settings

import android.content.SharedPreferences
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import helium314.keyboard.keyboard.KeyboardActionListener.SwipeAction
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.R
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.learning.SystemSubtypes
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.dialogs.ListPickerDialog
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.preferences.SwitchPreference

enum class LanguageSwitch(val title: Int) {
    GLOBE_KEY(R.string.learning_language_switch_globe),
    SPACE_SWIPE(R.string.learning_language_switch_space_swipe),
    LONG_PRESS_SPACE(R.string.learning_language_switch_long_press);

    fun apply(prefs: SharedPreferences) = prefs.edit {
        putBoolean(Settings.PREF_SHOW_LANGUAGE_SWITCH_KEY, this@LanguageSwitch == GLOBE_KEY)
        // Long-pressing space always opens the language list; keep it on for every choice.
        putBoolean(Settings.PREF_SPACE_TO_CHANGE_LANG, true)
        val swipe = Settings.readHorizontalSpaceSwipe(prefs)
        if (this@LanguageSwitch == SPACE_SWIPE) putString(Settings.PREF_SPACE_HORIZONTAL_SWIPE, SwipeAction.SWITCH_LANGUAGE.name)
        else if (swipe == SwipeAction.SWITCH_LANGUAGE) putString(Settings.PREF_SPACE_HORIZONTAL_SWIPE, Defaults.PREF_SPACE_HORIZONTAL_SWIPE)
    }

    companion object {
        fun current(prefs: SharedPreferences) = when {
            prefs.getBoolean(Settings.PREF_SHOW_LANGUAGE_SWITCH_KEY, Defaults.PREF_SHOW_LANGUAGE_SWITCH_KEY) -> GLOBE_KEY
            Settings.readHorizontalSpaceSwipe(prefs) == SwipeAction.SWITCH_LANGUAGE -> SPACE_SWIPE
            else -> LONG_PRESS_SPACE
        }
    }
}

@Composable
fun LanguageSwitchPreference() {
    val prefs = LocalContext.current.prefs()
    var showDialog by rememberSaveable { mutableStateOf(false) }
    val selected = LanguageSwitch.current(prefs)
    val title = stringResource(R.string.learning_language_switch)
    Preference(
        name = title,
        description = stringResource(selected.title),
        onClick = { showDialog = true },
    )
    if (showDialog) {
        ListPickerDialog(
            onDismissRequest = { showDialog = false },
            items = LanguageSwitch.entries,
            onItemSelected = {
                if (it == selected) return@ListPickerDialog
                it.apply(prefs)
                KeyboardSwitcher.getInstance().reloadKeyboard()
            },
            selectedItem = selected,
            title = { Text(title) },
            getItemName = { stringResource(it.title) },
            description = stringResource(R.string.learning_language_switch_summary),
        )
    }
}

/** Android 14+ only: lets Android's own keyboard button switch between the enabled languages. */
@Composable
fun SystemLanguagesPreference() {
    if (!SystemSubtypes.supported) return
    SwitchPreference(
        name = stringResource(R.string.learning_system_languages),
        key = SystemSubtypes.PREF,
        default = SystemSubtypes.DEFAULT,
        description = stringResource(R.string.learning_system_languages_summary),
        onCheckedChange = {
            if (RichInputMethodManager.isInitialized()) RichInputMethodManager.getInstance().refreshSubtypeCaches()
        },
    )
}

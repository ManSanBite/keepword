// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: our setup steps (Arabic keyboard next to English).
package helium314.keyboard.settings

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.locale
import helium314.keyboard.latin.utils.prefs

object LearningSetup {
    private const val ARABIC = "ar"

    fun isArabicKeyboardEnabled(): Boolean =
        SubtypeSettings.getEnabledSubtypes(true).any { it.locale().language == ARABIC }

    /** Adds the Arabic layout and keeps the keyboards the user already has. */
    fun addArabicKeyboard(context: Context) {
        val prefs = context.prefs()
        // adding a language must not switch to it: remember the keyboard that is open now
        val current = SubtypeSettings.getSelectedSubtype(prefs)
        // With nothing saved yet, the enabled list falls back to the system languages.
        // Save those first, or adding Arabic would replace them.
        if (SubtypeSettings.getEnabledSubtypes(false).isEmpty())
            SubtypeSettings.getEnabledSubtypes(true).forEach { SubtypeSettings.addEnabledSubtype(prefs, it) }
        val arabic = SubtypeSettings.getResourceSubtypesForLocale(ARABIC.constructLocale()).firstOrNull() ?: return
        SubtypeSettings.setSelectedSubtype(prefs, current)
        SubtypeSettings.addEnabledSubtype(prefs, arabic)
        // Learners switch between the two languages often, so show the globe key.
        prefs.edit { putBoolean(Settings.PREF_SHOW_LANGUAGE_SWITCH_KEY, true) }
    }
}

/** Extra cards on the last setup step: add Arabic. Swipe typing works without doing anything. */
@Composable
fun LearningSetupExtraSteps() {
    val ctx = LocalContext.current
    var arabicAdded by rememberSaveable { mutableStateOf(false) }
    if (arabicAdded)
        SetupRow(stringResource(R.string.learning_setup_arabic_added), R.drawable.ic_setup_check, null)
    else if (!LearningSetup.isArabicKeyboardEnabled())
        SetupRow(stringResource(R.string.learning_setup_add_arabic), R.drawable.ic_settings_languages) {
            LearningSetup.addArabicKeyboard(ctx)
            arabicAdded = true
        }
    else // the phone's own languages include Arabic; say how to get to the other keyboard
        SetupRow(stringResource(R.string.learning_setup_switch_languages), R.drawable.ic_settings_languages, null)
    SetupRow(stringResource(R.string.learning_setup_swipe_typing_on), R.drawable.ic_settings_gesture, null)
}

@Composable
private fun SetupRow(text: String, @DrawableRes icon: Int, onClick: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth()
            .padding(top = 10.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(painterResource(icon), null, Modifier.padding(end = 12.dp).size(24.dp), tint = MaterialTheme.colorScheme.primary)
        Text(text, Modifier.weight(1f))
    }
}

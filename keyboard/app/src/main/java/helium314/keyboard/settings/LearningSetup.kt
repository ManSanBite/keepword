// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: our setup steps (Arabic keyboard next to English, swipe typing).
package helium314.keyboard.settings

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.locale
import helium314.keyboard.latin.utils.JniUtils
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.preferences.LoadGestureLibDialogs

object LearningSetup {
    private const val ARABIC = "ar"

    fun isArabicKeyboardEnabled(): Boolean =
        SubtypeSettings.getEnabledSubtypes(true).any { it.locale().language == ARABIC }

    /** Adds the Arabic layout and keeps the keyboards the user already has. */
    fun addArabicKeyboard(context: Context) {
        val prefs = context.prefs()
        // With nothing saved yet, the enabled list falls back to the system languages.
        // Save those first, or adding Arabic would replace them.
        if (SubtypeSettings.getEnabledSubtypes(false).isEmpty())
            SubtypeSettings.getEnabledSubtypes(true).forEach { SubtypeSettings.addEnabledSubtype(prefs, it) }
        val arabic = SubtypeSettings.getResourceSubtypesForLocale(ARABIC.constructLocale()).firstOrNull() ?: return
        SubtypeSettings.addEnabledSubtype(prefs, arabic)
        // Learners switch between the two languages often, so show the globe key.
        prefs.edit { putBoolean(Settings.PREF_SHOW_LANGUAGE_SWITCH_KEY, true) }
    }
}

/** Extra rows on the last setup step: add Arabic, and turn on swipe typing. Styled like the wizard's rows. */
@Composable
fun LearningSetupExtraSteps(background: Color, tint: Color) {
    val ctx = LocalContext.current
    var arabicAdded by rememberSaveable { mutableStateOf(false) }
    var showGestureDialog by rememberSaveable { mutableStateOf(false) }
    @Composable
    fun ActionRow(text: String, @DrawableRes icon: Int, onClick: (() -> Unit)?) {
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
                .background(color = background)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(icon), null, Modifier.padding(end = 6.dp).size(32.dp), tint = tint)
            Text(text, Modifier.weight(1f))
        }
    }
    if (arabicAdded)
        ActionRow(stringResource(R.string.learning_setup_arabic_added), R.drawable.ic_setup_check, null)
    else if (!LearningSetup.isArabicKeyboardEnabled())
        ActionRow(stringResource(R.string.learning_setup_add_arabic), R.drawable.ic_settings_languages) {
            LearningSetup.addArabicKeyboard(ctx)
            arabicAdded = true
        }
    if (BuildConfig.BUILD_TYPE != "nouserlib") {
        if (JniUtils.sHaveGestureLib)
            ActionRow(stringResource(R.string.learning_setup_swipe_typing_on), R.drawable.ic_setup_check, null)
        else
            ActionRow(stringResource(R.string.learning_setup_swipe_typing), R.drawable.ic_settings_gesture) { showGestureDialog = true }
        LoadGestureLibDialogs(showGestureDialog) { showGestureDialog = false }
    }
}

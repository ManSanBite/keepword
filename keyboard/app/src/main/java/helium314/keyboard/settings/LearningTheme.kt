// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: optional theme for the settings screens that takes the keyboard's own colours
// ("Settings use the keyboard colours", in Theme). Off: HeliBoard's normal theme.
package helium314.keyboard.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs

@Composable
fun LearningTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    @Suppress("UNUSED_VARIABLE") // recompose when a setting (e.g. the colours) changes
    val prefsVersion = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()?.value
    if (!ctx.prefs().getBoolean(LearningSettings.PREF_SETTINGS_MATCH_KEYBOARD, false)) {
        Theme(content = content)
        return
    }
    val colors = runCatching { KeyboardTheme.getColorsForCurrentTheme(ctx) }.getOrNull()
    if (colors == null) {
        Theme(content = content)
        return
    }
    fun c(type: ColorType) = Color(colors.get(type))
    val background = c(ColorType.MAIN_BACKGROUND)
    val dark = background.luminance() < 0.5f
    val onBackground = c(ColorType.KEY_TEXT)
    val keys = c(ColorType.KEY_BACKGROUND)
    val accent = c(ColorType.ACTION_KEY_BACKGROUND)
    val onAccent = c(ColorType.ACTION_KEY_ICON)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = accent, onPrimary = onAccent,
        secondary = accent, onSecondary = onAccent,
        primaryContainer = keys, onPrimaryContainer = onBackground,
        secondaryContainer = keys, onSecondaryContainer = onBackground,
        background = background, onBackground = onBackground,
        surface = background, onSurface = onBackground,
        surfaceVariant = keys, onSurfaceVariant = onBackground.copy(alpha = 0.75f),
        surfaceContainer = keys, surfaceContainerHigh = keys, surfaceContainerHighest = keys,
        surfaceContainerLow = background, surfaceContainerLowest = background,
    )
    // keep HeliBoard's typography, only swap the colours
    Theme {
        MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, content = content)
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import helium314.keyboard.keyboard.KeepwordColors
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight

// learning-keyboard: the app always uses its own night-and-gold colours, whatever the phone's theme.
private val keepwordScheme = Color(KeepwordColors.NIGHT).let { night ->
    val gold = Color(KeepwordColors.GOLD)
    val onGold = Color(KeepwordColors.ON_GOLD)
    val text = Color(KeepwordColors.TEXT)
    darkColorScheme(
        primary = gold, onPrimary = onGold, primaryContainer = gold, onPrimaryContainer = onGold,
        secondary = gold, onSecondary = onGold, secondaryContainer = Color(KeepwordColors.KEY), onSecondaryContainer = text,
        tertiary = gold, onTertiary = onGold,
        background = night, onBackground = text,
        surface = night, onSurface = text,
        surfaceVariant = Color(KeepwordColors.KEY), onSurfaceVariant = Color(KeepwordColors.TEXT_DIM),
        surfaceContainerLowest = night, surfaceContainerLow = night, surfaceContainer = night,
        surfaceContainerHigh = Color(KeepwordColors.CARD), surfaceContainerHighest = Color(KeepwordColors.KEY),
        outline = Color(KeepwordColors.HINT), outlineVariant = Color(KeepwordColors.LINE),
    )
}

@Composable
fun Theme(@Suppress("UNUSED_PARAMETER") dark: Boolean = true, content: @Composable () -> Unit) {
    val material3 = Typography()
    val colorScheme = keepwordScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography(
            titleLarge = material3.titleLarge.copy(fontWeight = FontWeight.Bold),
            titleMedium = material3.titleMedium.copy(fontWeight = FontWeight.Bold),
            titleSmall = material3.titleSmall.copy(fontWeight = FontWeight.Bold)
        ),
        //shapes = Shapes(),
        content = content
    )
}

const val previewDark = true

// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: this whole file is ours. The three colours people change, each on its own:
// the keyboard's background, the keys and the letters. Saved as HeliBoard's own user theme.
package helium314.keyboard.settings.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import helium314.keyboard.keyboard.ColorSetting
import helium314.keyboard.keyboard.KeepwordColors
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.dialogs.ColorPickerDialog
import helium314.keyboard.settings.preferences.PreferenceCategory
import helium314.keyboard.settings.preferences.SettingsCard

/** The name of the user theme this screen writes. */
private const val MY_COLOURS = "My colours"

private enum class Part(val title: Int, val setting: String, val choices: List<Int>) {
    BACKGROUND(R.string.learning_colour_background, KeyboardTheme.COLOR_BACKGROUND,
        listOf(KeepwordColors.NIGHT, 0xFF000000.toInt(), 0xFF1F2937.toInt(), 0xFF12372A.toInt(), 0xFF3B1F2B.toInt(), 0xFFF4EFE6.toInt(), 0xFFE8EAED.toInt())),
    KEYS(R.string.learning_colour_keys, KeyboardTheme.COLOR_KEYS,
        listOf(KeepwordColors.KEY, 0xFF222222.toInt(), 0xFF3B4252.toInt(), 0xFF1E6B52.toInt(), 0xFF2F4AA8.toInt(), 0xFF7A3E9D.toInt(), 0xFFFFFFFF.toInt())),
    LETTERS(R.string.learning_colour_letters, KeyboardTheme.COLOR_TEXT,
        listOf(KeepwordColors.TEXT, KeepwordColors.GOLD, 0xFF8FE3C8.toInt(), 0xFFFF9FBB.toInt(), 0xFF9CC3FF.toInt(), 0xFF10131F.toInt(), 0xFF000000.toInt())),
}

@Composable
fun KeyboardColoursScreen(onClickBack: () -> Unit) {
    val ctx = LocalContext.current
    fun current(): Map<Part, Int> {
        val colours = KeyboardTheme.getColorsForCurrentTheme(ctx)
        return mapOf(
            Part.BACKGROUND to (colours.get(ColorType.MAIN_BACKGROUND) or 0xFF000000.toInt()),
            Part.KEYS to (colours.get(ColorType.KEY_BACKGROUND) or 0xFF000000.toInt()),
            Part.LETTERS to (colours.get(ColorType.KEY_TEXT) or 0xFF000000.toInt()),
        )
    }
    var colours by remember { mutableStateOf(current()) }
    var picking by remember { mutableStateOf<Part?>(null) }

    fun use(theme: String) {
        ctx.prefs().edit {
            putString(Settings.PREF_THEME_COLORS, theme)
            putString(Settings.PREF_THEME_COLORS_NIGHT, theme)
        }
        KeyboardSwitcher.getInstance().setThemeNeedsReload()
    }

    fun set(part: Part, colour: Int) {
        colours = colours + (part to colour)
        // the three chosen colours plus the gold accent; HeliBoard works out the rest from them
        KeyboardTheme.writeUserColors(ctx.prefs(), MY_COLOURS,
            colours.map { (p, c) -> ColorSetting(p.setting, false, c) } + ColorSetting(KeyboardTheme.COLOR_ACCENT, false, KeepwordColors.GOLD))
        use(MY_COLOURS)
    }

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.learning_colours_title),
        settings = emptyList(),
    ) {
        Scaffold(contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) { innerPadding ->
            Column(Modifier.verticalScroll(rememberScrollState()).padding(innerPadding).padding(horizontal = 14.dp, vertical = 8.dp)) {
                Preview(colours.getValue(Part.BACKGROUND), colours.getValue(Part.KEYS), colours.getValue(Part.LETTERS))
                if (ColorUtils.calculateContrast(colours.getValue(Part.LETTERS), colours.getValue(Part.KEYS)) < 3.0)
                    Text(stringResource(R.string.learning_colour_hard_to_read), Modifier.padding(8.dp), color = MaterialTheme.colorScheme.error)
                Part.entries.forEach { part ->
                    PreferenceCategory(stringResource(part.title))
                    SettingsCard {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            val title = stringResource(part.title)
                            part.choices.forEachIndexed { i, colour ->
                                val chosen = colour == colours.getValue(part)
                                Box(Modifier.size(36.dp).clip(CircleShape).background(Color(colour))
                                    .border(if (chosen) 3.dp else 1.dp,
                                        if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                                    .semantics { contentDescription = "$title ${i + 1}" }
                                    .clickable { set(part, colour) })
                            }
                            TextButton(onClick = { picking = part }) { Text(stringResource(R.string.learning_colour_custom)) }
                        }
                    }
                }
                TextButton(onClick = { use(KeyboardTheme.THEME_KEEPWORD); colours = current() },
                    modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(stringResource(R.string.learning_colour_reset))
                }
            }
        }
    }
    picking?.let { part ->
        ColorPickerDialog(
            onDismissRequest = { picking = null },
            initialColor = colours.getValue(part),
            title = stringResource(part.title),
            showDefault = false,
            onDefault = {},
            onConfirmed = { set(part, it or 0xFF000000.toInt()) },
        )
    }
}

/** A small keyboard in the chosen colours. */
@Composable
private fun Preview(background: Int, keys: Int, letters: Int) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(background)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { letter -> PreviewKey(keys, letters, letter.toString(), 27) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PreviewKey(keys, letters, "?123", 48)
            PreviewKey(keys, letters, " ", 150)
            PreviewKey(KeepwordColors.GOLD, KeepwordColors.ON_GOLD, "↵", 48)
        }
    }
}

@Composable
private fun PreviewKey(key: Int, letter: Int, label: String, width: Int) {
    Box(Modifier.size(width = width.dp, height = 38.dp).clip(RoundedCornerShape(7.dp)).background(Color(key)),
        contentAlignment = Alignment.Center) {
        Text(label, color = Color(letter), fontSize = if (label.length > 1) 13.sp else 17.sp, fontWeight = FontWeight.Medium)
    }
}

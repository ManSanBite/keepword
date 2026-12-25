// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: this whole file is ours. The saved words: see them, add more, remove some.
package helium314.keyboard.settings.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.core.text.BidiFormatter
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.learning.BrainHost
import helium314.keyboard.latin.learning.LearningPrefs
import helium314.keyboard.latin.learning.Speaker
import helium314.keyboard.latin.learning.Replacement
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.preferences.PreferenceCategory
import helium314.keyboard.settings.preferences.SettingsCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.learningkeyboard.learning.QuickSaveRules
import org.learningkeyboard.words.SavedWordStore
import org.learningkeyboard.words.UsageStats

private const val SUGGESTIONS = 6

@Composable
fun SavedWordsScreen(onClickBack: () -> Unit, onBrowse: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { SavedWordStore.get(ctx) }
    var words by remember { mutableStateOf(store.snapshot().sorted()) }
    var learned by remember { mutableStateOf(store.learned()) }
    var typed by rememberSaveable { mutableStateOf("") }
    fun refresh() {
        words = store.snapshot().sorted()
        learned = store.learned()
    }
    // the store reads its file in the background: show the words once it has
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { store.awaitLoaded() }; refresh() }

    fun add(word: String) {
        val w = word.trim().lowercase()
        if (!QuickSaveRules.isWordShaped(w, minLength = 2) && ' ' !in w) return
        if (w.isEmpty()) return
        store.add(w, if (QuickSaveRules.isArabic(w)) "ar" else "en")
        typed = ""
        refresh()
    }

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.learning_tool_saved_words),
        settings = emptyList(),
    ) {
        Scaffold(contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) { innerPadding ->
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(innerPadding).imePadding()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = typed,
                        onValueChange = { typed = it },
                        label = { Text(stringResource(R.string.learning_add_word)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { add(typed) }),
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = { add(typed) }, enabled = typed.isNotBlank()) { Text(stringResource(R.string.learning_add)) }
                }
                // words the library knows that start like what is typed
                val prefix = typed.trim().lowercase()
                if (prefix.length >= 2) {
                    val matches = remember(prefix, words) {
                        BrainHost.library(ctx).asSequence().map { it.word }
                            .filter { it.startsWith(prefix) && it !in words }.sorted().take(SUGGESTIONS).toList()
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        matches.forEach { word ->
                            Text("+ $word", Modifier.clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .clickable { add(word) }.padding(horizontal = 14.dp, vertical = 8.dp))
                        }
                    }
                }

                TextButton(onClick = onBrowse, modifier = Modifier.padding(top = 4.dp)) {
                    Text(stringResource(R.string.learning_browse_title))
                }

                PreferenceCategory(stringResource(R.string.learning_saved_words_count, words.size))
                SettingsCard {
                    if (words.isEmpty())
                        Text(stringResource(R.string.learning_saved_words_empty_app), Modifier.padding(16.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    words.forEach { word -> WordRow(word, word in learned) { store.remove(word); refresh() } }
                }

                SettingsCard {
                    var explain by remember { mutableStateOf(ctx.prefs().getBoolean(Replacement.PREF_SHOW_EXPLANATIONS, true)) }
                    fun toggle() {
                        explain = !explain
                        ctx.prefs().edit { putBoolean(Replacement.PREF_SHOW_EXPLANATIONS, explain) }
                    }
                    Row(Modifier.fillMaxWidth().clickable { toggle() }.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.learning_explain_title), style = MaterialTheme.typography.bodyLarge)
                            Text(stringResource(R.string.learning_explain_text), style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = explain, onCheckedChange = { toggle() })
                    }
                    var arabic by remember { mutableStateOf(LearningPrefs.explainArabic(ctx)) }
                    Choice(stringResource(R.string.learning_explain_language), listOf("English" to false, "العربية" to true), arabic) {
                        arabic = it
                        LearningPrefs.setExplainArabic(ctx, it)
                    }
                }
                SettingsCard {
                    var level by remember { mutableStateOf(LearningPrefs.level(ctx)) }
                    Choice(stringResource(R.string.learning_level_title), listOf(
                        stringResource(R.string.learning_level_normal) to LearningPrefs.LEVEL_NORMAL,
                        stringResource(R.string.learning_level_less) to LearningPrefs.LEVEL_LESS,
                        stringResource(R.string.learning_level_off) to LearningPrefs.LEVEL_OFF), level) {
                        level = it
                        LearningPrefs.setLevel(ctx, it)
                    }
                    var forgotten by remember { mutableStateOf(false) }
                    Text(stringResource(if (forgotten) R.string.learning_forget_closed_done else R.string.learning_forget_closed),
                        Modifier.fillMaxWidth().clickable { UsageStats.get(ctx).forgetClosed(); forgotten = true }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

/** A title with a few choices under it, the chosen one filled. */
@Composable
private fun <T> Choice(title: String, options: List<Pair<String, T>>, chosen: T, choose: (T) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (label, value) ->
                val on = value == chosen
                Text(label, Modifier.clip(RoundedCornerShape(16.dp))
                    .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                    .selectable(selected = on, onClick = { choose(value) }).padding(horizontal = 16.dp, vertical = 8.dp),
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/** An English sentence inside the Arabic app stays one piece, punctuation and all. */
internal fun english(sentence: String): String = BidiFormatter.getInstance().unicodeWrap(sentence)

@Composable
private fun WordRow(word: String, learned: Boolean, onRemove: () -> Unit) {
    val ctx = LocalContext.current
    val card = remember(word) { if (QuickSaveRules.isArabic(word)) null else BrainHost.cardFor(ctx, word) }
    val note = when {
        QuickSaveRules.isArabic(word) -> null
        card == null -> stringResource(R.string.learning_word_not_in_library)
        card.tone == "formal" -> stringResource(R.string.learning_word_formal, english(card.meaning))
        else -> english(card.meaning)
    }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(word, style = MaterialTheme.typography.titleMedium)
                if (learned) Text("  ✓ ${stringResource(R.string.learning_learned)}", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary)
            }
            val arabic = card?.arabic.orEmpty()
            if (arabic.isNotEmpty())
                Text(arabic, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.primary)
            if (!note.isNullOrBlank())
                Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!QuickSaveRules.isArabic(word)) IconButton(onClick = { Speaker.say(ctx, word) }) {
            Icon(painterResource(R.drawable.learning_ic_speak), stringResource(R.string.learning_say, word))
        }
        IconButton(onClick = onRemove) {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.learning_saved_words_delete, word))
        }
    }
}

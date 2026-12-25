// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: this whole file is ours. How the learner is doing, from counts kept on the phone.
// Sharing sends only these numbers, and only when the learner chooses to.
package helium314.keyboard.settings.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.preferences.PreferenceCategory
import helium314.keyboard.settings.preferences.SettingsCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.learningkeyboard.words.SavedWordStore
import org.learningkeyboard.words.UsageStats

@Composable
fun ProgressScreen(onClickBack: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { SavedWordStore.get(ctx) }
    val stats = remember { UsageStats.get(ctx) }
    var saved by remember { mutableStateOf(store.snapshot().size) }
    var learned by remember { mutableStateOf(store.learned().size) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { store.awaitLoaded() }
        saved = store.snapshot().size
        learned = store.learned().size
    }
    val week = remember { stats.totals(7) }
    val month = remember { stats.totals(30) }
    val speed = remember { stats.typicalCheckMillis() }

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.learning_progress_title),
        settings = emptyList(),
    ) {
        Scaffold(contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) { innerPadding ->
            Column(Modifier.verticalScroll(rememberScrollState()).padding(innerPadding).padding(horizontal = 14.dp, vertical = 6.dp)) {
                SettingsCard {
                    Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Big(saved.toString(), stringResource(R.string.learning_progress_saved))
                        Big(learned.toString(), stringResource(R.string.learning_progress_learned))
                        Big(week.used.toString(), stringResource(R.string.learning_progress_used_week))
                    }
                }
                PreferenceCategory(stringResource(R.string.learning_progress_week))
                Counts(week)
                PreferenceCategory(stringResource(R.string.learning_progress_month))
                Counts(month)
                SettingsCard {
                    Line(stringResource(R.string.learning_progress_speed),
                        speed?.let { stringResource(R.string.learning_progress_millis, it) } ?: stringResource(R.string.learning_progress_none))
                }
                Text(stringResource(R.string.learning_progress_note), Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val text = stringResource(R.string.learning_progress_share_text, saved, learned, week.offered, week.used,
                    week.closed, month.offered, month.used, month.closed, speed?.toString() ?: "–")
                Button(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                    ctx.startActivity(Intent.createChooser(send, null))
                }, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                    Text(stringResource(R.string.learning_progress_share))
                }
            }
        }
    }
}

@Composable
private fun Big(number: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(number, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Counts(totals: UsageStats.Totals) {
    SettingsCard {
        Line(stringResource(R.string.learning_progress_offered), totals.offered.toString())
        Line(stringResource(R.string.learning_progress_used), totals.usedShare?.let { "${totals.used} ($it%)" } ?: totals.used.toString())
        Line(stringResource(R.string.learning_progress_closed), totals.closed.toString())
        Line(stringResource(R.string.learning_progress_explained), totals.explained.toString())
    }
}

@Composable
private fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

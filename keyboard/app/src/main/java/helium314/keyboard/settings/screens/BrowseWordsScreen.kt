// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: this whole file is ours. Find words to learn: themed sets and search over the built-in library.
package helium314.keyboard.settings.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.learning.BrainHost
import helium314.keyboard.latin.learning.Speaker
import helium314.keyboard.settings.SearchSettingsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.learningkeyboard.learning.brain.Card
import org.learningkeyboard.words.SavedWordStore

/** A themed set of words, each shown in the form a learner would save ("exhausted", not "exhaust"). */
private class Pack(val title: Int, words: String) {
    val words = words.split(',').map { it.trim() }
}

private val packs = listOf(
    Pack(R.string.learning_pack_feelings, "exhausted,delighted,anxious,frustrated,relieved,grateful,thrilled,overwhelmed," +
        "embarrassed,nervous,annoyed,disappointed,worried,stressed,content,miserable,lonely,proud,curious,devastated"),
    Pack(R.string.learning_pack_stronger, "starving,freezing,boiling,soaked,filthy,spotless,tiny,enormous,hilarious,gorgeous," +
        "stunning,delicious,terrified,furious,fascinating,crucial,amazing,brilliant,awful,ravenous"),
    Pack(R.string.learning_pack_work, "deadline,schedule,postpone,reschedule,attend,submit,collaborate,achieve,priority,feedback," +
        "colleague,implement,estimate,summarise,clarify,graduate,memorise,recommendation,progress,effort"),
    Pack(R.string.learning_pack_formal, "purchase,request,inform,assist,commence,obtain,enquire,appreciate,receive,sufficient," +
        "consequently,therefore,furthermore,subsequently,ensure,attempt,conclude,promptly,proceed,verify"),
    Pack(R.string.learning_pack_everyday, "figure out,look forward to,cope with,get along,run out of,come up with,look after," +
        "sign up,apply for,call off,bring up,get over,rely on,reckon,crave,procrastinate,adore,apologise,celebrate,quit"),
    Pack(R.string.learning_pack_people, "generous,stubborn,patient,honest,polite,rude,talkative,humble,arrogant,considerate," +
        "diligent,sincere,courageous,timid,cheerful,optimistic,reliable,competent,hospitable,resourceful"),
    Pack(R.string.learning_pack_places, "spacious,cramped,cozy,crowded,deserted,peaceful,noisy,hectic,ancient,fragile," +
        "sturdy,affordable,pricey,convenient,chilly,humid,breathtaking,immaculate,shabby,nearby"),
)

/** Arabic without vowel marks and with one form of alef, so a search finds "منهك" in "مُنهَك". */
private fun plainArabic(s: String) = s.replace(Regex("[\\u064B-\\u065F\\u0670]"), "").replace(Regex("[أإآ]"), "ا")

@Composable
fun BrowseWordsScreen(onClickBack: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { SavedWordStore.get(ctx) }
    var saved by remember { mutableStateOf(store.snapshot()) }
    var pack by rememberSaveable { mutableStateOf(0) }
    var search by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { store.awaitLoaded() }; saved = store.snapshot() }

    val library = remember { BrainHost.library(ctx) }
    val byForm = remember(library) {
        HashMap<String, Card>().apply {
            library.forEach { put(it.word.lowercase(), it) }
            library.forEach { card -> card.forms.values.forEach { getOrPut(it.lowercase()) { card } } }
        }
    }
    val query = search.trim().lowercase()
    val shown: List<Pair<String, Card>> = remember(pack, query) {
        if (query.isEmpty()) packs[pack].words.mapNotNull { w -> byForm[w]?.let { w to it } }
        else library.filter { it.word.startsWith(query) || plainArabic(it.arabic).contains(plainArabic(query)) || it.meaning.contains(query) }
            .sortedBy { !it.word.startsWith(query) }.take(40).map { it.word to it }
    }

    fun isSaved(word: String, card: Card) = word in saved || card.word in saved || card.forms.values.any { it.lowercase() in saved }
    fun toggle(word: String, card: Card) {
        if (isSaved(word, card)) (card.forms.values.map { it.lowercase() } + word + card.word).forEach { store.remove(it) }
        else store.add(word, "en")
        saved = store.snapshot()
    }

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.learning_browse_title),
        settings = emptyList(),
    ) {
        Scaffold(contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) { innerPadding ->
            Column(Modifier.padding(innerPadding).imePadding()) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text(stringResource(R.string.learning_browse_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                )
                if (query.isEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    packs.forEachIndexed { i, p ->
                        Text(stringResource(p.title), Modifier.clip(RoundedCornerShape(16.dp))
                            .background(if (i == pack) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                            .clickable { pack = i }.padding(horizontal = 14.dp, vertical = 8.dp),
                            color = if (i == pack) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                    }
                }
                LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
                    if (query.isEmpty() && shown.any { !isSaved(it.first, it.second) }) item {
                        TextButton(onClick = { shown.filterNot { isSaved(it.first, it.second) }.forEach { store.add(it.first, "en") }; saved = store.snapshot() },
                            modifier = Modifier.padding(horizontal = 8.dp)) {
                            Text(stringResource(R.string.learning_browse_save_all, shown.count { !isSaved(it.first, it.second) }))
                        }
                    }
                    items(shown, key = { it.first }) { (word, card) ->
                        val have = isSaved(word, card)
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(word, style = MaterialTheme.typography.titleMedium)
                                    Text("  ${card.arabic}", style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                        color = MaterialTheme.colorScheme.primary, maxLines = 1)
                                }
                                Text(english(card.meaning), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { Speaker.say(ctx, word) }) {
                                Icon(painterResource(R.drawable.learning_ic_speak), stringResource(R.string.learning_say, word))
                            }
                            Text(if (have) "✓" else "+", Modifier.clip(RoundedCornerShape(16.dp))
                                .background(if (have) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.primary)
                                .clickable(onClickLabel = stringResource(if (have) R.string.learning_saved_words_delete else R.string.learning_quick_save_description, word)) { toggle(word, card) }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                                color = if (have) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimary,
                                style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
    }
}

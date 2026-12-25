// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: this whole file is ours. "Save to Keepword" for text selected or shared in other apps.
package helium314.keyboard.latin.learning

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.core.text.BidiFormatter
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.Theme
import org.learningkeyboard.learning.QuickSaveRules
import org.learningkeyboard.words.SavedWordStore
import kotlin.concurrent.thread

class SaveWordActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = (intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT) ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT))
            ?.toString().orEmpty().take(2000).trim()
        val choices = choices(text)
        if (choices.isEmpty()) {
            Toast.makeText(this, R.string.learning_save_select_word, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        val store = SavedWordStore.get(this)
        thread { // wait for the saved words to be read, off the UI thread
            store.awaitLoaded()
            runOnUiThread { if (!isFinishing) show(store, choices) }
        }
    }

    /** The selected word or short phrase; for a longer text, the words in it that the library knows. */
    private fun choices(text: String): List<String> {
        val cleaned = text.lowercase().trim { !it.isLetter() }
        val words = cleaned.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size == 1 && QuickSaveRules.isWordShaped(cleaned, minLength = 2)) return listOf(cleaned)
        if (words.size in 2..3 && BrainHost.cardFor(this, cleaned) != null) return listOf(cleaned) // "look forward to"
        return words.map { word -> word.trim { !it.isLetter() } }.distinct()
            .filter { BrainHost.cardFor(this, it) != null }.take(8)
    }

    private fun show(store: SavedWordStore, choices: List<String>) = setContent {
        Theme(true) {
            var word by remember { mutableStateOf(choices.first()) }
            val card = remember(word) { if (QuickSaveRules.isArabic(word)) null else BrainHost.cardFor(this, word) }
            val saved = store.contains(word)
            AlertDialog(
                onDismissRequest = ::finish,
                title = { Text(word) },
                text = {
                    Column(verticalArrangement = Arrangement.Top) {
                        if (choices.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            choices.forEach { FilterChip(selected = it == word, onClick = { word = it }, label = { Text(it) }) }
                        }
                        val arabic = card?.arabic.orEmpty()
                        if (arabic.isNotEmpty()) Text(arabic, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.primary)
                        Text(card?.meaning?.let { BidiFormatter.getInstance().unicodeWrap(it) } ?: stringResource(if (QuickSaveRules.isArabic(word)) R.string.learning_save_arabic_note
                            else R.string.learning_word_not_in_library))
                    }
                },
                confirmButton = {
                    TextButton(enabled = !saved, onClick = {
                        store.add(word, if (QuickSaveRules.isArabic(word)) "ar" else "en")
                        Toast.makeText(this, getString(R.string.learning_saved_to_keepword, word), Toast.LENGTH_SHORT).show()
                        finish()
                    }) { Text(stringResource(if (saved) R.string.learning_already_saved else R.string.learning_add)) }
                },
                dismissButton = { TextButton(onClick = ::finish) { Text(stringResource(android.R.string.cancel)) } },
            )
        }
    }
}

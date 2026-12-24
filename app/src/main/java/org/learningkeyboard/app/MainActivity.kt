package org.learningkeyboard.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.learningkeyboard.learning.TextNormalizer

/**
 * Placeholder home screen for the companion app.
 * Phase 1 replaces this with: save a word, My words, settings and onboarding.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // for tools/emulator-brain.sh: a password box, to check that nothing is suggested there
        val password = intent.getBooleanExtra("password", false)
        setContent {
            MaterialTheme {
                Scaffold { padding ->
                    HomeScreen(Modifier.padding(padding), password)
                }
            }
        }
    }
}

@Composable
fun HomeScreen(modifier: Modifier = Modifier, password: Boolean = false) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Keepword", style = MaterialTheme.typography.headlineMedium)
        Text("Learn a word, then use it in your real messages.")
        Text(
            "Engine check: " + TextNormalizer.normalize("So TIRED today"),
            style = MaterialTheme.typography.bodySmall,
        )
        // a place to try the keyboard (also used by tools/emulator-learning.sh)
        var text by rememberSaveable { mutableStateOf("") }
        val focus = remember { FocusRequester() }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(if (password) "Password box" else "Try the keyboard here") },
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = if (password) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions.Default,
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
        )
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
    MaterialTheme { HomeScreen() }
}

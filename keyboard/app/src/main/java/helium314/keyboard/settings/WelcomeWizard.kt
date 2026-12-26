// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: redrawn. The first screen explains the app in three steps, then the usual
// three setup steps (turn on, choose, done), in the app's night-and-gold look.
package helium314.keyboard.settings

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.UncachedInputMethodManagerUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun WelcomeWizard(
    close: () -> Unit,
    finish: () -> Unit
) {
    val ctx = LocalContext.current
    val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    fun determineStep(): Int = when {
        !UncachedInputMethodManagerUtils.isThisImeEnabled(ctx, imm) -> 0
        !UncachedInputMethodManagerUtils.isThisImeCurrent(ctx, imm) -> 2
        else -> 3
    }
    var step by rememberSaveable { mutableIntStateOf(determineStep()) }
    val scope = rememberCoroutineScope { Dispatchers.IO }
    LaunchedEffect(step) {
        if (step == 2)
            scope.launch {
                while (step == 2 && !UncachedInputMethodManagerUtils.isThisImeCurrent(ctx, imm)) {
                    delay(50)
                }
                step = 3
            }
    }
    val appName = stringResource(ctx.applicationInfo.labelRes)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        step = determineStep()
    }
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 480.dp).fillMaxSize().padding(horizontal = 24.dp)) {
                if (step == 0)
                    Welcome(appName) { step = 1 }
                else
                    Steps(step, appName,
                        enable = {
                            val intent = Intent()
                            intent.action = Settings.ACTION_INPUT_METHOD_SETTINGS
                            intent.addCategory(Intent.CATEGORY_DEFAULT)
                            launcher.launch(intent)
                        },
                        choose = imm::showInputMethodPicker,
                        openSettings = close,
                        finish = finish,
                    )
            }
        }
    }
}

/** What the app does, in three steps, and an example of the suggestion bar. */
@Composable
private fun ColumnScope.Welcome(appName: String, start: () -> Unit) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(32.dp))
        Image(painterResource(R.drawable.learning_logo), null, Modifier.size(72.dp))
        Text(stringResource(R.string.learning_welcome_title, appName), Modifier.padding(top = 16.dp, bottom = 28.dp),
            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Feature(R.drawable.learning_ic_plus, R.string.learning_feature_save, R.string.learning_feature_save_text)
        Feature(R.drawable.learning_ic_spark, R.string.learning_feature_back, R.string.learning_feature_back_text)
        Feature(R.drawable.learning_ic_book, R.string.learning_feature_why, R.string.learning_feature_why_text)
        ExampleBar()
    }
    Row(Modifier.align(Alignment.CenterHorizontally).padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.learning_ic_lock), null, Modifier.padding(end = 8.dp).size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.learning_privacy), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    PrimaryButton(stringResource(R.string.setup_start_action), start)
    Spacer(Modifier.height(20.dp))
}

@Composable
private fun Feature(@DrawableRes icon: Int, title: Int, text: Int) {
    Row(Modifier.fillMaxWidth().padding(bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.padding(start = 14.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "→ exhausted" among the normal suggestions, as it looks while typing. */
@Composable
private fun ExampleBar() {
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("→ exhausted", Modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 14.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Medium)
        Text("today")
        Text("tonight")
    }
}

/** Steps 1 to 3: turn the keyboard on, choose it, done. */
@Composable
private fun ColumnScope.Steps(
    step: Int, appName: String, enable: () -> Unit, choose: () -> Unit, openSettings: () -> Unit, finish: () -> Unit
) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Row(Modifier.padding(top = 24.dp, bottom = 32.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.learning_logo), null, Modifier.size(40.dp))
            Text(appName, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleLarge)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (n in 1..3)
                Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(
                    if (n <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
        }
        Text(stringResource(R.string.learning_setup_step_of, step, 3), Modifier.padding(top = 10.dp),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            stringResource(when (step) { 1 -> R.string.learning_setup_on_title; 2 -> R.string.learning_setup_choose_title
                else -> R.string.learning_setup_done_title }, appName),
            Modifier.padding(top = 18.dp, bottom = 10.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            stringResource(when (step) { 1 -> R.string.learning_setup_on_text; 2 -> R.string.learning_setup_choose_text
                else -> R.string.learning_setup_done_text }, appName),
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (step == 3) {
            Spacer(Modifier.height(14.dp))
            LearningSetupExtraSteps()
            // somewhere to see the first suggestion right away: "tired" brings "exhausted"
            var tried by rememberSaveable { mutableStateOf("") }
            OutlinedTextField(
                value = tried,
                onValueChange = { tried = it },
                label = { Text(stringResource(R.string.learning_try_label)) },
                placeholder = { Text("I am so tired today") },
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
            )
        }
    }
    when (step) {
        1 -> PrimaryButton(stringResource(R.string.setup_step1_action), enable)
        2 -> PrimaryButton(stringResource(R.string.learning_setup_choose_action), choose)
        else -> PrimaryButton(stringResource(R.string.setup_finish_action), finish)
    }
    if (step == 1)
        Spacer(Modifier.height(48.dp))
    else
        TextButton(openSettings, Modifier.align(Alignment.CenterHorizontally)) {
            Text(stringResource(R.string.learning_setup_open_settings))
        }
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun PrimaryButton(label: String, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(16.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}

@Preview
@Composable
private fun WelcomePreview() {
    Theme {
        WelcomeWizard({}) { }
    }
}

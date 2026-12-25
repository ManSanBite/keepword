// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: this whole file is ours. The learner's choices about suggestions and explanations.
package helium314.keyboard.latin.learning

import android.content.Context
import androidx.core.content.edit
import helium314.keyboard.latin.utils.prefs
import java.util.Locale

object LearningPrefs {
    /** "normal", "less" or "off". */
    const val LEVEL = "learning_suggest_level"
    const val LEVEL_NORMAL = "normal"
    const val LEVEL_LESS = "less"
    const val LEVEL_OFF = "off"

    private const val PAUSED_UNTIL = "learning_paused_until"
    private const val EXPLAIN_ARABIC = "learning_explain_arabic"

    /** How much surer the model must be when the learner asked for fewer suggestions. */
    const val LESS_EXTRA_SURE = 0.15

    private const val PAUSE_MILLIS = 60 * 60 * 1000L

    fun level(context: Context): String = context.prefs().getString(LEVEL, LEVEL_NORMAL) ?: LEVEL_NORMAL

    fun setLevel(context: Context, level: String) = context.prefs().edit { putString(LEVEL, level) }

    /** Paused from the tools panel: for one hour. */
    fun paused(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        val until = context.prefs().getLong(PAUSED_UNTIL, 0L)
        // a clock set back must not keep the pause for days
        return until > now && until - now <= PAUSE_MILLIS
    }

    fun setPaused(context: Context, pause: Boolean) =
        context.prefs().edit { putLong(PAUSED_UNTIL, if (pause) System.currentTimeMillis() + PAUSE_MILLIS else 0L) }

    /** No suggestions right now: switched off, or paused. */
    fun quiet(context: Context): Boolean = level(context) == LEVEL_OFF || paused(context)

    /** Explanations start in Arabic. Until the learner chooses, the phone's language decides. */
    fun explainArabic(context: Context): Boolean =
        context.prefs().getBoolean(EXPLAIN_ARABIC, Locale.getDefault().language == "ar")

    fun setExplainArabic(context: Context, arabic: Boolean) = context.prefs().edit { putBoolean(EXPLAIN_ARABIC, arabic) }
}

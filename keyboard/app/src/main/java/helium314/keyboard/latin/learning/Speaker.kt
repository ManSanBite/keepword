// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: this whole file is ours. Says a saved word aloud with the phone's own speech engine.
package helium314.keyboard.latin.learning

import android.content.Context
import android.speech.tts.TextToSpeech
import android.widget.Toast
import helium314.keyboard.latin.R
import java.util.Locale

object Speaker {
    private var engine: TextToSpeech? = null
    private var ready = false
    private var waiting: String? = null

    /** Says [word] in English. The phone's speech engine gets this one word, nothing else. UI thread. */
    fun say(context: Context, word: String) {
        if (ready) {
            engine?.speak(word, TextToSpeech.QUEUE_FLUSH, null, word)
            return
        }
        waiting = word
        if (engine != null) return
        val app = context.applicationContext
        engine = TextToSpeech(app) { status ->
            val tts = engine
            if (status == TextToSpeech.SUCCESS && tts != null && tts.setLanguage(Locale.US) >= TextToSpeech.LANG_AVAILABLE) {
                ready = true
                waiting?.let { tts.speak(it, TextToSpeech.QUEUE_FLUSH, null, it) }
            } else {
                Toast.makeText(app, R.string.learning_no_voice, Toast.LENGTH_SHORT).show()
                tts?.shutdown()
                engine = null // try again next time
            }
            waiting = null
        }
    }
}

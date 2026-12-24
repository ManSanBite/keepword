// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: this whole file is ours. Swipe typing without Google's closed-source library:
// the learning module's SwipeDecoder finds the word, the dictionary keeps real words only.
package helium314.keyboard.latin.learning

import android.content.Context
import android.os.Build
import android.os.UserManager
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.latin.DictionaryFacilitator
import helium314.keyboard.latin.NgramContext
import helium314.keyboard.latin.common.InputPointers
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.suggestions.SuggestedWordInfo
import helium314.keyboard.latin.suggestions.SuggestionResults
import helium314.keyboard.latin.utils.Log
import org.learningkeyboard.learning.swipe.Point
import org.learningkeyboard.learning.swipe.SwipeDecoder
import org.learningkeyboard.learning.swipe.SwipeMatch
import org.learningkeyboard.words.SavedWordStore
import java.util.Locale
import kotlin.math.exp

object SwipeTyping {
    private const val TAG = "SwipeTyping"
    private const val SAVED_WORD_FREQUENCY = -7f // saved words count as fairly common (natural log)

    @Volatile private var words: List<Pair<String, Float>>? = null
    private var decoder: SwipeDecoder? = null
    private var decoderSavedWords: Set<String>? = null
    private var appContext: Context? = null

    /** Our swipe typing knows English words only. */
    @JvmStatic
    fun supports(locale: Locale) = locale.language == "en"

    /** Gets ready in the background, so the first swipe does not wait. */
    @JvmStatic
    fun prepare(context: Context) {
        appContext = context.applicationContext
        // before the first unlock after a restart the saved words cannot be read: read only the word list then
        val locked = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && context.getSystemService(UserManager::class.java)?.isUserUnlocked == false
        Thread {
            if (locked) load()
            else {
                SavedWordStore.get(context.applicationContext).awaitLoaded()
                decoder()
            }
        }.start()
    }

    @Synchronized
    private fun load(): List<Pair<String, Float>> {
        words?.let { return it }
        val context = appContext ?: return emptyList()
        val loaded = context.assets.open("brain/freq.tsv").bufferedReader().useLines { lines ->
            lines.mapNotNull { line ->
                val tab = line.indexOf('\t')
                if (tab < 1) null else line.substring(0, tab) to (line.substring(tab + 1).toFloatOrNull() ?: return@mapNotNull null)
            }.toList()
        }
        words = loaded
        return loaded
    }

    @Synchronized
    private fun decoder(): SwipeDecoder? {
        val context = appContext ?: return null
        val saved = SavedWordStore.get(context).snapshot()
        if (decoder == null || saved != decoderSavedWords) {
            val own = saved.map { it to SAVED_WORD_FREQUENCY }
            decoder = SwipeDecoder(own.asSequence().plus(load()).asIterable()) // the first entry of a word counts
            decoderSavedWords = saved
        }
        return decoder
    }

    /** The suggestions for a swipe across [keyboard]'s keys along [pointers]. */
    fun results(keyboard: Keyboard, pointers: InputPointers, facilitator: DictionaryFacilitator, ngramContext: NgramContext): SuggestionResults {
        val results = SuggestionResults(MAX_RESULTS, ngramContext, false)
        val started = System.currentTimeMillis()
        val letterKeys = keyboard.sortedKeys.filter { it.code > 0 && Character.isLetter(it.code) }
        if (letterKeys.isEmpty()) return results
        val keys = letterKeys.associate { Character.toLowerCase(it.code.toChar()) to Point(it.x + it.width / 2f, it.y + it.height / 2f) }
        val keyWidth = letterKeys.map { it.width }.sorted()[letterKeys.size / 2].toFloat()
        val size = pointers.pointerSize
        val xs = FloatArray(size) { pointers.xCoordinates[it].toFloat() }
        val ys = FloatArray(size) { pointers.yCoordinates[it].toFloat() }
        val matches = decoder()?.decode(xs, ys, size, keys, keyWidth, MAX_RESULTS * 3).orEmpty()
        val best = real(matches, facilitator).take(MAX_RESULTS)
        // HeliBoard compares scores as ratios, so turn the log scores into ratios of the best one
        best.forEach { match ->
            val score = (BEST_SCORE * exp((match.score - best.first().score).toDouble())).toInt().coerceAtLeast(1)
            results.add(SuggestedWordInfo(match.word, "", score, SuggestedWordInfo.KIND_CORRECTION,
                Dictionary.DICTIONARY_APPLICATION_DEFINED, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE))
        }
        Log.i(TAG, "swipe read in ${System.currentTimeMillis() - started} ms: ${best.firstOrNull()?.word}")
        return results
    }

    /** Only words the dictionary has (or saved ones), written as it writes them ("I'm", "Monday"). */
    private fun real(matches: List<SwipeMatch>, facilitator: DictionaryFacilitator): List<SwipeMatch> {
        val saved = decoderSavedWords.orEmpty()
        val blockOffensive = Settings.getValues().mBlockPotentiallyOffensive
        return matches.mapNotNull { match ->
            if (match.word in saved) return@mapNotNull match
            var frequency = facilitator.getMainDictionaryFrequency(match.word)
            var word = match.word
            if (frequency < 0) {
                word = match.word.replaceFirstChar { it.uppercase() }
                frequency = facilitator.getMainDictionaryFrequency(word)
            }
            // offensive words have frequency 0 in the dictionaries
            if (frequency < 0 || (frequency == 0 && blockOffensive)) null else match.copy(word = word)
        }
    }

    private const val MAX_RESULTS = 6
    private const val BEST_SCORE = 1_000_000.0
}

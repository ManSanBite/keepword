// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: this whole file is ours. Loads the on-phone brain and runs it away from the UI thread.
package helium314.keyboard.latin.learning

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import helium314.keyboard.latin.utils.Log
import org.learningkeyboard.learning.brain.Brain
import org.learningkeyboard.learning.brain.Card
import org.learningkeyboard.learning.brain.Judge
import org.learningkeyboard.learning.brain.JudgeSettings
import org.learningkeyboard.learning.brain.OrtModel
import org.learningkeyboard.learning.brain.SpellingList
import org.learningkeyboard.learning.brain.WordPieces
import org.learningkeyboard.words.UsageStats
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

object BrainHost {
    private const val TAG = "Brain"
    private const val ASSETS = "brain"

    /** The model runtime needs Android 7; on older phones this stays a normal keyboard. */
    @JvmStatic
    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "brain") }
    private val main = Handler(Looper.getMainLooper())
    private val newest = AtomicInteger()

    private var cards: List<Card>? = null
    private var brain: Brain? = null          // only used on the worker
    private var broken = false

    /** The keyboard's own dictionary: a word it knows is not a typo. */
    @Volatile var isKnownWord: (String) -> Boolean = { false }

    /** The built-in word library (small; read on first use). */
    @Synchronized
    fun library(context: Context): List<Card> = cards ?: try {
        Card.library(text(context, "library.json")).also { cards = it }
    } catch (e: Exception) {
        Log.e(TAG, "could not read the word library", e)
        emptyList()
    }

    /** The library card for a word, in any of its forms, or null if the library does not have it. */
    fun cardFor(context: Context, word: String): Card? {
        val w = word.trim().lowercase()
        val all = library(context)
        return all.firstOrNull { it.word.lowercase() == w } ?: all.firstOrNull { card -> card.forms.values.any { it.lowercase() == w } }
    }

    /**
     * Runs [job] with the brain on the worker thread after [delayMillis], then [done] on the UI thread.
     * Only the newest request counts: an older one is dropped as soon as a newer one arrives.
     */
    fun <T> ask(context: Context, delayMillis: Long, job: (Brain, stale: () -> Boolean) -> T, done: (T) -> Unit) {
        if (!supported || broken) return
        val mine = newest.incrementAndGet()
        val stale = { mine != newest.get() }
        val app = context.applicationContext
        main.postDelayed({
            if (!stale()) worker.execute { look(app, stale, job, done) }
        }, delayMillis)
    }

    private fun <T> look(context: Context, stale: () -> Boolean, job: (Brain, () -> Boolean) -> T, done: (T) -> Unit) {
        if (stale()) return
        val loaded = load(context) ?: return
        val result = try {
            val started = System.currentTimeMillis()
            job(loaded, stale).also {
                val took = System.currentTimeMillis() - started
                Log.d(TAG, "looked in $took ms")
                if (!stale()) UsageStats.get(context).recordCheckMillis(took) // an abandoned look was cut short
            }
        } catch (e: Exception) {
            Log.w(TAG, "could not look for a saved word", e)
            return
        }
        main.post { if (!stale()) done(result) }
    }

    private fun load(context: Context): Brain? {
        brain?.let { return it }
        // before the first unlock after a restart the app's files cannot be opened yet
        if (context.getSystemService(UserManager::class.java)?.isUserUnlocked == false) return null
        return try {
            val started = System.currentTimeMillis()
            val frequencies = text(context, "freq.tsv").lineSequence().filter { '\t' in it }
                .associate { it.substringBefore('\t') to it.substringAfter('\t').toDouble() }
            val spelling = SpellingList(text(context, "spelling.txt").trim().split('\n').map { it.split(' ') })
            val judge = Judge(OrtModel(modelFile(context).path), WordPieces(text(context, "vocab.txt").split('\n')),
                frequencies, JudgeSettings.from(text(context, "judge.json")))
            Brain(library(context), judge, spelling) { it in frequencies || isKnownWord(it) }.also {
                brain = it
                Log.i(TAG, "brain ready in ${System.currentTimeMillis() - started} ms")
            }
        } catch (e: Throwable) { // includes a missing native library
            Log.e(TAG, "could not load the brain", e)
            broken = true
            null
        }
    }

    private fun text(context: Context, name: String) = context.assets.open("$ASSETS/$name").bufferedReader().use { it.readText() }

    /** The model is shipped in parts; it is joined into one file the first time (and after an update). */
    private fun modelFile(context: Context): File {
        val version = text(context, "model.version").trim()
        val file = File(context.noBackupFilesDir, "brain-$version.onnx")
        if (file.exists()) return file
        context.noBackupFilesDir.listFiles()?.filter { it.name.startsWith("brain-") }?.forEach { it.delete() }
        val part = File(context.noBackupFilesDir, "brain-$version.part")
        part.outputStream().use { out ->
            val names = context.assets.list(ASSETS).orEmpty().filter { it.startsWith("model-") && it.endsWith(".bin") }.sorted()
            for (name in names) context.assets.open("$ASSETS/$name").use { it.copyTo(out) }
        }
        check(part.renameTo(file)) { "could not store the model" }
        return file
    }
}

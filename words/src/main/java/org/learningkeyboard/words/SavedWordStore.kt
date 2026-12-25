package org.learningkeyboard.words

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * The learner's saved words, kept in a small SQLite database on the phone.
 *
 * The keyboard asks [contains] on every suggestion update, so the saved texts are also kept
 * in memory. Reads of that set never touch the disk; writes go to the database on a
 * background thread. Words are compared by [key]: lowercase and trimmed.
 *
 * Nothing here uses the network.
 */
class SavedWordStore private constructor(context: Context) {

    private val helper = Helper(context.applicationContext)
    private val io: ExecutorService = Executors.newSingleThreadExecutor()

    @Volatile private var keys: Set<String> = emptySet()
        set(value) { field = value; version++ }

    /** Goes up whenever the saved words change, so callers can rebuild what they derive from them. */
    @Volatile var version = 0
        private set

    /** The saved words (lowercase). Fast, safe on the UI thread. */
    fun snapshot(): Set<String> = keys

    @Volatile private var learnedKeys: Set<String> = emptySet()

    /** The words used often enough to count as learned. Fast, safe on the UI thread. */
    fun learned(): Set<String> = learnedKeys

    private val lock = Any()

    init {
        io.execute {
            val (loaded, learned) = loadKeys()
            synchronized(lock) {
                learnedKeys = learnedKeys + learned
                keys = keys + loaded // keep words added while loading
            }
        }
    }

    /** Waits until the store has been read and every change so far is written. Not for the UI thread. */
    fun awaitLoaded() {
        io.submit {}.get()
    }

    /** True if this word (in any letter case) is saved. Fast, safe on the UI thread. */
    fun contains(word: String): Boolean = key(word) in keys

    /**
     * Saves a word. Returns false if it was already saved.
     * The in-memory set changes at once, so the keyboard sees the word right away.
     */
    fun add(word: String, language: String, needsSpellingCheck: Boolean = false): Boolean {
        val k = key(word)
        synchronized(lock) {
            if (k.isEmpty() || k in keys) return false
            keys = keys + k
        }
        val now = System.currentTimeMillis()
        io.execute {
            val values = ContentValues().apply {
                put(COL_TEXT, k)
                put(COL_LANGUAGE, language)
                put(COL_USE_COUNT, 0)
                put(COL_STATUS, Status.NEW.name)
                put(COL_NEEDS_SPELLING_CHECK, if (needsSpellingCheck) 1 else 0)
                put(COL_CREATED_AT, now)
            }
            helper.writableDatabase.insertWithOnConflict(TABLE, null, values, SQLiteDatabase.CONFLICT_IGNORE)
        }
        return true
    }

    /** Saves [words] (word to language) if nothing is saved yet, once the store has been read. */
    fun addIfEmpty(words: List<Pair<String, String>>) {
        io.execute { if (keys.isEmpty()) words.forEach { (word, language) -> add(word, language) } }
    }

    /** Deletes a saved word. Returns false if it was not saved. */
    fun remove(word: String): Boolean {
        val k = key(word)
        synchronized(lock) {
            if (k !in keys) return false
            learnedKeys = learnedKeys - k
            keys = keys - k
        }
        io.execute { helper.writableDatabase.delete(TABLE, "$COL_TEXT = ?", arrayOf(k)) }
        return true
    }

    /** Counts one real use of a saved word. Does nothing for words that are not saved. */
    fun recordUse(word: String) {
        val k = key(word)
        if (k !in keys) return
        io.execute {
            helper.writableDatabase.execSQL(
                "UPDATE $TABLE SET $COL_USE_COUNT = $COL_USE_COUNT + 1, " +
                    "$COL_STATUS = CASE WHEN $COL_USE_COUNT + 1 >= $LEARNED_AFTER_USES " +
                    "THEN '${Status.LEARNED.name}' ELSE '${Status.IN_USE.name}' END " +
                    "WHERE $COL_TEXT = ?",
                arrayOf(k)
            )
            if (k !in learnedKeys && statusOf(k) == Status.LEARNED.name) synchronized(lock) {
                learnedKeys = learnedKeys + k
                version++
            }
        }
    }

    private fun statusOf(k: String): String? =
        helper.readableDatabase.query(TABLE, arrayOf(COL_STATUS), "$COL_TEXT = ?", arrayOf(k), null, null, null).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    /** All saved words, and those among them that are learned. */
    private fun loadKeys(): Pair<Set<String>, Set<String>> {
        val all = HashSet<String>()
        val learned = HashSet<String>()
        helper.readableDatabase.query(TABLE, arrayOf(COL_TEXT, COL_STATUS), null, null, null, null, null).use { c ->
            while (c.moveToNext()) {
                all += c.getString(0)
                if (c.getString(1) == Status.LEARNED.name) learned += c.getString(0)
            }
        }
        return all to learned
    }

    private class Helper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE $TABLE (" +
                    "$COL_ID INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "$COL_TEXT TEXT NOT NULL UNIQUE, " +
                    "$COL_LANGUAGE TEXT NOT NULL, " +
                    "$COL_USE_COUNT INTEGER NOT NULL DEFAULT 0, " +
                    "$COL_STATUS TEXT NOT NULL, " +
                    "$COL_NEEDS_SPELLING_CHECK INTEGER NOT NULL DEFAULT 0, " +
                    "$COL_CREATED_AT INTEGER NOT NULL)"
            )
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // Only version 1 exists so far.
        }
    }

    companion object {
        /** After this many real uses, a word counts as learned (plan: about 5). */
        const val LEARNED_AFTER_USES = 5

        private const val DB_NAME = "saved_words.db"
        private const val DB_VERSION = 1
        private const val TABLE = "saved_words"
        private const val COL_ID = "id"
        private const val COL_TEXT = "text"
        private const val COL_LANGUAGE = "language"
        private const val COL_USE_COUNT = "use_count"
        private const val COL_STATUS = "status"
        private const val COL_NEEDS_SPELLING_CHECK = "needs_spelling_check"
        private const val COL_CREATED_AT = "created_at"

        @Volatile private var instance: SavedWordStore? = null

        @JvmStatic
        fun get(context: Context): SavedWordStore =
            instance ?: synchronized(this) {
                instance ?: SavedWordStore(context).also { instance = it }
            }

        /** How words are compared: lowercase and trimmed. */
        @JvmStatic
        fun key(word: String): String = word.trim().lowercase(Locale.ROOT)
    }
}

package org.learningkeyboard.words

import android.content.Context
import android.content.SharedPreferences

/**
 * How the suggestions are going, counted on the phone: how often one was offered, used or closed, and how
 * long a check takes. Numbers only; no message and no word typed is ever kept here. Nothing leaves the
 * phone unless the learner shares the numbers themselves.
 *
 * It also remembers swaps the learner said no to twice ("tired" → "exhausted"), so they are not offered again.
 */
class UsageStats internal constructor(private val prefs: SharedPreferences) {

    enum class Event { OFFERED, USED, CLOSED, EXPLAINED }

    /** Counts of one stretch of time. */
    data class Totals(val offered: Int, val used: Int, val closed: Int, val explained: Int) {
        /** Of the suggestions shown, how many were used; null if none were shown. */
        val usedShare: Int? get() = if (offered == 0) null else (100 * used + offered / 2) / offered
    }

    fun count(event: Event, today: Long = today()) {
        val key = "day:$today"
        val numbers = parse(prefs.getString(key, null))
        numbers[event.ordinal]++
        val edit = prefs.edit().putString(key, numbers.joinToString(","))
        // keep two months of days
        for (old in prefs.all.keys) if (old.startsWith("day:") && (old.drop(4).toLongOrNull() ?: 0L) < today - DAYS_KEPT) edit.remove(old)
        edit.apply()
    }

    /** The counts of the last [days] days, today included. */
    fun totals(days: Int, today: Long = today()): Totals {
        val sum = IntArray(Event.entries.size)
        for (day in today - days + 1..today) parse(prefs.getString("day:$day", null)).forEachIndexed { i, n -> sum[i] += n }
        return Totals(sum[0], sum[1], sum[2], sum[3])
    }

    /** How long one look through a message took, for the speed shown on the progress page. */
    fun recordCheckMillis(millis: Long) {
        val recent = (prefs.getString(KEY_TIMES, "").orEmpty().split(',').filter { it.isNotEmpty() } + millis.toString()).takeLast(TIMES_KEPT)
        prefs.edit().putString(KEY_TIMES, recent.joinToString(",")).apply()
    }

    /** The middle one of the recent check times, or null if nothing was checked yet. */
    fun typicalCheckMillis(): Long? {
        val times = prefs.getString(KEY_TIMES, "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }.sorted()
        return if (times.isEmpty()) null else times[times.size / 2]
    }

    /** The learner closed this swap. After the second time it is not offered again. */
    fun closed(pair: String) {
        val times = prefs.getInt("no:$pair", 0) + 1
        prefs.edit().putInt("no:$pair", times).apply()
    }

    /** The swaps the learner said no to often enough. */
    fun muted(): Set<String> = prefs.all.entries
        .filter { it.key.startsWith("no:") && (it.value as? Int ?: 0) >= NO_MEANS_NO }
        .map { it.key.removePrefix("no:") }.toSet()

    /** Offer closed swaps again. */
    fun forgetClosed() {
        val edit = prefs.edit()
        for (key in prefs.all.keys) if (key.startsWith("no:")) edit.remove(key)
        edit.apply()
    }

    private fun parse(value: String?): IntArray {
        val numbers = IntArray(Event.entries.size)
        value?.split(',')?.forEachIndexed { i, n -> if (i < numbers.size) numbers[i] = n.toIntOrNull() ?: 0 }
        return numbers
    }

    companion object {
        private const val FILE = "usage"
        private const val KEY_TIMES = "check_times"
        private const val TIMES_KEPT = 60
        private const val DAYS_KEPT = 62
        private const val NO_MEANS_NO = 2

        @Volatile private var instance: UsageStats? = null

        @JvmStatic
        fun get(context: Context): UsageStats = instance ?: synchronized(this) {
            instance ?: UsageStats(context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)).also { instance = it }
        }

        /** Days since 1970 by the phone's clock and time zone. */
        fun today(now: Long = System.currentTimeMillis()): Long = (now + java.util.TimeZone.getDefault().getOffset(now)) / 86_400_000L
    }
}

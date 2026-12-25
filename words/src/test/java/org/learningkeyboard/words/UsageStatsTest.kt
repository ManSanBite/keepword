package org.learningkeyboard.words

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UsageStatsTest {
    @Test fun countsByDayAndForgetsOldDays() {
        val prefs = MemoryPrefs()
        val stats = UsageStats(prefs)
        assertNull(stats.totals(7, today = 100).usedShare)
        stats.count(UsageStats.Event.OFFERED, today = 30) // more than two months before day 100
        repeat(4) { stats.count(UsageStats.Event.OFFERED, today = 94) }
        stats.count(UsageStats.Event.USED, today = 100)
        stats.count(UsageStats.Event.OFFERED, today = 100)
        stats.count(UsageStats.Event.CLOSED, today = 100)
        assertEquals(UsageStats.Totals(offered = 5, used = 1, closed = 1, explained = 0), stats.totals(7, today = 100))
        assertEquals(20, stats.totals(7, today = 100).usedShare)
        assertEquals(1, stats.totals(1, today = 100).offered)
        assertNull("the old day is gone", prefs.getString("day:30", null))
    }

    @Test fun aSwapIsMutedAfterTheSecondNo() {
        val stats = UsageStats(MemoryPrefs())
        stats.closed("exhaust:so tired")
        assertEquals(emptySet<String>(), stats.muted())
        stats.closed("exhaust:so tired")
        assertEquals(setOf("exhaust:so tired"), stats.muted())
        stats.forgetClosed()
        assertEquals(emptySet<String>(), stats.muted())
    }

    @Test fun theTypicalCheckTimeIsTheMiddleOne() {
        val stats = UsageStats(MemoryPrefs())
        assertNull(stats.typicalCheckMillis())
        listOf(40L, 900L, 50L).forEach(stats::recordCheckMillis)
        assertEquals(50L, stats.typicalCheckMillis())
    }

    /** SharedPreferences kept in memory. */
    private class MemoryPrefs : SharedPreferences {
        private val values = HashMap<String, Any>()
        override fun getAll(): MutableMap<String, *> = HashMap(values)
        override fun getString(key: String?, defValue: String?): String? = values[key] as String? ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String?, defValue: Int): Int = values[key] as Int? ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = values[key] as Long? ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = values[key] as Float? ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = values[key] as Boolean? ?: defValue
        override fun contains(key: String?): Boolean = key in values
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val changes = ArrayList<() -> Unit>()
            private fun change(block: () -> Unit) = apply { changes.add(block) }
            private fun put(key: String?, value: Any?) = change { if (value == null) values.remove(key) else values[key!!] = value }
            override fun putString(key: String?, value: String?) = put(key, value)
            override fun putStringSet(key: String?, values: MutableSet<String>?) = put(key, values)
            override fun putInt(key: String?, value: Int) = put(key, value)
            override fun putLong(key: String?, value: Long) = put(key, value)
            override fun putFloat(key: String?, value: Float) = put(key, value)
            override fun putBoolean(key: String?, value: Boolean) = put(key, value)
            override fun remove(key: String?) = change { values.remove(key) }
            override fun clear() = change { values.clear() }
            override fun commit(): Boolean { changes.forEach { it() }; return true }
            override fun apply() { commit() }
        }
    }
}

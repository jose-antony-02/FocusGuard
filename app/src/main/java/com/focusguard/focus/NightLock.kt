package com.focusguard.focus

import android.content.SharedPreferences
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The nightly schedule, and the five minute trial of it. Both are computed from
 * the time and zone, so reboots, DST and time zone changes need no handling.
 * Times are minutes after midnight; an end before the start is the next day.
 */
class NightLock(private val prefs: SharedPreferences) : LockReason {
    val enabled: Boolean get() = prefs.getBoolean(KEY_ENABLED, false)
    val startMinute: Int get() = prefs.getInt(KEY_START, DEFAULT_START)
    val endMinute: Int get() = prefs.getInt(KEY_END, DEFAULT_END)

    override fun activeUntil(now: Long, zone: ZoneId): Long? {
        val scheduled = if (enabled) scheduledEnd(now, zone, startMinute, endMinute) else null
        return listOfNotNull(scheduled, testEnd(now)).maxOrNull()
    }

    /** The end of the window [start]..[end] that contains [now], if any does. */
    fun scheduledEnd(now: Long, zone: ZoneId, start: Int, end: Int): Long? {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        // Yesterday's window may still be running after midnight.
        return listOf(today.minusDays(1), today).firstNotNullOfOrNull { date ->
            val from = at(date, start, zone)
            val to = at(if (end > start) date else date.plusDays(1), end, zone)
            to.takeIf { now >= from && now < to }
        }
    }

    fun nextStart(now: Long, zone: ZoneId): Long? {
        if (!enabled) return null
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return listOf(today, today.plusDays(1))
            .map { at(it, startMinute, zone) }
            .first { it > now }
    }

    private fun testEnd(now: Long): Long? {
        val from = prefs.getLong(KEY_TEST_FROM, 0L)
        val until = from + TEST_MILLIS
        // "now >= from" so that turning the clock back cannot stretch the test.
        return until.takeIf { from > 0 && now >= from && now < until }
    }

    fun save(start: Int, end: Int) = prefs.edit().putInt(KEY_START, start).putInt(KEY_END, end).apply()
    fun saveEnabled(value: Boolean) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()
    fun beginTest(now: Long) = prefs.edit().putLong(KEY_TEST_FROM, now).apply()

    private fun at(date: LocalDate, minute: Int, zone: ZoneId): Long =
        ZonedDateTime.of(date, LocalTime.of(minute / 60, minute % 60), zone).toInstant().toEpochMilli()

    companion object {
        const val DEFAULT_START = 22 * 60
        const val DEFAULT_END = 10 * 60
        const val TEST_MILLIS = 5 * 60_000L
        private const val KEY_ENABLED = "night_enabled"
        private const val KEY_START = "night_start_minute"
        private const val KEY_END = "night_end_minute"
        private const val KEY_TEST_FROM = "night_test_from_at"
    }
}

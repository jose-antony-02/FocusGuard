package com.focusguard.focus

import android.content.Context
import android.content.SharedPreferences
import com.focusguard.MainActivity
import com.focusguard.data.AppDatabase
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime

/** Records how long the user was locked, for the statistics. */
interface FocusLog {
    fun isOpen(): Boolean
    fun begin(at: Long)
    fun end(at: Long)
    /** Forgets an open record whose end is unknown. */
    fun discard()
}

/**
 * The single source of truth for what is locked right now. Everything is derived
 * from stored timestamps and the current time, so the answer stays right after
 * process death, reboot, or a late or missed alarm.
 */
class FocusState(
    private val prefs: SharedPreferences,
    private val time: TimeSource,
    private val log: FocusLog
) {
    private val focusMode = UntilTimestamp(prefs, KEY_FOCUS_END)
    private val session = UntilTimestamp(prefs, KEY_SESSION_END)
    /** The locks that block the selected apps. */
    private val reasons: List<LockReason> = listOf(focusMode, session)
    /** Locks the whole phone, so it is kept apart from the app locks. */
    private val night = NightLock(prefs)

    init {
        migrateLegacyState()
    }

    val resetHour: Int get() = prefs.getInt(MainActivity.KEY_RESET_HOUR, DEFAULT_RESET_HOUR)
    val resetMinute: Int get() = prefs.getInt(MainActivity.KEY_RESET_MINUTE, 0)

    fun setResetTime(hour: Int, minute: Int) {
        prefs.edit()
            .putInt(MainActivity.KEY_RESET_HOUR, hour)
            .putInt(MainActivity.KEY_RESET_MINUTE, minute)
            .apply()
    }

    /** End of Focus Mode, or null when it is off. */
    fun focusEndsAt(): Long? = focusMode.activeUntil(time.now(), time.zone())

    /** End of the timed session, or null when none is running. */
    fun sessionEndsAt(): Long? = session.activeUntil(time.now(), time.zone())

    /** End of the emergency override, or null when blocking is not paused. */
    fun overrideEndsAt(): Long? {
        val now = time.now()
        val from = prefs.getLong(KEY_OVERRIDE_FROM, 0L)
        val until = prefs.getLong(KEY_OVERRIDE_UNTIL, 0L)
        // "now >= from" stops a clock turned back from stretching the pause.
        return until.takeIf { now >= from && now < until }
    }

    /** When the last current lock ends, or null when nothing is locked. */
    fun lockedUntil(): Long? {
        val now = time.now()
        val zone = time.zone()
        return reasons.mapNotNull { it.activeUntil(now, zone) }.maxOrNull()
    }

    fun isLocked(): Boolean = lockedUntil() != null

    /** True when blocked apps must be blocked at this moment. */
    fun isBlockingNow(): Boolean = isLocked() && overrideEndsAt() == null

    val nightEnabled: Boolean get() = night.enabled
    val nightStartMinute: Int get() = night.startMinute
    val nightEndMinute: Int get() = night.endMinute

    /** End of the current Night Lock (schedule or test), or null. */
    fun nightEndsAt(): Long? = night.activeUntil(time.now(), time.zone())

    fun isNightBlockingNow(): Boolean = nightEndsAt() != null && overrideEndsAt() == null

    /** Whether a schedule of these times would be locking at this moment. */
    fun nightWouldBeActive(start: Int, end: Int): Boolean =
        night.scheduledEnd(time.now(), time.zone(), start, end) != null

    // While Night Lock is on, even during an override, nothing about it can change.

    fun setNightSchedule(start: Int, end: Int): Boolean {
        if (start == end || nightEndsAt() != null) return false
        night.save(start, end)
        return true
    }

    fun setNightEnabled(enabled: Boolean): Boolean {
        if (nightEndsAt() != null) return false
        night.saveEnabled(enabled)
        return true
    }

    fun startNightTest(): Boolean {
        if (nightEndsAt() != null) return false
        prefs.edit().remove(KEY_OVERRIDE_FROM).remove(KEY_OVERRIDE_UNTIL).apply()
        night.beginTest(time.now())
        return true
    }

    /** The next moment at which the state changes by itself, or null. */
    fun nextChangeAt(): Long? {
        val now = time.now()
        val zone = time.zone()
        val ends = reasons.mapNotNull { it.activeUntil(now, zone) }
        val others = listOfNotNull(overrideEndsAt(), nightEndsAt(), night.nextStart(now, zone))
        return (ends + others).minOrNull()
    }

    /** The next time the clock shows the reset time, strictly after now. */
    fun nextResetAt(): Long {
        val now = Instant.ofEpochMilli(time.now())
        val zone = time.zone()
        val reset = LocalTime.of(resetHour, resetMinute)
        var date = now.atZone(zone).toLocalDate()
        var next = ZonedDateTime.of(date, reset, zone)
        if (!next.toInstant().isAfter(now)) {
            date = date.plusDays(1)
            next = ZonedDateTime.of(date, reset, zone)
        }
        return next.toInstant().toEpochMilli()
    }

    /** Starts Focus Mode now; it ends at the next reset time. */
    fun startFocus() = lock(KEY_FOCUS_END, nextResetAt())

    fun stopFocus() = unlock(KEY_FOCUS_END)

    fun startSession(minutes: Int) = lock(KEY_SESSION_END, time.now() + minutes * MINUTE)

    fun extendSession(minutes: Int) {
        val end = sessionEndsAt() ?: return
        prefs.edit().putLong(KEY_SESSION_END, end + minutes * MINUTE).apply()
        rememberLockEnd()
    }

    fun stopSession() = unlock(KEY_SESSION_END)

    /** Pauses all blocking; it resumes by itself when the time is up. */
    fun startOverride(minutes: Int = OVERRIDE_MINUTES): Boolean {
        if (!isLocked() && nightEndsAt() == null) return false
        val now = time.now()
        prefs.edit()
            .putLong(KEY_OVERRIDE_FROM, now)
            .putLong(KEY_OVERRIDE_UNTIL, now + minutes * MINUTE)
            .apply()
        return true
    }

    /** Tidies up after locks that have run out. Safe to call at any time. */
    fun reconcile() {
        if (!isLocked() && log.isOpen()) {
            // Credit time up to when the lock ended, not to when we noticed.
            val ended = prefs.getLong(KEY_LAST_LOCK_END, 0L)
            // Version 1.1 could leave a record open for days; do not count it.
            if (ended == 0L) log.discard() else log.end(minOf(ended, time.now()))
        }
    }

    private fun lock(key: String, until: Long) {
        reconcile()
        prefs.edit()
            .putLong(key, until)
            .remove(KEY_OVERRIDE_FROM)
            .remove(KEY_OVERRIDE_UNTIL)
            .apply()
        if (!log.isOpen()) log.begin(time.now())
        rememberLockEnd()
    }

    private fun unlock(key: String) {
        // Already run out: keep its real end time rather than "now".
        if (prefs.getLong(key, 0L) <= time.now()) {
            reconcile()
            return
        }
        prefs.edit().remove(key).apply()
        if (isLocked()) {
            rememberLockEnd()
        } else {
            prefs.edit().putLong(KEY_LAST_LOCK_END, time.now()).apply()
            reconcile()
        }
    }

    private fun rememberLockEnd() {
        lockedUntil()?.let { prefs.edit().putLong(KEY_LAST_LOCK_END, it).apply() }
    }

    /**
     * Version 1.1 stored flags and a day-of-year. Anyone locked at upgrade time
     * stays locked, but only until the next reset time.
     */
    private fun migrateLegacyState() {
        val hasFocus = prefs.contains(MainActivity.KEY_RESTRICTION_ACTIVE)
        val hasOverride = prefs.contains(MainActivity.KEY_EMERGENCY_OVERRIDE)
        if (!hasFocus && !hasOverride) return

        val now = time.now()
        val editor = prefs.edit()
        val wasActive = prefs.getBoolean(MainActivity.KEY_RESTRICTION_ACTIVE, false)
        val end = if (wasActive) nextResetAt() else null
        if (end != null) {
            editor.putLong(KEY_FOCUS_END, end).putLong(KEY_LAST_LOCK_END, end)
        }
        if (prefs.getBoolean(MainActivity.KEY_EMERGENCY_OVERRIDE, false)) {
            val until = minOf(
                prefs.getLong(MainActivity.KEY_EMERGENCY_UNTIL, 0L),
                now + OVERRIDE_MINUTES * MINUTE
            )
            editor.putLong(KEY_OVERRIDE_FROM, now).putLong(KEY_OVERRIDE_UNTIL, until)
        }
        editor.remove(MainActivity.KEY_RESTRICTION_ACTIVE)
            .remove(MainActivity.KEY_RESTRICTION_START_DAY)
            .remove(MainActivity.KEY_EMERGENCY_OVERRIDE)
            .remove(MainActivity.KEY_EMERGENCY_UNTIL)
            .apply()
        // A record left open by 1.1 has no trustworthy start of blocking.
        if (log.isOpen()) log.discard()
        if (wasActive) log.begin(now)
    }

    companion object {
        const val DEFAULT_RESET_HOUR = 22
        const val OVERRIDE_MINUTES = 30
        private const val MINUTE = 60_000L
        private const val KEY_FOCUS_END = "focus_end_at"
        private const val KEY_SESSION_END = "session_end_at"
        private const val KEY_OVERRIDE_FROM = "override_from_at"
        private const val KEY_OVERRIDE_UNTIL = "override_until_at"
        private const val KEY_LAST_LOCK_END = "last_lock_end_at"

        fun get(context: Context, time: TimeSource = TimeSource.System): FocusState = FocusState(
            context.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE),
            time,
            AppDatabase.getInstance(context)
        )
    }
}

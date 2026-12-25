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

    /**
     * The wall clock, except when it has been moved ahead of network time since
     * the lock was set up: then that jump is taken off again. A correction
     * towards network time is never undone, so this cannot lengthen a lock
     * beyond its true end.
     */
    fun now(): Long {
        val wall = time.now()
        if (!prefs.contains(KEY_CLOCK_BASE)) return wall
        val network = time.network() ?: return wall
        val jump = (wall - network) - maxOf(prefs.getLong(KEY_CLOCK_BASE, 0L), 0L)
        return if (jump > CLOCK_TOLERANCE) wall - jump else wall
    }

    /** How far the clock is from network time, noted only while nothing is locked. */
    private fun noteClock() {
        if (isAnyLockActive()) return
        val network = time.network()
        if (network == null) {
            prefs.edit().remove(KEY_CLOCK_BASE).apply()
        } else {
            prefs.edit().putLong(KEY_CLOCK_BASE, time.now() - network).apply()
        }
    }

    /** Any lock at all, whether or not an emergency override has paused it. */
    fun isAnyLockActive(): Boolean = isLocked() || nightEndsAt() != null

    /** Whether the user chose to guard the pages that switch FocusGuard off. */
    val protectionEnabled: Boolean get() = prefs.getBoolean(KEY_PROTECT, false)
    val protectionAsked: Boolean get() = prefs.contains(KEY_PROTECT)

    /** Can always be turned on; cannot be turned off while anything is locked. */
    fun setProtection(enabled: Boolean): Boolean {
        if (!enabled && protectionEnabled && isAnyLockActive()) return false
        prefs.edit().putBoolean(KEY_PROTECT, enabled).apply()
        return true
    }

    /** Protection also covers the 30 minute emergency pause. */
    fun isProtectingNow(): Boolean = protectionEnabled && isAnyLockActive()

    fun nextNightStart(): Long? = night.nextStart(now(), time.zone())

    val resetHour: Int get() = prefs.getInt(MainActivity.KEY_RESET_HOUR, DEFAULT_RESET_HOUR)
    val resetMinute: Int get() = prefs.getInt(MainActivity.KEY_RESET_MINUTE, 0)

    fun setResetTime(hour: Int, minute: Int) {
        prefs.edit()
            .putInt(MainActivity.KEY_RESET_HOUR, hour)
            .putInt(MainActivity.KEY_RESET_MINUTE, minute)
            .apply()
    }

    /** End of Focus Mode, or null when it is off. */
    fun focusEndsAt(): Long? = focusMode.activeUntil(now(), time.zone())

    /** End of the timed session, or null when none is running. */
    fun sessionEndsAt(): Long? = session.activeUntil(now(), time.zone())

    /** End of the emergency override, or null when blocking is not paused. */
    fun overrideEndsAt(): Long? {
        val now = now()
        val from = prefs.getLong(KEY_OVERRIDE_FROM, 0L)
        val until = prefs.getLong(KEY_OVERRIDE_UNTIL, 0L)
        // "now >= from" stops a clock turned back from stretching the pause.
        return until.takeIf { now >= from && now < until }
    }

    /** When the last current lock ends, or null when nothing is locked. */
    fun lockedUntil(): Long? {
        val now = now()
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
    fun nightEndsAt(): Long? = night.activeUntil(now(), time.zone())

    fun isNightBlockingNow(): Boolean = nightEndsAt() != null && overrideEndsAt() == null

    /** Whether a schedule of these times would be locking at this moment. */
    fun nightWouldBeActive(start: Int, end: Int): Boolean =
        night.scheduledEnd(now(), time.zone(), start, end) != null

    // While Night Lock is on, even during an override, nothing about it can change.

    fun setNightSchedule(start: Int, end: Int): Boolean {
        if (start == end || nightEndsAt() != null) return false
        night.save(start, end)
        return true
    }

    fun setNightEnabled(enabled: Boolean): Boolean {
        if (nightEndsAt() != null) return false
        if (enabled) noteClock()
        night.saveEnabled(enabled)
        return true
    }

    fun startNightTest(): Boolean {
        if (nightEndsAt() != null) return false
        noteClock()
        prefs.edit().remove(KEY_OVERRIDE_FROM).remove(KEY_OVERRIDE_UNTIL).apply()
        night.beginTest(now())
        return true
    }

    /** The next moment at which the state changes by itself, or null. */
    fun nextChangeAt(): Long? {
        val now = now()
        val zone = time.zone()
        val ends = reasons.mapNotNull { it.activeUntil(now, zone) }
        val others = listOfNotNull(overrideEndsAt(), nightEndsAt(), night.nextStart(now, zone))
        return (ends + others).minOrNull()
    }

    /** The next time the clock shows the reset time, strictly after now. */
    fun nextResetAt(): Long {
        val now = Instant.ofEpochMilli(now())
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
    fun startFocus() {
        noteClock()
        lock(KEY_FOCUS_END, nextResetAt())
    }

    fun stopFocus() = unlock(KEY_FOCUS_END)

    fun startSession(minutes: Int) {
        noteClock()
        lock(KEY_SESSION_END, now() + minutes * MINUTE)
    }

    fun extendSession(minutes: Int) {
        val end = sessionEndsAt() ?: return
        prefs.edit().putLong(KEY_SESSION_END, end + minutes * MINUTE).apply()
        rememberLockEnd()
    }

    fun stopSession() = unlock(KEY_SESSION_END)

    /** Pauses all blocking; it resumes by itself when the time is up. */
    fun startOverride(minutes: Int = OVERRIDE_MINUTES): Boolean {
        if (!isLocked() && nightEndsAt() == null) return false
        val now = now()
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
            if (ended == 0L) log.discard() else log.end(minOf(ended, now()))
        }
    }

    private fun lock(key: String, until: Long) {
        reconcile()
        prefs.edit()
            .putLong(key, until)
            .remove(KEY_OVERRIDE_FROM)
            .remove(KEY_OVERRIDE_UNTIL)
            .apply()
        if (!log.isOpen()) log.begin(now())
        rememberLockEnd()
    }

    private fun unlock(key: String) {
        // Already run out: keep its real end time rather than "now".
        if (prefs.getLong(key, 0L) <= now()) {
            reconcile()
            return
        }
        prefs.edit().remove(key).apply()
        if (isLocked()) {
            rememberLockEnd()
        } else {
            prefs.edit().putLong(KEY_LAST_LOCK_END, now()).apply()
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

        val now = now()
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
        private const val CLOCK_TOLERANCE = 5 * MINUTE
        private const val KEY_CLOCK_BASE = "clock_offset_at_lock"
        private const val KEY_PROTECT = "protect_during_locks"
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

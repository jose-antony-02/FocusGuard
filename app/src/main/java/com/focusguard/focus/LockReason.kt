package com.focusguard.focus

import android.content.SharedPreferences
import java.time.ZoneId

/**
 * One reason the phone's chosen apps are locked. A new reason (for example a
 * nightly schedule that crosses midnight) only has to implement this and be
 * added to [FocusState.reasons]; it is computed from the time and zone alone.
 */
fun interface LockReason {
    /** When this lock ends, if it is in force at [now]; otherwise null. */
    fun activeUntil(now: Long, zone: ZoneId): Long?
}

/** A lock that runs until a stored absolute time (epoch milliseconds). */
internal class UntilTimestamp(
    private val prefs: SharedPreferences,
    private val key: String
) : LockReason {
    override fun activeUntil(now: Long, zone: ZoneId): Long? =
        prefs.getLong(key, 0L).takeIf { it > now }
}

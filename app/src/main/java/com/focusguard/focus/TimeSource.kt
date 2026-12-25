package com.focusguard.focus

import java.time.ZoneId

/** The clock, injectable so that tests can choose the time and time zone. */
interface TimeSource {
    fun now(): Long
    fun zone(): ZoneId

    object System : TimeSource {
        override fun now(): Long = java.lang.System.currentTimeMillis()
        // Read on every call: the user can change time zone while we run.
        override fun zone(): ZoneId = ZoneId.systemDefault()
    }
}

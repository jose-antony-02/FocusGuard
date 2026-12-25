package com.focusguard.focus

import android.os.Build
import android.os.SystemClock
import java.time.DateTimeException
import java.time.ZoneId

/** The clock, injectable so that tests can choose the time and time zone. */
interface TimeSource {
    fun now(): Long
    fun zone(): ZoneId
    /** True time from the network, which the user cannot set, if the phone has it. */
    fun network(): Long? = null

    object System : TimeSource {
        override fun now(): Long = java.lang.System.currentTimeMillis()
        // Read on every call: the user can change time zone while we run.
        override fun zone(): ZoneId = ZoneId.systemDefault()
        override fun network(): Long? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
            return try {
                SystemClock.currentNetworkTimeClock().millis()
            } catch (e: DateTimeException) {
                null // Not synchronised since the last boot.
            }
        }
    }
}

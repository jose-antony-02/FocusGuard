package com.focusguard.focus

import android.content.Context
import com.focusguard.app
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId

/** Changing the phone's clock, with and without a network time to compare with. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClockTest {
    private class Time : TimeSource {
        var truth = 1_800_000_000_000L
        var clockError = 0L
        var online = true
        var zoneId: ZoneId = ZoneId.of("Asia/Kolkata")
        override fun now() = truth + clockError
        override fun zone() = zoneId
        override fun network(): Long? = truth.takeIf { online }
        fun pass(minutes: Long) { truth += minutes * MINUTE }
    }

    private object NoLog : FocusLog {
        override fun isOpen() = false
        override fun begin(at: Long) = Unit
        override fun end(at: Long) = Unit
        override fun discard() = Unit
    }

    private val prefs = app.getSharedPreferences("clock-test", Context.MODE_PRIVATE)
    private val time = Time()
    private fun state() = FocusState(prefs, time, NoLog)

    @Before fun setUp() {
        prefs.edit().clear().commit()
    }

    @Test fun movingTheClockForwardDoesNotEndALock() {
        state().startSession(60)
        time.clockError = 5 * 60 * MINUTE
        assertTrue(state().isLocked())
        time.pass(59)
        assertTrue(state().isLocked())
        time.pass(1)
        assertFalse("ends at its true time", state().isLocked())
    }

    @Test fun aClockThatWasAlreadyAheadIsLeftAlone() {
        time.clockError = 10 * MINUTE
        state().startSession(60)
        time.pass(59)
        assertTrue(state().isLocked())
        time.pass(1)
        assertFalse(state().isLocked())
    }

    @Test fun aNetworkCorrectionNeverLengthensALock() {
        time.clockError = -30 * MINUTE // slow when the lock starts
        state().startSession(60)
        time.clockError = 0 // corrected
        time.pass(30) // the clock now shows the planned end
        assertFalse(state().isLocked())
    }

    @Test fun withoutNetworkTimeTheClockIsTrusted() {
        state().startSession(60)
        time.online = false // for example straight after a reboot
        time.clockError = 61 * MINUTE
        assertFalse(state().isLocked())
    }

    @Test fun travellingToAnotherTimeZoneChangesNothing() {
        state().startSession(60)
        time.zoneId = ZoneId.of("Pacific/Auckland")
        time.pass(59)
        assertTrue(state().isLocked())
        time.pass(1)
        assertFalse(state().isLocked())
    }

    @Test fun theOffsetCannotBeResetDuringALock() {
        state().startSession(60)
        time.clockError = 5 * 60 * MINUTE
        state().startSession(60) // must not accept the moved clock as normal
        time.pass(1)
        assertTrue(state().isLocked())
        assertEquals(time.truth + 59 * MINUTE, state().sessionEndsAt())
    }

    private companion object {
        const val MINUTE = 60_000L
    }
}

package com.focusguard.focus

import android.content.Context
import com.focusguard.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FocusStateTest {
    private class FakeTime(var zoneId: ZoneId = ZoneId.of("Asia/Kolkata")) : TimeSource {
        var millis = 0L
        override fun now() = millis
        override fun zone() = zoneId
        fun at(text: String) {
            millis = ZonedDateTime.of(LocalDateTime.parse(text), zoneId).toInstant().toEpochMilli()
        }
        fun forward(minutes: Long) { millis += minutes * 60_000 }
        fun local(): String = java.time.Instant.ofEpochMilli(millis).atZone(zoneId).toLocalDateTime().toString()
        fun local(at: Long?): String? =
            at?.let { java.time.Instant.ofEpochMilli(it).atZone(zoneId).toLocalDateTime().toString() }
    }

    private class FakeLog : FocusLog {
        var startedAt: Long? = null
        val minutes = mutableListOf<Long>()
        override fun isOpen() = startedAt != null
        override fun begin(at: Long) { startedAt = at }
        override fun discard() { startedAt = null }
        override fun end(at: Long) {
            minutes += (at - startedAt!!) / 60_000
            startedAt = null
        }
    }

    private val prefs = RuntimeEnvironment.getApplication()
        .getSharedPreferences("focus-state-test", Context.MODE_PRIVATE)
    private val time = FakeTime()
    private val log = FakeLog()
    /** A new instance each time, as after process death or a reboot. */
    private fun state() = FocusState(prefs, time, log)

    @Before fun setUp() {
        prefs.edit().clear().commit()
        time.at("2026-03-10T15:00")
    }

    @Test fun focusBlocksImmediatelyAndEndsAtTheNextReset() {
        state().startFocus()
        assertTrue(state().isBlockingNow())
        assertEquals("2026-03-10T22:00", time.local(state().focusEndsAt()))
    }

    @Test fun startingAfterTheResetTimeRunsAcrossMidnight() {
        time.at("2026-03-10T23:00")
        state().startFocus()
        time.at("2026-03-11T00:30")
        assertTrue(state().isBlockingNow())
        time.at("2026-03-11T21:59")
        assertTrue(state().isBlockingNow())
        time.at("2026-03-11T22:00")
        assertFalse(state().isLocked())
    }

    @Test fun startingExactlyAtTheResetTimeLocksForADay() {
        time.at("2026-03-10T22:00")
        state().startFocus()
        assertEquals("2026-03-11T22:00", time.local(state().focusEndsAt()))
    }

    @Test fun newYearIsNotSpecial() {
        time.at("2026-12-31T23:30")
        state().startFocus()
        time.at("2027-01-01T10:00")
        assertTrue(state().isBlockingNow())
        assertEquals("2027-01-01T22:00", time.local(state().focusEndsAt()))
    }

    @Test fun lockSurvivesARestartAndEndsWithoutAnyAlarm() {
        state().startFocus()
        time.forward(60)
        assertTrue(state().isBlockingNow())
        time.forward(24 * 60)
        assertFalse(state().isLocked())
        assertNull(state().nextChangeAt())
    }

    @Test fun timedSessionEndsByItselfAndCanBeExtended() {
        state().startSession(25)
        state().extendSession(5)
        time.forward(29)
        assertTrue(state().isBlockingNow())
        time.forward(1)
        assertFalse(state().isLocked())
    }

    @Test fun stoppingASessionLeavesFocusModeOn() {
        state().startFocus()
        state().startSession(25)
        state().stopSession()
        assertNull(state().sessionEndsAt())
        assertTrue(state().isBlockingNow())
    }

    @Test fun overridePausesForThirtyMinutesThenBlockingResumes() {
        state().startFocus()
        state().startOverride()
        assertFalse(state().isBlockingNow())
        assertTrue(state().isLocked())
        time.forward(29)
        assertFalse(state().isBlockingNow())
        time.forward(1)
        assertTrue(state().isBlockingNow())
    }

    @Test fun turningTheClockBackEndsAnOverride() {
        state().startFocus()
        state().startOverride()
        time.forward(-10)
        assertTrue(state().isBlockingNow())
    }

    @Test fun movingTheClockForwardPastTheEndUnlocks() {
        state().startFocus()
        time.forward(8 * 60)
        assertFalse(state().isLocked())
    }

    @Test fun changingTimeZoneKeepsTheSameRemainingTime() {
        state().startFocus()
        val before = state().focusEndsAt()
        time.zoneId = ZoneId.of("Europe/London")
        assertEquals(before, state().focusEndsAt())
        assertTrue(state().isBlockingNow())
    }

    @Test fun daylightSavingKeepsTheResetAtTheSameWallTime() {
        time.zoneId = ZoneId.of("Europe/London")
        time.at("2026-03-28T23:00")
        state().startFocus()
        assertEquals("2026-03-29T22:00", time.local(state().focusEndsAt()))
    }

    @Test fun statisticsStopAtTheEndOfTheLockNotWhenNoticed() {
        state().startSession(25)
        time.forward(600)
        state().reconcile()
        state().reconcile()
        assertEquals(listOf(25L), log.minutes)
    }

    @Test fun aRecordLeftOpenByTheOldVersionIsNotCounted() {
        log.begin(time.now() - 3 * 24 * 60 * 60_000L)
        state().reconcile()
        assertFalse(log.isOpen())
        assertEquals(emptyList<Long>(), log.minutes)
    }

    @Test fun endingAnAlreadyFinishedSessionAddsNoTime() {
        state().startSession(25)
        time.forward(600)
        state().stopSession()
        assertEquals(listOf(25L), log.minutes)
    }

    @Test fun upgradingWhileLockedGetsAnEnd() {
        prefs.edit()
            .putBoolean(MainActivity.KEY_RESTRICTION_ACTIVE, true)
            .putInt(MainActivity.KEY_RESTRICTION_START_DAY, 1)
            .commit()
        assertEquals("2026-03-10T22:00", time.local(state().focusEndsAt()))
        assertFalse(prefs.contains(MainActivity.KEY_RESTRICTION_ACTIVE))
        time.at("2026-03-10T22:00")
        assertFalse(state().isLocked())
    }

    @Test fun upgradingWhileUnlockedStaysUnlocked() {
        prefs.edit().putBoolean(MainActivity.KEY_RESTRICTION_ACTIVE, false).commit()
        log.begin(time.now())
        assertFalse(state().isLocked())
        assertFalse(log.isOpen())
    }
}

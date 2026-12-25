package com.focusguard.focus

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NightScheduleTest {
    private class Time(var zoneId: ZoneId = ZoneId.of("Asia/Kolkata")) : TimeSource {
        var millis = 0L
        override fun now() = millis
        override fun zone() = zoneId
        fun at(text: String) {
            millis = ZonedDateTime.of(LocalDateTime.parse(text), zoneId).toInstant().toEpochMilli()
        }
        fun local(at: Long?): String? =
            at?.let { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDateTime().toString() }
    }

    private object NoLog : FocusLog {
        override fun isOpen() = false
        override fun begin(at: Long) = Unit
        override fun end(at: Long) = Unit
        override fun discard() = Unit
    }

    private val prefs = RuntimeEnvironment.getApplication()
        .getSharedPreferences("night-test", Context.MODE_PRIVATE)
    private val time = Time()
    private fun state() = FocusState(prefs, time, NoLog)

    @Before fun setUp() {
        prefs.edit().clear().commit()
        time.at("2026-03-10T15:00")
    }

    private fun enableAt(text: String = "2026-03-10T15:00") {
        time.at(text)
        assertTrue(state().setNightEnabled(true))
    }

    private fun activeAt(text: String): Boolean {
        time.at(text)
        return state().nightEndsAt() != null
    }

    @Test fun offUntilTurnedOn() {
        assertFalse(state().nightEnabled)
        assertFalse(activeAt("2026-03-10T23:00"))
        assertNull(state().nextChangeAt())
    }

    @Test fun defaultWindowEdges() {
        enableAt()
        assertFalse(activeAt("2026-03-10T21:59"))
        assertTrue(activeAt("2026-03-10T22:00"))
        assertTrue(activeAt("2026-03-11T00:00"))
        assertTrue(activeAt("2026-03-11T09:59"))
        assertFalse(activeAt("2026-03-11T10:00"))
    }

    @Test fun nextChangeIsTheNextStartThenTheEnd() {
        enableAt()
        assertEquals("2026-03-10T22:00", time.local(state().nextChangeAt()))
        time.at("2026-03-10T23:00")
        assertEquals("2026-03-11T10:00", time.local(state().nextChangeAt()))
    }

    @Test fun turningOnInsideTheWindowStartsAtOnce() {
        time.at("2026-03-10T23:00")
        assertTrue(state().nightWouldBeActive(22 * 60, 10 * 60))
        state().setNightEnabled(true)
        assertTrue(state().isNightBlockingNow())
    }

    @Test fun aWindowWithinOneDay() {
        state().setNightSchedule(13 * 60, 14 * 60)
        enableAt("2026-03-10T12:00")
        assertFalse(activeAt("2026-03-10T12:59"))
        assertTrue(activeAt("2026-03-10T13:00"))
        assertFalse(activeAt("2026-03-10T14:00"))
    }

    @Test fun equalStartAndEndAreRejected() {
        assertFalse(state().setNightSchedule(600, 600))
        assertEquals(22 * 60, state().nightStartMinute)
    }

    @Test fun springForwardNightStillEndsAtTenByTheClock() {
        time.zoneId = ZoneId.of("Europe/London")
        enableAt("2026-03-28T15:00")
        time.at("2026-03-28T22:00")
        val start = time.millis
        assertEquals("2026-03-29T10:00", time.local(state().nightEndsAt()))
        assertEquals(11L, (state().nightEndsAt()!! - start) / 3_600_000)
    }

    @Test fun fallBackNightStillEndsAtTenByTheClock() {
        time.zoneId = ZoneId.of("Europe/London")
        enableAt("2026-10-24T15:00")
        time.at("2026-10-24T22:00")
        val start = time.millis
        assertEquals("2026-10-25T10:00", time.local(state().nightEndsAt()))
        assertEquals(13L, (state().nightEndsAt()!! - start) / 3_600_000)
    }

    @Test fun followsTheNewTimeZone() {
        enableAt()
        assertTrue(activeAt("2026-03-10T23:00"))
        time.zoneId = ZoneId.of("Europe/London") // the same moment is 17:30 there
        assertNull(state().nightEndsAt())
        assertEquals("2026-03-10T22:00", time.local(state().nextChangeAt()))
    }

    @Test fun acrossNewYear() {
        enableAt("2026-12-31T15:00")
        assertTrue(activeAt("2027-01-01T09:00"))
        assertEquals("2027-01-01T10:00", time.local(state().nightEndsAt()))
    }

    @Test fun rebootInsideTheWindowStaysLocked() {
        enableAt()
        assertTrue(activeAt("2026-03-11T03:00"))
        assertNotNull(FocusState(prefs, time, NoLog).nightEndsAt())
    }

    @Test fun overridePausesThirtyMinutesThenResumes() {
        enableAt()
        time.at("2026-03-10T23:00")
        assertTrue(state().startOverride())
        assertFalse(state().isNightBlockingNow())
        time.at("2026-03-10T23:29")
        assertFalse(state().isNightBlockingNow())
        time.at("2026-03-10T23:30")
        assertTrue(state().isNightBlockingNow())
    }

    @Test fun nothingCanBeChangedWhileActiveEvenDuringAnOverride() {
        enableAt()
        time.at("2026-03-10T23:00")
        state().startOverride()
        assertFalse(state().setNightEnabled(false))
        assertFalse(state().setNightSchedule(60, 120))
        assertFalse(state().startNightTest())
        assertTrue(state().nightEnabled)
        assertEquals(22 * 60, state().nightStartMinute)
    }

    @Test fun theTestLockEndsByItself() {
        assertTrue(state().startNightTest())
        assertTrue(state().isNightBlockingNow())
        assertFalse(state().setNightEnabled(true))
        time.millis += 5 * 60_000
        assertNull(state().nightEndsAt())
        assertNull(state().nextChangeAt())
    }

    @Test fun turningTheClockBackEndsTheTest() {
        state().startNightTest()
        time.millis -= 60_000
        assertNull(state().nightEndsAt())
    }

    @Test fun nightAloneDoesNotBlockSelectedAppsAndBothCanRun() {
        enableAt()
        time.at("2026-03-10T23:00")
        assertFalse(state().isBlockingNow())
        state().startFocus()
        assertTrue(state().isBlockingNow())
        assertTrue(state().isNightBlockingNow())
        state().startOverride()
        assertFalse(state().isBlockingNow())
        assertFalse(state().isNightBlockingNow())
    }
}

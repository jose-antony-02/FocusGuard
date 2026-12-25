package com.focusguard.focus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NightRulesTest {
    private val apps = NightApps(
        ownPackage = "com.focusguard",
        alwaysAllowed = setOf("dialer", "com.android.systemui", "keyboard"),
        clocks = setOf("clock")
    )

    private fun decide(foreground: String?, change: NightSituation.() -> NightSituation = { this }) =
        NightRules.decide(NightSituation(true, foreground).change(), apps)

    @Test fun otherAppsTheLauncherAndSettingsLeadBack() {
        listOf("game", "launcher", "com.android.settings").forEach {
            assertEquals(it, NightAction.SHOW_SCREEN, decide(it))
        }
    }

    @Test fun essentialAppsAreAllowed() {
        listOf("dialer", "com.android.systemui", "keyboard", null).forEach {
            assertEquals(NightAction.ALLOW, decide(it))
        }
    }

    @Test fun ownScreensOnlyWhenTheyAreTheNightOnes() {
        assertEquals(NightAction.SHOW_SCREEN, decide("com.focusguard"))
        assertEquals(NightAction.ALLOW, decide("com.focusguard") { copy(ownScreenVisible = true) })
    }

    @Test fun nothingHappensDuringACallOrBehindTheLockScreen() {
        assertEquals(NightAction.ALLOW, decide("voip") { copy(callInProgress = true) })
        assertEquals(NightAction.ALLOW, decide("game") { copy(keyguardLocked = true) })
        assertEquals(NightAction.ALLOW, decide("game") { copy(interactive = false) })
        assertEquals(NightAction.ALLOW, decide("game") { copy(userUnlocked = false) })
        assertEquals(NightAction.ALLOW, decide("game") { copy(nightBlocking = false) })
    }

    @Test fun clockAppsOnlyWhileAnAlarmRings() {
        assertEquals(NightAction.SHOW_SCREEN, decide("clock"))
        assertEquals(NightAction.ALLOW, decide("clock") { copy(alarmRinging = true) })
        assertEquals(NightAction.SHOW_SCREEN, decide("game") { copy(alarmRinging = true) })
    }

    @Test fun automaticLockingIsRateLimited() {
        val guard = NightGuard()
        repeat(NightGuard.MAX_LOCKS_PER_MINUTE) { assertTrue(guard.tryLock(1000L + it)) }
        assertFalse(guard.tryLock(2000))
        assertTrue(guard.tryLock(62_000))
    }

    @Test fun aScreenThatKeepsFailingGivesUp() {
        val guard = NightGuard()
        assertEquals(NightAction.LOCK, guard.screenFailed(1000))
        assertEquals(NightAction.ALLOW, guard.screenFailed(30_000))
        assertTrue(guard.isSuspended(31_000))
        assertFalse(guard.tryLock(31_000))
        assertFalse(guard.isSuspended(30_000 + NightGuard.SUSPEND_MILLIS))
    }

    @Test fun aShownScreenResetsTheFailureCount() {
        val guard = NightGuard()
        guard.screenFailed(1000)
        guard.screenShown()
        assertEquals(NightAction.LOCK, guard.screenFailed(2000))
    }

    @Test fun anUnexpectedErrorFailsOpen() {
        val guard = NightGuard()
        assertFalse(guard.failOpen(1000) { error("boom") })
        assertTrue(guard.isSuspended(2000))
    }

    @Test fun anAlarmCountsAsRingingAfterItsTime() {
        val watch = AlarmWatch()
        watch.update(1_000, 5_000)
        assertFalse(watch.ringing(1_000))
        watch.update(6_000, 90_000_000)
        assertTrue(watch.ringing(6_000))
        assertFalse(watch.ringing(5_000 + AlarmWatch.RINGING_MILLIS + 1))
    }

    @Test fun aCancelledAlarmNeverRings() {
        val watch = AlarmWatch()
        watch.update(1_000, 5_000)
        watch.update(2_000, null)
        watch.update(6_000, null)
        assertFalse(watch.ringing(6_000))
    }
}

package com.focusguard

import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
import android.content.Context
import android.content.Intent
import com.focusguard.data.AppDatabase
import com.focusguard.data.models.BlockedAttempt
import com.focusguard.focus.FocusState
import com.focusguard.service.FocusGuardAccessibilityService
import com.focusguard.ui.EmergencyOverrideActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Whole journeys through the real components. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JourneyTest {
    private val state get() = FocusState.get(app)
    private val launcher = "com.google.android.apps.nexuslauncher"

    private fun newService() =
        Robolectric.buildService(FocusGuardAccessibilityService::class.java).create().get()
            .also { it.queryExecutor = java.util.concurrent.Executor { task -> task.run() } }

    private fun FocusGuardAccessibilityService.tryOpening(name: String, times: Int) = repeat(times) {
        open(name)
        open(launcher)
    }

    private fun emergencyAccess() {
        val screen = Robolectric.buildActivity(EmergencyOverrideActivity::class.java).setup().get()
        screen.javaClass.getDeclaredMethod("performEmergencyOverride")
            .apply { isAccessible = true }.invoke(screen)
    }

    private fun attempts(database: AppDatabase) = database.getTotalBlockedAttempts()

    @Test fun focusModeFromStartToEnd() {
        val database = freshDatabase()
        database.addBlockedApp("com.bad")
        state.setProtection(false)
        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        main.javaClass.getDeclaredMethod("startFocusMode").apply { isAccessible = true }.invoke(main)
        val service = newService()

        service.tryOpening("com.bad", 3)
        assertEquals(3, attempts(database))
        assertEquals(List(3) { GLOBAL_ACTION_HOME }, shadowOf(service).globalActionsPerformed)

        emergencyAccess()
        service.tryOpening("com.bad", 2)
        assertEquals("paused", 3, attempts(database))

        advance(31)
        service.tryOpening("com.bad", 1)
        assertEquals("resumed", 4, attempts(database))

        advance(24 * 60)
        service.tryOpening("com.bad", 1)
        assertEquals("ended", 4, attempts(database))
        assertNull(state.focusEndsAt())
        database.removeBlockedApp("com.bad")
        assertTrue(database.getBlockedApps().isEmpty())
    }

    @Test fun aWholeNightWithARebootThenTheNextNight() {
        freshDatabase()
        state.setProtection(false)
        state.setNightSchedule(minuteFromNow(60), minuteFromNow(13 * 60))
        state.setNightEnabled(true)

        fun screenCovers(service: FocusGuardAccessibilityService): Boolean {
            val application = shadowOf(app)
            while (application.nextStartedActivity != null) Unit
            service.open("com.game")
            val started = application.nextStartedActivity?.component?.className
            idle(3100) // let the check on the launch run out
            return started == NightLockActivity::class.java.name
        }

        val evening = newService()
        assertFalse("before the start", screenCovers(evening))
        advance(61)
        assertTrue("after the start", screenCovers(evening))

        advance(3 * 60) // the middle of the night: reboot
        evening.onDestroy()
        freshDatabase()
        ResetReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        val rebooted = newService()
        assertTrue("after the reboot", screenCovers(rebooted))

        emergencyAccess()
        assertFalse("paused", screenCovers(rebooted))
        advance(31)
        assertTrue("resumed", screenCovers(rebooted))
        assertEquals(1, AppDatabase.getInstance(app).getDailyStats().emergencyOverrides)

        advance(9 * 60)
        assertFalse("morning", screenCovers(rebooted))
        advance(12 * 60)
        assertTrue("the next night", screenCovers(rebooted))
    }

    @Test fun upgradingFromVersion11WhileLocked() {
        val yesterday = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, -1) }
        app.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(MainActivity.KEY_RESTRICTION_ACTIVE, true)
            .putInt(MainActivity.KEY_RESTRICTION_START_DAY, yesterday.get(java.util.Calendar.DAY_OF_YEAR))
            .commit()
        app.getSharedPreferences("FocusGuardDatabase", Context.MODE_PRIVATE).edit()
            .putStringSet("blocked_apps", setOf("com.bad"))
            .putInt("total_blocked_attempts", 7)
            .putString("attempts_2026-1-5", BlockedAttempt.toJsonList(listOf(BlockedAttempt(1L, "com.bad", "Bad"))))
            .putLong("current_session_start", 1L)
            .commit()
        val database = freshDatabase()

        ResetReceiver().onReceive(app, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))

        val end = state.focusEndsAt()
        assertNotNull("still locked", end)
        assertTrue("with an end within a day", end!! - state.now() <= 24 * 60 * 60_000L)
        val service = newService()
        service.tryOpening("com.bad", 2)
        assertEquals(9, attempts(database))
        database.removeBlockedApp("com.bad")
        assertTrue("com.bad" in database.getBlockedApps())
        assertEquals(1, database.getDailyStats("2026-1-5").blockedAttempts)

        advance(25 * 60)
        service.tryOpening("com.bad", 1)
        assertEquals(9, attempts(database))
        assertTrue("no days of focus invented", database.getTotalFocusTimeMinutes() < 25 * 60)
    }
}

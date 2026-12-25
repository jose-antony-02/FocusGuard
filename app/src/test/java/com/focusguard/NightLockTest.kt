package com.focusguard

import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import android.view.View
import android.view.accessibility.AccessibilityEvent
import com.focusguard.data.AppDatabase
import com.focusguard.focus.FocusState
import com.focusguard.focus.NightGuard
import com.focusguard.focus.NightScreens
import com.focusguard.service.FocusGuardAccessibilityService
import com.focusguard.ui.EmergencyOverrideActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import java.time.Duration

/** Night Lock through the real service and screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NightLockTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val application get() = shadowOf(RuntimeEnvironment.getApplication())
    private lateinit var controller: ServiceController<FocusGuardAccessibilityService>
    private lateinit var service: FocusGuardAccessibilityService

    @Before fun setUp() {
        AppDatabase::class.java.getDeclaredField("instance").apply { isAccessible = true; set(null, null) }
        AppDatabase.getInstance(context).addBlockedApp(GAME)
        NightGuard.shared = NightGuard()
        NightScreens.visible = 0
        controller = Robolectric.buildService(FocusGuardAccessibilityService::class.java).create()
        controller.get().queryExecutor = java.util.concurrent.Executor { it.run() }
        service = controller.get()
        val state = FocusState.get(context)
        // Read through the app: only its code sees the test-controlled clock.
        val time = java.time.Instant.ofEpochMilli(com.focusguard.focus.TimeSource.System.now())
            .atZone(java.time.ZoneId.systemDefault()).toLocalTime()
        val now = time.hour * 60 + time.minute
        state.setNightSchedule((now + 1440 - 60) % 1440, (now + 60) % 1440)
        state.setNightEnabled(true)
    }

    @After fun tearDown() {
        controller.destroy()
    }

    private fun open(packageName: String) {
        @Suppress("DEPRECATION")
        val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        event.packageName = packageName
        service.onAccessibilityEvent(event)
    }

    private fun idle(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
    private fun startedScreen(): String? = application.nextStartedActivity?.component?.className
    private val actions get() = shadowOf(service).globalActionsPerformed

    /** The service needs to be "connected" for the screen to ask it to lock. */
    private fun connect() {
        val field = FocusGuardAccessibilityService::class.java.getDeclaredField("instance")
        field.isAccessible = true
        field.set(null, service)
    }

    @Test fun anotherAppIsCoveredByTheNightScreenWithoutPressingHome() {
        open(GAME)
        assertEquals(NightLockActivity::class.java.name, startedScreen())
        assertTrue(actions.isEmpty())
        assertEquals(0, AppDatabase.getInstance(context).getTotalBlockedAttempts())
    }

    @Test fun settingsIsNotAllowed() {
        open("com.android.settings")
        assertEquals(NightLockActivity::class.java.name, startedScreen())
    }

    @Test fun dialerPartsAreAllowed() {
        open("com.android.phone")
        open("com.android.server.telecom")
        assertNull(startedScreen())
    }

    @Test fun nothingInterruptsACall() {
        context.getSystemService(AudioManager::class.java).mode = AudioManager.MODE_IN_COMMUNICATION
        open("some.voip.app")
        assertNull(startedScreen())
        assertTrue(actions.isEmpty())
    }

    @Test fun locksIfTheScreenDoesNotAppearAndGivesUpIfItFailsAgain() {
        connect()
        // The shadow never creates the activity, just like a refused launch.
        open(GAME)
        idle(1600)
        assertTrue("one refusal is retried, not punished", actions.isEmpty())
        idle(1500)
        assertEquals(listOf(GLOBAL_ACTION_LOCK_SCREEN), actions)
        open(GAME)
        idle(3100)
        assertEquals(1, actions.size)
    }

    @Test fun leavingTheScreenQuicklyIsNotCountedAsAFailure() {
        connect()
        repeat(3) {
            open(GAME)
            NightScreens.shown++ // it appeared, then the user pressed Home
            idle(1600)
            idle(1600)
            NightScreens.shown++
            idle(1600)
        }
        assertTrue(!NightGuard.shared.isSuspended(android.os.SystemClock.elapsedRealtime()))
    }

    @Test fun overrideStopsIt() {
        FocusState.get(context).startOverride()
        open("com.android.settings")
        assertNull(startedScreen())
    }

    @Test fun theScreenLocksAfterTwentySecondsIdle() {
        connect()
        Robolectric.buildActivity(NightLockActivity::class.java).setup()
        idle(19_000)
        assertTrue(actions.isEmpty())
        idle(2_000)
        assertEquals(listOf(GLOBAL_ACTION_LOCK_SCREEN), actions)
    }

    @Test fun theScreenOffersCallingAndEmergencyAccess() {
        val screen = Robolectric.buildActivity(NightLockActivity::class.java).setup().get()
        screen.findViewById<View>(R.id.btnNightCall).performClick()
        assertEquals(Intent.ACTION_DIAL, application.nextStartedActivity.action)
        screen.findViewById<View>(R.id.btnNightEmergency).performClick()
        assertEquals(EmergencyOverrideActivity::class.java.name, startedScreen())
    }

    @Test fun theScreenClosesWhenNightLockIsPaused() {
        val screen = Robolectric.buildActivity(NightLockActivity::class.java).setup().get()
        FocusState.get(context).startOverride()
        idle(1100)
        assertTrue(screen.isFinishing)
    }

    private companion object {
        const val GAME = "com.game"
    }
}

package com.focusguard

import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView
import com.focusguard.data.AppDatabase
import com.focusguard.data.models.InstalledApp
import com.focusguard.focus.Blocker
import com.focusguard.focus.FocusState
import com.focusguard.service.FocusGuardAccessibilityService
import com.focusguard.ui.AppSelectionActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.Executor

/** The three faults found by running 1.2 on an Android 16 emulator. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeviceRunFixesTest {
    private lateinit var database: AppDatabase
    private val state get() = FocusState.get(app)
    private var windowReads = 0
    private var front: String? = null

    @Before fun setUp() {
        database = freshDatabase()
        state.setProtection(false)
        advance(1)
    }

    // --- the app list ---

    private fun install(name: String, launcher: Boolean = true, flags: Int = ApplicationInfo.FLAG_SYSTEM) {
        val pm = shadowOf(app.packageManager)
        pm.installPackage(PackageInfo().apply {
            packageName = name
            applicationInfo = ApplicationInfo().also {
                it.packageName = name
                it.flags = flags
                it.name = name
            }
        })
        if (launcher) {
            val activity = ComponentName(name, "$name.Main")
            pm.addActivityIfNotPresent(activity)
            pm.addIntentFilterForActivity(activity, IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            })
        }
    }

    private fun listed(): List<String> {
        val screen = Robolectric.buildActivity(AppSelectionActivity::class.java).create().get()
        @Suppress("UNCHECKED_CAST")
        val apps = screen.javaClass.getDeclaredMethod("getInstalledApps")
            .apply { isAccessible = true }.invoke(screen) as List<InstalledApp>
        return apps.map { it.packageName }
    }

    @Test fun preinstalledAppsWithAnIconAreListed() {
        install("com.google.android.youtube")
        install("com.google.android.googlequicksearchbox")
        install("com.google.android.webview", launcher = false)
        val names = listed()
        assertTrue(names.toString(), "com.google.android.youtube" in names)
        assertTrue("com.google.android.googlequicksearchbox" in names)
        assertFalse("com.google.android.webview" in names)
    }

    @Test fun aBlockedAppWithoutAnIconStaysListed() {
        install("com.hidden", launcher = false)
        database.addBlockedApp("com.hidden")
        assertTrue("com.hidden" in listed())
    }

    @Test fun appsThatCannotBeBlockedAreLeftOutAndBlockAllSparesThem() {
        listOf("com.android.settings", "com.google.android.dialer",
            "com.google.android.apps.safetyhub", "com.android.camera2").forEach { install(it) }
        install("com.video")
        assertEquals(listOf("com.video"), listed())
        state.startFocus()
        database.setBlockedApps(setOf("com.android.settings", "com.google.android.apps.safetyhub"))
        assertFalse(Blocker.mustBlock(app, state, "com.android.settings"))
        assertFalse(Blocker.mustBlock(app, state, "com.google.android.apps.safetyhub"))
    }

    // --- blocking without waiting for the window ---

    private fun service(executor: Executor = Executor { it.run() }): FocusGuardAccessibilityService {
        val service = Robolectric.buildService(FocusGuardAccessibilityService::class.java).create().get()
        service.queryExecutor = executor
        service.readActivePackage = { windowReads++; front }
        return service
    }

    private fun FocusGuardAccessibilityService.event(
        name: String, className: String = "$name.Main", age: Long = 0
    ) {
        @Suppress("DEPRECATION")
        val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        event.packageName = name
        event.className = className
        event.eventTime = SystemClock.uptimeMillis() - age
        onAccessibilityEvent(event)
    }

    private fun homes(service: FocusGuardAccessibilityService) =
        shadowOf(service).globalActionsPerformed.count { it == GLOBAL_ACTION_HOME }

    private fun focusOnBadApp() {
        install("com.bad", flags = 0)
        install("com.launcher", flags = 0)
        database.addBlockedApp("com.bad")
        state.startFocus()
    }

    @Test fun anActivityEventBlocksWithoutReadingTheWindow() {
        focusOnBadApp()
        val service = service()
        service.event("com.bad")
        assertEquals(1, homes(service))
        assertEquals(0, windowReads)
    }

    @Test fun aDialogOrOverlayEventAsksTheWindowFirst() {
        focusOnBadApp()
        val service = service()
        front = "com.launcher"
        service.event("com.bad", "android.app.Dialog")
        service.event("com.bad", "android.widget.FrameLayout")
        idle(400)
        assertEquals(0, homes(service))
        assertTrue(windowReads > 0)
    }

    @Test fun aLateEventAfterLeavingDoesNotSendHome() {
        focusOnBadApp()
        val service = service()
        front = "com.launcher"
        service.event("com.bad", age = 3000)
        service.event("com.launcher")
        service.event("com.bad", age = 500) // older than the launcher's event
        idle(400)
        assertEquals(0, homes(service))
    }

    @Test fun aWindowAnswerOvertakenByANewerActivityIsDropped() {
        focusOnBadApp()
        val waiting = mutableListOf<Runnable>()
        val service = service(Executor { waiting.add(it) })
        front = "com.bad"
        service.event("com.bad", "android.app.Dialog") // the window is slow to answer
        service.event("com.launcher")
        waiting.forEach { it.run() }
        assertEquals(0, homes(service))
    }

    private fun startNight() {
        state.setNightSchedule(minuteFromNow(-60), minuteFromNow(60))
        state.setNightEnabled(true)
        while (shadowOf(app).nextStartedActivity != null) Unit
    }

    private fun nightScreenStarted() =
        shadowOf(app).nextStartedActivity?.component?.className == NightLockActivity::class.java.name

    @Test fun nightLockActsOnAnActivityEventWithoutReadingTheWindow() {
        install("com.game", flags = 0)
        startNight()
        service().event("com.game")
        assertTrue(nightScreenStarted())
        assertEquals(0, windowReads)
    }

    @Test fun nightLockStillYieldsToCallsAndAlarmsOnTheFastPath() {
        install("com.game", flags = 0)
        startNight()
        app.getSystemService(android.media.AudioManager::class.java).mode =
            android.media.AudioManager.MODE_IN_CALL
        service().event("com.game")
        assertFalse(nightScreenStarted())
    }

    // --- the status line ---

    @Test fun theMainScreenNoticesTheServiceBeingEnabled() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val status = controller.get().findViewById<TextView>(R.id.tvStatus)
        grantRequiredPermissions()
        val uri: Uri = Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        app.contentResolver.notifyChange(uri, null)
        idle(1000)
        assertFalse(status.text.toString(), "needed" in status.text)

        assertTrue(shadowOf(app.contentResolver).getContentObservers(uri).isNotEmpty())
        controller.pause().stop()
        assertTrue(shadowOf(app.contentResolver).getContentObservers(uri).isEmpty())
    }
}

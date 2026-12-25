package com.focusguard

import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
import android.content.Intent
import android.widget.FrameLayout
import android.widget.TextView
import com.focusguard.data.AppDatabase
import com.focusguard.focus.FocusState
import com.focusguard.focus.ScreenInfo
import com.focusguard.service.FocusGuardAccessibilityService
import com.focusguard.ui.AppSelectionActivity
import com.focusguard.widget.FocusWidget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The ways round a lock that are meant to be closed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EscapesTest {
    private lateinit var database: AppDatabase
    private val state get() = FocusState.get(app)

    @Before fun setUp() {
        database = freshDatabase()
        database.addBlockedApp("com.bad")
        state.setProtection(false)
    }

    private fun tapWidget() =
        FocusWidget().onReceive(app, Intent(app, FocusWidget::class.java).setAction(FocusWidget.ACTION_START_FOCUS))

    @Test fun widgetStartsFocusButNeverStopsIt() {
        grantRequiredPermissions()
        tapWidget()
        val end = state.focusEndsAt()
        assertTrue(end != null)
        tapWidget()
        assertEquals(end, state.focusEndsAt())
        // The action the old widget used to stop with does nothing.
        FocusWidget().onReceive(app, Intent(app, FocusWidget::class.java).setAction("com.focusguard.TOGGLE_FOCUS"))
        assertEquals(end, state.focusEndsAt())
    }

    @Test fun widgetWillNotStartWithoutPermissions() {
        tapWidget()
        assertNull(state.focusEndsAt())
    }

    @Test fun widgetShowsTheLocksThatAreOn() {
        state.startSession(25)
        state.setNightSchedule(minuteFromNow(-60), minuteFromNow(60))
        state.setNightEnabled(true)
        state.startOverride()
        val id = shadowOf(android.appwidget.AppWidgetManager.getInstance(app))
            .createWidget(FocusWidget::class.java, R.layout.widget_focus)
        FocusWidget.refresh(app)
        val view = shadowOf(android.appwidget.AppWidgetManager.getInstance(app)).getViewFor(id)
        val text = view.findViewById<TextView>(R.id.widgetStatus).text.toString()
        assertTrue(text, "Session until" in text && "Night Lock until" in text && "Paused until" in text)
        assertEquals("Open", view.findViewById<TextView>(R.id.widgetButton).text.toString())
    }

    private fun assertAppsOnlyGrow() {
        database.removeBlockedApp("com.bad")
        database.setBlockedApps(emptySet())
        assertTrue("com.bad" in database.getBlockedApps())
        database.addBlockedApp("com.worse")
        assertTrue("com.worse" in database.getBlockedApps())
    }

    @Test fun appsCannotBeRemovedDuringFocusOrItsEmergencyPause() {
        state.startFocus()
        assertAppsOnlyGrow()
        state.startOverride()
        assertAppsOnlyGrow()
    }

    @Test fun appsCannotBeRemovedDuringASessionOrNightLock() {
        state.startSession(10)
        assertAppsOnlyGrow()
        state.stopSession()
        state.setNightSchedule(minuteFromNow(-60), minuteFromNow(60))
        state.setNightEnabled(true)
        assertAppsOnlyGrow()
    }

    @Test fun aStaleAppListScreenCannotUnblockEither() {
        val screen = Robolectric.buildActivity(AppSelectionActivity::class.java).setup().get()
        state.startFocus() // after the screen was opened
        screen.javaClass.getDeclaredMethod("selectNoApps").apply { isAccessible = true }.invoke(screen)
        assertTrue("com.bad" in database.getBlockedApps())
    }

    @Test fun appsCanBeRemovedOnceNothingIsLocked() {
        state.startSession(10)
        advance(11)
        database.removeBlockedApp("com.bad")
        assertFalse("com.bad" in database.getBlockedApps())
    }

    private fun serviceShowing(vararg texts: String): FocusGuardAccessibilityService {
        val service = Robolectric.buildService(FocusGuardAccessibilityService::class.java).create().get()
            .also { it.queryExecutor = java.util.concurrent.Executor { task -> task.run() } }
        service.readScreen = { name, _ -> ScreenInfo(name, "com.android.settings.SubSettings", texts.toList()) }
        return service
    }

    private val ourPage get() = app.getString(R.string.accessibility_service_description)

    @Test fun protectionSendsHomeFromOurOwnPagesEvenDuringAnOverride() {
        state.setProtection(true)
        state.startFocus()
        state.startOverride()
        val service = serviceShowing("FocusGuard", ourPage)
        service.open("com.android.settings", "com.android.settings.SubSettings")
        assertEquals(listOf(GLOBAL_ACTION_HOME), shadowOf(service).globalActionsPerformed)
    }

    @Test fun otherSettingsPagesStayUsable() {
        state.setProtection(true)
        state.startFocus()
        val service = serviceShowing("Accessibility", "TalkBack", "FocusGuard")
        service.open("com.android.settings")
        assertTrue(shadowOf(service).globalActionsPerformed.isEmpty())
    }

    @Test fun protectionIsOnlyForLocksAndOnlyIfChosen() {
        val service = serviceShowing("FocusGuard", ourPage)
        state.setProtection(true)
        service.open("com.android.settings")
        state.setProtection(false)
        state.startFocus()
        service.open("com.android.settings")
        assertTrue(shadowOf(service).globalActionsPerformed.isEmpty())
    }

    @Test fun protectionCannotBeTurnedOffDuringALock() {
        state.setProtection(true)
        state.startSession(10)
        assertFalse(state.setProtection(false))
        assertTrue(state.protectionEnabled)
        advance(11)
        assertTrue(state.setProtection(false))
    }
}

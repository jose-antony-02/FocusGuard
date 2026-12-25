package com.focusguard

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import com.focusguard.data.AppDatabase
import com.focusguard.focus.NightGuard
import com.focusguard.focus.NightScreens
import com.focusguard.focus.TimeSource
import com.focusguard.service.FocusGuardAccessibilityService
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

val app: android.app.Application get() = RuntimeEnvironment.getApplication()

/** A clean database singleton and night state for each test. */
fun freshDatabase(): AppDatabase {
    AppDatabase::class.java.getDeclaredField("instance").apply { isAccessible = true; set(null, null) }
    NightGuard.shared = NightGuard()
    NightScreens.visible = 0
    return AppDatabase.getInstance(app)
}

fun FocusGuardAccessibilityService.open(packageName: String, className: String? = null) {
    @Suppress("DEPRECATION")
    val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
    event.packageName = packageName
    event.className = className
    onAccessibilityEvent(event)
}

/** Moves both the clock the app reads and any posted work. */
fun advance(minutes: Long) {
    ShadowSystemClock.advanceBy(Duration.ofMinutes(minutes))
}

fun idle(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

/** Minute of the day [offset] minutes from the app's idea of now. */
fun minuteFromNow(offset: Int): Int {
    val time = Instant.ofEpochMilli(TimeSource.System.now()).atZone(ZoneId.systemDefault()).toLocalTime()
    return Math.floorMod(time.hour * 60 + time.minute + offset, 1440)
}

fun grantRequiredPermissions() {
    val admin = ComponentName(app, AdminReceiver::class.java)
    shadowOf(app.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager)
        .setActiveAdmin(admin)
    val info = AccessibilityServiceInfo()
    val resolve = ResolveInfo().apply {
        serviceInfo = ServiceInfo().apply { packageName = app.packageName }
    }
    AccessibilityServiceInfo::class.java.getDeclaredField("mResolveInfo")
        .apply { isAccessible = true; set(info, resolve) }
    shadowOf(app.getSystemService(AccessibilityManager::class.java))
        .setEnabledAccessibilityServiceList(listOf(info))
}

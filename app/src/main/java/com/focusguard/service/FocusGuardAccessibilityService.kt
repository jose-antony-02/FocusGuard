package com.focusguard.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.focusguard.NightLockActivity
import com.focusguard.focus.Blocker
import com.focusguard.focus.DeviceSignals
import com.focusguard.focus.FocusState
import com.focusguard.focus.NightAction
import com.focusguard.focus.NightGuard
import com.focusguard.focus.NightRules
import com.focusguard.focus.NightScreens
import com.focusguard.focus.ScreenInfo
import com.focusguard.focus.TamperRules

class FocusGuardAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())

    /**
     * Events alone miss some cases: a lock or the end of an override while a
     * blocked app is already open. So also look at the active window regularly.
     */
    private val tick = object : Runnable {
        override fun run() {
            watchAlarms()
            if (getSystemService(PowerManager::class.java).isInteractive && isAnythingBlocking()) {
                activePackage()?.let { check(it) }
            }
            handler.postDelayed(this, TICK_MILLIS)
        }
    }

    private var screenRequested = false

    /** So that unlocking the phone brings up Night Lock at once. */
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            handler.postDelayed({ activePackage()?.let { check(it) } }, RECHECK_MILLIS)
        }
    }
    private var receiverRegistered = false

    /** Android only tells of the next alarm, so it has to be noted in advance. */
    private fun watchAlarms() {
        val state = FocusState.get(this)
        if (!state.nightEnabled && state.nightEndsAt() == null) return
        NightGuard.shared.failOpen(SystemClock.elapsedRealtime(), ::logFailure) {
            DeviceSignals.alarmRinging(this)
        }
    }

    private fun isAnythingBlocking(): Boolean {
        val state = FocusState.get(this)
        return state.isBlockingNow() || state.isNightBlockingNow() || state.isProtectingNow()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInfo = serviceInfo.apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            packageNames = null // Monitor all packages
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            notificationTimeout = 100
            flags = AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        }
        isConnected = true
        instance = this
        if (!receiverRegistered) {
            ContextCompat.registerReceiver(
                this, unlockReceiver, IntentFilter(Intent.ACTION_USER_PRESENT),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiverRegistered = true
        }
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val packageName = event.packageName?.toString() ?: return
        if (Blocker.isTransient(this, packageName)) return
        // Remember the activity, not the dialogs and views inside it.
        event.className?.toString()
            ?.takeIf { !it.startsWith("android.") }
            ?.let { activityClass = packageName to it }

        val active = activePackage()
        if (active != null && active != packageName) {
            // Either a late event from an app already left, or the active window
            // has not caught up yet. Look again shortly.
            handler.postDelayed({ if (activePackage() == packageName) check(packageName) }, RECHECK_MILLIS)
            return
        }
        check(packageName)
    }

    private fun check(packageName: String) {
        if (Blocker.isTransient(this, packageName)) return
        val state = FocusState.get(this)
        if (checkNight(state, packageName)) return
        if (checkTamper(state, packageName)) return
        if (Blocker.mustBlock(this, state, packageName)) {
            Blocker.block(this, packageName) { performGlobalAction(GLOBAL_ACTION_HOME) }
        } else {
            Blocker.userIsElsewhere()
        }
    }

    private var activityClass = "" to ""
    private var lastGuardedAt = -GUARD_COOLDOWN_MILLIS

    /** Sends the user Home from a page that would switch FocusGuard off. */
    private fun checkTamper(state: FocusState, packageName: String): Boolean {
        if (!TamperRules.isCandidate(packageName) || !state.isProtectingNow()) return false
        val screen = readScreen(packageName) ?: return false
        if (!TamperRules.disablesUs(screen, ScreenReader.identity(this))) return false

        val now = SystemClock.elapsedRealtime()
        if (now - lastGuardedAt >= GUARD_COOLDOWN_MILLIS) {
            lastGuardedAt = now
            performGlobalAction(GLOBAL_ACTION_HOME)
            Toast.makeText(this, "FocusGuard is protected until the lock ends", Toast.LENGTH_LONG).show()
        }
        return true
    }

    /** Replaceable in tests, which cannot build a window's contents. */
    internal var readScreen: (String) -> ScreenInfo? = { packageName ->
        rootInActiveWindow?.takeIf { it.packageName?.toString() == packageName }?.let { root ->
            val className = activityClass.second.takeIf { activityClass.first == packageName }.orEmpty()
            ScreenInfo(packageName, className, ScreenReader.texts(root))
        }
    }

    /** True when Night Lock has dealt with this app and app blocking must not. */
    private fun checkNight(state: FocusState, packageName: String): Boolean {
        val guard = NightGuard.shared
        val now = SystemClock.elapsedRealtime()
        if (!state.isNightBlockingNow() || guard.isSuspended(now)) return false
        return guard.failOpen(now, ::logFailure) {
            val apps = DeviceSignals.apps(this)
            val situation = DeviceSignals.situation(this, state, packageName)
            if (NightRules.decide(situation, apps) == NightAction.SHOW_SCREEN) {
                showNightScreen(packageName)
                true
            } else {
                // Calling must stay possible even if the dialer is on the block list.
                packageName in apps.alwaysAllowed
            }
        }
    }

    private fun showNightScreen(over: String, isRetry: Boolean = false) {
        if (screenRequested) return
        screenRequested = true
        val shownBefore = NightScreens.shown
        // Opened straight over the app: pressing Home first would block the launch.
        startActivity(
            Intent(this, NightLockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
        handler.postDelayed({ verifyNightScreen(over, shownBefore, isRetry) }, SCREEN_CHECK_MILLIS)
    }

    /**
     * A launch can be refused just after the user presses Home, so try twice
     * before treating the screen as one that cannot be shown.
     */
    private fun verifyNightScreen(over: String, shownBefore: Int, wasRetry: Boolean) {
        screenRequested = false
        val guard = NightGuard.shared
        val now = SystemClock.elapsedRealtime()
        if (guard.isSuspended(now)) return
        guard.failOpen(now, ::logFailure) {
            val situation = DeviceSignals.situation(this, FocusState.get(this), activePackage() ?: over)
            if (NightRules.decide(situation, DeviceSignals.apps(this)) == NightAction.SHOW_SCREEN) {
                val appearedAndWasLeft = NightScreens.shown != shownBefore
                if (appearedAndWasLeft || !wasRetry) {
                    showNightScreen(over, isRetry = !appearedAndWasLeft)
                } else if (guard.screenFailed(now) == NightAction.LOCK) {
                    lockPhone(this)
                }
            }
            true
        }
    }

    private fun logFailure(error: RuntimeException) {
        Log.e(TAG, "Night Lock suspended after an error", error)
    }

    private fun activePackage(): String? = rootInActiveWindow?.packageName?.toString()

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        stopWatching()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stopWatching()
        super.onDestroy()
    }

    private fun stopWatching() {
        isConnected = false
        instance = null
        screenRequested = false
        if (receiverRegistered) {
            unregisterReceiver(unlockReceiver)
            receiverRegistered = false
        }
        handler.removeCallbacksAndMessages(null)
    }

    companion object {
        private const val TICK_MILLIS = 1000L
        private const val RECHECK_MILLIS = 300L
        private const val SCREEN_CHECK_MILLIS = 1500L
        private const val GUARD_COOLDOWN_MILLIS = 1000L
        private const val TAG = "FocusGuardAccessibility"

        private var instance: FocusGuardAccessibilityService? = null

        /**
         * Turns the screen off and locks. The accessibility action keeps
         * fingerprint unlock; device admin is the fallback before Android 9.
         */
        fun lockPhone(context: Context) {
            val service = instance
            val locked = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && service != null &&
                service.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            if (!locked && DeviceSignals.isAdmin(context)) {
                context.getSystemService(DevicePolicyManager::class.java).lockNow()
            }
        }

        /** True while the system has this service running in our process. */
        var isConnected = false
            private set

        fun isEnabled(context: Context): Boolean {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager
            val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            return enabledServices.any { it.resolveInfo.serviceInfo.packageName == context.packageName }
        }
    }
}

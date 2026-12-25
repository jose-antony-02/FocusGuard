package com.focusguard.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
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
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class FocusGuardAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())

    /**
     * Asking for the active window waits on the front app's own UI thread, for up
     * to 5 seconds, so it is done away from the main thread.
     */
    internal var queryExecutor: Executor = Executors.newSingleThreadExecutor()

    /** The package of the active window. Replaceable in tests. */
    internal var readActivePackage: () -> String? =
        { rootInActiveWindow?.packageName?.toString() }

    /** Counts activity openings, to drop window answers that one has overtaken. */
    private var activityOpenings = 0
    private var latestActivity: String? = null
    private var lastOpenedAt = 0L
    private var tickQueryPending = false
    private var screenReadPending = false
    private var destroyed = false
    private val activities = HashMap<ComponentName, Boolean>()

    /**
     * Events alone miss some cases: a lock or the end of an override while a
     * blocked app is already open. So also look at the active window regularly.
     */
    private val tick = object : Runnable {
        override fun run() {
            watchAlarms()
            if (!tickQueryPending &&
                getSystemService(PowerManager::class.java).isInteractive && isAnythingBlocking()
            ) {
                tickQueryPending = true
                withActivePackage { active ->
                    tickQueryPending = false
                    active?.let { check(it) }
                }
            }
            handler.postDelayed(this, TICK_MILLIS)
        }
    }

    /** Reads the active window in the background and answers on the main thread. */
    private fun withActivePackage(evenIfOvertaken: Boolean = false, then: (String?) -> Unit) {
        val openings = activityOpenings
        queryExecutor.execute {
            val active = try {
                readActivePackage()
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not read the active window", e)
                null
            }
            onMain {
                // Something newer has opened since: the answer is out of date.
                when {
                    openings == activityOpenings -> then(active)
                    evenIfOvertaken -> then(null)
                    else -> tickQueryPending = false
                }
            }
        }
    }

    private fun onMain(action: () -> Unit) {
        if (Looper.myLooper() == handler.looper) action()
        else handler.post { if (!destroyed) action() }
    }

    private var screenRequested = false

    /** So that unlocking the phone brings up Night Lock at once. */
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            handler.postDelayed({ withActivePackage { active -> active?.let { check(it) } } }, RECHECK_MILLIS)
        }
    }
    private var receiverRegistered = false

    /** Android only tells of the next alarm, so it has to be noted in advance. */
    private fun watchAlarms() {
        val state = FocusState.get(this)
        if (!state.nightEnabled && state.nightEndsAt() == null && !state.isBlockingNow()) return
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
        val className = event.className?.toString()
        // Remember the activity, not the dialogs and views inside it.
        className?.takeIf { !it.startsWith("android.") }
            ?.let { activityClass = packageName to it }

        // An activity that has just opened says by itself what is in front.
        val fresh = SystemClock.uptimeMillis() - event.eventTime <= FRESH_EVENT_MILLIS &&
            event.eventTime >= lastOpenedAt
        if (fresh && className != null && isActivity(packageName, className)) {
            activityOpenings++
            lastOpenedAt = event.eventTime
            latestActivity = packageName
            check(packageName)
            return
        }

        // A dialog, popup, overlay or late event: ask what is really in front.
        withActivePackage { active ->
            if (active == null || active == packageName) {
                check(packageName)
            } else {
                // Either an app already left, or the window has not caught up yet.
                handler.postDelayed(
                    { withActivePackage { if (it == packageName) check(packageName) } },
                    RECHECK_MILLIS
                )
            }
        }
    }

    private fun isActivity(packageName: String, className: String): Boolean {
        if (activities.size > MAX_CACHED_ACTIVITIES) activities.clear()
        return activities.getOrPut(ComponentName(packageName, className)) {
            try {
                packageManager.getActivityInfo(ComponentName(packageName, className), 0)
                true
            } catch (e: PackageManager.NameNotFoundException) {
                false
            }
        }
    }

    private fun check(packageName: String) {
        if (Blocker.isTransient(this, packageName)) return
        val state = FocusState.get(this)
        if (checkNight(state, packageName)) return
        checkTamper(state, packageName)
        if (Blocker.mustBlock(this, state, packageName)) {
            Blocker.block(this, packageName) { performGlobalAction(GLOBAL_ACTION_HOME) }
        } else {
            Blocker.userIsElsewhere()
        }
    }

    private var activityClass = "" to ""
    private var lastGuardedAt = -GUARD_COOLDOWN_MILLIS

    /** Sends the user Home from a page that would switch FocusGuard off. */
    private fun checkTamper(state: FocusState, packageName: String) {
        if (!TamperRules.isCandidate(packageName) || !state.isProtectingNow()) return
        val className = activityClass.second.takeIf { activityClass.first == packageName }.orEmpty()
        // Reading the page asks Settings for each node, so not on the main thread.
        if (screenReadPending) return
        screenReadPending = true
        queryExecutor.execute {
            val guarded = try {
                readScreen(packageName, className)
                    ?.let { TamperRules.disablesUs(it, ScreenReader.identity(this)) } == true
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not read the page", e)
                false
            }
            onMain {
                screenReadPending = false
                if (guarded) leaveGuardedPage(state)
            }
        }
    }

    private fun leaveGuardedPage(state: FocusState) {
        val now = SystemClock.elapsedRealtime()
        if (!state.isProtectingNow() || now - lastGuardedAt < GUARD_COOLDOWN_MILLIS) return
        lastGuardedAt = now
        performGlobalAction(GLOBAL_ACTION_HOME)
        Toast.makeText(this, "FocusGuard is protected until the lock ends", Toast.LENGTH_LONG).show()
    }

    /** Replaceable in tests, which cannot build a window's contents. */
    internal var readScreen: (String, String) -> ScreenInfo? = { packageName, className ->
        rootInActiveWindow?.takeIf { it.packageName?.toString() == packageName }?.let { root ->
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
        withActivePackage(evenIfOvertaken = true) { active ->
            screenRequested = false
            val guard = NightGuard.shared
            val now = SystemClock.elapsedRealtime()
            if (guard.isSuspended(now)) return@withActivePackage
            guard.failOpen(now, ::logFailure) {
                // Overtaken or unreadable: judge the newest activity, else the one covered.
                val front = active ?: latestActivity ?: over
                val situation = DeviceSignals.situation(this, FocusState.get(this), front)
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
    }

    private fun logFailure(error: RuntimeException) {
        Log.e(TAG, "Night Lock suspended after an error", error)
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        stopWatching()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stopWatching()
        destroyed = true
        (queryExecutor as? ExecutorService)?.shutdown()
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
        tickQueryPending = false
        screenReadPending = false
        handler.removeCallbacksAndMessages(null)
    }

    companion object {
        private const val TICK_MILLIS = 1000L
        private const val RECHECK_MILLIS = 300L
        private const val FRESH_EVENT_MILLIS = 1000L
        private const val MAX_CACHED_ACTIVITIES = 500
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

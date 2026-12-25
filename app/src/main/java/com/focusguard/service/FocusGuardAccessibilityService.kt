package com.focusguard.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import com.focusguard.focus.Blocker
import com.focusguard.focus.FocusState

class FocusGuardAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())

    /**
     * Events alone miss some cases: a lock or the end of an override while a
     * blocked app is already open. So also look at the active window regularly.
     */
    private val tick = object : Runnable {
        override fun run() {
            if (getSystemService(PowerManager::class.java).isInteractive &&
                FocusState.get(this@FocusGuardAccessibilityService).isBlockingNow()
            ) {
                activePackage()?.let { check(it) }
            }
            handler.postDelayed(this, TICK_MILLIS)
        }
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
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val packageName = event.packageName?.toString() ?: return
        if (Blocker.isTransient(this, packageName)) return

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
        if (Blocker.mustBlock(this, FocusState.get(this), packageName)) {
            Blocker.block(this, packageName) { performGlobalAction(GLOBAL_ACTION_HOME) }
        } else {
            Blocker.userIsElsewhere()
        }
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
        handler.removeCallbacksAndMessages(null)
    }

    companion object {
        private const val TICK_MILLIS = 1000L
        private const val RECHECK_MILLIS = 300L

        /** True while the system has this service running in our process. */
        var isConnected = false
            private set

        fun isEnabled(context: android.content.Context): Boolean {
            val am = context.getSystemService(ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager
            val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            return enabledServices.any { it.resolveInfo.serviceInfo.packageName == context.packageName }
        }
    }
}

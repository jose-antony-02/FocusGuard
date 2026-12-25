package com.focusguard.ui

import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityManager

/**
 * Tells a visible screen when accessibility services are switched on or off.
 * The manager's own listener only fires for the first and last service before
 * Android 13, so the list in secure settings is watched too.
 */
class AccessibilityWatch(private val context: Context, private val onChange: () -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = Runnable { onChange() }

    /** The manager can lag a moment behind the setting, so look twice. */
    private fun changed() {
        handler.removeCallbacks(refresh)
        handler.post(refresh)
        handler.postDelayed(refresh, SETTLE_MILLIS)
    }

    private val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) = changed()
    }
    private val stateListener = AccessibilityManager.AccessibilityStateChangeListener { changed() }
    private var servicesListener: Any? = null

    fun start() {
        val manager = context.getSystemService(AccessibilityManager::class.java)
        manager.addAccessibilityStateChangeListener(stateListener)
        context.contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), false, observer
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val listener = AccessibilityManager.AccessibilityServicesStateChangeListener { changed() }
            manager.addAccessibilityServicesStateChangeListener(listener)
            servicesListener = listener
        }
    }

    fun stop() {
        val manager = context.getSystemService(AccessibilityManager::class.java)
        manager.removeAccessibilityStateChangeListener(stateListener)
        context.contentResolver.unregisterContentObserver(observer)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            (servicesListener as? AccessibilityManager.AccessibilityServicesStateChangeListener)
                ?.let { manager.removeAccessibilityServicesStateChangeListener(it) }
        }
        servicesListener = null
        handler.removeCallbacks(refresh)
    }

    private companion object {
        const val SETTLE_MILLIS = 500L
    }
}

package com.focusguard.focus

import android.content.Context
import android.content.Intent
import android.util.Log
import com.focusguard.AppMonitorService
import com.focusguard.widget.FocusWidget

/** Brings alarms, the monitor service and the widget in line with [FocusState]. */
object FocusController {
    fun refresh(context: Context, state: FocusState = FocusState.get(context)) {
        state.reconcile()
        FocusAlarms.sync(context, state)
        val monitor = Intent(context, AppMonitorService::class.java)
        if (!state.isLocked()) {
            context.stopService(monitor)
        } else if (AppMonitorService.hasUsageAccess(context)) {
            // Without usage access the service can do nothing but flash a notification.
            try {
                context.startForegroundService(monitor)
            } catch (e: IllegalStateException) {
                // Background start refused. The accessibility service still blocks.
                Log.w("FocusController", "Monitor service not started", e)
            }
        }
        FocusWidget.refresh(context)
    }
}

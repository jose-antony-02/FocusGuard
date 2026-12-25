package com.focusguard.focus

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.focusguard.ResetReceiver
import com.focusguard.service.ReminderReceiver

/**
 * Alarms only tidy up and refresh the UI: [FocusState] is already correct
 * from the time alone if one is late or never arrives.
 */
object FocusAlarms {
    private const val REQUEST_CHANGE = 0
    private const val REQUEST_ENDING_SOON = 1
    private const val ENDING_SOON_MILLIS = 10 * 60_000L

    fun sync(context: Context, state: FocusState, now: Long = System.currentTimeMillis()) {
        val change = Intent(context, ResetReceiver::class.java)
        set(context, REQUEST_CHANGE, change, state.nextChangeAt())

        val reminder = Intent(context, ReminderReceiver::class.java)
            .putExtra("reminder_type", "focus_ending")
        val remindAt = state.focusEndsAt()?.minus(ENDING_SOON_MILLIS)?.takeIf { it > now }
        set(context, REQUEST_ENDING_SOON, reminder, remindAt)
    }

    private fun set(context: Context, request: Int, intent: Intent, at: Long?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = PendingIntent.getBroadcast(
            context, request, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (at == null) {
            alarms.cancel(pending)
            return
        }
        // Exact alarms can be revoked on Android 12; an inexact one still tidies up.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }
}

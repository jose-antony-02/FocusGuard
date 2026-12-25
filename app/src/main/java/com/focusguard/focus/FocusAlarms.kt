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
    private const val REQUEST_NIGHT_SOON = 2
    const val SOON_MILLIS = 10 * 60_000L

    fun sync(context: Context, state: FocusState) {
        val now = state.now()
        val change = Intent(context, ResetReceiver::class.java)
        set(context, REQUEST_CHANGE, change, onWallClock(state.nextChangeAt(), now))

        val ending = state.focusEndsAt()?.minus(SOON_MILLIS)?.takeIf { it > now }
        set(context, REQUEST_ENDING_SOON, reminder(context, ReminderReceiver.FOCUS_ENDING), onWallClock(ending, now))

        val starting = state.nextNightStart()?.minus(SOON_MILLIS)?.takeIf { it > now }
        set(context, REQUEST_NIGHT_SOON, reminder(context, ReminderReceiver.NIGHT_STARTING), onWallClock(starting, now))
    }

    private fun reminder(context: Context, type: String) =
        Intent(context, ReminderReceiver::class.java).putExtra(ReminderReceiver.TYPE, type)

    /** Alarms run on the phone's clock, which may differ from [FocusState.now]. */
    private fun onWallClock(at: Long?, now: Long): Long? =
        at?.let { System.currentTimeMillis() + (it - now) }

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

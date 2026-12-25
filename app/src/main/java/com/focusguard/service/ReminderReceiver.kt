package com.focusguard.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.focusguard.focus.FocusAlarms
import com.focusguard.focus.FocusState

/** Shows a reminder, after checking that it is still true. */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val state = FocusState.get(context)
        val helper = NotificationHelper(context)
        // Allow for an alarm that Android delivers a little late or early.
        val window = 0L..FocusAlarms.SOON_MILLIS + 60_000L
        when (intent.getStringExtra(TYPE)) {
            FOCUS_ENDING -> state.focusEndsAt()
                ?.takeIf { it - state.now() in window }
                ?.let { helper.showFocusEndingSoonNotification() }
            NIGHT_STARTING -> state.nextNightStart()
                ?.takeIf { it - state.now() in window }
                ?.let { helper.showNightStartingSoonNotification() }
        }
    }

    companion object {
        const val TYPE = "reminder_type"
        const val FOCUS_ENDING = "focus_ending"
        const val NIGHT_STARTING = "night_starting"
    }
}

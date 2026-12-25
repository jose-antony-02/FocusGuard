package com.focusguard.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.focusguard.data.AppDatabase

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val notificationHelper = NotificationHelper(context)
        val type = intent.getStringExtra("reminder_type")

        when (type) {
            "focus_starting" -> {
                val minutes = intent.getIntExtra("minutes_until", 10)
                notificationHelper.showFocusStartingReminder(minutes)
            }
            "focus_ending" -> {
                notificationHelper.showFocusEndingSoonNotification()
            }
        }
    }
}

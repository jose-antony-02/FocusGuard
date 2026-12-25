package com.focusguard.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.focusguard.AppMonitorService
import com.focusguard.MainActivity
import com.focusguard.R
import com.focusguard.data.AppDatabase

class FocusWidget : AppWidgetProvider() {

    companion object {
        const val ACTION_TOGGLE_FOCUS = "com.focusguard.TOGGLE_FOCUS"
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)

        if (intent.action == ACTION_TOGGLE_FOCUS) {
            val database = AppDatabase.getInstance(context)
            val prefs = context.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE)
            val isActive = prefs.getBoolean(MainActivity.KEY_RESTRICTION_ACTIVE, false)

            if (isActive) {
                // Stop focus mode
                prefs.edit().putBoolean(MainActivity.KEY_RESTRICTION_ACTIVE, false).apply()
                context.stopService(Intent(context, AppMonitorService::class.java))
            } else {
                // Start focus mode
                prefs.edit().putBoolean(MainActivity.KEY_RESTRICTION_ACTIVE, true).apply()
                context.startForegroundService(Intent(context, AppMonitorService::class.java))
            }

            // Update widget
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val componentName = ComponentName(context, FocusWidget::class.java)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(componentName)
            onUpdate(context, appWidgetManager, appWidgetIds)
        }
    }

    private fun updateAppWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int
    ) {
        val prefs = context.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE)
        val isActive = prefs.getBoolean(MainActivity.KEY_RESTRICTION_ACTIVE, false)

        val views = RemoteViews(context.packageName, R.layout.widget_focus)

        // Update UI based on state
        if (isActive) {
            views.setTextViewText(R.id.widgetStatus, "Focus Mode: ON")
            views.setTextViewText(R.id.widgetButton, "Stop")
            views.setInt(R.id.widgetContainer, "setBackgroundColor",
                context.getColor(R.color.primary))
        } else {
            views.setTextViewText(R.id.widgetStatus, "Focus Mode: OFF")
            views.setTextViewText(R.id.widgetButton, "Start")
            views.setInt(R.id.widgetContainer, "setBackgroundColor",
                context.getColor(R.color.text_secondary))
        }

        // Set up click intent
        val intent = Intent(context, FocusWidget::class.java).apply {
            action = ACTION_TOGGLE_FOCUS
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widgetButton, pendingIntent)
        views.setOnClickPendingIntent(R.id.widgetContainer, pendingIntent)

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }
}

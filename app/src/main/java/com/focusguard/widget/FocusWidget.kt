package com.focusguard.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.focusguard.R
import com.focusguard.focus.FocusController
import com.focusguard.focus.FocusState

class FocusWidget : AppWidgetProvider() {

    companion object {
        const val ACTION_TOGGLE_FOCUS = "com.focusguard.TOGGLE_FOCUS"

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, FocusWidget::class.java))
            if (ids.isNotEmpty()) FocusWidget().onUpdate(context, manager, ids)
        }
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
            val state = FocusState.get(context)
            if (state.focusEndsAt() != null) state.stopFocus() else state.startFocus()
            FocusController.refresh(context, state)
        }
    }

    private fun updateAppWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int
    ) {
        val state = FocusState.get(context)
        val isActive = state.focusEndsAt() != null
        val night = if (state.nightEndsAt() != null) "\nNight Lock active" else ""

        val views = RemoteViews(context.packageName, R.layout.widget_focus)

        // Update UI based on state
        if (isActive) {
            views.setTextViewText(R.id.widgetStatus, "Focus Mode: ON$night")
            views.setTextViewText(R.id.widgetButton, "Stop")
            views.setInt(R.id.widgetContainer, "setBackgroundColor",
                context.getColor(R.color.primary))
        } else {
            views.setTextViewText(R.id.widgetStatus, "Focus Mode: OFF$night")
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

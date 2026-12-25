package com.focusguard.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.focusguard.MainActivity
import com.focusguard.R
import com.focusguard.focus.DeviceSignals
import com.focusguard.focus.FocusController
import com.focusguard.focus.FocusState
import com.focusguard.service.FocusGuardAccessibilityService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FocusWidget : AppWidgetProvider() {

    companion object {
        const val ACTION_START_FOCUS = "com.focusguard.START_FOCUS"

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

        if (intent.action == ACTION_START_FOCUS) {
            val state = FocusState.get(context)
            // Checked again here: permissions may have gone since the widget was drawn.
            if (state.focusEndsAt() == null && canStart(context, state)) {
                state.startFocus()
            }
            FocusController.refresh(context, state)
        }
    }

    private fun canStart(context: Context, state: FocusState): Boolean =
        state.protectionAsked &&
            DeviceSignals.isAdmin(context) &&
            FocusGuardAccessibilityService.isEnabled(context)

    private fun clockTime(at: Long): String =
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(at))

    private fun updateAppWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int
    ) {
        val state = FocusState.get(context)
        val focusEnd = state.focusEndsAt()
        val lines = listOfNotNull(
            focusEnd?.let { "Focus Mode until ${clockTime(it)}" },
            state.sessionEndsAt()?.let { "Session until ${clockTime(it)}" },
            state.nightEndsAt()?.let { "Night Lock until ${clockTime(it)}" },
            state.overrideEndsAt()?.takeIf { state.isAnyLockActive() }
                ?.let { "Paused until ${clockTime(it)}" }
        )
        val startHere = focusEnd == null && state.nightEndsAt() == null && canStart(context, state)

        val views = RemoteViews(context.packageName, R.layout.widget_focus)
        views.setTextViewText(R.id.widgetStatus, lines.joinToString("\n").ifEmpty { "Focus Mode: OFF" })
        views.setTextViewText(R.id.widgetButton, if (startHere) "Start" else "Open")
        views.setInt(
            R.id.widgetContainer, "setBackgroundColor",
            context.getColor(if (state.isAnyLockActive()) R.color.primary else R.color.text_secondary)
        )

        // The widget can only ever start a lock; anything else opens the app.
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val tap = if (startHere) {
            val start = Intent(context, FocusWidget::class.java).setAction(ACTION_START_FOCUS)
            PendingIntent.getBroadcast(context, 0, start, flags)
        } else {
            PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), flags)
        }
        views.setOnClickPendingIntent(R.id.widgetButton, tap)
        views.setOnClickPendingIntent(R.id.widgetContainer, tap)

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }
}

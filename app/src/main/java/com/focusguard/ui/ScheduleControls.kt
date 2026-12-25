package com.focusguard.ui

import android.app.TimePickerDialog
import android.os.Build
import android.text.format.DateUtils
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.focusguard.focus.DeviceSignals
import com.focusguard.focus.FocusState
import com.focusguard.service.FocusGuardAccessibilityService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Changing the reset time and Night Lock, shared by the main and settings screens. */
class ScheduleControls(
    private val activity: AppCompatActivity,
    private val lockSetup: LockSetup,
    private val onChanged: () -> Unit
) {
    private val state get() = FocusState.get(activity)

    fun nightStatus(): String {
        val end = state.nightEndsAt()
        val window = "${minuteText(state.nightStartMinute)} to ${minuteText(state.nightEndMinute)}"
        return when {
            end != null -> "Active until ${clockTime(end)}"
            state.nightEnabled -> "On: every day from $window"
            else -> "Off (set to $window)"
        }
    }

    fun pickResetTime() {
        val state = state
        if (state.focusEndsAt() != null) {
            toast("Cannot change settings during focus mode!")
            return
        }
        pickMinute("Focus Mode ends at", state.resetHour * 60 + state.resetMinute) { minute ->
            state.setResetTime(minute / 60, minute % 60)
            onChanged()
            toast("Focus Mode will end at ${minuteText(minute)}")
        }
    }

    fun toggleNightLock() {
        val state = state
        if (state.nightEnabled) {
            state.setNightEnabled(false)
            onChanged()
            return
        }
        if (!permitted()) return
        val start = state.nightStartMinute
        val end = state.nightEndMinute
        val now = if (state.nightWouldBeActive(start, end)) "\n\nIT STARTS AT ONCE, because that time is now." else ""
        confirm(
            "Turn on Night Lock?",
            "Every day from ${minuteText(start)} to ${minuteText(end)} the phone is locked down.$now",
            "Turn on"
        ) {
            lockSetup.beforeLock {
                state.setNightEnabled(true)
                onChanged()
            }
        }
    }

    fun testNightLock() {
        if (!permitted()) return
        confirm(
            "Test Night Lock?",
            "The real Night Lock starts now and ends by itself after 5 minutes.",
            "Start test"
        ) {
            lockSetup.beforeLock {
                state.startNightTest()
                onChanged()
            }
        }
    }

    fun pickNightTimes() {
        val state = state
        pickMinute("Night Lock starts at", state.nightStartMinute) { start ->
            pickMinute("Night Lock ends at", state.nightEndMinute) { end -> saveNightTimes(start, end) }
        }
    }

    private fun saveNightTimes(start: Int, end: Int) {
        val state = state
        if (start == end) {
            toast("Start and end must be different")
            return
        }
        val save = {
            state.setNightSchedule(start, end)
            onChanged()
        }
        if (state.nightEnabled && state.nightWouldBeActive(start, end)) {
            confirm(
                "Start Night Lock now?",
                "Those times include the present moment, so IT STARTS AT ONCE.",
                "Save and start"
            ) { save() }
        } else {
            save()
        }
    }

    /** Night Lock needs the accessibility service, and device admin to lock before Android 9. */
    private fun permitted(): Boolean {
        if (!FocusGuardAccessibilityService.isEnabled(activity)) {
            Permissions.openAccessibility(activity)
            return false
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P && !DeviceSignals.isAdmin(activity)) {
            Permissions.requestAdmin(activity)
            return false
        }
        return true
    }

    private fun confirm(title: String, lead: String, action: String, onYes: () -> Unit) {
        AlertDialog.Builder(activity)
            .setTitle(title)
            .setMessage(lead + "\n\n" + NIGHT_LOCK_TERMS)
            .setPositiveButton(action) { _, _ -> onYes() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pickMinute(title: String, current: Int, onPicked: (Int) -> Unit) {
        TimePickerDialog(activity, { _, hour, minute -> onPicked(hour * 60 + minute) },
            current / 60, current % 60, true)
            .apply { setTitle(title) }
            .show()
    }

    private fun toast(text: String) = Toast.makeText(activity, text, Toast.LENGTH_LONG).show()

    fun minuteText(minute: Int): String =
        String.format(Locale.getDefault(), "%02d:%02d", minute / 60, minute % 60)

    fun clockTime(at: Long): String {
        val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(at))
        return if (DateUtils.isToday(at)) "$time today" else "$time tomorrow"
    }

    private companion object {
        const val NIGHT_LOCK_TERMS =
            "Still available: calls and the phone app, emergency calls, incoming calls, " +
                "your keyboard, alarm apps while an alarm rings, and Emergency access " +
                "(60 second wait, then 30 minutes unlocked).\n\n" +
                "Not available: everything else, including Settings. You cannot change " +
                "or turn off Night Lock while it is running.\n\n" +
                "A normal app cannot stop you restarting in safe mode or removing its " +
                "permissions. Some phones also stop background apps: exclude FocusGuard " +
                "from battery optimisation."
    }
}

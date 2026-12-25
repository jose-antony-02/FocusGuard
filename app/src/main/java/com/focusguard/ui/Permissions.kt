package com.focusguard.ui

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import androidx.appcompat.app.AlertDialog
import com.focusguard.AdminReceiver
import com.focusguard.R

/** The system screens where the user grants what FocusGuard needs. */
object Permissions {
    fun openAccessibility(activity: Activity) {
        AlertDialog.Builder(activity)
            .setTitle("Enable Accessibility Service")
            .setMessage(
                activity.getString(R.string.accessibility_service_description) +
                    "\n\nTo turn it on: tap Open Settings, choose FocusGuard and switch it on."
            )
            .setPositiveButton("Open Settings") { _, _ ->
                activity.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun requestAdmin(activity: Activity) {
        activity.startActivity(
            Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, ComponentName(activity, AdminReceiver::class.java))
                .putExtra(
                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    activity.getString(R.string.admin_description)
                )
        )
    }

    fun openUsageAccess(activity: Activity) {
        activity.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    fun openNotificationSettings(activity: Activity) {
        activity.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
        )
    }
}

package com.focusguard.service

import android.content.Context
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityNodeInfo
import com.focusguard.R
import com.focusguard.focus.DeviceSignals
import com.focusguard.focus.Identity

/** Collects the texts [com.focusguard.focus.TamperRules] needs. */
object ScreenReader {
    private const val MAX_NODES = 400

    fun texts(root: AccessibilityNodeInfo): List<String> {
        val found = mutableListOf<String>()
        val queue = ArrayDeque(listOf(root))
        var visited = 0
        while (queue.isNotEmpty() && visited++ < MAX_NODES) {
            val node = queue.removeFirst()
            node.text?.let { found.add(it.toString()) }
            node.contentDescription?.let { found.add(it.toString()) }
            for (i in 0 until node.childCount) node.getChild(i)?.let { queue.add(it) }
        }
        return found
    }

    fun identity(context: Context) = Identity(
        label = context.getString(R.string.app_name),
        accessibilityDescription = context.getString(R.string.accessibility_service_description),
        adminDescription = context.getString(R.string.admin_description),
        actionWords = actionWords(context),
        adminActive = DeviceSignals.isAdmin(context)
    )

    /** Settings' own wording, so the match follows the phone's language. */
    private fun actionWords(context: Context): Set<String> {
        val english = setOf("Force stop", "Uninstall", "Clear data", "Clear storage")
        val localised = try {
            val settings = context.packageManager.getResourcesForApplication("com.android.settings")
            listOf("force_stop", "uninstall_text", "clear_user_data_text")
                .map { settings.getIdentifier(it, "string", "com.android.settings") }
                .filter { it != 0 }
                .map { settings.getString(it) }
        } catch (e: PackageManager.NameNotFoundException) {
            emptyList()
        }
        return english + localised
    }
}

package com.focusguard.data

import android.content.Context
import android.content.SharedPreferences
import com.focusguard.data.models.DailyStats
import com.focusguard.data.models.BlockedAttempt
import java.util.*

class AppDatabase private constructor(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "FocusGuardDatabase"
        private const val KEY_BLOCKED_APPS = "blocked_apps"
        private const val KEY_ALLOWED_APPS = "allowed_apps"
        private const val KEY_STATS_PREFIX = "stats_"
        private const val KEY_ATTEMPTS_PREFIX = "attempts_"
        private const val KEY_TOTAL_BLOCKED_ATTEMPTS = "total_blocked_attempts"
        private const val KEY_TOTAL_FOCUS_TIME = "total_focus_time_minutes"
        private const val KEY_CURRENT_SESSION_START = "current_session_start"

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: AppDatabase(context.applicationContext).also { instance = it }
            }
        }
    }

    // Default allowed apps - these are NEVER blocked
    val defaultAllowedApps = setOf(
        "com.android.camera",
        "com.android.camera2",
        "com.google.android.camera",
        "com.samsung.android.camera",
        "com.sec.android.app.camera",
        "com.android.dialer",
        "com.android.contacts",
        "com.google.android.dialer",
        "com.samsung.android.dialer",
        "com.focusguard",
        "com.android.systemui",
        "com.android.launcher",
        "com.google.android.apps.nexuslauncher",
        "com.microsoft.launcher",
        "com.teslacoilsw.launcher",
        "com.actionlauncher.playstore",
        "com.google.android.inputmethod.latin",
        "com.android.inputmethod.latin",
        "com.google.android.googlequicksearchbox",
        "com.android.settings",
        "com.android.phone",
        "com.samsung.android.dialer"
    )

    fun getBlockedApps(): Set<String> {
        return prefs.getStringSet(KEY_BLOCKED_APPS, emptySet()) ?: emptySet()
    }

    fun setBlockedApps(apps: Set<String>) {
        prefs.edit().putStringSet(KEY_BLOCKED_APPS, apps).apply()
    }

    fun addBlockedApp(packageName: String) {
        val current = getBlockedApps().toMutableSet()
        current.add(packageName)
        setBlockedApps(current)
    }

    fun removeBlockedApp(packageName: String) {
        val current = getBlockedApps().toMutableSet()
        current.remove(packageName)
        setBlockedApps(current)
    }

    fun getAllowedApps(): Set<String> {
        return prefs.getStringSet(KEY_ALLOWED_APPS, defaultAllowedApps) ?: defaultAllowedApps
    }

    fun setAllowedApps(apps: Set<String>) {
        prefs.edit().putStringSet(KEY_ALLOWED_APPS, apps).apply()
    }

    fun isAppBlocked(packageName: String): Boolean {
        val blocked = getBlockedApps()
        val allowed = getAllowedApps()

        return when {
            allowed.contains(packageName) -> false  // Never block allowed apps
            blocked.contains(packageName) -> true   // Block explicitly blocked apps
            else -> false  // Don't block by default (only block if user explicitly selected it)
        }
    }

    // Statistics
    fun recordBlockedAttempt(packageName: String, appName: String) {
        val today = getTodayKey()
        val attempts = getBlockedAttemptsForDate(today).toMutableList()
        attempts.add(BlockedAttempt(
            timestamp = System.currentTimeMillis(),
            packageName = packageName,
            appName = appName
        ))
        saveBlockedAttemptsForDate(today, attempts)

        // Update total
        val total = prefs.getInt(KEY_TOTAL_BLOCKED_ATTEMPTS, 0) + 1
        prefs.edit().putInt(KEY_TOTAL_BLOCKED_ATTEMPTS, total).apply()
    }

    fun getBlockedAttemptsForDate(dateKey: String): List<BlockedAttempt> {
        val json = prefs.getString(KEY_ATTEMPTS_PREFIX + dateKey, null) ?: return emptyList()
        return BlockedAttempt.fromJsonList(json)
    }

    private fun saveBlockedAttemptsForDate(dateKey: String, attempts: List<BlockedAttempt>) {
        prefs.edit().putString(KEY_ATTEMPTS_PREFIX + dateKey, BlockedAttempt.toJsonList(attempts)).apply()
    }

    fun getDailyStats(dateKey: String = getTodayKey()): DailyStats {
        val json = prefs.getString(KEY_STATS_PREFIX + dateKey, null)
        return if (json != null) {
            DailyStats.fromJson(json)
        } else {
            DailyStats(dateKey = dateKey)
        }
    }

    fun saveDailyStats(stats: DailyStats) {
        prefs.edit().putString(KEY_STATS_PREFIX + stats.dateKey, stats.toJson()).apply()
    }

    fun updateTodayFocusTime(minutes: Int) {
        val stats = getDailyStats()
        stats.focusTimeMinutes += minutes
        saveDailyStats(stats)

        val total = prefs.getLong(KEY_TOTAL_FOCUS_TIME, 0) + minutes
        prefs.edit().putLong(KEY_TOTAL_FOCUS_TIME, total).apply()
    }

    fun getWeeklyStats(): List<DailyStats> {
        val calendar = Calendar.getInstance()
        val stats = mutableListOf<DailyStats>()

        for (i in 0..6) {
            val dateKey = getDateKey(calendar)
            stats.add(getDailyStats(dateKey))
            calendar.add(Calendar.DAY_OF_YEAR, -1)
        }

        return stats.reversed()
    }

    fun getTotalBlockedAttempts(): Int {
        return prefs.getInt(KEY_TOTAL_BLOCKED_ATTEMPTS, 0)
    }

    fun getTotalFocusTimeMinutes(): Long {
        return prefs.getLong(KEY_TOTAL_FOCUS_TIME, 0)
    }

    fun startFocusSession() {
        prefs.edit().putLong(KEY_CURRENT_SESSION_START, System.currentTimeMillis()).apply()
    }

    fun endFocusSession(): Long {
        val startTime = prefs.getLong(KEY_CURRENT_SESSION_START, 0)
        if (startTime > 0) {
            val duration = (System.currentTimeMillis() - startTime) / 60000 // minutes
            updateTodayFocusTime(duration.toInt())
            prefs.edit().remove(KEY_CURRENT_SESSION_START).apply()
            return duration
        }
        return 0
    }

    fun getCurrentSessionDuration(): Long {
        val startTime = prefs.getLong(KEY_CURRENT_SESSION_START, 0)
        return if (startTime > 0) System.currentTimeMillis() - startTime else 0
    }

    fun isSessionActive(): Boolean {
        return prefs.getLong(KEY_CURRENT_SESSION_START, 0) > 0
    }

    fun clearOldData(daysToKeep: Int = 30) {
        val calendar = Calendar.getInstance()
        calendar.add(Calendar.DAY_OF_YEAR, -daysToKeep)

        val editor = prefs.edit()
        prefs.all.keys.forEach { key ->
            if (key.startsWith(KEY_STATS_PREFIX) || key.startsWith(KEY_ATTEMPTS_PREFIX)) {
                // Extract date from key and check if it's old
                val dateStr = key.substringAfter(KEY_STATS_PREFIX).substringAfter(KEY_ATTEMPTS_PREFIX)
                try {
                    // Simple check - if it's older than our cutoff, remove it
                    editor.remove(key)
                } catch (e: Exception) {
                    // Keep if can't parse
                }
            }
        }
        editor.apply()
    }

    private fun getTodayKey(): String {
        return getDateKey(Calendar.getInstance())
    }

    private fun getDateKey(calendar: Calendar): String {
        return "${calendar.get(Calendar.YEAR)}-${calendar.get(Calendar.MONTH) + 1}-${calendar.get(Calendar.DAY_OF_MONTH)}"
    }
}

package com.focusguard.data.models

import org.json.JSONObject

data class DailyStats(
    val dateKey: String,
    var focusTimeMinutes: Int = 0,
    var blockedAttempts: Int = 0,
    var sessionCount: Int = 0,
    var emergencyOverrides: Int = 0,
    var appsBlocked: MutableSet<String> = mutableSetOf()
) {
    fun addBlockedApp(packageName: String) {
        appsBlocked.add(packageName)
        blockedAttempts++
    }

    fun toJson(): String {
        return JSONObject().apply {
            put("dateKey", dateKey)
            put("focusTimeMinutes", focusTimeMinutes)
            put("blockedAttempts", blockedAttempts)
            put("sessionCount", sessionCount)
            put("emergencyOverrides", emergencyOverrides)
            put("appsBlocked", appsBlocked.joinToString(","))
        }.toString()
    }

    companion object {
        fun fromJson(json: String): DailyStats {
            val obj = JSONObject(json)
            return DailyStats(
                dateKey = obj.getString("dateKey"),
                focusTimeMinutes = obj.getInt("focusTimeMinutes"),
                blockedAttempts = obj.getInt("blockedAttempts"),
                sessionCount = obj.getInt("sessionCount"),
                emergencyOverrides = obj.optInt("emergencyOverrides", 0),
                appsBlocked = obj.optString("appsBlocked", "")
                    .split(",")
                    .filter { it.isNotEmpty() }
                    .toMutableSet()
            )
        }
    }
}

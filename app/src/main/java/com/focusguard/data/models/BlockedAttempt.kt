package com.focusguard.data.models

import org.json.JSONArray
import org.json.JSONObject

data class BlockedAttempt(
    val timestamp: Long,
    val packageName: String,
    val appName: String
) {
    fun toJson(): String {
        return JSONObject().apply {
            put("timestamp", timestamp)
            put("packageName", packageName)
            put("appName", appName)
        }.toString()
    }

    companion object {
        fun fromJson(json: String): BlockedAttempt {
            val obj = JSONObject(json)
            return BlockedAttempt(
                timestamp = obj.getLong("timestamp"),
                packageName = obj.getString("packageName"),
                appName = obj.getString("appName")
            )
        }

        fun fromJsonList(json: String): List<BlockedAttempt> {
            val list = mutableListOf<BlockedAttempt>()
            val array = JSONArray(json)
            for (i in 0 until array.length()) {
                list.add(fromJson(array.getString(i)))
            }
            return list
        }

        fun toJsonList(attempts: List<BlockedAttempt>): String {
            val array = JSONArray()
            attempts.forEach { array.put(it.toJson()) }
            return array.toString()
        }
    }
}

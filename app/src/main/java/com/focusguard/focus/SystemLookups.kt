package com.focusguard.focus

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager

/**
 * The keyboards, launcher and dialers. Asking the system takes a call to another
 * process, too slow to repeat for every window event, so answers are kept briefly.
 */
object SystemLookups {
    private const val KEEP_MILLIS = 5_000L

    data class Result(val keyboards: Set<String>, val launcher: String?, val dialers: Set<String>)

    private var owner: Context? = null
    private var readAt = 0L
    private var last: Result? = null

    @Synchronized
    fun get(context: Context): Result {
        val app = context.applicationContext
        val now = SystemClock.elapsedRealtime()
        last?.let { if (owner === app && now - readAt in 0 until KEEP_MILLIS) return it }
        return read(app).also {
            last = it
            owner = app
            readAt = now
        }
    }

    private fun read(context: Context): Result {
        val keyboards = context.getSystemService(InputMethodManager::class.java)
            .enabledInputMethodList.map { it.packageName }.toSet()
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val launcher = context.packageManager
            .resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        val telecom = context.getSystemService(TelecomManager::class.java)
        val dialers = setOfNotNull(
            telecom?.defaultDialerPackage,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) telecom?.systemDialerPackage else null
        )
        return Result(keyboards, launcher, dialers)
    }
}

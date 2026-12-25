package com.focusguard.focus

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.inputmethod.InputMethodManager
import com.focusguard.BlockActivity
import com.focusguard.data.AppDatabase

/** Lets one opening of an app through to the blocking action only once. */
class BlockGate(private val cooldownMillis: Long = 1500) {
    private var lastPackage: String? = null
    private var lastAt = 0L

    fun tryPass(packageName: String, now: Long): Boolean {
        if (packageName == lastPackage && now - lastAt in 0 until cooldownMillis) return false
        lastPackage = packageName
        lastAt = now
        return true
    }

    /** Something else is in front, so the next opening is a new one. */
    fun clear() {
        lastPackage = null
    }
}

object Blocker {
    private const val SYSTEM_UI = "com.android.systemui"
    // Android refuses background launches for about 500 ms after "Home".
    private const val BLOCK_SCREEN_DELAY = 700L
    private val gate = BlockGate()
    private val handler = Handler(Looper.getMainLooper())

    /** Windows that appear over an app without the user having left it. */
    fun isTransient(context: Context, packageName: String): Boolean =
        packageName == SYSTEM_UI || packageName in keyboards(context)

    fun keyboards(context: Context): Set<String> =
        context.getSystemService(InputMethodManager::class.java)
            .enabledInputMethodList.map { it.packageName }.toSet()

    private fun defaultLauncher(context: Context): String? {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return context.packageManager
            .resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    }

    /**
     * Whether [packageName] must be blocked now. The launcher and keyboards are
     * never blocked: blocking where "Home" leads would loop for ever.
     */
    fun mustBlock(context: Context, state: FocusState, packageName: String): Boolean =
        state.isBlockingNow() &&
            packageName != context.packageName &&
            AppDatabase.getInstance(context).isAppBlocked(packageName) &&
            !isTransient(context, packageName) &&
            packageName != defaultLauncher(context)

    fun userIsElsewhere() = gate.clear()

    fun block(context: Context, packageName: String, goHome: () -> Unit) {
        if (!gate.tryPass(packageName, SystemClock.elapsedRealtime())) return

        val appName = try {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            packageName
        }
        AppDatabase.getInstance(context).recordBlockedAttempt(packageName, appName)

        // Leave the app first: that works even if the block screen is refused.
        goHome()
        handler.postDelayed({
            context.startActivity(
                Intent(context, BlockActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra("blocked_package", packageName)
            )
        }, BLOCK_SCREEN_DELAY)
    }
}

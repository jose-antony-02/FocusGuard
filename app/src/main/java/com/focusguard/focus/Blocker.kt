package com.focusguard.focus

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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

    fun keyboards(context: Context): Set<String> = SystemLookups.get(context).keyboards

    /** Emergency apps, which have launcher icons and must always open. */
    private val EMERGENCY = setOf("com.android.emergency", "com.google.android.apps.safetyhub")

    /**
     * Apps that can never be blocked, however the block list reads. The launcher
     * and keyboards are among them: blocking where "Home" leads would loop for ever.
     */
    fun neverBlocked(context: Context): Set<String> {
        val system = SystemLookups.get(context)
        return AppDatabase.getInstance(context).getAllowedApps() + system.keyboards + system.dialers +
            EMERGENCY + listOfNotNull(system.launcher, context.packageName, SYSTEM_UI)
    }

    /** Whether [packageName] must be blocked now. */
    fun mustBlock(context: Context, state: FocusState, packageName: String): Boolean =
        state.isBlockingNow() &&
            AppDatabase.getInstance(context).isAppBlocked(packageName) &&
            packageName !in neverBlocked(context) &&
            !isRingingClock(context, packageName)

    /** A ringing alarm can always be switched off. */
    private fun isRingingClock(context: Context, packageName: String): Boolean =
        packageName in DeviceSignals.clocks(context) && DeviceSignals.alarmRinging(context)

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

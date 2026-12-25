package com.focusguard.focus

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import com.focusguard.data.AppDatabase
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BlockerTest {
    @Test fun gateLetsOneOpeningThroughOnce() {
        val gate = BlockGate(cooldownMillis = 1000)
        assertTrue(gate.tryPass("a", 100))
        assertFalse(gate.tryPass("a", 900))
        assertTrue(gate.tryPass("a", 1100))
        gate.clear()
        assertTrue(gate.tryPass("a", 1101))
    }

    @Test fun theDefaultLauncherIsNeverBlockedEvenIfTicked() {
        val context = RuntimeEnvironment.getApplication()
        val home = ComponentName("my.launcher", "my.launcher.Home")
        val packages = shadowOf(context.packageManager)
        packages.addOrUpdateActivity(ActivityInfo().apply {
            packageName = home.packageName
            name = home.className
            applicationInfo = ApplicationInfo().also { it.packageName = home.packageName }
        })
        packages.addIntentFilterForActivity(home, IntentFilter(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addCategory(Intent.CATEGORY_DEFAULT)
        })
        AppDatabase::class.java.getDeclaredField("instance").apply { isAccessible = true; set(null, null) }
        AppDatabase.getInstance(context).setBlockedApps(setOf("my.launcher", "com.bad"))
        val state = FocusState.get(context)
        state.startSession(10)

        assertTrue(Blocker.mustBlock(context, state, "com.bad"))
        assertFalse(Blocker.mustBlock(context, state, "my.launcher"))
    }
}

package com.focusguard.ui

import android.app.Activity
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.Toolbar
import com.focusguard.MainActivity
import com.focusguard.R
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ToolbarTest {
    private fun findToolbar(view: View): Toolbar? = when (view) {
        is Toolbar -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findToolbar(view.getChildAt(it)) }
        else -> null
    }

    private fun assertMenuHas(activity: Activity, vararg ids: Int) {
        shadowOf(Looper.getMainLooper()).idle()
        val toolbar = findToolbar(activity.window.decorView)
        assertNotNull("toolbar on screen", toolbar)
        ids.forEach { assertNotNull("menu item", toolbar!!.menu.findItem(it)) }
    }

    @Test fun mainMenuIsReachable() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        assertNotNull(activity.supportActionBar)
        assertMenuHas(activity, R.id.action_emergency, R.id.action_stats)
    }

    @Test fun appListSearchAndBlockAllAreReachable() {
        val activity = Robolectric.buildActivity(AppSelectionActivity::class.java).setup().visible().get()
        assertNotNull(activity.supportActionBar)
        assertMenuHas(activity, R.id.action_search, R.id.action_select_all)
    }
}

package com.focusguard.ui

import android.view.ContextThemeWrapper
import android.widget.FrameLayout
import com.focusguard.R
import com.focusguard.data.models.InstalledApp
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppListAdapterTest {
    private val toggles = mutableListOf<String>()
    private val apps = mutableListOf(
        InstalledApp("a", "A", null, false, true),
        InstalledApp("b", "B", null, false, false)
    )
    private val adapter = AppListAdapter(apps) { app, on -> toggles += "${app.packageName}=$on" }
    private val row = adapter.onCreateViewHolder(
        FrameLayout(ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_FocusGuard)), 0
    )

    @Test fun reusingARowNeverChangesTicks() {
        adapter.onBindViewHolder(row, 0)
        adapter.onBindViewHolder(row, 1)
        adapter.onBindViewHolder(row, 0)
        assertEquals(emptyList<String>(), toggles)
        assertEquals(listOf(true, false), apps.map { it.isBlocked })
    }

    @Test fun tappingARowTogglesOnlyThatApp() {
        adapter.onBindViewHolder(row, 0)
        adapter.onBindViewHolder(row, 1)
        row.itemView.performClick()
        assertEquals(listOf("b=true"), toggles)
    }
}

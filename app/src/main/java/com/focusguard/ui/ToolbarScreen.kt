package com.focusguard.ui

import android.view.LayoutInflater
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.annotation.LayoutRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.focusguard.R
import com.google.android.material.appbar.MaterialToolbar

/**
 * Sets [layout] below a toolbar that acts as the action bar, so options menus are
 * reachable. System bar insets are applied as padding, because Android 15 draws
 * apps edge to edge and content would otherwise sit under the bars.
 */
fun AppCompatActivity.setContentWithToolbar(@LayoutRes layout: Int) {
    val toolbarContext = ContextThemeWrapper(
        this, com.google.android.material.R.style.ThemeOverlay_Material3_Dark_ActionBar
    )
    val toolbar = MaterialToolbar(toolbarContext).apply {
        setBackgroundColor(getColor(R.color.primary_dark))
        popupTheme = com.google.android.material.R.style.ThemeOverlay_Material3_Light
    }
    val content = FrameLayout(this).apply { setBackgroundColor(getColor(R.color.white)) }
    LayoutInflater.from(this).inflate(layout, content, true)

    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(getColor(R.color.primary_dark))
        addView(toolbar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(content, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
    }
    setContentView(root)
    setSupportActionBar(toolbar)

    WindowCompat.getInsetsController(window, root).isAppearanceLightStatusBars = false
    ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or
                WindowInsetsCompat.Type.ime()
        )
        view.updatePadding(left = bars.left, top = bars.top, right = bars.right)
        content.updatePadding(bottom = bars.bottom)
        WindowInsetsCompat.CONSUMED
    }
}

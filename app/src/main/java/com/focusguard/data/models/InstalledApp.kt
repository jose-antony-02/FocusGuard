package com.focusguard.data.models

import android.graphics.drawable.Drawable

 data class InstalledApp(
    val packageName: String,
    val appName: String,
    val icon: Drawable?,
    val isSystemApp: Boolean,
    var isBlocked: Boolean = false,
    var isAllowed: Boolean = false
)
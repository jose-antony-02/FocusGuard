package com.focusguard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.focusguard.focus.FocusController

/**
 * Runs when a lock or override is due to change, after a reboot and after an app
 * update. It never decides to unlock: it re-applies what the stored times say.
 */
class ResetReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        FocusController.refresh(context)
    }
}

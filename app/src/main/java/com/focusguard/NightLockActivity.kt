package com.focusguard

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.focusguard.focus.DeviceSignals
import com.focusguard.focus.FocusState
import com.focusguard.focus.NightGuard
import com.focusguard.focus.NightScreens
import com.focusguard.service.FocusGuardAccessibilityService
import com.focusguard.ui.EmergencyOverrideActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What the phone shows during Night Lock: the phone app, emergency access and
 * locking. It locks the phone by itself when left alone.
 */
class NightLockActivity : AppCompatActivity() {

    private val handler = Handler(Looper.getMainLooper())

    private val refresh = object : Runnable {
        override fun run() {
            val showing = NightGuard.shared.failOpen(SystemClock.elapsedRealtime(), {
                Log.e("NightLockActivity", "Night Lock suspended after an error", it)
                finish()
            }) { render() }
            if (showing) handler.postDelayed(this, 1000)
        }
    }

    private val idle = object : Runnable {
        override fun run() {
            val busy = DeviceSignals.callInProgress(this@NightLockActivity) ||
                DeviceSignals.alarmRinging(this@NightLockActivity)
            if (!busy && NightGuard.shared.tryLock(SystemClock.elapsedRealtime())) {
                FocusGuardAccessibilityService.lockPhone(this@NightLockActivity)
            }
            handler.postDelayed(this, IDLE_MILLIS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_night_lock)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit // Back leads nowhere at night.
        })
        findViewById<Button>(R.id.btnNightCall).setOnClickListener { openDialer() }
        findViewById<Button>(R.id.btnNightEmergency).setOnClickListener {
            startActivity(Intent(this, EmergencyOverrideActivity::class.java))
        }
        findViewById<Button>(R.id.btnNightLockPhone).setOnClickListener {
            FocusGuardAccessibilityService.lockPhone(this)
        }
    }

    override fun onStart() {
        super.onStart()
        NightScreens.visible++
        NightScreens.shown++
        NightGuard.shared.screenShown()
    }

    override fun onResume() {
        super.onResume()
        handler.post(refresh)
        restartIdleTimer()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacksAndMessages(null)
    }

    override fun onStop() {
        super.onStop()
        NightScreens.visible--
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        restartIdleTimer()
    }

    private fun restartIdleTimer() {
        handler.removeCallbacks(idle)
        handler.postDelayed(idle, IDLE_MILLIS)
    }

    /** False once Night Lock is over or paused, and the screen is closing. */
    private fun render(): Boolean {
        val state = FocusState.get(this)
        val end = state.nightEndsAt()
        if (end == null || state.overrideEndsAt() != null) {
            finish()
            return false
        }
        findViewById<TextView>(R.id.tvNightEnd).text =
            "Until ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(end))}"
        return true
    }

    private fun openDialer() {
        try {
            startActivity(Intent(Intent.ACTION_DIAL))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "No phone app found", Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        const val IDLE_MILLIS = 20_000L
    }
}

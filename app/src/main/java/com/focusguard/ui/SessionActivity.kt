package com.focusguard.ui

import android.os.Bundle
import android.os.CountDownTimer
import android.view.MenuItem
import android.view.View
import android.widget.Button
import android.widget.NumberPicker
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.focusguard.R
import com.focusguard.focus.FocusController
import com.focusguard.focus.FocusState
import com.focusguard.service.FocusGuardAccessibilityService
import java.util.concurrent.TimeUnit

class SessionActivity : AppCompatActivity() {

    private var countDownTimer: CountDownTimer? = null
    private val lockSetup = LockSetup(this)
    private var sessionDurationMinutes = 25 // Default pomodoro

    private lateinit var tvTimer: TextView
    private lateinit var btnStartSession: Button
    private lateinit var btnStopSession: Button
    private lateinit var btnExtendSession: Button
    private lateinit var numberPickerMinutes: NumberPicker
    private lateinit var layoutTimer: View
    private lateinit var layoutSetup: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentWithToolbar(R.layout.activity_session)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = "Focus Session"

        initViews()
        setupNumberPicker()
    }

    // The session lives in stored time stamps; the screen only mirrors it.
    override fun onStart() {
        super.onStart()
        render()
    }

    override fun onStop() {
        super.onStop()
        countDownTimer?.cancel()
    }

    private fun initViews() {
        tvTimer = findViewById(R.id.tvTimer)
        btnStartSession = findViewById(R.id.btnStartSession)
        btnStopSession = findViewById(R.id.btnStopSession)
        btnExtendSession = findViewById(R.id.btnExtendSession)
        numberPickerMinutes = findViewById(R.id.numberPickerMinutes)
        layoutTimer = findViewById(R.id.layoutTimer)
        layoutSetup = findViewById(R.id.layoutSetup)

        btnStartSession.setOnClickListener { lockSetup.beforeLock { startSession() } }
        btnStopSession.setOnClickListener { showStopConfirmation() }
        btnExtendSession.setOnClickListener { showExtendDialog() }

        findViewById<Button>(R.id.btnQuick15).setOnClickListener { quickStart(15) }
        findViewById<Button>(R.id.btnQuick25).setOnClickListener { quickStart(25) }
        findViewById<Button>(R.id.btnQuick60).setOnClickListener { quickStart(60) }
    }

    private fun setupNumberPicker() {
        numberPickerMinutes.apply {
            minValue = 5
            maxValue = 180
            value = 25
            setOnValueChangedListener { _, _, newVal ->
                sessionDurationMinutes = newVal
            }
        }
    }

    private fun quickStart(minutes: Int) {
        sessionDurationMinutes = minutes
        lockSetup.beforeLock { startSession() }
    }

    private fun startSession() {
        if (!FocusGuardAccessibilityService.isEnabled(this)) {
            Toast.makeText(this, "Turn on the Accessibility Service so apps can be blocked", Toast.LENGTH_LONG).show()
        }
        val state = FocusState.get(this)
        state.startSession(sessionDurationMinutes)
        FocusController.refresh(this, state)
        render()
    }

    private fun render() {
        countDownTimer?.cancel()
        val state = FocusState.get(this)
        val end = state.sessionEndsAt()
        layoutSetup.visibility = if (end == null) View.VISIBLE else View.GONE
        layoutTimer.visibility = if (end == null) View.GONE else View.VISIBLE
        if (end == null) return

        countDownTimer = object : CountDownTimer(end - state.now(), 1000) {
            override fun onTick(millisUntilFinished: Long) {
                updateTimerDisplay(millisUntilFinished)
            }

            override fun onFinish() {
                FocusController.refresh(this@SessionActivity)
                Toast.makeText(this@SessionActivity, "Focus session completed!", Toast.LENGTH_LONG).show()
                render()
            }
        }.start()
    }

    private fun updateTimerDisplay(millisUntilFinished: Long) {
        val hours = TimeUnit.MILLISECONDS.toHours(millisUntilFinished)
        val minutes = TimeUnit.MILLISECONDS.toMinutes(millisUntilFinished) % 60
        val seconds = TimeUnit.MILLISECONDS.toSeconds(millisUntilFinished) % 60

        tvTimer.text = if (hours > 0) {
            String.format("%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%02d:%02d", minutes, seconds)
        }
    }

    private fun showStopConfirmation() {
        AlertDialog.Builder(this)
            .setTitle("End Focus Session?")
            .setMessage("Are you sure you want to end your focus session early?")
            .setPositiveButton("End Session") { _, _ ->
                endSession()
            }
            .setNegativeButton("Continue", null)
            .show()
    }

    private fun endSession() {
        val state = FocusState.get(this)
        state.stopSession()
        FocusController.refresh(this, state)
        render()
    }

    private fun showExtendDialog() {
        val options = arrayOf("+5 minutes", "+15 minutes", "+30 minutes", "+1 hour")
        val values = arrayOf(5, 15, 30, 60)

        AlertDialog.Builder(this)
            .setTitle("Extend Session")
            .setItems(options) { _, which ->
                extendSession(values[which])
            }
            .show()
    }

    private fun extendSession(minutes: Int) {
        val state = FocusState.get(this)
        state.extendSession(minutes)
        FocusController.refresh(this, state)
        render()
        Toast.makeText(this, "Session extended!", Toast.LENGTH_SHORT).show()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            android.R.id.home -> {
                finish()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }
}

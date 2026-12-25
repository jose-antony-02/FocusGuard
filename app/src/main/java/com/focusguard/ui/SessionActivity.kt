package com.focusguard.ui

import android.content.Intent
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
import com.focusguard.AppMonitorService
import com.focusguard.R
import com.focusguard.data.AppDatabase
import java.util.concurrent.TimeUnit

class SessionActivity : AppCompatActivity() {

    private lateinit var database: AppDatabase
    private var countDownTimer: CountDownTimer? = null
    private var isSessionActive = false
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

        database = AppDatabase.getInstance(this)
        initViews()
        setupNumberPicker()

        if (database.isSessionActive()) {
            showActiveSession()
        }
    }

    private fun initViews() {
        tvTimer = findViewById(R.id.tvTimer)
        btnStartSession = findViewById(R.id.btnStartSession)
        btnStopSession = findViewById(R.id.btnStopSession)
        btnExtendSession = findViewById(R.id.btnExtendSession)
        numberPickerMinutes = findViewById(R.id.numberPickerMinutes)
        layoutTimer = findViewById(R.id.layoutTimer)
        layoutSetup = findViewById(R.id.layoutSetup)

        btnStartSession.setOnClickListener { startSession() }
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
        startSession()
    }

    private fun startSession() {
        database.startFocusSession()
        startMonitoringService()
        showActiveSession()
        startCountdown()
    }

    private fun showActiveSession() {
        layoutSetup.visibility = View.GONE
        layoutTimer.visibility = View.VISIBLE
        isSessionActive = true
    }

    private fun startCountdown() {
        val durationMillis = sessionDurationMinutes * 60 * 1000L

        countDownTimer = object : CountDownTimer(durationMillis, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                updateTimerDisplay(millisUntilFinished)
            }

            override fun onFinish() {
                endSession()
                Toast.makeText(this@SessionActivity, "Focus session completed!", Toast.LENGTH_LONG).show()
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
        countDownTimer?.cancel()
        database.endFocusSession()
        stopService(Intent(this, AppMonitorService::class.java))
        isSessionActive = false

        layoutSetup.visibility = View.VISIBLE
        layoutTimer.visibility = View.GONE
    }

    private fun showExtendDialog() {
        val options = arrayOf("+5 minutes", "+15 minutes", "+30 minutes", "+1 hour")
        val values = arrayOf(5, 15, 30, 60)

        AlertDialog.Builder(this)
            .setTitle("Extend Session")
            .setItems(options) { _, which ->
                extendSession(values[which] * 60 * 1000L)
            }
            .show()
    }

    private fun extendSession(additionalMillis: Long) {
        countDownTimer?.cancel()

        // Get current remaining time and add extension
        val currentText = tvTimer.text.toString()
        val parts = currentText.split(":")
        val currentMillis = when (parts.size) {
            3 -> (parts[0].toLong() * 3600 + parts[1].toLong() * 60 + parts[2].toLong()) * 1000
            else -> (parts[0].toLong() * 60 + parts[1].toLong()) * 1000
        }

        countDownTimer = object : CountDownTimer(currentMillis + additionalMillis, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                updateTimerDisplay(millisUntilFinished)
            }

            override fun onFinish() {
                endSession()
                Toast.makeText(this@SessionActivity, "Focus session completed!", Toast.LENGTH_LONG).show()
            }
        }.start()

        Toast.makeText(this, "Session extended!", Toast.LENGTH_SHORT).show()
    }

    private fun startMonitoringService() {
        startForegroundService(Intent(this, AppMonitorService::class.java))
    }

    override fun onPause() {
        super.onPause()
        // Don't cancel timer on pause
    }

    override fun onDestroy() {
        super.onDestroy()
        if (!isSessionActive) {
            countDownTimer?.cancel()
        }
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

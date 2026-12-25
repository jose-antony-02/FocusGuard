package com.focusguard.ui

import android.content.Intent
import android.os.Bundle
import android.os.CountDownTimer
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.focusguard.AppMonitorService
import com.focusguard.MainActivity
import com.focusguard.R
import com.focusguard.data.AppDatabase
import java.util.Calendar

class EmergencyOverrideActivity : AppCompatActivity() {

    private lateinit var database: AppDatabase
    private lateinit var tvEmergencyTitle: TextView
    private lateinit var tvEmergencyMessage: TextView
    private lateinit var btnConfirmOverride: Button
    private lateinit var btnCancel: Button
    private lateinit var progressBar: ProgressBar

    private var waitTimer: CountDownTimer? = null
    private var canOverride = false
    private val WAIT_SECONDS = 60 // Must wait 60 seconds for emergency override

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_emergency_override)

        database = AppDatabase.getInstance(this)

        tvEmergencyTitle = findViewById(R.id.tvEmergencyTitle)
        tvEmergencyMessage = findViewById(R.id.tvEmergencyMessage)
        btnConfirmOverride = findViewById(R.id.btnConfirmOverride)
        btnCancel = findViewById(R.id.btnCancel)
        progressBar = findViewById(R.id.progressBarEmergency)

        btnConfirmOverride.isEnabled = false
        btnConfirmOverride.alpha = 0.5f

        btnCancel.setOnClickListener {
            finish()
        }

        btnConfirmOverride.setOnClickListener {
            if (canOverride) {
                performEmergencyOverride()
            }
        }

        startWaitTimer()
    }

    private fun startWaitTimer() {
        tvEmergencyMessage.text = "Please wait $WAIT_SECONDS seconds and think about why you need to use your phone...\n\nStay strong!"

        waitTimer = object : CountDownTimer((WAIT_SECONDS * 1000).toLong(), 1000) {
            override fun onTick(millisUntilFinished: Long) {
                val secondsRemaining = (millisUntilFinished / 1000).toInt()
                progressBar.progress = (WAIT_SECONDS - secondsRemaining)
                tvEmergencyMessage.text = "Please wait $secondsRemaining seconds and think about why you need to use your phone...\n\nStay strong!"
            }

            override fun onFinish() {
                canOverride = true
                btnConfirmOverride.isEnabled = true
                btnConfirmOverride.alpha = 1.0f
                tvEmergencyMessage.text = "You can now proceed with the override, but remember why you started this focus session."
                progressBar.visibility = View.GONE
            }
        }.start()

        progressBar.max = WAIT_SECONDS
        progressBar.progress = 0
    }

    private fun performEmergencyOverride() {
        // Disable restrictions temporarily (30 minutes)
        val prefs = getSharedPreferences(MainActivity.PREFS_NAME, MODE_PRIVATE)
        val calendar = Calendar.getInstance()
        calendar.add(Calendar.MINUTE, 30)

        prefs.edit().apply {
            putBoolean(MainActivity.KEY_EMERGENCY_OVERRIDE, true)
            putLong(MainActivity.KEY_EMERGENCY_UNTIL, calendar.timeInMillis)
            apply()
        }

        // Record this as an override
        database.getDailyStats().apply {
            emergencyOverrides++
            database.saveDailyStats(this)
        }

        stopService(Intent(this, AppMonitorService::class.java))

        Toast.makeText(this, "Emergency override activated for 30 minutes", Toast.LENGTH_LONG).show()
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        waitTimer?.cancel()
    }

    override fun onBackPressed() {
        // Do nothing - force them to wait or click cancel
    }
}

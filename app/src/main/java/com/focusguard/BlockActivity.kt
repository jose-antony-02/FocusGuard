package com.focusguard

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity

class BlockActivity : AppCompatActivity() {

    private lateinit var tvBlockedMessage: TextView
    private lateinit var btnGoBack: Button
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_block)

        tvBlockedMessage = findViewById(R.id.tvBlockedMessage)
        btnGoBack = findViewById(R.id.btnGoBack)

        val blockedPackage = intent.getStringExtra("blocked_package") ?: "Unknown App"
        val appName = try {
            packageManager.getApplicationLabel(
                packageManager.getApplicationInfo(blockedPackage, 0)
            ).toString()
        } catch (e: Exception) {
            blockedPackage
        }

        tvBlockedMessage.text = "Stay focused!\n\n$appName is blocked during focus time."

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goToHomeScreen()
        })

        btnGoBack.setOnClickListener {
            goToHomeScreen()
        }

        // Auto-close after 3 seconds
        handler.postDelayed({
            if (!isFinishing) {
                goToHomeScreen()
            }
        }, 3000)
    }

    private fun goToHomeScreen() {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        startActivity(intent)
        finish()
    }

    override fun onPause() {
        super.onPause()
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
    }
}

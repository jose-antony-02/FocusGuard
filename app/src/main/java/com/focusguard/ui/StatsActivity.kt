package com.focusguard.ui

import android.os.Bundle
import android.view.MenuItem
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.focusguard.R
import com.focusguard.data.AppDatabase
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.BarEntry
import com.github.mikephil.charting.formatter.ValueFormatter
import java.text.SimpleDateFormat
import java.util.*

class StatsActivity : AppCompatActivity() {

    private lateinit var database: AppDatabase
    private lateinit var tvTotalBlocked: TextView
    private lateinit var tvTotalFocusTime: TextView
    private lateinit var tvTodayAttempts: TextView
    private lateinit var tvTodayTime: TextView
    private lateinit var chart: BarChart

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentWithToolbar(R.layout.activity_stats)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = "Focus Statistics"

        database = AppDatabase.getInstance(this)

        initViews()
        loadStats()
    }

    private fun initViews() {
        tvTotalBlocked = findViewById(R.id.tvTotalBlocked)
        tvTotalFocusTime = findViewById(R.id.tvTotalFocusTime)
        tvTodayAttempts = findViewById(R.id.tvTodayAttempts)
        tvTodayTime = findViewById(R.id.tvTodayTime)
        chart = findViewById(R.id.chartWeekly)
    }

    private fun loadStats() {
        // Total stats
        val totalAttempts = database.getTotalBlockedAttempts()
        val totalFocusMinutes = database.getTotalFocusTimeMinutes()

        tvTotalBlocked.text = totalAttempts.toString()
        tvTotalFocusTime.text = formatDuration(totalFocusMinutes)

        // Today's stats
        val todayStats = database.getDailyStats()
        tvTodayAttempts.text = todayStats.blockedAttempts.toString()
        tvTodayTime.text = "${todayStats.focusTimeMinutes} min"

        val weekOverrides = database.getWeeklyStats().sumOf { it.emergencyOverrides }
        findViewById<TextView>(R.id.tvOverrides).text =
            "Emergency overrides: ${todayStats.emergencyOverrides} today, $weekOverrides in 7 days"

        // Weekly chart
        setupWeeklyChart()
    }

    private fun formatDuration(minutes: Long): String {
        return when {
            minutes < 60 -> "$minutes min"
            minutes < 1440 -> {
                val hours = minutes / 60
                "$hours hr"
            }
            else -> {
                val days = minutes / 1440
                val hours = (minutes % 1440) / 60
                "$days d $hours hr"
            }
        }
    }

    private fun setupWeeklyChart() {
        val weeklyStats = database.getWeeklyStats()
        val entries = mutableListOf<BarEntry>()
        val labels = mutableListOf<String>()

        val dateFormat = SimpleDateFormat("EEE", Locale.getDefault())

        weeklyStats.forEachIndexed { index, stats ->
            entries.add(BarEntry(index.toFloat(), stats.focusTimeMinutes.toFloat()))
            labels.add(dateFormat.format(parseDate(stats.dateKey)))
        }

        val dataSet = BarDataSet(entries, "Focus Time (minutes)").apply {
            color = ContextCompat.getColor(this@StatsActivity, R.color.primary)
            valueTextColor = ContextCompat.getColor(this@StatsActivity, R.color.text_primary)
            valueTextSize = 10f
        }

        val barData = BarData(dataSet)
        chart.data = barData

        chart.apply {
            description.isEnabled = false
            xAxis.apply {
                position = XAxis.XAxisPosition.BOTTOM
                valueFormatter = object : ValueFormatter() {
                    override fun getFormattedValue(value: Float): String {
                        return labels.getOrNull(value.toInt()) ?: ""
                    }
                }
                granularity = 1f
            }
            axisLeft.apply {
                axisMinimum = 0f
            }
            axisRight.isEnabled = false
            legend.isEnabled = true
            invalidate()
        }
    }

    private fun parseDate(dateKey: String): Date {
        val parts = dateKey.split("-")
        val calendar = Calendar.getInstance()
        calendar.set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt())
        return calendar.time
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

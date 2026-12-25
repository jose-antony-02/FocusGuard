package com.focusguard.ui

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.ProgressBar
import android.widget.SearchView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.focusguard.R
import com.focusguard.data.AppDatabase
import com.focusguard.data.models.InstalledApp
import com.focusguard.focus.Blocker

class AppSelectionActivity : AppCompatActivity() {

    private val TAG = "AppSelectionActivity"
    private lateinit var recyclerView: RecyclerView
    private lateinit var progressBar: ProgressBar
    private lateinit var tvEmpty: TextView
    private lateinit var adapter: AppListAdapter
    private lateinit var database: AppDatabase

    private var allApps = listOf<InstalledApp>()
    private var currentFilter = FilterMode.ALL
    private val handler = Handler(Looper.getMainLooper())

    enum class FilterMode {
        ALL, BLOCKED, ALLOWED
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentWithToolbar(R.layout.activity_app_selection)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = "Select Apps to Block"

        database = AppDatabase.getInstance(this)
        recyclerView = findViewById(R.id.recyclerApps)
        progressBar = findViewById(R.id.progressBar)
        tvEmpty = findViewById(R.id.tvEmpty)

        recyclerView.layoutManager = LinearLayoutManager(this)
        adapter = AppListAdapter(mutableListOf()) { app, isBlocked ->
            updateAppStatus(app, isBlocked)
        }
        recyclerView.adapter = adapter

        Log.d(TAG, "Starting to load apps...")
        loadApps()
    }

    private fun loadApps() {
        showLoading(true)

        // Load apps on background thread
        Thread {
            try {
                val apps = getInstalledApps()
                Log.d(TAG, "Loaded ${apps.size} apps")

                handler.post {
                    allApps = apps
                    if (apps.isEmpty()) {
                        showEmpty("No apps found. Check permissions.")
                    } else {
                        showApps()
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error loading apps", e)
                handler.post {
                    showEmpty("Error loading apps: ${e.message}")
                    Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun showLoading(show: Boolean) {
        progressBar.visibility = if (show) View.VISIBLE else View.GONE
        recyclerView.visibility = View.GONE
        tvEmpty.visibility = View.GONE
    }

    private fun showEmpty(message: String) {
        progressBar.visibility = View.GONE
        recyclerView.visibility = View.GONE
        tvEmpty.visibility = View.VISIBLE
        tvEmpty.text = message
    }

    private fun showApps() {
        progressBar.visibility = View.GONE
        tvEmpty.visibility = View.GONE
        recyclerView.visibility = View.VISIBLE

        adapter.updateData(allApps.toMutableList())
    }

    /** Every app with an icon, and anything already blocked, that can be blocked. */
    private fun getInstalledApps(): List<InstalledApp> {
        val pm = packageManager
        val launchable = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        ).map { it.activityInfo.packageName }

        val blockedApps = database.getBlockedApps()
        val allowedApps = database.getAllowedApps()
        val neverBlocked = Blocker.neverBlocked(this)

        return (launchable + blockedApps).distinct()
            .filter { it !in neverBlocked }
            .mapNotNull { name ->
                try {
                    val appInfo = pm.getApplicationInfo(name, 0)
                    InstalledApp(
                        packageName = name,
                        appName = pm.getApplicationLabel(appInfo).toString(),
                        icon = pm.getApplicationIcon(appInfo),
                        isSystemApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                        isBlocked = name in blockedApps,
                        isAllowed = name in allowedApps
                    )
                } catch (e: PackageManager.NameNotFoundException) {
                    null // On the list but no longer installed.
                }
            }
            .sortedBy { it.appName.lowercase() }
    }

    private fun updateAppStatus(app: InstalledApp, isBlocked: Boolean) {
        if (isBlocked) {
            database.addBlockedApp(app.packageName)
        } else {
            database.removeBlockedApp(app.packageName)
        }
        // The data layer has the last word: during a lock nothing is removed.
        app.isBlocked = app.packageName in database.getBlockedApps()
        if (app.isBlocked != isBlocked) {
            Toast.makeText(this, LOCKED_MESSAGE, Toast.LENGTH_LONG).show()
            recyclerView.post { adapter.notifyDataSetChanged() }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.menu_app_selection, menu)

        val searchItem = menu?.findItem(R.id.action_search)
        val searchView = searchItem?.actionView as? SearchView
        searchView?.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean = false
            override fun onQueryTextChange(newText: String?): Boolean {
                filterApps(newText)
                return true
            }
        })

        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            android.R.id.home -> {
                finish()
                true
            }
            R.id.action_select_all -> {
                selectAllApps()
                true
            }
            R.id.action_select_none -> {
                selectNoApps()
                true
            }
            R.id.action_filter_blocked -> {
                currentFilter = FilterMode.BLOCKED
                filterByStatus()
                true
            }
            R.id.action_filter_allowed -> {
                currentFilter = FilterMode.ALLOWED
                filterByStatus()
                true
            }
            R.id.action_filter_all -> {
                currentFilter = FilterMode.ALL
                adapter.updateData(allApps.toMutableList())
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun filterApps(query: String?) {
        val filtered = if (query.isNullOrBlank()) {
            allApps
        } else {
            allApps.filter {
                it.appName.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
            }
        }
        adapter.updateData(filtered.toMutableList())
    }

    private fun filterByStatus() {
        val filtered = when (currentFilter) {
            FilterMode.BLOCKED -> allApps.filter { it.isBlocked }
            FilterMode.ALLOWED -> allApps.filter { !it.isBlocked }
            FilterMode.ALL -> allApps
        }
        adapter.updateData(filtered.toMutableList())
    }

    private fun selectAllApps() {
        database.setBlockedApps(database.getBlockedApps() + allApps.map { it.packageName })
        showBlockList("All apps blocked")
    }

    private fun selectNoApps() {
        val allowed = database.canRemoveApps()
        database.setBlockedApps(database.getBlockedApps() - allApps.map { it.packageName }.toSet())
        showBlockList(if (allowed) "All apps unblocked" else LOCKED_MESSAGE)
    }

    private fun showBlockList(message: String) {
        val blocked = database.getBlockedApps()
        allApps.forEach { it.isBlocked = it.packageName in blocked }
        adapter.notifyDataSetChanged()
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private companion object {
        const val LOCKED_MESSAGE = "Apps can't be removed from the block list during a lock"
    }
}

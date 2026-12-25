package com.focusguard.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.focusguard.R
import com.focusguard.data.models.InstalledApp

class AppListAdapter(
    private var apps: MutableList<InstalledApp>,
    private val onAppToggle: (InstalledApp, Boolean) -> Unit
) : RecyclerView.Adapter<AppListAdapter.ViewHolder>() {

    class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val ivIcon: ImageView = itemView.findViewById(R.id.ivAppIcon)
        val tvName: TextView = itemView.findViewById(R.id.tvAppName)
        val tvPackage: TextView = itemView.findViewById(R.id.tvPackageName)
        val cbBlock: CheckBox = itemView.findViewById(R.id.cbBlock)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_app, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val app = apps[position]
        holder.ivIcon.setImageDrawable(app.icon)
        holder.tvName.text = app.appName
        holder.tvPackage.text = app.packageName
        // A recycled row still has the previous app's listener: detach it before
        // setting the tick, otherwise scrolling edits the block list.
        holder.cbBlock.setOnCheckedChangeListener(null)
        holder.cbBlock.isChecked = app.isBlocked

        holder.cbBlock.setOnCheckedChangeListener { _, isChecked ->
            app.isBlocked = isChecked
            onAppToggle(app, isChecked)
        }

        holder.itemView.setOnClickListener {
            holder.cbBlock.isChecked = !holder.cbBlock.isChecked
        }
    }

    override fun getItemCount(): Int = apps.size

    fun updateData(newApps: MutableList<InstalledApp>) {
        apps = newApps
        notifyDataSetChanged()
    }
}

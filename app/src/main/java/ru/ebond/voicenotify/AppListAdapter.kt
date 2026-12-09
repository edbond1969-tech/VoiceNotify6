package ru.ebond.voicenotify

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.RadioGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class AppListAdapter(
    private val context: Context,
    private var appList: List<AppInfo>,
    private val onCheckedChange: (String, Boolean) -> Unit,
    private val onScopeChange: (String, Boolean) -> Unit,
    private val onLongClick: (AppInfo) -> Unit
) : RecyclerView.Adapter<AppListAdapter.ViewHolder>() {

    private var filteredList: List<AppInfo> = appList.toList()

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivIcon: ImageView = view.findViewById(R.id.ivAppIcon)
        val tvName: TextView = view.findViewById(R.id.tvAppName)
        val cbSelected: CheckBox = view.findViewById(R.id.cbAppSelected)
        val layoutScope: View = view.findViewById(R.id.layoutAppContactScope)
        val rgScope: RadioGroup = view.findViewById(R.id.rgAppContactScope)
    }

    fun updateList(newList: List<AppInfo>) {
        filteredList = newList.toList()
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(context).inflate(R.layout.item_app, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val app = filteredList[position]
        holder.tvName.text = app.appName

        try {
            val icon = context.packageManager.getApplicationIcon(app.packageName)
            holder.ivIcon.setImageDrawable(icon)
        } catch (e: Exception) {
            holder.ivIcon.setImageResource(android.R.drawable.sym_def_app_icon)
        }

        holder.cbSelected.setOnCheckedChangeListener(null)
        holder.cbSelected.isChecked = app.isChecked

        holder.rgScope.setOnCheckedChangeListener(null)
        holder.rgScope.check(
            if (app.selectedContactsOnly) R.id.rbAppContactsSelected else R.id.rbAppContactsAll
        )
        holder.layoutScope.visibility = if (app.isChecked) View.VISIBLE else View.GONE

        holder.cbSelected.setOnCheckedChangeListener { _, isChecked ->
            app.isChecked = isChecked
            holder.layoutScope.visibility = if (isChecked) View.VISIBLE else View.GONE
            onCheckedChange(app.packageName, isChecked)
        }

        holder.rgScope.setOnCheckedChangeListener { _, checkedId ->
            val onlySelected = checkedId == R.id.rbAppContactsSelected
            app.selectedContactsOnly = onlySelected
            onScopeChange(app.packageName, onlySelected)
        }

        holder.itemView.setOnClickListener {
            holder.cbSelected.isChecked = !holder.cbSelected.isChecked
        }

        holder.itemView.setOnLongClickListener {
            onLongClick(app)
            true
        }
    }

    override fun getItemCount() = filteredList.size
}
package ru.ebond.voicenotify

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class AppListAdapter(
    private val context: Context,
    private val appList: List<AppInfo>,
    private val onCheckedChange: (String, Boolean) -> Unit,
    private val onLongClick: (AppInfo) -> Unit // ДОБАВИЛИ ОБРАБОТЧИК ДОЛГОГО НАЖАТИЯ
) : RecyclerView.Adapter<AppListAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivIcon: ImageView = view.findViewById(R.id.ivAppIcon)
        val tvName: TextView = view.findViewById(R.id.tvAppName)
        val cbSelected: CheckBox = view.findViewById(R.id.cbAppSelected)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(context).inflate(R.layout.item_app, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val app = appList[position]

        holder.tvName.text = app.appName

        try {
            val icon = context.packageManager.getApplicationIcon(app.packageName)
            holder.ivIcon.setImageDrawable(icon)
        } catch (e: Exception) {
            holder.ivIcon.setImageResource(android.R.drawable.sym_def_app_icon)
        }

        // Убираем старый слушатель перед установкой нового, чтобы избежать багов при переиспользовании
        holder.cbSelected.setOnCheckedChangeListener(null)
        holder.cbSelected.isChecked = app.isChecked

        holder.cbSelected.setOnCheckedChangeListener { _, isChecked ->
            app.isChecked = isChecked
            onCheckedChange(app.packageName, isChecked)
        }

        // Обработка обычного клика по всему элементу (переключает галочку)
        holder.itemView.setOnClickListener {
            holder.cbSelected.isChecked = !holder.cbSelected.isChecked
        }

        // ОБРАБОТКА ДОЛГОГО НАЖАТИЯ (для переименования)
        holder.itemView.setOnLongClickListener {
            onLongClick(app)
            true
        }
    }

    override fun getItemCount() = appList.size
}
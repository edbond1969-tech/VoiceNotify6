package ru.ebond.voicenotify

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class SelectedAppsAdapter(
    private val context: Context,
    private val appList: List<AppInfo>,
    private val onEditClick: (AppInfo) -> Unit,
    private val onPlayClick: (AppInfo) -> Unit // ДОБАВИЛИ ОБРАБОТЧИК ДЛЯ ДИНАМИКА
) : RecyclerView.Adapter<SelectedAppsAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivIcon: ImageView = view.findViewById(R.id.ivSelectedIcon)
        val tvOriginalName: TextView = view.findViewById(R.id.tvOriginalName)
        val tvCustomName: TextView = view.findViewById(R.id.tvCustomName)
        val btnEdit: ImageView = view.findViewById(R.id.btnEditName)
        val btnPlay: ImageView = view.findViewById(R.id.btnPlaySound) // Находим кнопку динамика
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(context).inflate(R.layout.item_selected_app, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val app = appList[position]

        holder.tvOriginalName.text = app.appName

        val prefs = context.getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val customName = prefs.getString("custom_name_${app.packageName}", null)

        if (customName.isNullOrBlank()) {
            holder.tvCustomName.text = "Озвучивается как: ${app.appName} (по умолчанию)"
            holder.tvCustomName.setTextColor(android.graphics.Color.GRAY)
        } else {
            holder.tvCustomName.text = "Озвучивается как: $customName"
            holder.tvCustomName.setTextColor(0xFF009688.toInt())
        }

        try {
            val icon = context.packageManager.getApplicationIcon(app.packageName)
            holder.ivIcon.setImageDrawable(icon)
        } catch (e: Exception) {
            holder.ivIcon.setImageResource(android.R.drawable.sym_def_app_icon)
        }

        // Клик по карандашу
        holder.btnEdit.setOnClickListener {
            onEditClick(app)
        }

        // Клик по динамику
        holder.btnPlay.setOnClickListener {
            onPlayClick(app)
        }
    }

    override fun getItemCount() = appList.size
}
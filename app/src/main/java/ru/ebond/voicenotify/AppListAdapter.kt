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
    private val onCheckedChange: (String, Boolean) -> Unit
) : RecyclerView.Adapter<AppListAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.appIcon)
        val name: TextView = view.findViewById(R.id.appName)
        val checkBox: CheckBox = view.findViewById(R.id.appCheckbox)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(context).inflate(R.layout.item_app, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val app = appList[position]

        // Устанавливаем название
        holder.name.text = app.appName

        // Устанавливаем иконку
        try {
            val icon = context.packageManager.getApplicationIcon(app.packageName)
            holder.icon.setImageDrawable(icon)
        } catch (e: Exception) {
            holder.icon.setImageResource(android.R.drawable.sym_def_app_icon)
        }

        // Убираем старый слушатель, чтобы избежать багов при прокрутке
        holder.checkBox.setOnCheckedChangeListener(null)
        holder.checkBox.isChecked = app.isChecked

        // Добавляем новый слушатель
        holder.checkBox.setOnCheckedChangeListener { _, isChecked ->
            app.isChecked = isChecked
            onCheckedChange(app.packageName, isChecked)
        }
    }

    override fun getItemCount() = appList.size
}
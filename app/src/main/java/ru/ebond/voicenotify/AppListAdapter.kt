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
    appList: List<AppInfo>,
    private val onCheckedChange: (String, Boolean) -> Unit,
    private val onLongClick: (AppInfo) -> Unit
) : RecyclerView.Adapter<AppListAdapter.ViewHolder>() {

    // Список, который отображается на экране
    private var filteredList: List<AppInfo> = appList.toList()

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivIcon: ImageView = view.findViewById(R.id.ivAppIcon)
        val tvName: TextView = view.findViewById(R.id.tvAppName)
        val cbSelected: CheckBox = view.findViewById(R.id.cbAppSelected)
    }

    // Метод для обновления списка (если понадобится поиск по приложениям)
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

        // Устанавливаем иконку приложения
        try {
            val icon = context.packageManager.getApplicationIcon(app.packageName)
            holder.ivIcon.setImageDrawable(icon)
        } catch (e: Exception) {
            // Если иконка не найдена, ставим стандартную
            holder.ivIcon.setImageResource(android.R.drawable.sym_def_app_icon)
        }

        // Снимаем старый слушатель, чтобы избежать багов при переиспользовании ячейки
        holder.cbSelected.setOnCheckedChangeListener(null)
        holder.cbSelected.isChecked = app.isChecked

        // Ставим новый слушатель на галочку
        holder.cbSelected.setOnCheckedChangeListener { _, isChecked ->
            app.isChecked = isChecked
            onCheckedChange(app.packageName, isChecked)
        }

        // Обработка обычного клика по всей карточке (переключает галочку)
        holder.itemView.setOnClickListener {
            holder.cbSelected.isChecked = !holder.cbSelected.isChecked
        }

        // Обработка долгого нажатия (для вызова диалога переименования)
        holder.itemView.setOnLongClickListener {
            onLongClick(app)
            true // Возвращаем true, чтобы обычный клик не сработал следом
        }
    }

    override fun getItemCount() = filteredList.size
}
package ru.ebond.voicenotify

import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class AppListActivity : AppCompatActivity() {

    private lateinit var adapter: AppListAdapter
    private val appList = mutableListOf<AppInfo>()
    private lateinit var prefs: android.content.SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_app_list)

        prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val savedApps = prefs.getStringSet("enabled_apps", emptySet()) ?: emptySet()

        val packages = packageManager.getInstalledPackages(0)
        for (pkg in packages) {
            if (pkg.packageName == packageName) continue
            val appInfo = pkg.applicationInfo ?: continue

            if (packageManager.getApplicationIcon(appInfo) != null) {
                val appName = packageManager.getApplicationLabel(appInfo).toString()
                val isChecked = savedApps.contains(pkg.packageName)
                appList.add(AppInfo(pkg.packageName, appName, isChecked))
            }
        }

        appList.sortBy { it.appName }

        val recyclerView = findViewById<RecyclerView>(R.id.recyclerView)
        recyclerView.layoutManager = LinearLayoutManager(this)

        adapter = AppListAdapter(
            context = this,
            appList = appList,
            onCheckedChange = { packageName, isChecked ->
                val currentSet = prefs.getStringSet("enabled_apps", emptySet())?.toMutableSet() ?: mutableSetOf()
                if (isChecked) currentSet.add(packageName) else currentSet.remove(packageName)
                prefs.edit().putStringSet("enabled_apps", currentSet).apply()
            },
            onLongClick = { appInfo ->
                // Вызываем диалог переименования
                showRenameDialog(appInfo)
            }
        )

        recyclerView.adapter = adapter
    }

    // ФУНКЦИЯ ДИАЛОГОВОГО ОКНА ДЛЯ ПЕРЕИМЕНОВАНИЯ
    private fun showRenameDialog(appInfo: AppInfo) {
        val currentCustomName = prefs.getString("custom_name_${appInfo.packageName}", "") ?: ""

        // Создаем поле ввода с отступами
        val input = EditText(this)
        input.setText(currentCustomName)
        input.hint = "По умолчанию: ${appInfo.appName}"
        input.inputType = InputType.TYPE_CLASS_TEXT

        val container = FrameLayout(this)
        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        )
        params.leftMargin = 60
        params.rightMargin = 60
        input.layoutParams = params
        container.addView(input)

        AlertDialog.Builder(this)
            .setTitle("Как озвучивать?")
            .setMessage("Приложение: ${appInfo.appName}\nВведите короткое название (например, ТГ). Очистите поле, чтобы вернуть стандартное.")
            .setView(container)
            .setPositiveButton("Сохранить") { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isEmpty()) {
                    // Если пусто — удаляем кастомное имя
                    prefs.edit().remove("custom_name_${appInfo.packageName}").apply()
                } else {
                    // Сохраняем новое имя
                    prefs.edit().putString("custom_name_${appInfo.packageName}", newName).apply()
                }
                Toast.makeText(this, "Название сохранено", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }
}
package ru.ebond.voicenotify

import android.content.Context
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class AppListActivity : AppCompatActivity() {

    private lateinit var adapter: AppListAdapter
    private val appList = mutableListOf<AppInfo>()
    private lateinit var prefs: android.content.SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1. Скрываем стандартную черную панель, чтобы она не перекрывала экран
        supportActionBar?.hide()

        // 2. Устанавливаем наш новый красивый макет
        setContentView(R.layout.activity_app_list)

        // 3. Загружаем сохраненные настройки
        prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val savedApps = prefs.getStringSet("enabled_apps", emptySet()) ?: emptySet()

        // 4. Получаем список всех установленных приложений
        val packages = packageManager.getInstalledPackages(0)
        for (pkg in packages) {
            // Пропускаем наше собственное приложение
            if (pkg.packageName == packageName) continue

            // Безопасно получаем информацию о приложении
            val appInfo = pkg.applicationInfo ?: continue

            // Берем только те приложения, у которых есть иконка (отсеиваем системный мусор)
            if (packageManager.getApplicationIcon(appInfo) != null) {
                val appName = packageManager.getApplicationLabel(appInfo).toString()
                val isChecked = savedApps.contains(pkg.packageName)
                appList.add(AppInfo(pkg.packageName, appName, isChecked))
            }
        }

        // 5. Сортируем по алфавиту (по названию)
        appList.sortBy { it.appName }

        // 6. Настраиваем список
        val recyclerView = findViewById<RecyclerView>(R.id.recyclerView)
        recyclerView.layoutManager = LinearLayoutManager(this)

        adapter = AppListAdapter(this, appList) { packageName, isChecked ->
            // Сохраняем изменения в память при клике на галочку
            val currentSet = prefs.getStringSet("enabled_apps", emptySet())?.toMutableSet() ?: mutableSetOf()
            if (isChecked) {
                currentSet.add(packageName)
            } else {
                currentSet.remove(packageName)
            }
            prefs.edit().putStringSet("enabled_apps", currentSet).apply()
        }

        recyclerView.adapter = adapter
    }
}
package ru.ebond.voicenotify

import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class SelectedAppsActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var adapter: SelectedAppsAdapter
    private val appList = mutableListOf<AppInfo>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_selected_apps)

        prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        loadSelectedApps()

        val recyclerView = findViewById<RecyclerView>(R.id.recyclerViewSelected)
        recyclerView.layoutManager = LinearLayoutManager(this)

        adapter = SelectedAppsAdapter(
            context = this,
            appList = appList,
            onEditClick = { appInfo -> showRenameDialog(appInfo) },
            onPlayClick = { appInfo ->
                val customName = prefs.getString("custom_name_${appInfo.packageName}", null)
                val textToSpeak = if (!customName.isNullOrBlank()) customName else appInfo.appName
                (application as VoiceNotifyApp).speakAppName(textToSpeak)
                Toast.makeText(this, "Озвучиваем: $textToSpeak", Toast.LENGTH_SHORT).show()
            }
        )
        recyclerView.adapter = adapter
    }

    private fun loadSelectedApps() {
        appList.clear()
        val savedApps = prefs.getStringSet("enabled_apps", emptySet()) ?: emptySet()
        val packages = packageManager.getInstalledPackages(0)
        for (pkg in packages) {
            if (savedApps.contains(pkg.packageName)) {
                val appInfo = pkg.applicationInfo ?: continue
                val appName = packageManager.getApplicationLabel(appInfo).toString()
                appList.add(AppInfo(pkg.packageName, appName, true))
            }
        }
        appList.sortBy { it.appName }
    }

    private fun showRenameDialog(appInfo: AppInfo) {
        val currentCustomName = prefs.getString("custom_name_${appInfo.packageName}", "") ?: ""
        val input = EditText(this)
        input.setText(currentCustomName)
        input.hint = "Оригинал: ${appInfo.appName}"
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

        val dialog = AlertDialog.Builder(this)
            .setTitle("Настройка озвучки")
            .setMessage("Введите название, которое услышите (например, ТГ). Очистите поле для сброса.")
            .setView(container)
            .setPositiveButton("Сохранить") { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isEmpty()) {
                    prefs.edit().remove("custom_name_${appInfo.packageName}").apply()
                } else {
                    prefs.edit().putString("custom_name_${appInfo.packageName}", newName).apply()
                }
                loadSelectedApps()
                adapter.notifyDataSetChanged()
                Toast.makeText(this, "Сохранено", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Прослушать", null)
            .setNegativeButton("Отмена", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                val preview = input.text.toString().trim().ifEmpty { appInfo.appName }
                (application as VoiceNotifyApp).speakAppName(preview)
            }
        }
        dialog.show()
    }
}
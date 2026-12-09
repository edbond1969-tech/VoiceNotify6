package ru.ebond.voicenotify

import android.app.AlertDialog
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText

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
        val savedContactsOnlyApps =
            prefs.getStringSet("app_selected_contacts_only_apps", emptySet()) ?: emptySet()

        val packages = packageManager.getInstalledPackages(0)
        for (pkg in packages) {
            if (pkg.packageName == packageName) continue
            val appInfo = pkg.applicationInfo ?: continue

            val isSystemApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isUpdatedSystemApp = (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            if (isSystemApp && !isUpdatedSystemApp) {
                continue
            }

            if (packageManager.getApplicationIcon(appInfo) != null) {
                val appName = packageManager.getApplicationLabel(appInfo).toString()
                val isChecked = savedApps.contains(pkg.packageName)
                val contactsOnly = savedContactsOnlyApps.contains(pkg.packageName)
                appList.add(AppInfo(pkg.packageName, appName, isChecked, contactsOnly))
            }
        }

        // Сначала уже выбранные приложения (по алфавиту), затем остальные (по алфавиту)
        appList.sortWith(
            compareByDescending<AppInfo> { it.isChecked }
                .thenBy { it.appName.lowercase() }
        )

        val recyclerView = findViewById<RecyclerView>(R.id.recyclerView)
        recyclerView.layoutManager = LinearLayoutManager(this)
        adapter = AppListAdapter(
            context = this,
            appList = appList,
            onCheckedChange = { packageName, isChecked ->
                val currentSet =
                    prefs.getStringSet("enabled_apps", emptySet())?.toMutableSet() ?: mutableSetOf()
                if (isChecked) currentSet.add(packageName) else currentSet.remove(packageName)
                prefs.edit().putStringSet("enabled_apps", currentSet.toSet()).apply()
            },
            onScopeChange = { packageName, onlySelected ->
                val scopeSet =
                    prefs.getStringSet("app_selected_contacts_only_apps", emptySet())?.toMutableSet()
                        ?: mutableSetOf()
                if (onlySelected) scopeSet.add(packageName) else scopeSet.remove(packageName)
                prefs.edit().putStringSet("app_selected_contacts_only_apps", scopeSet.toSet()).apply()
            },
            onLongClick = { appInfo ->
                showRenameDialog(appInfo)
            }
        )
        recyclerView.adapter = adapter

        val etSearch = findViewById<TextInputEditText>(R.id.etSearch)
        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                filter(s.toString())
            }
        })

        findViewById<MaterialButton>(R.id.btn_done).setOnClickListener {
            finish()
        }
    }

    private fun filter(query: String) {
        val filteredList = appList.filter {
            it.appName.contains(query, ignoreCase = true) ||
                    it.packageName.contains(query, ignoreCase = true)
        }
        adapter.updateList(filteredList)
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

        AlertDialog.Builder(this)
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
                Toast.makeText(this, "Сохранено", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }
}
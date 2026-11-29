package ru.ebond.voicenotify

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Скрываем стандартную черную панель
        supportActionBar?.hide()

        setContentView(R.layout.activity_main)

        // 1. АВТОМАТИЧЕСКИ ЗАПУСКАЕМ СЛУЖБУ
        val serviceIntent = Intent(this, KeepAliveService::class.java)
        ContextCompat.startForegroundService(this, serviceIntent)

        // 2. ПРОВЕРЯЕМ ДОСТУП К УВЕДОМЛЕНИЯМ
        if (!isNotificationServiceEnabled()) {
            Toast.makeText(this, "Пожалуйста, разрешите доступ к уведомлениям!", Toast.LENGTH_LONG).show()
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        }

        // 3. Кнопки перехода по экранам
        findViewById<Button>(R.id.btn_app_list).setOnClickListener {
            startActivity(Intent(this, AppListActivity::class.java))
        }

        findViewById<Button>(R.id.btn_selected_apps).setOnClickListener {
            startActivity(Intent(this, SelectedAppsActivity::class.java))
        }

        findViewById<Button>(R.id.btn_voice_settings).setOnClickListener {
            startActivity(Intent(this, VoiceSettingsActivity::class.java))
        }

        findViewById<Button>(R.id.btn_user_guide).setOnClickListener {
            startActivity(Intent(this, UserGuideActivity::class.java))
        }

        // 4. Кнопка батареи
        findViewById<Button>(R.id.btn_battery_optimization).setOnClickListener {
            showBatteryOptimizationDialog()
        }
    }

    // =========================================================================
    // ДИАЛОГОВОЕ ОКНО ДЛЯ БАТАРЕИ
    // =========================================================================
    private fun showBatteryOptimizationDialog() {
        AlertDialog.Builder(this)
            .setTitle("Важно для стабильной работы!")
            .setMessage(
                "Чтобы приложение не переставало читать уведомления, когда телефон в кармане, ему нужна фоновая активность.\n\n" +
                        "👉 Инструкция для разных телефонов:\n" +
                        "• Xiaomi / Redmi: Настройки -> Приложения -> VoiceNotify -> Автозапуск.\n" +
                        "• Realme / Oppo: Настройки -> Батарея -> Оптимизация -> VoiceNotify -> Не оптимизировать.\n" +
                        "• Huawei / Honor: Настройки -> Батарея -> Запуск приложений -> VoiceNotify.\n" +
                        "• Samsung: Настройки -> Уход за устройством -> Батарея -> Ограничения.\n\n" +
                        "Нажмите «Перейти в настройки», чтобы открыть экран приложения."
            )
            .setPositiveButton("Перейти в настройки") { _, _ -> openBatterySettingsUniversal() }
            .setNegativeButton("Понятно", null)
            .show()
    }

    private fun openBatterySettingsUniversal() {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            intent.data = Uri.parse("package:$packageName")
            startActivity(intent)
            return
        } catch (e: Exception) {}

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                intent.data = Uri.parse("package:$packageName")
                startActivity(intent)
                return
            } catch (e: Exception) {}
        }

        try {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            return
        } catch (e: Exception) {}

        Toast.makeText(this, "Найдите VoiceNotify в настройках телефона вручную.", Toast.LENGTH_LONG).show()
    }

    // Проверка разрешения на уведомления
    private fun isNotificationServiceEnabled(): Boolean {
        val pkgName = packageName
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        return flat != null && flat.contains(pkgName)
    }
}
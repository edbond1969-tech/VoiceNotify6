package ru.ebond.voicenotify

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // СКРЫВАЕМ ЧЕРНУЮ ПАНЕЛЬ С НАЗВАНИЕМ
        supportActionBar?.hide()

        setContentView(R.layout.activity_main)

        // 1. АВТОМАТИЧЕСКИ ЗАПУСКАЕМ СЛУЖБУ ПРИ ОТКРЫТИИ ПРИЛОЖЕНИЯ
        val serviceIntent = Intent(this, KeepAliveService::class.java)
        ContextCompat.startForegroundService(this, serviceIntent)

        // 2. ПРОВЕРЯЕМ ДОСТУП К УВЕДОМЛЕНИЯМ
        if (!isNotificationServiceEnabled()) {
            Toast.makeText(this, "Пожалуйста, разрешите доступ к уведомлениям!", Toast.LENGTH_LONG).show()
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        }

        // 3. Кнопка перехода к списку ВСЕХ приложений (для выбора галочками)
        findViewById<Button>(R.id.btn_app_list).setOnClickListener {
            startActivity(Intent(this, AppListActivity::class.java))
        }

        // 4. НОВОЕ: Кнопка перехода к списку ВЫБРАННЫХ приложений (для переименования)
        findViewById<Button>(R.id.btn_selected_apps).setOnClickListener {
            startActivity(Intent(this, SelectedAppsActivity::class.java))
        }

        // 5. Кнопка настроек голоса
        findViewById<Button>(R.id.btn_voice_settings).setOnClickListener {
            startActivity(Intent(this, VoiceSettingsActivity::class.java))
        }

        // 6. Кнопка отключения оптимизации батареи
        findViewById<Button>(R.id.btn_battery_optimization).setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                intent.data = Uri.parse("package:$packageName")
                startActivity(intent)
            }
        }
    }

    // Вспомогательная функция: проверяет, включен ли доступ к уведомлениям
    private fun isNotificationServiceEnabled(): Boolean {
        val pkgName = packageName
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        return flat != null && flat.contains(pkgName)
    }
}
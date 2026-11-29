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

        // 1. Скрываем стандартную черную панель
        supportActionBar?.hide()

        setContentView(R.layout.activity_main)

        // 2. АВТОМАТИЧЕСКИ ЗАПУСКАЕМ СЛУЖБУ ПРИ ОТКРЫТИИ ПРИЛОЖЕНИЯ
        val serviceIntent = Intent(this, KeepAliveService::class.java)
        ContextCompat.startForegroundService(this, serviceIntent)

        // 3. ПРОВЕРЯЕМ ДОСТУП К УВЕДОМЛЕНИЯМ
        if (!isNotificationServiceEnabled()) {
            Toast.makeText(this, "Пожалуйста, разрешите доступ к уведомлениям!", Toast.LENGTH_LONG).show()
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        }

        // 4. Кнопка перехода к списку ВСЕХ приложений
        findViewById<Button>(R.id.btn_app_list).setOnClickListener {
            startActivity(Intent(this, AppListActivity::class.java))
        }

        // 5. Кнопка перехода к списку ВЫБРАННЫХ приложений
        findViewById<Button>(R.id.btn_selected_apps).setOnClickListener {
            startActivity(Intent(this, SelectedAppsActivity::class.java))
        }

        // 6. Кнопка настроек голоса
        findViewById<Button>(R.id.btn_voice_settings).setOnClickListener {
            startActivity(Intent(this, VoiceSettingsActivity::class.java))
        }

        // 7. Универсальная кнопка отключения оптимизации батареи
        findViewById<Button>(R.id.btn_battery_optimization).setOnClickListener {
            showBatteryOptimizationDialog()
        }
    }

    // =========================================================================
    // ДИАЛОГОВОЕ ОКНО С ИНСТРУКЦИЕЙ ДЛЯ БАТАРЕИ
    // =========================================================================
    private fun showBatteryOptimizationDialog() {
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Важно для стабильной работы!")
        builder.setMessage(
            "Чтобы приложение не переставало читать уведомления, когда телефон находится в кармане, ему нужна фоновая активность.\n\n" +
                    "👉 Инструкция для разных телефонов:\n" +
                    "• Xiaomi / Redmi: Настройки -> Приложения -> VoiceNotify -> Автозапуск.\n" +
                    "• Realme / Oppo: Настройки -> Батарея -> Оптимизация -> VoiceNotify -> Не оптимизировать.\n" +
                    "• Huawei / Honor: Настройки -> Батарея -> Запуск приложений -> VoiceNotify (управлять вручную).\n" +
                    "• Samsung: Настройки -> Уход за устройством -> Батарея -> Ограничения фоновой активности.\n\n" +
                    "Нажмите «Перейти в настройки», чтобы открыть экран приложения."
        )

        // Кнопка "Перейти в настройки"
        builder.setPositiveButton("Перейти в настройки") { _, _ ->
            openBatterySettingsUniversal()
        }

        // Кнопка "Понятно"
        builder.setNegativeButton("Понятно", null)

        builder.show()
    }

    // =========================================================================
    // УНИВЕРСАЛЬНЫЙ ПЕРЕХОД В НАСТРОЙКИ (Работает на всех телефонах)
    // =========================================================================
    private fun openBatterySettingsUniversal() {
        // ПОПЫТКА 1: Экран "Информация о приложении" (Работает на 100% телефонов, включая Realme)
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            intent.data = Uri.parse("package:$packageName")
            startActivity(intent)
            return
        } catch (e: Exception) {
            // Если не вышло, пробуем следующий способ
        }

        // ПОПЫТКА 2: Прямой запрос на отключение оптимизации (Для чистого Android)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                intent.data = Uri.parse("package:$packageName")
                startActivity(intent)
                return
            } catch (e: Exception) {
                // Если не вышло, пробуем следующий способ
            }
        }

        // ПОПЫТКА 3: Общий список настроек батареи
        try {
            val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            startActivity(intent)
            return
        } catch (e: Exception) {
            // Если вообще ничего не работает
        }

        // ЕСЛИ ВСЁ УПАЛО
        Toast.makeText(this, "Не удалось открыть настройки автоматически. Пожалуйста, найдите VoiceNotify в настройках телефона вручную.", Toast.LENGTH_LONG).show()
    }

    // =========================================================================
    // Вспомогательная функция: проверяет, включен ли доступ к уведомлениям
    // =========================================================================
    private fun isNotificationServiceEnabled(): Boolean {
        val pkgName = packageName
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        return flat != null && flat.contains(pkgName)
    }
}
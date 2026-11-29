package ru.ebond.voicenotify

import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_main)

        prefs = getSharedPreferences("VoiceNotifyPrefs", MODE_PRIVATE)

        // 1. ЗАПУСКАЕМ СЛУЖБУ
        val serviceIntent = Intent(this, KeepAliveService::class.java)
        ContextCompat.startForegroundService(this, serviceIntent)

        // 2. ПРОВЕРКА ПОДПИСКИ (Пробный период / Pro)
        checkSubscriptionStatus()

        // 3. ПРОВЕРКА ДОСТУПА К УВЕДОМЛЕНИЯМ
        if (!isNotificationServiceEnabled()) {
            Toast.makeText(this, "Пожалуйста, разрешите доступ к уведомлениям!", Toast.LENGTH_LONG).show()
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        }

        // 4. Кнопки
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

        findViewById<Button>(R.id.btn_battery_optimization).setOnClickListener {
            showBatteryOptimizationDialog()
        }
    }

    // =========================================================================
    // ЛОГИКА ПРОБНОГО ПЕРИОДА
    // =========================================================================
    private fun checkSubscriptionStatus() {
        val tvStatus = findViewById<TextView>(R.id.tvSubscriptionStatus)
        val tvDetails = findViewById<TextView>(R.id.tvSubscriptionDetails)
        val btnBuy = findViewById<Button>(R.id.btn_buy_pro)

        // Проверяем, оплачен ли Pro
        val isPro = prefs.getBoolean("is_pro", false)

        if (isPro) {
            // Если куплено — прячем всё, что связано с пробником
            tvStatus.text = "Pro версия активна"
            tvStatus.setTextColor(0xFF059669.toInt()) // Зеленый
            tvDetails.text = "Спасибо за поддержку! Все функции доступны без ограничений."
            btnBuy.visibility = android.view.View.GONE
            return
        }

        // Если не куплено, проверяем время установки
        var firstLaunch = prefs.getLong("first_launch_time", 0)
        if (firstLaunch == 0L) {
            // Если приложение запущено впервые, запоминаем дату
            firstLaunch = System.currentTimeMillis()
            prefs.edit().putLong("first_launch_time", firstLaunch).apply()
        }

        // Считаем, сколько дней прошло
        val daysPassed = ((System.currentTimeMillis() - firstLaunch) / (1000 * 60 * 60 * 24)).toInt()
        val trialDays = 3
        val daysLeft = trialDays - daysPassed

        if (daysLeft > 0) {
            tvStatus.text = "Пробный период"
            tvDetails.text = "Осталось $daysLeft дн. бесплатного доступа."
            btnBuy.visibility = android.view.View.VISIBLE
        } else {
            tvStatus.text = "Пробный период истек"
            tvStatus.setTextColor(0xFFBA1A1A.toInt()) // Красный
            tvDetails.text = "Озвучка приостановлена. Оформите Pro для продолжения."
            btnBuy.visibility = android.view.View.VISIBLE
        }

        // Обработчик кнопки оплаты (ИМИТАЦИЯ)
        btnBuy.setOnClickListener {
            showPaymentDialog()
        }
    }

    private fun showPaymentDialog() {
        AlertDialog.Builder(this)
            .setTitle("Покупка Pro версии")
            .setMessage("Здесь будет подключена оплата через ЮKassa или RuStore. Сейчас это тестовый режим.\n\nНажмите «Оплатить», чтобы разблокировать Pro навсегда.")
            .setPositiveButton("Оплатить (Тест)") { _, _ ->
                // Сохраняем флаг, что пользователь купил Pro
                prefs.edit().putBoolean("is_pro", true).apply()
                Toast.makeText(this, "Оплата прошла успешно! Pro активирована.", Toast.LENGTH_LONG).show()
                checkSubscriptionStatus() // Обновляем экран
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    // =========================================================================
    // ОСТАЛЬНЫЕ ФУНКЦИИ (Батарея и Проверка разрешений)
    // =========================================================================
    private fun showBatteryOptimizationDialog() {
        AlertDialog.Builder(this)
            .setTitle("Важно для стабильной работы!")
            .setMessage("Чтобы приложение не переставало читать уведомления, когда телефон в кармане, ему нужна фоновая активность.\n\nНажмите «Перейти в настройки», чтобы открыть экран приложения.")
            .setPositiveButton("Перейти в настройки") { _, _ -> openBatterySettingsUniversal() }
            .setNegativeButton("Понятно", null)
            .show()
    }

    private fun openBatterySettingsUniversal() {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            intent.data = Uri.parse("package:$packageName")
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Найдите VoiceNotify в настройках телефона вручную.", Toast.LENGTH_LONG).show()
        }
    }

    private fun isNotificationServiceEnabled(): Boolean {
        val pkgName = packageName
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        return flat != null && flat.contains(pkgName)
    }
}
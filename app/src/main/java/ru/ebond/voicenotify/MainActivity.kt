package ru.ebond.voicenotify

import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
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

        // 1. Запускаем службу
        val serviceIntent = Intent(this, KeepAliveService::class.java)
        ContextCompat.startForegroundService(this, serviceIntent)

        // 2. Проверка подписки (3 дня бесплатно / Pro)
        checkSubscriptionStatus()

        // 3. Проверка доступа к уведомлениям
        if (!isNotificationServiceEnabled()) {
            Toast.makeText(this, "Пожалуйста, разрешите доступ к уведомлениям!", Toast.LENGTH_LONG).show()
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        }

        // 4. Кнопки навигации
        findViewById<Button>(R.id.btn_app_list).setOnClickListener {
            startActivity(Intent(this, AppListActivity::class.java))
        }

        findViewById<Button>(R.id.btn_selected_apps).setOnClickListener {
            startActivity(Intent(this, SelectedAppsActivity::class.java))
        }

        findViewById<Button>(R.id.btn_contacts).setOnClickListener {
            startActivity(Intent(this, ContactsActivity::class.java))
        }

        findViewById<Button>(R.id.btn_voice_settings).setOnClickListener {
            startActivity(Intent(this, VoiceSettingsActivity::class.java))
        }

        findViewById<Button>(R.id.btn_audio_quiet).setOnClickListener {
            startActivity(Intent(this, AudioQuietActivity::class.java))
        }

        findViewById<Button>(R.id.btn_user_guide).setOnClickListener {
            startActivity(Intent(this, UserGuideActivity::class.java))
        }

        findViewById<Button>(R.id.btn_battery_optimization).setOnClickListener {
            showBatteryOptimizationDialog()
        }
    }

    private fun checkSubscriptionStatus() {
        val cardSubscription = findViewById<View>(R.id.cardSubscription)
        val tvStatus = findViewById<TextView>(R.id.tvSubscriptionStatus)
        val tvDetails = findViewById<TextView>(R.id.tvSubscriptionDetails)
        val btnBuy = findViewById<Button>(R.id.btn_buy_pro)

        val isPro = prefs.getBoolean("is_pro", false) || TrialManager.isPro(this)

        if (isPro) {
            cardSubscription.visibility = View.VISIBLE
            tvStatus.text = "Pro версия активна"
            tvStatus.setTextColor(0xFF059669.toInt())
            tvDetails.visibility = View.GONE
            btnBuy.visibility = View.GONE
            return
        }

        cardSubscription.visibility = View.VISIBLE
        tvDetails.visibility = View.VISIBLE

        var firstLaunch = prefs.getLong("first_launch_time", 0L)
        if (firstLaunch == 0L) {
            firstLaunch = System.currentTimeMillis()
            prefs.edit().putLong("first_launch_time", firstLaunch).apply()
        }

        val daysPassed = ((System.currentTimeMillis() - firstLaunch) / (1000L * 60L * 60L * 24L)).toInt()
        val trialDays = 3
        val daysLeft = trialDays - daysPassed

        if (daysLeft > 0) {
            tvStatus.text = "Пробный период: $daysLeft дн. бесплатно"
            tvStatus.setTextColor(0xFF101828.toInt())
            tvDetails.text = "Все настройки доступны всегда. Без оплаты после 3 дней озвучка приостанавливается."
            btnBuy.visibility = View.VISIBLE
        } else {
            tvStatus.text = "Пробный период истек"
            tvStatus.setTextColor(0xFFBA1A1A.toInt())
            tvDetails.text = "Все настройки открыты, но озвучка приостановлена. Оформите Pro для продолжения."
            btnBuy.visibility = View.VISIBLE
        }

        btnBuy.setOnClickListener {
            showPaymentDialog()
        }
    }

    private fun showPaymentDialog() {
        AlertDialog.Builder(this)
            .setTitle("Покупка Pro версии")
            .setMessage("Здесь подключается оплата через RuStore Pay.\n\nНажмите «Оплатить», чтобы разблокировать Pro навсегда.")
            .setPositiveButton("Оплатить (Тест)") { _, _ ->
                prefs.edit().putBoolean("is_pro", true).apply()
                TrialManager.setPro(this, true)
                Toast.makeText(this, "Оплата прошла успешно! Pro активирована.", Toast.LENGTH_LONG).show()
                checkSubscriptionStatus()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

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
package ru.ebond.voicenotify

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.materialswitch.MaterialSwitch

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var switchMasterVoice: MaterialSwitch

    private val requestNotifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_main)

        prefs = getSharedPreferences("VoiceNotifyPrefs", MODE_PRIVATE)
        TrialManager.initTrial(this)
        switchMasterVoice = findViewById(R.id.switchMasterVoice)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestNotifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val isMasterEnabled = prefs.getBoolean("master_voice_enabled", true)
        if (isMasterEnabled) {
            ContextCompat.startForegroundService(this, Intent(this, KeepAliveService::class.java))
        }

        if (!isNotificationServiceEnabled()) {
            Toast.makeText(this, "Пожалуйста, разрешите доступ к уведомлениям!", Toast.LENGTH_LONG).show()
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        }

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

        findViewById<Button>(R.id.btnFixServiceStatus).setOnClickListener {
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        }
    }

    override fun onResume() {
        super.onResume()
        bindMasterSwitch()
        updateServiceStatusCard()
        updateActionSummaries()
        checkSubscriptionStatus()
    }

    private fun bindMasterSwitch() {
        switchMasterVoice.setOnCheckedChangeListener(null)
        switchMasterVoice.isChecked = prefs.getBoolean("master_voice_enabled", true)
        switchMasterVoice.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("master_voice_enabled", isChecked).apply()
            val serviceIntent = Intent(this, KeepAliveService::class.java)
            if (isChecked) {
                ContextCompat.startForegroundService(this, serviceIntent)
                Toast.makeText(this, "Озвучка уведомлений включена", Toast.LENGTH_SHORT).show()
            } else {
                (application as VoiceNotifyApp).stopSpeaking()
                stopService(serviceIntent)
                Toast.makeText(this, "Приложение на паузе", Toast.LENGTH_SHORT).show()
            }
            updateServiceStatusCard()
        }
    }

    private fun updateServiceStatusCard() {
        val tvTitle = findViewById<TextView>(R.id.tvServiceStatusTitle)
        val tvSub = findViewById<TextView>(R.id.tvServiceStatusSubtitle)
        val btnFix = findViewById<Button>(R.id.btnFixServiceStatus)
        val isMasterEnabled = prefs.getBoolean("master_voice_enabled", true)

        when {
            !isMasterEnabled -> {
                tvTitle.text = "Приложение на паузе"
                tvTitle.setTextColor(ContextCompat.getColor(this, R.color.vn_warning))
                tvSub.text = "Озвучка отключена. Переключите тумблер, чтобы возобновить"
                btnFix.visibility = View.GONE
            }
            isNotificationServiceEnabled() -> {
                tvTitle.text = "Приложение активно"
                tvTitle.setTextColor(ContextCompat.getColor(this, R.color.vn_success))
                tvSub.text = if (isBatteryIgnored()) {
                    "Доступ выдан · батарея без ограничений"
                } else {
                    "Доступ выдан · отключите оптимизацию батареи для надёжности"
                }
                btnFix.visibility = View.GONE
            }
            else -> {
                tvTitle.text = "Требуется доступ к уведомлениям"
                tvTitle.setTextColor(ContextCompat.getColor(this, R.color.vn_warning))
                tvSub.text = "Нажмите «Включить», чтобы приложение слышало уведомления"
                btnFix.visibility = View.VISIBLE
            }
        }
    }

    private fun updateActionSummaries() {
        val enabledAppsCount = (prefs.getStringSet("enabled_apps", emptySet()) ?: emptySet()).size
        findViewById<Button>(R.id.btn_app_list).text = if (enabledAppsCount > 0) {
            "Выбрать приложения для озвучки ($enabledAppsCount)"
        } else {
            "Выбрать приложения для озвучки"
        }

        val contactsEnabled = prefs.getBoolean("speak_contacts_enabled", false)
        val contactsMode = prefs.getString("contacts_mode", "selected_only") ?: "selected_only"
        val contactsCount = (prefs.getStringSet("enabled_contacts", emptySet()) ?: emptySet()).size
        findViewById<Button>(R.id.btn_contacts).text = when {
            !contactsEnabled -> "Контакты для озвучки (выкл.)"
            contactsMode == "all" -> "Контакты для озвучки (все)"
            else -> "Контакты для озвучки ($contactsCount)"
        }

        val audioRule = prefs.getString("audio_route_rule", "all") ?: "all"
        val quietEnabled = prefs.getBoolean("quiet_enabled", false)
        val audioLabel = when (audioRule) {
            "headphones_only" -> "наушники"
            "bluetooth_only" -> "Bluetooth"
            else -> "всегда"
        }
        val quietLabel = if (quietEnabled) "тихие часы вкл." else "тихие часы выкл."
        findViewById<Button>(R.id.btn_audio_quiet).text = "Наушники ($audioLabel) и $quietLabel"

        findViewById<Button>(R.id.btn_battery_optimization).text = if (isBatteryIgnored()) {
            "Оптимизация батареи: отключена ✓"
        } else {
            "Отключить оптимизацию батареи"
        }
    }

    private fun checkSubscriptionStatus() {
        val cardSubscription = findViewById<View>(R.id.cardSubscription)
        val tvStatus = findViewById<TextView>(R.id.tvSubscriptionStatus)
        val tvDetails = findViewById<TextView>(R.id.tvSubscriptionDetails)
        val btnBuy = findViewById<Button>(R.id.btn_buy_pro)

        if (TrialManager.isPro(this)) {
            cardSubscription.visibility = View.VISIBLE
            tvStatus.text = "Pro версия активна"
            tvStatus.setTextColor(0xFF059669.toInt())
            tvDetails.visibility = View.GONE
            btnBuy.visibility = View.GONE
            return
        }

        cardSubscription.visibility = View.VISIBLE
        tvDetails.visibility = View.VISIBLE

        val daysLeft = TrialManager.getDaysLeft(this)
        if (daysLeft > 0) {
            tvStatus.text = "Пробный период: $daysLeft дн. бесплатно"
            tvStatus.setTextColor(0xFF101828.toInt())
            tvDetails.text = "Все настройки доступны всегда. Без оплаты после 3 дней озвучка приостанавливается."
            btnBuy.visibility = View.VISIBLE
        } else {
            tvStatus.text = "Пробный период истёк"
            tvStatus.setTextColor(0xFFBA1A1A.toInt())
            tvDetails.text = "Все настройки открыты, но озвучка приостановлена. Оформите Pro для продолжения."
            btnBuy.visibility = View.VISIBLE
        }

        btnBuy.setOnClickListener { showPaymentDialog() }
    }

    private fun showPaymentDialog() {
        AlertDialog.Builder(this)
            .setTitle("Покупка Pro версии")
            .setMessage("Здесь подключается оплата через RuStore Pay.\n\nНажмите «Оплатить», чтобы разблокировать Pro навсегда.")
            .setPositiveButton("Оплатить (Тест)") { _, _ ->
                TrialManager.setPro(this, true)
                Toast.makeText(this, "Оплата прошла успешно! Pro активирована.", Toast.LENGTH_LONG).show()
                checkSubscriptionStatus()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun showBatteryOptimizationDialog() {
        if (isBatteryIgnored()) {
            Toast.makeText(this, "Оптимизация батареи уже отключена для этого приложения", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Важно для стабильной работы!")
            .setMessage("Чтобы приложение не переставало озвучивать уведомления в кармане, разрешите работу без ограничений батареи.")
            .setPositiveButton("Разрешить") { _, _ -> openBatterySettingsUniversal() }
            .setNegativeButton("Понятно", null)
            .show()
    }

    private fun openBatterySettingsUniversal() {
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            })
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$packageName")
                })
            } catch (_: Exception) {
                Toast.makeText(this, "Откройте настройки батареи для приложения вручную.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun isBatteryIgnored(): Boolean {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun isNotificationServiceEnabled(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        return flat != null && flat.contains(packageName)
    }
}
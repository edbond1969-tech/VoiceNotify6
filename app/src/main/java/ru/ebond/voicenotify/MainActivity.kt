package ru.ebond.voicenotify

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch

class MainActivity : AppCompatActivity() {

    private lateinit var tvServiceStatusTitle: TextView
    private lateinit var tvProBadge: TextView
    private lateinit var tvServiceStatusSubtitle: TextView
    private lateinit var btnFixServiceStatus: MaterialButton
    private lateinit var switchMasterVoice: MaterialSwitch

    private lateinit var tvBatteryTitle: TextView
    private lateinit var tvBatterySubtitle: TextView
    private lateinit var btnBatteryOptimization: MaterialButton

    private lateinit var cardSubscription: View
    private lateinit var tvSubscriptionStatus: TextView
    private lateinit var tvSubscriptionDetails: TextView
    private lateinit var btnBuyPro: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_main)

        TrialManager.initTrial(this)
        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        if (!prefs.contains("first_launch_time")) {
            prefs.edit().putLong("first_launch_time", System.currentTimeMillis()).apply()
        }

        tvServiceStatusTitle = findViewById(R.id.tvServiceStatusTitle)
        tvProBadge = findViewById(R.id.tvProBadge)
        tvServiceStatusSubtitle = findViewById(R.id.tvServiceStatusSubtitle)
        btnFixServiceStatus = findViewById(R.id.btnFixServiceStatus)
        switchMasterVoice = findViewById(R.id.switchMasterVoice)

        tvBatteryTitle = findViewById(R.id.tvBatteryTitle)
        tvBatterySubtitle = findViewById(R.id.tvBatterySubtitle)
        btnBatteryOptimization = findViewById(R.id.btn_battery_optimization)

        cardSubscription = findViewById(R.id.cardSubscription)
        tvSubscriptionStatus = findViewById(R.id.tvSubscriptionStatus)
        tvSubscriptionDetails = findViewById(R.id.tvSubscriptionDetails)
        btnBuyPro = findViewById(R.id.btn_buy_pro)

        // Шапка: Инструкция и быстрый Тест
        findViewById<View>(R.id.btn_user_guide).setOnClickListener {
            startActivity(Intent(this, UserGuideActivity::class.java))
        }

        findViewById<View>(R.id.btn_test_home).setOnClickListener {
            if (!isTrialOrProActive()) {
                Toast.makeText(
                    this,
                    "Пробный период завершён. Оформите Pro для озвучки.",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }
            (application as VoiceNotifyApp).speakAppName("Телеграм. Так звучит входящее уведомление")
        }

        // Быстрая кнопка дезактивации / паузы
        val masterEnabled = prefs.getBoolean("voice_master_enabled", true)
        switchMasterVoice.isChecked = masterEnabled
        if (masterEnabled && isNotificationServiceEnabled()) {
            startKeepAliveServiceSafe()
        }

        switchMasterVoice.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("voice_master_enabled", isChecked).apply()
            if (isChecked) {
                if (isNotificationServiceEnabled()) {
                    startKeepAliveServiceSafe()
                }
                Toast.makeText(this, "Озвучка уведомлений включена", Toast.LENGTH_SHORT).show()
            } else {
                stopService(Intent(this, KeepAliveService::class.java))
                Toast.makeText(this, "Озвучка поставлена на паузу", Toast.LENGTH_SHORT).show()
            }
            updateServiceStatus()
        }

        btnFixServiceStatus.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        // Работа с батареей (оставлена только на главном экране)
        btnBatteryOptimization.setOnClickListener {
            handleBatteryOptimizationClick()
        }

        // Оформление Pro
        btnBuyPro.setOnClickListener {
            launchRuStorePurchase()
        }

        // Сетка 2x2 + нижняя строка
        findViewById<View>(R.id.btn_app_list).setOnClickListener {
            startActivity(Intent(this, AppListActivity::class.java))
        }

        findViewById<View>(R.id.btn_selected_apps).setOnClickListener {
            startActivity(Intent(this, SelectedAppsActivity::class.java))
        }

        findViewById<View>(R.id.btn_contacts).setOnClickListener {
            startActivity(Intent(this, ContactsActivity::class.java))
        }

        findViewById<View>(R.id.btn_voice_settings).setOnClickListener {
            startActivity(Intent(this, VoiceSettingsActivity::class.java))
        }

        findViewById<View>(R.id.btn_audio_quiet).setOnClickListener {
            startActivity(Intent(this, AudioQuietActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        updateServiceStatus()
        updateBatteryStatus()
        checkSubscriptionStatus()
    }

    private fun updateServiceStatus() {
        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val masterEnabled = prefs.getBoolean("voice_master_enabled", true)
        val accessGranted = isNotificationServiceEnabled()

        when {
            !masterEnabled -> {
                tvServiceStatusTitle.text = "Озвучка на паузе"
                tvServiceStatusTitle.setTextColor(ContextCompat.getColor(this, R.color.vn_warning))
                tvServiceStatusSubtitle.text = "Все уведомления сейчас игнорируются"
                btnFixServiceStatus.visibility = View.GONE
            }
            !accessGranted -> {
                tvServiceStatusTitle.text = "Нет доступа к уведомлениям"
                tvServiceStatusTitle.setTextColor(ContextCompat.getColor(this, R.color.vn_warning))
                tvServiceStatusSubtitle.text = "Выдайте разрешение, чтобы приложение слышало уведомления"
                btnFixServiceStatus.visibility = View.VISIBLE
            }
            else -> {
                tvServiceStatusTitle.text = "Озвучка активна"
                tvServiceStatusTitle.setTextColor(ContextCompat.getColor(this, R.color.vn_success))
                val count = (prefs.getStringSet("enabled_apps", emptySet()) ?: emptySet()).size
                tvServiceStatusSubtitle.text = "Доступ включён · Выбрано приложений: $count"
                btnFixServiceStatus.visibility = View.GONE
            }
        }
    }

    private fun updateBatteryStatus() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val ignoring = pm.isIgnoringBatteryOptimizations(packageName)

        if (ignoring) {
            tvBatteryTitle.text = "Работа в фоновом режиме включена"
            tvBatteryTitle.setTextColor(ContextCompat.getColor(this, R.color.vn_success))
            tvBatterySubtitle.text = "Без ограничений батареи — озвучка не усыпляется в фоне"

            btnBatteryOptimization.text = "Проверить"
            btnBatteryOptimization.setTextColor(ContextCompat.getColor(this, R.color.vn_text_secondary))
            btnBatteryOptimization.iconTint =
                ColorStateList.valueOf(ContextCompat.getColor(this, R.color.vn_success))
            btnBatteryOptimization.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(this, R.color.vn_bg_subtle))
        } else {
            tvBatteryTitle.text = "Оптимизация батареи"
            tvBatteryTitle.setTextColor(ContextCompat.getColor(this, R.color.vn_warning))
            tvBatterySubtitle.text = "Нужно включить для стабильной работы в фоновом режиме"

            btnBatteryOptimization.text = "Включить"
            btnBatteryOptimization.setTextColor(ContextCompat.getColor(this, R.color.vn_warning))
            btnBatteryOptimization.iconTint =
                ColorStateList.valueOf(ContextCompat.getColor(this, R.color.vn_warning))
            btnBatteryOptimization.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(this, R.color.vn_warning_tint))
        }
    }

    @SuppressLint("BatteryLife")
    private fun handleBatteryOptimizationClick() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (pm.isIgnoringBatteryOptimizations(packageName)) {
            AlertDialog.Builder(this)
                .setTitle("Работа в фоновом режиме включена")
                .setMessage(
                    "Приложение уже работает без ограничений батареи. " +
                            "На смартфонах Xiaomi, Samsung и Huawei при необходимости также " +
                            "проверьте «Автозапуск» в системных настройках."
                )
                .setPositiveButton("Системные настройки") { _, _ ->
                    openBatterySettingsFallback()
                }
                .setNegativeButton("Закрыть", null)
                .show()
            return
        }

        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        } catch (_: Exception) {
            openBatterySettingsFallback()
        }
    }

    private fun openBatterySettingsFallback() {
        try {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun checkSubscriptionStatus() {
        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val isPro = prefs.getBoolean("is_pro", false) || TrialManager.isPro(this)

        if (isPro) {
            tvProBadge.visibility = View.VISIBLE
            cardSubscription.visibility = View.GONE
            return
        }

        tvProBadge.visibility = View.GONE
        cardSubscription.visibility = View.VISIBLE

        val firstLaunch = prefs.getLong("first_launch_time", System.currentTimeMillis())
        val daysPassed = (System.currentTimeMillis() - firstLaunch) / (1000L * 60L * 60L * 24L)
        val daysLeft = (3L - daysPassed).coerceAtLeast(0L)

        if (daysLeft > 0L) {
            tvSubscriptionStatus.text = "Пробный период: $daysLeft дн."
            tvSubscriptionStatus.setTextColor(ContextCompat.getColor(this, R.color.vn_text_primary))
            tvSubscriptionDetails.text = "Настройки доступны всегда"
        } else {
            tvSubscriptionStatus.text = "Пробный период завершён"
            tvSubscriptionStatus.setTextColor(ContextCompat.getColor(this, R.color.vn_warning))
            tvSubscriptionDetails.text = "Настройки открыты · для озвучки нужен Pro"
        }
    }

    private fun isTrialOrProActive(): Boolean {
        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("is_pro", false) || TrialManager.isPro(this)) return true
        val firstLaunch = prefs.getLong("first_launch_time", System.currentTimeMillis())
        val daysPassed = (System.currentTimeMillis() - firstLaunch) / (1000L * 60L * 60L * 24L)
        return daysPassed < 3L
    }

    private fun isNotificationServiceEnabled(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        return !flat.isNullOrEmpty() && flat.contains(packageName)
    }

    private fun startKeepAliveServiceSafe() {
        try {
            val intent = Intent(this, KeepAliveService::class.java)
            ContextCompat.startForegroundService(this, intent)
        } catch (_: Exception) {
            // Игнорируем ограничения фона на некоторых прошивках при старте
        }
    }

    private fun launchRuStorePurchase() {
        // TODO: Подставьте сюда ваш вызов оплаты RuStore Pay из предыдущего MainActivity.kt
        Toast.makeText(this, "Открытие оплаты Pro в RuStore...", Toast.LENGTH_SHORT).show()
    }
}
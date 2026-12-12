package ru.ebond.voicenotify

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import ru.rustore.sdk.pay.IntentInteractor
import ru.rustore.sdk.pay.RuStorePayClient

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

    private val intentInteractor: IntentInteractor by lazy {
        RuStorePayClient.instance.getIntentInteractor()
    }

    private val requestPostNotificationsLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted && VoiceNotifyState.isMasterEnabled(this) &&
                VoiceNotifyState.isNotificationAccessGranted(this)
            ) {
                VoiceNotifyState.startKeepAliveSafe(this)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_main)

        TrialManager.initTrial(this)
        if (!TrialManager.IS_FREE_TEST_MODE && savedInstanceState == null) {
            intentInteractor.proceedIntent(intent)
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

        requestNotificationPermissionIfNeeded()

        findViewById<View>(R.id.btn_user_guide).setOnClickListener {
            startActivity(Intent(this, UserGuideActivity::class.java))
        }

        findViewById<View>(R.id.btn_test_home).setOnClickListener {
            if (!TrialManager.isAccessAllowed(this)) {
                Toast.makeText(
                    this,
                    "Пробный период завершён. Оформите Pro для озвучки.",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }
            val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
            val app = application as VoiceNotifyApp
            if (prefs.getBoolean("speak_message_text", false)) {
                app.speakNotification("Телеграм, Анна", "Привет, во сколько встречаемся?")
            } else {
                app.speakAppName("Телеграм. Так звучит входящее уведомление")
            }
        }

        val masterEnabled = VoiceNotifyState.isMasterEnabled(this)
        switchMasterVoice.isChecked = masterEnabled
        if (masterEnabled && VoiceNotifyState.isNotificationAccessGranted(this)) {
            VoiceNotifyState.startKeepAliveSafe(this)
        }

        switchMasterVoice.setOnCheckedChangeListener { buttonView, isChecked ->
            if (!buttonView.isPressed) return@setOnCheckedChangeListener
            VoiceNotifyState.setMasterEnabled(this, isChecked)
            Toast.makeText(
                this,
                if (isChecked) "Озвучка уведомлений включена" else "Озвучка поставлена на паузу",
                Toast.LENGTH_SHORT
            ).show()
            updateServiceStatus()
        }

        btnFixServiceStatus.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        btnBatteryOptimization.setOnClickListener {
            handleBatteryOptimizationClick()
        }

        btnBuyPro.setOnClickListener {
            launchRuStorePurchase()
        }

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

        findViewById<View>(R.id.btn_message_filters).setOnClickListener {
            startActivity(Intent(this, MessageFiltersActivity::class.java))
        }

        findViewById<View>(R.id.btn_audio_quiet).setOnClickListener {
            startActivity(Intent(this, AudioQuietActivity::class.java))
        }

        if (!TrialManager.IS_FREE_TEST_MODE) {
            RuStoreBillingHelper.syncPurchases(this) {
                checkSubscriptionStatus()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!TrialManager.IS_FREE_TEST_MODE) {
            intentInteractor.proceedIntent(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        switchMasterVoice.isChecked = VoiceNotifyState.isMasterEnabled(this)
        updateServiceStatus()
        updateBatteryStatus()
        updateTilesSubtitles()
        checkSubscriptionStatus()
        VoiceNotifyState.syncTileAndWidget(this)
    }

    private fun updateTilesSubtitles() {
        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val speakText = prefs.getBoolean("speak_message_text", false)
        findViewById<TextView>(R.id.tvFiltersTileSubtitle)?.text = if (speakText) {
            val textApps = prefs.getStringSet("text_enabled_apps", emptySet()) ?: emptySet()
            if (textApps.isNotEmpty()) {
                "Текст включён (${textApps.size} прил.) · стоп-слова"
            } else {
                "Текст включён (выберите прил.) · стоп-слова"
            }
        } else {
            "Чтение текста и стоп-слова"
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestPostNotificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun updateServiceStatus() {
        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val masterEnabled = VoiceNotifyState.isMasterEnabled(this)
        val accessGranted = VoiceNotifyState.isNotificationAccessGranted(this)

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
        if (TrialManager.IS_FREE_TEST_MODE) {
            tvProBadge.visibility = View.GONE
            cardSubscription.visibility = View.GONE
            return
        }

        if (TrialManager.isPro(this)) {
            tvProBadge.visibility = View.VISIBLE
            cardSubscription.visibility = View.GONE
            return
        }

        tvProBadge.visibility = View.GONE
        cardSubscription.visibility = View.VISIBLE

        val daysLeft = TrialManager.getDaysLeft(this)
        if (daysLeft > 0) {
            tvSubscriptionStatus.text = "Пробный период: $daysLeft дн."
            tvSubscriptionStatus.setTextColor(ContextCompat.getColor(this, R.color.vn_text_primary))
            tvSubscriptionDetails.text = "Настройки доступны всегда"
        } else {
            tvSubscriptionStatus.text = "Пробный период завершён"
            tvSubscriptionStatus.setTextColor(ContextCompat.getColor(this, R.color.vn_warning))
            tvSubscriptionDetails.text = "Настройки открыты · для озвучки нужен Pro"
        }
    }

    private fun launchRuStorePurchase() {
        if (TrialManager.IS_FREE_TEST_MODE) return

        btnBuyPro.isEnabled = false
        RuStoreBillingHelper.startProPurchase(
            context = this,
            onSuccess = {
                btnBuyPro.isEnabled = true
                Toast.makeText(this, "Спасибо! Pro версия активирована", Toast.LENGTH_LONG).show()
                checkSubscriptionStatus()
            },
            onCancelled = {
                btnBuyPro.isEnabled = true
                Toast.makeText(this, "Оплата отменена", Toast.LENGTH_SHORT).show()
            },
            onError = { message ->
                btnBuyPro.isEnabled = true
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
        )
    }
}
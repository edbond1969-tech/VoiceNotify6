package ru.ebond.voicenotify

import android.app.Notification
import android.content.Context
import android.content.SharedPreferences
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

class NotificationListener : NotificationListenerService() {

    private val lastSpokenTimes = ConcurrentHashMap<String, Long>()

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        sbn ?: return

        val packageName = sbn.packageName ?: return
        if (packageName == this.packageName || packageName == "android") return

        val flags = sbn.notification.flags
        // Игнорируем постоянные уведомления (плеер/навигация) и сводки групп (чтобы не дублировало)
        if ((flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if ((flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)

        // 1. Проверка 3-дневного триала / Pro
        if (!isTrialOrProActive(this, prefs)) {
            Log.d("VoiceNotify", "3-дневный триал завершён: без оплаты не озвучиваем")
            return
        }

        // 2. Проверка списка выбранных приложений
        val enabledApps = prefs.getStringSet("enabled_apps", emptySet()) ?: emptySet()
        if (!enabledApps.contains(packageName)) {
            return
        }

        // 3. Проверка режима наушников
        val audioRule = prefs.getString("audio_route_rule", "all") ?: "all"
        if (!isAudioRouteAllowed(this, audioRule)) {
            Log.d("VoiceNotify", "Пропуск: не выполнены условия наушников ($audioRule)")
            return
        }

        // 4. Проверка тихих часов
        if (isInQuietHours(prefs)) {
            Log.d("VoiceNotify", "Пропуск: сейчас тихие часы")
            return
        }

        // 5. Защита от дублей отдельно для каждого приложения (3 сек)
        val currentTime = System.currentTimeMillis()
        val lastTime = lastSpokenTimes[packageName] ?: 0L
        if ((currentTime - lastTime) < 3000L) {
            return
        }
        lastSpokenTimes[packageName] = currentTime

        val appName = getAppNameFromPackage(packageName)
        Log.d("VoiceNotify", "Пришло уведомление от: $appName ($packageName)")

        // Задержка 550 мс, чтобы стандартный системный звук уведомления не перебивал речь
        (application as VoiceNotifyApp).speakAppName(appName, delayMs = 550L)
    }

    private fun isTrialOrProActive(context: Context, prefs: SharedPreferences): Boolean {
        if (prefs.getBoolean("is_pro", false) || TrialManager.isPro(context)) return true
        var firstLaunch = prefs.getLong("first_launch_time", 0L)
        if (firstLaunch == 0L) {
            firstLaunch = System.currentTimeMillis()
            prefs.edit().putLong("first_launch_time", firstLaunch).apply()
        }
        val daysPassed = (System.currentTimeMillis() - firstLaunch) / (1000L * 60L * 60L * 24L)
        return daysPassed < 3L
    }

    private fun isAudioRouteAllowed(context: Context, rule: String): Boolean {
        if (rule == "all") return true
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        val hasBluetooth = outputs.any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
        }
        val hasWired = outputs.any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }

        return when (rule) {
            "bluetooth_only" -> hasBluetooth
            "headphones_only" -> hasBluetooth || hasWired
            else -> true
        }
    }

    private fun isInQuietHours(prefs: SharedPreferences): Boolean {
        if (!prefs.getBoolean("quiet_enabled", false)) return false
        val startMin = prefs.getInt("quiet_start_min", 23 * 60)
        val endMin = prefs.getInt("quiet_end_min", 7 * 60)
        if (startMin == endMin) return false

        val cal = Calendar.getInstance()
        val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return if (startMin < endMin) {
            nowMin in startMin until endMin
        } else {
            nowMin >= startMin || nowMin < endMin
        }
    }

    private fun getAppNameFromPackage(packageName: String): String {
        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val customName = prefs.getString("custom_name_$packageName", null)
        if (!customName.isNullOrBlank()) {
            return customName
        }

        val russianNames = mapOf(
            "ru.oneme.app" to "Макс",
            "com.whatsapp" to "Ватсап",
            "org.telegram.messenger" to "Телеграм",
            "com.vkontakte.android" to "ВКонтакте",
            "ru.sberbankmobile" to "Сбер",
            "com.google.android.gm" to "Джимейл",
            "ru.yandex.searchplugin" to "Яндекс",
            "com.yandex.browser" to "Яндекс Браузер",
            "com.instagram.android" to "Инстаграм",
            "com.android.vending" to "Плей Маркет",
            "com.google.android.youtube" to "Ютуб",
            "com.spotify.music" to "Спотифай",
            "ru.ozon.app.android" to "Озон",
            "com.wildberries.ru" to "Вайлдберриз"
        )
        if (russianNames.containsKey(packageName)) {
            return russianNames[packageName]!!
        }

        return try {
            val appInfo = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (e: Exception) {
            packageName
        }
    }
}
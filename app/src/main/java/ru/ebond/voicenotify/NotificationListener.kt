package ru.ebond.voicenotify

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

class NotificationListener : NotificationListenerService() {

    // Переменные для защиты от дублей (когда система шлет 2-3 уведомления подряд)
    private var lastSpokenPackage: String? = null
    private var lastSpokenTime: Long = 0

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        sbn ?: return

        // 1. Получаем пакет приложения-источника (например, com.whatsapp)
        val packageName = sbn.packageName ?: return

        // 2. Игнорируем наши собственные уведомления и системные
        if (packageName == this.packageName || packageName == "android") return

        // 3. Игнорируем "постоянные" уведомления (музыка, скачивание файлов, навигация)
        if ((sbn.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        // 4. ЗАЩИТА ОТ ДУБЛЕЙ: Если это же приложение прислало уведомление менее 3 секунд назад — игнорируем
        val currentTime = System.currentTimeMillis()
        if (packageName == lastSpokenPackage && (currentTime - lastSpokenTime) < 3000) {
            return
        }

        // 5. Проверяем, включено ли это приложение в настройках (галочка)
        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val enabledApps = prefs.getStringSet("enabled_apps", emptySet()) ?: emptySet()

        // Если приложения нет в списке разрешенных, выходим и ничего не озвучиваем
        if (!enabledApps.contains(packageName)) {
            return
        }

        // 6. Получаем правильное название (кастомное, из словаря или системное)
        val appName = getAppNameFromPackage(packageName)

        // Запоминаем, что мы только что озвучили это приложение
        lastSpokenPackage = packageName
        lastSpokenTime = currentTime

        Log.d("VoiceNotify", "Пришло уведомление от: $appName ($packageName)")

        // 7. Отправляем название в TTS-движок
        (application as VoiceNotifyApp).speakAppName(appName)
    }

    /**
     * Превращает имя пакета в читаемое имя.
     * Сначала проверяет кастомное имя, затем встроенный словарь, затем системное.
     */
    private fun getAppNameFromPackage(packageName: String): String {
        // 1. СНАЧАЛА ПРОВЕРЯЕМ КАСТОМНОЕ ИМЯ (то, что ввел пользователь)
        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val customName = prefs.getString("custom_name_$packageName", null)
        if (!customName.isNullOrBlank()) {
            return customName
        }

        // 2. ЕСЛИ НЕТ, ПРОВЕРЯЕМ ВСТРОЕННЫЙ СЛОВАРЬ
        val russianNames = mapOf(
            "ru.oneme.app" to "Макс",            // Мессенджер MAX (VK)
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

        // 3. ЕСЛИ НИЧЕГО НЕ НАШЛИ, БЕРЕМ СИСТЕМНОЕ ИМЯ
        return try {
            val appInfo = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (e: Exception) {
            // Если не получилось, возвращаем сам пакет
            packageName
        }
    }
}
package ru.ebond.voicenotify

import android.app.Notification
import android.content.Context
import android.content.SharedPreferences
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

class NotificationListener : NotificationListenerService() {

    private val lastSpokenTimestamps = ConcurrentHashMap<String, Long>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val deferredAfterCallQueue = mutableListOf<DeferredNotification>()
    private var isMonitoringCallEnd = false

    private data class DeferredNotification(
        val header: String,
        val body: String?
    )

    private val builtInAppNames = mapOf(
        "org.telegram.messenger" to "Телеграм",
        "com.whatsapp" to "Ватсап",
        "ru.oneme.app" to "Макс",
        "com.vkontakte.android" to "ВКонтакте",
        "ru.sberbankmobile" to "Сбер",
        "com.idamob.tinkoff.android" to "Тэ Банк",
        "ru.ozon.app.android" to "Озон",
        "com.wildberries.ru" to "Вайлдберриз",
        "com.google.android.gm" to "Джимейл",
        "com.google.android.youtube" to "Ютуб",
        "com.spotify.music" to "Спотифай",
        "com.instagram.android" to "Инстаграм",
        "com.android.vending" to "Плей Маркет"
    )

    private val callMonitorRunnable = object : Runnable {
        override fun run() {
            if (isInCallNow(this@NotificationListener)) {
                mainHandler.postDelayed(this, 1500L)
                return
            }

            val itemsToSpeak: List<DeferredNotification>
            synchronized(deferredAfterCallQueue) {
                itemsToSpeak = deferredAfterCallQueue.toList()
                deferredAfterCallQueue.clear()
                isMonitoringCallEnd = false
            }

            val app = application as? VoiceNotifyApp ?: return
            itemsToSpeak.forEachIndexed { index, item ->
                app.speakNotification(item.header, item.body, delayMs = 800L + index * 2000L)
            }
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(callMonitorRunnable)
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return

        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        if (!VoiceNotifyState.isMasterEnabled(this)) return

        if (!TrialManager.isAccessAllowed(this)) {
            Log.d("VoiceNotify", "3-дневный триал завершён: без оплаты не озвучиваем")
            return
        }

        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val enabledApps = prefs.getStringSet("enabled_apps", emptySet()) ?: emptySet()
        if (!enabledApps.contains(pkg)) return

        if (prefs.getBoolean("skip_when_screen_on", false) && isScreenOn()) {
            Log.d("VoiceNotify", "Пропуск: экран сейчас включён")
            return
        }

        val audioRule = prefs.getString("audio_route_rule", "all") ?: "all"
        if (!isAudioRouteAllowed(this, audioRule)) {
            Log.d("VoiceNotify", "Пропуск: аудиовыход не соответствует ($audioRule)")
            return
        }

        if (isInQuietHours(prefs)) {
            Log.d("VoiceNotify", "Пропуск: сейчас тихие часы")
            return
        }

        val extras = notification.extras ?: Bundle.EMPTY
        val rawSender = extractSenderName(extras)
        val rawBody = extractMessageBody(extras)

        val stopWordsRaw =
            prefs.getString("stop_words", "печатает, набирает, реакци, промокод, акция") ?: ""
        if (matchesStopWords(stopWordsRaw, "$rawSender $rawBody")) {
            Log.d("VoiceNotify", "Пропуск по фильтру стоп-слов")
            return
        }

        val appName = resolveSpokenAppName(prefs, pkg)
        val cleanSender = cleanSenderName(rawSender)
        val enabledContacts = prefs.getStringSet("enabled_contacts", emptySet()) ?: emptySet()
        val matchedContactKey =
            if (cleanSender.isNotEmpty() && !cleanSender.equals(appName, ignoreCase = true)) {
                findMatchingContactKey(enabledContacts, cleanSender)
            } else {
                null
            }

        val appSelectedContactsOnly =
            prefs.getStringSet("app_selected_contacts_only_apps", emptySet()) ?: emptySet()
        if (appSelectedContactsOnly.contains(pkg) && matchedContactKey == null) {
            Log.d("VoiceNotify", "Пропуск $pkg: озвучиваются только выбранные контакты")
            return
        }

        val now = System.currentTimeMillis()
        val dedupKey = "$pkg|$rawSender|$rawBody"
        val prevTimestamp = lastSpokenTimestamps[dedupKey] ?: 0L
        if (now - prevTimestamp < 3000L) {
            return
        }
        lastSpokenTimestamps[dedupKey] = now

        val headerPhrase = buildSpokenPhraseWithContact(prefs, cleanSender, matchedContactKey, appName)

        var bodyToSpeak: String? = null
        if (prefs.getBoolean("speak_message_text", false)) {
            val textApps = prefs.getStringSet("text_enabled_apps", emptySet()) ?: emptySet()
            val allowAppForBody = textApps.contains(pkg)

            val hasPerAppAllSet = prefs.contains("text_all_senders_apps")
            val textAllSendersApps =
                prefs.getStringSet("text_all_senders_apps", emptySet()) ?: emptySet()
            val contactsScope =
                prefs.getString("text_contacts_mode", "selected_contacts") ?: "selected_contacts"
            val allowContactForBody = if (hasPerAppAllSet) {
                textAllSendersApps.contains(pkg) || matchedContactKey != null
            } else {
                contactsScope == "all_senders" ||
                        textAllSendersApps.contains(pkg) ||
                        matchedContactKey != null
            }

            val textAudioCondition = prefs.getString("text_audio_condition", "both") ?: "both"
            val headphonesNow = hasAnyHeadphonesConnected(this)
            val allowAudioForBody = when (textAudioCondition) {
                "headphones_only" -> headphonesNow
                "speaker_only" -> !headphonesNow
                else -> true
            }

            if (allowAppForBody && allowContactForBody && allowAudioForBody && rawBody.isNotEmpty()) {
                val safeBody = sanitizeMessageBody(prefs, rawBody)
                if (safeBody.isNotEmpty()) {
                    bodyToSpeak = safeBody
                }
            }
        }

        if (isInCallNow(this)) {
            val callBehavior = prefs.getString("call_behavior", "skip") ?: "skip"
            if (callBehavior == "delay_after_call") {
                synchronized(deferredAfterCallQueue) {
                    if (deferredAfterCallQueue.size >= 5) {
                        deferredAfterCallQueue.removeAt(0)
                    }
                    deferredAfterCallQueue.add(DeferredNotification(headerPhrase, bodyToSpeak))
                    if (!isMonitoringCallEnd) {
                        isMonitoringCallEnd = true
                        mainHandler.postDelayed(callMonitorRunnable, 1500L)
                    }
                }
                Log.d("VoiceNotify", "Идёт звонок: отложено до окончания разговора")
            } else {
                Log.d("VoiceNotify", "Пропуск: идёт телефонный разговор")
            }
            return
        }

        val waitForSystemSound = prefs.getBoolean("wait_for_system_sound", true)
        val preSpeechDelayMs = if (waitForSystemSound) 1450L else 450L
        (application as VoiceNotifyApp).speakNotification(
            headerPhrase,
            bodyToSpeak,
            delayMs = preSpeechDelayMs
        )
    }

    private fun resolveSpokenAppName(prefs: SharedPreferences, pkg: String): String {
        val custom = prefs.getString("custom_name_$pkg", null)?.trim()
        if (!custom.isNullOrEmpty()) return custom

        builtInAppNames[pkg]?.let { return it }

        return try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            pkg
        }
    }

    private fun extractSenderName(extras: Bundle): String {
        @Suppress("DEPRECATION")
        val rawMessages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (!rawMessages.isNullOrEmpty()) {
            val lastBundle = rawMessages.lastOrNull() as? Bundle
            if (lastBundle != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    @Suppress("DEPRECATION")
                    val person = lastBundle.getParcelable<android.app.Person>("sender_person")
                    val personName = person?.name?.toString()?.trim()
                    if (!personName.isNullOrEmpty()) return personName
                }
                val senderLegacy = lastBundle.getCharSequence("sender")?.toString()?.trim()
                if (!senderLegacy.isNullOrEmpty()) return senderLegacy
            }
        }

        val candidates = listOf(
            extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString(),
            extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            extras.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()
        )
        return candidates.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
    }

    private fun cleanSenderName(rawSender: String): String {
        if (rawSender.isEmpty()) return ""
        return rawSender
            .substringAfterLast(":")
            .replace(Regex("\\s*\\(\\d+.*?\\)$"), "")
            .trim()
    }

    private fun extractMessageBody(extras: Bundle): String {
        @Suppress("DEPRECATION")
        val rawMessages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (!rawMessages.isNullOrEmpty()) {
            val lastBundle = rawMessages.lastOrNull() as? Bundle
            val msgText = lastBundle?.getCharSequence("text")?.toString()?.trim()
            if (!msgText.isNullOrEmpty()) return msgText
        }

        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
        if (!bigText.isNullOrEmpty()) return bigText

        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
        val lastLine = textLines?.lastOrNull { !it.isNullOrBlank() }?.toString()?.trim()
        if (!lastLine.isNullOrEmpty()) return lastLine

        return extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
    }

    private fun normalizeMediaMarkers(rawBody: String): String {
        val trimmed = rawBody.trim()
        return when {
            trimmed.startsWith("🎤") ||
                    trimmed.equals("Voice message", ignoreCase = true) -> "Голосовое сообщение"
            trimmed.startsWith("📷") -> "Фото"
            trimmed.startsWith("🎥") -> "Видео"
            else -> trimmed
        }
    }

    private fun sanitizeMessageBody(prefs: SharedPreferences, rawBody: String): String {
        var cleaned = normalizeMediaMarkers(rawBody)
        if (cleaned.isEmpty()) return ""

        if (prefs.getBoolean("clean_links_emoji", true)) {
            cleaned = cleaned.replace(Regex("https?://\\S+", RegexOption.IGNORE_CASE), "ссылка")
            cleaned = cleaned.replace(Regex("[\\uD83C-\\uDBFF\\uDC00-\\uDFFF]+"), "")
            cleaned = cleaned.replace(Regex("[\\u2600-\\u27BF]"), "")
        }

        if (prefs.getBoolean("mask_digit_codes", true)) {
            cleaned = cleaned.replace(Regex("\\b\\d{4,}\\b"), "код скрыт")
        }

        cleaned = cleaned.replace(Regex("\\s+"), " ").trim()

        val maxLen = prefs.getInt("max_message_length", 120).coerceIn(40, 300)
        if (cleaned.length > maxLen) {
            cleaned = cleaned.take(maxLen).trimEnd() + "…"
        }

        return cleaned
    }

    private fun matchesStopWords(stopWordsRaw: String, haystack: String): Boolean {
        if (stopWordsRaw.isBlank() || haystack.isBlank()) return false
        val lowerHaystack = haystack.lowercase()
        val words = stopWordsRaw.split(',', '\n', ';')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
        return words.any { lowerHaystack.contains(it) }
    }

    private fun buildSpokenPhraseWithContact(
        prefs: SharedPreferences,
        cleanSender: String,
        matchedKey: String?,
        appName: String
    ): String {
        if (cleanSender.isEmpty() || cleanSender.equals(appName, ignoreCase = true)) {
            return appName
        }

        val recent = prefs.getStringSet("recent_senders", emptySet())?.toMutableSet() ?: mutableSetOf()
        if (recent.add(cleanSender)) {
            val trimmedRecent = if (recent.size > 25) recent.toList().takeLast(25).toSet() else recent
            prefs.edit().putStringSet("recent_senders", trimmedRecent).apply()
        }

        if (!prefs.getBoolean("speak_contacts_enabled", false)) {
            return appName
        }

        val key = cleanSender.lowercase()
        val mode = prefs.getString("contacts_mode", "selected_only") ?: "selected_only"
        val customKey = matchedKey ?: key
        val customText = (prefs.getString("custom_contact_$customKey", null)
            ?: prefs.getString("custom_contact_$key", null))?.trim()

        return when {
            mode == "all" || matchedKey != null -> {
                val contactSpoken = if (!customText.isNullOrEmpty()) customText else cleanSender
                "$appName, $contactSpoken"
            }
            else -> appName
        }
    }

    private fun findMatchingContactKey(enabledContacts: Set<String>, sender: String): String? {
        val exact = enabledContacts.firstOrNull { it.equals(sender, ignoreCase = true) }
        if (exact != null) return exact

        val senderWords = normalizeWords(sender)
        if (senderWords.isEmpty()) return null

        val sameWords = enabledContacts.firstOrNull { normalizeWords(it) == senderWords }
        if (sameWords != null) return sameWords

        return enabledContacts.firstOrNull { saved ->
            val savedWords = normalizeWords(saved)
            savedWords.any { it.length >= 2 } &&
                    senderWords.any { it.length >= 2 } &&
                    (savedWords.all { it in senderWords } || senderWords.all { it in savedWords })
        }
    }

    private fun normalizeWords(text: String): Set<String> {
        return text.lowercase()
            .replace('ё', 'е')
            .replace(Regex("[^\\p{L}\\p{Nd}\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .toSet()
    }

    private fun isScreenOn(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isInteractive
    }

    private fun isInCallNow(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        val mode = am.mode
        return mode == AudioManager.MODE_IN_CALL ||
                mode == AudioManager.MODE_IN_COMMUNICATION ||
                mode == AudioManager.MODE_RINGTONE
    }

    private fun hasAnyHeadphonesConnected(context: Context): Boolean {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return outputs.any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET) ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
    }

    private fun isAudioRouteAllowed(context: Context, rule: String): Boolean {
        if (rule == "all") return true
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        val hasBluetooth = outputs.any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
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
}
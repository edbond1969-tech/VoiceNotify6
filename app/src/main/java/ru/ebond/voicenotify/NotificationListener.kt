package ru.ebond.voicenotify

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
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

class NotificationListener : NotificationListenerService() {

    private val dedupLock = Any()
    private val activeNotificationsMap = HashMap<String, ActiveNotificationRecord>()
    private val lastContentTimestamps = HashMap<String, Long>()
    private val lastBodyTimestampsByPkg = HashMap<String, Long>()
    private val lastSpokenPhraseTimestamps = HashMap<String, Long>()
    private val lastNonGenericPkgTimestamps = HashMap<String, Long>()
    private val pendingGenericByPkg = HashMap<String, PendingGenericSpeak>()
    private val pendingSpeakTasks = HashSet<Runnable>()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val deferredAfterCallQueue = mutableListOf<DeferredNotification>()
    private var isMonitoringCallEnd = false

    private data class DeferredNotification(
        val header: String,
        val body: String?
    )

    private data class ActiveNotificationRecord(
        val whenTimestamp: Long,
        val normSender: String,
        val normBody: String,
        val postedAt: Long
    )

    private data class PendingGenericSpeak(
        val runnable: Runnable,
        val spokenKey: String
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

    override fun onListenerConnected() {
        super.onListenerConnected()
        if (VoiceNotifyState.isMasterEnabled(this)) {
            VoiceNotifyState.startKeepAliveSafe(this)
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                requestRebind(ComponentName(this, NotificationListener::class.java))
            } catch (_: Exception) {
            }
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(callMonitorRunnable)
        synchronized(dedupLock) {
            pendingSpeakTasks.forEach { mainHandler.removeCallbacks(it) }
            pendingSpeakTasks.clear()
            pendingGenericByPkg.clear()
        }
        (application as? VoiceNotifyApp)?.releaseSpeechWakeLockIfIdle()
        super.onDestroy()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        synchronized(dedupLock) {
            activeNotificationsMap.remove(key)
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return

        val notification = sbn.notification ?: return
        if (sbn.isOngoing || (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if ((notification.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if (notification.category == Notification.CATEGORY_PROGRESS) return

        val ranking = Ranking()
        if (currentRanking?.getRanking(sbn.key, ranking) == true) {
            if (ranking.importance == NotificationManager.IMPORTANCE_NONE ||
                ranking.importance == NotificationManager.IMPORTANCE_MIN
            ) {
                return
            }
        }

        if (!VoiceNotifyState.isMasterEnabled(this)) return

        if (!TrialManager.isAccessAllowed(this)) {
            Log.d("VoiceNotify", "7-дневный триал завершён: без оплаты не озвучиваем")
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
        if (extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false) ||
            extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0
        ) {
            return
        }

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

        val normSender = normalizeSenderForDedup(cleanSender, appName)
        val normBody = normalizeBodyForDedup(rawBody, cleanSender)
        val isGeneric = isGenericNotification(cleanSender, normBody, appName)
        val sbnKey = sbn.key
        val notifWhen = notification.`when`
        val onlyAlertOnce = (notification.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0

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

        val contentKey = "$pkg|$normSender|$normBody"
        val bodyKey = "$pkg|$normBody"
        val spokenKey = "$pkg|$headerPhrase|${bodyToSpeak.orEmpty()}"
        val waitForSystemSound = prefs.getBoolean("wait_for_system_sound", true)
        val preSpeechDelayMs = if (waitForSystemSound) 1450L else 450L

        var scheduledTask: Runnable? = null
        var canceledPendingTask: Runnable? = null

        synchronized(dedupLock) {
            val now = System.currentTimeMillis()
            pruneDedupCaches(now)

            val prevActive = activeNotificationsMap[sbnKey]
            if (prevActive != null) {
                val sameWhen = notifWhen > 0L && notifWhen == prevActive.whenTimestamp
                val sameOrEmptyBody = normBody == prevActive.normBody || normBody.isEmpty() || isGeneric
                if (onlyAlertOnce && (sameWhen || sameOrEmptyBody)) {
                    Log.d("VoiceNotify", "Пропуск тихого обновления $sbnKey")
                    return
                }
                if (sameWhen && sameOrEmptyBody) {
                    Log.d("VoiceNotify", "Пропуск обновления с тем же временем $sbnKey")
                    return
                }
                if (normSender == prevActive.normSender &&
                    normBody == prevActive.normBody &&
                    now - prevActive.postedAt < CONTENT_DEDUP_MS
                ) {
                    Log.d("VoiceNotify", "Пропуск повторной публикации $sbnKey")
                    return
                }
            }

            if (normBody.isNotEmpty() || normSender.isNotEmpty()) {
                val prevContentTime = lastContentTimestamps[contentKey] ?: 0L
                if (now - prevContentTime < CONTENT_DEDUP_MS) {
                    Log.d("VoiceNotify", "Пропуск дубликата содержимого $contentKey")
                    return
                }
            }

            if (!isGeneric && normBody.length >= 8) {
                val prevBodyTime = lastBodyTimestampsByPkg[bodyKey] ?: 0L
                if (now - prevBodyTime < CONTENT_DEDUP_MS) {
                    Log.d("VoiceNotify", "Пропуск дубликата текста сообщения для $pkg")
                    return
                }
            }

            if (isGeneric) {
                val lastRealTime = lastNonGenericPkgTimestamps[pkg] ?: 0L
                if (now - lastRealTime < GENERIC_SUPPRESS_AFTER_REAL_MS) {
                    Log.d("VoiceNotify", "Пропуск сводного/пустого уведомления $pkg после детального")
                    return
                }
                if (pendingGenericByPkg.containsKey(pkg)) {
                    Log.d("VoiceNotify", "Пропуск дублирующего сводного уведомления $pkg")
                    return
                }
            }

            val prevSpokenTime = lastSpokenPhraseTimestamps[spokenKey] ?: 0L
            if (now - prevSpokenTime < SPOKEN_PHRASE_DEDUP_MS) {
                Log.d("VoiceNotify", "Пропуск повторной озвучиваемой фразы $spokenKey")
                return
            }

            activeNotificationsMap[sbnKey] = ActiveNotificationRecord(
                whenTimestamp = notifWhen,
                normSender = normSender,
                normBody = normBody,
                postedAt = now
            )
            if (normBody.isNotEmpty() || normSender.isNotEmpty()) {
                lastContentTimestamps[contentKey] = now
            }
            if (!isGeneric && normBody.length >= 8) {
                lastBodyTimestampsByPkg[bodyKey] = now
            }
            lastSpokenPhraseTimestamps[spokenKey] = now
            if (!isGeneric) {
                lastNonGenericPkgTimestamps[pkg] = now
                val pendingGeneric = pendingGenericByPkg[pkg]
                if (pendingGeneric != null && pendingGeneric.spokenKey != spokenKey) {
                    pendingGenericByPkg.remove(pkg)
                    pendingSpeakTasks.remove(pendingGeneric.runnable)
                    canceledPendingTask = pendingGeneric.runnable
                }
            }

            if (!isInCallNow(this)) {
                val task = object : Runnable {
                    override fun run() {
                        val hasOtherPendingTasks: Boolean
                        synchronized(dedupLock) {
                            if (pendingGenericByPkg[pkg]?.runnable === this) {
                                pendingGenericByPkg.remove(pkg)
                            }
                            pendingSpeakTasks.remove(this)
                            hasOtherPendingTasks = pendingSpeakTasks.isNotEmpty()
                        }

                        val app = application as? VoiceNotifyApp ?: return
                        if (!VoiceNotifyState.isMasterEnabled(this@NotificationListener)) {
                            if (!hasOtherPendingTasks) app.releaseSpeechWakeLockIfIdle()
                            return
                        }
                        if (isInCallNow(this@NotificationListener)) {
                            val currentPrefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
                            val callBehavior = currentPrefs.getString("call_behavior", "skip") ?: "skip"
                            if (callBehavior == "delay_after_call") {
                                enqueueDeferredCall(headerPhrase, bodyToSpeak)
                            }
                            if (!hasOtherPendingTasks) app.releaseSpeechWakeLockIfIdle()
                            return
                        }
                        app.speakNotification(
                            headerPhrase,
                            bodyToSpeak,
                            delayMs = 0L
                        )
                    }
                }
                pendingSpeakTasks.add(task)
                if (isGeneric) {
                    pendingGenericByPkg[pkg] = PendingGenericSpeak(task, spokenKey)
                }
                scheduledTask = task
            }
        }

        if (canceledPendingTask != null) {
            mainHandler.removeCallbacks(canceledPendingTask!!)
        }

        if (scheduledTask == null) {
            val callBehavior = prefs.getString("call_behavior", "skip") ?: "skip"
            if (callBehavior == "delay_after_call") {
                enqueueDeferredCall(headerPhrase, bodyToSpeak)
                Log.d("VoiceNotify", "Идёт звонок: отложено до окончания разговора")
            } else {
                Log.d("VoiceNotify", "Пропуск: идёт телефонный разговор")
            }
            return
        }

        // Удерживаем процессор до истечения задержки и завершения озвучки при выключенном экране
        (application as? VoiceNotifyApp)?.holdSpeechWakeLock(preSpeechDelayMs + 25_000L)
        mainHandler.postDelayed(scheduledTask!!, preSpeechDelayMs)
    }

    private fun enqueueDeferredCall(headerPhrase: String, bodyToSpeak: String?) {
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
    }

    private fun pruneDedupCaches(now: Long) {
        if (lastContentTimestamps.size > 128) {
            lastContentTimestamps.entries.removeIf { now - it.value > CACHE_TTL_MS }
        }
        if (lastBodyTimestampsByPkg.size > 128) {
            lastBodyTimestampsByPkg.entries.removeIf { now - it.value > CACHE_TTL_MS }
        }
        if (lastSpokenPhraseTimestamps.size > 128) {
            lastSpokenPhraseTimestamps.entries.removeIf { now - it.value > CACHE_TTL_MS }
        }
        if (lastNonGenericPkgTimestamps.size > 64) {
            lastNonGenericPkgTimestamps.entries.removeIf { now - it.value > CACHE_TTL_MS }
        }
        if (activeNotificationsMap.size > 128) {
            activeNotificationsMap.entries.removeIf { now - it.value.postedAt > ACTIVE_TTL_MS }
        }
    }

    private fun normalizeSenderForDedup(cleanSender: String, appName: String): String {
        val trimmed = cleanSender.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.equals(appName, ignoreCase = true) ||
            trimmed.equals("Битрикс24", ignoreCase = true) ||
            trimmed.equals("Bitrix24", ignoreCase = true)
        ) {
            return ""
        }
        return trimmed
            .replace('ё', 'е')
            .replace('Ё', 'Е')
            .replace(Regex("\\s+"), " ")
            .lowercase()
    }

    private fun normalizeBodyForDedup(rawBody: String, cleanSender: String): String {
        var text = rawBody.trim()
        if (cleanSender.isNotEmpty() && text.startsWith("$cleanSender:", ignoreCase = true)) {
            text = text.substring(cleanSender.length + 1).trim()
        }
        return text
            .replace('ё', 'е')
            .replace('Ё', 'Е')
            .replace(Regex("\\s+"), " ")
            .lowercase()
    }

    private fun isGenericNotification(
        cleanSender: String,
        normBody: String,
        appName: String
    ): Boolean {
        val senderIsApp = cleanSender.isEmpty() ||
                cleanSender.equals(appName, ignoreCase = true) ||
                cleanSender.equals("Битрикс24", ignoreCase = true) ||
                cleanSender.equals("Bitrix24", ignoreCase = true)
        if (!senderIsApp) return false
        return normBody.isEmpty() || isGenericSummaryBody(normBody)
    }

    private fun isGenericSummaryBody(normBody: String): Boolean {
        return normBody == "новое сообщение" ||
                normBody == "новых сообщений" ||
                normBody == "новое уведомление" ||
                normBody == "новых уведомлений" ||
                normBody == "new message" ||
                normBody == "new messages" ||
                normBody.matches(Regex("^\\d+\\s+нов(ое|ых|ые)\\s+(сообщени|уведомлени).*")) ||
                normBody.matches(Regex("^у вас\\s+.*(сообщени|уведомлени).*")) ||
                normBody.matches(Regex("^непрочитанн.*")) ||
                normBody.matches(Regex("^\\d+\\s+unread.*")) ||
                normBody.matches(Regex("^(загрузка|синхронизация|обновление|loading)(\\.\\.\\.|…)?$"))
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

    companion object {
        private const val CONTENT_DEDUP_MS = 6000L
        private const val SPOKEN_PHRASE_DEDUP_MS = 5000L
        private const val GENERIC_SUPPRESS_AFTER_REAL_MS = 6000L
        private const val CACHE_TTL_MS = 60_000L
        private const val ACTIVE_TTL_MS = 600_000L
    }
}
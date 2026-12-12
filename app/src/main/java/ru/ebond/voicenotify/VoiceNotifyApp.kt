package ru.ebond.voicenotify

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.LinkedList
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class VoiceNotifyApp : Application(), TextToSpeech.OnInitListener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null

    @Volatile
    private var isTtsReady = false

    @Volatile
    private var isInitializing = false

    private val pendingQueue = LinkedList<PendingPhrase>()
    private val activeUtterances = ConcurrentHashMap.newKeySet<String>()
    private val retriedUtterances = ConcurrentHashMap<String, PendingPhrase>()
    private val utteranceCounter = AtomicLong(0L)
    private val pendingDelayedPosts = AtomicInteger(0)

    private var audioManager: AudioManager? = null
    private var currentFocusRequest: AudioFocusRequest? = null
    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { }

    private val wakeLockSync = Any()
    private var speechWakeLock: PowerManager.WakeLock? = null

    private val speechWatchdogRunnable = Runnable {
        if (activeUtterances.isNotEmpty() || pendingQueue.isNotEmpty()) {
            Log.w(TAG, "Таймаут озвучки: очищаем зависшие фразы и отпускаем WakeLock")
            activeUtterances.clear()
            retriedUtterances.clear()
            synchronized(pendingQueue) {
                pendingQueue.clear()
            }
            abandonAudioFocus()
        }
        releaseSpeechWakeLockNow()
    }

    private data class PendingPhrase(
        val text: String,
        val retried: Boolean = false,
        val silenceMs: Long = 0L
    )

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        speechWakeLock = pm?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "$packageName:SpeechWakeLock"
        )?.apply {
            setReferenceCounted(false)
        }
        initTtsEngine()
    }

    fun holdSpeechWakeLock(timeoutMs: Long = 25_000L) {
        val safeTimeout = timeoutMs.coerceIn(3_000L, 45_000L)
        synchronized(wakeLockSync) {
            try {
                speechWakeLock?.acquire(safeTimeout)
            } catch (e: Exception) {
                Log.w(TAG, "Не удалось захватить WakeLock", e)
            }
        }
        mainHandler.removeCallbacks(speechWatchdogRunnable)
        mainHandler.postDelayed(speechWatchdogRunnable, safeTimeout)
    }

    fun releaseSpeechWakeLockIfIdle() {
        val hasPending = synchronized(pendingQueue) { pendingQueue.isNotEmpty() }
        if (activeUtterances.isEmpty() && !hasPending && pendingDelayedPosts.get() <= 0) {
            mainHandler.removeCallbacks(speechWatchdogRunnable)
            releaseSpeechWakeLockNow()
        }
    }

    private fun releaseSpeechWakeLockNow() {
        synchronized(wakeLockSync) {
            try {
                val wl = speechWakeLock
                if (wl != null && wl.isHeld) {
                    wl.release()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Ошибка освобождения WakeLock", e)
            }
        }
    }

    private fun initTtsEngine() {
        if (isInitializing) return
        isInitializing = true
        isTtsReady = false

        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }

        try {
            tts = TextToSpeech(this, this)
        } catch (e: Exception) {
            isInitializing = false
            Log.e(TAG, "Ошибка создания TextToSpeech", e)
            releaseSpeechWakeLockIfIdle()
        }
    }

    fun restartTtsEngine() {
        mainHandler.post {
            isInitializing = false
            initTtsEngine()
        }
    }

    fun applySavedAudioAttributes() {
        val engine = tts ?: return
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        try {
            applyAudioAttributes(engine, prefs)
        } catch (_: Exception) {
        }
    }

    override fun onInit(status: Int) {
        isInitializing = false
        if (status != TextToSpeech.SUCCESS) {
            isTtsReady = false
            Log.e(TAG, "Не удалось инициализировать TTS: status=$status")
            synchronized(pendingQueue) {
                pendingQueue.clear()
            }
            releaseSpeechWakeLockIfIdle()
            return
        }

        val engine = tts ?: return
        try {
            val ruLocale = Locale("ru", "RU")
            val langRes = engine.setLanguage(ruLocale)
            if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.language = Locale.getDefault()
            }

            applyAudioAttributes(engine)
            attachProgressListener(engine)
            isTtsReady = true
            flushPendingQueue()
        } catch (e: Exception) {
            isTtsReady = false
            Log.e(TAG, "Ошибка настройки TTS в onInit", e)
            releaseSpeechWakeLockIfIdle()
        }
    }

    private fun attachProgressListener(engine: TextToSpeech) {
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                if (utteranceId != null) {
                    activeUtterances.remove(utteranceId)
                    retriedUtterances.remove(utteranceId)
                }
                val hasPending = synchronized(pendingQueue) { pendingQueue.isNotEmpty() }
                if (activeUtterances.isEmpty() && !hasPending) {
                    mainHandler.post {
                        abandonAudioFocus()
                        releaseSpeechWakeLockIfIdle()
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                handleUtteranceFailure(utteranceId)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                handleUtteranceFailure(utteranceId)
            }
        })
    }

    private fun handleUtteranceFailure(utteranceId: String?) {
        if (utteranceId != null) {
            activeUtterances.remove(utteranceId)
            val failed = retriedUtterances.remove(utteranceId)
            if (failed != null && !failed.retried && failed.silenceMs == 0L) {
                synchronized(pendingQueue) {
                    pendingQueue.add(PendingPhrase(failed.text, retried = true))
                }
                restartTtsEngine()
                return
            }
        }
        val hasPending = synchronized(pendingQueue) { pendingQueue.isNotEmpty() }
        if (activeUtterances.isEmpty() && !hasPending) {
            mainHandler.post {
                abandonAudioFocus()
                releaseSpeechWakeLockIfIdle()
            }
        }
    }

    @JvmOverloads
    fun speakAppName(text: String, delayMs: Long = 0L) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            releaseSpeechWakeLockIfIdle()
            return
        }

        holdSpeechWakeLock(delayMs + 25_000L)
        pendingDelayedPosts.incrementAndGet()

        val task = Runnable {
            pendingDelayedPosts.decrementAndGet()
            speakInternal(PendingPhrase(cleanText, retried = false))
        }
        if (delayMs > 0L) {
            mainHandler.postDelayed(task, delayMs)
        } else {
            mainHandler.post(task)
        }
    }

    @JvmOverloads
    fun speakNotification(headerText: String, bodyText: String? = null, delayMs: Long = 0L) {
        val cleanHeader = headerText.trim()
        val cleanBody = bodyText?.trim().orEmpty()
        if (cleanHeader.isEmpty() && cleanBody.isEmpty()) {
            releaseSpeechWakeLockIfIdle()
            return
        }

        holdSpeechWakeLock(delayMs + 25_000L)
        pendingDelayedPosts.incrementAndGet()

        val task = Runnable {
            pendingDelayedPosts.decrementAndGet()
            if (cleanHeader.isNotEmpty()) {
                speakInternal(PendingPhrase(text = cleanHeader))
            }
            if (cleanBody.isNotEmpty()) {
                if (cleanHeader.isNotEmpty()) {
                    speakInternal(PendingPhrase(text = "", silenceMs = 500L))
                }
                if (!isMediaPlaceholder(cleanBody)) {
                    speakInternal(PendingPhrase(text = "Текст сообщения"))
                    speakInternal(PendingPhrase(text = "", silenceMs = 350L))
                }
                speakInternal(PendingPhrase(text = cleanBody))
            }
        }

        if (delayMs > 0L) {
            mainHandler.postDelayed(task, delayMs)
        } else {
            mainHandler.post(task)
        }
    }

    private fun isMediaPlaceholder(text: String): Boolean {
        val lower = text.trim().lowercase()
        val markers = listOf(
            "голосовое сообщение",
            "голосовая заметка",
            "аудиосообщение",
            "аудиозапись",
            "видеосообщение",
            "видеокружок",
            "стикер",
            "фотография",
            "фото",
            "изображение",
            "картинка",
            "voice message",
            "video message",
            "sticker"
        )
        return markers.any { lower == it || lower.startsWith("$it ") || lower.startsWith("$it,") }
    }

    fun stopSpeaking() {
        mainHandler.removeCallbacksAndMessages(null)
        pendingDelayedPosts.set(0)
        synchronized(pendingQueue) {
            pendingQueue.clear()
        }
        activeUtterances.clear()
        retriedUtterances.clear()
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        abandonAudioFocus()
        releaseSpeechWakeLockNow()
    }

    private fun flushPendingQueue() {
        while (true) {
            val next = synchronized(pendingQueue) {
                if (pendingQueue.isNotEmpty()) pendingQueue.removeAt(0) else null
            } ?: break
            speakInternal(next)
        }
    }

    private fun speakInternal(phrase: PendingPhrase) {
        holdSpeechWakeLock(25_000L)

        val engine = tts
        if (engine == null || !isTtsReady) {
            synchronized(pendingQueue) {
                pendingQueue.add(phrase)
            }
            if (!isInitializing) {
                initTtsEngine()
            }
            return
        }

        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        if (phrase.silenceMs > 0L) {
            try {
                val utteranceId = "vn_sil_${utteranceCounter.incrementAndGet()}"
                activeUtterances.add(utteranceId)
                val res = engine.playSilentUtterance(
                    phrase.silenceMs,
                    TextToSpeech.QUEUE_ADD,
                    utteranceId
                )
                if (res != TextToSpeech.SUCCESS) {
                    activeUtterances.remove(utteranceId)
                    releaseSpeechWakeLockIfIdle()
                }
            } catch (_: Exception) {
                releaseSpeechWakeLockIfIdle()
            }
            return
        }

        try {
            applyAudioAttributes(engine, prefs)
            requestAudioFocus(prefs)

            val speed = readSpeed(prefs)
            val pitch = readPitch(prefs)
            engine.setSpeechRate(speed)
            engine.setPitch(pitch)

            val savedVoiceName = try {
                prefs.getString("selected_voice_name", "").orEmpty()
            } catch (_: Exception) {
                ""
            }
            if (savedVoiceName.isNotEmpty()) {
                val targetVoice = try {
                    engine.voices?.firstOrNull { it.name == savedVoiceName }
                } catch (_: Exception) {
                    null
                }
                if (targetVoice != null) {
                    engine.voice = targetVoice
                }
            }

            val utteranceId = "vn_${utteranceCounter.incrementAndGet()}"
            val params = Bundle().apply {
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, getLegacyAudioStream(prefs))
            }

            activeUtterances.add(utteranceId)
            retriedUtterances[utteranceId] = phrase

            val result = engine.speak(
                phrase.text,
                TextToSpeech.QUEUE_ADD,
                params,
                utteranceId
            )

            if (result != TextToSpeech.SUCCESS) {
                activeUtterances.remove(utteranceId)
                retriedUtterances.remove(utteranceId)
                if (!phrase.retried) {
                    synchronized(pendingQueue) {
                        pendingQueue.add(PendingPhrase(phrase.text, retried = true))
                    }
                    restartTtsEngine()
                } else if (activeUtterances.isEmpty()) {
                    abandonAudioFocus()
                    releaseSpeechWakeLockIfIdle()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Ошибка в speakInternal", e)
            if (!phrase.retried) {
                synchronized(pendingQueue) {
                    pendingQueue.add(PendingPhrase(phrase.text, retried = true))
                }
                restartTtsEngine()
            } else if (activeUtterances.isEmpty()) {
                abandonAudioFocus()
                releaseSpeechWakeLockIfIdle()
            }
        }
    }

    private fun readSpeed(prefs: SharedPreferences): Float {
        return when (val raw = prefs.all["tts_speed"]) {
            is Float -> raw.coerceIn(0.5f, 2.0f)
            is Int -> (0.5f + raw / 100f).coerceIn(0.5f, 1.5f)
            is Long -> (0.5f + raw / 100f).coerceIn(0.5f, 1.5f)
            else -> 1.0f
        }
    }

    private fun readPitch(prefs: SharedPreferences): Float {
        return when (val raw = prefs.all["tts_pitch"]) {
            is Float -> raw.coerceIn(0.5f, 2.0f)
            is Int -> (0.8f + (raw / 100f) * 0.4f).coerceIn(0.8f, 1.2f)
            is Long -> (0.8f + (raw / 100f) * 0.4f).coerceIn(0.8f, 1.2f)
            else -> 1.0f
        }
    }

    private fun applyAudioAttributes(
        engine: TextToSpeech,
        prefs: SharedPreferences = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    ) {
        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(getAudioUsage(prefs))
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
    }

    private fun requestAudioFocus(prefs: SharedPreferences) {
        val manager = audioManager ?: return
        val attrs = AudioAttributes.Builder()
            .setUsage(getAudioUsage(prefs))
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        val focusReq = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener(focusChangeListener)
            .build()

        currentFocusRequest = focusReq
        manager.requestAudioFocus(focusReq)
    }

    private fun abandonAudioFocus() {
        val manager = audioManager ?: return
        val req = currentFocusRequest ?: return
        try {
            manager.abandonAudioFocusRequest(req)
        } catch (_: Exception) {
        }
        currentFocusRequest = null
    }

    companion object {
        private const val TAG = "VoiceNotifyApp"
        const val PREFS_NAME = "VoiceNotifyPrefs"

        fun getAudioUsage(prefs: SharedPreferences): Int {
            val stream = try {
                prefs.getString("tts_audio_stream", "notification")
            } catch (_: Exception) {
                "notification"
            }
            return when (stream) {
                "music" -> AudioAttributes.USAGE_MEDIA
                "alarm" -> AudioAttributes.USAGE_ALARM
                else -> AudioAttributes.USAGE_NOTIFICATION_EVENT
            }
        }

        fun getLegacyAudioStream(prefs: SharedPreferences): Int {
            val stream = try {
                prefs.getString("tts_audio_stream", "notification")
            } catch (_: Exception) {
                "notification"
            }
            return when (stream) {
                "music" -> AudioManager.STREAM_MUSIC
                "alarm" -> AudioManager.STREAM_ALARM
                else -> AudioManager.STREAM_NOTIFICATION
            }
        }
    }
}
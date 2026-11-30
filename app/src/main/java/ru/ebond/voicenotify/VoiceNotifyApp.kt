package ru.ebond.voicenotify

import android.app.Application
import android.content.Context
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.util.Log
import java.util.Locale

class VoiceNotifyApp : Application(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var isInitializing = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingPhrases = mutableListOf<Pair<String, Int>>()

    override fun onCreate() {
        super.onCreate()
        initTts()
    }

    private fun initTts() {
        if (isInitializing) return
        isInitializing = true
        isTtsReady = false
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = TextToSpeech(this, this)
    }

    override fun onInit(status: Int) {
        isInitializing = false
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("ru", "RU"))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.e("VoiceNotify", "Ошибка: Русский язык не поддерживается TTS ($result)")
                pendingPhrases.clear()
            } else {
                isTtsReady = true
                Log.d("VoiceNotify", "VoiceNotifyApp TTS готов к работе!")
                if (pendingPhrases.isNotEmpty()) {
                    val copy = pendingPhrases.toList()
                    pendingPhrases.clear()
                    copy.forEach { (text, queueMode) ->
                        speakOnMainThread(text, queueMode)
                    }
                }
            }
        } else {
            Log.e("VoiceNotify", "Ошибка инициализации TTS в VoiceNotifyApp: $status")
            pendingPhrases.clear()
        }
    }

    fun speakAppName(appName: String, delayMs: Long = 0L) {
        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val isPro = prefs.getBoolean("is_pro", false) || TrialManager.isPro(this)
        var firstLaunch = prefs.getLong("first_launch_time", 0L)
        if (firstLaunch == 0L) {
            firstLaunch = System.currentTimeMillis()
            prefs.edit().putLong("first_launch_time", firstLaunch).apply()
        }
        val daysPassed = (System.currentTimeMillis() - firstLaunch) / (1000L * 60L * 60L * 24L)
        if (!isPro && daysPassed >= 3L) {
            Log.d("VoiceNotify", "Озвучка отключена: пробный период завершён")
            return
        }

        val queueMode = if (delayMs == 0L) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        if (delayMs > 0L) {
            mainHandler.postDelayed({ speakOnMainThread(appName, queueMode) }, delayMs)
        } else {
            mainHandler.post { speakOnMainThread(appName, queueMode) }
        }
    }

    private fun speakOnMainThread(appName: String, queueMode: Int) {
        // Проверяем ползунок громкости уведомлений и режим звука телефона
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val notifVolume = audioManager.getStreamVolume(AudioManager.STREAM_NOTIFICATION)
        if (audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL || notifVolume == 0) {
            Log.d("VoiceNotify", "Пропуск: звук уведомлений на минимуме или включён беззвучный режим")
            return
        }

        if (!isTtsReady || tts == null) {
            Log.w("VoiceNotify", "TTS не готов — ставим '$appName' в очередь и перезапускаем TTS")
            pendingPhrases.add(appName to queueMode)
            initTts()
            return
        }

        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val speedProgress = prefs.getInt("speed_progress", 50)
        val pitchProgress = prefs.getInt("pitch_progress", 50)
        val savedVoiceName = prefs.getString("selected_voice_name", null)

        if (savedVoiceName != null) {
            val voice: Voice? = tts?.voices?.find { it.name == savedVoiceName }
            if (voice != null) {
                tts?.voice = voice
            }
        }

        val speed = 0.5f + (speedProgress / 100f)
        val pitch = 0.5f + (pitchProgress / 100f)
        tts?.setSpeechRate(speed)
        tts?.setPitch(pitch)

        // Привязываем голос TTS к ползунку громкости уведомлений
        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_NOTIFICATION)
        }

        val res = tts?.speak(
            appName,
            queueMode,
            params,
            "app_name_${System.currentTimeMillis()}"
        ) ?: TextToSpeech.ERROR

        if (res != TextToSpeech.SUCCESS) {
            Log.e("VoiceNotify", "speak() вернул ошибку ($res) — перезапускаем TTS")
            pendingPhrases.add(appName to queueMode)
            initTts()
        } else {
            Log.d("VoiceNotify", "Озвучиваем (громкость уведомлений=$notifVolume): $appName")
        }
    }
}
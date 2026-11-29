package ru.ebond.voicenotify

import android.app.Application
import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.util.Log
import java.util.Locale

class VoiceNotifyApp : Application(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var isTtsReady = false

    override fun onCreate() {
        super.onCreate()
        // Инициализируем системный TTS
        tts = TextToSpeech(this, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("ru", "RU"))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.e("VoiceNotify", "Ошибка: Русский язык не поддерживается TTS.")
            } else {
                isTtsReady = true
                Log.d("VoiceNotify", "TTS готов к работе!")
            }
        } else {
            Log.e("VoiceNotify", "Ошибка инициализации TTS.")
        }
    }

    fun speakAppName(appName: String) {
        if (!isTtsReady || tts == null) return

        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)

        // Читаем настройки
        val speedProgress = prefs.getInt("speed_progress", 50)
        val pitchProgress = prefs.getInt("pitch_progress", 50)
        val savedVoiceName = prefs.getString("selected_voice_name", null)

        // Применяем выбранный голос
        if (savedVoiceName != null) {
            val voice: Voice? = tts?.voices?.find { it.name == savedVoiceName }
            if (voice != null) {
                tts?.voice = voice
            }
        }

        // Применяем скорость и тональность
        val speed = 0.5f + (speedProgress / 100f)
        val pitch = 0.5f + (pitchProgress / 100f)

        tts?.setSpeechRate(speed)
        tts?.setPitch(pitch)

        // QUEUE_ADD выстраивает уведомления в очередь, чтобы они не перебивали друг друга
        tts?.speak(appName, TextToSpeech.QUEUE_ADD, null, "app_name_${System.currentTimeMillis()}")
        Log.d("VoiceNotify", "Озвучиваем: $appName")
    }
}
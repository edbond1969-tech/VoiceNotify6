package ru.ebond.voicenotify

import android.app.Application
import android.content.Context
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale

class VoiceNotifyApp : Application(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var isTtsReady = false

    override fun onCreate() {
        super.onCreate()
        val rhVoicePackage = "com.github.olga_yakovleva.rhvoice.android"
        tts = TextToSpeech(this, this, rhVoicePackage)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("ru", "RU"))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.e("VoiceNotify", "Русский язык не поддерживается.")
                val googleTtsPackage = "com.google.android.tts"
                tts = TextToSpeech(this, this, googleTtsPackage)
            } else {
                isTtsReady = true
                Log.d("VoiceNotify", "TTS готов к работе")
            }
        } else {
            Log.e("VoiceNotify", "Ошибка инициализации TTS")
        }
    }

    fun speakAppName(appName: String) {
        if (!isTtsReady) return

        // ЧИТАЕМ НАСТРОЙКИ ИЗ ПАМЯТИ
        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val speedProgress = prefs.getInt("speed_progress", 50) // по умолчанию 50
        val pitchProgress = prefs.getInt("pitch_progress", 50) // по умолчанию 50

        // Переводим положение ползунков (0-100) в коэффициенты (0.5 - 1.5)
        val speed = 0.5f + (speedProgress / 100f)
        val pitch = 0.5f + (pitchProgress / 100f)

        tts?.setSpeechRate(speed)
        tts?.setPitch(pitch)

        tts?.speak(appName, TextToSpeech.QUEUE_FLUSH, null, "app_name")
    }
}
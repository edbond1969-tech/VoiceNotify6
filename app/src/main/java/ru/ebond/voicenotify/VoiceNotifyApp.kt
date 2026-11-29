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

        tts?.speak(appName, TextToSpeech.QUEUE_ADD, null, "app_name_${System.currentTimeMillis()}")
        Log.d("VoiceNotify", "Озвучиваем: $appName")
    }
}
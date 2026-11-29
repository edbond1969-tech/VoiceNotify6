package ru.ebond.voicenotify

import android.app.Application
import android.content.Context
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale

class VoiceNotifyApp : Application(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var isTtsReady = false

    // Флаг, чтобы не уйти в бесконечный цикл попыток инициализации
    private var isFallbackAttempted = false

    override fun onCreate() {
        super.onCreate()
        initRhVoice()
    }

    // 1. Сначала пытаемся запустить RHVoice
    private fun initRhVoice() {
        Log.d("VoiceNotify", "Попытка инициализировать RHVoice...")
        val rhVoicePackage = "com.github.olga_yakovleva.rhvoice.android"
        tts = TextToSpeech(this, this, rhVoicePackage)
    }

    // 2. Если RHVoice не сработал, отключаем его и запускаем системный TTS
    private fun initSystemTts() {
        Log.d("VoiceNotify", "Попытка инициализировать системный TTS...")
        // Обязательно уничтожаем старый движок перед созданием нового!
        tts?.shutdown()
        tts = TextToSpeech(this, this) // Без указания пакета = системный по умолчанию
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("ru", "RU"))

            // Если язык не поддерживается
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                if (!isFallbackAttempted) {
                    isFallbackAttempted = true
                    initSystemTts()
                } else {
                    Log.e("VoiceNotify", "Ни RHVoice, ни системный TTS не поддерживают русский язык.")
                }
            } else {
                isTtsReady = true
                Log.d("VoiceNotify", "TTS успешно инициализирован!")
            }
        } else {
            // Если инициализация вообще провалилась (например, движок не установлен)
            if (!isFallbackAttempted) {
                isFallbackAttempted = true
                initSystemTts()
            } else {
                Log.e("VoiceNotify", "Критическая ошибка: TTS не инициализирован.")
            }
        }
    }

    fun speakAppName(appName: String) {
        if (!isTtsReady || tts == null) return

        // ЧИТАЕМ НАСТРОЙКИ ИЗ ПАМЯТИ
        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val speedProgress = prefs.getInt("speed_progress", 50) // по умолчанию 50
        val pitchProgress = prefs.getInt("pitch_progress", 50) // по умолчанию 50

        // Переводим положение ползунков (0-100) в коэффициенты (0.5 - 1.5)
        val speed = 0.5f + (speedProgress / 100f)
        val pitch = 0.5f + (pitchProgress / 100f)

        tts?.setSpeechRate(speed)
        tts?.setPitch(pitch)

        // ВАЖНО: Используем QUEUE_ADD, чтобы уведомления не перебивали друг друга.
        // Если придет 3 сообщения подряд, он прочитает "Ватсап, Телеграм, Сбер".
        // Если поставите QUEUE_FLUSH, он оборвет "Ватсап" на полуслове и прочитает только "Сбер".
        tts?.speak(appName, TextToSpeech.QUEUE_ADD, null, "app_name_${System.currentTimeMillis()}")
    }

    // Опционально: очистка ресурсов, если приложение закрывается системой
    override fun onTerminate() {
        tts?.stop()
        tts?.shutdown()
        super.onTerminate()
    }
}
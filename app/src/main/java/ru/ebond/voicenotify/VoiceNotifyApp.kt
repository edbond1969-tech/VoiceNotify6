package ru.ebond.voicenotify

import android.app.Application
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import java.util.Locale
import java.util.UUID

class VoiceNotifyApp : Application(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var audioFocusRequest: AudioFocusRequest? = null

    override fun onCreate() {
        super.onCreate()
        TrialManager.initTrial(this)
        tts = TextToSpeech(this, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val ruLocale = Locale("ru", "RU")
            val result = tts?.setLanguage(ruLocale)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.w("VoiceNotify", "Русский пакет TTS не установлен или не поддерживается")
            }

            tts?.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )

            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    abandonAudioFocus()
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    abandonAudioFocus()
                }
            })

            applySavedVoice()
            isTtsReady = true
        } else {
            Log.e("VoiceNotify", "Ошибка инициализации TTS: $status")
        }
    }

    fun applySavedVoice() {
        val engine = tts ?: return
        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val savedVoiceName = prefs.getString("selected_voice_name", "").orEmpty()
        val voices = engine.voices ?: return

        val chosen = if (savedVoiceName.isNotEmpty()) {
            voices.firstOrNull {
                it.name == savedVoiceName &&
                        !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
            }
        } else {
            null
        } ?: voices
            .filter {
                it.locale.language.equals("ru", ignoreCase = true) &&
                        !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
            }
            .sortedWith(
                compareByDescending<Voice> { it.quality }
                    .thenBy { it.isNetworkConnectionRequired }
            )
            .firstOrNull()

        if (chosen != null) {
            engine.voice = chosen
        }
    }

    fun speakAppName(appName: String, delayMs: Long = 0L) {
        if (!TrialManager.isAccessAllowed(this)) {
            Log.d("VoiceNotify", "Озвучка отключена: пробный период завершён")
            return
        }

        val textToSpeak = appName
            .replace(Regex("[_/]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (textToSpeak.isEmpty()) return

        val task = Runnable {
            val engine = tts
            if (engine == null || !isTtsReady) {
                Log.w("VoiceNotify", "TTS ещё не готов")
                return@Runnable
            }

            val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
            val speed = prefs.getFloat("tts_speed", 1.0f).coerceIn(0.5f, 1.5f)
            val pitch = prefs.getFloat("tts_pitch", 1.0f).coerceIn(0.80f, 1.20f)

            applySavedVoice()
            engine.setSpeechRate(speed)
            engine.setPitch(pitch)

            requestAudioFocusDuck()

            val params = Bundle().apply {
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_NOTIFICATION)
            }
            val utteranceId = UUID.randomUUID().toString()
            val queueMode = if (delayMs == 0L) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            engine.speak(textToSpeak, queueMode, params, utteranceId)
        }

        if (delayMs > 0L) {
            mainHandler.postDelayed(task, delayMs)
        } else {
            mainHandler.post(task)
        }
    }

    fun stopSpeaking() {
        mainHandler.removeCallbacksAndMessages(null)
        tts?.stop()
        abandonAudioFocus()
    }

    private fun requestAudioFocusDuck() {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .build()
        audioFocusRequest = req
        audioManager.requestAudioFocus(req)
    }

    private fun abandonAudioFocus() {
        val req = audioFocusRequest ?: return
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.abandonAudioFocusRequest(req)
        audioFocusRequest = null
    }

    override fun onTerminate() {
        super.onTerminate()
        stopSpeaking()
        tts?.shutdown()
    }
}
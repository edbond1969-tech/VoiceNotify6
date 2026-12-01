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

object SpeechTextNormalizer {
    private val replacements = listOf(
        Regex("(?<![\\p{L}\\p{Nd}])ТГ(?![\\p{L}\\p{Nd}])", RegexOption.IGNORE_CASE) to "Тэ Гэ",
        Regex("(?<![\\p{L}\\p{Nd}])ВБ(?![\\p{L}\\p{Nd}])", RegexOption.IGNORE_CASE) to "Вэ Бэ",
        Regex("(?<![\\p{L}\\p{Nd}])СБП(?![\\p{L}\\p{Nd}])", RegexOption.IGNORE_CASE) to "Эс Бэ Пэ",
        Regex("(?<![\\p{L}\\p{Nd}])МТС(?![\\p{L}\\p{Nd}])", RegexOption.IGNORE_CASE) to "Эм Тэ Эс",
        Regex("(?<![\\p{L}\\p{Nd}])ВК(?![\\p{L}\\p{Nd}])", RegexOption.IGNORE_CASE) to "Вэ Ка",
        Regex("(?<![\\p{L}\\p{Nd}])Теле\\s*2(?![\\p{L}\\p{Nd}])", RegexOption.IGNORE_CASE) to "Теле два",
        Regex("(?<![\\p{L}\\p{Nd}])Артем(?![\\p{L}\\p{Nd}])", RegexOption.IGNORE_CASE) to "Артём",
        Regex("(?<![\\p{L}\\p{Nd}])Семен(?![\\p{L}\\p{Nd}])", RegexOption.IGNORE_CASE) to "Семён",
        Regex("(?<![\\p{L}\\p{Nd}])Федор(?![\\p{L}\\p{Nd}])", RegexOption.IGNORE_CASE) to "Фёдор",
        Regex("(?<![\\p{L}\\p{Nd}])Петр(?![\\p{L}\\p{Nd}])", RegexOption.IGNORE_CASE) to "Пётр",
        Regex("(?<![\\p{L}\\p{Nd}])Алена(?![\\p{L}\\p{Nd}])", RegexOption.IGNORE_CASE) to "Алёна"
    )

    fun format(raw: String): String {
        var result = raw.trim()
        if (result.isEmpty()) return result
        for ((pattern, replacement) in replacements) {
            result = pattern.replace(result, replacement)
        }
        if (result.last() !in charArrayOf('.', '!', '?')) {
            result += "."
        }
        return result
    }

    fun pickBestRussianVoice(tts: TextToSpeech?): Voice? {
        val voices = tts?.voices ?: return null
        return voices
            .filter {
                it.locale.language == "ru" &&
                        it.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true
            }
            .sortedWith(
                compareByDescending<Voice> { it.quality }
                    .thenByDescending { it.isNetworkConnectionRequired }
                    .thenBy { it.name }
            )
            .firstOrNull()
    }
}

class VoiceNotifyApp : Application(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var isInitializing = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingPhrases = mutableListOf<Pair<String, Int>>()
    private var activeFocusRequest: AudioFocusRequest? = null

    override fun onCreate() {
        super.onCreate()
        TrialManager.initTrial(this)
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
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) = releaseAudioFocus()
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = releaseAudioFocus()
                    override fun onError(utteranceId: String?, errorCode: Int) = releaseAudioFocus()
                    override fun onStop(utteranceId: String?, interrupted: Boolean) = releaseAudioFocus()
                })
                Log.d("VoiceNotify", "VoiceNotifyApp TTS готов к работе (движок=${tts?.defaultEngine})")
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
        if (!TrialManager.isAccessAllowed(this)) {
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

    fun stopSpeaking() {
        mainHandler.removeCallbacksAndMessages(null)
        pendingPhrases.clear()
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        releaseAudioFocus()
        Log.d("VoiceNotify", "Озвучка экстренно остановлена пользователем")
    }

    private fun speakOnMainThread(appName: String, queueMode: Int) {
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

        val chosenVoice: Voice? = if (savedVoiceName != null) {
            tts?.voices?.find { it.name == savedVoiceName } ?: SpeechTextNormalizer.pickBestRussianVoice(tts)
        } else {
            SpeechTextNormalizer.pickBestRussianVoice(tts)
        }
        if (chosenVoice != null) {
            tts?.voice = chosenVoice
        }

        tts?.setSpeechRate(0.70f + (speedProgress / 100f) * 0.70f)
        tts?.setPitch(0.80f + (pitchProgress / 100f) * 0.40f)

        requestDuckAudioFocus(audioManager)

        val spokenText = SpeechTextNormalizer.format(appName)
        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_NOTIFICATION)
        }

        val res = tts?.speak(
            spokenText,
            queueMode,
            params,
            "app_name_${System.currentTimeMillis()}"
        ) ?: TextToSpeech.ERROR

        if (res != TextToSpeech.SUCCESS) {
            releaseAudioFocus()
            Log.e("VoiceNotify", "speak() вернул ошибку ($res) — перезапускаем TTS")
            pendingPhrases.add(appName to queueMode)
            initTts()
        } else {
            Log.d("VoiceNotify", "Озвучиваем (голос=${chosenVoice?.name}, громкость=$notifVolume): $spokenText")
        }
    }

    private fun requestDuckAudioFocus(audioManager: AudioManager) {
        releaseAudioFocus()
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .build()
        if (audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            activeFocusRequest = req
        }
    }

    private fun releaseAudioFocus() {
        val req = activeFocusRequest ?: return
        activeFocusRequest = null
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.abandonAudioFocusRequest(req)
    }
}
package ru.ebond.voicenotify

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.util.Log
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class VoiceSettingsActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private lateinit var seekBarSpeed: SeekBar
    private lateinit var seekBarPitch: SeekBar
    private lateinit var spinnerVoices: Spinner
    private val availableVoices = mutableListOf<Voice>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_voice_settings)

        tts = TextToSpeech(this, this)
        seekBarSpeed = findViewById(R.id.seekBarSpeed)
        seekBarPitch = findViewById(R.id.seekBarPitch)
        spinnerVoices = findViewById(R.id.spinnerVoices)

        val btnTest = findViewById<Button>(R.id.btnTestVoice)
        val btnSave = findViewById<Button>(R.id.btnSaveSettings)
        val btnDownloadVoices = findViewById<Button>(R.id.btn_download_voices)

        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        seekBarSpeed.progress = prefs.getInt("speed_progress", 50)
        seekBarPitch.progress = prefs.getInt("pitch_progress", 50)

        btnDownloadVoices.setOnClickListener {
            try {
                startActivity(Intent("com.android.settings.TTS_SETTINGS"))
                Toast.makeText(
                    this,
                    "Выберите «Синтезатор речи Google» (или RHVoice) и загрузите русские голоса",
                    Toast.LENGTH_LONG
                ).show()
            } catch (_: Exception) {
                Toast.makeText(this, "Зайдите вручную: Настройки → Спец. возможности → Синтез речи", Toast.LENGTH_LONG).show()
            }
        }

        btnTest.setOnClickListener {
            if (!isTtsReady || tts == null) {
                Toast.makeText(this, "TTS ещё не готов. Подождите...", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val notifVolume = audioManager.getStreamVolume(AudioManager.STREAM_NOTIFICATION)
            if (audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL || notifVolume == 0) {
                Toast.makeText(
                    this,
                    "Включён беззвучный режим или громкость уведомлений на нуле",
                    Toast.LENGTH_LONG
                ).show()
                return@setOnClickListener
            }

            val selectedVoice = availableVoices.getOrNull(spinnerVoices.selectedItemPosition)
            if (selectedVoice != null) {
                tts?.voice = selectedVoice
            }

            tts?.setSpeechRate(0.70f + (seekBarSpeed.progress / 100f) * 0.70f)
            tts?.setPitch(0.80f + (seekBarPitch.progress / 100f) * 0.40f)

            val testPhrase = SpeechTextNormalizer.format("Телеграм, Артём")
            val params = Bundle().apply {
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_NOTIFICATION)
            }
            val result = tts?.speak(testPhrase, TextToSpeech.QUEUE_FLUSH, params, "test")
            if (result == TextToSpeech.ERROR) {
                Toast.makeText(this, "Не удалось воспроизвести. Проверьте установленный TTS.", Toast.LENGTH_LONG).show()
            }
        }

        btnSave.setOnClickListener {
            val selectedVoice = availableVoices.getOrNull(spinnerVoices.selectedItemPosition)
            prefs.edit()
                .putInt("speed_progress", seekBarSpeed.progress)
                .putInt("pitch_progress", seekBarPitch.progress)
                .putString("selected_voice_name", selectedVoice?.name)
                .apply()
            Toast.makeText(this, "Настройки голоса сохранены", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("ru", "RU"))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Toast.makeText(this, "Русский язык не поддерживается. Нажмите «Скачать голоса»!", Toast.LENGTH_LONG).show()
            } else {
                isTtsReady = true
                loadAvailableVoices()
            }
        } else {
            Log.e("VoiceNotify", "Ошибка инициализации TTS")
            Toast.makeText(this, "Ошибка инициализации TTS", Toast.LENGTH_LONG).show()
        }
    }

    private fun loadAvailableVoices() {
        val voices = tts?.voices ?: return
        val russianVoices = voices
            .filter {
                it.locale.language == "ru" &&
                        it.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true
            }
            .sortedWith(
                compareByDescending<Voice> { it.quality }
                    .thenByDescending { it.isNetworkConnectionRequired }
                    .thenBy { it.name }
            )

        availableVoices.clear()
        availableVoices.addAll(russianVoices)

        if (russianVoices.isEmpty()) {
            Toast.makeText(this, "Нет доступных русских голосов. Нажмите «Скачать голоса».", Toast.LENGTH_LONG).show()
        }

        val enginePkg = tts?.defaultEngine
        val engineLabel = tts?.engines?.firstOrNull { it.name == enginePkg }?.label ?: "TTS"

        val voiceLabels = russianVoices.mapIndexed { idx, voice ->
            val qualityTag = when {
                voice.quality >= Voice.QUALITY_VERY_HIGH -> "HD+"
                voice.quality >= Voice.QUALITY_HIGH -> "HD"
                else -> "Обычный"
            }
            val modeTag = if (voice.isNetworkConnectionRequired) "Сеть" else "Офлайн"
            val shortCode = voice.name.removePrefix("ru-ru-x-").removePrefix("ru-RU-").take(14)
            "Голос ${idx + 1} · $qualityTag ($modeTag) [$shortCode] · $engineLabel"
        }

        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, voiceLabels)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerVoices.adapter = adapter

        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val savedVoiceName = prefs.getString("selected_voice_name", null)
        val savedIndex = russianVoices.indexOfFirst { it.name == savedVoiceName }
        if (savedIndex >= 0) {
            spinnerVoices.setSelection(savedIndex)
        } else if (russianVoices.isNotEmpty()) {
            spinnerVoices.setSelection(0)
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
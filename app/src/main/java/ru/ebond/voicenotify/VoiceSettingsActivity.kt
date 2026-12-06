package ru.ebond.voicenotify

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.view.View
import android.widget.ArrayAdapter
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale
import java.util.UUID

class VoiceSettingsActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var seekBarSpeed: SeekBar
    private lateinit var seekBarPitch: SeekBar
    private lateinit var spinnerVoices: Spinner

    private var previewTts: TextToSpeech? = null
    private var isTtsReady = false
    private var availableVoices: List<Voice> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_voice_settings)

        seekBarSpeed = findViewById(R.id.seekBarSpeed)
        seekBarPitch = findViewById(R.id.seekBarPitch)
        spinnerVoices = findViewById(R.id.spinnerVoices)

        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val savedSpeed = prefs.getFloat("tts_speed", 1.0f).coerceIn(0.5f, 1.5f)
        val savedPitch = prefs.getFloat("tts_pitch", 1.0f).coerceIn(0.80f, 1.20f)

        seekBarSpeed.max = 100
        seekBarSpeed.progress = ((savedSpeed - 0.5f) * 100f).toInt().coerceIn(0, 100)

        seekBarPitch.max = 100
        seekBarPitch.progress = (((savedPitch - 0.80f) / 0.40f) * 100f).toInt().coerceIn(0, 100)

        previewTts = TextToSpeech(this, this)

        findViewById<View>(R.id.btnTestVoice).setOnClickListener {
            speakPreview()
        }

        findViewById<View>(R.id.btn_download_voices).setOnClickListener {
            openDownloadVoices()
        }

        findViewById<View>(R.id.btnSaveSettings).setOnClickListener {
            saveSettings()
        }
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            Toast.makeText(this, "Не удалось инициализировать синтез речи", Toast.LENGTH_SHORT).show()
            return
        }

        val engine = previewTts ?: return
        engine.language = Locale("ru", "RU")
        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )

        isTtsReady = true
        loadRussianVoices()
    }

    private fun loadRussianVoices() {
        val engine = previewTts ?: return
        val voices = engine.voices ?: emptySet()

        availableVoices = voices
            .filter { voice ->
                voice.locale?.language.equals("ru", ignoreCase = true) &&
                        voice.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true
            }
            .sortedWith(
                compareByDescending<Voice> { it.quality }
                    .thenBy { it.isNetworkConnectionRequired }
                    .thenBy { it.name }
            )

        val labels = if (availableVoices.isEmpty()) {
            listOf("Системный голос по умолчанию")
        } else {
            availableVoices.mapIndexed { index, voice ->
                val typeLabel = if (voice.isNetworkConnectionRequired) "онлайн" else "офлайн"
                val qualityLabel = when {
                    voice.quality >= Voice.QUALITY_VERY_HIGH -> "очень высокое"
                    voice.quality >= Voice.QUALITY_HIGH -> "высокое"
                    voice.quality >= Voice.QUALITY_NORMAL -> "среднее"
                    else -> "базовое"
                }
                "Голос ${index + 1} ($typeLabel, $qualityLabel)"
            }
        }

        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            labels
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerVoices.adapter = adapter

        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val savedVoiceName = prefs.getString("selected_voice_name", "").orEmpty()
        if (savedVoiceName.isNotEmpty() && availableVoices.isNotEmpty()) {
            val savedIndex = availableVoices.indexOfFirst { it.name == savedVoiceName }
            if (savedIndex >= 0) {
                spinnerVoices.setSelection(savedIndex)
            }
        }
    }

    private fun currentSpeed(): Float {
        return (0.5f + (seekBarSpeed.progress / 100f) * 1.0f).coerceIn(0.5f, 1.5f)
    }

    private fun currentPitch(): Float {
        return (0.80f + (seekBarPitch.progress / 100f) * 0.40f).coerceIn(0.80f, 1.20f)
    }

    private fun selectedVoice(): Voice? {
        if (availableVoices.isEmpty()) return null
        return availableVoices.getOrNull(spinnerVoices.selectedItemPosition)
    }

    private fun speakPreview() {
        val engine = previewTts
        if (engine == null || !isTtsReady) {
            Toast.makeText(this, "Голос ещё загружается", Toast.LENGTH_SHORT).show()
            return
        }

        selectedVoice()?.let { engine.voice = it }
        engine.setSpeechRate(currentSpeed())
        engine.setPitch(currentPitch())

        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_NOTIFICATION)
        }
        engine.speak(
            "Проверка голоса. Входящее уведомление: Телеграм, Алексей.",
            TextToSpeech.QUEUE_FLUSH,
            params,
            UUID.randomUUID().toString()
        )
    }

    private fun openDownloadVoices() {
        try {
            startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
        } catch (_: Exception) {
            try {
                startActivity(Intent("com.android.settings.TTS_SETTINGS"))
            } catch (_: Exception) {
                Toast.makeText(
                    this,
                    "Откройте Настройки → Язык и ввод → Синтез речи",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun saveSettings() {
        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val editor = prefs.edit()
            .putFloat("tts_speed", currentSpeed())
            .putFloat("tts_pitch", currentPitch())

        val voice = selectedVoice()
        if (voice != null) {
            editor.putString("selected_voice_name", voice.name)
        }
        editor.apply()

        (application as VoiceNotifyApp).applySavedVoice()
        Toast.makeText(this, "Настройки голоса сохранены", Toast.LENGTH_SHORT).show()
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        previewTts?.stop()
        previewTts?.shutdown()
    }
}
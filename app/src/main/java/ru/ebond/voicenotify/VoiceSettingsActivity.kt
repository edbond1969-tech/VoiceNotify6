package ru.ebond.voicenotify

import android.content.Context
import android.content.Intent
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
                val intent = Intent("com.android.settings.TTS_SETTINGS")
                startActivity(intent)
                Toast.makeText(this, "Выберите 'Синтезатор речи Google' и скачайте русский язык", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Зайдите вручную: Настройки -> Спец. возможности -> Синтез речи", Toast.LENGTH_LONG).show()
            }
        }

        btnTest.setOnClickListener {
            if (!isTtsReady || tts == null) {
                Toast.makeText(this, "TTS ещё не готов. Подождите...", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val selectedVoice = availableVoices.getOrNull(spinnerVoices.selectedItemPosition)
            if (selectedVoice != null) {
                tts?.voice = selectedVoice
            }

            val speed = 0.5f + (seekBarSpeed.progress / 100f)
            val pitch = 0.5f + (seekBarPitch.progress / 100f)
            tts?.setSpeechRate(speed)
            tts?.setPitch(pitch)

            val result = tts?.speak("Так будет звучать уведомление", TextToSpeech.QUEUE_FLUSH, null, "test")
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
                Toast.makeText(this, "Русский язык не поддерживается. Нажмите 'Скачать голоса'!", Toast.LENGTH_LONG).show()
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
        val russianVoices = voices.filter { it.locale.language == "ru" }.sortedBy { it.name }

        availableVoices.clear()
        availableVoices.addAll(russianVoices)

        if (russianVoices.isEmpty()) {
            Toast.makeText(this, "Нет доступных русских голосов. Нажмите 'Скачать голоса'.", Toast.LENGTH_LONG).show()
        }

        val voiceNames = russianVoices.map { it.name.take(30) }
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, voiceNames)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerVoices.adapter = adapter

        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val savedVoiceName = prefs.getString("selected_voice_name", null)
        val savedIndex = russianVoices.indexOfFirst { it.name == savedVoiceName }
        if (savedIndex >= 0) spinnerVoices.setSelection(savedIndex)
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
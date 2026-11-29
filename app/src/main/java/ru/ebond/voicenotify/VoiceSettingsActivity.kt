package ru.ebond.voicenotify

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class VoiceSettingsActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private lateinit var seekBarSpeed: SeekBar
    private lateinit var seekBarPitch: SeekBar
    private lateinit var spinnerVoices: Spinner

    // Список доступных русских голосов
    private val availableVoices = mutableListOf<Voice>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_voice_settings)

        // Инициализируем TTS
        tts = TextToSpeech(this, this)

        seekBarSpeed = findViewById(R.id.seekBarSpeed)
        seekBarPitch = findViewById(R.id.seekBarPitch)
        spinnerVoices = findViewById(R.id.spinnerVoices)
        val btnTest = findViewById<Button>(R.id.btnTestVoice)
        val btnSave = findViewById<Button>(R.id.btnSaveSettings)

        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        seekBarSpeed.progress = prefs.getInt("speed_progress", 50)
        seekBarPitch.progress = prefs.getInt("pitch_progress", 50)

        btnTest.setOnClickListener {
            if (tts != null) {
                // Применяем выбранный голос для теста
                val selectedVoice = availableVoices.getOrNull(spinnerVoices.selectedItemPosition)
                if (selectedVoice != null) tts?.voice = selectedVoice

                val speed = 0.5f + (seekBarSpeed.progress / 100f)
                val pitch = 0.5f + (seekBarPitch.progress / 100f)
                tts?.setSpeechRate(speed)
                tts?.setPitch(pitch)
                tts?.speak("Так будет звучать уведомление", TextToSpeech.QUEUE_FLUSH, null, "test")
            }
        }

        btnSave.setOnClickListener {
            val selectedVoice = availableVoices.getOrNull(spinnerVoices.selectedItemPosition)
            prefs.edit()
                .putInt("speed_progress", seekBarSpeed.progress)
                .putInt("pitch_progress", seekBarPitch.progress)
                .putString("selected_voice_name", selectedVoice?.name) // Сохраняем имя голоса
                .apply()
            Toast.makeText(this, "Настройки сохранены!", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.setLanguage(Locale("ru", "RU"))
            loadAvailableVoices()
        } else {
            Toast.makeText(this, "Ошибка инициализации TTS", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadAvailableVoices() {
        val voices = tts?.voices
        if (voices == null) return

        // Фильтруем: оставляем только русские голоса
        val russianVoices = voices.filter {
            it.locale.language == "ru"
        }.sortedBy { it.name }

        availableVoices.clear()
        availableVoices.addAll(russianVoices)

        // Формируем красивые названия для списка
        val voiceNames = russianVoices.map { voice ->
            if (voice.isNetworkConnectionRequired) {
                "Сетевой: ${voice.name}" // Требует интернет
            } else {
                "Локальный: ${voice.name}" // Работает без интернета
            }
        }

        if (voiceNames.isEmpty()) {
            val emptyList = listOf("Русские голоса не найдены")
            val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, emptyList)
            spinnerVoices.adapter = adapter
        } else {
            val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, voiceNames)
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            spinnerVoices.adapter = adapter

            // Восстанавливаем сохраненный голос
            val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
            val savedVoiceName = prefs.getString("selected_voice_name", null)
            val savedIndex = russianVoices.indexOfFirst { it.name == savedVoiceName }
            if (savedIndex >= 0) {
                spinnerVoices.setSelection(savedIndex)
            }
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
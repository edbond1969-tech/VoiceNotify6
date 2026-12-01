package ru.ebond.voicenotify

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class VoiceSettingsActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private var probeTts: TextToSpeech? = null
    private val availableVoices = mutableListOf<Voice>()
    private var selectedVoiceName: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_voice_settings)

        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val seekBarSpeed = findViewById<SeekBar>(R.id.seekBarSpeed)
        val seekBarPitch = findViewById<SeekBar>(R.id.seekBarPitch)
        val btnManagePhonetics = findViewById<Button>(R.id.btnManagePhonetics)
        val btnTestVoice = findViewById<Button>(R.id.btnTestVoice)
        val btnDownloadVoices = findViewById<Button>(R.id.btn_download_voices)
        val btnSaveSettings = findViewById<Button>(R.id.btnSaveSettings)

        val savedSpeed = prefs.getFloat("tts_speed", 1.0f).coerceIn(0.5f, 1.5f)
        val savedPitch = prefs.getFloat("tts_pitch", 1.0f).coerceIn(0.80f, 1.20f)
        selectedVoiceName = prefs.getString("selected_voice_name", "").orEmpty()

        seekBarSpeed.progress = ((savedSpeed - 0.5f) * 100f).toInt().coerceIn(0, 100)
        seekBarPitch.progress = (((savedPitch - 0.80f) / 0.40f) * 100f).toInt().coerceIn(0, 100)

        btnManagePhonetics.setOnClickListener {
            startActivity(Intent(this, PhoneticDictionaryActivity::class.java))
        }

        fun persistVoicePrefs() {
            val speed = 0.5f + (seekBarSpeed.progress / 100f)
            val pitch = 0.80f + (seekBarPitch.progress / 100f) * 0.40f
            prefs.edit()
                .putFloat("tts_speed", speed)
                .putFloat("tts_pitch", pitch)
                .putString("selected_voice_name", selectedVoiceName)
                .apply()
            (application as VoiceNotifyApp).applySavedVoice()
        }

        btnTestVoice.setOnClickListener {
            persistVoicePrefs()
            (application as VoiceNotifyApp).speakAppName("Теле2, Алена. Так будет звучать уведомление.")
        }

        btnDownloadVoices.setOnClickListener {
            try {
                startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
            } catch (_: Exception) {
                try {
                    startActivity(Intent("com.android.settings.TTS_SETTINGS"))
                } catch (_: Exception) {
                    Toast.makeText(this, "Откройте настройки речи в меню телефона", Toast.LENGTH_SHORT).show()
                }
            }
        }

        btnSaveSettings.setOnClickListener {
            persistVoicePrefs()
            Toast.makeText(this, "Настройки голоса сохранены", Toast.LENGTH_SHORT).show()
            finish()
        }

        probeTts = TextToSpeech(this, this)
    }

    override fun onResume() {
        super.onResume()
        val count = PhoneticDictionary.getUserRules(this).size
        val builtinText = if (PhoneticDictionary.isBuiltinEnabled(this)) {
            "встроенный вкл"
        } else {
            "встроенный выкл"
        }
        findViewById<TextView>(R.id.tvPhoneticSummary).text =
            "Моих правил: $count · $builtinText"
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        probeTts?.language = Locale("ru", "RU")

        val spinner = findViewById<Spinner>(R.id.spinnerVoices)
        val rawVoices = probeTts?.voices.orEmpty()
        availableVoices.clear()
        availableVoices.addAll(
            rawVoices
                .filter {
                    it.locale.language.equals("ru", ignoreCase = true) &&
                            !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
                }
                .sortedWith(
                    compareByDescending<Voice> { it.quality }
                        .thenBy { it.isNetworkConnectionRequired }
                        .thenBy { it.name }
                )
        )

        val labels = mutableListOf("Автовыбор лучшего русского голоса")
        availableVoices.forEachIndexed { idx, v ->
            val qualityTag = if (v.quality >= Voice.QUALITY_HIGH) "HD" else "Стандарт"
            val netTag = if (v.isNetworkConnectionRequired) "Сеть" else "Офлайн"
            labels.add("Голос ${idx + 1} ($qualityTag, $netTag) · ${v.name}")
        }

        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinner.adapter = adapter

        val savedIdx = availableVoices.indexOfFirst { it.name == selectedVoiceName }
        if (savedIdx >= 0) {
            spinner.setSelection(savedIdx + 1)
        }

        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                selectedVoiceName = if (position == 0) "" else availableVoices[position - 1].name
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        probeTts?.shutdown()
    }
}
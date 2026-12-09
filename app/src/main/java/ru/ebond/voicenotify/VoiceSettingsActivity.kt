package ru.ebond.voicenotify

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class VoiceSettingsActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var prefs: SharedPreferences
    private var seekBarSpeed: SeekBar? = null
    private var seekBarPitch: SeekBar? = null
    private var spinnerVoices: Spinner? = null
    private var btnTestVoice: Button? = null
    private var btnDownloadVoices: Button? = null
    private var btnSaveSettings: Button? = null

    private var tts: TextToSpeech? = null
    private var isTtsReady = false

    private val voiceItems = mutableListOf<VoiceItem>()
    private var selectedVoiceName: String = ""

    private data class VoiceItem(
        val voiceName: String,
        val label: String,
        val voice: Voice?
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_voice_settings)

        prefs = getSharedPreferences(VoiceNotifyApp.PREFS_NAME, Context.MODE_PRIVATE)

        seekBarSpeed = findViewById(R.id.seekBarSpeed)
        seekBarPitch = findViewById(R.id.seekBarPitch)
        spinnerVoices = findViewById(R.id.spinnerVoices)
        btnTestVoice = findViewById(R.id.btnTestVoice)
        btnDownloadVoices = findViewById(R.id.btn_download_voices)
        btnSaveSettings = findViewById(R.id.btnSaveSettings)

        seekBarSpeed?.progress = readProgressPref("tts_speed", isPitch = false, defaultProgress = 50)
        seekBarPitch?.progress = readProgressPref("tts_pitch", isPitch = true, defaultProgress = 50)
        selectedVoiceName = try {
            prefs.getString("selected_voice_name", "").orEmpty()
        } catch (_: Exception) {
            ""
        }

        populateFallbackVoice()
        initTtsEngine()

        spinnerVoices?.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                val item = voiceItems.getOrNull(position) ?: return
                selectedVoiceName = item.voiceName
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        btnTestVoice?.setOnClickListener {
            speakTestPhrase()
        }

        btnDownloadVoices?.setOnClickListener {
            openTtsVoiceInstaller()
        }

        btnSaveSettings?.setOnClickListener {
            val speed = (0.5f + (seekBarSpeed?.progress ?: 50) / 100f).coerceIn(0.5f, 1.5f)
            val pitch = (0.8f + ((seekBarPitch?.progress ?: 50) / 100f) * 0.4f).coerceIn(0.8f, 1.2f)

            prefs.edit()
                .putFloat("tts_speed", speed)
                .putFloat("tts_pitch", pitch)
                .putString("selected_voice_name", selectedVoiceName)
                .apply()

            Toast.makeText(this, "Настройки голоса сохранены", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun readProgressPref(key: String, isPitch: Boolean, defaultProgress: Int): Int {
        return when (val raw = prefs.all[key]) {
            is Int -> raw.coerceIn(0, 100)
            is Long -> raw.toInt().coerceIn(0, 100)
            is Float -> {
                val converted = if (isPitch) {
                    ((raw - 0.8f) / 0.4f) * 100f
                } else {
                    (raw - 0.5f) * 100f
                }
                converted.toInt().coerceIn(0, 100)
            }
            else -> defaultProgress
        }
    }

    private fun initTtsEngine() {
        isTtsReady = false
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        try {
            tts = TextToSpeech(this, this)
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Ошибка запуска TTS: ${e.localizedMessage ?: "проверьте синтезатор речи"}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onInit(status: Int) {
        if (isFinishing || isDestroyed) return
        if (status != TextToSpeech.SUCCESS) {
            isTtsReady = false
            populateFallbackVoice()
            Toast.makeText(
                this,
                "Не удалось запустить синтезатор речи. Проверьте «Скачать голоса».",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val engine = tts ?: return
        try {
            val ruLocale = Locale("ru", "RU")
            val langResult = engine.setLanguage(ruLocale)
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.language = Locale.getDefault()
            }
            applyAudioAttributes(engine)
            isTtsReady = true
            loadAvailableVoices(engine)
        } catch (_: Exception) {
            isTtsReady = true
            populateFallbackVoice()
        }
    }

    private fun loadAvailableVoices(engine: TextToSpeech) {
        voiceItems.clear()
        voiceItems.add(
            VoiceItem(
                voiceName = "",
                label = "Системный русский по умолчанию",
                voice = null
            )
        )

        val rawVoices = try {
            engine.voices?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }

        val ruVoices = rawVoices
            .filter { it.locale?.language.equals("ru", ignoreCase = true) }
            .sortedWith(
                compareBy<Voice> { it.isNetworkConnectionRequired }
                    .thenBy { it.name }
            )

        val candidates = if (ruVoices.isNotEmpty()) ruVoices else rawVoices.sortedBy { it.name }

        for ((index, voice) in candidates.withIndex()) {
            val langTag = voice.locale?.displayLanguage?.replaceFirstChar { it.uppercase() } ?: "TTS"
            val modeTag = if (voice.isNetworkConnectionRequired) "онлайн" else "офлайн"
            val shortName = voice.name
                .substringAfterLast('-')
                .substringBefore('#')
                .ifBlank { "голос ${index + 1}" }
            voiceItems.add(
                VoiceItem(
                    voiceName = voice.name,
                    label = "$langTag · $shortName ($modeTag)",
                    voice = voice
                )
            )
        }

        val spinner = spinnerVoices ?: return
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            voiceItems.map { it.label }
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinner.adapter = adapter

        val savedIndex = voiceItems.indexOfFirst { it.voiceName == selectedVoiceName }
        if (savedIndex >= 0) {
            spinner.setSelection(savedIndex)
        } else {
            spinner.setSelection(0)
            selectedVoiceName = ""
        }
    }

    private fun populateFallbackVoice() {
        val spinner = spinnerVoices ?: return
        voiceItems.clear()
        voiceItems.add(VoiceItem("", "Системный по умолчанию", null))
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            voiceItems.map { it.label }
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinner.adapter = adapter
    }

    private fun speakTestPhrase() {
        val engine = tts
        if (engine == null || !isTtsReady) {
            Toast.makeText(this, "Перезапуск синтезатора речи…", Toast.LENGTH_SHORT).show()
            initTtsEngine()
            return
        }

        try {
            applyAudioAttributes(engine)

            val speed = (0.5f + (seekBarSpeed?.progress ?: 50) / 100f).coerceIn(0.5f, 1.5f)
            val pitch = (0.8f + ((seekBarPitch?.progress ?: 50) / 100f) * 0.4f).coerceIn(0.8f, 1.2f)
            engine.setSpeechRate(speed)
            engine.setPitch(pitch)

            val chosenVoice = voiceItems.firstOrNull { it.voiceName == selectedVoiceName }?.voice
            if (chosenVoice != null) {
                engine.voice = chosenVoice
            } else {
                engine.setLanguage(Locale("ru", "RU"))
            }

            val params = Bundle().apply {
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, VoiceNotifyApp.getLegacyAudioStream(prefs))
            }

            val result = engine.speak(
                "Телеграм. Так звучит входящее уведомление",
                TextToSpeech.QUEUE_FLUSH,
                params,
                "voice_test_${System.currentTimeMillis()}"
            )

            if (result != TextToSpeech.SUCCESS) {
                Toast.makeText(this, "Ошибка озвучки, перезапускаем движок…", Toast.LENGTH_SHORT).show()
                initTtsEngine()
            }
        } catch (_: Exception) {
            initTtsEngine()
        }
    }

    private fun applyAudioAttributes(engine: TextToSpeech) {
        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(VoiceNotifyApp.getAudioUsage(prefs))
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
    }

    private fun openTtsVoiceInstaller() {
        try {
            startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
        } catch (_: Exception) {
            try {
                startActivity(Intent("com.android.settings.TTS_SETTINGS"))
            } catch (_: Exception) {
                Toast.makeText(
                    this,
                    "Откройте Настройки телефона → Спец. возможности / Система → Синтез речи",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    override fun onDestroy() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        super.onDestroy()
    }
}
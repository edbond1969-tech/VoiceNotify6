package ru.ebond.voicenotify

import android.content.Context
import android.os.Bundle
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class VoiceSettingsActivity : AppCompatActivity() {

    private lateinit var prefs: android.content.SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide() // Скрываем черную панель
        setContentView(R.layout.activity_voice_settings)
        title = "Настройки голоса"

        prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)

        val seekSpeed = findViewById<SeekBar>(R.id.seekBarSpeed)
        val seekPitch = findViewById<SeekBar>(R.id.seekBarPitch)
        val tvSpeed = findViewById<TextView>(R.id.tvSpeedValue)
        val tvPitch = findViewById<TextView>(R.id.tvPitchValue)

        // Загружаем сохраненные значения (по умолчанию 50 = 1.0x)
        val savedSpeed = prefs.getInt("speed_progress", 50)
        val savedPitch = prefs.getInt("pitch_progress", 50)

        seekSpeed.progress = savedSpeed
        seekPitch.progress = savedPitch
        updateTextLabels(savedSpeed, savedPitch, tvSpeed, tvPitch)

        // Обработка изменения скорости
        seekSpeed.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                updateTextLabels(progress, seekPitch.progress, tvSpeed, tvPitch)
                prefs.edit().putInt("speed_progress", progress).apply()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        // Обработка изменения тембра
        seekPitch.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                updateTextLabels(seekSpeed.progress, progress, tvSpeed, tvPitch)
                prefs.edit().putInt("pitch_progress", progress).apply()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        // Кнопка проверки звука
        findViewById<Button>(R.id.btnTestVoice).setOnClickListener {
            (application as VoiceNotifyApp).speakAppName("Пример озвучки")
        }
    }

    // Обновляет текст над ползунками (например, "1.2x")
    private fun updateTextLabels(speedProg: Int, pitchProg: Int, tvSpeed: TextView, tvPitch: TextView) {
        val speedMultiplier = 0.5f + (speedProg / 100f) // от 0.5 до 1.5
        val pitchMultiplier = 0.5f + (pitchProg / 100f) // от 0.5 до 1.5

        tvSpeed.text = String.format("%.1fx", speedMultiplier)
        tvPitch.text = String.format("%.1fx", pitchMultiplier)
    }
}
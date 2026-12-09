package ru.ebond.voicenotify

import android.app.TimePickerDialog
import android.content.Context
import android.os.Bundle
import android.widget.Button
import android.widget.RadioGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.materialswitch.MaterialSwitch
import java.util.Locale

class AudioQuietActivity : AppCompatActivity() {

    private var quietStartMin = 23 * 60
    private var quietEndMin = 7 * 60

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_audio_quiet)

        val prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)
        val rgAudioOutput = findViewById<RadioGroup>(R.id.rgAudioOutput)
        val rgCallBehavior = findViewById<RadioGroup>(R.id.rgCallBehavior)
        val switchSkipScreenOn = findViewById<MaterialSwitch>(R.id.switchSkipScreenOn)
        val switchWaitSystemSound = findViewById<MaterialSwitch>(R.id.switchWaitSystemSound)
        val rgAudioStream = findViewById<RadioGroup>(R.id.rgAudioStream)
        val switchQuietHours = findViewById<MaterialSwitch>(R.id.switchQuietHours)
        val btnQuietStart = findViewById<Button>(R.id.btnQuietStart)
        val btnQuietEnd = findViewById<Button>(R.id.btnQuietEnd)
        val btnSaveAudioQuiet = findViewById<Button>(R.id.btnSaveAudioQuiet)

        when (prefs.getString("audio_route_rule", "all")) {
            "headphones_only" -> rgAudioOutput.check(R.id.rbAudioHeadphones)
            "bluetooth_only" -> rgAudioOutput.check(R.id.rbAudioBluetooth)
            else -> rgAudioOutput.check(R.id.rbAudioAll)
        }

        when (prefs.getString("call_behavior", "skip")) {
            "delay_after_call" -> rgCallBehavior.check(R.id.rbCallDelay)
            else -> rgCallBehavior.check(R.id.rbCallSkip)
        }

        switchSkipScreenOn.isChecked = prefs.getBoolean("skip_when_screen_on", false)
        switchWaitSystemSound.isChecked = prefs.getBoolean("wait_for_system_sound", true)

        when (prefs.getString("tts_audio_stream", "notification")) {
            "music" -> rgAudioStream.check(R.id.rbStreamMusic)
            "alarm" -> rgAudioStream.check(R.id.rbStreamAlarm)
            else -> rgAudioStream.check(R.id.rbStreamNotification)
        }

        quietStartMin = prefs.getInt("quiet_start_min", 23 * 60)
        quietEndMin = prefs.getInt("quiet_end_min", 7 * 60)
        switchQuietHours.isChecked = prefs.getBoolean("quiet_enabled", false)

        fun formatMinutes(total: Int): String =
            String.format(Locale.US, "%02d:%02d", total / 60, total % 60)

        btnQuietStart.text = "С " + formatMinutes(quietStartMin)
        btnQuietEnd.text = "До " + formatMinutes(quietEndMin)

        btnQuietStart.setOnClickListener {
            TimePickerDialog(this, { _, h, m ->
                quietStartMin = h * 60 + m
                btnQuietStart.text = "С " + formatMinutes(quietStartMin)
            }, quietStartMin / 60, quietStartMin % 60, true).show()
        }

        btnQuietEnd.setOnClickListener {
            TimePickerDialog(this, { _, h, m ->
                quietEndMin = h * 60 + m
                btnQuietEnd.text = "До " + formatMinutes(quietEndMin)
            }, quietEndMin / 60, quietEndMin % 60, true).show()
        }

        btnSaveAudioQuiet.setOnClickListener {
            val audioRule = when (rgAudioOutput.checkedRadioButtonId) {
                R.id.rbAudioHeadphones -> "headphones_only"
                R.id.rbAudioBluetooth -> "bluetooth_only"
                else -> "all"
            }

            val callBehavior = when (rgCallBehavior.checkedRadioButtonId) {
                R.id.rbCallDelay -> "delay_after_call"
                else -> "skip"
            }

            val audioStream = when (rgAudioStream.checkedRadioButtonId) {
                R.id.rbStreamMusic -> "music"
                R.id.rbStreamAlarm -> "alarm"
                else -> "notification"
            }

            prefs.edit()
                .putString("audio_route_rule", audioRule)
                .putString("call_behavior", callBehavior)
                .putBoolean("skip_when_screen_on", switchSkipScreenOn.isChecked)
                .putBoolean("wait_for_system_sound", switchWaitSystemSound.isChecked)
                .putString("tts_audio_stream", audioStream)
                .putBoolean("quiet_enabled", switchQuietHours.isChecked)
                .putInt("quiet_start_min", quietStartMin)
                .putInt("quiet_end_min", quietEndMin)
                .apply()

            (application as VoiceNotifyApp).applySavedAudioAttributes()
            Toast.makeText(this, "Настройки сохранены", Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}
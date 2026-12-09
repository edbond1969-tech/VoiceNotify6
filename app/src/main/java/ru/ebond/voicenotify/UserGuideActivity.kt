package ru.ebond.voicenotify

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class UserGuideActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_user_guide)

        findViewById<Button>(R.id.btn_guide_open_notif).setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (_: Exception) {
                Toast.makeText(this, "Откройте Настройки → Доступ к уведомлениям", Toast.LENGTH_LONG).show()
            }
        }

        findViewById<Button>(R.id.btn_guide_open_battery).setOnClickListener {
            try {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            } catch (_: Exception) {
                try {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                } catch (_: Exception) {
                    Toast.makeText(this, "Откройте Настройки → Батарея → Без ограничений", Toast.LENGTH_LONG).show()
                }
            }
        }

        findViewById<Button>(R.id.btn_guide_open_filters).setOnClickListener {
            startActivity(Intent(this, MessageFiltersActivity::class.java))
        }

        findViewById<Button>(R.id.btn_guide_open_audio).setOnClickListener {
            startActivity(Intent(this, AudioQuietActivity::class.java))
        }

        findViewById<Button>(R.id.btn_guide_open_voice).setOnClickListener {
            startActivity(Intent(this, VoiceSettingsActivity::class.java))
        }

        findViewById<Button>(R.id.btn_guide_back).setOnClickListener {
            finish()
        }
    }
}
package ru.ebond.voicenotify

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity

class UserGuideActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_user_guide)

        findViewById<Button>(R.id.btn_guide_open_notif).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        findViewById<Button>(R.id.btn_guide_open_battery).setOnClickListener {
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:$packageName")
                    )
                )
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }

        findViewById<Button>(R.id.btn_guide_open_voice).setOnClickListener {
            startActivity(Intent(this, VoiceSettingsActivity::class.java))
        }

        findViewById<Button>(R.id.btn_guide_open_phonetics).setOnClickListener {
            startActivity(Intent(this, PhoneticDictionaryActivity::class.java))
        }

        findViewById<Button>(R.id.btn_guide_back).setOnClickListener {
            finish()
        }
    }
}
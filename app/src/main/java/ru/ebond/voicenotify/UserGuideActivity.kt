package ru.ebond.voicenotify

import android.os.Bundle
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity

class UserGuideActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_user_guide)

        findViewById<Button>(R.id.btn_guide_back).setOnClickListener {
            finish() // Закрывает инструкцию и возвращает назад
        }
    }
}
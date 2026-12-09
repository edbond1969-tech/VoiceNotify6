package ru.ebond.voicenotify

import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.materialswitch.MaterialSwitch

class MessageFiltersActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var switchSpeakMessageText: MaterialSwitch
    private lateinit var layoutBodyOptions: LinearLayout
    private lateinit var btnSelectTextApps: Button
    private lateinit var rgMaxBodyLength: RadioGroup
    private lateinit var switchCleanLinksEmoji: MaterialSwitch
    private lateinit var switchMaskDigitCodes: MaterialSwitch
    private lateinit var etStopWords: EditText

    private val selectedTextApps = mutableSetOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_message_filters)

        prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)

        switchSpeakMessageText = findViewById(R.id.switchSpeakMessageText)
        layoutBodyOptions = findViewById(R.id.layoutBodyOptions)
        btnSelectTextApps = findViewById(R.id.btnSelectTextApps)
        rgMaxBodyLength = findViewById(R.id.rgMaxBodyLength)
        switchCleanLinksEmoji = findViewById(R.id.switchCleanLinksEmoji)
        switchMaskDigitCodes = findViewById(R.id.switchMaskDigitCodes)
        etStopWords = findViewById(R.id.etStopWords)
        val btnSave = findViewById<Button>(R.id.btnSaveMessageFilters)

        val speakTextEnabled = prefs.getBoolean("speak_message_text", false)
        selectedTextApps.clear()
        selectedTextApps.addAll(prefs.getStringSet("text_enabled_apps", emptySet()) ?: emptySet())

        switchSpeakMessageText.isChecked = speakTextEnabled
        when (prefs.getInt("max_message_length", 120)) {
            80 -> rgMaxBodyLength.check(R.id.rbLen80)
            200 -> rgMaxBodyLength.check(R.id.rbLen200)
            else -> rgMaxBodyLength.check(R.id.rbLen120)
        }
        switchCleanLinksEmoji.isChecked = prefs.getBoolean("clean_links_emoji", true)
        switchMaskDigitCodes.isChecked = prefs.getBoolean("mask_digit_codes", true)
        etStopWords.setText(
            prefs.getString("stop_words", "печатает, набирает, реакци, промокод, акция")
        )

        updateBodyOptionsState(speakTextEnabled)
        updateSelectAppsButtonTitle()

        switchSpeakMessageText.setOnCheckedChangeListener { _, isChecked ->
            updateBodyOptionsState(isChecked)
        }

        btnSelectTextApps.setOnClickListener {
            showTextAppsPickerDialog()
        }

        btnSave.setOnClickListener {
            val maxLength = when (rgMaxBodyLength.checkedRadioButtonId) {
                R.id.rbLen80 -> 80
                R.id.rbLen200 -> 200
                else -> 120
            }

            prefs.edit()
                .putBoolean("speak_message_text", switchSpeakMessageText.isChecked)
                .putStringSet("text_enabled_apps", selectedTextApps.toSet())
                .putInt("max_message_length", maxLength)
                .putBoolean("clean_links_emoji", switchCleanLinksEmoji.isChecked)
                .putBoolean("mask_digit_codes", switchMaskDigitCodes.isChecked)
                .putString("stop_words", etStopWords.text.toString().trim())
                .apply()

            Toast.makeText(this, "Фильтры сохранены", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun updateBodyOptionsState(enabled: Boolean) {
        layoutBodyOptions.visibility = if (enabled) View.VISIBLE else View.GONE
    }

    private fun updateSelectAppsButtonTitle() {
        btnSelectTextApps.text = if (selectedTextApps.isEmpty()) {
            "Выбрать приложения для чтения текста"
        } else {
            "Приложения для чтения текста (${selectedTextApps.size})"
        }
    }

    private fun showTextAppsPickerDialog() {
        val enabledApps = prefs.getStringSet("enabled_apps", emptySet()) ?: emptySet()
        if (enabledApps.isEmpty()) {
            Toast.makeText(
                this,
                "Сначала отметьте нужные программы в разделе «Приложения»",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val items = enabledApps.map { pkg ->
            try {
                val appInfo = packageManager.getApplicationInfo(pkg, 0)
                val label = packageManager.getApplicationLabel(appInfo).toString()
                pkg to label
            } catch (_: Exception) {
                pkg to pkg
            }
        }.sortedBy { it.second.lowercase() }

        val labels = items.map { it.second }.toTypedArray()
        val checked = BooleanArray(items.size) { index ->
            selectedTextApps.contains(items[index].first)
        }

        AlertDialog.Builder(this)
            .setTitle("Где читать текст сообщений?")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton("Готово") { _, _ ->
                selectedTextApps.clear()
                items.forEachIndexed { index, pair ->
                    if (checked[index]) selectedTextApps.add(pair.first)
                }
                updateSelectAppsButtonTitle()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }
}
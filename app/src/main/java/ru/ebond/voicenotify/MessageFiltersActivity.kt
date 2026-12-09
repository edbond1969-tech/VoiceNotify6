package ru.ebond.voicenotify

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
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
    private lateinit var rgTextContactsScope: RadioGroup
    private lateinit var btnOpenContactsFromFilters: Button
    private lateinit var rgTextAudioCondition: RadioGroup
    private lateinit var rgMaxBodyLength: RadioGroup
    private lateinit var switchCleanLinksEmoji: MaterialSwitch
    private lateinit var switchMaskDigitCodes: MaterialSwitch
    private lateinit var etStopWords: EditText

    private val selectedTextApps = mutableSetOf<String>()
    private var textAppsCustomized = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_message_filters)

        prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)

        switchSpeakMessageText = findViewById(R.id.switchSpeakMessageText)
        layoutBodyOptions = findViewById(R.id.layoutBodyOptions)
        btnSelectTextApps = findViewById(R.id.btnSelectTextApps)
        rgTextContactsScope = findViewById(R.id.rgTextContactsScope)
        btnOpenContactsFromFilters = findViewById(R.id.btnOpenContactsFromFilters)
        rgTextAudioCondition = findViewById(R.id.rgTextAudioCondition)
        rgMaxBodyLength = findViewById(R.id.rgMaxBodyLength)
        switchCleanLinksEmoji = findViewById(R.id.switchCleanLinksEmoji)
        switchMaskDigitCodes = findViewById(R.id.switchMaskDigitCodes)
        etStopWords = findViewById(R.id.etStopWords)
        val btnSave = findViewById<Button>(R.id.btnSaveMessageFilters)

        val speakTextEnabled = prefs.getBoolean("speak_message_text", false)
        textAppsCustomized = prefs.getBoolean("text_apps_customized", false)
        selectedTextApps.clear()
        selectedTextApps.addAll(prefs.getStringSet("text_enabled_apps", emptySet()) ?: emptySet())

        if (speakTextEnabled && selectedTextApps.isEmpty() && !textAppsCustomized) {
            autoFillDefaultTextApps()
        }

        switchSpeakMessageText.isChecked = speakTextEnabled

        when (prefs.getString("text_contacts_mode", "selected_contacts")) {
            "all_senders" -> rgTextContactsScope.check(R.id.rbTextContactsAll)
            else -> rgTextContactsScope.check(R.id.rbTextContactsSelected)
        }

        when (prefs.getString("text_audio_condition", "both")) {
            "headphones_only" -> rgTextAudioCondition.check(R.id.rbTextAudioHeadphones)
            "speaker_only" -> rgTextAudioCondition.check(R.id.rbTextAudioSpeaker)
            else -> rgTextAudioCondition.check(R.id.rbTextAudioBoth)
        }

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
        updateContactsButtonTitle()

        switchSpeakMessageText.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked && selectedTextApps.isEmpty() && !textAppsCustomized) {
                autoFillDefaultTextApps()
                updateSelectAppsButtonTitle()
            }
            updateBodyOptionsState(isChecked)
        }

        btnSelectTextApps.setOnClickListener {
            showTextAppsPickerDialog()
        }

        btnOpenContactsFromFilters.setOnClickListener {
            startActivity(Intent(this, ContactsActivity::class.java))
        }

        btnSave.setOnClickListener {
            if (switchSpeakMessageText.isChecked && selectedTextApps.isEmpty() && !textAppsCustomized) {
                autoFillDefaultTextApps()
            }

            val contactsMode = if (rgTextContactsScope.checkedRadioButtonId == R.id.rbTextContactsAll) {
                "all_senders"
            } else {
                "selected_contacts"
            }

            val audioCondition = when (rgTextAudioCondition.checkedRadioButtonId) {
                R.id.rbTextAudioHeadphones -> "headphones_only"
                R.id.rbTextAudioSpeaker -> "speaker_only"
                else -> "both"
            }

            val maxLength = when (rgMaxBodyLength.checkedRadioButtonId) {
                R.id.rbLen80 -> 80
                R.id.rbLen200 -> 200
                else -> 120
            }

            prefs.edit()
                .putBoolean("speak_message_text", switchSpeakMessageText.isChecked)
                .putStringSet("text_enabled_apps", selectedTextApps.toSet())
                .putBoolean("text_apps_customized", textAppsCustomized)
                .putString("text_contacts_mode", contactsMode)
                .putString("text_audio_condition", audioCondition)
                .putInt("max_message_length", maxLength)
                .putBoolean("clean_links_emoji", switchCleanLinksEmoji.isChecked)
                .putBoolean("mask_digit_codes", switchMaskDigitCodes.isChecked)
                .putString("stop_words", etStopWords.text.toString().trim())
                .apply()

            Toast.makeText(this, "Фильтры сохранены", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        updateContactsButtonTitle()
    }

    private fun updateContactsButtonTitle() {
        val count = (prefs.getStringSet("enabled_contacts", emptySet()) ?: emptySet()).size
        btnOpenContactsFromFilters.text = "Выбранные контакты: $count (настроить) →"
    }

    private fun autoFillDefaultTextApps() {
        val enabledApps = prefs.getStringSet("enabled_apps", emptySet()) ?: emptySet()
        if (enabledApps.isEmpty()) return

        val nonBankApps = enabledApps.filterNot { isLikelyBankPackage(it) }
        selectedTextApps.clear()
        if (nonBankApps.isNotEmpty()) {
            selectedTextApps.addAll(nonBankApps)
        } else {
            selectedTextApps.addAll(enabledApps)
        }
    }

    private fun isLikelyBankPackage(pkg: String): Boolean {
        val lower = pkg.lowercase()
        val bankTokens = listOf(
            "sberbank", "tinkoff", "alfabank", "vtb", "raiffeisen",
            "gazprombank", "pochtabank", "sovcombank", "rosbank",
            "rshb", "openbank", "uralsib", "qiwi", "yoomoney", "mirpay"
        )
        return bankTokens.any { lower.contains(it) }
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
                textAppsCustomized = true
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
package ru.ebond.voicenotify

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.radiobutton.MaterialRadioButton

class MessageFiltersActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var switchSpeakMessageText: MaterialSwitch
    private lateinit var layoutBodyOptions: LinearLayout
    private lateinit var layoutTextPerAppRules: LinearLayout
    private lateinit var btnOpenContactsFromFilters: Button
    private lateinit var rgTextAudioCondition: RadioGroup
    private lateinit var rgMaxBodyLength: RadioGroup
    private lateinit var switchCleanLinksEmoji: MaterialSwitch
    private lateinit var switchMaskDigitCodes: MaterialSwitch
    private lateinit var etStopWords: EditText

    private val selectedTextApps = mutableSetOf<String>()
    private val allSendersTextApps = mutableSetOf<String>()
    private var textAppsCustomized = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_message_filters)

        prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)

        switchSpeakMessageText = findViewById(R.id.switchSpeakMessageText)
        layoutBodyOptions = findViewById(R.id.layoutBodyOptions)
        layoutTextPerAppRules = findViewById(R.id.layoutTextPerAppRules)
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

        allSendersTextApps.clear()
        if (prefs.contains("text_all_senders_apps")) {
            allSendersTextApps.addAll(
                prefs.getStringSet("text_all_senders_apps", emptySet()) ?: emptySet()
            )
        } else if (prefs.getString("text_contacts_mode", "selected_contacts") == "all_senders") {
            allSendersTextApps.addAll(selectedTextApps)
        }

        switchSpeakMessageText.isChecked = speakTextEnabled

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

        renderPerAppRules()
        updateBodyOptionsState(speakTextEnabled)
        updateContactsButtonTitle()

        switchSpeakMessageText.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked && selectedTextApps.isEmpty() && !textAppsCustomized) {
                autoFillDefaultTextApps()
                renderPerAppRules()
            }
            updateBodyOptionsState(isChecked)
        }

        btnOpenContactsFromFilters.setOnClickListener {
            startActivity(Intent(this, ContactsActivity::class.java))
        }

        btnSave.setOnClickListener {
            if (switchSpeakMessageText.isChecked && selectedTextApps.isEmpty() && !textAppsCustomized) {
                autoFillDefaultTextApps()
            }

            val finalAllSenders = allSendersTextApps.intersect(selectedTextApps)
            val legacyContactsMode = if (
                selectedTextApps.isNotEmpty() && finalAllSenders.containsAll(selectedTextApps)
            ) {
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
                .putStringSet("text_all_senders_apps", finalAllSenders.toSet())
                .putBoolean("text_apps_customized", textAppsCustomized)
                .putString("text_contacts_mode", legacyContactsMode)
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

    private fun renderPerAppRules() {
        layoutTextPerAppRules.removeAllViews()
        val enabledApps = prefs.getStringSet("enabled_apps", emptySet()) ?: emptySet()
        if (enabledApps.isEmpty()) {
            val emptyHint = TextView(this).apply {
                text = "Сначала отметьте нужные программы в разделе «Приложения»."
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@MessageFiltersActivity, R.color.vn_text_secondary))
                setPadding(0, dp(4), 0, dp(4))
            }
            layoutTextPerAppRules.addView(emptyHint)
            return
        }

        val items = enabledApps.map { pkg ->
            val label = try {
                val appInfo = packageManager.getApplicationInfo(pkg, 0)
                packageManager.getApplicationLabel(appInfo).toString()
            } catch (_: Exception) {
                pkg
            }
            pkg to label
        }.sortedBy { it.second.lowercase() }

        for ((pkg, label) in items) {
            val card = MaterialCardView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(8)
                }
                radius = dp(14).toFloat()
                cardElevation = 0f
                strokeWidth = dp(1)
                strokeColor = ContextCompat.getColor(this@MessageFiltersActivity, R.color.vn_border_hairline)
                setCardBackgroundColor(
                    ContextCompat.getColor(this@MessageFiltersActivity, R.color.vn_bg_subtle)
                )
            }

            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(8), dp(12), dp(8))
            }

            val isChecked = selectedTextApps.contains(pkg)
            val isAllSenders = allSendersTextApps.contains(pkg)

            val switchApp = MaterialSwitch(this).apply {
                text = label
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@MessageFiltersActivity, R.color.vn_text_primary))
                this.isChecked = isChecked
            }
            box.addView(switchApp)

            if (isLikelyBankPackage(pkg)) {
                val bankHint = TextView(this).apply {
                    text = "Банк · лучше не включать чтение сумм и кодов"
                    textSize = 11f
                    setTextColor(ContextCompat.getColor(this@MessageFiltersActivity, R.color.vn_warning))
                }
                box.addView(bankHint)
            }

            val scopeGroup = RadioGroup(this).apply {
                orientation = RadioGroup.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(4)
                }
                visibility = if (isChecked) View.VISIBLE else View.GONE
            }

            val rbSelected = MaterialRadioButton(this).apply {
                id = View.generateViewId()
                text = "Только выбранные"
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }

            val rbAll = MaterialRadioButton(this).apply {
                id = View.generateViewId()
                text = "От всех"
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }

            scopeGroup.addView(rbSelected)
            scopeGroup.addView(rbAll)
            scopeGroup.check(if (isAllSenders) rbAll.id else rbSelected.id)

            switchApp.setOnCheckedChangeListener { _, checked ->
                textAppsCustomized = true
                if (checked) {
                    selectedTextApps.add(pkg)
                } else {
                    selectedTextApps.remove(pkg)
                }
                scopeGroup.visibility = if (checked) View.VISIBLE else View.GONE
            }

            scopeGroup.setOnCheckedChangeListener { _, checkedId ->
                if (checkedId == rbAll.id) {
                    allSendersTextApps.add(pkg)
                } else {
                    allSendersTextApps.remove(pkg)
                }
            }

            box.addView(scopeGroup)
            card.addView(box)
            layoutTextPerAppRules.addView(card)
        }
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

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
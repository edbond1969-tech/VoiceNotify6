package ru.ebond.voicenotify

import android.Manifest
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.ContactsContract
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.materialswitch.MaterialSwitch
import java.text.Collator
import java.util.Locale

class ContactsActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var adapter: ContactsAdapter
    private lateinit var etSearch: EditText
    private lateinit var switchSpeak: MaterialSwitch
    private lateinit var tvModeHint: TextView
    private val contactList = mutableListOf<ContactItem>()

    private val requestPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            loadDeviceContacts(includeAddressBook = granted)
            if (!granted) {
                Toast.makeText(
                    this,
                    "Доступ к контактам не выдан — показаны отправители из уведомлений",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_contacts)

        prefs = getSharedPreferences("VoiceNotifyPrefs", Context.MODE_PRIVATE)

        switchSpeak = findViewById(R.id.switchSpeakContacts)
        val rgMode = findViewById<RadioGroup>(R.id.rgContactsMode)
        tvModeHint = findViewById(R.id.tvContactsModeHint)
        etSearch = findViewById(R.id.etSearchContacts)
        val btnAdd = findViewById<Button>(R.id.btnAddContact)
        val recycler = findViewById<RecyclerView>(R.id.recyclerContacts)
        val btnDone = findViewById<Button>(R.id.btnDoneContacts)

        switchSpeak.isChecked = prefs.getBoolean("speak_contacts_enabled", false)
        switchSpeak.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("speak_contacts_enabled", isChecked).apply()
        }

        val initialMode = prefs.getString("contacts_mode", "selected_only") ?: "selected_only"
        if (initialMode == "all") {
            rgMode.check(R.id.rbContactsAll)
        } else {
            rgMode.check(R.id.rbContactsSelected)
        }
        updateModeHint(initialMode)

        rgMode.setOnCheckedChangeListener { _, checkedId ->
            val mode = if (checkedId == R.id.rbContactsAll) "all" else "selected_only"
            prefs.edit().putString("contacts_mode", mode).apply()
            updateModeHint(mode)
        }

        recycler.layoutManager = LinearLayoutManager(this)
        adapter = ContactsAdapter(
            context = this,
            items = contactList,
            onCheckedChange = { item, isChecked ->
                val set = prefs.getStringSet("enabled_contacts", emptySet())?.toMutableSet() ?: mutableSetOf()
                if (isChecked) {
                    set.add(item.key)
                    if (!switchSpeak.isChecked) {
                        switchSpeak.isChecked = true
                    }
                } else {
                    set.remove(item.key)
                }
                prefs.edit().putStringSet("enabled_contacts", set).apply()
            },
            onPlayClick = { _, spokenText ->
                (application as VoiceNotifyApp).speakAppName(spokenText)
            },
            onEditClick = { item -> showEditDialog(item) }
        )
        recycler.adapter = adapter

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterContacts(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        btnAdd.setOnClickListener { showAddContactDialog() }

        btnDone.setOnClickListener {
            val selected = contactList.filter { it.isChecked }.map { it.key }.toSet()
            prefs.edit().putStringSet("enabled_contacts", selected).apply()
            Toast.makeText(this, "Контакты сохранены (${selected.size})", Toast.LENGTH_SHORT).show()
            finish()
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            loadDeviceContacts(includeAddressBook = true)
        } else {
            loadDeviceContacts(includeAddressBook = false)
            requestPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
        }
    }

    private fun updateModeHint(mode: String) {
        tvModeHint.text = if (mode == "all") {
            "Озвучиваются все отправители; карандаш меняет только произносимую фразу"
        } else {
            "Озвучиваются только отмеченные галочкой контакты"
        }
    }

    private fun filterContacts(rawQuery: String) {
        val q = rawQuery.trim()
        val filtered = if (q.isEmpty()) {
            contactList
        } else {
            contactList.filter { item ->
                val custom = prefs.getString("custom_contact_${item.key}", "").orEmpty()
                item.displayName.contains(q, ignoreCase = true) ||
                        custom.contains(q, ignoreCase = true)
            }
        }
        adapter.updateList(filtered)
    }

    private fun loadDeviceContacts(includeAddressBook: Boolean) {
        contactList.clear()
        val saved = prefs.getStringSet("enabled_contacts", emptySet()) ?: emptySet()
        val recentSenders = prefs.getStringSet("recent_senders", emptySet()) ?: emptySet()
        val recentKeys = recentSenders.map { it.trim().lowercase() }.toSet()
        val seenKeys = HashSet<String>()

        for (sender in recentSenders) {
            val clean = sender.trim()
            val key = clean.lowercase()
            if (clean.isNotEmpty() && seenKeys.add(key)) {
                val isChecked = saved.any { it.equals(key, ignoreCase = true) }
                contactList.add(ContactItem(key, clean, isChecked))
            }
        }

        if (includeAddressBook) {
            contentResolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY),
                null,
                null,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY + " ASC"
            )?.use { cursor ->
                val idx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
                while (cursor.moveToNext()) {
                    val name = if (idx >= 0) cursor.getString(idx)?.trim() else null
                    if (!name.isNullOrEmpty() && name.any { it.isLetter() } && !name.contains("@")) {
                        val key = name.lowercase()
                        if (seenKeys.add(key)) {
                            val isChecked = saved.any { it.equals(key, ignoreCase = true) }
                            contactList.add(ContactItem(key, name, isChecked))
                        }
                    }
                }
            }
        }

        val collator = Collator.getInstance(Locale("ru", "RU"))
        contactList.sortWith { a, b ->
            when {
                a.isChecked != b.isChecked -> if (a.isChecked) -1 else 1
                (a.key in recentKeys) != (b.key in recentKeys) -> if (a.key in recentKeys) -1 else 1
                else -> collator.compare(a.displayName, b.displayName)
            }
        }

        filterContacts(etSearch.text?.toString().orEmpty())
    }

    private fun showAddContactDialog() {
        val input = EditText(this)
        input.hint = "Имя как в уведомлении (напр., Жена Теле2)"
        input.inputType = InputType.TYPE_CLASS_TEXT

        val container = FrameLayout(this)
        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        )
        params.leftMargin = 60
        params.rightMargin = 60
        input.layoutParams = params
        container.addView(input)

        AlertDialog.Builder(this)
            .setTitle("Добавить отправителя")
            .setMessage("Введите имя контакта или ник, как он приходит в уведомлении мессенджера.")
            .setView(container)
            .setPositiveButton("Добавить") { _, _ ->
                val clean = input.text.toString().trim()
                if (clean.isEmpty()) return@setPositiveButton
                val key = clean.lowercase()

                val recent = prefs.getStringSet("recent_senders", emptySet())?.toMutableSet() ?: mutableSetOf()
                recent.add(clean)
                val enabled = prefs.getStringSet("enabled_contacts", emptySet())?.toMutableSet() ?: mutableSetOf()
                enabled.add(key)

                prefs.edit()
                    .putStringSet("recent_senders", recent)
                    .putStringSet("enabled_contacts", enabled)
                    .apply()

                if (!switchSpeak.isChecked) switchSpeak.isChecked = true

                val hasAccess = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.READ_CONTACTS
                ) == PackageManager.PERMISSION_GRANTED
                loadDeviceContacts(includeAddressBook = hasAccess)
                Toast.makeText(this, "Добавлено: $clean", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun showEditDialog(item: ContactItem) {
        val current = prefs.getString("custom_contact_${item.key}", "") ?: ""
        val input = EditText(this)
        input.setText(current)
        input.hint = "По умолчанию: ${item.displayName}"
        input.inputType = InputType.TYPE_CLASS_TEXT

        val container = FrameLayout(this)
        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        )
        params.leftMargin = 60
        params.rightMargin = 60
        input.layoutParams = params
        container.addView(input)

        val dialog = AlertDialog.Builder(this)
            .setTitle("Как озвучивать контакт?")
            .setMessage("Контакт: ${item.displayName}\nВведите текст (например, «Жена»). Очистите поле для сброса.")
            .setView(container)
            .setPositiveButton("Сохранить") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isEmpty()) {
                    prefs.edit().remove("custom_contact_${item.key}").apply()
                } else {
                    val set = prefs.getStringSet("enabled_contacts", emptySet())?.toMutableSet() ?: mutableSetOf()
                    set.add(item.key)
                    item.isChecked = true
                    prefs.edit()
                        .putString("custom_contact_${item.key}", text)
                        .putStringSet("enabled_contacts", set)
                        .apply()
                    if (!switchSpeak.isChecked) {
                        switchSpeak.isChecked = true
                    }
                }
                adapter.notifyDataSetChanged()
                Toast.makeText(this, "Сохранено", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Прослушать", null)
            .setNegativeButton("Отмена", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                val preview = input.text.toString().trim().ifEmpty { item.displayName }
                (application as VoiceNotifyApp).speakAppName(preview)
            }
        }
        dialog.show()
    }
}
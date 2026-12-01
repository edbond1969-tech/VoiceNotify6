package ru.ebond.voicenotify

import android.app.AlertDialog
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.materialswitch.MaterialSwitch

class PhoneticDictionaryActivity : AppCompatActivity() {

    private lateinit var adapter: PhoneticRulesAdapter
    private lateinit var etTestPhrase: EditText
    private lateinit var tvPreview: TextView
    private val rules = mutableListOf<PhoneticRule>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_phonetic_dictionary)

        val switchBuiltin = findViewById<MaterialSwitch>(R.id.switchBuiltinPhonetics)
        etTestPhrase = findViewById(R.id.etTestPhoneticPhrase)
        val btnTest = findViewById<Button>(R.id.btnTestPhoneticPhrase)
        tvPreview = findViewById(R.id.tvPhoneticPreview)
        val recycler = findViewById<RecyclerView>(R.id.recyclerPhonetics)
        val btnAdd = findViewById<Button>(R.id.btnAddPhoneticRule)
        val btnDone = findViewById<Button>(R.id.btnDonePhonetics)

        switchBuiltin.isChecked = PhoneticDictionary.isBuiltinEnabled(this)
        switchBuiltin.setOnCheckedChangeListener { _, isChecked ->
            PhoneticDictionary.setBuiltinEnabled(this, isChecked)
            updatePreview()
        }

        recycler.layoutManager = LinearLayoutManager(this)
        adapter = PhoneticRulesAdapter(
            items = rules,
            onPlayClick = { rule ->
                (application as VoiceNotifyApp).speakAppName(rule.spoken)
            },
            onEditClick = { rule ->
                showRuleDialog(rule)
            },
            onDeleteClick = { rule ->
                PhoneticDictionary.removeRule(this, rule.source)
                reloadRules()
                Toast.makeText(this, "Правило удалено", Toast.LENGTH_SHORT).show()
            }
        )
        recycler.adapter = adapter

        etTestPhrase.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updatePreview()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        btnTest.setOnClickListener {
            val phrase = etTestPhrase.text.toString().trim().ifEmpty { "Алена, Теле2" }
            (application as VoiceNotifyApp).speakAppName(phrase)
        }

        btnAdd.setOnClickListener { showRuleDialog(null) }
        btnDone.setOnClickListener { finish() }

        reloadRules()
    }

    private fun reloadRules() {
        rules.clear()
        rules.addAll(PhoneticDictionary.getUserRules(this))
        adapter.notifyDataSetChanged()
        updatePreview()
    }

    private fun updatePreview() {
        val raw = etTestPhrase.text.toString().trim()
        if (raw.isEmpty()) {
            tvPreview.text = "Прозвучит: введите слово для проверки"
        } else {
            val converted = PhoneticDictionary.apply(this, raw)
            tvPreview.text = "Прозвучит: «$converted»"
        }
    }

    private fun showRuleDialog(existing: PhoneticRule?) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padH = (20 * resources.displayMetrics.density).toInt()
            val padV = (8 * resources.displayMetrics.density).toInt()
            setPadding(padH, padV, padH, 0)
        }

        val etSource = EditText(this).apply {
            hint = "Как написано (напр. Алена)"
            inputType = InputType.TYPE_CLASS_TEXT
            setText(existing?.source.orEmpty())
        }

        val etSpoken = EditText(this).apply {
            hint = "Как произносить (напр. Алёна)"
            inputType = InputType.TYPE_CLASS_TEXT
            setText(existing?.spoken.orEmpty())
        }

        val tvHint = TextView(this).apply {
            text = "Пишите так, как слышится (через «ё» или пробел). Не ставьте «+» — Google TTS прочитает «плюс»."
            textSize = 12f
            setPadding(0, (8 * resources.displayMetrics.density).toInt(), 0, 0)
        }

        container.addView(etSource)
        container.addView(etSpoken)
        container.addView(tvHint)

        val dialog = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Новое правило словаря" else "Изменить правило")
            .setView(container)
            .setPositiveButton("Сохранить") { _, _ ->
                val src = etSource.text.toString().trim()
                val spk = etSpoken.text.toString().trim()
                if (src.isEmpty() || spk.isEmpty()) {
                    Toast.makeText(this, "Заполните оба поля", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                PhoneticDictionary.addOrUpdateRule(
                    context = this,
                    source = src,
                    spoken = spk,
                    previousSource = existing?.source
                )
                reloadRules()
                Toast.makeText(this, "Правило сохранено", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Прослушать", null)
            .setNegativeButton("Отмена", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                val preview = etSpoken.text.toString().trim()
                    .ifEmpty { etSource.text.toString().trim() }
                if (preview.isNotEmpty()) {
                    (application as VoiceNotifyApp).speakAppName(preview)
                }
            }
        }
        dialog.show()
    }

    private class PhoneticRulesAdapter(
        private val items: List<PhoneticRule>,
        private val onPlayClick: (PhoneticRule) -> Unit,
        private val onEditClick: (PhoneticRule) -> Unit,
        private val onDeleteClick: (PhoneticRule) -> Unit
    ) : RecyclerView.Adapter<PhoneticRulesAdapter.ViewHolder>() {

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val tvSource: TextView = view.findViewById(R.id.tvRuleSource)
            val tvSpoken: TextView = view.findViewById(R.id.tvRuleSpoken)
            val btnPlay: ImageButton = view.findViewById(R.id.btnPlayRule)
            val btnEdit: ImageButton = view.findViewById(R.id.btnEditRule)
            val btnDelete: ImageButton = view.findViewById(R.id.btnDeleteRule)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_phonetic_rule, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]
            holder.tvSource.text = item.source
            holder.tvSpoken.text = "→ ${item.spoken}"
            holder.btnPlay.setOnClickListener { onPlayClick(item) }
            holder.btnEdit.setOnClickListener { onEditClick(item) }
            holder.btnDelete.setOnClickListener { onDeleteClick(item) }
        }

        override fun getItemCount() = items.size
    }
}
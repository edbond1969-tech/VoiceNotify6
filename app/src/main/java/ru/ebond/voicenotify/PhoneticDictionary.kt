package ru.ebond.voicenotify

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class PhoneticRule(
    val source: String,
    val spoken: String
)

object PhoneticDictionary {

    private const val PREFS_NAME = "VoiceNotifyPrefs"
    private const val KEY_RULES_JSON = "phonetic_rules_json"
    private const val KEY_BUILTIN_ENABLED = "phonetic_builtin_enabled"

    val BUILTIN_RULES: List<PhoneticRule> = listOf(
        PhoneticRule("WhatsApp", "Вотсап"),
        PhoneticRule("Telegram", "Телеграм"),
        PhoneticRule("Viber", "Вайбер"),
        PhoneticRule("YouTube", "Ютуб"),
        PhoneticRule("Gmail", "Джимэйл"),
        PhoneticRule("Wildberries", "Вайлдберриз"),
        PhoneticRule("Ozon", "Азон"),
        PhoneticRule("Озон", "Азон"),
        PhoneticRule("Avito", "Авито"),
        PhoneticRule("TikTok", "ТикТок"),
        PhoneticRule("Instagram", "Инстаграм"),
        PhoneticRule("Sberbank", "Сбербанк"),
        PhoneticRule("Tinkoff", "Тинькофф"),
        PhoneticRule("Yandex", "Яндекс"),
        PhoneticRule("Google", "Гугл"),
        PhoneticRule("Chrome", "Хром"),
        PhoneticRule("Discord", "Дискорд"),
        PhoneticRule("Steam", "Стим"),
        PhoneticRule("Zoom", "Зум"),
        PhoneticRule("Теле2", "Теле два"),
        PhoneticRule("Tele2", "Теле два"),
        PhoneticRule("Т2", "Тэ два"),
        PhoneticRule("МТС", "эм тэ эс"),
        PhoneticRule("Сбер", "Збер"),
        PhoneticRule("VK", "Вэ Ка"),
        PhoneticRule("ВК", "Вэ Ка"),
        PhoneticRule("SMS", "эс эм эс"),
        PhoneticRule("СМС", "эс эм эс"),
        PhoneticRule("Алена", "Алёна"),
        PhoneticRule("Алену", "Алёну"),
        PhoneticRule("Алене", "Алёне"),
        PhoneticRule("Артем", "Артём"),
        PhoneticRule("Артему", "Артёму"),
        PhoneticRule("Семен", "Семён"),
        PhoneticRule("Федор", "Фёдор"),
        PhoneticRule("Петр", "Пётр"),
        PhoneticRule("Теща", "Тёща"),
        PhoneticRule("Свекор", "Свёкор")
    )

    @Volatile
    private var cachedSignature: String? = null

    @Volatile
    private var cachedRegex: Regex? = null

    @Volatile
    private var cachedLookup: Map<String, String> = emptyMap()

    fun isBuiltinEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_BUILTIN_ENABLED, true)
    }

    fun setBuiltinEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_BUILTIN_ENABLED, enabled)
            .apply()
        invalidateCache()
    }

    fun getUserRules(context: Context): List<PhoneticRule> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawJson = prefs.getString(KEY_RULES_JSON, null).orEmpty()
        return parseRulesJson(rawJson)
    }

    fun saveUserRules(context: Context, rules: List<PhoneticRule>) {
        val array = JSONArray()
        val seen = HashSet<String>()
        for (rule in rules) {
            val src = rule.source.trim()
            val spk = rule.spoken.trim()
            if (src.isNotEmpty() && spk.isNotEmpty() && seen.add(src.lowercase())) {
                val obj = JSONObject()
                obj.put("source", src)
                obj.put("spoken", spk)
                array.put(obj)
            }
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RULES_JSON, array.toString())
            .apply()
        invalidateCache()
    }

    fun addOrUpdateRule(
        context: Context,
        source: String,
        spoken: String,
        previousSource: String? = null
    ) {
        val cleanSource = source.trim()
        val cleanSpoken = spoken.trim()
        if (cleanSource.isEmpty() || cleanSpoken.isEmpty()) return

        val list = getUserRules(context).toMutableList()
        if (!previousSource.isNullOrBlank()) {
            list.removeAll { it.source.equals(previousSource.trim(), ignoreCase = true) }
        }
        list.removeAll { it.source.equals(cleanSource, ignoreCase = true) }
        list.add(0, PhoneticRule(cleanSource, cleanSpoken))
        saveUserRules(context, list)
    }

    fun removeRule(context: Context, source: String) {
        val list = getUserRules(context)
            .filterNot { it.source.equals(source.trim(), ignoreCase = true) }
        saveUserRules(context, list)
    }

    fun apply(context: Context, rawText: String): String {
        val cleaned = rawText
            .replace(Regex("[_/]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isEmpty()) return ""

        ensureCompiled(context)
        val regex = cachedRegex
        val lookup = cachedLookup

        var result = if (regex != null && lookup.isNotEmpty()) {
            regex.replace(cleaned) { match ->
                lookup[match.value.lowercase()] ?: match.value
            }
        } else {
            cleaned
        }

        // Разделяем слитные кириллицу и цифры (например, «Макс2» -> «Макс 2»)
        result = Regex("([а-яА-ЯёЁ])(\\d+)")
            .replace(result) { match -> match.groupValues[1] + " " + match.groupValues[2] }
            .replace(Regex("\\s+"), " ")
            .trim()

        if (result.isNotEmpty() && !result.endsWith(".") && !result.endsWith("!") && !result.endsWith("?")) {
            result = "$result."
        }
        return result
    }

    private fun invalidateCache() {
        cachedSignature = null
    }

    private fun parseRulesJson(rawJson: String): List<PhoneticRule> {
        if (rawJson.isBlank()) return emptyList()
        return try {
            val array = JSONArray(rawJson)
            val result = mutableListOf<PhoneticRule>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val src = obj.optString("source", "").trim()
                val spk = obj.optString("spoken", "").trim()
                if (src.isNotEmpty() && spk.isNotEmpty()) {
                    result.add(PhoneticRule(src, spk))
                }
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun ensureCompiled(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val builtinEnabled = prefs.getBoolean(KEY_BUILTIN_ENABLED, true)
        val rawJson = prefs.getString(KEY_RULES_JSON, null).orEmpty()
        val signature = "$builtinEnabled::$rawJson"
        if (cachedSignature == signature) return

        synchronized(this) {
            if (cachedSignature == signature) return

            val merged = LinkedHashMap<String, PhoneticRule>()
            if (builtinEnabled) {
                for (rule in BUILTIN_RULES) {
                    merged[rule.source.lowercase()] = rule
                }
            }
            for (rule in parseRulesJson(rawJson)) {
                merged[rule.source.lowercase()] = rule
            }

            if (merged.isEmpty()) {
                cachedLookup = emptyMap()
                cachedRegex = null
            } else {
                val lookup = HashMap<String, String>(merged.size)
                for ((key, rule) in merged) {
                    lookup[key] = rule.spoken
                }
                val alternation = merged.values
                    .sortedByDescending { it.source.length }
                    .joinToString("|") { Regex.escape(it.source) }

                cachedLookup = lookup
                cachedRegex = Regex(
                    "(?<![\\p{L}\\p{Nd}])(?:$alternation)(?![\\p{L}\\p{Nd}])",
                    RegexOption.IGNORE_CASE
                )
            }
            cachedSignature = signature
        }
    }
}
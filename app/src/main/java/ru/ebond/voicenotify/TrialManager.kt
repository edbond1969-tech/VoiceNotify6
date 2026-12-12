package ru.ebond.voicenotify

import android.content.Context
import java.util.concurrent.TimeUnit

object TrialManager {

    // true — бесплатная тестовая версия для RuStore (триал и оплата отключены).
    // После открытия ИП и настройки товара pro_forever в RuStore переключите на false.
    const val IS_FREE_TEST_MODE = true

    private const val MAIN_PREFS = "VoiceNotifyPrefs"
    private const val LEGACY_PREFS = "TrialPrefs"
    private const val KEY_FIRST_LAUNCH = "first_launch_time"
    private const val KEY_LEGACY_INSTALL = "install_time"
    private const val KEY_IS_PRO = "is_pro"
    private const val TRIAL_DAYS = 7

    fun initTrial(context: Context) {
        if (IS_FREE_TEST_MODE) return

        val main = context.getSharedPreferences(MAIN_PREFS, Context.MODE_PRIVATE)
        val legacy = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)

        val existing = main.getLong(KEY_FIRST_LAUNCH, 0L)
            .takeIf { it > 0L }
            ?: legacy.getLong(KEY_LEGACY_INSTALL, 0L).takeIf { it > 0L }
            ?: System.currentTimeMillis()

        if (main.getLong(KEY_FIRST_LAUNCH, 0L) == 0L) {
            main.edit().putLong(KEY_FIRST_LAUNCH, existing).apply()
        }
        if (legacy.getLong(KEY_LEGACY_INSTALL, 0L) == 0L) {
            legacy.edit().putLong(KEY_LEGACY_INSTALL, existing).apply()
        }

        if (legacy.getBoolean(KEY_IS_PRO, false) && !main.getBoolean(KEY_IS_PRO, false)) {
            main.edit().putBoolean(KEY_IS_PRO, true).apply()
        }
    }

    fun isPro(context: Context): Boolean {
        val main = context.getSharedPreferences(MAIN_PREFS, Context.MODE_PRIVATE)
        val legacy = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        return main.getBoolean(KEY_IS_PRO, false) || legacy.getBoolean(KEY_IS_PRO, false)
    }

    fun setPro(context: Context, isPro: Boolean) {
        context.getSharedPreferences(MAIN_PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_IS_PRO, isPro).apply()
        context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_IS_PRO, isPro).apply()
    }

    fun isAccessAllowed(context: Context): Boolean {
        if (IS_FREE_TEST_MODE) return true
        if (isPro(context)) return true
        return getDaysLeft(context) > 0
    }

    fun getDaysLeft(context: Context): Int {
        if (IS_FREE_TEST_MODE || isPro(context)) return 999
        initTrial(context)
        val main = context.getSharedPreferences(MAIN_PREFS, Context.MODE_PRIVATE)
        val installTime = main.getLong(KEY_FIRST_LAUNCH, System.currentTimeMillis())
        val diffInDays = TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - installTime).toInt()
        return (TRIAL_DAYS - diffInDays).coerceAtLeast(0)
    }
}
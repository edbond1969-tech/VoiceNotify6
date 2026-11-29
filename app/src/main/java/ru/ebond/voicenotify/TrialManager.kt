package ru.ebond.voicenotify

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.TimeUnit

object TrialManager {
    private const val PREFS_NAME = "TrialPrefs"
    private const val KEY_INSTALL_TIME = "install_time"
    private const val KEY_IS_PRO = "is_pro"
    private const val TRIAL_DAYS = 3

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    // Вызывать при старте приложения (в MainActivity)
    fun initTrial(context: Context) {
        val prefs = getPrefs(context)
        // Если время установки еще не сохранено, сохраняем текущее
        if (prefs.getLong(KEY_INSTALL_TIME, 0L) == 0L) {
            prefs.edit().putLong(KEY_INSTALL_TIME, System.currentTimeMillis()).apply()
        }
    }

    // Проверяет, можно ли пользоваться приложением (триал активен или куплено)
    fun isAccessAllowed(context: Context): Boolean {
        // Если куплено — всегда разрешаем
        if (isPro(context)) return true

        val installTime = getPrefs(context).getLong(KEY_INSTALL_TIME, System.currentTimeMillis())
        val currentTime = System.currentTimeMillis()
        val diffInMillis = currentTime - installTime
        val diffInDays = TimeUnit.MILLISECONDS.toDays(diffInMillis)

        return diffInDays < TRIAL_DAYS
    }

    // Сколько дней осталось
    fun getDaysLeft(context: Context): Int {
        if (isPro(context)) return 999 // Бесконечно
        val installTime = getPrefs(context).getLong(KEY_INSTALL_TIME, System.currentTimeMillis())
        val diffInMillis = System.currentTimeMillis() - installTime
        val diffInDays = TimeUnit.MILLISECONDS.toDays(diffInMillis).toInt()
        return (TRIAL_DAYS - diffInDays).coerceAtLeast(0)
    }

    // Проверка, куплено ли приложение
    fun isPro(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_IS_PRO, false)
    }

    // Сохранить статус покупки (вызывается после успешной оплаты)
    fun setPro(context: Context, isPro: Boolean) {
        getPrefs(context).edit().putBoolean(KEY_IS_PRO, isPro).apply()
    }
}
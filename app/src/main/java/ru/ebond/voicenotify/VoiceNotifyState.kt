package ru.ebond.voicenotify

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat

object VoiceNotifyState {

    private const val PREFS_NAME = "VoiceNotifyPrefs"
    const val KEY_MASTER_VOICE = "master_voice_enabled"

    fun isMasterEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_MASTER_VOICE, true)
    }

    fun isNotificationAccessGranted(context: Context): Boolean {
        val flat = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        )
        return !flat.isNullOrEmpty() && flat.contains(context.packageName)
    }

    fun setMasterEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MASTER_VOICE, enabled)
            .apply()

        if (enabled) {
            if (isNotificationAccessGranted(context)) {
                startKeepAliveSafe(context)
            }
        } else {
            runCatching { context.stopService(Intent(context, KeepAliveService::class.java)) }
            (context.applicationContext as? VoiceNotifyApp)?.stopSpeaking()
        }

        syncTileAndWidget(context)
    }

    fun toggleMasterEnabled(context: Context): Boolean {
        val next = !isMasterEnabled(context)
        setMasterEnabled(context, next)
        return next
    }

    fun startKeepAliveSafe(context: Context) {
        try {
            val intent = Intent(context, KeepAliveService::class.java)
            ContextCompat.startForegroundService(context, intent)
        } catch (_: Exception) {
            // Игнорируем ограничения фонового запуска на некоторых прошивках Android 14–16
        }
    }

    fun syncTileAndWidget(context: Context) {
        runCatching {
            TileService.requestListeningState(
                context,
                ComponentName(context, VoiceNotifyTileService::class.java)
            )
        }
        VoiceNotifyWidgetProvider.updateAllWidgets(context)
    }
}
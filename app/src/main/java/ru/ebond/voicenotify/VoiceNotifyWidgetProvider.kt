package ru.ebond.voicenotify

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.core.content.ContextCompat

class VoiceNotifyWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, id)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE_WIDGET) {
            VoiceNotifyState.toggleMasterEnabled(context)
        }
    }

    companion object {
        const val ACTION_TOGGLE_WIDGET = "ru.ebond.voicenotify.ACTION_TOGGLE_WIDGET"

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, VoiceNotifyWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isNotEmpty()) {
                for (id in ids) {
                    updateSingleWidget(context, manager, id)
                }
            }
        }

        private fun updateSingleWidget(
            context: Context,
            manager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_voice_notify)
            val hasAccess = VoiceNotifyState.isNotificationAccessGranted(context)
            val enabled = VoiceNotifyState.isMasterEnabled(context)

            val (statusText, colorRes) = when {
                !hasAccess -> "Нет доступа" to R.color.vn_warning
                enabled -> "Озвучка активна" to R.color.vn_success
                else -> "Озвучка на паузе" to R.color.vn_warning
            }

            views.setTextViewText(R.id.tvWidgetStatus, statusText)
            views.setTextColor(R.id.tvWidgetStatus, ContextCompat.getColor(context, colorRes))
            views.setTextViewText(
                R.id.tvWidgetAction,
                if (enabled) "Пауза" else "Включить"
            )

            // Тап по кнопке статуса — переключение паузы/включения
            val toggleIntent = Intent(context, VoiceNotifyWidgetProvider::class.java).apply {
                action = ACTION_TOGGLE_WIDGET
            }
            val togglePending = PendingIntent.getBroadcast(
                context,
                101,
                toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.tvWidgetAction, togglePending)

            // Тап по левой части — открыть приложение
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                context,
                102,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widgetInfoArea, openPending)

            manager.updateAppWidget(appWidgetId, views)
        }
    }
}
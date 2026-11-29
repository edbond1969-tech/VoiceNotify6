package ru.ebond
    .voicenotify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

class KeepAliveService : Service() {

    private val CHANNEL_ID = "keep_alive_channel"
    private val NOTIFICATION_ID = 1001

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        // Запускаем сервис как foreground с типом specialUse
        val notification = buildNotification()
        startForeground(NOTIFICATION_ID, notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY // Если система убьет сервис, он попробует перезапуститься
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Служба озвучки",
                NotificationManager.IMPORTANCE_LOW // Низкий приоритет, чтобы не мешать
            ).apply {
                description = "Поддерживает работу озвучки уведомлений"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Озвучка уведомлений активна")
            .setContentText("Приложение слушает уведомления и озвучивает их источник")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now) // Замените на свою иконку позже
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
}
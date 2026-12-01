package com.reverfyx.wave

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

class DownloadService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel(this)
        startForeground(NOTIFICATION_ID, build(this, "Подготовка", "Подготовка к загрузке", -1f))
        return START_STICKY
    }

    companion object {
        private const val CHANNEL = "wave_downloads"
        private const val NOTIFICATION_ID = 4210

        fun start(context: Context) {
            val intent = Intent(context, DownloadService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun update(context: Context, title: String, text: String, fraction: Float) {
            ensureChannel(context)
            runCatching {
                NotificationManagerCompat.from(context)
                    .notify(NOTIFICATION_ID, build(context, title, text, fraction))
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, DownloadService::class.java))
            runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
        }

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL) != null) return
            val channel = NotificationChannel(CHANNEL, "Загрузки", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Скачивание версий, библиотек и компонентов"
            manager.createNotificationChannel(channel)
        }

        private fun build(context: Context, title: String, text: String, fraction: Float): Notification {
            val builder = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(text)
                .setOnlyAlertOnce(true)
                .setOngoing(fraction in 0f..1f)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            if (fraction >= 0f) {
                val pct = (fraction.coerceIn(0f, 1f) * 100).toInt()
                builder.setProgress(100, pct, fraction == 0f)
            } else {
                builder.setProgress(0, 0, true)
            }
            return builder.build()
        }
    }
}

package ua.zt.svitlo.background

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ua.zt.svitlo.MainActivity
import ua.zt.svitlo.R

/**
 * Керування каналами та показом локальних сповіщень.
 */
object NotificationHelper {
    const val CHANNEL_UPDATES = "schedule_updates"
    const val CHANNEL_REMINDERS = "power_reminders"
    const val CHANNEL_OUTAGES = "street_outages"

    fun createChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val updatesChannel = NotificationChannel(
            CHANNEL_UPDATES,
            "Зміни графіків",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Повідомлення про зміни у графіку та появу графіка на завтра"
        }

        val remindersChannel = NotificationChannel(
            CHANNEL_REMINDERS,
            "Нагадування про світло",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Попередження перед вимкненням та сповіщення про повернення світла"
        }

        val outagesChannel = NotificationChannel(
            CHANNEL_OUTAGES,
            "Аварії на вулиці",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Сповіщення про аварійні та планові роботи на вказаній вулиці"
        }

        manager.createNotificationChannel(updatesChannel)
        manager.createNotificationChannel(remindersChannel)
        manager.createNotificationChannel(outagesChannel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun showNotification(
        context: Context,
        channelId: String,
        notificationId: Int,
        title: String,
        body: String
    ) {
        if (!hasNotificationPermission(context)) return

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val priority = if (channelId == CHANNEL_REMINDERS || channelId == CHANNEL_OUTAGES) {
            NotificationCompat.PRIORITY_HIGH
        } else {
            NotificationCompat.PRIORITY_DEFAULT
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_bolt)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(priority)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        }
    }
}

package ua.zt.svitlo.background

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import ua.zt.svitlo.SvitloApp
import ua.zt.svitlo.domain.ScheduleCalculator
import ua.zt.svitlo.util.SecuritySanitizer
import ua.zt.svitlo.widget.SvitloWidgetProvider
import java.util.concurrent.atomic.AtomicLong

/**
 * Неекспортований (exported="false") внутрішній приймач:
 * - локальних будильників перед вимкненням/поверненням світла;
 * - кнопки ручного оновлення на віджеті (із захистом від спаму — cooldown 15 с);
 * - перепланування після перезавантаження, оновлення APK або зміни часу/дозволів.
 */
class PowerAlertReceiver : BroadcastReceiver() {

    companion object {
        private val lastWidgetRefreshMillis = AtomicLong(0L)
        private const val WIDGET_REFRESH_COOLDOWN_MS = 15_000L
    }

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? SvitloApp ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Захист від ANR: BroadcastReceiver має завершити роботу швидше ніж за 10 секунд
                withTimeoutOrNull(8_000L) {
                    when (intent.action) {
                        AlarmScheduler.ACTION_POWER_ALERT -> {
                            val settings = app.repository.settings.getSettings()
                            if (ScheduleCalculator.isInQuietHours(settings)) return@withTimeoutOrNull

                            val locationName = SecuritySanitizer.cleanText(
                                intent.getStringExtra(AlarmScheduler.EXTRA_LOCATION_NAME), 60
                            ).ifEmpty { "Локація" }
                            val subqueue = SecuritySanitizer.cleanText(
                                intent.getStringExtra(AlarmScheduler.EXTRA_SUBQUEUE), 10
                            )
                            val eventTime = SecuritySanitizer.cleanText(
                                intent.getStringExtra(AlarmScheduler.EXTRA_EVENT_TIME), 16
                            )
                            val isReturn = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_RETURN, false)
                            val minutesBefore = intent.getIntExtra(AlarmScheduler.EXTRA_MINUTES_BEFORE, 0)
                            val notifId = intent.getIntExtra(AlarmScheduler.EXTRA_NOTIFICATION_ID, 20_000)

                            val (title, body) = if (isReturn) {
                                "Світло має повернутися · $locationName" to
                                    "Підчерга $subqueue: за графіком увімкнення о $eventTime."
                            } else {
                                "Скоро відключення · $locationName" to
                                    "Підчерга $subqueue: вимкнення через $minutesBefore хв (о $eventTime)."
                            }

                            NotificationHelper.showNotification(
                                context = context,
                                channelId = NotificationHelper.CHANNEL_REMINDERS,
                                notificationId = notifId,
                                title = title,
                                body = body
                            )
                            SvitloWidgetProvider.updateAllWidgets(context)
                        }

                        SvitloWidgetProvider.ACTION_WIDGET_REFRESH -> {
                            val nowMs = System.currentTimeMillis()
                            val prevMs = lastWidgetRefreshMillis.get()
                            if (nowMs - prevMs >= WIDGET_REFRESH_COOLDOWN_MS &&
                                lastWidgetRefreshMillis.compareAndSet(prevMs, nowMs)
                            ) {
                                val refresh = app.repository.refreshSchedule().getOrNull()
                                if (refresh != null) {
                                    val locs = app.repository.getLocations()
                                    AlarmScheduler.rescheduleAll(app, refresh.current, locs)
                                }
                            }
                            val manager = AppWidgetManager.getInstance(app)
                            val ids = manager.getAppWidgetIds(
                                ComponentName(app, SvitloWidgetProvider::class.java)
                            )
                            if (ids.isNotEmpty()) {
                                SvitloWidgetProvider.renderWidgets(app, manager, ids)
                            }
                        }

                        Intent.ACTION_BOOT_COMPLETED,
                        "android.intent.action.QUICKBOOT_POWERON",
                        "com.htc.intent.action.QUICKBOOT_POWERON",
                        Intent.ACTION_MY_PACKAGE_REPLACED,
                        Intent.ACTION_TIME_CHANGED,
                        Intent.ACTION_TIMEZONE_CHANGED,
                        AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                            val snapshot = app.repository.getCachedSchedule()
                            val locations = app.repository.getLocations()
                            val settings = app.repository.settings.getSettings()
                            AlarmScheduler.rescheduleAll(context, snapshot, locations)
                            ScheduleCheckWorker.ensureScheduled(context, settings.checkIntervalMinutes)
                            SvitloWidgetProvider.updateAllWidgets(context)
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

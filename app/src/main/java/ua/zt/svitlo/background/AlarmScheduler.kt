package ua.zt.svitlo.background

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import ua.zt.svitlo.data.local.LocationEntity
import ua.zt.svitlo.data.model.ScheduleSnapshot
import ua.zt.svitlo.domain.ScheduleCalculator
import ua.zt.svitlo.domain.ScheduledPowerEvent

/**
 * Локальне планування точних нагадувань перед вимкненням та при поверненні світла
 * за допомогою AlarmManager (працює повністю офлайн без витрат мережі).
 * Враховує системні та OEM-ліміти (HyperOS / MIUI / ColorOS) на кількість активних будильників.
 */
object AlarmScheduler {
    private const val PREFS_NAME = "svitlo_alarms"
    private const val KEY_ACTIVE_IDS = "active_request_codes"
    private const val MAX_CONCURRENT_ALARMS = 50 // Безпечний ліміт для всіх OEM-оболонок

    const val ACTION_POWER_ALERT = "ua.zt.svitlo.ACTION_POWER_ALERT"
    const val EXTRA_LOCATION_NAME = "extra_location_name"
    const val EXTRA_SUBQUEUE = "extra_subqueue"
    const val EXTRA_EVENT_TIME = "extra_event_time"
    const val EXTRA_IS_RETURN = "extra_is_return"
    const val EXTRA_MINUTES_BEFORE = "extra_minutes_before"
    const val EXTRA_NOTIFICATION_ID = "extra_notification_id"

    private data class LocationEvent(
        val location: LocationEntity,
        val event: ScheduledPowerEvent
    )

    fun canScheduleExact(context: Context): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    /**
     * Повністю переплановує локальні нагадування для всіх локацій на основі останнього графіка.
     */
    fun rescheduleAll(
        context: Context,
        snapshot: ScheduleSnapshot?,
        locations: List<LocationEntity>
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        cancelAllScheduled(context, alarmManager)

        if (snapshot == null || locations.isEmpty()) return

        val canExact = canScheduleExact(context)

        // Збираємо всі майбутні події, сортуємо за часом і обмежуємо безпечним лімітом OEM
        val upcoming = buildList {
            for (location in locations) {
                if (!location.notificationsEnabled) continue
                if (location.remindBeforeOffMinutes <= 0 && !location.notifyOnPowerReturn) continue

                val events = ScheduleCalculator.collectUpcomingEvents(
                    snapshot = snapshot,
                    subqueue = location.subqueue,
                    remindBeforeOffMinutes = location.remindBeforeOffMinutes,
                    notifyOnPowerReturn = location.notifyOnPowerReturn
                )
                events.forEach { add(LocationEvent(location, it)) }
            }
        }
            .sortedBy { it.event.triggerAtMillis }
            .take(MAX_CONCURRENT_ALARMS)

        val scheduledCodes = mutableSetOf<String>()
        var requestCodeCounter = 10_000

        for ((location, event) in upcoming) {
            val reqCode = requestCodeCounter++
            val intent = Intent(context, PowerAlertReceiver::class.java).apply {
                action = ACTION_POWER_ALERT
                putExtra(EXTRA_LOCATION_NAME, location.name)
                putExtra(EXTRA_SUBQUEUE, location.subqueue)
                putExtra(EXTRA_EVENT_TIME, event.eventTimeFormatted)
                putExtra(EXTRA_IS_RETURN, event.isPowerReturn)
                putExtra(EXTRA_MINUTES_BEFORE, event.minutesBefore)
                putExtra(EXTRA_NOTIFICATION_ID, reqCode)
            }

            val pi = PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val scheduled = runCatching {
                if (canExact) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        event.triggerAtMillis,
                        pi
                    )
                } else {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        event.triggerAtMillis,
                        pi
                    )
                }
            }.recoverCatching {
                // Якщо дозвіл на точні будильники відкликано системою — ставимо неточний
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    event.triggerAtMillis,
                    pi
                )
            }.isSuccess

            if (scheduled) {
                scheduledCodes.add(reqCode.toString())
            }
        }

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_ACTIVE_IDS, scheduledCodes)
            .apply()
    }

    private fun cancelAllScheduled(context: Context, alarmManager: AlarmManager) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prevCodes = prefs.getStringSet(KEY_ACTIVE_IDS, emptySet()).orEmpty()
        for (codeStr in prevCodes) {
            val code = codeStr.toIntOrNull() ?: continue
            val intent = Intent(context, PowerAlertReceiver::class.java).apply {
                action = ACTION_POWER_ALERT
            }
            val pi = PendingIntent.getBroadcast(
                context,
                code,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                runCatching { alarmManager.cancel(pi) }
                pi.cancel()
            }
        }
        prefs.edit().remove(KEY_ACTIVE_IDS).apply()
    }
}

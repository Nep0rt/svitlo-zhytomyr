package ua.zt.svitlo.background

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ua.zt.svitlo.SvitloApp
import ua.zt.svitlo.data.local.LocationEntity
import ua.zt.svitlo.data.model.OutageItem
import ua.zt.svitlo.data.model.OutageKind
import ua.zt.svitlo.domain.ScheduleCalculator
import ua.zt.svitlo.domain.ScheduleDiffEngine
import ua.zt.svitlo.widget.SvitloWidgetProvider
import java.util.concurrent.TimeUnit

/**
 * Економний фоновий воркер (WorkManager):
 * - Запускається лише коли є інтернет (NetworkType.CONNECTED).
 * - Оновлює кеш усіх 12 підчерг (для офлайн-доступу) та віджет на робочому столі.
 * - Надсилає сповіщення ТІЛЬКИ для обраних локацій із увімкненими сповіщеннями.
 * - Ігнорує просте зникнення вчорашньої дати після 00:00.
 * - Опціонально перевіряє нові аварійні/планові роботи саме по вулиці користувача.
 */
class ScheduleCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        private const val WORK_NAME = "svitlo_periodic_schedule_check"

        fun ensureScheduled(context: Context, intervalMinutes: Int) {
            enqueue(context, intervalMinutes, ExistingPeriodicWorkPolicy.KEEP)
        }

        fun schedulePeriodic(context: Context, intervalMinutes: Int) {
            enqueue(context, intervalMinutes, ExistingPeriodicWorkPolicy.UPDATE)
        }

        private fun enqueue(
            context: Context,
            intervalMinutes: Int,
            policy: ExistingPeriodicWorkPolicy
        ) {
            val safeInterval = intervalMinutes.coerceAtLeast(15).toLong()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<ScheduleCheckWorker>(
                safeInterval,
                TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                policy,
                request
            )
        }

        internal fun buildOutageKey(locationId: Long, item: OutageItem): String {
            return "$locationId|${item.kind.name}|${item.street.lowercase()}|${item.buildings}|${item.start}|${item.end}"
        }
    }

    override suspend fun doWork(): Result {
        val app = applicationContext as? SvitloApp ?: return Result.failure()
        val repo = app.repository

        val locations = repo.getLocations()
        val hasWidgets = SvitloWidgetProvider.hasActiveWidgets(applicationContext)
        // Не витрачаємо батарею й трафік, якщо користувач ще не додав жодної локації чи віджета
        if (locations.isEmpty() && !hasWidgets) return Result.success()

        val refresh = repo.refreshSchedule().getOrElse {
            return Result.retry()
        }

        // Переплановуємо локальні будильники та оновлюємо віджети на робочому столі
        AlarmScheduler.rescheduleAll(applicationContext, refresh.current, locations)
        SvitloWidgetProvider.updateAllWidgets(applicationContext)

        if (locations.isEmpty()) return Result.success()

        val settings = repo.settings.getSettings()
        val inQuietHours = ScheduleCalculator.isInQuietHours(settings)

        // 1. Сповіщення про зміну ГПВ та появу графіка на завтра (лише по локаціях користувача)
        if (!inQuietHours) {
            for (location in locations) {
                if (!location.notificationsEnabled) continue

                val diff = ScheduleDiffEngine.computeDiff(
                    previous = refresh.previous,
                    current = refresh.current,
                    subqueue = location.subqueue
                )

                if (diff.hasChanges && location.notifyOnScheduleChange) {
                    val datesList = diff.changedDates.joinToString(", ")
                    val firstDate = diff.changedDates.first()
                    val slots = refresh.current.days[firstDate]?.get(location.subqueue).orEmpty()
                    val intervals = ScheduleCalculator.slotsToIntervals(slots)
                    val summary = if (intervals.isEmpty()) {
                        "Відключень не заплановано"
                    } else {
                        intervals.joinToString(", ") { "${it.start}–${it.end}" }
                    }

                    NotificationHelper.showNotification(
                        context = applicationContext,
                        channelId = NotificationHelper.CHANNEL_UPDATES,
                        notificationId = (30_000 + location.id * 2).toInt(),
                        title = "Змінився графік · ${location.name} (${location.subqueue})",
                        body = "Оновлено на $datesList: $summary"
                    )
                }

                if (diff.hasNewTomorrow && location.notifyOnTomorrowAvailable) {
                    val tomorrowDate = diff.newlyAddedFutureDates.first()
                    val slots = refresh.current.days[tomorrowDate]?.get(location.subqueue).orEmpty()
                    val intervals = ScheduleCalculator.slotsToIntervals(slots)
                    val summary = if (intervals.isEmpty()) {
                        "відключень не заплановано"
                    } else {
                        intervals.joinToString(", ") { "${it.start}–${it.end}" }
                    }

                    NotificationHelper.showNotification(
                        context = applicationContext,
                        channelId = NotificationHelper.CHANNEL_UPDATES,
                        notificationId = (30_000 + location.id * 2 + 1).toInt(),
                        title = "Графік на $tomorrowDate · ${location.name} (${location.subqueue})",
                        body = "Відключення: $summary"
                    )
                }
            }
        }

        // 2. Опціональна фонова перевірка аварійних/планових робіт на вулицях користувача
        checkStreetOutages(app, locations, inQuietHours)

        return Result.success()
    }

    private suspend fun checkStreetOutages(
        app: SvitloApp,
        locations: List<LocationEntity>,
        inQuietHours: Boolean
    ) {
        val watched = locations.filter {
            it.notificationsEnabled &&
                it.notifyOnStreetOutages &&
                it.cityName.isNotBlank() &&
                it.streetFilter.isNotBlank()
        }
        if (watched.isEmpty()) return

        val repo = app.repository
        val seenKeys = repo.getSeenOutageKeys()
        val newlySeen = mutableListOf<String>()

        // Групуємо по місту, щоб не робити дубльовані запити до Poweron API
        val byCity = watched.groupBy { it.cityName.trim().lowercase() }

        for ((_, cityLocations) in byCity) {
            val cityName = cityLocations.first().cityName.trim()
            val outages = repo.fetchOutages(cityName, "").getOrNull() ?: continue
            val allItems = outages.accidents + outages.planned

            for (loc in cityLocations) {
                val sf = loc.streetFilter.trim().lowercase()
                val matches = allItems.filter { it.street.lowercase().contains(sf) }

                for (item in matches) {
                    val key = buildOutageKey(loc.id, item)
                    if (key in seenKeys) continue
                    newlySeen.add(key)

                    if (!inQuietHours) {
                        val kindTitle = if (item.kind == OutageKind.ACCIDENT) {
                            "Аварійне відключення · ${loc.name}"
                        } else {
                            "Планові роботи · ${loc.name}"
                        }
                        val bld = if (item.buildings.isNotBlank()) ", буд. ${item.buildings}" else ""
                        val comment = if (item.comment.isNotBlank()) " · ${item.comment}" else ""
                        val body = "${item.street}$bld (${item.start} – ${item.end})$comment"

                        NotificationHelper.showNotification(
                            context = applicationContext,
                            channelId = NotificationHelper.CHANNEL_OUTAGES,
                            notificationId = (40_000 + key.hashCode().and(0x3FFF)),
                            title = kindTitle,
                            body = body
                        )
                    }
                }
            }
        }

        if (newlySeen.isNotEmpty()) {
            repo.markOutagesSeen(newlySeen)
        }
    }
}

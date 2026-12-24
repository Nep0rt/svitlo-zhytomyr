package ua.zt.svitlo.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import ua.zt.svitlo.MainActivity
import ua.zt.svitlo.R
import ua.zt.svitlo.SvitloApp
import ua.zt.svitlo.background.PowerAlertReceiver
import ua.zt.svitlo.data.model.SlotState
import ua.zt.svitlo.domain.ScheduleCalculator
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Нативний віджет на робочий стіл (RemoteViews — стабільно працює на всіх оболонках Android 8–16:
 * HyperOS, Pixel Launcher, Samsung One UI, ColorOS, OxygenOS, Nova тощо).
 * Підтримує вибір локації, світлу/темну/системну тему, прозорість 0–100% та адаптацію розміру.
 */
class SvitloWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_WIDGET_REFRESH = "ua.zt.svitlo.ACTION_WIDGET_REFRESH"
        private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm")

        fun hasActiveWidgets(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            return manager.getAppWidgetIds(
                ComponentName(context, SvitloWidgetProvider::class.java)
            ).isNotEmpty()
        }

        /**
         * Оновлює всі активні екземпляри віджета на робочому столі.
         */
        fun updateAllWidgets(context: Context) {
            val app = context.applicationContext as? SvitloApp ?: return
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, SvitloWidgetProvider::class.java))
            if (ids.isEmpty()) return

            CoroutineScope(Dispatchers.IO).launch {
                withTimeoutOrNull(6_000L) {
                    renderWidgets(app, manager, ids)
                }
            }
        }

        internal suspend fun renderWidgets(
            app: SvitloApp,
            manager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            val locations = app.repository.getLocations()
            val snapshot = app.repository.getCachedSchedule()
            val settings = app.repository.settings.getSettings()
            val now = ZonedDateTime.now(ScheduleCalculator.KYIV_ZONE)
            val todayStr = ScheduleCalculator.todayDateStr(now)

            val systemDark = (app.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES

            for (widgetId in appWidgetIds) {
                val cfg = WidgetPrefs.load(app, widgetId)
                val options = manager.getAppWidgetOptions(widgetId)
                val minHeightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110)
                val isCompact = minHeightDp < 95

                val isDark = when (cfg.theme) {
                    WidgetTheme.SYSTEM -> systemDark
                    WidgetTheme.LIGHT -> false
                    WidgetTheme.DARK -> true
                }

                val location = if (cfg.locationId > 0L) {
                    locations.firstOrNull { it.id == cfg.locationId }
                } else {
                    locations.firstOrNull { it.id == settings.selectedLocationId }
                } ?: locations.firstOrNull()

                val views = RemoteViews(app.packageName, R.layout.widget_svitlo)

                // 1. Фон і прозорість (впливає ТІЛЬКИ на фоновий ImageView, текст лишається чітким)
                val bgColor = if (isDark) Color.parseColor("#16181D") else Color.parseColor("#FFFFFF")
                val alphaByte = ((100 - cfg.transparencyPercent.coerceIn(0, 100)) * 255 / 100)
                views.setInt(R.id.widget_bg, "setColorFilter", bgColor)
                views.setInt(R.id.widget_bg, "setImageAlpha", alphaByte)

                // 2. Кольори тексту та іконок
                val textPrimary = if (isDark) Color.parseColor("#F2F4F7") else Color.parseColor("#141518")
                val textSecondary = if (isDark) Color.parseColor("#B6BCC8") else Color.parseColor("#4B505A")
                val textMuted = if (isDark) Color.parseColor("#8D94A3") else Color.parseColor("#6E7480")

                val powerOnColor = if (isDark) Color.parseColor("#4CC38A") else Color.parseColor("#168A5B")
                val powerOffColor = if (isDark) Color.parseColor("#E55358") else Color.parseColor("#D6383E")
                val powerMaybeColor = if (isDark) Color.parseColor("#F0B44A") else Color.parseColor("#C47A12")

                views.setTextColor(R.id.widget_title, textPrimary)
                views.setTextColor(R.id.widget_countdown, textPrimary)
                views.setTextColor(R.id.widget_next_caption, textSecondary)
                views.setTextColor(R.id.widget_intervals, textSecondary)
                views.setTextColor(R.id.widget_updated, textMuted)
                views.setInt(R.id.widget_refresh_btn, "setColorFilter", textMuted)

                // 3. Дані графіка для обраної локації
                if (location == null) {
                    views.setTextViewText(R.id.widget_title, "Світло Житомир")
                    views.setInt(R.id.widget_status_dot, "setColorFilter", textMuted)
                    views.setTextViewText(R.id.widget_state_label, "Немає локацій")
                    views.setTextColor(R.id.widget_state_label, textMuted)
                    views.setTextViewText(R.id.widget_countdown, "Налаштуйте")
                    views.setTextViewText(R.id.widget_next_caption, "Натисніть, щоб додати адресу")
                    views.setViewVisibility(R.id.widget_intervals, View.GONE)
                    views.setViewVisibility(R.id.widget_updated, View.GONE)
                } else {
                    views.setTextViewText(R.id.widget_title, "${location.name} · ${location.subqueue}")

                    val status = snapshot?.let {
                        ScheduleCalculator.calculateCurrentStatus(it, location.subqueue, now)
                    }

                    val (dotColor, stateLabel) = when (status?.state) {
                        SlotState.ON -> powerOnColor to "Світло є"
                        SlotState.OFF -> powerOffColor to "Відключення"
                        SlotState.MAYBE -> powerMaybeColor to "Можливе відключення"
                        null -> textMuted to "Очікування даних"
                    }
                    views.setInt(R.id.widget_status_dot, "setColorFilter", dotColor)
                    views.setTextViewText(R.id.widget_state_label, stateLabel)
                    views.setTextColor(R.id.widget_state_label, dotColor)

                    if (status != null && status.nextChangeTime != null && status.minutesUntilChange != null) {
                        val timeStr = status.nextChangeTime.format(TIME_FMT)
                        views.setTextViewText(
                            R.id.widget_countdown,
                            ScheduleCalculator.formatDuration(status.minutesUntilChange)
                        )
                        val caption = if (status.nextState == SlotState.ON) {
                            "до увімкнення о $timeStr"
                        } else {
                            "до вимкнення о $timeStr"
                        }
                        views.setTextViewText(R.id.widget_next_caption, caption)
                    } else if (status != null) {
                        views.setTextViewText(
                            R.id.widget_countdown,
                            if (status.state == SlotState.ON) "Без вимкнень" else "Уточнюється"
                        )
                        views.setTextViewText(
                            R.id.widget_next_caption,
                            if (status.state == SlotState.ON) "найближчим часом без змін" else "час повернення уточнюється"
                        )
                    } else {
                        views.setTextViewText(R.id.widget_countdown, "Немає даних")
                        views.setTextViewText(R.id.widget_next_caption, "Натисніть оновити")
                    }

                    // Інтервали відключень на сьогодні
                    val todaySlots = snapshot?.days?.get(todayStr)?.get(location.subqueue)
                    if (cfg.showIntervals && !isCompact && todaySlots != null) {
                        val intervals = ScheduleCalculator.slotsToIntervals(todaySlots)
                        val line = if (intervals.isEmpty()) {
                            "Сьогодні без відключень"
                        } else {
                            "Сьогодні: " + intervals.joinToString(", ") { "${it.start}–${it.end}" }
                        }
                        views.setTextViewText(R.id.widget_intervals, line)
                        views.setViewVisibility(R.id.widget_intervals, View.VISIBLE)
                    } else {
                        views.setViewVisibility(R.id.widget_intervals, View.GONE)
                    }

                    // Час оновлення
                    if (cfg.showUpdatedAt && !isCompact && snapshot != null && snapshot.updatedAt != "невідомо") {
                        views.setTextViewText(R.id.widget_updated, "Оновлено ${snapshot.updatedAt}")
                        views.setViewVisibility(R.id.widget_updated, View.VISIBLE)
                    } else {
                        views.setViewVisibility(R.id.widget_updated, View.GONE)
                    }
                }

                // 4. Клік по віджету відкриває застосунок
                val openIntent = Intent(app, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val openPi = PendingIntent.getActivity(
                    app,
                    widgetId,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_root, openPi)

                // 5. Клік по кнопці оновлення надсилає внутрішній (неекспортований) broadcast
                val refreshIntent = Intent(app, PowerAlertReceiver::class.java).apply {
                    action = ACTION_WIDGET_REFRESH
                }
                val refreshPi = PendingIntent.getBroadcast(
                    app,
                    widgetId + 50_000,
                    refreshIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPi)

                manager.updateAppWidget(widgetId, views)
            }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val app = context.applicationContext as? SvitloApp ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(8_000L) {
                    renderWidgets(app, appWidgetManager, appWidgetIds)
                }
            } finally {
                pending.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        onUpdate(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetPrefs.delete(context, it) }
    }
}

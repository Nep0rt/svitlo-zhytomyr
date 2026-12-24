package ua.zt.svitlo.domain

import ua.zt.svitlo.data.model.AppSettings
import ua.zt.svitlo.data.model.ScheduleSnapshot
import ua.zt.svitlo.data.model.SlotState
import ua.zt.svitlo.data.model.TimeInterval
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Поточний статус світла для вибраної підчерги.
 */
data class CurrentPowerStatus(
    val state: SlotState,
    val nextChangeTime: ZonedDateTime?,   // Коли стан зміниться (якщо відомо в межах наявних днів)
    val nextState: SlotState?,            // Який стан настане
    val minutesUntilChange: Long?,        // Скільки хвилин залишилось
    val intervalProgress: Float? = null   // Частка пройденого часу в поточному інтервалі (0..1)
)

/**
 * Запланована подія переходу світла (для AlarmManager).
 */
data class ScheduledPowerEvent(
    val triggerAtMillis: Long,
    val eventTimeFormatted: String,
    val isPowerReturn: Boolean,
    val minutesBefore: Int
)

/**
 * Чиста логіка розрахунку інтервалів, статусу світла, тихих годин та подій для AlarmManager.
 */
object ScheduleCalculator {
    val KYIV_ZONE: ZoneId = ZoneId.of("Europe/Kyiv")
    val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun todayDateStr(now: ZonedDateTime = ZonedDateTime.now(KYIV_ZONE)): String =
        now.toLocalDate().format(DATE_FMT)

    fun tomorrowDateStr(now: ZonedDateTime = ZonedDateTime.now(KYIV_ZONE)): String =
        now.toLocalDate().plusDays(1).format(DATE_FMT)

    fun parseDate(dateStr: String): LocalDate? =
        runCatching { LocalDate.parse(dateStr, DATE_FMT) }.getOrNull()

    fun slotIndexToTime(index: Int): String {
        val totalMinutes = index * 30
        val h = totalMinutes / 60
        val m = totalMinutes % 60
        return "%02d:%02d".format(h, m)
    }

    /**
     * Склеює 48 півгодинних слотів у зручний список інтервалів відключень (OFF або MAYBE).
     */
    fun slotsToIntervals(slots: List<SlotState>): List<TimeInterval> {
        if (slots.isEmpty()) return emptyList()
        val result = mutableListOf<TimeInterval>()
        var startIdx: Int? = null
        var activeState: SlotState? = null

        for (i in slots.indices) {
            val s = slots[i]
            val isOffLike = (s == SlotState.OFF || s == SlotState.MAYBE)
            if (isOffLike) {
                if (startIdx == null) {
                    startIdx = i
                    activeState = s
                } else if (activeState != s) {
                    result.add(
                        TimeInterval(
                            start = slotIndexToTime(startIdx),
                            end = slotIndexToTime(i),
                            isMaybe = activeState == SlotState.MAYBE
                        )
                    )
                    startIdx = i
                    activeState = s
                }
            } else if (startIdx != null) {
                result.add(
                    TimeInterval(
                        start = slotIndexToTime(startIdx),
                        end = slotIndexToTime(i),
                        isMaybe = activeState == SlotState.MAYBE
                    )
                )
                startIdx = null
                activeState = null
            }
        }
        if (startIdx != null) {
            result.add(
                TimeInterval(
                    start = slotIndexToTime(startIdx),
                    end = slotIndexToTime(slots.size),
                    isMaybe = activeState == SlotState.MAYBE
                )
            )
        }
        return result
    }

    /**
     * Підраховує загальну тривалість відключень за добу в хвилинах.
     */
    fun totalOffMinutes(slots: List<SlotState>): Int =
        slots.count { it == SlotState.OFF || it == SlotState.MAYBE } * 30

    /**
     * Форматує тривалість у хвилинах (наприклад, "2 год 30 хв" або "45 хв").
     */
    fun formatDuration(minutes: Long): String {
        if (minutes <= 0) return "менше 1 хв"
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h > 0 && m > 0 -> "$h год $m хв"
            h > 0 -> "$h год"
            else -> "$m хв"
        }
    }

    /**
     * Обчислює поточний статус світла та час до наступної зміни стану
     * (враховує сьогоднішній та завтрашній дні, якщо графік на завтра вже є).
     */
    fun calculateCurrentStatus(
        snapshot: ScheduleSnapshot,
        subqueue: String,
        now: ZonedDateTime = ZonedDateTime.now(KYIV_ZONE)
    ): CurrentPowerStatus? {
        val today = now.toLocalDate()
        val todaySlots = snapshot.days[today.format(DATE_FMT)]?.get(subqueue) ?: return null
        if (todaySlots.size != 48) return null

        val currentSlotIdx = (now.hour * 60 + now.minute) / 30
        val currentState = todaySlots[currentSlotIdx.coerceIn(0, 47)]

        // Об'єднуємо слоти сьогоднішнього і завтрашнього днів (якщо завтра доступне)
        val tomorrow = today.plusDays(1)
        val tomorrowSlots = snapshot.days[tomorrow.format(DATE_FMT)]?.get(subqueue)
        val combined = buildList {
            addAll(todaySlots)
            if (tomorrowSlots != null && tomorrowSlots.size == 48) {
                addAll(tomorrowSlots)
            }
        }

        // Шукаємо найближчий слот, де стан відрізняється від поточного (спрощено: ON vs OFF/MAYBE)
        val currentIsOn = currentState == SlotState.ON
        var nextChangeIndex: Int? = null
        var nextChangeState: SlotState? = null

        for (i in (currentSlotIdx + 1) until combined.size) {
            val isOn = combined[i] == SlotState.ON
            if (isOn != currentIsOn) {
                nextChangeIndex = i
                nextChangeState = combined[i]
                break
            }
        }

        if (nextChangeIndex == null) {
            return CurrentPowerStatus(
                state = currentState,
                nextChangeTime = null,
                nextState = null,
                minutesUntilChange = null
            )
        }

        val dayOffset = nextChangeIndex / 48L
        val slotInDay = nextChangeIndex % 48
        val targetDate = today.plusDays(dayOffset)
        val targetTime = LocalTime.of((slotInDay * 30) / 60, (slotInDay * 30) % 60)
        val nextZdt = ZonedDateTime.of(targetDate, targetTime, KYIV_ZONE)
        val minutesUntil = Duration.between(now, nextZdt).toMinutes().coerceAtLeast(0)

        // Шукаємо початок поточного інтервалу в межах сьогоднішньої доби для плавного прогресу
        var prevStartIdx = currentSlotIdx
        while (prevStartIdx > 0 && (combined[prevStartIdx - 1] == SlotState.ON) == currentIsOn) {
            prevStartIdx--
        }
        val startTime = LocalTime.of((prevStartIdx * 30) / 60, (prevStartIdx * 30) % 60)
        val startZdt = ZonedDateTime.of(today, startTime, KYIV_ZONE)
        val totalSpanMin = Duration.between(startZdt, nextZdt).toMinutes().coerceAtLeast(1)
        val elapsedMin = Duration.between(startZdt, now).toMinutes().coerceIn(0, totalSpanMin)
        val progress = (elapsedMin.toFloat() / totalSpanMin.toFloat()).coerceIn(0f, 1f)

        return CurrentPowerStatus(
            state = currentState,
            nextChangeTime = nextZdt,
            nextState = nextChangeState,
            minutesUntilChange = minutesUntil,
            intervalProgress = progress
        )
    }

    /**
     * Формує список майбутніх подій для AlarmManager у межах доступних днів (сьогодні + завтра).
     */
    fun collectUpcomingEvents(
        snapshot: ScheduleSnapshot,
        subqueue: String,
        remindBeforeOffMinutes: Int,
        notifyOnPowerReturn: Boolean,
        now: ZonedDateTime = ZonedDateTime.now(KYIV_ZONE)
    ): List<ScheduledPowerEvent> {
        val today = now.toLocalDate()
        val tomorrow = today.plusDays(1)
        val todaySlots = snapshot.days[today.format(DATE_FMT)]?.get(subqueue) ?: return emptyList()
        if (todaySlots.size != 48) return emptyList()
        val tomorrowSlots = snapshot.days[tomorrow.format(DATE_FMT)]?.get(subqueue)

        val combined = buildList {
            addAll(todaySlots)
            if (tomorrowSlots != null && tomorrowSlots.size == 48) {
                addAll(tomorrowSlots)
            }
        }

        val nowMillis = now.toInstant().toEpochMilli()
        val events = mutableListOf<ScheduledPowerEvent>()

        for (i in 1 until combined.size) {
            val prevOn = combined[i - 1] == SlotState.ON
            val currOn = combined[i] == SlotState.ON
            if (prevOn == currOn) continue

            val dayOffset = i / 48L
            val slotInDay = i % 48
            val transitionZdt = ZonedDateTime.of(
                today.plusDays(dayOffset),
                LocalTime.of((slotInDay * 30) / 60, (slotInDay * 30) % 60),
                KYIV_ZONE
            )
            val transitionMillis = transitionZdt.toInstant().toEpochMilli()
            val timeFormatted = transitionZdt.format(TIME_FMT)

            if (prevOn && !currOn && remindBeforeOffMinutes > 0) {
                // Початок відключення — нагадування за N хвилин
                val triggerMillis = transitionMillis - remindBeforeOffMinutes * 60_000L
                if (triggerMillis > nowMillis) {
                    events.add(
                        ScheduledPowerEvent(
                            triggerAtMillis = triggerMillis,
                            eventTimeFormatted = timeFormatted,
                            isPowerReturn = false,
                            minutesBefore = remindBeforeOffMinutes
                        )
                    )
                }
            } else if (!prevOn && currOn && notifyOnPowerReturn) {
                // Повернення світла
                if (transitionMillis > nowMillis) {
                    events.add(
                        ScheduledPowerEvent(
                            triggerAtMillis = transitionMillis,
                            eventTimeFormatted = timeFormatted,
                            isPowerReturn = true,
                            minutesBefore = 0
                        )
                    )
                }
            }
        }

        return events
    }

    /**
     * Перевіряє, чи зараз активні «тихі години» (коректно обробляє перехід через 00:00, напр. 23:00–07:00).
     */
    fun isInQuietHours(
        settings: AppSettings,
        now: ZonedDateTime = ZonedDateTime.now(KYIV_ZONE)
    ): Boolean {
        if (!settings.quietHoursEnabled) return false
        val currentMin = now.hour * 60 + now.minute
        val startMin = settings.quietStartHour * 60 + settings.quietStartMinute
        val endMin = settings.quietEndHour * 60 + settings.quietEndMinute

        return if (startMin == endMin) {
            false
        } else if (startMin < endMin) {
            currentMin in startMin until endMin
        } else {
            // Перехід через північ (наприклад, 23:00 .. 07:00)
            currentMin >= startMin || currentMin < endMin
        }
    }

    /**
     * Обчислює тривалість інтервалу (наприклад "08:00" .. "11:30" -> 210 хв).
     */
    fun intervalDurationMinutes(interval: TimeInterval): Int {
        fun toMin(hhmm: String): Int {
            val parts = hhmm.split(":")
            val h = parts.getOrNull(0)?.toIntOrNull() ?: return 0
            val m = parts.getOrNull(1)?.toIntOrNull() ?: return 0
            return h * 60 + m
        }
        return (toMin(interval.end) - toMin(interval.start)).coerceAtLeast(0)
    }

    /**
     * Форматує зрозумілий текст графіка для швидкої відправки в Telegram / Viber / SMS.
     */
    fun formatShareText(
        subqueue: String,
        dateStr: String,
        slots: List<SlotState>,
        locationName: String? = null,
        updatedAt: String? = null
    ): String {
        val intervals = slotsToIntervals(slots)
        val totalOff = totalOffMinutes(slots)

        return buildString {
            val header = if (!locationName.isNullOrBlank()) {
                "Світло Житомир · $locationName (підчерга $subqueue)"
            } else {
                "Світло Житомир · Підчерга $subqueue"
            }
            appendLine(header)
            appendLine("Графік на $dateStr:")
            if (intervals.isEmpty()) {
                appendLine("Відключень не заплановано")
            } else {
                intervals.forEach { interval ->
                    val durMin = intervalDurationMinutes(interval)
                    val durText = if (durMin > 0) " (${formatDuration(durMin.toLong())})" else ""
                    val maybeTag = if (interval.isMaybe) " [можливе]" else ""
                    appendLine("• ${interval.start} – ${interval.end}$durText$maybeTag")
                }
                appendLine("Загалом без світла: ${formatDuration(totalOff.toLong())}")
            }
            if (!updatedAt.isNullOrBlank() && updatedAt != "невідомо") {
                append("Оновлено: $updatedAt")
            }
        }.trim()
    }
}

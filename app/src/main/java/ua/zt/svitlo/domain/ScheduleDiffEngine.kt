package ua.zt.svitlo.domain

import ua.zt.svitlo.data.model.ScheduleSnapshot
import java.time.LocalDate

/**
 * Результат порівняння старого та нового графіка для однієї підчерги.
 */
data class SubqueueDiff(
    val subqueue: String,
    val changedDates: List<String>,         // Дати (>= сьогодні), де реально змінились слоти
    val newlyAddedFutureDates: List<String> // Нові майбутні дати (наприклад, графік на завтра)
) {
    val hasChanges: Boolean get() = changedDates.isNotEmpty()
    val hasNewTomorrow: Boolean get() = newlyAddedFutureDates.isNotEmpty()
}

/**
 * Порівнює попередній і новий зліпки графіка.
 * Головне правило: просте зникнення вчорашньої (минулої) дати після 00:00 НЕ вважається зміною,
 * щоб уникнути фальшивих сповіщень опівночі.
 */
object ScheduleDiffEngine {

    fun computeDiff(
        previous: ScheduleSnapshot?,
        current: ScheduleSnapshot,
        subqueue: String,
        today: LocalDate = LocalDate.now(ScheduleCalculator.KYIV_ZONE)
    ): SubqueueDiff {
        if (previous == null) {
            return SubqueueDiff(
                subqueue = subqueue,
                changedDates = emptyList(),
                newlyAddedFutureDates = emptyList()
            )
        }

        val changedDates = mutableListOf<String>()
        val newlyAddedFutureDates = mutableListOf<String>()

        for ((dateStr, subqueuesMap) in current.days) {
            val parsedDate = ScheduleCalculator.parseDate(dateStr)
            // Ігноруємо минулі дати (до сьогодні включно перевіряємо лише >= today)
            if (parsedDate != null && parsedDate.isBefore(today)) {
                continue
            }

            val newSlots = subqueuesMap[subqueue] ?: continue
            val oldSlots = previous.days[dateStr]?.get(subqueue)

            if (oldSlots == null) {
                // З'явилася нова дата, якої раніше не було (зазвичай графік на завтра)
                if (parsedDate != null && parsedDate.isAfter(today)) {
                    newlyAddedFutureDates.add(dateStr)
                }
            } else if (oldSlots != newSlots) {
                // Реально змінився графік для існуючої дати (>= сьогодні)
                changedDates.add(dateStr)
            }
        }

        return SubqueueDiff(
            subqueue = subqueue,
            changedDates = changedDates,
            newlyAddedFutureDates = newlyAddedFutureDates
        )
    }
}

package ua.zt.svitlo.data.model

import kotlinx.serialization.Serializable

/**
 * Усі 12 підчерг ГПВ АТ «Житомиробленерго».
 */
val ALL_SUBQUEUES = listOf(
    "1.1", "1.2",
    "2.1", "2.2",
    "3.1", "3.2",
    "4.1", "4.2",
    "5.1", "5.2",
    "6.1", "6.2"
)

/**
 * Стан півгодинного слоту (48 слотів на добу: 00:00–00:30 ... 23:30–24:00).
 */
@Serializable
enum class SlotState {
    ON,     // Світло є
    OFF,    // Заплановане відключення
    MAYBE   // Можливе відключення (з резервного джерела)
}

/**
 * Джерело даних графіка.
 */
@Serializable
enum class ScheduleSource {
    ZTOE_SITE,     // Офіційний сайт ztoe.com.ua
    GITHUB_BACKUP  // Резервний JSON із GitHub
}

/**
 * Склеєний часовий інтервал відключення (наприклад, 08:00 – 11:30).
 */
@Serializable
data class TimeInterval(
    val start: String,
    val end: String,
    val isMaybe: Boolean = false
)

/**
 * Повний зліпок графіків усіх підчерг по датах ("ДД.ММ.РРРР").
 */
@Serializable
data class ScheduleSnapshot(
    val updatedAt: String,
    val fetchedAtMillis: Long,
    val source: ScheduleSource,
    // date ("24.12.2026") -> subqueue ("3.1") -> 48 півгодинних слотів
    val days: Map<String, Map<String, List<SlotState>>>
)

/**
 * Тип робіт із Poweron API.
 */
@Serializable
enum class OutageKind {
    ACCIDENT, // Аварійне відключення
    PLANNED   // Планові роботи
}

/**
 * Запис про аварійне або планове відключення.
 */
@Serializable
data class OutageItem(
    val kind: OutageKind,
    val street: String,
    val buildings: String,
    val start: String,
    val end: String,
    val comment: String
)

/**
 * Результат перевірки аварійних і планових робіт для міста/вулиці.
 */
@Serializable
data class CityOutages(
    val foundCity: String?,
    val otgName: String = "",
    val accidents: List<OutageItem> = emptyList(),
    val planned: List<OutageItem> = emptyList(),
    val streetMatches: List<OutageItem> = emptyList(),
    val fetchedAtMillis: Long = System.currentTimeMillis()
)

/**
 * Результат пошуку підчерги за адресою на ztoe.com.ua.
 */
data class AddressQueueResult(
    val rem: String,
    val settlement: String,
    val street: String,
    val buildings: String,
    val queue: String,
    val subqueue: String?,
    val rawSubqueue: String,
    val note: String
)

/**
 * Режим теми оформлення.
 */
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

/**
 * Основний акцентний колір інтерфейсу.
 * DYNAMIC підхоплює системну палітру Android (Material You, Android 12+).
 */
enum class AccentPalette(val title: String) {
    DYNAMIC("Системний"),
    BLUE("Синій"),
    VIOLET("Фіолетовий"),
    EMERALD("Зелений"),
    AMBER("Бурштиновий"),
    ROSE("Кораловий"),
    GRAPHITE("Графітовий")
}

/**
 * Зрозумілий для користувача стан мережевої помилки.
 */
enum class NetworkErrorKind {
    OFFLINE,
    SERVER_UNAVAILABLE,
    PARSE_ERROR
}

data class UiError(
    val kind: NetworkErrorKind,
    val title: String,
    val subtitle: String
)

/**
 * Глобальні налаштування застосунку.
 */
data class AppSettings(
    val checkIntervalMinutes: Int = 30, // 15, 30 або 60 хв
    val quietHoursEnabled: Boolean = false,
    val quietStartHour: Int = 23,
    val quietStartMinute: Int = 0,
    val quietEndHour: Int = 7,
    val quietEndMinute: Int = 0,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accentPalette: AccentPalette = AccentPalette.DYNAMIC,
    val useFallbackSource: Boolean = true,
    val selectedLocationId: Long = -1L
)

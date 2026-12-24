package ua.zt.svitlo.data.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import ua.zt.svitlo.data.model.ALL_SUBQUEUES
import ua.zt.svitlo.data.model.ScheduleSnapshot
import ua.zt.svitlo.data.model.ScheduleSource
import ua.zt.svitlo.data.model.SlotState
import ua.zt.svitlo.util.SecuritySanitizer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Парсер резервного джерела даних з GitHub (uapowerguardkit/outage-data-ua).
 * Використовується лише якщо офіційний сайт ztoe.com.ua тимчасово недоступний
 * і в налаштуваннях увімкнено резервне джерело.
 */
class FallbackScheduleParser(
    private val client: OkHttpClient
) {
    companion object {
        const val GITHUB_URL =
            "https://raw.githubusercontent.com/uapowerguardkit/outage-data-ua/main/data/zhytomyr.json"
        private const val MAX_JSON_BYTES = 2 * 1024 * 1024
        private const val MAX_DAYS = 14
        private val KYIV_ZONE: ZoneId = ZoneId.of("Europe/Kyiv")
        private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
        private val SUBQUEUE_SET = ALL_SUBQUEUES.toSet()

        private val json = Json { ignoreUnknownKeys = true }

        /**
         * Парсить JSON-рядок резервного джерела у [ScheduleSnapshot].
         */
        fun parseJson(rawJson: String, fetchedAtMillis: Long = System.currentTimeMillis()): ScheduleSnapshot {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val fact = root["fact"]?.jsonObject
                ?: throw IllegalStateException("У резервному JSON відсутній блок 'fact'.")

            val rawUpdated = fact["update"]?.jsonPrimitive?.content
                ?: root["lastUpdated"]?.jsonPrimitive?.content
            val updatedAt = SecuritySanitizer.cleanText(rawUpdated, 40).ifEmpty { "невідомо" }

            val factData = fact["data"]?.jsonObject
                ?: throw IllegalStateException("У резервному JSON відсутній блок 'fact.data'.")

            val days = linkedMapOf<String, MutableMap<String, List<SlotState>>>()

            // Сортуємо unix-мітки днів за зростанням і обмежуємо безпечним лімітом
            val sortedDayEntries = factData.entries
                .sortedBy { it.key.toLongOrNull() ?: Long.MAX_VALUE }
                .take(MAX_DAYS)

            for ((epochStr, dayElem) in sortedDayEntries) {
                val epochSeconds = epochStr.toLongOrNull() ?: continue
                val dateStr = Instant.ofEpochSecond(epochSeconds)
                    .atZone(KYIV_ZONE)
                    .toLocalDate()
                    .format(DATE_FMT)

                val subqueuesObj: JsonObject = dayElem.jsonObject
                val dayMap = linkedMapOf<String, List<SlotState>>()

                for ((rawKey, hoursElem) in subqueuesObj.entries) {
                    // Ключ має формат "GPV1.1" -> "1.1"
                    val subqueue = rawKey.removePrefix("GPV").trim()
                    if (subqueue !in SUBQUEUE_SET) continue

                    val hoursObj = hoursElem.jsonObject
                    val slots = MutableList(48) { SlotState.ON }

                    for (hour in 1..24) {
                        val status = hoursObj[hour.toString()]?.jsonPrimitive?.content?.lowercase() ?: "yes"
                        val firstSlot = (hour - 1) * 2
                        val secondSlot = firstSlot + 1
                        when (status) {
                            "no" -> {
                                slots[firstSlot] = SlotState.OFF
                                slots[secondSlot] = SlotState.OFF
                            }
                            "first" -> {
                                slots[firstSlot] = SlotState.OFF
                                slots[secondSlot] = SlotState.ON
                            }
                            "second" -> {
                                slots[firstSlot] = SlotState.ON
                                slots[secondSlot] = SlotState.OFF
                            }
                            "maybe" -> {
                                slots[firstSlot] = SlotState.MAYBE
                                slots[secondSlot] = SlotState.MAYBE
                            }
                            "mfirst" -> {
                                slots[firstSlot] = SlotState.MAYBE
                                slots[secondSlot] = SlotState.ON
                            }
                            "msecond" -> {
                                slots[firstSlot] = SlotState.ON
                                slots[secondSlot] = SlotState.MAYBE
                            }
                            else -> {
                                slots[firstSlot] = SlotState.ON
                                slots[secondSlot] = SlotState.ON
                            }
                        }
                    }
                    dayMap[subqueue] = slots
                }

                if (dayMap.isNotEmpty()) {
                    days[dateStr] = dayMap
                }
            }

            if (days.isEmpty()) {
                throw IllegalStateException("Резервне джерело не містить даних по підчергах.")
            }

            return ScheduleSnapshot(
                updatedAt = updatedAt,
                fetchedAtMillis = fetchedAtMillis,
                source = ScheduleSource.GITHUB_BACKUP,
                days = days
            )
        }
    }

    fun fetchSchedule(): ScheduleSnapshot {
        val request = Request.Builder()
            .url(GITHUB_URL)
            .header("Accept", "application/json")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Резервне джерело повернуло HTTP ${response.code}")
            }
            val body = response.body ?: throw IllegalStateException("Порожня відповідь від резервного джерела")
            val rawBytes = readLimitedBytes(body.byteStream(), MAX_JSON_BYTES)
            return parseJson(String(rawBytes, Charsets.UTF_8))
        }
    }
}

package ua.zt.svitlo.data.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import ua.zt.svitlo.data.model.CityOutages
import ua.zt.svitlo.data.model.OutageItem
import ua.zt.svitlo.data.model.OutageKind
import ua.zt.svitlo.util.SecuritySanitizer
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

/**
 * Клієнт відкритого REST API аварійних і планових робіт АТ «Житомиробленерго»:
 * https://api-ztoe-poweron.inneti.net/api
 */
class PoweronApiClient(
    private val client: OkHttpClient
) {
    companion object {
        private const val BASE_URL = "https://api-ztoe-poweron.inneti.net/api"
        private const val MAX_JSON_BYTES = 2 * 1024 * 1024
        private val OUT_DT_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM HH:mm")
        private val json = Json { ignoreUnknownKeys = true }

        internal fun formatApiDate(iso: String?): String {
            if (iso.isNullOrBlank()) return "невідомо"
            return runCatching { OffsetDateTime.parse(iso).format(OUT_DT_FMT) }
                .recoverCatching { LocalDateTime.parse(iso).format(OUT_DT_FMT) }
                .getOrElse { iso.take(16).replace("T", " ") }
        }
    }

    private fun getJsonArray(url: okhttp3.HttpUrl): JsonArray {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            )
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Poweron API повернув HTTP ${response.code}")
            }
            val body = response.body ?: return JsonArray(emptyList())
            val bytes = readLimitedBytes(body.byteStream(), MAX_JSON_BYTES)
            val elem = json.parseToJsonElement(String(bytes, Charsets.UTF_8))
            return elem as? JsonArray ?: JsonArray(emptyList())
        }
    }

    /**
     * Завантажує активні аварійні та планові роботи для населеного пункту.
     * Якщо передано [streetFilter], додатково виділяє збіги по цій вулиці.
     */
    fun fetchOutagesForCity(cityName: String, streetFilter: String = ""): CityOutages {
        val cleanCity = cityName.trim().take(60)
        if (cleanCity.isEmpty()) {
            return CityOutages(foundCity = null)
        }

        // 1. Пошук ID населеного пункту
        val citiesUrl = "$BASE_URL/pw_cities".toHttpUrl().newBuilder()
            .addQueryParameter("pagination", "false")
            .addQueryParameter("name", cleanCity)
            .build()

        val cities = getJsonArray(citiesUrl).mapNotNull { it as? JsonObject }
        if (cities.isEmpty()) {
            return CityOutages(foundCity = null)
        }

        val queryLow = cleanCity.lowercase()
        val city = cities.firstOrNull {
            it["name"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase() == queryLow
        } ?: cities.first()

        val cityId = city["id"]?.jsonPrimitive?.intOrNull
            ?: city["id"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            ?: return CityOutages(foundCity = null)

        val foundName = city["name"]?.jsonPrimitive?.contentOrNull ?: cleanCity
        val otgName = city["otg"]?.let { it as? JsonObject }
            ?.get("name")?.jsonPrimitive?.contentOrNull.orEmpty()

        // 2. Аварійні відключення
        val accUrl = "$BASE_URL/pw_accidents".toHttpUrl().newBuilder()
            .addQueryParameter("page", "1")
            .addQueryParameter("city.id", cityId.toString())
            .addQueryParameter("customFilter[0][typeOff]", "1")
            .addQueryParameter("customFilter[0][svitch_sub_reason]", "0")
            .addQueryParameter("customFilter[1][typeOff]", "2")
            .build()

        val accidents = parseOutageItems(getJsonArray(accUrl), OutageKind.ACCIDENT)

        // 3. Планові роботи
        val planUrl = "$BASE_URL/pw_accident_planeds".toHttpUrl().newBuilder()
            .addQueryParameter("page", "1")
            .addQueryParameter("city.id", cityId.toString())
            .build()

        val planned = parseOutageItems(getJsonArray(planUrl), OutageKind.PLANNED)

        val cleanStreet = streetFilter.trim().lowercase()
        val streetMatches = if (cleanStreet.isNotEmpty()) {
            (accidents + planned).filter { it.street.lowercase().contains(cleanStreet) }
        } else {
            emptyList()
        }

        return CityOutages(
            foundCity = foundName,
            otgName = otgName,
            accidents = accidents,
            planned = planned,
            streetMatches = streetMatches,
            fetchedAtMillis = System.currentTimeMillis()
        )
    }

    private fun parseOutageItems(array: JsonArray, kind: OutageKind): List<OutageItem> {
        return array.take(200).mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val streetObj = obj["street"] as? JsonObject
            val streetName = SecuritySanitizer.cleanText(
                streetObj?.get("name")?.jsonPrimitive?.contentOrNull,
                120
            ).ifEmpty { "невідома вулиця" }
            OutageItem(
                kind = kind,
                street = streetName,
                buildings = SecuritySanitizer.cleanText(obj["buildingNames"]?.jsonPrimitive?.contentOrNull, 160),
                start = formatApiDate(obj["dateEvent"]?.jsonPrimitive?.contentOrNull),
                end = formatApiDate(obj["datePlanIn"]?.jsonPrimitive?.contentOrNull),
                comment = SecuritySanitizer.cleanText(obj["koment"]?.jsonPrimitive?.contentOrNull, 200)
            )
        }
    }
}

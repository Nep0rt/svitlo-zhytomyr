package ua.zt.svitlo.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import ua.zt.svitlo.data.local.AppDatabase
import ua.zt.svitlo.data.local.LocationEntity
import ua.zt.svitlo.data.local.ScheduleCacheEntity
import ua.zt.svitlo.data.local.SeenOutageEntity
import ua.zt.svitlo.data.local.SettingsRepository
import ua.zt.svitlo.data.model.ALL_SUBQUEUES
import ua.zt.svitlo.data.model.AddressQueueResult
import ua.zt.svitlo.data.model.CityOutages
import ua.zt.svitlo.data.model.ScheduleSnapshot
import ua.zt.svitlo.data.remote.FallbackScheduleParser
import ua.zt.svitlo.data.remote.PoweronApiClient
import ua.zt.svitlo.data.remote.ZtoeAddressLookup
import ua.zt.svitlo.data.remote.ZtoeScheduleParser
import ua.zt.svitlo.util.SecuritySanitizer
import java.util.concurrent.TimeUnit

/**
 * Результат оновлення графіка (містить попередній і новий зліпок для порівняння).
 */
data class RefreshResult(
    val previous: ScheduleSnapshot?,
    val current: ScheduleSnapshot,
    val usedFallback: Boolean
)

/**
 * Центральний репозиторій застосунку «Світло Житомир».
 */
class SvitloRepository(
    private val db: AppDatabase,
    val settings: SettingsRepository
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val refreshMutex = Mutex()

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
        .addInterceptor(SecuritySanitizer.hostAllowlistInterceptor())
        .addNetworkInterceptor(SecuritySanitizer.hostAllowlistInterceptor())
        .build()

    private val ztoeParser = ZtoeScheduleParser(httpClient)
    private val fallbackParser = FallbackScheduleParser(httpClient)
    private val addressLookup = ZtoeAddressLookup(httpClient)
    private val poweronApi = PoweronApiClient(httpClient)

    val locationsFlow: Flow<List<LocationEntity>> = db.locationDao().observeAll()

    val cachedScheduleFlow: Flow<ScheduleSnapshot?> = db.scheduleCacheDao().observeCache().map { entity ->
        entity?.let {
            runCatching { json.decodeFromString<ScheduleSnapshot>(it.snapshotJson) }.getOrNull()
        }
    }

    suspend fun getLocations(): List<LocationEntity> = db.locationDao().getAll()

    suspend fun getCachedSchedule(): ScheduleSnapshot? = withContext(Dispatchers.IO) {
        val entity = db.scheduleCacheDao().getCache() ?: return@withContext null
        runCatching { json.decodeFromString<ScheduleSnapshot>(entity.snapshotJson) }.getOrNull()
    }

    suspend fun saveLocation(location: LocationEntity): Long = withContext(Dispatchers.IO) {
        val safeSubqueue = if (location.subqueue in ALL_SUBQUEUES) location.subqueue else "1.1"
        val safeRemind = if (location.remindBeforeOffMinutes in setOf(0, 15, 30, 60)) {
            location.remindBeforeOffMinutes
        } else {
            30
        }
        val sanitized = location.copy(
            name = SecuritySanitizer.cleanText(location.name, 60).ifEmpty { "Підчерга $safeSubqueue" },
            subqueue = safeSubqueue,
            cityName = SecuritySanitizer.cleanText(location.cityName, 60),
            streetFilter = SecuritySanitizer.cleanText(location.streetFilter, 80),
            remindBeforeOffMinutes = safeRemind
        )
        if (sanitized.id == 0L) {
            db.locationDao().insert(sanitized)
        } else {
            db.locationDao().update(sanitized)
            sanitized.id
        }
    }

    suspend fun deleteLocation(location: LocationEntity) = withContext(Dispatchers.IO) {
        db.locationDao().delete(location)
    }

    /**
     * Завантажує актуальний графік із ztoe.com.ua (або резервного GitHub JSON при збої)
     * та зберігає в локальний кеш Room.
     */
    suspend fun refreshSchedule(): Result<RefreshResult> = withContext(Dispatchers.IO) {
        refreshMutex.withLock {
            val previous = getCachedSchedule()
            val appSettings = settings.getSettings()

            val primaryResult = runCatching { ztoeParser.fetchSchedule() }
            val (snapshot, usedFallback) = if (primaryResult.isSuccess) {
                primaryResult.getOrThrow() to false
            } else if (appSettings.useFallbackSource) {
                val fallbackResult = runCatching { fallbackParser.fetchSchedule() }
                if (fallbackResult.isSuccess) {
                    fallbackResult.getOrThrow() to true
                } else {
                    val primaryErr = primaryResult.exceptionOrNull()?.message ?: "невідома помилка"
                    val fbErr = fallbackResult.exceptionOrNull()?.message ?: "невідома помилка"
                    return@withLock Result.failure(
                        IllegalStateException("ztoe.com.ua: $primaryErr; резерв: $fbErr")
                    )
                }
            } else {
                return@withLock Result.failure(
                    primaryResult.exceptionOrNull() ?: IllegalStateException("Не вдалося завантажити графік")
                )
            }

            // Зберігаємо оновлений зліпок локально
            db.scheduleCacheDao().saveCache(
                ScheduleCacheEntity(
                    id = 1,
                    snapshotJson = json.encodeToString(snapshot),
                    updatedAtMillis = snapshot.fetchedAtMillis
                )
            )

            Result.success(RefreshResult(previous = previous, current = snapshot, usedFallback = usedFallback))
        }
    }

    /**
     * Завантажує аварійні та планові роботи для міста/вулиці з Poweron API.
     */
    suspend fun fetchOutages(cityName: String, streetFilter: String): Result<CityOutages> =
        withContext(Dispatchers.IO) {
            runCatching { poweronApi.fetchOutagesForCity(cityName, streetFilter) }
        }

    // Пошук підчерги за адресою на ztoe.com.ua
    suspend fun getSettlements(remId: String): Result<List<Pair<String, String>>> =
        withContext(Dispatchers.IO) { runCatching { addressLookup.getSettlements(remId) } }

    suspend fun getStreets(remId: String, naspunktId: String): Result<List<Pair<String, String>>> =
        withContext(Dispatchers.IO) { runCatching { addressLookup.getStreets(remId, naspunktId) } }

    suspend fun lookupStreetQueues(
        remId: String,
        naspunktId: String,
        vulicaId: String
    ): Result<List<AddressQueueResult>> =
        withContext(Dispatchers.IO) {
            runCatching { addressLookup.lookupStreetQueues(remId, naspunktId, vulicaId) }
        }

    // Журнал бачених аварійних/планових робіт (щоб не дублювати фонові сповіщення)
    suspend fun getSeenOutageKeys(): Set<String> = withContext(Dispatchers.IO) {
        db.seenOutageDao().getAllKeys().toSet()
    }

    suspend fun markOutagesSeen(keys: List<String>) = withContext(Dispatchers.IO) {
        if (keys.isEmpty()) return@withContext
        val now = System.currentTimeMillis()
        db.seenOutageDao().insertAll(keys.map { SeenOutageEntity(outageKey = it, seenAtMillis = now) })
        // Автоматично підчищаємо записи старше 7 днів
        db.seenOutageDao().pruneOlderThan(now - 7L * 24 * 60 * 60 * 1000)
    }
}

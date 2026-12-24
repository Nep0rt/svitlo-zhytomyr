package ua.zt.svitlo.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/**
 * Локація користувача (наприклад, «Дім», «Гуртожиток», «Батьки»)
 * з індивідуальними налаштуваннями сповіщень.
 */
@Entity(tableName = "locations")
data class LocationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val subqueue: String,                   // "1.1" .. "6.2"
    val cityName: String = "",              // Для перевірки аварійних/планових робіт
    val streetFilter: String = "",          // Опціональна вулиця для підсвітки та сповіщень про аварії
    val notificationsEnabled: Boolean = true,
    val notifyOnScheduleChange: Boolean = true,
    val notifyOnTomorrowAvailable: Boolean = true,
    val remindBeforeOffMinutes: Int = 30,   // 0 (вимкнено), 15, 30 або 60 хв
    val notifyOnPowerReturn: Boolean = true,
    val notifyOnStreetOutages: Boolean = false, // Сповіщати про аварійні/планові роботи на вулиці
    val sortOrder: Int = 0
)

/**
 * Кеш останнього завантаженого зліпка графіка всіх 12 підчерг (у вигляді JSON).
 */
@Entity(tableName = "schedule_cache")
data class ScheduleCacheEntity(
    @PrimaryKey val id: Int = 1,
    val snapshotJson: String,
    val updatedAtMillis: Long
)

/**
 * Журнал уже показаних сповіщень про аварійні/планові роботи на вулиці,
 * щоб не надсилати дублікати під час кожної фонової перевірки.
 */
@Entity(tableName = "seen_outages")
data class SeenOutageEntity(
    @PrimaryKey val outageKey: String,
    val seenAtMillis: Long
)

@Dao
interface LocationDao {
    @Query("SELECT * FROM locations ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<LocationEntity>>

    @Query("SELECT * FROM locations ORDER BY sortOrder ASC, id ASC")
    suspend fun getAll(): List<LocationEntity>

    @Query("SELECT * FROM locations WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): LocationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(location: LocationEntity): Long

    @Update
    suspend fun update(location: LocationEntity)

    @Delete
    suspend fun delete(location: LocationEntity)
}

@Dao
interface ScheduleCacheDao {
    @Query("SELECT * FROM schedule_cache WHERE id = 1 LIMIT 1")
    fun observeCache(): Flow<ScheduleCacheEntity?>

    @Query("SELECT * FROM schedule_cache WHERE id = 1 LIMIT 1")
    suspend fun getCache(): ScheduleCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveCache(cache: ScheduleCacheEntity)
}

@Dao
interface SeenOutageDao {
    @Query("SELECT outageKey FROM seen_outages")
    suspend fun getAllKeys(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<SeenOutageEntity>)

    @Query("DELETE FROM seen_outages WHERE seenAtMillis < :olderThanMillis")
    suspend fun pruneOlderThan(olderThanMillis: Long)
}

@Database(
    entities = [LocationEntity::class, ScheduleCacheEntity::class, SeenOutageEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun locationDao(): LocationDao
    abstract fun scheduleCacheDao(): ScheduleCacheDao
    abstract fun seenOutageDao(): SeenOutageDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /**
         * Безпечна міграція з версії 1 на 2 без втрати збережених локацій і кешу.
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE locations ADD COLUMN notifyOnStreetOutages INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `seen_outages` (`outageKey` TEXT NOT NULL, `seenAtMillis` INTEGER NOT NULL, PRIMARY KEY(`outageKey`))"
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "svitlo_zhytomyr.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

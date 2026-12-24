package ua.zt.svitlo

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import ua.zt.svitlo.background.NotificationHelper
import ua.zt.svitlo.background.ScheduleCheckWorker
import ua.zt.svitlo.data.local.AppDatabase
import ua.zt.svitlo.data.local.SettingsRepository
import ua.zt.svitlo.data.repository.SvitloRepository

/**
 * Клас Application для ініціалізації локальної БД, репозиторію, каналів сповіщень та WorkManager.
 */
class SvitloApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var repository: SvitloRepository
        private set

    override fun onCreate() {
        super.onCreate()
        val db = AppDatabase.getInstance(this)
        val settingsRepo = SettingsRepository(this)
        repository = SvitloRepository(db, settingsRepo)

        NotificationHelper.createChannels(this)

        appScope.launch {
            val settings = settingsRepo.getSettings()
            ScheduleCheckWorker.ensureScheduled(this@SvitloApp, settings.checkIntervalMinutes)
        }
    }
}

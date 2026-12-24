package ua.zt.svitlo.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import ua.zt.svitlo.data.model.AccentPalette
import ua.zt.svitlo.data.model.AppSettings
import ua.zt.svitlo.data.model.ThemeMode

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "svitlo_settings")

/**
 * Збереження глобальних налаштувань застосунку в Jetpack DataStore.
 */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val CHECK_INTERVAL = intPreferencesKey("check_interval_minutes")
        val QUIET_ENABLED = booleanPreferencesKey("quiet_hours_enabled")
        val QUIET_START_H = intPreferencesKey("quiet_start_hour")
        val QUIET_START_M = intPreferencesKey("quiet_start_minute")
        val QUIET_END_H = intPreferencesKey("quiet_end_hour")
        val QUIET_END_M = intPreferencesKey("quiet_end_minute")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_PALETTE = stringPreferencesKey("accent_palette")
        val USE_FALLBACK = booleanPreferencesKey("use_fallback_source")
        val SELECTED_LOCATION_ID = longPreferencesKey("selected_location_id")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            checkIntervalMinutes = prefs[Keys.CHECK_INTERVAL] ?: 30,
            quietHoursEnabled = prefs[Keys.QUIET_ENABLED] ?: false,
            quietStartHour = prefs[Keys.QUIET_START_H] ?: 23,
            quietStartMinute = prefs[Keys.QUIET_START_M] ?: 0,
            quietEndHour = prefs[Keys.QUIET_END_H] ?: 7,
            quietEndMinute = prefs[Keys.QUIET_END_M] ?: 0,
            themeMode = prefs[Keys.THEME_MODE]?.let {
                runCatching { ThemeMode.valueOf(it) }.getOrNull()
            } ?: ThemeMode.SYSTEM,
            accentPalette = prefs[Keys.ACCENT_PALETTE]?.let {
                runCatching { AccentPalette.valueOf(it) }.getOrNull()
            } ?: AccentPalette.DYNAMIC,
            useFallbackSource = prefs[Keys.USE_FALLBACK] ?: true,
            selectedLocationId = prefs[Keys.SELECTED_LOCATION_ID] ?: -1L
        )
    }

    suspend fun getSettings(): AppSettings = settingsFlow.first()

    suspend fun setCheckIntervalMinutes(minutes: Int) {
        val safe = if (minutes in setOf(15, 30, 60)) minutes else 30
        context.dataStore.edit { it[Keys.CHECK_INTERVAL] = safe }
    }

    suspend fun setQuietHours(enabled: Boolean, startH: Int, startM: Int, endH: Int, endM: Int) {
        context.dataStore.edit {
            it[Keys.QUIET_ENABLED] = enabled
            it[Keys.QUIET_START_H] = startH.coerceIn(0, 23)
            it[Keys.QUIET_START_M] = startM.coerceIn(0, 59)
            it[Keys.QUIET_END_H] = endH.coerceIn(0, 23)
            it[Keys.QUIET_END_M] = endM.coerceIn(0, 59)
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAccentPalette(palette: AccentPalette) {
        context.dataStore.edit { it[Keys.ACCENT_PALETTE] = palette.name }
    }

    suspend fun setUseFallbackSource(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USE_FALLBACK] = enabled }
    }

    suspend fun setSelectedLocationId(id: Long) {
        context.dataStore.edit { it[Keys.SELECTED_LOCATION_ID] = id }
    }
}

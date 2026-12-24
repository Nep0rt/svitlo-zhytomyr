package ua.zt.svitlo.widget

import android.content.Context

/**
 * Тема оформлення окремого віджета на робочому столі.
 */
enum class WidgetTheme(val label: String) {
    SYSTEM("Системна"),
    LIGHT("Світла"),
    DARK("Темна")
}

/**
 * Індивідуальні налаштування кожного екземпляра віджета.
 */
data class WidgetConfig(
    val locationId: Long = -1L,            // -1 = активна локація в додатку
    val theme: WidgetTheme = WidgetTheme.SYSTEM,
    val transparencyPercent: Int = 10,     // 0% (непрозорий) .. 100% (повністю прозорий)
    val showIntervals: Boolean = true,
    val showUpdatedAt: Boolean = true
)

/**
 * Збереження налаштувань віджетів у SharedPreferences по appWidgetId.
 */
object WidgetPrefs {
    private const val PREFS_NAME = "svitlo_widget_configs"

    fun load(context: Context, appWidgetId: Int): WidgetConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val p = "w_${appWidgetId}_"
        val themeName = prefs.getString("${p}theme", WidgetTheme.SYSTEM.name)
        val theme = runCatching { WidgetTheme.valueOf(themeName ?: "") }.getOrDefault(WidgetTheme.SYSTEM)
        return WidgetConfig(
            locationId = prefs.getLong("${p}loc", -1L),
            theme = theme,
            transparencyPercent = prefs.getInt("${p}alpha", 10).coerceIn(0, 100),
            showIntervals = prefs.getBoolean("${p}intervals", true),
            showUpdatedAt = prefs.getBoolean("${p}updated", true)
        )
    }

    fun save(context: Context, appWidgetId: Int, config: WidgetConfig) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val p = "w_${appWidgetId}_"
        prefs.edit()
            .putLong("${p}loc", config.locationId)
            .putString("${p}theme", config.theme.name)
            .putInt("${p}alpha", config.transparencyPercent.coerceIn(0, 100))
            .putBoolean("${p}intervals", config.showIntervals)
            .putBoolean("${p}updated", config.showUpdatedAt)
            .apply()
    }

    fun delete(context: Context, appWidgetId: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val p = "w_${appWidgetId}_"
        prefs.edit()
            .remove("${p}loc")
            .remove("${p}theme")
            .remove("${p}alpha")
            .remove("${p}intervals")
            .remove("${p}updated")
            .apply()
    }
}

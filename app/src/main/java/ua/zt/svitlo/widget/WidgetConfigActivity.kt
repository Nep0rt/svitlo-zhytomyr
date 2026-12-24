package ua.zt.svitlo.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ua.zt.svitlo.data.model.ThemeMode
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ua.zt.svitlo.SvitloApp
import ua.zt.svitlo.data.local.LocationEntity
import ua.zt.svitlo.data.model.AppSettings
import ua.zt.svitlo.ui.theme.LocalSvitloColors
import ua.zt.svitlo.ui.theme.SvitloTheme
import kotlin.math.roundToInt

/**
 * Екран налаштування віджета (відкривається при додаванні віджета на робочий стіл
 * або при повторному редагуванні вже доданого віджета).
 */
class WidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Якщо користувач закриє екран без збереження — віджет не додасться
        setResult(RESULT_CANCELED)

        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        // Захист експортованої Activity: дозволяємо запуск лише для реального віджета цього застосунку
        val widgetInfo = if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId)
        } else {
            null
        }
        val isOwnWidget = widgetInfo?.provider?.packageName == packageName &&
            widgetInfo.provider.className == SvitloWidgetProvider::class.java.name

        if (!isOwnWidget) {
            finish()
            return
        }

        val app = application as SvitloApp
        val initialConfig = WidgetPrefs.load(this, appWidgetId)

        setContent {
            var appSettings by remember { mutableStateOf(AppSettings()) }
            var locations by remember { mutableStateOf<List<LocationEntity>>(emptyList()) }

            LaunchedEffect(Unit) {
                appSettings = app.repository.settings.getSettings()
                locations = app.repository.getLocations()
            }

            val isDarkApp = when (appSettings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            DisposableEffect(isDarkApp) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDarkApp) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDarkApp) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                )
                onDispose {}
            }

            SvitloTheme(
                themeMode = appSettings.themeMode,
                accentPalette = appSettings.accentPalette
            ) {
                WidgetConfigScreen(
                    initialConfig = initialConfig,
                    locations = locations,
                    onSave = { finalConfig ->
                        WidgetPrefs.save(this@WidgetConfigActivity, appWidgetId, finalConfig)
                        val manager = AppWidgetManager.getInstance(this@WidgetConfigActivity)
                        withContext(Dispatchers.IO) {
                            SvitloWidgetProvider.renderWidgets(app, manager, intArrayOf(appWidgetId))
                        }
                        val resultIntent = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                        setResult(RESULT_OK, resultIntent)
                        finish()
                    }
                )
            }
        }
    }
}

@Composable
private fun WidgetConfigScreen(
    initialConfig: WidgetConfig,
    locations: List<LocationEntity>,
    onSave: suspend (WidgetConfig) -> Unit
) {
    val ext = LocalSvitloColors.current
    val scope = rememberCoroutineScope()

    var selectedLocationId by remember { mutableLongStateOf(initialConfig.locationId) }
    var widgetTheme by remember { mutableStateOf(initialConfig.theme) }
    var transparency by remember { mutableFloatStateOf(initialConfig.transparencyPercent.toFloat()) }
    var showIntervals by remember { mutableStateOf(initialConfig.showIntervals) }
    var showUpdatedAt by remember { mutableStateOf(initialConfig.showUpdatedAt) }

    val previewDark = when (widgetTheme) {
        WidgetTheme.SYSTEM -> isSystemInDarkTheme()
        WidgetTheme.LIGHT -> false
        WidgetTheme.DARK -> true
    }

    val previewLoc = locations.firstOrNull { it.id == selectedLocationId } ?: locations.firstOrNull()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, ext.hairline)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Button(
                        onClick = {
                            scope.launch {
                                onSave(
                                    WidgetConfig(
                                        locationId = selectedLocationId,
                                        theme = widgetTheme,
                                        transparencyPercent = transparency.roundToInt(),
                                        showIntervals = showIntervals,
                                        showUpdatedAt = showUpdatedAt
                                    )
                                )
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Застосувати віджет")
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text(
                    text = "Налаштування віджета",
                    style = MaterialTheme.typography.headlineSmall,
                    color = ext.textPrimary
                )
            }

            // Живе прев'ю віджета поверх імітації шпалер
            item {
                val previewBgAlpha = (100f - transparency) / 100f
                val cardBg = if (previewDark) {
                    Color(0xFF16181D).copy(alpha = previewBgAlpha)
                } else {
                    Color(0xFFFFFFFF).copy(alpha = previewBgAlpha)
                }
                val textMain = if (previewDark) Color(0xFFF2F4F7) else Color(0xFF141518)
                val textSub = if (previewDark) Color(0xFFB6BCC8) else Color(0xFF4B505A)
                val dotOn = if (previewDark) Color(0xFF4CC38A) else Color(0xFF168A5B)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(Color(0xFF28374E), Color(0xFF4A627A), Color(0xFF2E3C4F))
                            )
                        )
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(cardBg)
                            .padding(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(dotOn)
                            )
                            Text(
                                text = previewLoc?.let { "${it.name} · ${it.subqueue}" } ?: "Дім · 1.1",
                                style = MaterialTheme.typography.labelLarge,
                                color = textMain
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Світло є",
                            style = MaterialTheme.typography.labelMedium,
                            color = dotOn
                        )
                        Text(
                            text = "1 год 45 хв",
                            style = MaterialTheme.typography.headlineSmall,
                            color = textMain
                        )
                        Text(
                            text = "до вимкнення о 18:00",
                            style = MaterialTheme.typography.labelMedium,
                            color = textSub
                        )
                        if (showIntervals) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Сьогодні: 08:00–11:30, 18:00–20:00",
                                style = MaterialTheme.typography.labelSmall,
                                color = textSub
                            )
                        }
                        if (showUpdatedAt) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Оновлено 13:00 24.12.2026",
                                style = MaterialTheme.typography.labelSmall,
                                color = textSub.copy(alpha = 0.75f)
                            )
                        }
                    }
                }
            }

            // Вибір локації для віджета
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, ext.hairline)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Локація",
                            style = MaterialTheme.typography.titleSmall,
                            color = ext.textPrimary
                        )

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                val selected = selectedLocationId == -1L
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { selectedLocationId = -1L }
                                ) {
                                    Text(
                                        text = "Активна",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary else ext.textPrimary,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                    )
                                }
                            }
                            items(locations, key = { it.id }) { loc ->
                                val selected = selectedLocationId == loc.id
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { selectedLocationId = loc.id }
                                ) {
                                    Text(
                                        text = "${loc.name} · ${loc.subqueue}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary else ext.textPrimary,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Тема і прозорість
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, ext.hairline)
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = "Стиль віджета",
                            style = MaterialTheme.typography.titleSmall,
                            color = ext.textPrimary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            WidgetTheme.entries.forEachIndexed { idx, mode ->
                                SegmentedButton(
                                    selected = widgetTheme == mode,
                                    onClick = { widgetTheme = mode },
                                    shape = SegmentedButtonDefaults.itemShape(idx, WidgetTheme.entries.size)
                                ) {
                                    Text(
                                        text = mode.label,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        HorizontalDivider(color = ext.hairline)
                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Прозорість фону",
                                style = MaterialTheme.typography.titleSmall,
                                color = ext.textPrimary
                            )
                            Text(
                                text = "${transparency.roundToInt()}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = transparency,
                            onValueChange = { transparency = it },
                            valueRange = 0f..100f,
                            steps = 19
                        )

                        HorizontalDivider(color = ext.hairline)
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showIntervals = !showIntervals }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Показувати інтервали на сьогодні", style = MaterialTheme.typography.bodyMedium, color = ext.textPrimary)
                            Switch(checked = showIntervals, onCheckedChange = { showIntervals = it })
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showUpdatedAt = !showUpdatedAt }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Показувати час оновлення", style = MaterialTheme.typography.bodyMedium, color = ext.textPrimary)
                            Switch(checked = showUpdatedAt, onCheckedChange = { showUpdatedAt = it })
                        }
                    }
                }
            }
        }
    }
}

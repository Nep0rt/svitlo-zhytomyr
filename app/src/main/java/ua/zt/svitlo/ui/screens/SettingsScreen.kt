package ua.zt.svitlo.ui.screens

import android.app.TimePickerDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import ua.zt.svitlo.R
import ua.zt.svitlo.background.AlarmScheduler
import ua.zt.svitlo.background.NotificationHelper
import ua.zt.svitlo.data.model.AccentPalette
import ua.zt.svitlo.data.model.AppSettings
import ua.zt.svitlo.data.model.ThemeMode
import ua.zt.svitlo.ui.theme.LocalSvitloColors
import ua.zt.svitlo.ui.theme.swatchColor
import ua.zt.svitlo.widget.SvitloWidgetProvider

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onSetInterval: (Int) -> Unit,
    onSetQuietHours: (Boolean, Int, Int, Int, Int) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetAccentPalette: (AccentPalette) -> Unit,
    onSetUseFallback: (Boolean) -> Unit,
    onRequestNotificationPermission: () -> Unit
) {
    val context = LocalContext.current
    val ext = LocalSvitloColors.current
    val haptic = LocalHapticFeedback.current

    fun readBatteryIgnored(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    var isIgnoringBatteryOpt by remember { mutableStateOf(readBatteryIgnored()) }
    var hasNotifPerm by remember { mutableStateOf(NotificationHelper.hasNotificationPermission(context)) }
    var canExactAlarms by remember { mutableStateOf(AlarmScheduler.canScheduleExact(context)) }

    // Оновлюємо статуси дозволів автоматично при поверненні з системних налаштувань
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        isIgnoringBatteryOpt = readBatteryIgnored()
        hasNotifPerm = NotificationHelper.hasNotificationPermission(context)
        canExactAlarms = AlarmScheduler.canScheduleExact(context)
    }

    // Системна динамічна палітра доступна з Android 12 (API 31+)
    val supportsDynamicColor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val visiblePalettes = remember(supportsDynamicColor) {
        if (supportsDynamicColor) AccentPalette.entries
        else AccentPalette.entries.filter { it != AccentPalette.DYNAMIC }
    }
    val effectivePalette = if (!supportsDynamicColor && settings.accentPalette == AccentPalette.DYNAMIC) {
        AccentPalette.BLUE
    } else {
        settings.accentPalette
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Text(
                text = "Налаштування",
                style = MaterialTheme.typography.headlineSmall,
                color = ext.textPrimary
            )
        }

        // 1. Оформлення (Тема + Основний колір)
        item {
            SettingsSection(title = "Оформлення") {
                Text(
                    text = "Тема",
                    style = MaterialTheme.typography.titleSmall,
                    color = ext.textPrimary
                )
                Spacer(modifier = Modifier.height(10.dp))
                val themes = listOf(
                    ThemeMode.SYSTEM to "Системна",
                    ThemeMode.LIGHT to "Світла",
                    ThemeMode.DARK to "Темна"
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    themes.forEachIndexed { idx, (mode, label) ->
                        SegmentedButton(
                            selected = settings.themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(idx, themes.size)
                        ) {
                            Text(
                                text = label,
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

                Text(
                    text = "Основний колір",
                    style = MaterialTheme.typography.titleSmall,
                    color = ext.textPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (supportsDynamicColor) {
                        "Виберіть акцент інтерфейсу або залиште системні кольори телефону"
                    } else {
                        "Виберіть основний акцентний колір інтерфейсу"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textMuted
                )
                Spacer(modifier = Modifier.height(12.dp))

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(visiblePalettes) { palette ->
                        val selected = effectivePalette == palette
                        val dotColor = palette.swatchColor(ext.isDark)
                        val checkColor = if (ext.isDark) Color(0xFF0E1116) else Color.White

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSetAccentPalette(palette)
                                }
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                                    .then(
                                        if (selected) {
                                            Modifier.border(2.dp, ext.textPrimary, CircleShape)
                                        } else {
                                            Modifier.border(1.dp, ext.hairline, CircleShape)
                                        }
                                    )
                            ) {
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = checkColor,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = palette.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) ext.textPrimary else ext.textMuted,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = ext.hairline)
                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_widgets),
                            contentDescription = null,
                            tint = ext.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "Віджет на робочий стіл",
                                style = MaterialTheme.typography.titleSmall,
                                color = ext.textPrimary
                            )
                            Text(
                                text = "Прозорість, тема і локація налаштовуються окремо",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.textMuted
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = { requestPinWidgetSafely(context) },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Додати")
                    }
                }
            }
        }

        // 2. Фон і сповіщення
        item {
            SettingsSection(title = "Фон і сповіщення") {
                Text(
                    text = "Інтервал фонової перевірки",
                    style = MaterialTheme.typography.titleSmall,
                    color = ext.textPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Перевіряє оновлення лише за наявності інтернету",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textMuted
                )
                Spacer(modifier = Modifier.height(10.dp))
                val intervals = listOf(15, 30, 60)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    intervals.forEachIndexed { idx, mins ->
                        SegmentedButton(
                            selected = settings.checkIntervalMinutes == mins,
                            onClick = { onSetInterval(mins) },
                            shape = SegmentedButtonDefaults.itemShape(idx, intervals.size)
                        ) {
                            Text(
                                text = "$mins хв",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = ext.hairline)
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Тихі години",
                            style = MaterialTheme.typography.titleSmall,
                            color = ext.textPrimary
                        )
                        Text(
                            text = "Не надсилати сповіщення в обраний час",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textMuted
                        )
                    }
                    Switch(
                        checked = settings.quietHoursEnabled,
                        onCheckedChange = { enabled ->
                            onSetQuietHours(
                                enabled,
                                settings.quietStartHour,
                                settings.quietStartMinute,
                                settings.quietEndHour,
                                settings.quietEndMinute
                            )
                        }
                    )
                }

                if (settings.quietHoursEnabled) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                TimePickerDialog(
                                    context,
                                    { _, h, m ->
                                        onSetQuietHours(
                                            true,
                                            h,
                                            m,
                                            settings.quietEndHour,
                                            settings.quietEndMinute
                                        )
                                    },
                                    settings.quietStartHour,
                                    settings.quietStartMinute,
                                    true
                                ).show()
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("З %02d:%02d".format(settings.quietStartHour, settings.quietStartMinute))
                        }

                        OutlinedButton(
                            onClick = {
                                TimePickerDialog(
                                    context,
                                    { _, h, m ->
                                        onSetQuietHours(
                                            true,
                                            settings.quietStartHour,
                                            settings.quietStartMinute,
                                            h,
                                            m
                                        )
                                    },
                                    settings.quietEndHour,
                                    settings.quietEndMinute,
                                    true
                                ).show()
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("До %02d:%02d".format(settings.quietEndHour, settings.quietEndMinute))
                        }
                    }
                }
            }
        }

        // 3. Джерела даних і стабільна робота у фоні (універсально для всіх оболонок)
        item {
            SettingsSection(title = "Дані та стабільність") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Резервне джерело (GitHub)",
                            style = MaterialTheme.typography.titleSmall,
                            color = ext.textPrimary
                        )
                        Text(
                            text = "Використовувати, якщо ztoe.com.ua тимчасово недоступний",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textMuted
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = settings.useFallbackSource,
                        onCheckedChange = onSetUseFallback
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = ext.hairline)
                Spacer(modifier = Modifier.height(16.dp))

                if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Text(
                        text = "Дозвіл на сповіщення вимкнено — нагадування не надходитимуть",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onRequestNotificationPermission,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Дозволити сповіщення")
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isIgnoringBatteryOpt) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = ext.powerOn,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_battery_alert),
                            contentDescription = null,
                            tint = ext.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = if (isIgnoringBatteryOpt) {
                            "Обмеження батареї вимкнено — фонові перевірки працюватимуть стабільно"
                        } else {
                            "Для вчасних сповіщень вимкніть обмеження батареї в системних налаштуваннях (на частині смартфонів також варто увімкнути «Автозапуск»)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { openAppSettingsSafely(context) },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Налаштування батареї")
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !canExactAlarms) {
                        OutlinedButton(
                            onClick = { openExactAlarmSettingsSafely(context) },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Точні будильники")
                        }
                    }
                }
            }
        }

        // 4. Контактна інформація в самому низу
        item {
            SettingsSection(title = "Контакти") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            val tgIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/Nep0rt"))
                            runCatching { context.startActivity(tgIntent) }
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Send,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "Telegram",
                                style = MaterialTheme.typography.titleSmall,
                                color = ext.textPrimary
                            )
                            Text(
                                text = "@Nep0rt",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Icon(
                        painter = painterResource(R.drawable.ic_open_in_new),
                        contentDescription = "Відкрити Telegram",
                        tint = ext.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        item {
            Text(
                text = "Світло Житомир · v1.1",
                style = MaterialTheme.typography.labelMedium,
                color = ext.textMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            )
        }
    }
}

private fun requestPinWidgetSafely(context: Context) {
    val manager = AppWidgetManager.getInstance(context)
    val provider = ComponentName(context, SvitloWidgetProvider::class.java)
    if (manager.isRequestPinAppWidgetSupported) {
        val requested = runCatching { manager.requestPinAppWidget(provider, null, null) }.getOrDefault(false)
        if (requested) return
    }
    Toast.makeText(
        context,
        "Затисніть вільне місце на робочому столі → Віджети → Світло Житомир",
        Toast.LENGTH_LONG
    ).show()
}

private fun openAppSettingsSafely(context: Context) {
    val detailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
    }
    runCatching { context.startActivity(detailsIntent) }
        .onFailure {
            runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
}

private fun openExactAlarmSettingsSafely(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val exactIntent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
        runCatching { context.startActivity(exactIntent) }
            .onFailure { openAppSettingsSafely(context) }
    } else {
        openAppSettingsSafely(context)
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    val ext = LocalSvitloColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = ext.textSecondary,
            modifier = Modifier.padding(start = 4.dp)
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, ext.hairline)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                content()
            }
        }
    }
}

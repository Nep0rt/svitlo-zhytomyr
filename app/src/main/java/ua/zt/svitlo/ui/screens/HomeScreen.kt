package ua.zt.svitlo.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.delay
import ua.zt.svitlo.R
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ua.zt.svitlo.data.local.LocationEntity
import ua.zt.svitlo.data.model.CityOutages
import ua.zt.svitlo.data.model.NetworkErrorKind
import ua.zt.svitlo.data.model.OutageItem
import ua.zt.svitlo.data.model.OutageKind
import ua.zt.svitlo.data.model.ScheduleSource
import ua.zt.svitlo.data.model.SlotState
import ua.zt.svitlo.data.model.TimeInterval
import ua.zt.svitlo.data.model.UiError
import ua.zt.svitlo.domain.CurrentPowerStatus
import ua.zt.svitlo.domain.ScheduleCalculator
import ua.zt.svitlo.ui.MainUiState
import ua.zt.svitlo.ui.theme.LocalSvitloColors
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private val SmoothEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: MainUiState,
    onRefresh: () -> Unit,
    onSelectLocation: (LocationEntity) -> Unit,
    onAddLocationClick: () -> Unit,
    onLoadOutages: (LocationEntity) -> Unit
) {
    val selectedLocation = uiState.selectedLocation
    val ext = LocalSvitloColors.current
    val context = LocalContext.current
    var showAllSubqueues by remember { mutableStateOf(false) }

    // Автоматично оновлюємо поточний час щохвилини, поки екран видимий (без фонових витрат)
    var now by remember { mutableStateOf(ZonedDateTime.now(ScheduleCalculator.KYIV_ZONE)) }
    LaunchedEffect(Unit) {
        while (true) {
            val current = ZonedDateTime.now(ScheduleCalculator.KYIV_ZONE)
            now = current
            val msToNextMinute = ((60 - current.second) * 1000L - current.nano / 1_000_000L)
                .coerceIn(1_000L, 60_000L)
            delay(msToNextMinute)
        }
    }

    LaunchedEffect(selectedLocation?.id, selectedLocation?.cityName, selectedLocation?.streetFilter) {
        if (selectedLocation != null) {
            onLoadOutages(selectedLocation)
        }
    }

    if (uiState.locations.isEmpty()) {
        EmptyLocationsWelcome(
            hasCachedSchedule = uiState.schedule != null,
            onAddLocationClick = onAddLocationClick,
            onOpenAllSubqueues = { showAllSubqueues = true }
        )
        if (showAllSubqueues) {
            AllSubqueuesSheet(
                snapshot = uiState.schedule,
                savedSubqueues = emptySet(),
                now = now,
                onDismiss = { showAllSubqueues = false }
            )
        }
        return
    }
    val todayStr = ScheduleCalculator.todayDateStr(now)
    val tomorrowStr = ScheduleCalculator.tomorrowDateStr(now)

    val availableDates = remember(uiState.schedule, selectedLocation?.subqueue) {
        val days = uiState.schedule?.days.orEmpty()
        val sq = selectedLocation?.subqueue
        days.keys.filter { date -> sq == null || days[date]?.containsKey(sq) == true }
    }

    var selectedDateIndex by remember(availableDates) {
        val todayIdx = availableDates.indexOf(todayStr).takeIf { it >= 0 } ?: 0
        mutableIntStateOf(todayIdx)
    }
    val activeDate = availableDates.getOrNull(selectedDateIndex) ?: todayStr

    PullToRefreshBox(
        isRefreshing = uiState.isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Заголовок сторінки + перемикач локацій
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "Світло Житомир",
                                style = MaterialTheme.typography.headlineSmall,
                                color = ext.textPrimary
                            )
                            val updatedText = uiState.schedule?.let { snap ->
                                val src = if (snap.source == ScheduleSource.GITHUB_BACKUP) "резерв" else "ztoe.com.ua"
                                "Оновлено ${snap.updatedAt} · $src"
                            } ?: "Графік погодинних відключень"
                            Text(
                                text = updatedText,
                                style = MaterialTheme.typography.labelMedium,
                                color = ext.textMuted
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { showAllSubqueues = true }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_grid),
                                    contentDescription = "Усі 12 підчерг",
                                    tint = ext.textSecondary,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            IconButton(onClick = onRefresh, enabled = !uiState.isRefreshing) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Оновити",
                                    tint = ext.textSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    LocationSwitcherRow(
                        locations = uiState.locations,
                        selectedId = selectedLocation?.id,
                        onSelect = onSelectLocation,
                        onAdd = onAddLocationClick
                    )
                }
            }

            // 2. Спокійний банер відсутності інтернету або серверної помилки
            if (uiState.uiError != null) {
                item {
                    NetworkStatusBanner(
                        error = uiState.uiError,
                        onRetry = onRefresh
                    )
                }
            }

            // 3. Головна картка поточного статусу (Момент №1)
            if (selectedLocation != null) {
                val snapshot = uiState.schedule
                val currentStatus = snapshot?.let {
                    ScheduleCalculator.calculateCurrentStatus(it, selectedLocation.subqueue, now)
                }

                item {
                    StatusHeroCard(
                        location = selectedLocation,
                        status = currentStatus
                    )
                }

                // 4. Перемикач «Сьогодні / Завтра»
                if (availableDates.size > 1) {
                    item {
                        DateSegmentedRow(
                            dates = availableDates,
                            selectedIndex = selectedDateIndex,
                            todayStr = todayStr,
                            tomorrowStr = tomorrowStr,
                            onSelect = { selectedDateIndex = it }
                        )
                    }
                }

                // 5. Інтерактивна 24-годинна шкала та інтервали (Момент №2)
                item {
                    AnimatedContent(
                        targetState = activeDate,
                        transitionSpec = {
                            fadeIn(tween(200, easing = SmoothEase)) togetherWith
                                fadeOut(tween(150, easing = SmoothEase))
                        },
                        label = "day_schedule_switch"
                    ) { dateKey ->
                        val daySlots = snapshot?.days?.get(dateKey)?.get(selectedLocation.subqueue)
                        if (daySlots != null && daySlots.size == 48) {
                            DayScheduleCard(
                                dateLabel = when (dateKey) {
                                    todayStr -> "Сьогодні, ${dateKey.take(5)}"
                                    tomorrowStr -> "Завтра, ${dateKey.take(5)}"
                                    else -> dateKey
                                },
                                slots = daySlots,
                                isToday = dateKey == todayStr,
                                currentMinuteOfDay = now.hour * 60 + now.minute,
                                onShare = {
                                    val shareText = ScheduleCalculator.formatShareText(
                                        subqueue = selectedLocation.subqueue,
                                        dateStr = dateKey,
                                        slots = daySlots,
                                        locationName = selectedLocation.name,
                                        updatedAt = snapshot.updatedAt
                                    )
                                    shareScheduleText(context, shareText)
                                }
                            )
                        } else if (!uiState.isRefreshing) {
                            OneUiSurfaceCard {
                                Text(
                                    text = "Графік для підчерги ${selectedLocation.subqueue} ще не завантажено",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ext.textSecondary
                                )
                            }
                        }
                    }
                }

                // 6. Аварійні та планові роботи
                if (selectedLocation.cityName.isNotBlank()) {
                    item {
                        OutagesCard(
                            cityName = selectedLocation.cityName,
                            streetFilter = selectedLocation.streetFilter,
                            outages = uiState.outages,
                            isLoading = uiState.isLoadingOutages,
                            error = uiState.outagesError
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showAllSubqueues) {
        AllSubqueuesSheet(
            snapshot = uiState.schedule,
            savedSubqueues = remember(uiState.locations) { uiState.locations.map { it.subqueue }.toSet() },
            now = now,
            onDismiss = { showAllSubqueues = false }
        )
    }
}

@Composable
private fun OneUiSurfaceCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val ext = LocalSvitloColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, ext.hairline)
    ) {
        Box(modifier = Modifier.padding(20.dp)) {
            content()
        }
    }
}

@Composable
private fun LocationSwitcherRow(
    locations: List<LocationEntity>,
    selectedId: Long?,
    onSelect: (LocationEntity) -> Unit,
    onAdd: () -> Unit
) {
    val ext = LocalSvitloColors.current
    val haptic = LocalHapticFeedback.current

    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(locations, key = { it.id }) { loc ->
            val selected = loc.id == selectedId
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                border = if (selected) null else BorderStroke(1.dp, ext.hairline),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        if (!selected) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(loc)
                        }
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = loc.name,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else ext.textPrimary
                    )
                    Text(
                        text = loc.subqueue,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                        } else {
                            ext.textMuted
                        }
                    )
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, ext.hairline),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onAdd)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = "Додати локацію",
                        tint = ext.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Додати",
                        style = MaterialTheme.typography.labelLarge,
                        color = ext.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun NetworkStatusBanner(
    error: UiError,
    onRetry: () -> Unit
) {
    val ext = LocalSvitloColors.current
    val iconRes = if (error.kind == NetworkErrorKind.OFFLINE) {
        R.drawable.ic_wifi_off
    } else {
        R.drawable.ic_cloud_off
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, ext.hairline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = ext.textSecondary,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = error.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = ext.textPrimary
                )
                Text(
                    text = error.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textSecondary
                )
            }
            TextButton(
                onClick = onRetry,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text("Повторити")
            }
        }
    }
}

@Composable
private fun StatusHeroCard(
    location: LocationEntity,
    status: CurrentPowerStatus?
) {
    val ext = LocalSvitloColors.current

    val (dotColor, tintColor, stateLabel) = when (status?.state) {
        SlotState.ON -> Triple(ext.powerOn, ext.powerOnTint, "Світло є")
        SlotState.OFF -> Triple(ext.powerOff, ext.powerOffTint, "Відключення")
        SlotState.MAYBE -> Triple(ext.powerMaybe, ext.powerMaybeTint, "Можливе відключення")
        null -> Triple(ext.textMuted, MaterialTheme.colorScheme.surfaceContainer, "Завантаження")
    }

    OneUiSurfaceCard {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Верхній рядок: сигнатурний живий індикатор + підчерга
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = tintColor
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            text = stateLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = dotColor
                        )
                    }
                }

                Text(
                    text = "Підчерга ${location.subqueue}",
                    style = MaterialTheme.typography.labelMedium,
                    color = ext.textMuted
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Головна цифра — зворотний відлік до наступної події
            if (status != null && status.nextChangeTime != null && status.minutesUntilChange != null) {
                val timeFmt = status.nextChangeTime.format(DateTimeFormatter.ofPattern("HH:mm"))
                Text(
                    text = ScheduleCalculator.formatDuration(status.minutesUntilChange),
                    style = MaterialTheme.typography.displaySmall,
                    color = ext.textPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                val caption = if (status.nextState == SlotState.ON) {
                    "до повернення світла о $timeFmt"
                } else {
                    "до вимкнення о $timeFmt"
                }
                Text(
                    text = caption,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ext.textSecondary
                )

                // Лінія прогресу поточного інтервалу
                val progress = status.intervalProgress
                if (progress != null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.coerceIn(0.02f, 1f))
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(dotColor)
                        )
                    }
                }
            } else if (status != null) {
                Text(
                    text = if (status.state == SlotState.ON) "Без вимкнень" else "Уточнюється",
                    style = MaterialTheme.typography.displaySmall,
                    color = ext.textPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (status.state == SlotState.ON) {
                        "Найближчим часом відключень не заплановано"
                    } else {
                        "Час повернення світла уточнюється"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = ext.textSecondary
                )
            } else {
                Text(
                    text = "Отримання графіка",
                    style = MaterialTheme.typography.titleLarge,
                    color = ext.textSecondary
                )
            }
        }
    }
}

@Composable
private fun DateSegmentedRow(
    dates: List<String>,
    selectedIndex: Int,
    todayStr: String,
    tomorrowStr: String,
    onSelect: (Int) -> Unit
) {
    val ext = LocalSvitloColors.current
    val haptic = LocalHapticFeedback.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, ext.hairline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            dates.forEachIndexed { idx, dateStr ->
                val selected = idx == selectedIndex
                val label = when (dateStr) {
                    todayStr -> "Сьогодні · ${dateStr.take(5)}"
                    tomorrowStr -> "Завтра · ${dateStr.take(5)}"
                    else -> dateStr.take(5)
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            if (!selected) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(idx)
                            }
                        },
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    },
                    border = if (selected) BorderStroke(1.dp, ext.hairline) else null
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) ext.textPrimary else ext.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DayScheduleCard(
    dateLabel: String,
    slots: List<SlotState>,
    isToday: Boolean,
    currentMinuteOfDay: Int,
    onShare: () -> Unit
) {
    val ext = LocalSvitloColors.current
    val haptic = LocalHapticFeedback.current
    val intervals = remember(slots) { ScheduleCalculator.slotsToIntervals(slots) }
    val totalOffMin = remember(slots) { ScheduleCalculator.totalOffMinutes(slots) }

    var inspectedSlot by remember(slots) { mutableStateOf<Int?>(null) }

    val colorOn = MaterialTheme.colorScheme.surfaceContainerHigh
    val colorOff = ext.powerOff
    val colorMaybe = ext.powerMaybe
    val markerColor = MaterialTheme.colorScheme.primary

    OneUiSurfaceCard {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Заголовок блоку і підсумок або деталі вибраного слоту
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = dateLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = ext.textPrimary
                )

                val rightLabel = inspectedSlot?.let { idx ->
                    val from = ScheduleCalculator.slotIndexToTime(idx)
                    val to = ScheduleCalculator.slotIndexToTime(idx + 1)
                    val st = when (slots[idx]) {
                        SlotState.ON -> "світло є"
                        SlotState.OFF -> "відключення"
                        SlotState.MAYBE -> "можливе"
                    }
                    "$from–$to · $st"
                } ?: if (totalOffMin > 0) {
                    "Без світла ${ScheduleCalculator.formatDuration(totalOffMin.toLong())}"
                } else {
                    "Без відключень"
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = rightLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (inspectedSlot != null) MaterialTheme.colorScheme.primary else ext.textMuted
                    )
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_share),
                            contentDescription = "Поділитися графіком",
                            tint = ext.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Інтерактивна 24-годинна шкала на Canvas (48 півгодинних сегментів + маркер поточної хвилини)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .pointerInput(slots) {
                        detectTapGestures { offset ->
                            val idx = ((offset.x / size.width) * 48f).toInt().coerceIn(0, 47)
                            inspectedSlot = if (inspectedSlot == idx) null else idx
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                    .pointerInput(slots) {
                        detectHorizontalDragGestures(
                            onDragEnd = { inspectedSlot = null },
                            onDragCancel = { inspectedSlot = null }
                        ) { change, _ ->
                            val idx = ((change.position.x / size.width) * 48f).toInt().coerceIn(0, 47)
                            if (inspectedSlot != idx) {
                                inspectedSlot = idx
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    }
            ) {
                val barTop = 8.dp.toPx()
                val barHeight = 28.dp.toPx()
                val gap = 1.5.dp.toPx()
                val slotWidth = (size.width - gap * 47) / 48f
                val corner = CornerRadius(3.dp.toPx(), 3.dp.toPx())

                for (i in 0 until 48) {
                    val left = i * (slotWidth + gap)
                    val isInspected = inspectedSlot == i
                    val segColor = when (slots[i]) {
                        SlotState.ON -> colorOn
                        SlotState.OFF -> colorOff
                        SlotState.MAYBE -> colorMaybe
                    }
                    val topOffset = if (isInspected) barTop - 4.dp.toPx() else barTop
                    val h = if (isInspected) barHeight + 8.dp.toPx() else barHeight

                    drawRoundRect(
                        color = if (isInspected) markerColor else segColor,
                        topLeft = Offset(left, topOffset),
                        size = Size(slotWidth.coerceAtLeast(1f), h),
                        cornerRadius = corner
                    )
                }

                // Точний маркер поточного часу (вертикальна лінія + крапка зверху)
                if (isToday) {
                    val fraction = (currentMinuteOfDay / 1440f).coerceIn(0f, 1f)
                    val x = fraction * size.width
                    drawLine(
                        color = markerColor,
                        start = Offset(x, 2.dp.toPx()),
                        end = Offset(x, size.height - 2.dp.toPx()),
                        strokeWidth = 2.dp.toPx()
                    )
                    drawCircle(
                        color = markerColor,
                        radius = 3.dp.toPx(),
                        center = Offset(x, 3.dp.toPx())
                    )
                }
            }

            // Підписи годин 00 .. 24
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                listOf("00", "04", "08", "12", "16", "20", "24").forEach { hourMark ->
                    Text(
                        text = hourMark,
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.textMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = ext.hairline)
            Spacer(modifier = Modifier.height(12.dp))

            // Табличний список інтервалів відключень
            if (intervals.isEmpty()) {
                Text(
                    text = "На цю добу відключень не заплановано",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ext.textSecondary
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    intervals.forEach { interval ->
                        IntervalRow(interval = interval)
                    }
                }
            }
        }
    }
}

@Composable
private fun IntervalRow(interval: TimeInterval) {
    val ext = LocalSvitloColors.current
    val dotColor = if (interval.isMaybe) ext.powerMaybe else ext.powerOff
    val durationMin = remember(interval) { intervalDurationMinutes(interval) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = "${interval.start} – ${interval.end}",
                style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                color = ext.textPrimary
            )
            if (interval.isMaybe) {
                Text(
                    text = "можливе",
                    style = MaterialTheme.typography.labelMedium,
                    color = ext.textMuted
                )
            }
        }

        if (durationMin > 0) {
            Text(
                text = ScheduleCalculator.formatDuration(durationMin.toLong()),
                style = MaterialTheme.typography.labelMedium,
                color = ext.textMuted
            )
        }
    }
}

private fun intervalDurationMinutes(interval: TimeInterval): Int {
    fun toMin(hhmm: String): Int {
        val parts = hhmm.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: return 0
        val m = parts.getOrNull(1)?.toIntOrNull() ?: return 0
        return h * 60 + m
    }
    return (toMin(interval.end) - toMin(interval.start)).coerceAtLeast(0)
}

@Composable
private fun OutagesCard(
    cityName: String,
    streetFilter: String,
    outages: CityOutages?,
    isLoading: Boolean,
    error: String?
) {
    val ext = LocalSvitloColors.current
    var expanded by remember { mutableStateOf(false) }

    OneUiSurfaceCard {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Аварійні та планові роботи",
                        style = MaterialTheme.typography.titleMedium,
                        color = ext.textPrimary
                    )
                    Text(
                        text = outages?.foundCity ?: cityName,
                        style = MaterialTheme.typography.labelMedium,
                        color = ext.textMuted
                    )
                }
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            when {
                error != null -> {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary
                    )
                }
                outages == null -> {
                    Text(
                        text = "Перевірка даних по місту",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textMuted
                    )
                }
                outages.foundCity == null -> {
                    Text(
                        text = "Населений пункт «$cityName» не знайдено в базі робіт",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary
                    )
                }
                else -> {
                    // Компактний рядок лічильників
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutageMetricBox(
                            label = "Аварійні",
                            count = outages.accidents.size,
                            modifier = Modifier.weight(1f)
                        )
                        OutageMetricBox(
                            label = "Планові",
                            count = outages.planned.size,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (outages.streetMatches.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            color = ext.powerOffTint,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Збіги по вулиці «$streetFilter»",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ext.powerOff
                                )
                                outages.streetMatches.forEach { item ->
                                    OutageItemRow(item)
                                }
                            }
                        }
                    }

                    val total = outages.accidents.size + outages.planned.size
                    if (total > 0) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { expanded = !expanded }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (expanded) "Сховати список по місту" else "Переглянути всі роботи ($total)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Icon(
                                painter = painterResource(
                                    if (expanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more
                                ),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        AnimatedVisibility(
                            visible = expanded,
                            enter = expandVertically(tween(220, easing = SmoothEase)) + fadeIn(tween(180)),
                            exit = shrinkVertically(tween(180, easing = SmoothEase)) + fadeOut(tween(140))
                        ) {
                            Column(
                                modifier = Modifier.padding(top = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                (outages.accidents + outages.planned).take(25).forEach { item ->
                                    OutageItemRow(item)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OutageMetricBox(
    label: String,
    count: Int,
    modifier: Modifier = Modifier
) {
    val ext = LocalSvitloColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum"
                ),
                color = ext.textPrimary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = ext.textMuted
            )
        }
    }
}

@Composable
private fun OutageItemRow(item: OutageItem) {
    val ext = LocalSvitloColors.current
    val badge = if (item.kind == OutageKind.ACCIDENT) "Аварійне" else "Планове"
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = "${item.street}" + if (item.buildings.isNotBlank()) ", буд. ${item.buildings}" else "",
            style = MaterialTheme.typography.bodyMedium,
            color = ext.textPrimary
        )
        Text(
            text = "$badge · ${item.start} – ${item.end}" + if (item.comment.isNotBlank()) " · ${item.comment}" else "",
            style = MaterialTheme.typography.bodySmall,
            color = ext.textMuted
        )
    }
}

@Composable
private fun EmptyLocationsWelcome(
    hasCachedSchedule: Boolean,
    onAddLocationClick: () -> Unit,
    onOpenAllSubqueues: () -> Unit
) {
    val ext = LocalSvitloColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(R.drawable.ic_bolt),
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = "Світло Житомир",
            style = MaterialTheme.typography.headlineSmall,
            color = ext.textPrimary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Додайте свою підчергу або знайдіть її за адресою, щоб стежити за графіком і отримувати нагадування",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = ext.textSecondary
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onAddLocationClick,
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp)
        ) {
            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Додати локацію")
        }
        if (hasCachedSchedule) {
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(onClick = onOpenAllSubqueues) {
                Text("Переглянути всі 12 підчерг")
            }
        }
    }
}

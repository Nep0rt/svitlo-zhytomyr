package ua.zt.svitlo.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ua.zt.svitlo.R
import ua.zt.svitlo.data.model.ALL_SUBQUEUES
import ua.zt.svitlo.data.model.ScheduleSnapshot
import ua.zt.svitlo.data.model.SlotState
import ua.zt.svitlo.domain.ScheduleCalculator
import ua.zt.svitlo.ui.theme.LocalSvitloColors
import java.time.ZonedDateTime

/**
 * Шторка швидкого офлайн-перегляду всіх 12 підчерг із локального кешу.
 * Дозволяє миттєво глянути будь-яку чергу (без інтернету і без додавання в локації)
 * та поділитися її графіком в 1 клік.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllSubqueuesSheet(
    snapshot: ScheduleSnapshot?,
    savedSubqueues: Set<String>,
    now: ZonedDateTime,
    onDismiss: () -> Unit
) {
    val ext = LocalSvitloColors.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val todayStr = ScheduleCalculator.todayDateStr(now)
    val tomorrowStr = ScheduleCalculator.tomorrowDateStr(now)
    val dates = remember(snapshot) { snapshot?.days?.keys?.toList().orEmpty() }

    var selectedDateIdx by remember(dates) {
        mutableIntStateOf(dates.indexOf(todayStr).takeIf { it >= 0 } ?: 0)
    }
    val activeDate = dates.getOrNull(selectedDateIdx) ?: todayStr
    val dayMap = snapshot?.days?.get(activeDate).orEmpty()
    val currentMinuteOfDay = now.hour * 60 + now.minute
    val currentSlotIdx = (currentMinuteOfDay / 30).coerceIn(0, 47)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Усі 12 підчерг",
                    style = MaterialTheme.typography.titleLarge,
                    color = ext.textPrimary
                )
                val subtitle = snapshot?.let {
                    "Збережено офлайн · оновлено ${it.updatedAt}"
                } ?: "Дані ще не завантажені"
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = ext.textMuted
                )
            }

            if (dates.size > 1) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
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
                            val selected = idx == selectedDateIdx
                            val label = when (dateStr) {
                                todayStr -> "Сьогодні · ${dateStr.take(5)}"
                                tomorrowStr -> "Завтра · ${dateStr.take(5)}"
                                else -> dateStr.take(5)
                            }
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { selectedDateIdx = idx },
                                shape = RoundedCornerShape(10.dp),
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
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (dayMap.isEmpty()) {
                Text(
                    text = "Немає збережених даних для відображення. Підключіться до інтернету для першого завантаження.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ext.textSecondary,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(ALL_SUBQUEUES, key = { it }) { sq ->
                        val slots = dayMap[sq] ?: return@items
                        val isSaved = sq in savedSubqueues
                        val currentState = if (activeDate == todayStr && slots.size == 48) {
                            slots[currentSlotIdx]
                        } else {
                            null
                        }
                        SubqueueOverviewCard(
                            subqueue = sq,
                            slots = slots,
                            isSavedLocation = isSaved,
                            currentStateNow = currentState,
                            isToday = activeDate == todayStr,
                            currentMinuteOfDay = currentMinuteOfDay,
                            onShare = {
                                val text = ScheduleCalculator.formatShareText(
                                    subqueue = sq,
                                    dateStr = activeDate,
                                    slots = slots,
                                    updatedAt = snapshot?.updatedAt
                                )
                                shareScheduleText(context, text)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SubqueueOverviewCard(
    subqueue: String,
    slots: List<SlotState>,
    isSavedLocation: Boolean,
    currentStateNow: SlotState?,
    isToday: Boolean,
    currentMinuteOfDay: Int,
    onShare: () -> Unit
) {
    val ext = LocalSvitloColors.current
    val intervals = remember(slots) { ScheduleCalculator.slotsToIntervals(slots) }
    val totalOffMin = remember(slots) { ScheduleCalculator.totalOffMinutes(slots) }

    val colorOn = MaterialTheme.colorScheme.surfaceContainerHigh
    val colorOff = ext.powerOff
    val colorMaybe = ext.powerMaybe
    val markerColor = MaterialTheme.colorScheme.primary

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (isSavedLocation) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else ext.hairline
        )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (currentStateNow != null) {
                        val dotColor = when (currentStateNow) {
                            SlotState.ON -> ext.powerOn
                            SlotState.OFF -> ext.powerOff
                            SlotState.MAYBE -> ext.powerMaybe
                        }
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                    }
                    Text(
                        text = "Підчерга $subqueue",
                        style = MaterialTheme.typography.titleSmall,
                        color = ext.textPrimary
                    )
                    if (isSavedLocation) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "ваша",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (totalOffMin > 0) {
                            ScheduleCalculator.formatDuration(totalOffMin.toLong())
                        } else {
                            "0 год"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = ext.textMuted
                    )
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_share),
                            contentDescription = "Поділитися графіком $subqueue",
                            tint = ext.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Міні-шкала 24 годин
            if (slots.size == 48) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                ) {
                    val gap = 1.dp.toPx()
                    val slotW = (size.width - gap * 47) / 48f
                    val radius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    for (i in 0 until 48) {
                        val c = when (slots[i]) {
                            SlotState.ON -> colorOn
                            SlotState.OFF -> colorOff
                            SlotState.MAYBE -> colorMaybe
                        }
                        drawRoundRect(
                            color = c,
                            topLeft = Offset(i * (slotW + gap), 2.dp.toPx()),
                            size = Size(slotW.coerceAtLeast(1f), 8.dp.toPx()),
                            cornerRadius = radius
                        )
                    }
                    if (isToday) {
                        val x = (currentMinuteOfDay / 1440f).coerceIn(0f, 1f) * size.width
                        drawLine(
                            color = markerColor,
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = 2.dp.toPx()
                        )
                    }
                }
            }

            val summary = if (intervals.isEmpty()) {
                "Відключень не заплановано"
            } else {
                intervals.joinToString(" · ") { "${it.start}–${it.end}" }
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = ext.textSecondary
            )
        }
    }
}

/**
 * Відкриває стандартне системне меню «Поділитися» для тексту графіка.
 */
fun shareScheduleText(context: Context, text: String) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    val chooser = Intent.createChooser(sendIntent, "Поділитися графіком")
    runCatching { context.startActivity(chooser) }
}

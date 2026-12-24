package ua.zt.svitlo.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Search
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import ua.zt.svitlo.R
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ua.zt.svitlo.data.local.LocationEntity
import ua.zt.svitlo.data.model.ALL_SUBQUEUES
import ua.zt.svitlo.data.model.AddressQueueResult
import ua.zt.svitlo.data.remote.ZtoeAddressLookup
import ua.zt.svitlo.ui.AddressLookupUiState
import ua.zt.svitlo.ui.theme.LocalSvitloColors

@Composable
fun LocationsScreen(
    locations: List<LocationEntity>,
    onAddClick: () -> Unit,
    onEditClick: (LocationEntity) -> Unit,
    onDeleteClick: (LocationEntity) -> Unit,
    onToggleNotifications: (LocationEntity, Boolean) -> Unit
) {
    val ext = LocalSvitloColors.current
    var pendingDelete by remember { mutableStateOf<LocationEntity?>(null) }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddClick,
                shape = RoundedCornerShape(16.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "Додати локацію", modifier = Modifier.size(22.dp))
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Локації",
                        style = MaterialTheme.typography.headlineSmall,
                        color = ext.textPrimary
                    )
                    Text(
                        text = "Окремі сповіщення та перевірка аварій для кожної адреси",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textMuted
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
            }

            if (locations.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, ext.hairline)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Outlined.LocationOn,
                                contentDescription = null,
                                tint = ext.textMuted,
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = "Список локацій порожній",
                                style = MaterialTheme.typography.titleMedium,
                                color = ext.textPrimary
                            )
                            Text(
                                text = "Натисніть «+», щоб додати дім, гуртожиток або іншу адресу",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.textSecondary
                            )
                        }
                    }
                }
            }

            items(locations, key = { it.id }) { loc ->
                LocationCard(
                    location = loc,
                    onEdit = { onEditClick(loc) },
                    onDelete = { pendingDelete = loc },
                    onToggleNotifications = { enabled -> onToggleNotifications(loc, enabled) }
                )
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }

    if (pendingDelete != null) {
        val target = pendingDelete!!
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            shape = RoundedCornerShape(24.dp),
            title = { Text("Видалити локацію") },
            text = { Text("Локацію «${target.name}» (підчерга ${target.subqueue}) буде видалено.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteClick(target)
                        pendingDelete = null
                    }
                ) {
                    Text("Видалити", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Скасувати")
                }
            }
        )
    }
}

@Composable
private fun LocationCard(
    location: LocationEntity,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleNotifications: (Boolean) -> Unit
) {
    val ext = LocalSvitloColors.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, ext.hairline)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = location.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = ext.textPrimary
                    )
                    val meta = buildList {
                        add("Підчерга ${location.subqueue}")
                        if (location.cityName.isNotBlank()) add(location.cityName)
                        if (location.streetFilter.isNotBlank()) add(location.streetFilter)
                    }.joinToString(" · ")
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary
                    )
                }

                Switch(
                    checked = location.notificationsEnabled,
                    onCheckedChange = onToggleNotifications
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            val notifSummary = if (!location.notificationsEnabled) {
                "Сповіщення вимкнено"
            } else {
                buildList {
                    if (location.notifyOnScheduleChange) add("зміни графіка")
                    if (location.notifyOnTomorrowAvailable) add("графік на завтра")
                    if (location.remindBeforeOffMinutes > 0) add("за ${location.remindBeforeOffMinutes} хв до вимк.")
                    if (location.notifyOnPowerReturn) add("повернення світла")
                    if (location.notifyOnStreetOutages && location.streetFilter.isNotBlank()) add("аварії на вулиці")
                }.joinToString(", ").ifEmpty { "Сповіщення активні" }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    painter = painterResource(
                        if (location.notificationsEnabled) {
                            R.drawable.ic_notifications_on
                        } else {
                            R.drawable.ic_notifications_off
                        }
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = ext.textMuted
                )
                Text(
                    text = notifSummary,
                    style = MaterialTheme.typography.labelMedium,
                    color = ext.textMuted,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = ext.hairline)
            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onEdit) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Редагувати")
                }
                TextButton(onClick = onDelete) {
                    Icon(
                        Icons.Outlined.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Видалити", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

/**
 * Нижня шторка (ModalBottomSheet) для створення/редагування локації.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LocationEditorDialog(
    initial: LocationEntity?,
    addressLookupState: AddressLookupUiState,
    onStartAddressLookup: (String) -> Unit,
    onSelectSettlement: (Pair<String, String>) -> Unit,
    onSelectStreet: (Pair<String, String>) -> Unit,
    onDismiss: () -> Unit,
    onSave: (LocationEntity) -> Unit
) {
    val ext = LocalSvitloColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var name by remember(initial) { mutableStateOf(initial?.name ?: "") }
    var subqueue by remember(initial) { mutableStateOf(initial?.subqueue ?: "1.1") }
    var cityName by remember(initial) { mutableStateOf(initial?.cityName ?: "Житомир") }
    var streetFilter by remember(initial) { mutableStateOf(initial?.streetFilter ?: "") }

    var notificationsEnabled by remember(initial) { mutableStateOf(initial?.notificationsEnabled ?: true) }
    var notifyOnChange by remember(initial) { mutableStateOf(initial?.notifyOnScheduleChange ?: true) }
    var notifyOnTomorrow by remember(initial) { mutableStateOf(initial?.notifyOnTomorrowAvailable ?: true) }
    var remindBeforeOff by remember(initial) { mutableIntStateOf(initial?.remindBeforeOffMinutes ?: 30) }
    var notifyOnReturn by remember(initial) { mutableStateOf(initial?.notifyOnPowerReturn ?: true) }
    var notifyOnStreetOutages by remember(initial) { mutableStateOf(initial?.notifyOnStreetOutages ?: false) }

    var showAddressSearch by remember { mutableStateOf(false) }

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
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (initial == null) "Нова локація" else "Редагування локації",
                style = MaterialTheme.typography.titleLarge,
                color = ext.textPrimary
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Назва (Дім, Гуртожиток)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Підчерга ГПВ",
                    style = MaterialTheme.typography.titleSmall,
                    color = ext.textPrimary
                )
                OutlinedButton(
                    onClick = {
                        onStartAddressLookup("7")
                        showAddressSearch = true
                    },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Знайти за адресою")
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ALL_SUBQUEUES.forEach { sq ->
                    FilterChip(
                        selected = subqueue == sq,
                        onClick = { subqueue = sq },
                        label = { Text(sq) },
                        shape = RoundedCornerShape(10.dp)
                    )
                }
            }

            OutlinedTextField(
                value = cityName,
                onValueChange = { cityName = it },
                label = { Text("Місто або село (для аварій)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = streetFilter,
                onValueChange = { streetFilter = it },
                label = { Text("Вулиця (необов’язково)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider(color = ext.hairline)

            Text(
                text = "Сповіщення для цієї локації",
                style = MaterialTheme.typography.titleSmall,
                color = ext.textPrimary
            )

            SwitchRow(
                title = "Отримувати сповіщення",
                checked = notificationsEnabled,
                onCheckedChange = { notificationsEnabled = it }
            )

            if (notificationsEnabled) {
                SwitchRow(
                    title = "Зміна графіка",
                    checked = notifyOnChange,
                    onCheckedChange = { notifyOnChange = it }
                )
                SwitchRow(
                    title = "Поява графіка на завтра",
                    checked = notifyOnTomorrow,
                    onCheckedChange = { notifyOnTomorrow = it }
                )

                Text(
                    text = "Нагадати перед вимкненням",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ext.textPrimary
                )
                val options = listOf(0 to "Вимк.", 15 to "15 хв", 30 to "30 хв", 60 to "60 хв")
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    options.forEachIndexed { idx, (mins, label) ->
                        SegmentedButton(
                            selected = remindBeforeOff == mins,
                            onClick = { remindBeforeOff = mins },
                            shape = SegmentedButtonDefaults.itemShape(idx, options.size)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                SwitchRow(
                    title = "Повернення світла",
                    checked = notifyOnReturn,
                    onCheckedChange = { notifyOnReturn = it }
                )

                val canWatchStreet = cityName.isNotBlank() && streetFilter.isNotBlank()
                SwitchRow(
                    title = "Аварії та планові роботи на вулиці",
                    checked = notifyOnStreetOutages && canWatchStreet,
                    onCheckedChange = { if (canWatchStreet) notifyOnStreetOutages = it }
                )
                if (!canWatchStreet) {
                    Text(
                        text = "Вкажіть місто та вулицю вище, щоб отримувати сповіщення про аварії",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.textMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Скасувати")
                }
                Button(
                    onClick = {
                        val cleanName = name.trim().ifEmpty { "Підчерга $subqueue" }
                        onSave(
                            LocationEntity(
                                id = initial?.id ?: 0L,
                                name = cleanName,
                                subqueue = subqueue,
                                cityName = cityName.trim(),
                                streetFilter = streetFilter.trim(),
                                notificationsEnabled = notificationsEnabled,
                                notifyOnScheduleChange = notifyOnChange,
                                notifyOnTomorrowAvailable = notifyOnTomorrow,
                                remindBeforeOffMinutes = remindBeforeOff,
                                notifyOnPowerReturn = notifyOnReturn,
                                notifyOnStreetOutages = notifyOnStreetOutages && cityName.isNotBlank() && streetFilter.isNotBlank(),
                                sortOrder = initial?.sortOrder ?: 0
                            )
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Зберегти")
                }
            }
        }
    }

    if (showAddressSearch) {
        AddressLookupDialog(
            state = addressLookupState,
            onSelectRem = { onStartAddressLookup(it) },
            onSelectSettlement = onSelectSettlement,
            onSelectStreet = onSelectStreet,
            onPickResult = { result ->
                if (result.subqueue != null) {
                    subqueue = result.subqueue
                }
                cityName = result.settlement
                    .replace(Regex("^(місто|село|смт|селище)\\s+", RegexOption.IGNORE_CASE), "")
                    .trim()
                streetFilter = result.street
                    .replace(Regex("^(вул\\.|пров\\.|просп\\.|пл\\.|б-р)\\s*", RegexOption.IGNORE_CASE), "")
                    .trim()
                if (name.isBlank()) {
                    name = streetFilter.ifBlank { cityName }
                }
                showAddressSearch = false
            },
            onDismiss = { showAddressSearch = false }
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val ext = LocalSvitloColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyMedium, color = ext.textPrimary, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddressLookupDialog(
    state: AddressLookupUiState,
    onSelectRem: (String) -> Unit,
    onSelectSettlement: (Pair<String, String>) -> Unit,
    onSelectStreet: (Pair<String, String>) -> Unit,
    onPickResult: (AddressQueueResult) -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalSvitloColors.current
    var remExpanded by remember { mutableStateOf(false) }
    var settlementQuery by remember(state.selectedRemId) { mutableStateOf("") }
    var streetQuery by remember(state.selectedSettlement) { mutableStateOf("") }

    val selectedRemName = ZtoeAddressLookup.REMS.firstOrNull { it.first == state.selectedRemId }?.second
        ?: "Житомирський"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Пошук підчерги за адресою",
                style = MaterialTheme.typography.titleLarge,
                color = ext.textPrimary
            )

            ExposedDropdownMenuBox(
                expanded = remExpanded,
                onExpandedChange = { remExpanded = it }
            ) {
                OutlinedTextField(
                    value = selectedRemName,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("РЕМ") },
                    shape = RoundedCornerShape(12.dp),
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = remExpanded) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                )
                ExposedDropdownMenu(
                    expanded = remExpanded,
                    onDismissRequest = { remExpanded = false }
                ) {
                    ZtoeAddressLookup.REMS.forEach { (id, title) ->
                        DropdownMenuItem(
                            text = { Text(title) },
                            onClick = {
                                remExpanded = false
                                onSelectRem(id)
                            }
                        )
                    }
                }
            }

            if (state.isLoading) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                }
            }

            if (state.error != null) {
                Text(
                    text = state.error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (state.selectedSettlement == null && state.settlements.isNotEmpty()) {
                OutlinedTextField(
                    value = settlementQuery,
                    onValueChange = { settlementQuery = it },
                    label = { Text("Пошук населеного пункту") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                val filtered = remember(state.settlements, settlementQuery) {
                    val q = settlementQuery.trim().lowercase()
                    if (q.isEmpty()) state.settlements.take(40)
                    else state.settlements.filter { it.second.lowercase().contains(q) }.take(40)
                }
                LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                    items(filtered, key = { it.first }) { item ->
                        Text(
                            text = item.second,
                            style = MaterialTheme.typography.bodyMedium,
                            color = ext.textPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectSettlement(item) }
                                .padding(vertical = 12.dp, horizontal = 4.dp)
                        )
                        HorizontalDivider(color = ext.hairline)
                    }
                }
            }

            if (state.selectedSettlement != null && state.selectedStreet == null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.selectedSettlement.second,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    TextButton(onClick = { onSelectRem(state.selectedRemId) }) {
                        Text("Змінити")
                    }
                }
                if (state.streets.isNotEmpty()) {
                    OutlinedTextField(
                        value = streetQuery,
                        onValueChange = { streetQuery = it },
                        label = { Text("Пошук вулиці") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    val filteredStreets = remember(state.streets, streetQuery) {
                        val q = streetQuery.trim().lowercase()
                        if (q.isEmpty()) state.streets.take(40)
                        else state.streets.filter { it.second.lowercase().contains(q) }.take(40)
                    }
                    LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                        items(filteredStreets, key = { it.first }) { item ->
                            Text(
                                text = item.second,
                                style = MaterialTheme.typography.bodyMedium,
                                color = ext.textPrimary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectStreet(item) }
                                    .padding(vertical = 12.dp, horizontal = 4.dp)
                            )
                            HorizontalDivider(color = ext.hairline)
                        }
                    }
                }
            }

            if (state.selectedStreet != null && !state.isLoading) {
                Text(
                    text = "${state.selectedSettlement?.second}, ${state.selectedStreet.second}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                if (state.results.isEmpty()) {
                    Text(
                        text = "Записів не знайдено. Спробуйте іншу вулицю",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(state.results) { row ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, ext.hairline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable(enabled = row.subqueue != null) {
                                        onPickResult(row)
                                    }
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = if (row.subqueue != null) {
                                            "Підчерга ${row.subqueue}"
                                        } else {
                                            "Не вимикається (${row.rawSubqueue})"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ext.textPrimary
                                    )
                                    if (row.buildings.isNotBlank()) {
                                        Text(
                                            text = "Будинки: ${row.buildings}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ext.textSecondary
                                        )
                                    }
                                    if (row.note.isNotBlank()) {
                                        Text(
                                            text = row.note,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = ext.textMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

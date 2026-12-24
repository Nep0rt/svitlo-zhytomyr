package ua.zt.svitlo

import android.Manifest
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ua.zt.svitlo.background.NotificationHelper
import ua.zt.svitlo.data.local.LocationEntity
import ua.zt.svitlo.data.model.ThemeMode
import ua.zt.svitlo.ui.MainViewModel
import ua.zt.svitlo.ui.screens.HomeScreen
import ua.zt.svitlo.ui.screens.LocationEditorDialog
import ua.zt.svitlo.ui.screens.LocationsScreen
import ua.zt.svitlo.ui.screens.SettingsScreen
import ua.zt.svitlo.ui.theme.LocalSvitloColors
import ua.zt.svitlo.ui.theme.SvitloTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SvitloRootApp(
                onUpdateSystemBars = { isDark ->
                    enableEdgeToEdge(
                        statusBarStyle = if (isDark) {
                            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                        },
                        navigationBarStyle = if (isDark) {
                            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                        }
                    )
                }
            )
        }
    }
}

@Composable
private fun SvitloRootApp(
    onUpdateSystemBars: (Boolean) -> Unit,
    vm: MainViewModel = viewModel()
) {
    val uiState by vm.uiState.collectAsStateWithLifecycle()
    val addressState by vm.addressLookup.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var editingLocation by remember { mutableStateOf<LocationEntity?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Дозвіл оброблено системою */ }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !NotificationHelper.hasNotificationPermission(context)
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val isDarkTheme = when (uiState.settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    // Синхронізуємо колір іконок статус-бару та навігації на всіх оболонках (HyperOS, Pixel, Samsung тощо)
    DisposableEffect(isDarkTheme) {
        onUpdateSystemBars(isDarkTheme)
        onDispose {}
    }

    SvitloTheme(
        themeMode = uiState.settings.themeMode,
        accentPalette = uiState.settings.accentPalette
    ) {
        val ext = LocalSvitloColors.current

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                Column {
                    HorizontalDivider(color = ext.hairline)
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 0.dp
                    ) {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.ic_bolt),
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp)
                                )
                            },
                            label = { Text("Графік", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = {
                                Icon(
                                    imageVector = Icons.Outlined.LocationOn,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp)
                                )
                            },
                            label = { Text("Локації", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = {
                                Icon(
                                    imageVector = Icons.Outlined.Settings,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp)
                                )
                            },
                            label = { Text("Налаштування", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (selectedTab) {
                    0 -> HomeScreen(
                        uiState = uiState,
                        onRefresh = { vm.refreshSchedule() },
                        onSelectLocation = { vm.selectLocation(it) },
                        onAddLocationClick = {
                            editingLocation = null
                            showEditor = true
                        },
                        onLoadOutages = { vm.loadOutagesForLocation(it) }
                    )
                    1 -> LocationsScreen(
                        locations = uiState.locations,
                        onAddClick = {
                            editingLocation = null
                            showEditor = true
                        },
                        onEditClick = { loc ->
                            editingLocation = loc
                            showEditor = true
                        },
                        onDeleteClick = { vm.deleteLocation(it) },
                        onToggleNotifications = { loc, enabled ->
                            vm.toggleLocationNotifications(loc, enabled)
                        }
                    )
                    2 -> SettingsScreen(
                        settings = uiState.settings,
                        onSetInterval = { vm.setCheckIntervalMinutes(it) },
                        onSetQuietHours = { enabled, sh, sm, eh, em ->
                            vm.setQuietHours(enabled, sh, sm, eh, em)
                        },
                        onSetThemeMode = { vm.setThemeMode(it) },
                        onSetAccentPalette = { vm.setAccentPalette(it) },
                        onSetUseFallback = { vm.setUseFallbackSource(it) },
                        onRequestNotificationPermission = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    )
                }
            }
        }

        if (showEditor) {
            LocationEditorDialog(
                initial = editingLocation,
                addressLookupState = addressState,
                onStartAddressLookup = { vm.startAddressLookup(it) },
                onSelectSettlement = { vm.selectSettlement(it) },
                onSelectStreet = { vm.selectStreet(it) },
                onDismiss = { showEditor = false },
                onSave = { loc ->
                    vm.saveLocation(loc)
                    showEditor = false
                }
            )
        }
    }
}

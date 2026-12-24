package ua.zt.svitlo.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ua.zt.svitlo.SvitloApp
import ua.zt.svitlo.background.AlarmScheduler
import ua.zt.svitlo.background.ScheduleCheckWorker
import ua.zt.svitlo.data.local.LocationEntity
import ua.zt.svitlo.data.model.AccentPalette
import ua.zt.svitlo.data.model.AddressQueueResult
import ua.zt.svitlo.data.model.AppSettings
import ua.zt.svitlo.data.model.CityOutages
import ua.zt.svitlo.data.model.NetworkErrorKind
import ua.zt.svitlo.data.model.ScheduleSnapshot
import ua.zt.svitlo.data.model.ThemeMode
import ua.zt.svitlo.data.model.UiError
import ua.zt.svitlo.util.NetworkErrorMapper
import ua.zt.svitlo.widget.SvitloWidgetProvider

/**
 * Стан інтерактивного пошуку підчерги за адресою на ztoe.com.ua.
 */
data class AddressLookupUiState(
    val selectedRemId: String = "7", // Житомирський РЕМ за замовчуванням
    val settlements: List<Pair<String, String>> = emptyList(),
    val selectedSettlement: Pair<String, String>? = null,
    val streets: List<Pair<String, String>> = emptyList(),
    val selectedStreet: Pair<String, String>? = null,
    val results: List<AddressQueueResult> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
)

/**
 * Загальний стан головного інтерфейсу застосунку.
 */
data class MainUiState(
    val locations: List<LocationEntity> = emptyList(),
    val selectedLocation: LocationEntity? = null,
    val schedule: ScheduleSnapshot? = null,
    val settings: AppSettings = AppSettings(),
    val isRefreshing: Boolean = false,
    val uiError: UiError? = null,
    val outages: CityOutages? = null,
    val isLoadingOutages: Boolean = false,
    val outagesError: String? = null
)

private data class TransientUiState(
    val isRefreshing: Boolean = false,
    val uiError: UiError? = null,
    val outages: CityOutages? = null,
    val isLoadingOutages: Boolean = false,
    val outagesError: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SvitloApp
    private val repo = app.repository

    private val transient = MutableStateFlow(TransientUiState())
    private val _addressLookup = MutableStateFlow(AddressLookupUiState())
    val addressLookup: StateFlow<AddressLookupUiState> = _addressLookup.asStateFlow()

    val uiState: StateFlow<MainUiState> = combine(
        repo.locationsFlow,
        repo.cachedScheduleFlow,
        repo.settings.settingsFlow,
        transient
    ) { locations, schedule, settings, trans ->
        val selected = locations.firstOrNull { it.id == settings.selectedLocationId }
            ?: locations.firstOrNull()
        MainUiState(
            locations = locations,
            selectedLocation = selected,
            schedule = schedule,
            settings = settings,
            isRefreshing = trans.isRefreshing,
            uiError = trans.uiError,
            outages = trans.outages,
            isLoadingOutages = trans.isLoadingOutages,
            outagesError = trans.outagesError
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainUiState()
    )

    private var lastLoadedOutagesKey: String? = null
    private var lastAutoRefreshMillis: Long = 0L
    private var wasOffline = false

    private val connectivityManager =
        app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val now = System.currentTimeMillis()
            val needsRefresh = wasOffline ||
                transient.value.uiError?.kind == NetworkErrorKind.OFFLINE ||
                uiState.value.schedule == null
            if (needsRefresh && now - lastAutoRefreshMillis > 5_000L) {
                wasOffline = false
                lastAutoRefreshMillis = now
                refreshSchedule()
            }
        }

        override fun onLost(network: Network) {
            if (!NetworkErrorMapper.isOnline(app)) {
                wasOffline = true
            }
        }
    }

    init {
        wasOffline = !NetworkErrorMapper.isOnline(app)
        runCatching {
            connectivityManager?.registerDefaultNetworkCallback(networkCallback)
        }
        // При старті застосунку автоматично оновлюємо всі 12 підчерг (якщо є інтернет)
        refreshSchedule()
    }

    override fun onCleared() {
        super.onCleared()
        runCatching {
            connectivityManager?.unregisterNetworkCallback(networkCallback)
        }
    }

    fun refreshSchedule() {
        if (transient.value.isRefreshing) return
        viewModelScope.launch {
            transient.update { it.copy(isRefreshing = true, uiError = null) }
            val result = repo.refreshSchedule()
            result.fold(
                onSuccess = { refresh ->
                    val locs = repo.getLocations()
                    AlarmScheduler.rescheduleAll(app, refresh.current, locs)
                    SvitloWidgetProvider.updateAllWidgets(app)
                    transient.update { it.copy(isRefreshing = false, uiError = null) }
                    // Також оновлюємо аварійні роботи для поточної локації
                    uiState.value.selectedLocation?.let { loadOutagesForLocation(it, force = true) }
                },
                onFailure = { err ->
                    val hasCache = uiState.value.schedule != null
                    val mapped = NetworkErrorMapper.mapScheduleError(app, err, hasCache)
                    transient.update {
                        it.copy(
                            isRefreshing = false,
                            uiError = mapped
                        )
                    }
                }
            )
        }
    }

    fun loadOutagesForLocation(location: LocationEntity?, force: Boolean = false) {
        if (location == null || location.cityName.isBlank()) {
            lastLoadedOutagesKey = null
            transient.update { it.copy(outages = null, isLoadingOutages = false, outagesError = null) }
            return
        }
        val key = "${location.cityName.trim()}|${location.streetFilter.trim()}"
        if (!force && key == lastLoadedOutagesKey && transient.value.outages != null) return
        lastLoadedOutagesKey = key

        viewModelScope.launch {
            transient.update { it.copy(isLoadingOutages = true, outagesError = null) }
            repo.fetchOutages(location.cityName, location.streetFilter).fold(
                onSuccess = { data ->
                    transient.update { it.copy(outages = data, isLoadingOutages = false, outagesError = null) }
                },
                onFailure = { err ->
                    transient.update {
                        it.copy(
                            isLoadingOutages = false,
                            outagesError = NetworkErrorMapper.mapSimpleError(app, err)
                        )
                    }
                }
            )
        }
    }

    fun selectLocation(location: LocationEntity) {
        viewModelScope.launch {
            repo.settings.setSelectedLocationId(location.id)
            SvitloWidgetProvider.updateAllWidgets(app)
            loadOutagesForLocation(location, force = false)
        }
    }

    fun saveLocation(location: LocationEntity) {
        viewModelScope.launch {
            val savedId = repo.saveLocation(location)
            // Якщо це перша локація або нова — робимо її активною
            if (location.id == 0L || uiState.value.selectedLocation == null) {
                repo.settings.setSelectedLocationId(savedId)
            }
            val locs = repo.getLocations()
            val snapshot = repo.getCachedSchedule()
            AlarmScheduler.rescheduleAll(app, snapshot, locs)
            SvitloWidgetProvider.updateAllWidgets(app)

            val savedLoc = locs.firstOrNull { it.id == savedId }
            if (savedLoc != null && savedLoc.id == uiState.value.selectedLocation?.id) {
                loadOutagesForLocation(savedLoc, force = true)
            }
            if (snapshot == null) {
                refreshSchedule()
            }
        }
    }

    fun deleteLocation(location: LocationEntity) {
        viewModelScope.launch {
            repo.deleteLocation(location)
            val remaining = repo.getLocations()
            val snapshot = repo.getCachedSchedule()
            AlarmScheduler.rescheduleAll(app, snapshot, remaining)
            if (uiState.value.selectedLocation?.id == location.id) {
                val next = remaining.firstOrNull()
                repo.settings.setSelectedLocationId(next?.id ?: -1L)
                loadOutagesForLocation(next, force = true)
            }
            SvitloWidgetProvider.updateAllWidgets(app)
        }
    }

    fun toggleLocationNotifications(location: LocationEntity, enabled: Boolean) {
        saveLocation(location.copy(notificationsEnabled = enabled))
    }

    // --- Глобальні налаштування ---

    fun setCheckIntervalMinutes(minutes: Int) {
        viewModelScope.launch {
            repo.settings.setCheckIntervalMinutes(minutes)
            ScheduleCheckWorker.schedulePeriodic(app, minutes)
        }
    }

    fun setQuietHours(enabled: Boolean, startH: Int, startM: Int, endH: Int, endM: Int) {
        viewModelScope.launch {
            repo.settings.setQuietHours(enabled, startH, startM, endH, endM)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            repo.settings.setThemeMode(mode)
        }
    }

    fun setAccentPalette(palette: AccentPalette) {
        viewModelScope.launch {
            repo.settings.setAccentPalette(palette)
        }
    }

    fun setUseFallbackSource(enabled: Boolean) {
        viewModelScope.launch {
            repo.settings.setUseFallbackSource(enabled)
        }
    }

    // --- Пошук підчерги за адресою ---

    fun startAddressLookup(remId: String = "7") {
        viewModelScope.launch {
            _addressLookup.value = AddressLookupUiState(selectedRemId = remId, isLoading = true)
            repo.getSettlements(remId).fold(
                onSuccess = { list ->
                    _addressLookup.update { it.copy(settlements = list, isLoading = false, error = null) }
                },
                onFailure = { err ->
                    _addressLookup.update {
                        it.copy(isLoading = false, error = NetworkErrorMapper.mapSimpleError(app, err))
                    }
                }
            )
        }
    }

    fun selectSettlement(settlement: Pair<String, String>) {
        val remId = _addressLookup.value.selectedRemId
        viewModelScope.launch {
            _addressLookup.update {
                it.copy(
                    selectedSettlement = settlement,
                    streets = emptyList(),
                    selectedStreet = null,
                    results = emptyList(),
                    isLoading = true,
                    error = null
                )
            }
            repo.getStreets(remId, settlement.first).fold(
                onSuccess = { list ->
                    _addressLookup.update { it.copy(streets = list, isLoading = false) }
                },
                onFailure = { err ->
                    _addressLookup.update {
                        it.copy(isLoading = false, error = NetworkErrorMapper.mapSimpleError(app, err))
                    }
                }
            )
        }
    }

    fun selectStreet(street: Pair<String, String>) {
        val state = _addressLookup.value
        val settlement = state.selectedSettlement ?: return
        viewModelScope.launch {
            _addressLookup.update {
                it.copy(selectedStreet = street, results = emptyList(), isLoading = true, error = null)
            }
            repo.lookupStreetQueues(state.selectedRemId, settlement.first, street.first).fold(
                onSuccess = { rows ->
                    _addressLookup.update { it.copy(results = rows, isLoading = false) }
                },
                onFailure = { err ->
                    _addressLookup.update {
                        it.copy(isLoading = false, error = NetworkErrorMapper.mapSimpleError(app, err))
                    }
                }
            )
        }
    }
}

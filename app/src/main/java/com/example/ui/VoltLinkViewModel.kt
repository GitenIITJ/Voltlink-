package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.VoltLinkApp
import com.example.bluetooth.AdapterStatus
import com.example.bluetooth.PhoneBatteryReader
import com.example.data.AlertEventEntity
import com.example.data.BatteryReadingEntity
import com.example.data.BluetoothDeviceEntity
import com.example.data.VoltLinkSettings
import com.example.data.WidgetThemeMode
import com.example.notifications.LowBatteryNotifier
import com.example.service.BatteryMonitorService
import com.example.widget.BatteryWidgetProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class DeviceFilter {
    ALL,
    CONNECTED,
    LOW_BATTERY,
    RETAINED,
}

data class VoltLinkUiState(
    val devices: List<BluetoothDeviceEntity> = emptyList(),
    val filteredDevices: List<BluetoothDeviceEntity> = emptyList(),
    val readingsByDevice: Map<String, List<BatteryReadingEntity>> = emptyMap(),
    val activeAlerts: List<AlertEventEntity> = emptyList(),
    val settings: VoltLinkSettings = VoltLinkSettings(),
    val adapterStatus: AdapterStatus = AdapterStatus.PERMISSION_NEEDED,
    val isRefreshing: Boolean = false,
    val filter: DeviceFilter = DeviceFilter.ALL,
    val connectedCount: Int = 0,
    val lowConnectedCount: Int = 0,
    val lowestConnectedLevel: Int? = null,
    val averageConnectedLevel: Int? = null,
    val phoneBatteryLevel: Int = -1,
    val notificationSyncEnabled: Boolean = false,
    val lastProbeMessage: String? = null,
)

class VoltLinkViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VoltLinkApp
    private val repository = app.container.repository
    private val preferences = app.container.preferences
    private val monitor = app.container.bluetoothMonitor

    private val _filter = MutableStateFlow(DeviceFilter.ALL)
    private val _phoneBattery = MutableStateFlow(PhoneBatteryReader.readBatteryLevel(application))
    private val _notifSyncEnabled = MutableStateFlow(
        com.example.bluetooth.WatchNotificationListener.isNotificationAccessEnabled(application),
    )

    val uiState: StateFlow<VoltLinkUiState> = combine(
        combine(
            repository.devicesFlow,
            repository.recentReadingsFlow,
            repository.activeAlertsFlow,
            _notifSyncEnabled,
            monitor.lastProbeMessage,
        ) { devices, readings, alerts, notifSync, probeMsg ->
            DataBundle(devices, readings, alerts, notifSync, probeMsg)
        },
        combine(
            repository.settingsFlow,
            monitor.adapterStatus,
            monitor.isRefreshing,
            _filter,
            _phoneBattery,
        ) { settings, status, refreshing, filter, phonePct ->
            Quint(settings, status, refreshing, filter, phonePct)
        },
    ) { data, (settings, status, refreshing, filter, phonePct) ->
        val devices = data.devices
        val readings = data.readings
        val alerts = data.alerts
        val connected = devices.filter { it.isConnected }
        val connectedLevels = connected.mapNotNull { it.batteryLevel.takeIf { l -> l in 0..100 } }
        val lowConnected = connected.filter { device ->
            val threshold = device.customThreshold ?: settings.lowBatteryThreshold
            device.batteryLevel in 0 until threshold
        }

        val filtered = when (filter) {
            DeviceFilter.ALL -> devices
            DeviceFilter.CONNECTED -> connected
            DeviceFilter.LOW_BATTERY -> devices.filter { device ->
                val threshold = device.customThreshold ?: settings.lowBatteryThreshold
                device.batteryLevel in 0 until threshold
            }
            DeviceFilter.RETAINED -> devices.filter { !it.isConnected && it.batteryLevel in 0..100 }
        }

        val groupedReadings = readings
            .sortedBy { it.timestamp }
            .groupBy { it.deviceAddress }

        VoltLinkUiState(
            devices = devices,
            filteredDevices = filtered,
            readingsByDevice = groupedReadings,
            activeAlerts = alerts,
            settings = settings,
            adapterStatus = status,
            isRefreshing = refreshing,
            filter = filter,
            connectedCount = connected.size,
            lowConnectedCount = lowConnected.size,
            lowestConnectedLevel = connectedLevels.minOrNull(),
            averageConnectedLevel = connectedLevels.takeIf { it.isNotEmpty() }?.average()?.toInt(),
            phoneBatteryLevel = phonePct,
            notificationSyncEnabled = data.notifSync,
            lastProbeMessage = data.probeMsg,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = VoltLinkUiState(
            phoneBatteryLevel = PhoneBatteryReader.readBatteryLevel(application),
            notificationSyncEnabled = com.example.bluetooth.WatchNotificationListener.isNotificationAccessEnabled(application),
        ),
    )

    init {
        checkStatusAndRefresh()
    }

    fun observeDevice(address: String): Flow<BluetoothDeviceEntity?> =
        repository.observeDevice(address)

    fun observeReadingsForDevice(address: String): Flow<List<BatteryReadingEntity>> =
        repository.observeReadingsForDevice(address)

    val discoveredServices: StateFlow<List<com.example.bluetooth.DiscoveredServiceInfo>> =
        monitor.discoveredServices

    fun refreshNotificationSyncStatus() {
        _notifSyncEnabled.value =
            com.example.bluetooth.WatchNotificationListener.isNotificationAccessEnabled(app)
    }

    fun forceDeepBleProbe(address: String) {
        monitor.forceDeepBleProbe(address)
    }

    fun clearProbeMessage() {
        monitor.clearProbeMessage()
    }

    fun recordManualBatteryReading(address: String, level: Int) {
        viewModelScope.launch {
            repository.recordManualBatteryReading(address, level)
        }
    }

    fun checkStatusAndRefresh() {
        _phoneBattery.value = PhoneBatteryReader.readBatteryLevel(app)
        refreshNotificationSyncStatus()
        val status = monitor.checkAdapterStatus()
        if (status == AdapterStatus.ENABLED) {
            monitor.refreshConnectedDevices()
        }
        BatteryWidgetProvider.requestUpdateAll(app)
    }

    fun updateFilter(filter: DeviceFilter) {
        _filter.value = filter
    }

    fun setAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setAlertsEnabled(enabled)
            BatteryWidgetProvider.requestUpdateAll(app)
        }
    }

    fun setLowBatteryThreshold(threshold: Int) {
        viewModelScope.launch {
            preferences.setLowBatteryThreshold(threshold)
            BatteryWidgetProvider.requestUpdateAll(app)
        }
    }

    fun setAlertCooldownMinutes(minutes: Int) {
        viewModelScope.launch {
            preferences.setAlertCooldownMinutes(minutes)
        }
    }

    fun setSoundEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setSoundEnabled(enabled)
        }
    }

    fun setVibrationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setVibrationEnabled(enabled)
        }
    }

    fun setBackgroundMonitorEnabled(enabled: Boolean): Boolean {
        return if (enabled) {
            val started = BatteryMonitorService.start(app)
            if (started) {
                viewModelScope.launch { preferences.setBackgroundMonitorEnabled(true) }
            }
            started
        } else {
            BatteryMonitorService.stop(app)
            viewModelScope.launch { preferences.setBackgroundMonitorEnabled(false) }
            true
        }
    }

    fun setWidgetTheme(mode: WidgetThemeMode) {
        viewModelScope.launch {
            preferences.setWidgetTheme(mode)
            BatteryWidgetProvider.requestUpdateAll(app)
        }
    }

    fun setShowPhoneInWidget(show: Boolean) {
        viewModelScope.launch {
            preferences.setShowPhoneInWidget(show)
            BatteryWidgetProvider.requestUpdateAll(app)
        }
    }

    fun setRetainDisconnectedLevels(retain: Boolean) {
        viewModelScope.launch {
            preferences.setRetainDisconnectedLevels(retain)
            BatteryWidgetProvider.requestUpdateAll(app)
        }
    }

    fun sendTestAlert(): Boolean {
        val state = uiState.value
        return LowBatteryNotifier.sendTestNotification(
            context = app,
            threshold = state.settings.lowBatteryThreshold,
            settings = state.settings,
        )
    }

    fun dismissAlert(id: Long) {
        viewModelScope.launch { repository.dismissAlert(id) }
    }

    fun dismissAllAlerts() {
        viewModelScope.launch { repository.dismissAllAlerts() }
    }

    fun updateDeviceAlertSettings(address: String, alertsEnabled: Boolean, customThreshold: Int?) {
        viewModelScope.launch {
            repository.updateDeviceAlertSettings(address, alertsEnabled, customThreshold)
        }
    }

    fun removeDevice(address: String) {
        viewModelScope.launch { repository.removeDevice(address) }
    }

    fun refreshWidgets() {
        _phoneBattery.value = PhoneBatteryReader.readBatteryLevel(app)
        monitor.refreshConnectedDevices()
        BatteryWidgetProvider.requestUpdateAll(app)
    }

    private data class DataBundle(
        val devices: List<BluetoothDeviceEntity>,
        val readings: List<BatteryReadingEntity>,
        val alerts: List<AlertEventEntity>,
        val notifSync: Boolean,
        val probeMsg: String?,
    )

    private data class Quint<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E,
    )
}

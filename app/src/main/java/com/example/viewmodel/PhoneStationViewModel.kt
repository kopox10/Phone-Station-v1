package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.ScannedBleDevice
import com.example.model.StationConnectionSnapshot
import com.example.model.StationSettings
import com.example.model.StationTab
import com.example.model.StationTelemetry
import com.example.protocol.StationProtocol
import com.example.service.PhoneStationRuntime
import com.example.service.PhoneStationService
import com.example.util.DevicePermissions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PermissionStatus(
    val bleScanGranted: Boolean = false,
    val bleConnectGranted: Boolean = false,
    val postNotificationsGranted: Boolean = false,
    val notificationListenerGranted: Boolean = false,
) {
    val bleReady: Boolean get() = bleScanGranted && bleConnectGranted
}

data class PhoneStationUiState(
    val selectedTab: StationTab = StationTab.DASHBOARD,
    val lcdPreviewPage: Int = 0, // 0..4 matching hardware LCD pages
    val connection: StationConnectionSnapshot = StationConnectionSnapshot(),
    val telemetry: StationTelemetry = StationTelemetry(),
    val settings: StationSettings = StationSettings(),
    val permissions: PermissionStatus = PermissionStatus(),
    val livePayloadPreview: String = "",
    val showFirmwareSheet: Boolean = false,
    val showBuildGuideSheet: Boolean = false,
    val toastMessage: String? = null,
)

class PhoneStationViewModel(application: Application) : AndroidViewModel(application) {

    init {
        PhoneStationRuntime.ensureInitialized(application.applicationContext)
    }

    private val _selectedTab = MutableStateFlow(StationTab.DASHBOARD)
    private val _lcdPreviewPage = MutableStateFlow(0)
    private val _permissions = MutableStateFlow(readPermissions(application))
    private val _showFirmwareSheet = MutableStateFlow(false)
    private val _showBuildGuideSheet = MutableStateFlow(false)
    private val _toastMessage = MutableStateFlow<String?>(null)

    private val uiExtras = combine(
        _selectedTab,
        _lcdPreviewPage,
        _permissions,
        _showFirmwareSheet,
        _showBuildGuideSheet,
    ) { tab, lcdPage, perms, showFw, showGuide ->
        UiExtras(tab, lcdPage, perms, showFw, showGuide)
    }

    val uiState: StateFlow<PhoneStationUiState> = combine(
        PhoneStationRuntime.connection,
        PhoneStationRuntime.telemetry,
        PhoneStationRuntime.settings,
        uiExtras,
        _toastMessage,
    ) { conn, tel, cfg, extras, toast ->
        PhoneStationUiState(
            selectedTab = extras.tab,
            lcdPreviewPage = extras.lcdPage,
            connection = conn,
            telemetry = tel,
            settings = cfg,
            permissions = extras.perms,
            livePayloadPreview = StationProtocol.buildPayload(tel, cfg),
            showFirmwareSheet = extras.showFw,
            showBuildGuideSheet = extras.showGuide,
            toastMessage = toast,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PhoneStationUiState(
            permissions = readPermissions(application),
        ),
    )

    private data class UiExtras(
        val tab: StationTab,
        val lcdPage: Int,
        val perms: PermissionStatus,
        val showFw: Boolean,
        val showGuide: Boolean,
    )

    fun selectTab(tab: StationTab) {
        _selectedTab.value = tab
    }

    fun stepLcdPage(delta: Int) {
        val next = (_lcdPreviewPage.value + delta + 5) % 5
        _lcdPreviewPage.value = next
    }

    fun setLcdPage(page: Int) {
        _lcdPreviewPage.value = page.coerceIn(0, 4)
    }

    fun setShowFirmwareSheet(visible: Boolean) {
        _showFirmwareSheet.value = visible
    }

    fun setShowBuildGuideSheet(visible: Boolean) {
        _showBuildGuideSheet.value = visible
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun refreshPermissionsAndTelemetry() {
        val ctx = getApplication<Application>()
        _permissions.value = readPermissions(ctx)
        PhoneStationRuntime.telemetryHub.refreshAll()
    }

    fun startScan() {
        refreshPermissionsAndTelemetry()
        if (!_permissions.value.bleReady) {
            _toastMessage.value = "Grant Bluetooth permissions first"
            return
        }
        PhoneStationRuntime.bleManager.startScan(autoConnectOnMatch = false, durationMs = 12_000L)
    }

    fun stopScan() {
        PhoneStationRuntime.bleManager.stopScan()
    }

    fun connectToDevice(device: ScannedBleDevice) {
        viewModelScope.launch {
            PhoneStationRuntime.settingsRepository.setPreferredDevice(device.address, device.name)
            PhoneStationRuntime.bleManager.connectToAddress(device.address, device.name)
            if (_permissions.value.bleReady) {
                PhoneStationService.start(getApplication())
            }
        }
    }

    fun manualReconnect() {
        refreshPermissionsAndTelemetry()
        if (!_permissions.value.bleReady) {
            _toastMessage.value = "Bluetooth permission required to reconnect"
            return
        }
        PhoneStationService.start(getApplication())
        PhoneStationRuntime.bleManager.manualReconnect()
    }

    fun disconnect() {
        PhoneStationRuntime.bleManager.disconnect()
    }

    fun startBackgroundService() {
        refreshPermissionsAndTelemetry()
        if (!_permissions.value.bleReady) {
            _toastMessage.value = "Grant Bluetooth permissions before starting service"
            return
        }
        val started = PhoneStationService.start(getApplication())
        _toastMessage.value = if (started) "Background service started" else "Could not start service"
    }

    fun stopBackgroundService() {
        PhoneStationService.stop(getApplication())
        _toastMessage.value = "Background service stopped"
    }

    fun sendPacketNow() {
        viewModelScope.launch {
            val ok = PhoneStationRuntime.sendCurrentPayloadNow()
            _toastMessage.value = if (ok) {
                "Packet transmitted to ESP32"
            } else {
                "Preview updated (ESP32 not connected)"
            }
        }
    }

    fun clearLogs() {
        PhoneStationRuntime.bleManager.clearLogs()
    }

    fun setAutoConnect(enabled: Boolean) {
        viewModelScope.launch { PhoneStationRuntime.settingsRepository.setAutoConnect(enabled) }
    }

    fun setAutoReconnect(enabled: Boolean) {
        viewModelScope.launch { PhoneStationRuntime.settingsRepository.setAutoReconnect(enabled) }
    }

    fun setShareNotifications(enabled: Boolean) {
        viewModelScope.launch { PhoneStationRuntime.settingsRepository.setShareNotifications(enabled) }
    }

    fun setShareMusic(enabled: Boolean) {
        viewModelScope.launch { PhoneStationRuntime.settingsRepository.setShareMusic(enabled) }
    }

    fun setShareBattery(enabled: Boolean) {
        viewModelScope.launch { PhoneStationRuntime.settingsRepository.setShareBattery(enabled) }
    }

    fun setShareMobileData(enabled: Boolean) {
        viewModelScope.launch { PhoneStationRuntime.settingsRepository.setShareMobileData(enabled) }
    }

    fun clearPreferredDevice() {
        viewModelScope.launch {
            PhoneStationRuntime.settingsRepository.clearPreferredDevice()
            _toastMessage.value = "Cleared saved device — will scan for PHONE STATION"
        }
    }

    fun setBacklightSleepSeconds(seconds: Int) {
        viewModelScope.launch { PhoneStationRuntime.settingsRepository.setBacklightSleepSeconds(seconds) }
    }

    fun setQuietHoursEnabled(enabled: Boolean) {
        viewModelScope.launch { PhoneStationRuntime.settingsRepository.setQuietHoursEnabled(enabled) }
    }

    fun setQuietHoursStartHour(hour: Int) {
        viewModelScope.launch { PhoneStationRuntime.settingsRepository.setQuietHoursStartHour(hour) }
    }

    fun setQuietHoursEndHour(hour: Int) {
        viewModelScope.launch { PhoneStationRuntime.settingsRepository.setQuietHoursEndHour(hour) }
    }

    fun setNotifPopupSeconds(seconds: Int) {
        viewModelScope.launch { PhoneStationRuntime.settingsRepository.setNotifPopupSeconds(seconds) }
    }

    fun setAutoCycleSeconds(seconds: Int) {
        viewModelScope.launch { PhoneStationRuntime.settingsRepository.setAutoCycleSeconds(seconds) }
    }

    fun setScrollSpeed(speed: com.example.model.ScrollSpeed) {
        viewModelScope.launch { PhoneStationRuntime.settingsRepository.setScrollSpeed(speed) }
    }

    fun setMarqueeWrap(wrap: Boolean) {
        viewModelScope.launch { PhoneStationRuntime.settingsRepository.setMarqueeWrap(wrap) }
    }

    fun setUse24HourClock(use24Hour: Boolean) {
        viewModelScope.launch { PhoneStationRuntime.settingsRepository.setUse24HourClock(use24Hour) }
    }

    fun setShowDateOnHome(show: Boolean) {
        viewModelScope.launch { PhoneStationRuntime.settingsRepository.setShowDateOnHome(show) }
    }

    fun setLowBatteryFlashEnabled(enabled: Boolean) {
        viewModelScope.launch { PhoneStationRuntime.settingsRepository.setLowBatteryFlashEnabled(enabled) }
    }

    fun setLowBatteryThreshold(percent: Int) {
        viewModelScope.launch { PhoneStationRuntime.settingsRepository.setLowBatteryThreshold(percent) }
    }

    fun toggleMutedNotificationPackage(packageName: String) {
        viewModelScope.launch {
            PhoneStationRuntime.settingsRepository.toggleMutedNotificationPackage(packageName)
        }
    }

    fun addMutedNotificationPackage(packageName: String) {
        val cleaned = packageName.trim().lowercase()
        if (cleaned.isEmpty()) {
            _toastMessage.value = "Enter a valid app package name"
            return
        }
        viewModelScope.launch {
            PhoneStationRuntime.settingsRepository.addMutedNotificationPackage(cleaned)
            _toastMessage.value = "Muted $cleaned from ESP32"
        }
    }

    fun removeMutedNotificationPackage(packageName: String) {
        viewModelScope.launch {
            PhoneStationRuntime.settingsRepository.removeMutedNotificationPackage(packageName)
        }
    }

    fun setDefaultPage(pageIndex: Int) {
        val safe = pageIndex.coerceIn(0, 4)
        viewModelScope.launch {
            PhoneStationRuntime.settingsRepository.setDefaultPage(safe)
            _lcdPreviewPage.value = safe
        }
    }

    fun resetDisplaySettings() {
        viewModelScope.launch {
            PhoneStationRuntime.settingsRepository.resetDisplaySettings()
            _toastMessage.value = "Display settings reset to defaults"
        }
    }

    fun openNotificationListenerSettings() {
        DevicePermissions.openNotificationListenerSettings(getApplication())
    }

    fun openBluetoothSettings() {
        DevicePermissions.openBluetoothSettings(getApplication())
    }

    fun openAppSettings() {
        DevicePermissions.openAppSettings(getApplication())
    }

    private fun readPermissions(context: Context): PermissionStatus {
        return PermissionStatus(
            bleScanGranted = DevicePermissions.hasBleScanPermission(context),
            bleConnectGranted = DevicePermissions.hasBleConnectPermission(context),
            postNotificationsGranted = DevicePermissions.hasNotificationPostPermission(context),
            notificationListenerGranted = DevicePermissions.isNotificationListenerGranted(context),
        )
    }
}

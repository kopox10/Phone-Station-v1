package com.example.model

enum class BleConnectionState(val label: String) {
    DISCONNECTED("DISCONNECTED"),
    SCANNING("SCANNING"),
    CONNECTING("CONNECTING"),
    DISCOVERING("DISCOVERING"),
    CONNECTED("CONNECTED"),
    ERROR("ERROR"),
}

enum class MobileDataState(val protocolValue: String, val label: String) {
    ON("ON", "ON"),
    OFF("OFF", "OFF"),
    RESTRICTED("OFF", "RESTRICTED"),
    UNKNOWN("OFF", "UNAVAILABLE"),
}

data class ScannedBleDevice(
    val name: String,
    val address: String,
    val rssi: Int,
    val matchesTargetName: Boolean,
    val advertisesTargetService: Boolean,
    val lastSeenMs: Long,
)

data class PhoneNotificationItem(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val content: String,
    val postTimeMs: Long,
) {
    val combinedContent: String
        get() = when {
            title.isNotBlank() && content.isNotBlank() && !content.startsWith(title) ->
                "$title - $content"
            content.isNotBlank() -> content
            title.isNotBlank() -> title
            else -> "Notification"
        }
}

data class MediaInfo(
    val title: String = "Nothing playing",
    val artist: String = "",
    val sourceApp: String = "",
    val isPlaying: Boolean = false,
    val hasActiveSession: Boolean = false,
)

data class BatteryInfo(
    val levelPercent: Int = 0,
    val isCharging: Boolean = false,
    val chargingSource: String = "Battery",
)

data class ClockInfo(
    val timeText: String = "00:00",
    val dateText: String = "01.01.2026",
    val timezoneId: String = "UTC",
    val timestampMs: Long = 0L,
)

data class MobileDataInfo(
    val state: MobileDataState = MobileDataState.UNKNOWN,
    val detail: String = "Checking cellular status...",
    val detectionMethod: String = "Pending",
    val isRestrictedByOs: Boolean = false,
)

data class ProtocolLogEntry(
    val id: Long,
    val timestampMs: Long,
    val direction: String, // "TX", "SYS", "ERR"
    val summary: String,
    val bytes: Int = 0,
)

enum class ScrollSpeed(val label: String, val intervalMs: Long) {
    SLOW("SLOW", 550L),
    NORMAL("NORM", 360L),
    FAST("FAST", 200L),
}

enum class StationLcdPage(val index: Int, val label: String) {
    HOME(0, "HOME"),
    NOTIFS(1, "NOTIFS"),
    BATTERY(2, "BAT"),
    SYSTEM(3, "SYS"),
    MUSIC(4, "MUSIC"),
}

data class StationSettings(
    val autoConnect: Boolean = true,
    val autoReconnect: Boolean = true,
    val shareNotifications: Boolean = true,
    val shareMusic: Boolean = true,
    val shareBattery: Boolean = true,
    val shareMobileData: Boolean = true,
    val preferredDeviceAddress: String = "",
    val preferredDeviceName: String = "PHONE STATION",
    // LCD Display & Behavior Settings
    val backlightSleepSeconds: Int = 0, // 0 = Always On
    val quietHoursEnabled: Boolean = false,
    val quietHoursStartHour: Int = 22, // 0..23
    val quietHoursEndHour: Int = 7, // 0..23
    val notifPopupSeconds: Int = 5, // 0 = Off
    val autoCycleSeconds: Int = 0, // 0 = Off
    val scrollSpeed: ScrollSpeed = ScrollSpeed.NORMAL,
    val marqueeWrap: Boolean = true,
    val use24HourClock: Boolean = true,
    val showDateOnHome: Boolean = false,
    val lowBatteryFlashEnabled: Boolean = false,
    val lowBatteryThreshold: Int = 20, // 10..30%
    val mutedNotificationPackages: Set<String> = emptySet(),
    val defaultPage: Int = 0, // 0..4
)

data class StationTelemetry(
    val battery: BatteryInfo = BatteryInfo(),
    val clock: ClockInfo = ClockInfo(),
    val mobileData: MobileDataInfo = MobileDataInfo(),
    val notifications: List<PhoneNotificationItem> = emptyList(),
    val notificationAccessGranted: Boolean = false,
    val media: MediaInfo = MediaInfo(),
    val deviceName: String = "Android Phone",
    val androidVersionLabel: String = "",
)

data class StationConnectionSnapshot(
    val state: BleConnectionState = BleConnectionState.DISCONNECTED,
    val connectedDeviceName: String = "",
    val connectedDeviceAddress: String = "",
    val negotiatedMtu: Int = 23,
    val rssi: Int? = null,
    val lastSyncTimeMs: Long? = null,
    val lastError: String? = null,
    val txSuccessCount: Int = 0,
    val txFailureCount: Int = 0,
    val lastFragmentCount: Int = 0,
    val lastPayloadBytes: Int = 0,
    val lastRawPayload: String = "",
    val isServiceRunning: Boolean = false,
    val isBluetoothEnabled: Boolean = true,
    val reconnectAttempt: Int = 0,
    val discoveredDevices: List<ScannedBleDevice> = emptyList(),
    val logs: List<ProtocolLogEntry> = emptyList(),
)

enum class StationTab(val label: String) {
    DASHBOARD("HOME"),
    BLE("BLE"),
    NOTIFICATIONS("NOTIFS"),
    MUSIC("MUSIC"),
    SYSTEM("SYSTEM"),
    SETTINGS("CONFIG"),
}

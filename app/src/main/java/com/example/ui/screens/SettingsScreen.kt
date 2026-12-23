package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.ScrollSpeed
import com.example.model.StationLcdPage
import com.example.protocol.StationProtocol
import com.example.ui.components.OutlineActionButton
import com.example.ui.components.SectionLabel
import com.example.ui.components.StationCard
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.SignalRed
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.TextMuted
import com.example.viewmodel.PhoneStationUiState

@Composable
fun SettingsScreen(
    state: PhoneStationUiState,
    onAutoConnectChange: (Boolean) -> Unit,
    onAutoReconnectChange: (Boolean) -> Unit,
    onShareNotificationsChange: (Boolean) -> Unit,
    onShareMusicChange: (Boolean) -> Unit,
    onShareBatteryChange: (Boolean) -> Unit,
    onShareMobileDataChange: (Boolean) -> Unit,
    onBacklightSleepChange: (Int) -> Unit,
    onQuietHoursEnabledChange: (Boolean) -> Unit,
    onQuietHoursStartChange: (Int) -> Unit,
    onQuietHoursEndChange: (Int) -> Unit,
    onNotifPopupChange: (Int) -> Unit,
    onAutoCycleChange: (Int) -> Unit,
    onScrollSpeedChange: (ScrollSpeed) -> Unit,
    onMarqueeWrapChange: (Boolean) -> Unit,
    onUse24HourClockChange: (Boolean) -> Unit,
    onShowDateOnHomeChange: (Boolean) -> Unit,
    onLowBatteryFlashChange: (Boolean) -> Unit,
    onLowBatteryThresholdChange: (Int) -> Unit,
    onToggleMutedPackage: (String) -> Unit,
    onAddMutedPackage: (String) -> Unit,
    onRemoveMutedPackage: (String) -> Unit,
    onDefaultPageChange: (Int) -> Unit,
    onResetDisplaySettings: () -> Unit,
    onClearPreferredDevice: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cfg = state.settings
    val conn = state.connection
    val perms = state.permissions
    val quietNow = StationProtocol.isWithinQuietHours(state.telemetry.clock.timeText, cfg)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text(
                    text = "SETTINGS",
                    style = MaterialTheme.typography.displayMedium,
                    color = CrispWhite,
                )
                Text(
                    text = "LCD DISPLAY // AUTOMATION // DIAGNOSTICS",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextMuted,
                )
            }
        }

        // Backlight & Quiet Hours
        item {
            StationCard {
                SectionLabel("Backlight & Quiet Hours")
                Spacer(modifier = Modifier.height(10.dp))
                OptionChipRow(
                    title = "Backlight sleep timer",
                    subtitle = "Turn off LCD backlight after idle time (joystick wakes it)",
                    options = listOf(
                        0 to "ON",
                        15 to "15S",
                        30 to "30S",
                        60 to "1M",
                        120 to "2M",
                        300 to "5M",
                    ),
                    selected = cfg.backlightSleepSeconds,
                    testTagPrefix = "setting_bl_sleep",
                    onSelect = onBacklightSleepChange,
                )
                Spacer(modifier = Modifier.height(12.dp))
                ToggleSettingRow(
                    title = "Quiet hours backlight off",
                    subtitle = if (quietNow) {
                        "Active right now — LCD backlight dimmed"
                    } else {
                        "Auto-disable backlight during scheduled hours"
                    },
                    checked = cfg.quietHoursEnabled,
                    testTag = "setting_quiet_hours",
                    onCheckedChange = onQuietHoursEnabledChange,
                )
                AnimatedVisibility(visible = cfg.quietHoursEnabled) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            HourStepper(
                                label = "Start",
                                hour = cfg.quietHoursStartHour,
                                testTagPrefix = "quiet_start",
                                onHourChange = onQuietHoursStartChange,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            HourStepper(
                                label = "End",
                                hour = cfg.quietHoursEndHour,
                                testTagPrefix = "quiet_end",
                                onHourChange = onQuietHoursEndChange,
                            )
                        }
                    }
                }
            }
        }

        // Pages, Popup & Slideshow
        item {
            StationCard {
                SectionLabel("Pages & Automation")
                Spacer(modifier = Modifier.height(10.dp))
                OptionChipRow(
                    title = "Default home page",
                    subtitle = "Page opened on boot and joystick press",
                    options = StationLcdPage.entries.map { it.index to it.label },
                    selected = cfg.defaultPage,
                    testTagPrefix = "setting_default_page",
                    onSelect = onDefaultPageChange,
                )
                Spacer(modifier = Modifier.height(12.dp))
                OptionChipRow(
                    title = "Notification popup override",
                    subtitle = "Briefly jump to NOTIFS page when a new alert arrives",
                    options = listOf(0 to "OFF", 3 to "3S", 5 to "5S", 8 to "8S", 12 to "12S"),
                    selected = cfg.notifPopupSeconds,
                    testTagPrefix = "setting_notif_popup",
                    onSelect = onNotifPopupChange,
                )
                Spacer(modifier = Modifier.height(12.dp))
                OptionChipRow(
                    title = "Auto-cycle slideshow",
                    subtitle = "Rotate through all 5 LCD pages automatically",
                    options = listOf(0 to "OFF", 5 to "5S", 10 to "10S", 15 to "15S", 30 to "30S"),
                    selected = cfg.autoCycleSeconds,
                    testTagPrefix = "setting_auto_cycle",
                    onSelect = onAutoCycleChange,
                )
            }
        }

        // Text, Clock & Alerts
        item {
            StationCard {
                SectionLabel("Clock, Text & Battery Alert")
                Spacer(modifier = Modifier.height(10.dp))
                OptionChipRow(
                    title = "Scroll speed",
                    subtitle = "Speed for long notifications, device name, and songs",
                    options = ScrollSpeed.entries.map { it to it.label },
                    selected = cfg.scrollSpeed,
                    testTagPrefix = "setting_scroll_speed",
                    onSelect = onScrollSpeedChange,
                )
                Spacer(modifier = Modifier.height(10.dp))
                ToggleSettingRow(
                    title = "Smooth marquee wrap",
                    subtitle = if (cfg.marqueeWrap) {
                        "Loop text continuously with spacing gap"
                    } else {
                        "Scroll to end, pause, and snap back to start"
                    },
                    checked = cfg.marqueeWrap,
                    testTag = "setting_marquee_wrap",
                    onCheckedChange = onMarqueeWrapChange,
                )
                Spacer(modifier = Modifier.height(8.dp))
                ToggleSettingRow(
                    title = "24-hour clock",
                    subtitle = "Preview: ${StationProtocol.formatClockForDisplay(state.telemetry.clock.timeText, cfg.use24HourClock)}",
                    checked = cfg.use24HourClock,
                    testTag = "setting_24h_clock",
                    onCheckedChange = onUse24HourClockChange,
                )
                Spacer(modifier = Modifier.height(8.dp))
                ToggleSettingRow(
                    title = "Show date on Home page",
                    subtitle = "Display ${state.telemetry.clock.dateText} instead of PHONE STATION on line 1",
                    checked = cfg.showDateOnHome,
                    testTag = "setting_show_date_home",
                    onCheckedChange = onShowDateOnHomeChange,
                )
                Spacer(modifier = Modifier.height(8.dp))
                ToggleSettingRow(
                    title = "Low-battery backlight flash",
                    subtitle = "Pulse LCD backlight when battery drops low (not charging)",
                    checked = cfg.lowBatteryFlashEnabled,
                    testTag = "setting_low_bat_flash",
                    onCheckedChange = onLowBatteryFlashChange,
                )
                AnimatedVisibility(visible = cfg.lowBatteryFlashEnabled) {
                    Column(modifier = Modifier.padding(top = 10.dp)) {
                        OptionChipRow(
                            title = "Flash threshold",
                            subtitle = "Trigger alert at or below this percentage",
                            options = listOf(10 to "10%", 15 to "15%", 20 to "20%", 25 to "25%", 30 to "30%"),
                            selected = cfg.lowBatteryThreshold,
                            testTagPrefix = "setting_low_bat_pct",
                            onSelect = onLowBatteryThresholdChange,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlineActionButton(
                    text = "Reset Display Defaults",
                    icon = Icons.Rounded.RestartAlt,
                    accentColor = StatusAmber,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reset_display_settings_button"),
                    onClick = onResetDisplaySettings,
                )
            }
        }

        // Notification App Filter
        item {
            StationCard {
                SectionLabel("Notification App Filter")
                Spacer(modifier = Modifier.height(8.dp))
                NotificationFilterSection(
                    activeNotifications = state.telemetry.notifications,
                    mutedPackages = cfg.mutedNotificationPackages,
                    onTogglePackage = onToggleMutedPackage,
                    onAddPackage = onAddMutedPackage,
                    onRemovePackage = onRemoveMutedPackage,
                )
            }
        }

        // Bluetooth Automation
        item {
            StationCard {
                SectionLabel("Bluetooth Automation")
                Spacer(modifier = Modifier.height(8.dp))
                ToggleSettingRow(
                    title = "Automatic BLE connection",
                    subtitle = "Scan and connect when Phone Station starts",
                    checked = cfg.autoConnect,
                    testTag = "setting_auto_connect",
                    onCheckedChange = onAutoConnectChange,
                )
                Spacer(modifier = Modifier.height(6.dp))
                ToggleSettingRow(
                    title = "Automatic reconnection",
                    subtitle = "Exponential backoff retry after link drop",
                    checked = cfg.autoReconnect,
                    testTag = "setting_auto_reconnect",
                    onCheckedChange = onAutoReconnectChange,
                )
            }
        }

        // Telemetry Category Sharing
        item {
            StationCard {
                SectionLabel("Shared Data Categories")
                Spacer(modifier = Modifier.height(8.dp))
                ToggleSettingRow(
                    title = "Battery percentage",
                    subtitle = "Send BAT & CHG fields to LCD pages 1 and 3",
                    checked = cfg.shareBattery,
                    testTag = "setting_share_battery",
                    onCheckedChange = onShareBatteryChange,
                )
                Spacer(modifier = Modifier.height(6.dp))
                ToggleSettingRow(
                    title = "Notifications",
                    subtitle = "Send NOTIF_COUNT and latest NOTIF:App|Content",
                    checked = cfg.shareNotifications,
                    testTag = "setting_share_notifications",
                    onCheckedChange = onShareNotificationsChange,
                )
                Spacer(modifier = Modifier.height(6.dp))
                ToggleSettingRow(
                    title = "Music metadata",
                    subtitle = "Send SONG and ARTIST to LCD page 5",
                    checked = cfg.shareMusic,
                    testTag = "setting_share_music",
                    onCheckedChange = onShareMusicChange,
                )
                Spacer(modifier = Modifier.height(6.dp))
                ToggleSettingRow(
                    title = "Mobile data status",
                    subtitle = "Send DATA:ON or DATA:OFF to LCD page 4",
                    checked = cfg.shareMobileData,
                    testTag = "setting_share_mobile_data",
                    onCheckedChange = onShareMobileDataChange,
                )
            }
        }

        // Selected Device
        item {
            StationCard {
                SectionLabel("Selected ESP32 Device")
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = cfg.preferredDeviceName,
                    style = MaterialTheme.typography.titleMedium,
                    color = CrispWhite,
                )
                Text(
                    text = cfg.preferredDeviceAddress.ifBlank {
                        "Auto-match by BLE name \"PHONE STATION\" or service UUID"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                if (cfg.preferredDeviceAddress.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlineActionButton(
                        text = "Forget Saved Device",
                        icon = Icons.Rounded.DeleteOutline,
                        accentColor = SignalRed,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("forget_device_button"),
                        onClick = onClearPreferredDevice,
                    )
                }
            }
        }

        // Diagnostics & Permissions checklist
        item {
            StationCard {
                SectionLabel("Connection Diagnostics")
                Spacer(modifier = Modifier.height(10.dp))
                DiagCheckRow("BLE Scan Permission", perms.bleScanGranted)
                DiagCheckRow("BLE Connect Permission", perms.bleConnectGranted)
                DiagCheckRow("POST_NOTIFICATIONS", perms.postNotificationsGranted)
                DiagCheckRow("Notification Listener", perms.notificationListenerGranted)
                Spacer(modifier = Modifier.height(8.dp))
                DiagStatRow("NEGOTIATED MTU", "${conn.negotiatedMtu} bytes")
                DiagStatRow("TX SUCCESS / FAIL", "${conn.txSuccessCount} / ${conn.txFailureCount}")
                DiagStatRow("LAST FRAME", "${conn.lastPayloadBytes} B (${conn.lastFragmentCount} chunks)")
                DiagStatRow("RECONNECT ATTEMPT", "#${conn.reconnectAttempt}")
                DiagStatRow("LAST ERROR", conn.lastError ?: "None")
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlineActionButton(
                        text = "App Perms",
                        icon = Icons.Rounded.Settings,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenAppSettings,
                    )
                    OutlineActionButton(
                        text = "Notif Access",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenNotificationAccess,
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(10.dp)) }
    }
}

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
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.BleConnectionState
import com.example.model.MobileDataState
import com.example.model.StationTab
import com.example.ui.components.Lcd16x2MirrorCard
import com.example.ui.components.OutlineActionButton
import com.example.ui.components.PrimaryPillButton
import com.example.ui.components.SectionLabel
import com.example.ui.components.StationCard
import com.example.ui.components.StatusLed
import com.example.ui.components.TechnicalBadge
import com.example.ui.components.TelemetryTile
import com.example.ui.components.connectionColor
import com.example.ui.components.formatClockTime
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.SignalRed
import com.example.ui.theme.SignalRedDim
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusEmeraldDim
import com.example.ui.theme.SurfaceObsidian
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.PhoneStationUiState

@Composable
fun DashboardScreen(
    state: PhoneStationUiState,
    onReconnect: () -> Unit,
    onSendNow: () -> Unit,
    onRequestBlePermissions: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onStepLcdPage: (Int) -> Unit,
    onHomeLcdPage: () -> Unit,
    onNavigateTab: (StationTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val conn = state.connection
    val tel = state.telemetry
    val cfg = state.settings
    val isConnected = conn.state == BleConnectionState.CONNECTED

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Brand Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "PHONE STATION",
                        style = MaterialTheme.typography.displayMedium,
                        color = CrispWhite,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "V1 // ESP32 TELEMETRY",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextMuted,
                        )
                    }
                }
                TechnicalBadge(
                    text = if (isConnected) "LINK OK" else conn.state.label,
                    dotColor = connectionColor(conn.state),
                    pulsing = conn.state == BleConnectionState.SCANNING ||
                        conn.state == BleConnectionState.CONNECTING ||
                        conn.state == BleConnectionState.DISCOVERING,
                    bgColor = if (isConnected) StatusEmeraldDim else SurfaceObsidian,
                    borderColor = if (isConnected) StatusEmerald.copy(alpha = 0.4f) else BorderHairline,
                    textColor = if (isConnected) StatusEmerald else CrispWhite,
                )
            }
        }

        // Permission action banners when required
        item {
            AnimatedVisibility(visible = !state.permissions.bleReady) {
                StationCard(
                    borderColor = SignalRed.copy(alpha = 0.55f),
                    backgroundColor = SignalRedDim.copy(alpha = 0.35f),
                    onClick = onRequestBlePermissions,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            SectionLabel("Permission required", accentDot = SignalRed)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Grant Bluetooth permissions to scan and connect to PHONE STATION.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = CrispWhite,
                            )
                        }
                        PrimaryPillButton(
                            text = "Grant",
                            modifier = Modifier.testTag("grant_ble_permission_button"),
                            onClick = onRequestBlePermissions,
                        )
                    }
                }
            }
        }

        item {
            AnimatedVisibility(
                visible = state.permissions.bleReady && !state.permissions.notificationListenerGranted
            ) {
                StationCard(
                    borderColor = StatusAmber.copy(alpha = 0.45f),
                    onClick = onOpenNotificationAccess,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            SectionLabel("Notification & Media Access", accentDot = StatusAmber)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Enable listener access to read notifications and active music metadata.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        }
                        OutlineActionButton(
                            text = "Enable",
                            accentColor = StatusAmber,
                            modifier = Modifier.testTag("dashboard_enable_notif_button"),
                            onClick = onOpenNotificationAccess,
                        )
                    }
                }
            }
        }

        // Interactive 16x2 I2C LCD Hardware Mirror
        item {
            Lcd16x2MirrorCard(
                pageIndex = state.lcdPreviewPage,
                telemetry = tel,
                connection = conn,
                settings = cfg,
                onStepPage = onStepLcdPage,
                onHomePage = onHomeLcdPage,
            )
        }

        // Connection summary + Manual Reconnect
        item {
            StationCard(
                borderColor = if (conn.state == BleConnectionState.ERROR) {
                    SignalRed.copy(alpha = 0.5f)
                } else {
                    BorderHairline
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        SectionLabel(
                            text = "BLE Link",
                            accentDot = connectionColor(conn.state),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = conn.connectedDeviceName.ifBlank { cfg.preferredDeviceName },
                            style = MaterialTheme.typography.titleLarge,
                            color = CrispWhite,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = when {
                                conn.lastError != null -> conn.lastError
                                isConnected -> "MTU ${conn.negotiatedMtu} • ${conn.rssi?.let { "$it dBm" } ?: "Measuring RSSI"}"
                                !conn.isBluetoothEnabled -> "Bluetooth adapter is turned off"
                                else -> "Ready to pair with ESP32 GATT server"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (conn.lastError != null) SignalRed else TextSecondary,
                        )
                    }
                    StatusLed(
                        color = connectionColor(conn.state),
                        pulsing = conn.state == BleConnectionState.CONNECTING ||
                            conn.state == BleConnectionState.SCANNING,
                        size = 12.dp,
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PrimaryPillButton(
                        text = if (isConnected) "Reconnect" else "Connect",
                        icon = Icons.Rounded.Refresh,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("manual_reconnect_button"),
                        onClick = onReconnect,
                    )
                    OutlineActionButton(
                        text = "Sync Now",
                        icon = Icons.Rounded.Send,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sync_now_button"),
                        onClick = onSendNow,
                    )
                }
            }
        }

        // Primary Telemetry Grid (2 columns)
        item {
            SectionLabel("Live Telemetry", modifier = Modifier.padding(top = 4.dp))
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TelemetryTile(
                    label = "Battery",
                    value = "${tel.battery.levelPercent}%",
                    subtitle = if (cfg.shareBattery) tel.battery.chargingSource else "Sharing off",
                    icon = if (tel.battery.isCharging) Icons.Rounded.BatteryChargingFull
                    else Icons.Rounded.BatteryStd,
                    accentColor = when {
                        tel.battery.levelPercent <= 20 -> SignalRed
                        tel.battery.isCharging -> StatusEmerald
                        else -> CrispWhite
                    },
                    modifier = Modifier.weight(1f),
                )
                TelemetryTile(
                    label = "Local Time",
                    value = com.example.protocol.StationProtocol.formatClockForDisplay(
                        tel.clock.timeText,
                        cfg.use24HourClock,
                    ),
                    subtitle = tel.clock.dateText,
                    icon = Icons.Rounded.Schedule,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TelemetryTile(
                    label = "Mobile Data",
                    value = tel.mobileData.state.label,
                    subtitle = tel.mobileData.detectionMethod,
                    icon = Icons.Rounded.CellTower,
                    accentColor = when (tel.mobileData.state) {
                        MobileDataState.ON -> StatusEmerald
                        MobileDataState.RESTRICTED -> StatusAmber
                        else -> CrispWhite
                    },
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigateTab(StationTab.SYSTEM) },
                )
                TelemetryTile(
                    label = "Last Sync",
                    value = formatClockTime(conn.lastSyncTimeMs),
                    subtitle = "TX ${conn.txSuccessCount} / ERR ${conn.txFailureCount}",
                    icon = Icons.Rounded.Sync,
                    accentColor = if (conn.lastSyncTimeMs != null) CrispWhite else TextSecondary,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigateTab(StationTab.BLE) },
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TelemetryTile(
                    label = "Notifications",
                    value = if (tel.notificationAccessGranted) "${tel.notifications.size}" else "LOCKED",
                    subtitle = if (tel.notificationAccessGranted) {
                        tel.notifications.firstOrNull()?.appName ?: "Clear"
                    } else {
                        "Tap to enable"
                    },
                    icon = Icons.Rounded.Notifications,
                    accentColor = if (!tel.notificationAccessGranted) StatusAmber else CrispWhite,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigateTab(StationTab.NOTIFICATIONS) },
                )
                TelemetryTile(
                    label = "BG Service",
                    value = if (conn.isServiceRunning) "ACTIVE" else "IDLE",
                    subtitle = if (conn.isServiceRunning) "Foreground BLE" else "Start in System",
                    icon = when {
                        !conn.isBluetoothEnabled -> Icons.Rounded.BluetoothDisabled
                        isConnected -> Icons.Rounded.BluetoothConnected
                        else -> Icons.Rounded.Bluetooth
                    },
                    accentColor = if (conn.isServiceRunning) StatusEmerald else TextSecondary,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigateTab(StationTab.SYSTEM) },
                )
            }
        }

        // Now Playing compact bar
        item {
            StationCard(onClick = { onNavigateTab(StationTab.MUSIC) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        SectionLabel(
                            text = if (tel.media.isPlaying) "Now Playing" else "Media Session",
                            accentDot = if (tel.media.isPlaying) SignalRed else TextMuted,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = tel.media.title.ifBlank { "Nothing playing" },
                            style = MaterialTheme.typography.titleMedium,
                            color = CrispWhite,
                            maxLines = 1,
                        )
                        if (tel.media.artist.isNotBlank()) {
                            Text(
                                text = tel.media.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                            )
                        }
                    }
                    TechnicalBadge(
                        text = if (tel.media.isPlaying) "LIVE" else "IDLE",
                        dotColor = if (tel.media.isPlaying) SignalRed else TextMuted,
                        pulsing = tel.media.isPlaying,
                    )
                }
            }
        }

        // Honest Android device footer
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = tel.deviceName,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
                Text(
                    text = tel.androidVersionLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

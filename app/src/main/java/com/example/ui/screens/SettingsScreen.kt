package com.example.ui.screens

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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.components.OutlineActionButton
import com.example.ui.components.SectionLabel
import com.example.ui.components.StationCard
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.SignalRed
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary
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
    onClearPreferredDevice: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cfg = state.settings
    val conn = state.connection
    val perms = state.permissions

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
                    text = "PREFERENCES // DIAGNOSTICS",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextMuted,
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
                    subtitle = "Send BAT field to LCD pages 1 and 3",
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

@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = CrispWhite,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = CrispWhite,
                checkedTrackColor = SignalRed,
            ),
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun DiagCheckRow(label: String, granted: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = if (granted) "Granted" else "Missing",
                tint = if (granted) StatusEmerald else StatusAmber,
                modifier = Modifier.height(14.dp),
            )
            Text(
                text = if (granted) "OK" else "MISSING",
                style = MaterialTheme.typography.labelSmall,
                color = if (granted) StatusEmerald else StatusAmber,
            )
        }
    }
}

@Composable
private fun DiagStatRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = CrispWhite,
        )
    }
}

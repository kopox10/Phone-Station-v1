package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.BleConnectionState
import com.example.model.ScannedBleDevice
import com.example.protocol.StationProtocol
import com.example.ui.components.OutlineActionButton
import com.example.ui.components.PrimaryPillButton
import com.example.ui.components.SectionLabel
import com.example.ui.components.SignalBars
import com.example.ui.components.StationCard
import com.example.ui.components.TechnicalBadge
import com.example.ui.components.connectionColor
import com.example.ui.components.formatClockTime
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SignalRed
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusEmeraldDim
import com.example.ui.theme.SurfaceGraphite
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.PhoneStationUiState

@Composable
fun BleScreen(
    state: PhoneStationUiState,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnectDevice: (ScannedBleDevice) -> Unit,
    onReconnect: () -> Unit,
    onDisconnect: () -> Unit,
    onSendNow: () -> Unit,
    onClearLogs: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val conn = state.connection
    val isScanning = conn.state == BleConnectionState.SCANNING
    val isConnected = conn.state == BleConnectionState.CONNECTED

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "BLUETOOTH LE",
                        style = MaterialTheme.typography.displayMedium,
                        color = CrispWhite,
                    )
                    Text(
                        text = "GATT CLIENT // MTU ${conn.negotiatedMtu}",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextMuted,
                    )
                }
                TechnicalBadge(
                    text = conn.state.label,
                    dotColor = connectionColor(conn.state),
                    pulsing = isScanning || conn.state == BleConnectionState.CONNECTING,
                )
            }
        }

        // Exact GATT UUID Contract card
        item {
            StationCard {
                SectionLabel("GATT Target Specification")
                Spacer(modifier = Modifier.height(10.dp))
                SpecRow("DEVICE", StationProtocol.TARGET_DEVICE_NAME)
                SpecRow("SERVICE", StationProtocol.SERVICE_UUID)
                SpecRow("CHAR (RX)", StationProtocol.CHARACTERISTIC_UUID)
                SpecRow("CHAR (CMD)", StationProtocol.COMMAND_CHARACTERISTIC_UUID)
                SpecRow("FRAMING", "<<<PS ... PS>>> (MTU-chunked UTF-8)")
                SpecRow("NEGOTIATED MTU", "${conn.negotiatedMtu} B (chunk ${maxOf(16, conn.negotiatedMtu - 3)} B)")
            }
        }

        // Scan / Connect controls
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PrimaryPillButton(
                    text = if (isScanning) "Stop Scan" else "Scan BLE",
                    icon = if (isScanning) Icons.Rounded.Stop else Icons.Rounded.BluetoothSearching,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ble_scan_button"),
                    onClick = if (isScanning) onStopScan else onStartScan,
                )
                OutlineActionButton(
                    text = if (isConnected) "Disconnect" else "Reconnect",
                    icon = if (isConnected) Icons.Rounded.Close else Icons.Rounded.Refresh,
                    accentColor = if (isConnected) SignalRed else CrispWhite,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ble_connect_toggle_button"),
                    onClick = if (isConnected) onDisconnect else onReconnect,
                )
            }
        }

        if (!conn.isBluetoothEnabled) {
            item {
                StationCard(borderColor = SignalRed.copy(alpha = 0.5f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Bluetooth is turned off.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SignalRed,
                        )
                        OutlineActionButton(
                            text = "Open BT",
                            onClick = onOpenBluetoothSettings,
                        )
                    }
                }
            }
        }

        // Discovered devices
        item {
            SectionLabel(
                text = "Nearby BLE Devices (${conn.discoveredDevices.size})",
                accentDot = if (isScanning) StatusAmber else SignalRed,
            )
        }

        if (conn.discoveredDevices.isEmpty()) {
            item {
                StationCard {
                    Text(
                        text = if (isScanning) {
                            "Scanning for PHONE STATION advertising service ${StationProtocol.SERVICE_UUID.take(8)}..."
                        } else {
                            "No devices discovered yet. Power on your ESP32 running Phone Station firmware and tap SCAN BLE."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }
        } else {
            items(conn.discoveredDevices, key = { it.address }) { device ->
                val isMatch = device.matchesTargetName || device.advertisesTargetService
                val isThisConnected = isConnected &&
                    conn.connectedDeviceAddress.equals(device.address, ignoreCase = true)

                StationCard(
                    borderColor = when {
                        isThisConnected -> StatusEmerald.copy(alpha = 0.6f)
                        isMatch -> SignalRed.copy(alpha = 0.6f)
                        else -> BorderHairline
                    },
                    onClick = { onConnectDevice(device) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = device.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CrispWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (isThisConnected) {
                                    TechnicalBadge(
                                        text = "ACTIVE",
                                        textColor = StatusEmerald,
                                        bgColor = StatusEmeraldDim,
                                    )
                                } else if (isMatch) {
                                    TechnicalBadge(
                                        text = "MATCH",
                                        textColor = CrispWhite,
                                        bgColor = SignalRed,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "${device.address} • ${device.rssi} dBm",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                            )
                        }
                        SignalBars(rssi = device.rssi)
                    }
                }
            }
        }

        // Live outgoing payload inspector
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel("Protocol Payload (KEY:VALUE)")
                OutlineActionButton(
                    text = "Send",
                    icon = Icons.Rounded.Send,
                    modifier = Modifier.testTag("ble_send_packet_button"),
                    onClick = onSendNow,
                )
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceGraphite)
                    .border(1.dp, BorderHairline, RoundedCornerShape(12.dp))
                    .padding(14.dp),
            ) {
                Text(
                    text = state.livePayloadPreview,
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusEmerald,
                )
                Spacer(modifier = Modifier.height(8.dp))
                val framedBytes = StationProtocol.wrapFrame(state.livePayloadPreview).toByteArray().size
                val chunkCount = StationProtocol.fragmentForMtu(
                    StationProtocol.wrapFrame(state.livePayloadPreview),
                    conn.negotiatedMtu,
                ).size
                Text(
                    text = "FRAME: $framedBytes bytes • $chunkCount BLE chunk(s) @ MTU ${conn.negotiatedMtu}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
            }
        }

        // Transmission & Diagnostics Log
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel("Diagnostics Log (${conn.logs.size})")
                IconButton(
                    onClick = onClearLogs,
                    modifier = Modifier.testTag("ble_clear_logs_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Clear diagnostics log",
                        tint = TextSecondary,
                    )
                }
            }
        }

        if (conn.logs.isEmpty()) {
            item {
                StationCard {
                    Text(
                        text = "BLE events, MTU negotiations, fragment transmissions, and errors will appear here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
            }
        } else {
            items(conn.logs, key = { it.id }) { entry ->
                val dirColor = when (entry.direction) {
                    "TX" -> StatusEmerald
                    "ERR" -> SignalRed
                    else -> StatusAmber
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(SurfaceGraphite)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatClockTime(entry.timestampMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                    Text(
                        text = entry.direction,
                        style = MaterialTheme.typography.labelSmall,
                        color = dirColor,
                    )
                    Text(
                        text = entry.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = CrispWhite,
                        modifier = Modifier.weight(1f),
                    )
                    if (entry.bytes > 0) {
                        Text(
                            text = "${entry.bytes}B",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(10.dp)) }
    }
}

@Composable
private fun SpecRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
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
            modifier = Modifier.padding(start = 12.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

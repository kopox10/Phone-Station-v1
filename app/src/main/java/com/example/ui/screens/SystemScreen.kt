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
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.MobileDataState
import com.example.ui.components.OutlineActionButton
import com.example.ui.components.PrimaryPillButton
import com.example.ui.components.SectionLabel
import com.example.ui.components.StationCard
import com.example.ui.components.TechnicalBadge
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.SignalRed
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusEmeraldDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.PhoneStationUiState

@Composable
fun SystemScreen(
    state: PhoneStationUiState,
    onStartService: () -> Unit,
    onStopService: () -> Unit,
    onShowFirmware: () -> Unit,
    onShowBuildGuide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tel = state.telemetry
    val running = state.connection.isServiceRunning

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
                        text = "SYSTEM",
                        style = MaterialTheme.typography.displayMedium,
                        color = CrispWhite,
                    )
                    Text(
                        text = "HARDWARE & SERVICE // ESP32-WROOM-32",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextMuted,
                    )
                }
                TechnicalBadge(
                    text = if (running) "SVC ON" else "SVC OFF",
                    dotColor = if (running) StatusEmerald else TextMuted,
                    bgColor = if (running) StatusEmeraldDim else MaterialTheme.colorScheme.surface,
                    textColor = if (running) StatusEmerald else TextSecondary,
                )
            }
        }

        // Background Foreground Service control
        item {
            StationCard(
                borderColor = if (running) StatusEmerald.copy(alpha = 0.45f) else BorderHairline,
            ) {
                SectionLabel(
                    text = "Background Service (connectedDevice)",
                    accentDot = if (running) StatusEmerald else TextMuted,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (running) {
                        "Foreground BLE service is active with a persistent status notification so data sync continues when the screen is off."
                    } else {
                        "Start the foreground service to keep BLE telemetry syncing within Android's supported background execution limits."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Note: Android battery optimization may still throttle background tasks on some devices; unlimited background execution is never guaranteed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PrimaryPillButton(
                        text = "Start Service",
                        icon = Icons.Rounded.PlayArrow,
                        containerColor = if (running) MaterialTheme.colorScheme.secondaryContainer else SignalRed,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("start_service_button"),
                        onClick = onStartService,
                    )
                    OutlineActionButton(
                        text = "Stop Service",
                        icon = Icons.Rounded.Stop,
                        accentColor = if (running) SignalRed else TextMuted,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("stop_service_button"),
                        onClick = onStopService,
                    )
                }
            }
        }

        // Honest Mobile Data Status card
        item {
            StationCard(
                borderColor = if (tel.mobileData.isRestrictedByOs) {
                    StatusAmber.copy(alpha = 0.5f)
                } else {
                    BorderHairline
                },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionLabel(
                        text = "Mobile Data Status",
                        accentDot = when (tel.mobileData.state) {
                            MobileDataState.ON -> StatusEmerald
                            MobileDataState.RESTRICTED -> StatusAmber
                            else -> SignalRed
                        },
                    )
                    TechnicalBadge(
                        text = tel.mobileData.state.label,
                        textColor = when (tel.mobileData.state) {
                            MobileDataState.ON -> StatusEmerald
                            MobileDataState.RESTRICTED -> StatusAmber
                            else -> CrispWhite
                        },
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = tel.mobileData.detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                InfoRow("DETECTION", tel.mobileData.detectionMethod)
                InfoRow("TOGGLE CAPABILITY", "Read-only (Android security restriction)")
            }
        }

        // Smartphone profile
        item {
            StationCard {
                SectionLabel("Smartphone Telemetry Source")
                Spacer(modifier = Modifier.height(8.dp))
                InfoRow("DEVICE", tel.deviceName)
                InfoRow("OS VERSION", tel.androidVersionLabel)
                InfoRow("TIMEZONE", tel.clock.timezoneId)
                InfoRow("CLOCK / DATE", "${tel.clock.timeText} • ${tel.clock.dateText}")
                InfoRow(
                    "BATTERY",
                    "${tel.battery.levelPercent}% (${tel.battery.chargingSource})"
                )
            }
        }

        // ESP32 Hardware Pinout + 3.3V safety notice
        item {
            StationCard {
                SectionLabel("ESP32-WROOM-32 Hardware Pinout")
                Spacer(modifier = Modifier.height(8.dp))
                InfoRow("LCD 16x2 I2C", "Address 0x27")
                InfoRow("LCD SDA / SCL", "GPIO 21 / GPIO 22")
                InfoRow("HW-504 VRX", "GPIO 32 (ADC)")
                InfoRow("HW-504 VRY", "GPIO 33 (ADC)")
                InfoRow("HW-504 SW", "GPIO 25 (INPUT_PULLUP)")
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = "Safety warning",
                        tint = StatusAmber,
                    )
                    Text(
                        text = "3.3V I2C SAFETY: Do NOT connect 5V I2C pull-up resistors directly to ESP32 GPIO 21/22. Use a bidirectional 3.3V/5V I2C logic level shifter (or remove the backpack's 5V pull-ups and pull up to 3.3V).",
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusAmber,
                    )
                }
            }
        }

        // Embedded ESP32 Firmware & Build/Install Guide
        item {
            SectionLabel("Deliverables & Documentation")
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PrimaryPillButton(
                    text = "ESP32 Code",
                    icon = Icons.Rounded.Code,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("open_esp32_firmware_button"),
                    onClick = onShowFirmware,
                )
                OutlineActionButton(
                    text = "Setup Guide",
                    icon = Icons.Rounded.Description,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("open_setup_guide_button"),
                    onClick = onShowBuildGuide,
                )
            }
        }

        item { Spacer(modifier = Modifier.height(10.dp)) }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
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
        )
    }
}

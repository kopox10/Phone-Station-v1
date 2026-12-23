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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.components.PrimaryPillButton
import com.example.ui.components.SectionLabel
import com.example.ui.components.StationCard
import com.example.ui.components.TechnicalBadge
import com.example.ui.components.formatClockTime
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
fun NotificationsScreen(
    state: PhoneStationUiState,
    onOpenNotificationAccess: () -> Unit,
    onToggleShareNotifications: (Boolean) -> Unit,
    onToggleMutedPackage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val granted = state.permissions.notificationListenerGranted
    val items = state.telemetry.notifications
    val mutedSet = state.settings.mutedNotificationPackages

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
                        text = "NOTIFICATIONS",
                        style = MaterialTheme.typography.displayMedium,
                        color = CrispWhite,
                    )
                    Text(
                        text = "COUNT: ${if (granted) items.size else 0} // FULL TEXT STREAM",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextMuted,
                    )
                }
                TechnicalBadge(
                    text = if (granted) "GRANTED" else "LOCKED",
                    dotColor = if (granted) StatusEmerald else StatusAmber,
                    bgColor = if (granted) StatusEmeraldDim else MaterialTheme.colorScheme.surface,
                    textColor = if (granted) StatusEmerald else StatusAmber,
                )
            }
        }

        // Permission & privacy card
        item {
            StationCard(
                borderColor = if (granted) BorderHairline else StatusAmber.copy(alpha = 0.55f),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = null,
                        tint = if (granted) StatusEmerald else StatusAmber,
                    )
                    SectionLabel(
                        text = "Notification Listener Access",
                        accentDot = if (granted) StatusEmerald else StatusAmber,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (granted) {
                        "Access is active. Only non-ongoing notifications are read, and nothing is sent to the ESP32 unless sharing is enabled."
                    } else {
                        "Android requires explicit Notification Access before this app can read incoming alerts or active media sessions. No notification content is ever read or sent without your approval."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(modifier = Modifier.height(12.dp))
                PrimaryPillButton(
                    text = if (granted) "Manage Access" else "Grant Notification Access",
                    containerColor = if (granted) MaterialTheme.colorScheme.secondaryContainer else SignalRed,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_notification_access_button"),
                    onClick = onOpenNotificationAccess,
                )
            }
        }

        // Sharing toggle
        item {
            StationCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Send notifications to ESP32",
                            style = MaterialTheme.typography.titleMedium,
                            color = CrispWhite,
                        )
                        Text(
                            text = "Transmits NOTIF_COUNT and full latest NOTIF:App|Content",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                    Switch(
                        checked = state.settings.shareNotifications,
                        onCheckedChange = onToggleShareNotifications,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = CrispWhite,
                            checkedTrackColor = SignalRed,
                        ),
                        modifier = Modifier.testTag("share_notifications_switch"),
                    )
                }
            }
        }

        item {
            SectionLabel("Active Queue (${items.size})")
        }

        if (!granted) {
            item {
                StationCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsOff,
                            contentDescription = null,
                            tint = TextMuted,
                        )
                        Text(
                            text = "Grant Notification Access above to mirror live phone notifications onto LCD Page 2.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                }
            }
        } else if (items.isEmpty()) {
            item {
                StationCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = TextMuted,
                        )
                        Text(
                            text = "No active notifications right now. Incoming alerts appear here automatically and scroll across LCD Page 2.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                }
            }
        } else {
            items(items, key = { it.key }) { item ->
                val isMuted = item.packageName.lowercase() in mutedSet
                StationCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TechnicalBadge(
                                text = if (isMuted) "${item.appName} • MUTED" else item.appName,
                                dotColor = if (isMuted) TextMuted else SignalRed,
                            )
                            Text(
                                text = formatClockTime(item.postTimeMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                            )
                        }
                        IconButton(
                            onClick = { onToggleMutedPackage(item.packageName) },
                            modifier = Modifier.testTag("notif_mute_button_${item.packageName}"),
                        ) {
                            Icon(
                                imageVector = if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                contentDescription = if (isMuted) "Unmute ${item.appName} on LCD" else "Mute ${item.appName} on LCD",
                                tint = if (isMuted) StatusAmber else TextSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    if (item.title.isNotBlank()) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = CrispWhite,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                    }
                    Text(
                        text = item.content.ifBlank { "No text preview exposed by app" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(10.dp)) }
    }
}

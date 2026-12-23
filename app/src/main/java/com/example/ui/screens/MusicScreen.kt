package com.example.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.components.OutlineActionButton
import com.example.ui.components.SectionLabel
import com.example.ui.components.StationCard
import com.example.ui.components.TechnicalBadge
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.SignalRed
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.PhoneStationUiState

@Composable
fun MusicScreen(
    state: PhoneStationUiState,
    onOpenNotificationAccess: () -> Unit,
    onToggleShareMusic: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val media = state.telemetry.media
    val granted = state.permissions.notificationListenerGranted
    val isPlaying = media.isPlaying && media.title != "Nothing playing"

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
                        text = "MUSIC",
                        style = MaterialTheme.typography.displayMedium,
                        color = CrispWhite,
                    )
                    Text(
                        text = "MEDIASESSION // LCD PAGE 5",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextMuted,
                    )
                }
                TechnicalBadge(
                    text = if (isPlaying) "PLAYING" else "IDLE",
                    dotColor = if (isPlaying) SignalRed else TextMuted,
                    pulsing = isPlaying,
                )
            }
        }

        // Main Now Playing card
        item {
            StationCard(
                borderColor = if (isPlaying) SignalRed.copy(alpha = 0.55f) else BorderHairline,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionLabel(
                        text = if (media.sourceApp.isNotBlank()) media.sourceApp else "Active Session",
                        accentDot = if (isPlaying) SignalRed else TextMuted,
                    )
                    DotEqualizer(active = isPlaying)
                }

                Spacer(modifier = Modifier.height(20.dp))

                Icon(
                    imageVector = when {
                        isPlaying -> Icons.Rounded.MusicNote
                        media.hasActiveSession -> Icons.Rounded.Album
                        else -> Icons.Rounded.MusicOff
                    },
                    contentDescription = "Media playback state",
                    tint = if (isPlaying) SignalRed else TextMuted,
                    modifier = Modifier.height(36.dp).width(36.dp),
                )

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = media.title.ifBlank { "Nothing playing" },
                    style = MaterialTheme.typography.headlineMedium,
                    color = CrispWhite,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = when {
                        media.artist.isNotBlank() -> media.artist
                        media.title == "Nothing playing" -> "Start playback in Spotify, YouTube Music, or any MediaSession app."
                        else -> "Artist metadata not exposed by player"
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextSecondary,
                )

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "STATE: ${if (isPlaying) "ACTIVE PLAYBACK" else if (media.hasActiveSession) "PAUSED / NO META" else "NO SESSION"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isPlaying) StatusEmerald else TextMuted,
                    )
                    Text(
                        text = "BLE TX: ${if (state.settings.shareMusic) "ON" else "OFF"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.settings.shareMusic) CrispWhite else TextMuted,
                    )
                }
            }
        }

        if (!granted) {
            item {
                StationCard(borderColor = StatusAmber.copy(alpha = 0.5f)) {
                    SectionLabel("MediaSession Access Needed", accentDot = StatusAmber)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Android binds active MediaSession inspection to Notification Listener access. Enable it once so song title and artist can be read automatically.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlineActionButton(
                        text = "Open Notification Access",
                        accentColor = StatusAmber,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("music_open_notif_access_button"),
                        onClick = onOpenNotificationAccess,
                    )
                }
            }
        }

        item {
            StationCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Share music metadata",
                            style = MaterialTheme.typography.titleMedium,
                            color = CrispWhite,
                        )
                        Text(
                            text = "Sends SONG and ARTIST fields to ESP32 LCD Page 5",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                    Switch(
                        checked = state.settings.shareMusic,
                        onCheckedChange = onToggleShareMusic,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = CrispWhite,
                            checkedTrackColor = SignalRed,
                        ),
                        modifier = Modifier.testTag("share_music_switch"),
                    )
                }
            }
        }

        item {
            StationCard {
                SectionLabel("Compatibility Note")
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Not every media app publishes full title and artist tags through Android MediaSession. Missing fields are handled gracefully and reported as \"Nothing playing\" when no track is active.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
        }
    }
}

@Composable
private fun DotEqualizer(active: Boolean) {
    val transition = rememberInfiniteTransition(label = "eq")
    val heights = List(5) { idx ->
        if (active) {
            val anim by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 360 + idx * 95),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "eq_bar_$idx",
            )
            anim
        } else {
            0.2f
        }
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.height(22.dp),
    ) {
        heights.forEach { frac ->
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height((4 + frac * 16).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (active) SignalRed else BorderHairline),
            )
        }
    }
}

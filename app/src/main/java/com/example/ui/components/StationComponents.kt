package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BleConnectionState
import com.example.model.StationConnectionSnapshot
import com.example.model.StationSettings
import com.example.model.StationTelemetry
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.BorderStrong
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LcdBacklight
import com.example.ui.theme.LcdBezel
import com.example.ui.theme.LcdPixelOn
import com.example.ui.theme.PitchBlack
import com.example.ui.theme.SignalRed
import com.example.ui.theme.SignalRedDim
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceGraphite
import com.example.ui.theme.SurfaceObsidian
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StatusLed(
    color: Color,
    pulsing: Boolean = false,
    size: Dp = 8.dp,
    modifier: Modifier = Modifier,
) {
    val alpha = if (pulsing) {
        val transition = rememberInfiniteTransition(label = "led_pulse")
        val anim by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.28f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 750),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "led_alpha",
        )
        anim
    } else {
        1f
    }

    Box(
        modifier = modifier
            .size(size)
            .alpha(alpha)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
fun connectionColor(state: BleConnectionState): Color = when (state) {
    BleConnectionState.CONNECTED -> StatusEmerald
    BleConnectionState.SCANNING,
    BleConnectionState.CONNECTING,
    BleConnectionState.DISCOVERING -> StatusAmber
    BleConnectionState.ERROR -> SignalRed
    BleConnectionState.DISCONNECTED -> TextMuted
}

@Composable
fun StationCard(
    modifier: Modifier = Modifier,
    borderColor: Color = BorderHairline,
    backgroundColor: Color = SurfaceObsidian,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(16.dp),
        color = backgroundColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content,
        )
    }
}

@Composable
fun SectionLabel(
    text: String,
    accentDot: Color = SignalRed,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(accentDot),
        )
        Text(
            text = text.uppercase(Locale.getDefault()),
            style = MaterialTheme.typography.titleSmall,
            color = TextSecondary,
        )
    }
}

@Composable
fun TechnicalBadge(
    text: String,
    textColor: Color = CrispWhite,
    bgColor: Color = SurfaceElevated,
    borderColor: Color = BorderHairline,
    dotColor: Color? = null,
    pulsing: Boolean = false,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (dotColor != null) {
            StatusLed(color = dotColor, pulsing = pulsing, size = 6.dp)
        }
        Text(
            text = text.uppercase(Locale.getDefault()),
            style = MaterialTheme.typography.labelMedium,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun TelemetryTile(
    label: String,
    value: String,
    subtitle: String? = null,
    icon: ImageVector,
    accentColor: Color = CrispWhite,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    StationCard(
        modifier = modifier,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label.uppercase(Locale.getDefault()),
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (accentColor == CrispWhite) TextSecondary else accentColor,
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            color = accentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun SignalBars(
    rssi: Int,
    modifier: Modifier = Modifier,
) {
    val activeBars = when {
        rssi >= -60 -> 4
        rssi >= -72 -> 3
        rssi >= -84 -> 2
        else -> 1
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (i in 1..4) {
            val h = (5 + i * 3).dp
            val color = when {
                i > activeBars -> BorderHairline
                activeBars >= 3 -> StatusEmerald
                activeBars == 2 -> StatusAmber
                else -> SignalRed
            }
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(h)
                    .clip(RoundedCornerShape(1.dp))
                    .background(color),
            )
        }
    }
}

/**
 * Interactive 16x2 I2C LCD hardware preview mirroring exactly what the ESP32 displays
 * on all 5 joystick-controlled pages.
 */
@Composable
fun Lcd16x2MirrorCard(
    pageIndex: Int,
    telemetry: StationTelemetry,
    connection: StationConnectionSnapshot,
    settings: StationSettings,
    onStepPage: (Int) -> Unit,
    onHomePage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pageTitles = listOf("HOME", "NOTIFS", "BATTERY", "SYSTEM", "MUSIC")
    val safePage = pageIndex.coerceIn(0, 4)

    val (rawLine1, rawLine2) = remember(safePage, telemetry, connection, settings) {
        computeLcdLines(safePage, telemetry, connection, settings)
    }

    val isQuiet = com.example.protocol.StationProtocol.isWithinQuietHours(telemetry.clock.timeText, settings)
    val isLowBatAlert = settings.lowBatteryFlashEnabled &&
        settings.shareBattery &&
        !telemetry.battery.isCharging &&
        telemetry.battery.levelPercent <= settings.lowBatteryThreshold

    var scrollOffset by remember(safePage, rawLine2, settings.scrollSpeed, settings.marqueeWrap) {
        mutableIntStateOf(0)
    }
    LaunchedEffect(rawLine2, safePage, settings.scrollSpeed, settings.marqueeWrap) {
        scrollOffset = 0
        if (rawLine2.length > 16) {
            val stepMs = settings.scrollSpeed.intervalMs
            val limit = if (settings.marqueeWrap) rawLine2.length + 3 else (rawLine2.length - 16).coerceAtLeast(1) + 1
            while (true) {
                delay(1200L)
                while (true) {
                    delay(stepMs)
                    scrollOffset = (scrollOffset + 1) % limit
                    if (scrollOffset == 0) break
                }
            }
        }
    }

    LaunchedEffect(settings.autoCycleSeconds) {
        if (settings.autoCycleSeconds > 0) {
            while (true) {
                delay(settings.autoCycleSeconds * 1000L)
                onStepPage(1)
            }
        }
    }

    val line1 = rawLine1.take(16).padEnd(16, ' ')
    val line2 = if (rawLine2.length <= 16) {
        rawLine2.padEnd(16, ' ')
    } else if (settings.marqueeWrap) {
        val padded = "$rawLine2   "
        buildString {
            for (i in 0 until 16) {
                append(padded[(scrollOffset + i) % padded.length])
            }
        }
    } else {
        rawLine2.drop(scrollOffset).take(16).padEnd(16, ' ')
    }

    val borderCol by animateColorAsState(
        targetValue = when {
            isLowBatAlert -> SignalRed
            connection.state == BleConnectionState.CONNECTED -> BorderStrong
            else -> BorderHairline
        },
        label = "lcd_border",
    )

    val backlightAlpha = if (isQuiet) 0.35f else 1f
    val statusBadgeText = buildString {
        append("0x27 I2C")
        if (isQuiet) append(" • QUIET")
        else if (isLowBatAlert) append(" • LOW BAT")
        else if (settings.autoCycleSeconds > 0) append(" • CYCLE ${settings.autoCycleSeconds}S")
    }

    StationCard(
        modifier = modifier,
        borderColor = borderCol,
        backgroundColor = SurfaceObsidian,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusLed(
                    color = connectionColor(connection.state),
                    pulsing = connection.state == BleConnectionState.SCANNING ||
                        connection.state == BleConnectionState.CONNECTING,
                    size = 7.dp,
                )
                Text(
                    text = "LCD 16x2 • P${safePage + 1} ${pageTitles[safePage]}",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                )
            }
            Text(
                text = statusBadgeText,
                style = MaterialTheme.typography.labelSmall,
                color = if (isLowBatAlert) SignalRed else TextMuted,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Authentic retro hardware bezel + 16x2 character matrix
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(LcdBezel)
                .border(1.dp, BorderStrong, RoundedCornerShape(10.dp))
                .padding(6.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(LcdBacklight.copy(alpha = backlightAlpha))
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LcdRow(line1)
                LcdRow(line2)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Simulated HW-504 joystick page controls + page indicator dots
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(5) { idx ->
                    Box(
                        modifier = Modifier
                            .height(5.dp)
                            .width(if (idx == safePage) 18.dp else 5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (idx == safePage) SignalRed else BorderStrong),
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onStepPage(-1) },
                    modifier = Modifier.testTag("lcd_prev_page_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = "Previous LCD page",
                        tint = CrispWhite,
                        modifier = Modifier.size(22.dp),
                    )
                }
                IconButton(
                    onClick = onHomePage,
                    modifier = Modifier.testTag("lcd_home_page_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Home,
                        contentDescription = "LCD default page",
                        tint = if (safePage == settings.defaultPage) SignalRed else TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = { onStepPage(1) },
                    modifier = Modifier.testTag("lcd_next_page_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Next LCD page",
                        tint = CrispWhite,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LcdRow(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        text.forEach { ch ->
            Text(
                text = ch.toString(),
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                lineHeight = 18.sp,
                color = LcdPixelOn,
            )
        }
    }
}

private fun computeLcdLines(
    pageIndex: Int,
    telemetry: StationTelemetry,
    connection: StationConnectionSnapshot,
    settings: StationSettings,
): Pair<String, String> {
    return when (pageIndex) {
        0 -> { // HOME
            val bat = if (settings.shareBattery) "${telemetry.battery.levelPercent}%" else "--%"
            val timeStr = com.example.protocol.StationProtocol.formatClockForDisplay(
                telemetry.clock.timeText,
                settings.use24HourClock,
            )
            val spaces = (16 - timeStr.length - bat.length).coerceAtLeast(1)
            val line1 = if (settings.showDateOnHome) telemetry.clock.dateText else "PHONE STATION"
            val line2 = timeStr + " ".repeat(spaces) + bat
            line1 to line2
        }
        1 -> { // NOTIFICATIONS
            if (!telemetry.notificationAccessGranted) {
                "NOTIFS: LOCKED" to "Grant access"
            } else if (!settings.shareNotifications) {
                "NOTIFS: PAUSED" to "Sharing disabled"
            } else {
                val filtered = com.example.protocol.StationProtocol.filterNotifications(
                    telemetry.notifications,
                    settings,
                )
                val count = filtered.size
                val latest = filtered.firstOrNull()
                if (latest == null) {
                    if (telemetry.notifications.isNotEmpty() && settings.mutedNotificationPackages.isNotEmpty()) {
                        "NOTIFS: 0" to "Filtered apps"
                    } else {
                        "NOTIFS: 0" to "No active alerts"
                    }
                } else {
                    "N:$count ${latest.appName}" to latest.combinedContent
                }
            }
        }
        2 -> { // BATTERY
            val bat = if (settings.shareBattery) "${telemetry.battery.levelPercent}%" else "HIDDEN"
            val chargeFlag = if (telemetry.battery.isCharging && settings.shareBattery) " CHG" else ""
            "BAT: $bat$chargeFlag" to telemetry.deviceName
        }
        3 -> { // SYSTEM
            val isLinked = connection.state == BleConnectionState.CONNECTED
            val dataStr = if (settings.shareMobileData) telemetry.mobileData.state.protocolValue else "--"
            val line1 = if (isLinked) "BLE: OK    [SW]" else "BLE: WAIT"
            val line2 = if (isLinked) "DATA:$dataStr   HS:SW" else "DATA: $dataStr"
            line1 to line2
        }
        else -> { // MUSIC
            if (!settings.shareMusic) {
                "MUSIC: PAUSED" to "Sharing disabled"
            } else {
                val artist = telemetry.media.artist.ifBlank {
                    if (telemetry.media.title == "Nothing playing") "IDLE" else "Unknown artist"
                }
                artist to telemetry.media.title.ifBlank { "Nothing playing" }
            }
        }
    }
}

@Composable
fun PrimaryPillButton(
    text: String,
    icon: ImageVector? = null,
    containerColor: Color = SignalRed,
    contentColor: Color = CrispWhite,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier
            .height(48.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text.uppercase(Locale.getDefault()),
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun OutlineActionButton(
    text: String,
    icon: ImageVector? = null,
    accentColor: Color = CrispWhite,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier
            .height(48.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = SurfaceGraphite,
        border = BorderStroke(1.dp, BorderStrong),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text.uppercase(Locale.getDefault()),
                style = MaterialTheme.typography.labelLarge,
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

fun formatClockTime(timestampMs: Long?): String {
    if (timestampMs == null || timestampMs <= 0L) return "Never"
    val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    return fmt.format(Date(timestampMs))
}

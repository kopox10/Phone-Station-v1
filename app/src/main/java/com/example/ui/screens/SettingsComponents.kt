package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.model.PhoneNotificationItem
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.BorderStrong
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.SignalRed
import com.example.ui.theme.SignalRedDim
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceGraphite
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary
import java.util.Locale

@Composable
internal fun ToggleSettingRow(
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
internal fun <T> OptionChipRow(
    title: String,
    subtitle: String,
    options: List<Pair<T, String>>,
    selected: T,
    testTagPrefix: String,
    onSelect: (T) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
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
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) SignalRedDim else SurfaceGraphite)
                        .border(
                            width = 1.dp,
                            color = if (isSelected) SignalRed else BorderStrong,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .clickable { onSelect(value) }
                        .padding(horizontal = 14.dp)
                        .testTag("${testTagPrefix}_${label.lowercase(Locale.ROOT).replace(" ", "_")}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isSelected) CrispWhite else TextSecondary,
                    )
                }
            }
        }
    }
}

@Composable
internal fun HourStepper(
    label: String,
    hour: Int,
    testTagPrefix: String,
    onHourChange: (Int) -> Unit,
) {
    val formatted = String.format(Locale.US, "%02d:00", hour.coerceIn(0, 23))
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceGraphite)
            .border(1.dp, BorderHairline, RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text(
            text = label.uppercase(Locale.ROOT),
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            IconButton(
                onClick = { onHourChange((hour + 23) % 24) },
                modifier = Modifier.testTag("${testTagPrefix}_minus"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = "Decrease $label hour",
                    tint = CrispWhite,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = formatted,
                style = MaterialTheme.typography.titleMedium,
                color = CrispWhite,
            )
            IconButton(
                onClick = { onHourChange((hour + 1) % 24) },
                modifier = Modifier.testTag("${testTagPrefix}_plus"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Increase $label hour",
                    tint = CrispWhite,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NotificationFilterSection(
    activeNotifications: List<PhoneNotificationItem>,
    mutedPackages: Set<String>,
    onTogglePackage: (String) -> Unit,
    onAddPackage: (String) -> Unit,
    onRemovePackage: (String) -> Unit,
) {
    var manualPkg by remember { mutableStateOf("") }
    val seenApps = remember(activeNotifications) {
        activeNotifications
            .distinctBy { it.packageName.lowercase(Locale.ROOT) }
            .sortedBy { it.appName.lowercase(Locale.ROOT) }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Filter noisy apps from the ESP32 LCD without silencing them on your phone.",
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = manualPkg,
                onValueChange = { manualPkg = it },
                placeholder = {
                    Text(
                        text = "e.g. com.instagram.android",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = CrispWhite),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (manualPkg.isNotBlank()) {
                            onAddPackage(manualPkg)
                            manualPkg = ""
                        }
                    }
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SignalRed,
                    unfocusedBorderColor = BorderStrong,
                    cursorColor = SignalRed,
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("mute_package_input"),
            )
            Surface(
                modifier = Modifier
                    .size(48.dp)
                    .clickable {
                        if (manualPkg.isNotBlank()) {
                            onAddPackage(manualPkg)
                            manualPkg = ""
                        }
                    }
                    .testTag("mute_package_add_button"),
                shape = RoundedCornerShape(12.dp),
                color = if (manualPkg.isNotBlank()) SignalRed else SurfaceElevated,
                border = BorderStroke(1.dp, if (manualPkg.isNotBlank()) SignalRed else BorderStrong),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Mute package",
                        tint = CrispWhite,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        if (mutedPackages.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "MUTED (${mutedPackages.size})",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                mutedPackages.sorted().forEach { pkg ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SignalRedDim,
                        border = BorderStroke(1.dp, SignalRed.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { onRemovePackage(pkg) }
                            .testTag("unmute_chip_$pkg"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = pkg,
                                style = MaterialTheme.typography.labelSmall,
                                color = CrispWhite,
                            )
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Unmute $pkg",
                                tint = CrispWhite,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
        }

        if (seenApps.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "ACTIVE APPS",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            seenApps.forEach { notif ->
                val isMuted = mutedPackages.contains(notif.packageName.lowercase(Locale.ROOT))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = notif.appName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isMuted) TextMuted else CrispWhite,
                        )
                        Text(
                            text = notif.packageName,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                    }
                    Switch(
                        checked = !isMuted,
                        onCheckedChange = { onTogglePackage(notif.packageName) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = CrispWhite,
                            checkedTrackColor = StatusEmerald,
                        ),
                        modifier = Modifier.testTag("filter_app_switch_${notif.packageName}"),
                    )
                }
            }
        }
    }
}

@Composable
internal fun DiagCheckRow(label: String, granted: Boolean) {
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
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(2.dp))
            Text(
                text = if (granted) "OK" else "MISSING",
                style = MaterialTheme.typography.labelSmall,
                color = if (granted) StatusEmerald else StatusAmber,
            )
        }
    }
}

@Composable
internal fun DiagStatRow(label: String, value: String) {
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

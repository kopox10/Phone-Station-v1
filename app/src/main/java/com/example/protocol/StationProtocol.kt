package com.example.protocol

import com.example.model.PhoneNotificationItem
import com.example.model.StationSettings
import com.example.model.StationTelemetry
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Shared BLE GATT contract and framing protocol between Phone Station V1 Android app
 * and the ESP32-WROOM-32 firmware.
 */
object StationProtocol {
    const val TARGET_DEVICE_NAME = "PHONE STATION"
    const val SERVICE_UUID = "12345678-1234-1234-1234-123456789000"
    const val CHARACTERISTIC_UUID = "12345678-1234-1234-1234-123456789001"
    const val COMMAND_CHARACTERISTIC_UUID = "12345678-1234-1234-1234-123456789002"
    const val CCCD_UUID = "00002902-0000-1000-8000-00805f9b34fb"

    const val CMD_TOGGLE_HOTSPOT = "CMD:TOGGLE_HOTSPOT"

    const val PREFERRED_MTU = 247
    const val DEFAULT_MTU = 23
    const val ATT_HEADER_BYTES = 3
    const val MIN_CHUNK_BYTES = 16

    const val FRAME_START = "<<<PS\n"
    const val FRAME_END = "\nPS>>>\n"

    /**
     * Strips line breaks and control characters from values so KEY:VALUE\n parsing
     * remains unambiguous without silently truncating long notification messages.
     */
    fun sanitizeValue(raw: String): String {
        return raw
            .replace("\r\n", " ")
            .replace("\n", " ")
            .replace("\r", " ")
            .replace(Regex("[\\u0000-\\u001F\\u007F]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Replaces pipe characters inside notification app/content so `NOTIF:App|Content`
     * always splits cleanly on the first '|'.
     */
    fun sanitizeNotificationApp(appName: String): String {
        return sanitizeValue(appName).replace("|", "/")
    }

    /**
     * Formats a 24-hour "HH:mm" clock string as either 24h or compact 12h ("9:30 PM").
     * Leaves non-HH:mm strings untouched.
     */
    fun formatClockForDisplay(rawTime: String, use24HourClock: Boolean): String {
        val cleaned = sanitizeValue(rawTime)
        if (use24HourClock) return cleaned
        val parts = cleaned.split(":")
        if (parts.size != 2) return cleaned
        val hour24 = parts[0].toIntOrNull() ?: return cleaned
        val minute = parts[1].toIntOrNull() ?: return cleaned
        if (hour24 !in 0..23 || minute !in 0..59) return cleaned
        val suffix = if (hour24 >= 12) "PM" else "AM"
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        return String.format(Locale.US, "%d:%02d %s", hour12, minute, suffix)
    }

    /**
     * Returns true if the current local 24h time falls inside the configured quiet hours window.
     * Correctly handles overnight ranges (e.g., 22:00 -> 07:00).
     */
    fun isWithinQuietHours(raw24HourTime: String, settings: StationSettings): Boolean {
        if (!settings.quietHoursEnabled) return false
        val hour = raw24HourTime.substringBefore(':').trim().toIntOrNull() ?: return false
        val start = settings.quietHoursStartHour.coerceIn(0, 23)
        val end = settings.quietHoursEndHour.coerceIn(0, 23)
        if (start == end) return true
        return if (start < end) {
            hour in start until end
        } else {
            hour >= start || hour < end
        }
    }

    /**
     * Filters out notifications belonging to user-muted app package names.
     */
    fun filterNotifications(
        notifications: List<PhoneNotificationItem>,
        settings: StationSettings,
    ): List<PhoneNotificationItem> {
        if (settings.mutedNotificationPackages.isEmpty()) return notifications
        val mutedLower = settings.mutedNotificationPackages.map { it.trim().lowercase(Locale.ROOT) }.toSet()
        return notifications.filterNot { item ->
            item.packageName.trim().lowercase(Locale.ROOT) in mutedLower
        }
    }

    /**
     * Builds the exact newline-separated KEY:VALUE payload matching ESP32 firmware.
     */
    fun buildPayload(
        telemetry: StationTelemetry,
        settings: StationSettings,
    ): String {
        val lines = mutableListOf<String>()
        val formattedTime = formatClockForDisplay(telemetry.clock.timeText, settings.use24HourClock)

        lines.add("TIME:$formattedTime")
        lines.add("DATE:${sanitizeValue(telemetry.clock.dateText)}")

        if (settings.shareBattery) {
            lines.add("BAT:${telemetry.battery.levelPercent.coerceIn(0, 100)}")
            lines.add("CHG:${if (telemetry.battery.isCharging) 1 else 0}")
        } else {
            lines.add("BAT:--")
            lines.add("CHG:0")
        }

        if (settings.shareMobileData) {
            lines.add("DATA:${telemetry.mobileData.state.protocolValue}")
        } else {
            lines.add("DATA:--")
        }

        if (settings.shareNotifications && telemetry.notificationAccessGranted) {
            val filtered = filterNotifications(telemetry.notifications, settings)
            lines.add("NOTIF_COUNT:${filtered.size}")
            val latest = filtered.firstOrNull()
            if (latest != null) {
                val app = sanitizeNotificationApp(latest.appName)
                val body = sanitizeValue(latest.combinedContent)
                lines.add("NOTIF:$app|$body")
            } else {
                lines.add(
                    if (telemetry.notifications.isNotEmpty() && settings.mutedNotificationPackages.isNotEmpty()) {
                        "NOTIF:Filtered|All active alerts muted"
                    } else {
                        "NOTIF:None|No active notifications"
                    }
                )
            }
        } else {
            lines.add("NOTIF_COUNT:0")
            lines.add(
                if (!telemetry.notificationAccessGranted) {
                    "NOTIF:Access|Grant notification access"
                } else {
                    "NOTIF:Paused|Notification sharing off"
                }
            )
        }

        if (settings.shareMusic) {
            val song = sanitizeValue(telemetry.media.title).ifBlank { "Nothing playing" }
            val artist = sanitizeValue(telemetry.media.artist)
            lines.add("SONG:$song")
            lines.add("ARTIST:$artist")
        } else {
            lines.add("SONG:Sharing off")
            lines.add("ARTIST:")
        }

        lines.add("DEVICE:${sanitizeValue(telemetry.deviceName)}")

        // Synced ESP32 display & behavior configuration
        lines.add("BL_SLEEP:${settings.backlightSleepSeconds.coerceAtLeast(0)}")
        lines.add("QUIET:${if (isWithinQuietHours(telemetry.clock.timeText, settings)) 1 else 0}")
        lines.add("POPUP:${settings.notifPopupSeconds.coerceAtLeast(0)}")
        lines.add("CYCLE:${settings.autoCycleSeconds.coerceAtLeast(0)}")
        lines.add("SCROLL_MS:${settings.scrollSpeed.intervalMs}")
        lines.add("WRAP:${if (settings.marqueeWrap) 1 else 0}")
        lines.add("DATE_HOME:${if (settings.showDateOnHome) 1 else 0}")
        val lowBatValue = if (settings.lowBatteryFlashEnabled) settings.lowBatteryThreshold.coerceIn(5, 50) else 0
        lines.add("LOW_BAT:$lowBatValue")
        lines.add("DEF_PAGE:${settings.defaultPage.coerceIn(0, 4)}")

        return lines.joinToString("\n")
    }

    /**
     * Wraps a payload in start/end markers so the ESP32 can reliably reassemble
     * multi-MTU messages (including long notifications) before parsing.
     */
    fun wrapFrame(payload: String): String {
        val cleanPayload = payload
            .replace("<<<PS", "< <PS")
            .replace("PS>>>", "PS> >")
        return "$FRAME_START$cleanPayload$FRAME_END"
    }

    /**
     * Splits a UTF-8 framed message into BLE characteristic write chunks respecting
     * the negotiated ATT MTU (`chunkSize = max(16, mtu - 3)`).
     */
    fun fragmentForMtu(
        framedMessage: String,
        negotiatedMtu: Int,
    ): List<ByteArray> {
        val bytes = framedMessage.toByteArray(StandardCharsets.UTF_8)
        val maxChunkSize = (negotiatedMtu - ATT_HEADER_BYTES).coerceAtLeast(MIN_CHUNK_BYTES)
        if (bytes.isEmpty()) return emptyList()

        val chunks = mutableListOf<ByteArray>()
        var offset = 0
        while (offset < bytes.size) {
            val end = (offset + maxChunkSize).coerceAtMost(bytes.size)
            chunks.add(bytes.copyOfRange(offset, end))
            offset = end
        }
        return chunks
    }

    /**
     * Reference reassembler used in unit tests and mirrored byte-for-byte in ESP32 firmware.
     */
    class FrameReassembler {
        private val buffer = StringBuilder()

        fun feed(chunk: ByteArray): List<String> {
            buffer.append(String(chunk, StandardCharsets.UTF_8))
            val completed = mutableListOf<String>()

            while (true) {
                val startIdx = buffer.indexOf(FRAME_START)
                if (startIdx == -1) {
                    if (buffer.length > 8192) {
                        buffer.clear()
                    }
                    break
                }
                if (startIdx > 0) {
                    buffer.delete(0, startIdx)
                }
                val endIdx = buffer.indexOf(FRAME_END, startIndex = FRAME_START.length)
                if (endIdx == -1) break

                val body = buffer.substring(FRAME_START.length, endIdx)
                completed.add(body)
                buffer.delete(0, endIdx + FRAME_END.length)
            }
            return completed
        }
    }

    /**
     * Parses a complete KEY:VALUE payload into a map (first ':' splits key and value).
     */
    fun parseFields(payload: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        payload.lineSequence().forEach { line ->
            val colonIdx = line.indexOf(':')
            if (colonIdx > 0) {
                val key = line.substring(0, colonIdx).trim()
                val value = line.substring(colonIdx + 1).trim()
                result[key] = value
            }
        }
        return result
    }
}

package com.example.protocol

import com.example.model.StationSettings
import com.example.model.StationTelemetry
import java.nio.charset.StandardCharsets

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
     * Builds the exact newline-separated KEY:VALUE payload matching ESP32 firmware.
     */
    fun buildPayload(
        telemetry: StationTelemetry,
        settings: StationSettings,
    ): String {
        val lines = mutableListOf<String>()

        lines.add("TIME:${sanitizeValue(telemetry.clock.timeText)}")
        lines.add("DATE:${sanitizeValue(telemetry.clock.dateText)}")

        if (settings.shareBattery) {
            lines.add("BAT:${telemetry.battery.levelPercent.coerceIn(0, 100)}")
        } else {
            lines.add("BAT:--")
        }

        if (settings.shareMobileData) {
            lines.add("DATA:${telemetry.mobileData.state.protocolValue}")
        } else {
            lines.add("DATA:--")
        }

        if (settings.shareNotifications && telemetry.notificationAccessGranted) {
            lines.add("NOTIF_COUNT:${telemetry.notifications.size}")
            val latest = telemetry.notifications.firstOrNull()
            if (latest != null) {
                val app = sanitizeNotificationApp(latest.appName)
                val body = sanitizeValue(latest.combinedContent)
                lines.add("NOTIF:$app|$body")
            } else {
                lines.add("NOTIF:None|No active notifications")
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

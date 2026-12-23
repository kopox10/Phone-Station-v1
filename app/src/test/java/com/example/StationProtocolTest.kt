package com.example

import com.example.model.BatteryInfo
import com.example.model.ClockInfo
import com.example.model.MediaInfo
import com.example.model.MobileDataInfo
import com.example.model.MobileDataState
import com.example.model.PhoneNotificationItem
import com.example.model.StationSettings
import com.example.model.StationTelemetry
import com.example.protocol.StationProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StationProtocolTest {

    @Test
    fun payload_matches_exact_key_value_contract() {
        val telemetry = StationTelemetry(
            battery = BatteryInfo(levelPercent = 85, isCharging = false),
            clock = ClockInfo(timeText = "21:30", dateText = "22.12.2026"),
            mobileData = MobileDataInfo(state = MobileDataState.ON),
            notificationAccessGranted = true,
            notifications = listOf(
                PhoneNotificationItem(
                    key = "k1",
                    packageName = "com.whatsapp",
                    appName = "WhatsApp",
                    title = "",
                    content = "New message",
                    postTimeMs = 1L,
                )
            ),
            media = MediaInfo(
                title = "Careless Whisper",
                artist = "George Michael",
                isPlaying = true,
                hasActiveSession = true,
            ),
            deviceName = "Nothing Phone",
        )

        val payload = StationProtocol.buildPayload(telemetry, StationSettings())
        val expected = """
            TIME:21:30
            DATE:22.12.2026
            BAT:85
            DATA:ON
            NOTIF_COUNT:1
            NOTIF:WhatsApp|New message
            SONG:Careless Whisper
            ARTIST:George Michael
            DEVICE:Nothing Phone
        """.trimIndent()

        assertEquals(expected, payload)
    }

    @Test
    fun long_notification_fragments_and_reassembles_without_truncation() {
        val longMessage = "This is a deliberately long notification message ".repeat(8).trim()
        val telemetry = StationTelemetry(
            battery = BatteryInfo(levelPercent = 64),
            clock = ClockInfo(timeText = "09:15", dateText = "22.12.2026"),
            mobileData = MobileDataInfo(state = MobileDataState.OFF),
            notificationAccessGranted = true,
            notifications = listOf(
                PhoneNotificationItem(
                    key = "k2",
                    packageName = "org.telegram.messenger",
                    appName = "Telegram",
                    title = "Group Chat",
                    content = longMessage,
                    postTimeMs = 2L,
                )
            ),
            media = MediaInfo(title = "Nothing playing", artist = ""),
            deviceName = "Nothing Phone",
        )

        val payload = StationProtocol.buildPayload(telemetry, StationSettings())
        val framed = StationProtocol.wrapFrame(payload)

        // Test worst-case default BLE MTU (23 -> 20-byte chunks)
        val chunks = StationProtocol.fragmentForMtu(framed, negotiatedMtu = 23)
        assertTrue("Expected multi-fragment split", chunks.size > 10)
        assertTrue(chunks.all { it.size <= 20 })

        val reassembler = StationProtocol.FrameReassembler()
        val completed = mutableListOf<String>()
        chunks.forEach { completed.addAll(reassembler.feed(it)) }

        assertEquals(1, completed.size)
        val fields = StationProtocol.parseFields(completed.first())
        assertEquals("Telegram|Group Chat - $longMessage", fields["NOTIF"])
        assertEquals("Nothing playing", fields["SONG"])
    }

    @Test
    fun notification_content_not_sent_when_permission_missing_or_sharing_disabled() {
        val base = StationTelemetry(
            notificationAccessGranted = false,
            notifications = listOf(
                PhoneNotificationItem(
                    key = "secret",
                    packageName = "com.bank",
                    appName = "Bank",
                    title = "OTP",
                    content = "123456",
                    postTimeMs = 3L,
                )
            ),
        )
        val payloadNoPerm = StationProtocol.buildPayload(base, StationSettings(shareNotifications = true))
        val fieldsNoPerm = StationProtocol.parseFields(payloadNoPerm)
        assertEquals("0", fieldsNoPerm["NOTIF_COUNT"])
        assertTrue(fieldsNoPerm["NOTIF"]?.contains("123456") == false)

        val payloadDisabled = StationProtocol.buildPayload(
            base.copy(notificationAccessGranted = true),
            StationSettings(shareNotifications = false),
        )
        val fieldsDisabled = StationProtocol.parseFields(payloadDisabled)
        assertEquals("0", fieldsDisabled["NOTIF_COUNT"])
        assertTrue(fieldsDisabled["NOTIF"]?.contains("123456") == false)
    }

    @Test
    fun uuid_and_device_name_match_contract() {
        assertEquals("PHONE STATION", StationProtocol.TARGET_DEVICE_NAME)
        assertEquals("12345678-1234-1234-1234-123456789000", StationProtocol.SERVICE_UUID)
        assertEquals("12345678-1234-1234-1234-123456789001", StationProtocol.CHARACTERISTIC_UUID)
        assertEquals("12345678-1234-1234-1234-123456789002", StationProtocol.COMMAND_CHARACTERISTIC_UUID)
        assertEquals("CMD:TOGGLE_HOTSPOT", StationProtocol.CMD_TOGGLE_HOTSPOT)
    }
}

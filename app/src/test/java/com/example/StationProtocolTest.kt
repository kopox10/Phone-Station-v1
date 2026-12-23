package com.example

import com.example.model.BatteryInfo
import com.example.model.ClockInfo
import com.example.model.MediaInfo
import com.example.model.MobileDataInfo
import com.example.model.MobileDataState
import com.example.model.PhoneNotificationItem
import com.example.model.ScrollSpeed
import com.example.model.StationSettings
import com.example.model.StationTelemetry
import com.example.protocol.StationProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
            CHG:0
            DATA:ON
            NOTIF_COUNT:1
            NOTIF:WhatsApp|New message
            SONG:Careless Whisper
            ARTIST:George Michael
            DEVICE:Nothing Phone
            BL_SLEEP:0
            QUIET:0
            POPUP:5
            CYCLE:0
            SCROLL_MS:360
            WRAP:1
            DATE_HOME:0
            LOW_BAT:0
            DEF_PAGE:0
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
    fun custom_display_settings_format_and_filter_correctly() {
        assertEquals("9:30 PM", StationProtocol.formatClockForDisplay("21:30", use24HourClock = false))
        assertEquals("12:05 AM", StationProtocol.formatClockForDisplay("00:05", use24HourClock = false))
        assertEquals("12:45 PM", StationProtocol.formatClockForDisplay("12:45", use24HourClock = false))
        assertEquals("21:30", StationProtocol.formatClockForDisplay("21:30", use24HourClock = true))

        val quietCfg = StationSettings(quietHoursEnabled = true, quietHoursStartHour = 22, quietHoursEndHour = 7)
        assertTrue(StationProtocol.isWithinQuietHours("23:15", quietCfg))
        assertTrue(StationProtocol.isWithinQuietHours("06:59", quietCfg))
        assertFalse(StationProtocol.isWithinQuietHours("07:00", quietCfg))
        assertFalse(StationProtocol.isWithinQuietHours("15:30", quietCfg))

        val telemetry = StationTelemetry(
            battery = BatteryInfo(levelPercent = 18, isCharging = true),
            clock = ClockInfo(timeText = "23:10", dateText = "23.12.2026"),
            notificationAccessGranted = true,
            notifications = listOf(
                PhoneNotificationItem("n1", "com.noisy.app", "Noisy", "Sale", "50% off", 2L),
                PhoneNotificationItem("n2", "com.whatsapp", "WhatsApp", "Sam", "Hey!", 1L),
            ),
        )
        val settings = StationSettings(
            backlightSleepSeconds = 60,
            quietHoursEnabled = true,
            quietHoursStartHour = 22,
            quietHoursEndHour = 7,
            notifPopupSeconds = 8,
            autoCycleSeconds = 10,
            scrollSpeed = ScrollSpeed.FAST,
            marqueeWrap = false,
            use24HourClock = false,
            showDateOnHome = true,
            lowBatteryFlashEnabled = true,
            lowBatteryThreshold = 20,
            mutedNotificationPackages = setOf("com.noisy.app"),
            defaultPage = 4,
        )

        val fields = StationProtocol.parseFields(StationProtocol.buildPayload(telemetry, settings))
        assertEquals("11:10 PM", fields["TIME"])
        assertEquals("1", fields["CHG"])
        assertEquals("1", fields["NOTIF_COUNT"])
        assertEquals("WhatsApp|Sam - Hey!", fields["NOTIF"])
        assertEquals("60", fields["BL_SLEEP"])
        assertEquals("1", fields["QUIET"])
        assertEquals("8", fields["POPUP"])
        assertEquals("10", fields["CYCLE"])
        assertEquals("200", fields["SCROLL_MS"])
        assertEquals("0", fields["WRAP"])
        assertEquals("1", fields["DATE_HOME"])
        assertEquals("20", fields["LOW_BAT"])
        assertEquals("4", fields["DEF_PAGE"])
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

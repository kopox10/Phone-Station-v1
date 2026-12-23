package com.example.docs

object StationEsp32Assets {
    val SETUP_GUIDE: String = """
1. BUILD THE APK
• Open this project in Android Studio.
• Run: ./gradlew :app:assembleDebug
  (or Build → Build APK(s))
• Output: app/build/outputs/apk/debug/app-debug.apk

2. INSTALL ON SMARTPHONE
• Copy app-debug.apk to your phone and install, OR run:
  adb install -r app/build/outputs/apk/debug/app-debug.apk
• Allow "Install unknown apps" if prompted.

3. GRANT PERMISSIONS
• Allow Nearby Devices (BLUETOOTH_SCAN / BLUETOOTH_CONNECT).
• Allow Notifications (POST_NOTIFICATIONS) for foreground BLE status.
• Open NOTIFS tab → Grant Notification Access → enable
  "Phone Station V1 Notifications".
  (Required for both Notifications and Music MediaSession access.)

4. FLASH ESP32-WROOM-32
• Open esp32/phone_station_esp32.ino in Arduino IDE.
• Select board: ESP32 Dev Module.
• Install library: LiquidCrystal_I2C (Frank de Brabander).
• Upload over USB.

5. WIRING (3.3V I2C SAFETY!)
• LCD 16x2 (0x27): SDA → GPIO 21, SCL → GPIO 22
• HW-504 Joystick: VRX → GPIO 32, VRY → GPIO 33, SW → GPIO 25
• Do NOT wire 5V I2C pull-ups directly to ESP32 GPIOs. Use a
  bidirectional 3.3V/5V I2C logic level shifter.

6. CONNECT
• Power on the ESP32 advertising as "PHONE STATION".
• Service UUID: 12345678-1234-1234-1234-123456789000
• Char UUID:    12345678-1234-1234-1234-123456789001
• Open BLE tab → SCAN BLE → tap PHONE STATION.
• Start Foreground Service in SYSTEM tab for screen-off sync.

7. ANDROID RESTRICTIONS
• Mobile data is read-only (no non-system toggle exists).
• Some media apps omit MediaSession metadata; idle shows
  "Nothing playing".
• Disable battery optimization if OEM policy pauses BLE service.
""".trimIndent()

    val ESP32_FIRMWARE_SUMMARY: String = """
// PHONE STATION V1 - ESP32-WROOM-32 (esp32/phone_station_esp32.ino)
// Full sketch is included in the project root under /esp32/.
// Highlights:
// • BLE Name: PHONE STATION
// • Service UUID: 12345678-1234-1234-1234-123456789000
// • RX Char UUID: 12345678-1234-1234-1234-123456789001 (Phone -> ESP32)
// • CMD UUID:     12345678-1234-1234-1234-123456789002 (ESP32 -> Phone)
// • MTU requested: 247 (supports <<<PS ... PS>>> reassembly)
// • Fallback raw KEY:VALUE\n parsing supported
// • LCD 16x2 I2C @ 0x27 (SDA 21, SCL 22) — use 3.3V logic shifter!
// • HW-504 Joystick: VRX 32, VRY 33, SW 25 (INPUT_PULLUP)
// • Pages: 0=HOME, 1=NOTIFS (scroll), 2=BAT, 3=SYS, 4=MUSIC
// • On Page 3 (BLE/DATA): short press sends CMD:TOGGLE_HOTSPOT to open
//   Android's Hotspot & Tethering screen; long press (>700ms) returns HOME.

#include <Wire.h>
#include <LiquidCrystal_I2C.h>
#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#include <BLE2902.h>

#define I2C_ADDR 0x27
#define PIN_SDA 21
#define PIN_SCL 22
#define PIN_JOY_X 32
#define PIN_JOY_Y 33
#define PIN_JOY_SW 25

#define DEVICE_NAME "PHONE STATION"
#define SERVICE_UUID "12345678-1234-1234-1234-123456789000"
#define CHARACTERISTIC_UUID "12345678-1234-1234-1234-123456789001"
#define COMMAND_CHARACTERISTIC_UUID "12345678-1234-1234-1234-123456789002"

static const char* FRAME_START = "<<<PS\n";
static const char* FRAME_END   = "\nPS>>>\n";

LiquidCrystal_I2C lcd(I2C_ADDR, 16, 2);

// Reassembly + parsing handles TIME, DATE, BAT, CHG, DATA,
// NOTIF_COUNT, NOTIF (App|Body), SONG, ARTIST, DEVICE, plus
// BL_SLEEP, QUIET, POPUP, CYCLE, SCROLL_MS, WRAP, DATE_HOME,
// LOW_BAT, and DEF_PAGE from the Android Settings tab.
// UP/LEFT -> previous page | DOWN/RIGHT -> next page
// PRESS -> default page (on BLE/DATA page: short=CMD:TOGGLE_HOTSPOT, long=default).
// See /esp32/phone_station_esp32.ino for the complete sketch.
""".trimIndent()
}

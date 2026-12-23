# Phone Station V1

A real Android + ESP32 Bluetooth Low Energy (BLE) desk station that displays live smartphone telemetry on a physical **16×2 I2C LCD**, controlled with an **HW-504 analog joystick**.

The Android app uses a minimal, Nothing-inspired pure black, crisp white, and signal red interface built with **Kotlin** and **Jetpack Compose**, paired with custom **ESP32-WROOM-32** firmware over a framed BLE GATT protocol.

---

## Features

- **Real BLE GATT Communication** — Scans for `PHONE STATION`, negotiates a larger ATT MTU (up to 247 bytes), fragments long messages across chunks without truncating notifications, and automatically reconnects with exponential backoff.
- **Bidirectional Joystick Command Channel** — Pressing the joystick on the **BLE / DATA (System)** LCD page sends `CMD:TOGGLE_HOTSPOT` to the phone to open Android's Hotspot & Tethering settings screen (or posts a tap-to-open notification when the app is in the background).
- **Live Smartphone Telemetry**
  - **Battery** — Real battery percentage and charging source via `BatteryManager`.
  - **Clock & Date** — Local phone time, date, and timezone synced automatically.
  - **Notifications** — Real `NotificationListenerService` with full scrolling alert text, notification count, and remove/update tracking (read only after explicit user permission).
  - **Music Metadata** — Active song title and artist via Android `MediaSessionManager`, with a clean `"Nothing playing"` idle state.
  - **Mobile Data Status** — Honest read-only detection (`ON` / `OFF` / `RESTRICTED`) using permitted Android APIs.
- **Interactive 16×2 LCD Mirror** — Live-previews all 5 hardware LCD pages with your active display settings (auto-cycle, scroll speed, marquee wrap, 12h/24h clock, date on Home, quiet-hours dim, low-battery alert, muted apps, and default page).
- **Custom LCD Display & Automation Settings** (synced live over BLE & persisted via DataStore)
  - **Backlight Sleep Timer** — Auto-off after `15s` / `30s` / `1m` / `2m` / `5m` idle (joystick wakes it).
  - **Quiet Hours** — Scheduled overnight window (e.g. `22:00–07:00`) that keeps the backlight off.
  - **Notification Popup Override** — Jumps to the Notifications page for `3s`–`12s` on new alerts, then returns.
  - **Auto-Cycle Slideshow** — Rotates through all 5 LCD pages every `5s`–`30s`.
  - **Scroll Speed & Marquee Wrap** — Choose `Slow` / `Normal` / `Fast` speed and continuous loop vs. pause-and-reset.
  - **12h / 24h Clock & Date on Home** — Toggle clock format and optionally show the date on Home line 1.
  - **Low-Battery Backlight Flash** — Gently pulses the LCD backlight below `10%`–`30%` when not charging (respects quiet hours).
  - **Notification App Filter** — Mute noisy apps by one-tap toggle in the Notifications tab or by package name in Settings.
  - **Default Idle / Home Page** — Pick which page (`0–4`) opens on boot and joystick press.
- **Background Sync** — Uses a `connectedDevice` foreground service with a persistent status notification and Start/Stop controls.
- **Per-Category Sharing Controls** — Toggle `Auto-connect`, `Auto-reconnect`, `Battery`, `Notifications`, `Music`, and `Mobile Data`.
- **Built-in Diagnostics** — Live TX/SYS/ERR log, negotiated MTU, RSSI signal bars, fragment counts, and permission checklist.

---

## Hardware & Wiring

### Components
- **ESP32-WROOM-32 DevKit**
- **16×2 I2C LCD Display** (I2C address `0x27`)
- **HW-504 Analog Joystick**
- **Bidirectional 3.3V ↔ 5V I2C Logic Level Shifter**

### Pinout

| Component | Pin | ESP32 GPIO |
|---|---|---|
| 16×2 I2C LCD (`0x27`) | SDA | `GPIO 21` |
| 16×2 I2C LCD (`0x27`) | SCL | `GPIO 22` |
| HW-504 Joystick | VRX | `GPIO 32` (ADC1) |
| HW-504 Joystick | VRY | `GPIO 33` (ADC1) |
| HW-504 Joystick | SW | `GPIO 25` (`INPUT_PULLUP`) |

> **3.3V I2C Safety Warning:** Standard 16×2 LCD I2C backpacks include pull-up resistors tied to **5V**. Do **not** connect 5V I2C pull-ups directly to ESP32 `GPIO 21` / `GPIO 22`. Use a bidirectional 3.3V/5V I2C logic level shifter (or remove the backpack's 5V pull-up resistors and pull SDA/SCL up to 3.3V).

---

## LCD Pages & Joystick Controls

| Page | Title | Displays |
|---|---|---|
| 1 | **HOME** | `PHONE STATION`, local time, battery `%` |
| 2 | **NOTIFICATIONS** | Notification count, app name, scrolling message text |
| 3 | **BATTERY** | Phone battery `%` + `CHG` when charging, device name |
| 4 | **SYSTEM** | BLE link status, mobile data status (`ON`/`OFF`), `[SW]` Hotspot hint |
| 5 | **MUSIC** | Artist name, scrolling song title (or `Nothing playing`) |

### Joystick Navigation
- **UP / LEFT** — Previous page
- **DOWN / RIGHT** — Next page
- **PRESS** — Return to configured default page (Home by default)
- **On Page 4 (SYSTEM / BLE & DATA):**
  - **Short press** — Sends `CMD:TOGGLE_HOTSPOT` to open Hotspot & Tethering on the phone
  - **Long press (> 700 ms)** — Returns to configured default page

---

## BLE GATT Protocol

| Field | Value |
|---|---|
| Device Name | `PHONE STATION` |
| Service UUID | `12345678-1234-1234-1234-123456789000` |
| RX Characteristic (Write: Phone → ESP32) | `12345678-1234-1234-1234-123456789001` |
| CMD Characteristic (Read / Notify: ESP32 → Phone) | `12345678-1234-1234-1234-123456789002` |

### Framed Message Format
Payloads are wrapped in `<<<PS\n ... \nPS>>>\n` and split into chunks of `max(16, MTU - 3)` UTF-8 bytes so long notifications reassemble cleanly on the ESP32 without truncation. Unframed `KEY:VALUE\n` packets are also accepted as a fallback.

```text
TIME:21:30
DATE:22.12.2026
BAT:85
CHG:0
DATA:ON
NOTIF_COUNT:3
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
```

### ESP32 → Phone Command
```text
CMD:TOGGLE_HOTSPOT
```

---

## Project Structure

```text
├── app/                          # Android app (Kotlin + Jetpack Compose + Material 3)
│   └── src/main/
│       ├── AndroidManifest.xml
│       └── java/com/example/
│           ├── MainActivity.kt
│           ├── data/             # BleStationManager, StationTelemetryHub, NotificationListenerService, DataStore
│           ├── docs/             # Embedded firmware summary & setup guide
│           ├── model/            # Immutable UI/BLE/telemetry models
│           ├── protocol/         # StationProtocol framing, MTU chunking, reassembler
│           ├── service/          # PhoneStationRuntime & foreground connectedDevice service
│           ├── ui/               # Nothing-inspired theme, components & 6 screens
│           ├── util/             # Android 12–17 permission helpers
│           └── viewmodel/        # PhoneStationViewModel
├── esp32/
│   └── phone_station_esp32.ino   # Complete ESP32-WROOM-32 Arduino firmware
├── INSTRUCTIONS.md               # Detailed build, install & wiring guide
└── README.md
```

---

## Getting Started

### 1. Flash the ESP32 Firmware
1. Open `esp32/phone_station_esp32.ino` in the **Arduino IDE**.
2. Install the **ESP32** board package (Espressif Systems) and select **ESP32 Dev Module**.
3. Install **LiquidCrystal_I2C** (by Frank de Brabander) via Library Manager.
4. Upload the sketch to your ESP32-WROOM-32 over USB.

> Installing or updating the Android APK does **not** automatically update the ESP32 firmware — reflash the sketch over USB whenever the firmware changes.

### 2. Build & Install the Android App
Open the project in **Android Studio** and run **Build → Build APK(s)**, or build from the terminal:

```bash
./gradlew :app:assembleDebug
```

Install the generated APK at `app/build/outputs/apk/debug/app-debug.apk`:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### 3. Permissions Setup
On first launch, grant:
1. **Nearby Devices** (`BLUETOOTH_SCAN` & `BLUETOOTH_CONNECT`) — required for BLE scanning and connection.
2. **Notifications** (`POST_NOTIFICATIONS`) — required for the foreground BLE service status notification.
3. **Notification Access** — open the **NOTIFS** tab → **Grant Notification Access** → enable **Phone Station V1 Notifications**. This unlocks both live notification mirroring and active `MediaSession` music metadata.

### 4. Connect
1. Power on the ESP32.
2. In the app's **BLE** tab, tap **SCAN BLE** and select **PHONE STATION**.
3. Open the **SYSTEM** tab and tap **Start Service** to keep telemetry syncing when the screen is off.

---

## Running Unit Tests

Verify the `KEY:VALUE` protocol serializer, MTU-23 fragmentation/reassembly, privacy guards, and UUID contract:

```bash
./gradlew :app:testDebugUnitTest --tests com.example.StationProtocolTest
```

---

## Android OS Limitations

- **Hotspot & Mobile Data toggles:** Standard non-system Android apps cannot silently flip the internet Wi-Fi Hotspot (`TETHER_PRIVILEGED`) or Mobile Data (`MODIFY_PHONE_STATE`) switches without system/root privileges. Pressing the joystick on the **BLE / DATA** LCD page opens Android's official **Hotspot & Tethering** screen directly (or posts a tap-to-open notification while backgrounded).
- **Music metadata:** Some apps omit title or artist fields from `MediaSession`. When no track is active, Phone Station displays `Nothing playing`.
- **Background execution:** Aggressive OEM battery savers may throttle background services. Excluding Phone Station V1 from battery optimization improves reliability.

---

## Changelog

### v1.1 (Second Release)
- Added 8 configurable LCD display & automation settings persisted in DataStore and synced live over BLE (`BL_SLEEP`, `QUIET`, `POPUP`, `CYCLE`, `SCROLL_MS`, `WRAP`, `DATE_HOME`, `LOW_BAT`, `DEF_PAGE`, plus `CHG`).
- Added 12h/24h clock format toggle and optional date line on the Home LCD page.
- Added per-app **Notification App Filter** with quick mute/unmute buttons in the Notifications tab and manual package filtering in Settings.
- Updated interactive LCD mirror to live-preview all new settings and synced Page 4 `[SW]` / `HS:SW` hint.
- Updated `esp32/phone_station_esp32.ino` to parse and run every new display behavior on real hardware. **Reflash the ESP32 over USB to enable v1.1 hardware features.**

### v1.0 (Initial Release)
- Core Android BLE GATT client, foreground `connectedDevice` sync service, live telemetry, ESP32 16×2 LCD firmware, HW-504 joystick page navigation, and `CMD:TOGGLE_HOTSPOT` command channel.

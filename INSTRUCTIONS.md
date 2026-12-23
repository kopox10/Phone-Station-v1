# PHONE STATION V1 — Build, Install & Setup Guide

## 1. Building the Android APK
1. Open this project in **Android Studio** (Meerkat / Narwhal or newer with AGP 9+).
2. Let Gradle sync automatically.
3. Build a debug APK from the menu: **Build → Build Bundle(s) / APK(s) → Build APK(s)**, or via terminal:
   ```bash
   ./gradlew :app:assembleDebug
   ```
4. The APK is generated at:
   `app/build/outputs/apk/debug/app-debug.apk`

## 2. Installing the APK on Your Smartphone (Nothing Phone / Android 12–17)
1. Copy `app-debug.apk` to your phone (or install directly with USB debugging via `adb install -r app/build/outputs/apk/debug/app-debug.apk`).
2. On the phone, open the APK file and enable **Install unknown apps** if prompted.
3. Launch **Phone Station V1**.

## 3. Granting Permissions & Notification Access
1. When prompted at launch, allow:
   - **Nearby devices** (`BLUETOOTH_SCAN` & `BLUETOOTH_CONNECT`) — required to scan and connect to the ESP32.
   - **Notifications** (`POST_NOTIFICATIONS`) — required to show the persistent foreground BLE service status notification.
2. Open the **NOTIFS** tab and tap **Grant Notification Access**.
3. In Android Settings → **Notification access**, toggle **Phone Station V1 Notifications** **ON** and confirm.
   - This unlocks both real-time **notification mirroring** (LCD Page 2) and **MediaSession music metadata** (LCD Page 5).
   - No notification content is ever read or sent to the ESP32 unless this access is granted and sharing is enabled.

## 4. Flashing the ESP32-WROOM-32 Firmware
1. Open `esp32/phone_station_esp32.ino` in the **Arduino IDE**.
2. Install the **ESP32** board package (Espressif Systems) and select **ESP32 Dev Module**.
3. Install the **LiquidCrystal_I2C** library (by Frank de Brabander) via Library Manager.
4. Upload to your ESP32-WROOM-32 DevKit.

### Wiring & 3.3V I2C Safety Warning
| Component | Pin | ESP32 GPIO |
|---|---|---|
| 16x2 I2C LCD (`0x27`) | SDA | GPIO 21 |
| 16x2 I2C LCD (`0x27`) | SCL | GPIO 22 |
| HW-504 Joystick | VRX | GPIO 32 |
| HW-504 Joystick | VRY | GPIO 33 |
| HW-504 Joystick | SW | GPIO 25 |

> **IMPORTANT:** Standard 16x2 LCD I2C backpacks include pull-up resistors tied to **5V**. Do **not** connect 5V I2C pull-ups directly to ESP32 GPIO 21/22. Use a bidirectional **3.3V ↔ 5V I2C logic level shifter** (or remove the backpack's 5V pull-up resistors and pull SDA/SCL up to 3.3V).

## 5. Connecting Smartphone to ESP32
1. Power on the ESP32. The LCD displays `PHONE STATION V1 / Booting BLE...`, then switches to the HOME page.
2. In the app's **BLE** tab, tap **SCAN BLE**.
3. Select **PHONE STATION** (marked with a red **MATCH** badge).
4. Once connected:
   - The app negotiates a larger ATT MTU (up to 247 bytes).
   - Framed `<<<PS ... PS>>>` payloads sync telemetry and all LCD display settings (`BL_SLEEP`, `QUIET`, `POPUP`, `CYCLE`, `SCROLL_MS`, `WRAP`, `DATE_HOME`, `LOW_BAT`, `DEF_PAGE`, `CHG`) automatically.
   - Start the background service in the **SYSTEM** tab to keep syncing with the screen off (within Android's supported background execution limits).
   - Use the **HW-504 joystick** on the hardware to step through all 5 LCD pages (UP/LEFT = previous, DOWN/RIGHT = next, PRESS = default page).
   - On the **SYSTEM (BLE / DATA)** page, a **short press** sends `CMD:TOGGLE_HOTSPOT` to the phone to open Android's **Hotspot & Tethering** screen (or posts a tap-to-open notification when the app is backgrounded). A **long press (> 700 ms)** returns to the default page.

## 6. Android OS Restrictions (Honest Summary)
- **Hotspot & Mobile Data toggles:** Standard non-system apps cannot silently flip the internet Wi-Fi Hotspot (`TETHER_PRIVILEGED`) or Mobile Data (`MODIFY_PHONE_STATE`) switches on or off—Android restricts both to system/privileged/root apps. Pressing the joystick on the BLE/DATA screen opens Android's official **Hotspot & Tethering** settings screen (`com.android.settings.TetherSettings`) so you can flip it in one tap. Mobile data status is read via `ConnectivityManager` and read-only `Settings.Global` / `TelephonyManager.isDataEnabled` when permitted.
- **Music metadata:** Some streaming apps omit artist/title fields in `MediaSession`. When no active track is available, the app reports `Nothing playing`.
- **Background execution:** Android battery managers may still limit background apps on aggressive OEM profiles. Disabling battery optimization for Phone Station V1 helps keep the foreground `connectedDevice` BLE link reliable.

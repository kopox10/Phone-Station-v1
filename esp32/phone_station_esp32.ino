/*
 * PHONE STATION V1 - ESP32-WROOM-32 FIRMWARE
 *
 * Compatible byte-for-byte with the Phone Station V1 Android application.
 *
 * Hardware:
 *   - ESP32-WROOM-32 DevKit
 *   - 16x2 I2C LCD (address 0x27)
 *       SDA -> GPIO 21
 *       SCL -> GPIO 22
 *       SAFETY: Do NOT feed 5V I2C pull-ups directly into ESP32 GPIO 21/22.
 *               Use a 3.3V<->5V bidirectional I2C logic level shifter (or
 *               remove the LCD backpack's 5V pull-up resistors and pull up to 3.3V).
 *   - HW-504 Analog Joystick
 *       VRX -> GPIO 32 (ADC1)
 *       VRY -> GPIO 33 (ADC1)
 *       SW  -> GPIO 25 (INPUT_PULLUP)
 *
 * Arduino IDE Libraries Required:
 *   - LiquidCrystal_I2C (by Frank de Brabander)
 *   - ESP32 BLE Arduino (bundled with Espressif ESP32 board core)
 *
 * BLE GATT Contract:
 *   - Device Name:         PHONE STATION
 *   - Service UUID:        12345678-1234-1234-1234-123456789000
 *   - RX Char UUID:        12345678-1234-1234-1234-123456789001 (Write: Phone -> ESP32)
 *   - CMD Char UUID:       12345678-1234-1234-1234-123456789002 (Notify: ESP32 -> Phone)
 *
 * Framing:
 *   Supports multi-MTU framed messages:
 *       <<<PS\n
 *       TIME:21:30\n
 *       DATE:22.12.2026\n
 *       ...\n
 *       PS>>>\n
 *   Also gracefully handles raw unframed KEY:VALUE\n writes.
 */

#include <Wire.h>
#include <LiquidCrystal_I2C.h>
#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#include <BLE2902.h>

// -------- Hardware Configuration --------
#define I2C_ADDR 0x27
#define LCD_COLS 16
#define LCD_ROWS 2
#define PIN_SDA 21
#define PIN_SCL 22

#define PIN_JOY_X 32
#define PIN_JOY_Y 33
#define PIN_JOY_SW 25

// -------- BLE GATT Configuration --------
#define DEVICE_NAME "PHONE STATION"
#define SERVICE_UUID "12345678-1234-1234-1234-123456789000"
#define CHARACTERISTIC_UUID "12345678-1234-1234-1234-123456789001"
#define COMMAND_CHARACTERISTIC_UUID "12345678-1234-1234-1234-123456789002"
#define CMD_TOGGLE_HOTSPOT "CMD:TOGGLE_HOTSPOT\n"

static const char* FRAME_START = "<<<PS\n";
static const char* FRAME_END = "\nPS>>>\n";

LiquidCrystal_I2C lcd(I2C_ADDR, LCD_COLS, LCD_ROWS);
BLECharacteristic* cmdChar = nullptr;

// -------- State --------
volatile bool bleConnected = false;
bool prevBleConnected = false;
bool needsDisplayRefresh = true;

String rxBuffer = "";
String pendingPayload = "";
volatile bool hasPendingPayload = false;
portMUX_TYPE rxMux = portMUX_INITIALIZER_UNLOCKED;

struct StationData {
  String timeStr = "--:--";
  String dateStr = "--.--.----";
  String batteryStr = "--";
  bool isCharging = false;
  String dataStr = "OFF";
  int notifCount = 0;
  String notifApp = "None";
  String notifBody = "No notifications";
  String songStr = "Nothing playing";
  String artistStr = "";
  String deviceStr = "Waiting phone";
} station;

// Synced settings received from the Phone Station Android app
struct StationConfig {
  unsigned long backlightSleepSec = 0;  // 0 = Always On
  bool quietHoursActive = false;        // Computed on phone in local time
  unsigned long notifPopupSec = 5;      // 0 = Off
  unsigned long autoCycleSec = 0;       // 0 = Off
  unsigned long scrollIntervalMs = 360; // SLOW=550, NORM=360, FAST=200
  bool marqueeWrap = true;              // true = continuous loop, false = pause & reset
  bool showDateOnHome = false;          // true = show DATE on Home line 1
  int lowBatThreshold = 0;              // 0 = Off, else 5..50%
  int defaultPage = 0;                  // 0..4
} cfg;

// 5 LCD pages: 0=HOME, 1=NOTIFICATIONS, 2=BATTERY, 3=SYSTEM, 4=MUSIC
int currentPage = 0;
const int PAGE_COUNT = 5;
bool appliedInitialDefaultPage = false;

// Backlight power / quiet hours / low-battery flash state
bool backlightOn = true;
unsigned long lastActivityMs = 0;
unsigned long quietWakeUntilMs = 0;
unsigned long lastLowBatToggleMs = 0;
bool lowBatFlashPhase = false;

// Notification popup override state
bool popupActive = false;
unsigned long popupUntilMs = 0;
int pageBeforePopup = 0;
String lastSeenNotifSig = "";
bool hasSeenFirstNotif = false;

// Auto-cycle slideshow state
unsigned long lastCycleMs = 0;

// Joystick debouncing
int joyCenterX = 2048;
int joyCenterY = 2048;
const int JOY_THRESHOLD = 950;
const unsigned long JOY_NAV_DEBOUNCE_MS = 280;
const unsigned long SW_DEBOUNCE_MS = 60;
const unsigned long SW_LONG_PRESS_MS = 700;
bool joyNeutral = true;
unsigned long lastNavMs = 0;
unsigned long lastSwMs = 0;
unsigned long swPressStartMs = 0;
bool swHeld = false;
bool swLongFired = false;
int lastSwState = HIGH;

// Temporary LCD feedback banner after pressing joystick on BLE/DATA screen
unsigned long feedbackUntilMs = 0;
String feedbackLine1 = "";
String feedbackLine2 = "";

// Scrolling for long notification / music strings
unsigned long lastScrollMs = 0;
const unsigned long SCROLL_PAUSE_MS = 1200;
int scrollIndex = 0;
bool scrollPaused = true;
String lastLine1 = "";
String lastLine2 = "";

// -------- Helpers --------
String sanitizeAscii(const String& s) {
  String out = "";
  out.reserve(s.length());
  for (size_t i = 0; i < s.length(); i++) {
    unsigned char c = (unsigned char)s[i];
    if (c >= 32 && c <= 126) {
      out += (char)c;
    } else if (c == 0xC3 && i + 1 < s.length()) {
      // Minimal Nordic/Latin-1 UTF-8 transliteration for clean 16x2 LCD output
      unsigned char next = (unsigned char)s[++i];
      switch (next) {
        case 0xA4: out += 'a'; break; // ä
        case 0xB6: out += 'o'; break; // ö
        case 0xA5: out += 'a'; break; // å
        case 0x84: out += 'A'; break; // Ä
        case 0x96: out += 'O'; break; // Ö
        case 0x85: out += 'A'; break; // Å
        case 0xA9: out += 'e'; break; // é
        default: out += ' '; break;
      }
    }
  }
  return out;
}

String pad16(const String& s) {
  if (s.length() >= LCD_COLS) return s.substring(0, LCD_COLS);
  String out = s;
  while (out.length() < LCD_COLS) out += ' ';
  return out;
}

String sliceScroll16(const String& full, int offset) {
  if (full.length() <= LCD_COLS) return pad16(full);
  if (cfg.marqueeWrap) {
    String padded = full + "   ";
    String out = "";
    for (int i = 0; i < LCD_COLS; i++) {
      out += padded[(offset + i) % padded.length()];
    }
    return out;
  }
  int maxStart = (int)full.length() - LCD_COLS;
  int clamped = offset;
  if (clamped < 0) clamped = 0;
  if (clamped > maxStart) clamped = maxStart;
  return pad16(full.substring(clamped, clamped + LCD_COLS));
}

void wakeBacklight(unsigned long now, unsigned long quietOverrideMs = 15000UL) {
  lastActivityMs = now;
  if (cfg.quietHoursActive) {
    quietWakeUntilMs = now + quietOverrideMs;
  }
  if (!backlightOn) {
    lcd.backlight();
    backlightOn = true;
  }
}

void setBacklight(bool on) {
  if (on != backlightOn) {
    backlightOn = on;
    if (on) lcd.backlight();
    else lcd.noBacklight();
  }
}

void parsePayload(const String& payload) {
  unsigned long now = millis();
  String prevNotifApp = station.notifApp;
  String prevNotifBody = station.notifBody;
  int prevNotifCount = station.notifCount;
  bool gotNotifField = false;

  int start = 0;
  while (start < (int)payload.length()) {
    int nl = payload.indexOf('\n', start);
    String line = (nl == -1) ? payload.substring(start) : payload.substring(start, nl);
    line.trim();
    if (nl == -1) start = payload.length();
    else start = nl + 1;

    int colon = line.indexOf(':');
    if (colon <= 0) continue;

    String key = line.substring(0, colon);
    String val = line.substring(colon + 1);
    key.trim();
    val.trim();

    if (key == "TIME") station.timeStr = sanitizeAscii(val);
    else if (key == "DATE") station.dateStr = sanitizeAscii(val);
    else if (key == "BAT") station.batteryStr = sanitizeAscii(val);
    else if (key == "CHG") station.isCharging = (val.toInt() != 0);
    else if (key == "DATA") station.dataStr = sanitizeAscii(val);
    else if (key == "NOTIF_COUNT") station.notifCount = val.toInt();
    else if (key == "NOTIF") {
      gotNotifField = true;
      int pipe = val.indexOf('|');
      if (pipe >= 0) {
        station.notifApp = sanitizeAscii(val.substring(0, pipe));
        station.notifBody = sanitizeAscii(val.substring(pipe + 1));
      } else {
        station.notifApp = "Alert";
        station.notifBody = sanitizeAscii(val);
      }
      if (station.notifApp != prevNotifApp || station.notifBody != prevNotifBody) {
        scrollIndex = 0;
        scrollPaused = true;
        lastScrollMs = now;
      }
    } else if (key == "SONG") {
      String nextSong = sanitizeAscii(val);
      if (nextSong.length() == 0) nextSong = "Nothing playing";
      if (nextSong != station.songStr) {
        station.songStr = nextSong;
        scrollIndex = 0;
        scrollPaused = true;
        lastScrollMs = now;
      }
    } else if (key == "ARTIST") {
      station.artistStr = sanitizeAscii(val);
    } else if (key == "DEVICE") {
      station.deviceStr = sanitizeAscii(val);
    } else if (key == "BL_SLEEP") {
      long sec = val.toInt();
      cfg.backlightSleepSec = sec > 0 ? (unsigned long)sec : 0UL;
    } else if (key == "QUIET") {
      cfg.quietHoursActive = (val.toInt() != 0);
    } else if (key == "POPUP") {
      long sec = val.toInt();
      cfg.notifPopupSec = sec > 0 ? (unsigned long)sec : 0UL;
    } else if (key == "CYCLE") {
      long sec = val.toInt();
      unsigned long nextCycle = sec > 0 ? (unsigned long)sec : 0UL;
      if (nextCycle != cfg.autoCycleSec) {
        cfg.autoCycleSec = nextCycle;
        lastCycleMs = now;
      }
    } else if (key == "SCROLL_MS") {
      long ms = val.toInt();
      if (ms >= 120 && ms <= 1200) {
        cfg.scrollIntervalMs = (unsigned long)ms;
      }
    } else if (key == "WRAP") {
      cfg.marqueeWrap = (val.toInt() != 0);
    } else if (key == "DATE_HOME") {
      cfg.showDateOnHome = (val.toInt() != 0);
    } else if (key == "LOW_BAT") {
      int pct = val.toInt();
      cfg.lowBatThreshold = (pct >= 5 && pct <= 50) ? pct : 0;
    } else if (key == "DEF_PAGE") {
      int p = val.toInt();
      if (p >= 0 && p < PAGE_COUNT) {
        cfg.defaultPage = p;
        if (!appliedInitialDefaultPage) {
          appliedInitialDefaultPage = true;
          currentPage = p;
        }
      }
    }
  }

  // Trigger Notification Popup Override when a brand-new active notification arrives
  if (gotNotifField) {
    String sig = String(station.notifCount) + "|" + station.notifApp + "|" + station.notifBody;
    if (!hasSeenFirstNotif) {
      hasSeenFirstNotif = true;
      lastSeenNotifSig = sig;
    } else if (sig != lastSeenNotifSig) {
      lastSeenNotifSig = sig;
      bool isNewAlert = station.notifCount > 0 &&
                        (station.notifApp != prevNotifApp ||
                         station.notifBody != prevNotifBody ||
                         station.notifCount > prevNotifCount);
      if (isNewAlert && cfg.notifPopupSec > 0 && millis() >= feedbackUntilMs) {
        if (!popupActive) {
          pageBeforePopup = currentPage;
        }
        popupActive = true;
        popupUntilMs = now + (cfg.notifPopupSec * 1000UL);
        currentPage = 1; // NOTIFICATIONS page
        scrollIndex = 0;
        scrollPaused = true;
        lastScrollMs = now;
        if (!cfg.quietHoursActive) {
          wakeBacklight(now);
        }
      }
    }
  }

  needsDisplayRefresh = true;
}

void processIncomingChunk(const String& raw) {
  portENTER_CRITICAL(&rxMux);
  rxBuffer += raw;

  // Guard against runaway memory if incomplete garbage arrives
  if (rxBuffer.length() > 4096) {
    rxBuffer = "";
  }

  // Handle framed messages first
  while (true) {
    int sIdx = rxBuffer.indexOf(FRAME_START);
    if (sIdx == -1) break;
    if (sIdx > 0) rxBuffer.remove(0, sIdx);
    int eIdx = rxBuffer.indexOf(FRAME_END, strlen(FRAME_START));
    if (eIdx == -1) break;

    pendingPayload = rxBuffer.substring(strlen(FRAME_START), eIdx);
    hasPendingPayload = true;
    rxBuffer.remove(0, eIdx + strlen(FRAME_END));
  }

  // Fallback for raw unframed KEY:VALUE writes (only if no frame marker present)
  if (!hasPendingPayload && rxBuffer.indexOf("<<<PS") == -1 && rxBuffer.indexOf('\n') != -1) {
    if (rxBuffer.indexOf("TIME:") != -1 || rxBuffer.indexOf("BAT:") != -1 ||
        rxBuffer.indexOf("NOTIF:") != -1 || rxBuffer.indexOf("SONG:") != -1) {
      pendingPayload = rxBuffer;
      hasPendingPayload = true;
      rxBuffer = "";
    }
  }
  portEXIT_CRITICAL(&rxMux);
}

// -------- BLE Callbacks --------
class StationServerCallbacks : public BLEServerCallbacks {
  void onConnect(BLEServer* server) override {
    bleConnected = true;
    needsDisplayRefresh = true;
  }

  void onDisconnect(BLEServer* server) override {
    bleConnected = false;
    needsDisplayRefresh = true;
    rxBuffer = "";
    delay(120);
    BLEDevice::startAdvertising();
  }
};

class StationCharCallbacks : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic* characteristic) override {
#if defined(ESP_ARDUINO_VERSION_MAJOR) && ESP_ARDUINO_VERSION_MAJOR >= 3
    String val = characteristic->getValue();
    if (val.length() > 0) {
      processIncomingChunk(val);
    }
#else
    std::string val = characteristic->getValue();
    if (!val.empty()) {
      processIncomingChunk(String(val.c_str()));
    }
#endif
  }
};

// -------- Display Rendering --------
void renderLcd(bool force) {
  String l1 = "";
  String l2 = "";

  switch (currentPage) {
    case 0: { // HOME
      l1 = cfg.showDateOnHome ? station.dateStr : "PHONE STATION";
      String batPart = station.batteryStr + "%";
      int spaceCount = LCD_COLS - station.timeStr.length() - batPart.length();
      if (spaceCount < 1) spaceCount = 1;
      l2 = station.timeStr;
      for (int i = 0; i < spaceCount; i++) l2 += ' ';
      l2 += batPart;
      break;
    }
    case 1: { // NOTIFICATIONS
      if (station.notifCount <= 0) {
        l1 = "NOTIFS: 0";
        l2 = (station.notifApp == "Filtered") ? "Filtered apps" : "No active alerts";
      } else {
        l1 = "N:" + String(station.notifCount) + " " + station.notifApp;
        l2 = sliceScroll16(station.notifBody, scrollIndex);
      }
      break;
    }
    case 2: { // BATTERY
      String chgFlag = (station.isCharging && station.batteryStr != "--") ? " CHG" : "";
      l1 = "BAT: " + station.batteryStr + "%" + chgFlag;
      l2 = sliceScroll16(station.deviceStr, scrollIndex);
      break;
    }
    case 3: { // SYSTEM (BLE / DATA)
      if (millis() < feedbackUntilMs) {
        l1 = feedbackLine1;
        l2 = feedbackLine2;
      } else {
        l1 = bleConnected ? "BLE: OK    [SW]" : "BLE: WAIT";
        l2 = bleConnected ? ("DATA:" + station.dataStr + "   HS:SW") : ("DATA: " + station.dataStr);
      }
      break;
    }
    case 4: { // MUSIC
      String artist = station.artistStr.length() > 0 ? station.artistStr : "IDLE";
      l1 = sliceScroll16(artist, scrollIndex);
      l2 = sliceScroll16(station.songStr, scrollIndex);
      break;
    }
  }

  String out1 = pad16(l1);
  String out2 = pad16(l2);

  if (force || out1 != lastLine1) {
    lcd.setCursor(0, 0);
    lcd.print(out1);
    lastLine1 = out1;
  }
  if (force || out2 != lastLine2) {
    lcd.setCursor(0, 1);
    lcd.print(out2);
    lastLine2 = out2;
  }
}

void updateScrolling() {
  String scrollTarget = "";
  if (currentPage == 1 && station.notifCount > 0) scrollTarget = station.notifBody;
  else if (currentPage == 2) scrollTarget = station.deviceStr;
  else if (currentPage == 4) scrollTarget = station.songStr;

  if (scrollTarget.length() <= LCD_COLS) {
    scrollIndex = 0;
    return;
  }

  int maxOffset = cfg.marqueeWrap
                    ? (int)(scrollTarget.length() + 3)
                    : (int)(scrollTarget.length() - LCD_COLS + 1);
  if (maxOffset < 1) maxOffset = 1;

  unsigned long now = millis();
  unsigned long wait = scrollPaused ? SCROLL_PAUSE_MS : cfg.scrollIntervalMs;
  if (now - lastScrollMs >= wait) {
    lastScrollMs = now;
    if (scrollPaused) {
      scrollPaused = false;
    }
    scrollIndex++;
    if (scrollIndex >= maxOffset) {
      scrollIndex = 0;
      scrollPaused = true;
    }
    needsDisplayRefresh = true;
  }
}

void updateAutomation() {
  unsigned long now = millis();

  // Notification popup return
  if (popupActive && now >= popupUntilMs) {
    popupActive = false;
    currentPage = pageBeforePopup;
    scrollIndex = 0;
    scrollPaused = true;
    lastScrollMs = now;
    lastCycleMs = now;
    needsDisplayRefresh = true;
  }

  // Auto-cycle slideshow (paused during popup, joystick feedback, or within 4s of manual move)
  if (cfg.autoCycleSec > 0 && !popupActive && feedbackUntilMs == 0 && (now - lastNavMs) > 4000UL) {
    if ((now - lastCycleMs) >= cfg.autoCycleSec * 1000UL) {
      lastCycleMs = now;
      currentPage = (currentPage + 1) % PAGE_COUNT;
      scrollIndex = 0;
      scrollPaused = true;
      lastScrollMs = now;
      needsDisplayRefresh = true;
    }
  }

  // Determine desired backlight state: Quiet hours -> Sleep timer -> Low battery flash
  bool quietSuppressed = cfg.quietHoursActive && (now >= quietWakeUntilMs);
  bool sleepSuppressed = (cfg.backlightSleepSec > 0) &&
                         ((now - lastActivityMs) >= cfg.backlightSleepSec * 1000UL);

  int batPct = station.batteryStr.toInt();
  bool lowBatActive = (cfg.lowBatThreshold > 0) &&
                      (station.batteryStr != "--") &&
                      !station.isCharging &&
                      (batPct <= cfg.lowBatThreshold);

  if (quietSuppressed || sleepSuppressed) {
    setBacklight(false);
  } else if (lowBatActive) {
    if (now - lastLowBatToggleMs >= 1200UL) {
      lastLowBatToggleMs = now;
      lowBatFlashPhase = !lowBatFlashPhase;
    }
    setBacklight(lowBatFlashPhase);
  } else {
    setBacklight(true);
  }
}

void sendToggleHotspotCommand() {
  unsigned long now = millis();
  if (bleConnected && cmdChar != nullptr) {
    cmdChar->setValue(CMD_TOGGLE_HOTSPOT);
    cmdChar->notify();
    Serial.println("Sent CMD:TOGGLE_HOTSPOT via BLE notify");
    feedbackLine1 = "HOTSPOT ON/OFF";
    feedbackLine2 = "OPENED ON PHONE";
  } else {
    Serial.println("Cannot send CMD:TOGGLE_HOTSPOT - BLE not connected");
    feedbackLine1 = "BLE NOT LINKED";
    feedbackLine2 = "Connect phone";
  }
  feedbackUntilMs = now + 1500;
  needsDisplayRefresh = true;
}

// -------- Joystick Polling --------
void pollJoystick() {
  unsigned long now = millis();
  int rx = analogRead(PIN_JOY_X);
  int ry = analogRead(PIN_JOY_Y);
  int sw = digitalRead(PIN_JOY_SW);

  // Button press handling:
  //   - On Page 3 (SYSTEM / BLE & DATA):
  //       short press -> send CMD:TOGGLE_HOTSPOT to phone
  //       long press (>700ms) -> return to default page
  //   - On all other pages:
  //       press -> return to default page
  if (sw == LOW && lastSwState == HIGH && (now - lastSwMs) > SW_DEBOUNCE_MS) {
    lastSwMs = now;
    swPressStartMs = now;
    swHeld = true;
    swLongFired = false;
    wakeBacklight(now);
  } else if (sw == LOW && swHeld && !swLongFired && (now - swPressStartMs) >= SW_LONG_PRESS_MS) {
    swLongFired = true;
    popupActive = false;
    currentPage = cfg.defaultPage;
    scrollIndex = 0;
    scrollPaused = true;
    feedbackUntilMs = 0;
    lastCycleMs = now;
    needsDisplayRefresh = true;
  } else if (sw == HIGH && lastSwState == LOW && swHeld) {
    lastSwMs = now;
    swHeld = false;
    if (!swLongFired) {
      if (currentPage == 3) {
        sendToggleHotspotCommand();
      } else {
        popupActive = false;
        currentPage = cfg.defaultPage;
        scrollIndex = 0;
        scrollPaused = true;
        lastCycleMs = now;
        needsDisplayRefresh = true;
      }
    }
  }
  lastSwState = sw;

  int dx = rx - joyCenterX;
  int dy = ry - joyCenterY;

  bool centered = (abs(dx) < JOY_THRESHOLD / 2) && (abs(dy) < JOY_THRESHOLD / 2);
  if (centered) {
    joyNeutral = true;
    return;
  }

  if (!joyNeutral || (now - lastNavMs) < JOY_NAV_DEBOUNCE_MS) return;

  if (dx < -JOY_THRESHOLD || dy < -JOY_THRESHOLD) {
    // UP / LEFT -> previous page
    popupActive = false;
    currentPage = (currentPage - 1 + PAGE_COUNT) % PAGE_COUNT;
    joyNeutral = false;
    lastNavMs = now;
    lastCycleMs = now;
    scrollIndex = 0;
    scrollPaused = true;
    lastScrollMs = now;
    wakeBacklight(now);
    needsDisplayRefresh = true;
  } else if (dx > JOY_THRESHOLD || dy > JOY_THRESHOLD) {
    // DOWN / RIGHT -> next page
    popupActive = false;
    currentPage = (currentPage + 1) % PAGE_COUNT;
    joyNeutral = false;
    lastNavMs = now;
    lastCycleMs = now;
    scrollIndex = 0;
    scrollPaused = true;
    lastScrollMs = now;
    wakeBacklight(now);
    needsDisplayRefresh = true;
  }
}

// -------- Arduino Lifecycle --------
void setup() {
  Serial.begin(115200);

  Wire.begin(PIN_SDA, PIN_SCL);
  lcd.init();
  lcd.backlight();
  lcd.setCursor(0, 0);
  lcd.print("PHONE STATION V1");
  lcd.setCursor(0, 1);
  lcd.print("Booting BLE...  ");

  pinMode(PIN_JOY_SW, INPUT_PULLUP);
  delay(150);
  joyCenterX = analogRead(PIN_JOY_X);
  joyCenterY = analogRead(PIN_JOY_Y);

  // Initialize BLE Server
  BLEDevice::init(DEVICE_NAME);
  BLEDevice::setMTU(247);

  BLEServer* server = BLEDevice::createServer();
  server->setCallbacks(new StationServerCallbacks());

  BLEService* service = server->createService(SERVICE_UUID);
  BLECharacteristic* rxChar = service->createCharacteristic(
    CHARACTERISTIC_UUID,
    BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_WRITE_NR
  );
  rxChar->setCallbacks(new StationCharCallbacks());

  cmdChar = service->createCharacteristic(
    COMMAND_CHARACTERISTIC_UUID,
    BLECharacteristic::PROPERTY_READ | BLECharacteristic::PROPERTY_NOTIFY
  );
  cmdChar->addDescriptor(new BLE2902());

  service->start();

  BLEAdvertising* advertising = BLEDevice::getAdvertising();
  advertising->addServiceUUID(SERVICE_UUID);
  advertising->setScanResponse(true);
  advertising->setMinPreferred(0x06);
  advertising->setMinPreferred(0x12);
  BLEDevice::startAdvertising();

  lastActivityMs = millis();
  lastCycleMs = millis();
  delay(400);
  renderLcd(true);
  Serial.println("PHONE STATION V1 BLE Server Ready.");
}

void loop() {
  if (hasPendingPayload) {
    String copy;
    portENTER_CRITICAL(&rxMux);
    copy = pendingPayload;
    hasPendingPayload = false;
    portEXIT_CRITICAL(&rxMux);
    parsePayload(copy);
  }

  if (bleConnected != prevBleConnected) {
    prevBleConnected = bleConnected;
    if (bleConnected) wakeBacklight(millis());
    needsDisplayRefresh = true;
  }

  pollJoystick();
  updateScrolling();
  updateAutomation();

  if (feedbackUntilMs > 0 && millis() >= feedbackUntilMs) {
    feedbackUntilMs = 0;
    needsDisplayRefresh = true;
  }

  if (needsDisplayRefresh) {
    needsDisplayRefresh = false;
    renderLcd(false);
  }

  delay(20);
}

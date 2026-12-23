package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ScrollSpeed
import com.example.model.StationSettings
import com.example.protocol.StationProtocol
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.stationDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "phone_station_settings"
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val AUTO_CONNECT = booleanPreferencesKey("auto_connect")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val SHARE_NOTIFICATIONS = booleanPreferencesKey("share_notifications")
        val SHARE_MUSIC = booleanPreferencesKey("share_music")
        val SHARE_BATTERY = booleanPreferencesKey("share_battery")
        val SHARE_MOBILE_DATA = booleanPreferencesKey("share_mobile_data")
        val PREFERRED_DEVICE_ADDRESS = stringPreferencesKey("preferred_device_address")
        val PREFERRED_DEVICE_NAME = stringPreferencesKey("preferred_device_name")

        val BACKLIGHT_SLEEP_SECONDS = intPreferencesKey("backlight_sleep_seconds")
        val QUIET_HOURS_ENABLED = booleanPreferencesKey("quiet_hours_enabled")
        val QUIET_HOURS_START_HOUR = intPreferencesKey("quiet_hours_start_hour")
        val QUIET_HOURS_END_HOUR = intPreferencesKey("quiet_hours_end_hour")
        val NOTIF_POPUP_SECONDS = intPreferencesKey("notif_popup_seconds")
        val AUTO_CYCLE_SECONDS = intPreferencesKey("auto_cycle_seconds")
        val SCROLL_SPEED = stringPreferencesKey("scroll_speed")
        val MARQUEE_WRAP = booleanPreferencesKey("marquee_wrap")
        val USE_24_HOUR_CLOCK = booleanPreferencesKey("use_24_hour_clock")
        val SHOW_DATE_ON_HOME = booleanPreferencesKey("show_date_on_home")
        val LOW_BATTERY_FLASH_ENABLED = booleanPreferencesKey("low_battery_flash_enabled")
        val LOW_BATTERY_THRESHOLD = intPreferencesKey("low_battery_threshold")
        val MUTED_NOTIFICATION_PACKAGES = stringSetPreferencesKey("muted_notification_packages")
        val DEFAULT_PAGE = intPreferencesKey("default_page")
    }

    val settingsFlow: Flow<StationSettings> = context.stationDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(androidx.datastore.preferences.core.emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val rawSpeed = prefs[Keys.SCROLL_SPEED] ?: ScrollSpeed.NORMAL.name
            val speed = ScrollSpeed.entries.firstOrNull { it.name == rawSpeed } ?: ScrollSpeed.NORMAL
            StationSettings(
                autoConnect = prefs[Keys.AUTO_CONNECT] ?: true,
                autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
                shareNotifications = prefs[Keys.SHARE_NOTIFICATIONS] ?: true,
                shareMusic = prefs[Keys.SHARE_MUSIC] ?: true,
                shareBattery = prefs[Keys.SHARE_BATTERY] ?: true,
                shareMobileData = prefs[Keys.SHARE_MOBILE_DATA] ?: true,
                preferredDeviceAddress = prefs[Keys.PREFERRED_DEVICE_ADDRESS] ?: "",
                preferredDeviceName = prefs[Keys.PREFERRED_DEVICE_NAME]
                    ?: StationProtocol.TARGET_DEVICE_NAME,
                backlightSleepSeconds = (prefs[Keys.BACKLIGHT_SLEEP_SECONDS] ?: 0).coerceAtLeast(0),
                quietHoursEnabled = prefs[Keys.QUIET_HOURS_ENABLED] ?: false,
                quietHoursStartHour = (prefs[Keys.QUIET_HOURS_START_HOUR] ?: 22).coerceIn(0, 23),
                quietHoursEndHour = (prefs[Keys.QUIET_HOURS_END_HOUR] ?: 7).coerceIn(0, 23),
                notifPopupSeconds = (prefs[Keys.NOTIF_POPUP_SECONDS] ?: 5).coerceIn(0, 60),
                autoCycleSeconds = (prefs[Keys.AUTO_CYCLE_SECONDS] ?: 0).coerceIn(0, 120),
                scrollSpeed = speed,
                marqueeWrap = prefs[Keys.MARQUEE_WRAP] ?: true,
                use24HourClock = prefs[Keys.USE_24_HOUR_CLOCK] ?: true,
                showDateOnHome = prefs[Keys.SHOW_DATE_ON_HOME] ?: false,
                lowBatteryFlashEnabled = prefs[Keys.LOW_BATTERY_FLASH_ENABLED] ?: false,
                lowBatteryThreshold = (prefs[Keys.LOW_BATTERY_THRESHOLD] ?: 20).coerceIn(5, 50),
                mutedNotificationPackages = prefs[Keys.MUTED_NOTIFICATION_PACKAGES] ?: emptySet(),
                defaultPage = (prefs[Keys.DEFAULT_PAGE] ?: 0).coerceIn(0, 4),
            )
        }

    suspend fun setAutoConnect(enabled: Boolean) {
        context.stationDataStore.edit { it[Keys.AUTO_CONNECT] = enabled }
    }

    suspend fun setAutoReconnect(enabled: Boolean) {
        context.stationDataStore.edit { it[Keys.AUTO_RECONNECT] = enabled }
    }

    suspend fun setShareNotifications(enabled: Boolean) {
        context.stationDataStore.edit { it[Keys.SHARE_NOTIFICATIONS] = enabled }
    }

    suspend fun setShareMusic(enabled: Boolean) {
        context.stationDataStore.edit { it[Keys.SHARE_MUSIC] = enabled }
    }

    suspend fun setShareBattery(enabled: Boolean) {
        context.stationDataStore.edit { it[Keys.SHARE_BATTERY] = enabled }
    }

    suspend fun setShareMobileData(enabled: Boolean) {
        context.stationDataStore.edit { it[Keys.SHARE_MOBILE_DATA] = enabled }
    }

    suspend fun setPreferredDevice(address: String, name: String) {
        context.stationDataStore.edit {
            it[Keys.PREFERRED_DEVICE_ADDRESS] = address
            it[Keys.PREFERRED_DEVICE_NAME] = name.ifBlank { StationProtocol.TARGET_DEVICE_NAME }
        }
    }

    suspend fun clearPreferredDevice() {
        context.stationDataStore.edit {
            it[Keys.PREFERRED_DEVICE_ADDRESS] = ""
            it[Keys.PREFERRED_DEVICE_NAME] = StationProtocol.TARGET_DEVICE_NAME
        }
    }

    suspend fun setBacklightSleepSeconds(seconds: Int) {
        context.stationDataStore.edit { it[Keys.BACKLIGHT_SLEEP_SECONDS] = seconds.coerceAtLeast(0) }
    }

    suspend fun setQuietHoursEnabled(enabled: Boolean) {
        context.stationDataStore.edit { it[Keys.QUIET_HOURS_ENABLED] = enabled }
    }

    suspend fun setQuietHoursStartHour(hour: Int) {
        context.stationDataStore.edit { it[Keys.QUIET_HOURS_START_HOUR] = hour.coerceIn(0, 23) }
    }

    suspend fun setQuietHoursEndHour(hour: Int) {
        context.stationDataStore.edit { it[Keys.QUIET_HOURS_END_HOUR] = hour.coerceIn(0, 23) }
    }

    suspend fun setNotifPopupSeconds(seconds: Int) {
        context.stationDataStore.edit { it[Keys.NOTIF_POPUP_SECONDS] = seconds.coerceIn(0, 60) }
    }

    suspend fun setAutoCycleSeconds(seconds: Int) {
        context.stationDataStore.edit { it[Keys.AUTO_CYCLE_SECONDS] = seconds.coerceIn(0, 120) }
    }

    suspend fun setScrollSpeed(speed: ScrollSpeed) {
        context.stationDataStore.edit { it[Keys.SCROLL_SPEED] = speed.name }
    }

    suspend fun setMarqueeWrap(wrap: Boolean) {
        context.stationDataStore.edit { it[Keys.MARQUEE_WRAP] = wrap }
    }

    suspend fun setUse24HourClock(use24Hour: Boolean) {
        context.stationDataStore.edit { it[Keys.USE_24_HOUR_CLOCK] = use24Hour }
    }

    suspend fun setShowDateOnHome(show: Boolean) {
        context.stationDataStore.edit { it[Keys.SHOW_DATE_ON_HOME] = show }
    }

    suspend fun setLowBatteryFlashEnabled(enabled: Boolean) {
        context.stationDataStore.edit { it[Keys.LOW_BATTERY_FLASH_ENABLED] = enabled }
    }

    suspend fun setLowBatteryThreshold(percent: Int) {
        context.stationDataStore.edit { it[Keys.LOW_BATTERY_THRESHOLD] = percent.coerceIn(5, 50) }
    }

    suspend fun toggleMutedNotificationPackage(packageName: String) {
        val cleaned = packageName.trim().lowercase()
        if (cleaned.isEmpty()) return
        context.stationDataStore.edit { prefs ->
            val current = prefs[Keys.MUTED_NOTIFICATION_PACKAGES]?.toMutableSet() ?: mutableSetOf()
            if (!current.add(cleaned)) {
                current.remove(cleaned)
            }
            prefs[Keys.MUTED_NOTIFICATION_PACKAGES] = current
        }
    }

    suspend fun addMutedNotificationPackage(packageName: String) {
        val cleaned = packageName.trim().lowercase()
        if (cleaned.isEmpty()) return
        context.stationDataStore.edit { prefs ->
            val current = prefs[Keys.MUTED_NOTIFICATION_PACKAGES]?.toMutableSet() ?: mutableSetOf()
            current.add(cleaned)
            prefs[Keys.MUTED_NOTIFICATION_PACKAGES] = current
        }
    }

    suspend fun removeMutedNotificationPackage(packageName: String) {
        val cleaned = packageName.trim().lowercase()
        context.stationDataStore.edit { prefs ->
            val current = prefs[Keys.MUTED_NOTIFICATION_PACKAGES]?.toMutableSet() ?: mutableSetOf()
            current.remove(cleaned)
            prefs[Keys.MUTED_NOTIFICATION_PACKAGES] = current
        }
    }

    suspend fun setDefaultPage(pageIndex: Int) {
        context.stationDataStore.edit { it[Keys.DEFAULT_PAGE] = pageIndex.coerceIn(0, 4) }
    }

    suspend fun resetDisplaySettings() {
        context.stationDataStore.edit { prefs ->
            prefs.remove(Keys.BACKLIGHT_SLEEP_SECONDS)
            prefs.remove(Keys.QUIET_HOURS_ENABLED)
            prefs.remove(Keys.QUIET_HOURS_START_HOUR)
            prefs.remove(Keys.QUIET_HOURS_END_HOUR)
            prefs.remove(Keys.NOTIF_POPUP_SECONDS)
            prefs.remove(Keys.AUTO_CYCLE_SECONDS)
            prefs.remove(Keys.SCROLL_SPEED)
            prefs.remove(Keys.MARQUEE_WRAP)
            prefs.remove(Keys.USE_24_HOUR_CLOCK)
            prefs.remove(Keys.SHOW_DATE_ON_HOME)
            prefs.remove(Keys.LOW_BATTERY_FLASH_ENABLED)
            prefs.remove(Keys.LOW_BATTERY_THRESHOLD)
            prefs.remove(Keys.MUTED_NOTIFICATION_PACKAGES)
            prefs.remove(Keys.DEFAULT_PAGE)
        }
    }
}

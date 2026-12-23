package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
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
}

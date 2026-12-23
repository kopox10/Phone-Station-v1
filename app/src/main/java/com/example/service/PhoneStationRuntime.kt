package com.example.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.data.BleStationManager
import com.example.data.SettingsRepository
import com.example.data.StationTelemetryHub
import com.example.model.BleConnectionState
import com.example.model.StationConnectionSnapshot
import com.example.model.StationSettings
import com.example.model.StationTelemetry
import com.example.protocol.StationProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shared process-level runtime coordinating telemetry collectors, BLE GATT client,
 * DataStore settings, and the foreground background service without leaking Activities.
 */
object PhoneStationRuntime {
    private const val TAG = "PS_Runtime"
    private const val CMD_CHANNEL_ID = "phone_station_cmd_channel"
    private const val CMD_NOTIFICATION_ID = 1002

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var initialized = false
    private var appContextRef: Context? = null
    private val isAppInForeground = AtomicBoolean(false)

    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var bleManager: BleStationManager
        private set
    lateinit var telemetryHub: StationTelemetryHub
        private set

    private val _settings = MutableStateFlow(StationSettings())
    val settings: StateFlow<StationSettings> = _settings.asStateFlow()

    val telemetry: StateFlow<StationTelemetry>
        get() = telemetryHub.telemetry

    val connection: StateFlow<StationConnectionSnapshot>
        get() = bleManager.snapshot

    private var settingsJob: Job? = null
    private var syncJob: Job? = null
    private var commandJob: Job? = null
    @Volatile
    private var lastSentPayload: String = ""
    @Volatile
    private var lastSentTimeMs: Long = 0L

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appContext = context.applicationContext
            appContextRef = appContext
            settingsRepository = SettingsRepository(appContext)
            bleManager = BleStationManager(appContext)
            telemetryHub = StationTelemetryHub(appContext)
            telemetryHub.start()
            ensureCommandChannel(appContext)
            startObservers()
            initialized = true
        }
    }

    fun setAppInForeground(foreground: Boolean) {
        isAppInForeground.set(foreground)
    }

    private fun startObservers() {
        settingsJob?.cancel()
        settingsJob = scope.launch {
            settingsRepository.settingsFlow.collect { prefs ->
                _settings.value = prefs
                bleManager.updatePreferences(
                    autoConnect = prefs.autoConnect,
                    autoReconnect = prefs.autoReconnect,
                    preferredAddress = prefs.preferredDeviceAddress,
                    preferredName = prefs.preferredDeviceName,
                )
            }
        }

        syncJob?.cancel()
        syncJob = scope.launch {
            launch {
                combine(
                    telemetryHub.telemetry,
                    _settings,
                    bleManager.snapshot,
                ) { tel, cfg, conn ->
                    StationProtocol.buildPayload(tel, cfg) to conn.state
                }
                    .distinctUntilChanged()
                    .collect { (payload, state) ->
                        try {
                            if (state == BleConnectionState.CONNECTED) {
                                delay(180L)
                                if (bleManager.isConnected() && payload != lastSentPayload) {
                                    val sent = bleManager.sendPayload(payload)
                                    if (sent) {
                                        lastSentPayload = payload
                                        lastSentTimeMs = System.currentTimeMillis()
                                    }
                                }
                            } else {
                                lastSentPayload = ""
                                lastSentTimeMs = 0L
                            }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (t: Throwable) {
                            Log.e(TAG, "Error in BLE telemetry sync loop", t)
                        }
                    }
            }

            // Periodic watchdog: retries failed sends quickly (every 3s) and sends a fresh
            // time/telemetry heartbeat every 60s even when no field changed.
            while (true) {
                delay(3_000L)
                try {
                    if (bleManager.isConnected()) {
                        val payload = StationProtocol.buildPayload(
                            telemetryHub.telemetry.value,
                            _settings.value,
                        )
                        val now = System.currentTimeMillis()
                        val needsRetry = payload != lastSentPayload
                        val needsHeartbeat = (now - lastSentTimeMs) >= 60_000L
                        if (needsRetry || needsHeartbeat) {
                            val sent = bleManager.sendPayload(payload)
                            if (sent) {
                                lastSentPayload = payload
                                lastSentTimeMs = System.currentTimeMillis()
                            }
                        }
                    } else {
                        lastSentPayload = ""
                        lastSentTimeMs = 0L
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Log.e(TAG, "Error in BLE heartbeat/retry loop", t)
                }
            }
        }

        commandJob?.cancel()
        commandJob = scope.launch {
            bleManager.commands.collect { rawCommand ->
                try {
                    handleEsp32Command(rawCommand)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to handle ESP32 command '$rawCommand'", t)
                }
            }
        }
    }

    private suspend fun handleEsp32Command(rawCommand: String) {
        val cmd = rawCommand.trim().uppercase()
        Log.i(TAG, "Received ESP32 command: $cmd")

        if (cmd == StationProtocol.CMD_TOGGLE_HOTSPOT || cmd.contains("TOGGLE_HOTSPOT")) {
            val ctx = appContextRef ?: return
            openHotspotSettingsHonest(ctx)
        }
    }

    /**
     * Standard non-system Android apps cannot silently toggle the internet Wi-Fi Hotspot
     * (TETHER_PRIVILEGED is system/privileged-only). Opens Android's real Hotspot & Tethering
     * screen directly when foreground, or posts a tap-to-open notification when backgrounded.
     */
    private fun openHotspotSettingsHonest(context: Context) {
        val hotspotIntent = buildHotspotSettingsIntent(context)
        if (isAppInForeground.get()) {
            try {
                context.startActivity(hotspotIntent)
                bleManager.addLog("SYS", "Opened Hotspot & Tethering settings (ON/OFF)")
                return
            } catch (t: Throwable) {
                Log.w(TAG, "Could not launch Hotspot settings directly; posting notification", t)
            }
        }
        postHotspotActionNotification(context, hotspotIntent)
        bleManager.addLog("SYS", "Posted Hotspot ON/OFF notification (app in background)")
    }

    private fun buildHotspotSettingsIntent(context: Context): Intent {
        val pm = context.packageManager
        val tetherIntent = Intent(Intent.ACTION_MAIN).apply {
            setClassName("com.android.settings", "com.android.settings.TetherSettings")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (tetherIntent.resolveActivity(pm) != null) {
            return tetherIntent
        }
        val wirelessIntent = Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (wirelessIntent.resolveActivity(pm) != null) {
            return wirelessIntent
        }
        return Intent(Settings.ACTION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
    }

    private fun postHotspotActionNotification(context: Context, intent: Intent) {
        try {
            ensureCommandChannel(context)
            val pending = PendingIntent.getActivity(
                context,
                CMD_NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notification = NotificationCompat.Builder(context, CMD_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setContentTitle("Phone Station Joystick")
                .setContentText("Tap to turn Hotspot ON or OFF")
                .setContentIntent(pending)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .build()
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.notify(CMD_NOTIFICATION_ID, notification)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to post Hotspot action notification", t)
        }
    }

    private fun ensureCommandChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CMD_CHANNEL_ID,
                "Phone Station Joystick Actions",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Quick actions triggered by the ESP32 joystick button"
            }
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    suspend fun sendCurrentPayloadNow(): Boolean {
        val payload = StationProtocol.buildPayload(telemetryHub.telemetry.value, _settings.value)
        val ok = bleManager.sendPayload(payload)
        if (ok) {
            lastSentPayload = payload
            lastSentTimeMs = System.currentTimeMillis()
        }
        return ok
    }
}

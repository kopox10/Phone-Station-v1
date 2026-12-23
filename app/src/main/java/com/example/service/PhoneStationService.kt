package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.model.BleConnectionState
import com.example.util.DevicePermissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PhoneStationService : Service() {

    companion object {
        const val CHANNEL_ID = "phone_station_ble_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.example.action.START_STATION"
        const val ACTION_STOP = "com.example.action.STOP_STATION"
        const val ACTION_RECONNECT = "com.example.action.RECONNECT_STATION"

        fun start(context: Context): Boolean {
            val intent = Intent(context, PhoneStationService::class.java).apply {
                action = ACTION_START
            }
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            } catch (_: Exception) {
                false
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, PhoneStationService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
                context.stopService(Intent(context, PhoneStationService::class.java))
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var notificationUpdateJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        PhoneStationRuntime.ensureInitialized(applicationContext)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                PhoneStationRuntime.bleManager.setServiceRunning(false)
                PhoneStationRuntime.bleManager.disconnect()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RECONNECT -> {
                ensureForeground()
                PhoneStationRuntime.bleManager.setServiceRunning(true)
                PhoneStationRuntime.bleManager.manualReconnect()
                return START_STICKY
            }
            else -> {
                ensureForeground()
                PhoneStationRuntime.bleManager.setServiceRunning(true)
                observeForNotification()

                val cfg = PhoneStationRuntime.settings.value
                val conn = PhoneStationRuntime.connection.value
                if (cfg.autoConnect &&
                    conn.state == BleConnectionState.DISCONNECTED &&
                    DevicePermissions.hasBleScanPermission(this)
                ) {
                    PhoneStationRuntime.bleManager.manualReconnect()
                }
                return START_STICKY
            }
        }
    }

    private fun ensureForeground() {
        val notification = buildNotification(
            statusLine = "Initializing BLE link...",
            detailLine = "Waiting for PHONE STATION"
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: SecurityException) {
            PhoneStationRuntime.bleManager.addLog(
                "ERR",
                "Foreground service requires Bluetooth permission on this Android version"
            )
            PhoneStationRuntime.bleManager.setServiceRunning(false)
            stopSelf()
        } catch (_: Exception) {
            PhoneStationRuntime.bleManager.setServiceRunning(false)
            stopSelf()
        }
    }

    private fun observeForNotification() {
        if (notificationUpdateJob != null) return
        val nm = getSystemService(NotificationManager::class.java)
        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

        notificationUpdateJob = serviceScope.launch {
            combine(
                PhoneStationRuntime.connection,
                PhoneStationRuntime.telemetry,
            ) { conn, tel ->
                val status = when (conn.state) {
                    BleConnectionState.CONNECTED ->
                        "Connected • ${conn.connectedDeviceName.ifBlank { "PHONE STATION" }}"
                    BleConnectionState.CONNECTING -> "Connecting to ESP32..."
                    BleConnectionState.DISCOVERING -> "Negotiating GATT & MTU..."
                    BleConnectionState.SCANNING -> "Scanning for PHONE STATION..."
                    BleConnectionState.ERROR -> conn.lastError ?: "Connection error"
                    BleConnectionState.DISCONNECTED -> "Disconnected"
                }
                val syncLabel = conn.lastSyncTimeMs?.let {
                    "Sync ${timeFmt.format(Date(it))}"
                } ?: "Not synced yet"
                val detail = "BAT ${tel.battery.levelPercent}% • DATA ${tel.mobileData.state.label} • $syncLabel"
                status to detail
            }.collect { (status, detail) ->
                nm?.notify(NOTIFICATION_ID, buildNotification(status, detail))
            }
        }
    }

    private fun buildNotification(statusLine: String, detailLine: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val reconnectIntent = Intent(this, PhoneStationService::class.java).apply {
            action = ACTION_RECONNECT
        }
        val reconnectPending = PendingIntent.getService(
            this, 1, reconnectIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, PhoneStationService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this, 2, stopIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("PHONE STATION V1 — $statusLine")
            .setContentText(detailLine)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, getString(R.string.action_reconnect), reconnectPending)
            .addAction(0, getString(R.string.action_stop_service), stopPending)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        PhoneStationRuntime.bleManager.setServiceRunning(false)
        notificationUpdateJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

package com.example.data

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telephony.TelephonyManager
import android.util.Log
import com.example.model.BatteryInfo
import com.example.model.ClockInfo
import com.example.model.MediaInfo
import com.example.model.MobileDataInfo
import com.example.model.MobileDataState
import com.example.model.StationTelemetry
import com.example.util.DevicePermissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class StationTelemetryHub(private val context: Context) {

    companion object {
        private const val TAG = "PS_TelemetryHub"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _telemetry = MutableStateFlow(
        StationTelemetry(
            deviceName = resolveDeviceName(),
            androidVersionLabel = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        )
    )
    val telemetry: StateFlow<StationTelemetry> = _telemetry.asStateFlow()

    @Volatile
    private var started = false
    private var clockJob: Job? = null
    private var notifCollectJob: Job? = null
    private var mediaTickJob: Job? = null

    private var activeMediaController: MediaController? = null
    private var mediaSessionManager: MediaSessionManager? = null
    private var mediaListenerRegistered: Boolean = false
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallbackRegistered = false
    private var batteryReceiverRegistered = false
    private var timeReceiverRegistered = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent == null) return
            try {
                updateBatteryFromIntent(intent)
            } catch (t: Throwable) {
                Log.w(TAG, "Error handling battery broadcast", t)
            }
        }
    }

    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            try {
                refreshClock()
            } catch (t: Throwable) {
                Log.w(TAG, "Error handling time broadcast", t)
            }
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refreshMobileData()
        override fun onLost(network: Network) = refreshMobileData()
        override fun onCapabilitiesChanged(network: Network, nc: NetworkCapabilities) =
            refreshMobileData()
    }

    private val activeSessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        try {
            bindBestMediaControllerOnMain(controllers.orEmpty())
        } catch (t: Throwable) {
            Log.e(TAG, "Crash prevented in OnActiveSessionsChangedListener", t)
        }
    }

    private val mediaCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            try {
                publishMediaFromController(activeMediaController)
            } catch (t: Throwable) {
                Log.w(TAG, "Error in onMetadataChanged", t)
            }
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            try {
                publishMediaFromController(activeMediaController)
            } catch (t: Throwable) {
                Log.w(TAG, "Error in onPlaybackStateChanged", t)
            }
        }

        override fun onSessionDestroyed() {
            try {
                refreshMediaSessionsOnMain()
            } catch (t: Throwable) {
                Log.w(TAG, "Error in onSessionDestroyed", t)
            }
        }
    }

    fun start() {
        if (started) {
            refreshAll()
            return
        }
        started = true

        registerBatteryReceiver()
        registerTimeReceiver()
        registerNetworkCallback()

        clockJob = scope.launch {
            while (true) {
                try {
                    refreshClock()
                } catch (t: Throwable) {
                    Log.w(TAG, "Clock ticker error", t)
                }
                delay(10_000L)
            }
        }

        notifCollectJob = scope.launch {
            StationNotificationBridge.notifications.collectLatest { list ->
                val granted = DevicePermissions.isNotificationListenerGranted(context)
                _telemetry.update {
                    it.copy(
                        notifications = if (granted) list else emptyList(),
                        notificationAccessGranted = granted,
                    )
                }
            }
        }

        mediaTickJob = scope.launch {
            StationNotificationBridge.mediaRefreshTick.collectLatest {
                refreshPermissionAndMedia()
            }
        }

        refreshAll()
    }

    fun refreshAll() {
        try {
            readInitialBattery()
            refreshClock()
            refreshMobileData()
            refreshPermissionAndMedia()
        } catch (t: Throwable) {
            Log.e(TAG, "Error in refreshAll", t)
        }
    }

    /**
     * Safe to call from any thread (UI, Default dispatcher, or listener callback).
     * All MediaSessionManager / MediaController listener registration is dispatched
     * onto the Main Looper to avoid Looper.prepare() crashes.
     */
    fun refreshPermissionAndMedia() {
        val granted = DevicePermissions.isNotificationListenerGranted(context)
        _telemetry.update {
            it.copy(
                notificationAccessGranted = granted,
                notifications = if (granted) StationNotificationBridge.notifications.value else emptyList(),
            )
        }

        mainHandler.post {
            try {
                if (granted) {
                    registerMediaSessionListenerOnMain()
                    refreshMediaSessionsOnMain()
                } else {
                    unregisterMediaSessionListenerOnMain()
                    _telemetry.update {
                        it.copy(media = MediaInfo(title = "Nothing playing", hasActiveSession = false))
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Crash prevented while refreshing MediaSession state", t)
                unregisterMediaSessionListenerOnMain()
                _telemetry.update {
                    it.copy(media = MediaInfo(title = "Nothing playing", hasActiveSession = false))
                }
            }
        }
    }

    private fun registerBatteryReceiver() {
        if (batteryReceiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val sticky = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(batteryReceiver, filter)
            }.also { batteryReceiverRegistered = true }
        } catch (t: Throwable) {
            Log.w(TAG, "Could not register battery receiver", t)
            null
        }
        if (sticky != null) {
            updateBatteryFromIntent(sticky)
        }
    }

    private fun readInitialBattery() {
        val sticky = try {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (t: Throwable) {
            Log.w(TAG, "Could not read sticky battery intent", t)
            null
        }
        if (sticky != null) {
            updateBatteryFromIntent(sticky)
        } else {
            try {
                val bm = context.getSystemService(BatteryManager::class.java)
                val cap = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
                if (cap in 0..100) {
                    _telemetry.update {
                        it.copy(battery = it.battery.copy(levelPercent = cap))
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "BatteryManager fallback failed", t)
            }
        }
    }

    private fun updateBatteryFromIntent(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val percent = if (level >= 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 0
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val source = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC Charger"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> if (isCharging) "Charging" else "Battery"
        }
        _telemetry.update {
            it.copy(battery = BatteryInfo(percent, isCharging, source))
        }
    }

    private fun registerTimeReceiver() {
        if (timeReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(timeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(timeReceiver, filter)
            }
            timeReceiverRegistered = true
        } catch (t: Throwable) {
            Log.w(TAG, "Could not register time receiver", t)
        }
    }

    private fun refreshClock() {
        val now = Date()
        val tz = TimeZone.getDefault()
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault()).apply { timeZone = tz }
        val dateFmt = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).apply { timeZone = tz }
        val nextTime = timeFmt.format(now)
        val nextDate = dateFmt.format(now)
        val nextTz = tz.id
        val current = _telemetry.value.clock
        if (current.timeText == nextTime && current.dateText == nextDate && current.timezoneId == nextTz) {
            return
        }
        _telemetry.update {
            it.copy(
                clock = ClockInfo(
                    timeText = nextTime,
                    dateText = nextDate,
                    timezoneId = nextTz,
                    timestampMs = now.time,
                )
            )
        }
    }

    private fun registerNetworkCallback() {
        connectivityManager = context.getSystemService(ConnectivityManager::class.java)
        try {
            connectivityManager?.registerDefaultNetworkCallback(networkCallback)
            networkCallbackRegistered = true
        } catch (t: Throwable) {
            Log.w(TAG, "Could not register default network callback", t)
        }
    }

    /**
     * Honestly determines mobile data status using permitted Android APIs only.
     * Avoids requiring privileged system permissions (`MODIFY_PHONE_STATE`).
     */
    fun refreshMobileData() {
        val cellularActive = try {
            val cm = connectivityManager ?: context.getSystemService(ConnectivityManager::class.java)
            val activeNetwork = cm?.activeNetwork
            val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        } catch (t: Throwable) {
            Log.w(TAG, "ConnectivityManager check failed", t)
            false
        }

        if (cellularActive) {
            _telemetry.update {
                it.copy(
                    mobileData = MobileDataInfo(
                        state = MobileDataState.ON,
                        detail = "Active cellular data transport detected",
                        detectionMethod = "ConnectivityManager",
                        isRestrictedByOs = false,
                    )
                )
            }
            return
        }

        val globalValue = try {
            Settings.Global.getInt(context.contentResolver, "mobile_data", -1)
        } catch (t: Throwable) {
            Log.w(TAG, "Settings.Global mobile_data check failed", t)
            -1
        }
        if (globalValue == 1 || globalValue == 0) {
            _telemetry.update {
                it.copy(
                    mobileData = MobileDataInfo(
                        state = if (globalValue == 1) MobileDataState.ON else MobileDataState.OFF,
                        detail = if (globalValue == 1) {
                            "Mobile data toggle is enabled (Wi-Fi or idle may be active)"
                        } else {
                            "Mobile data toggle is disabled"
                        },
                        detectionMethod = "Settings.Global (read-only)",
                        isRestrictedByOs = false,
                    )
                )
            }
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val tm = context.getSystemService(TelephonyManager::class.java)
            try {
                if (tm != null) {
                    val enabled = tm.isDataEnabled
                    _telemetry.update {
                        it.copy(
                            mobileData = MobileDataInfo(
                                state = if (enabled) MobileDataState.ON else MobileDataState.OFF,
                                detail = if (enabled) "Mobile data enabled" else "Mobile data disabled",
                                detectionMethod = "TelephonyManager.isDataEnabled",
                                isRestrictedByOs = false,
                            )
                        )
                    }
                    return
                }
            } catch (_: SecurityException) {
                _telemetry.update {
                    it.copy(
                        mobileData = MobileDataInfo(
                            state = MobileDataState.RESTRICTED,
                            detail = "Restricted by Android OS security policy when Wi-Fi is active. Cannot be toggled without system privileges.",
                            detectionMethod = "OS Restricted",
                            isRestrictedByOs = true,
                        )
                    )
                }
                return
            } catch (t: Throwable) {
                Log.w(TAG, "TelephonyManager.isDataEnabled failed", t)
            }
        }

        _telemetry.update {
            it.copy(
                mobileData = MobileDataInfo(
                    state = MobileDataState.UNKNOWN,
                    detail = "No active cellular transport and global setting unavailable",
                    detectionMethod = "ConnectivityManager",
                    isRestrictedByOs = true,
                )
            )
        }
    }

    private fun registerMediaSessionListenerOnMain() {
        val msm = context.getSystemService(MediaSessionManager::class.java) ?: return
        if (mediaListenerRegistered && mediaSessionManager === msm) return

        val component = ComponentName(context, StationNotificationListenerService::class.java)
        try {
            // Explicitly pass mainHandler — calling without a Handler off the main Looper crashes!
            msm.addOnActiveSessionsChangedListener(activeSessionsListener, component, mainHandler)
            mediaSessionManager = msm
            mediaListenerRegistered = true
            Log.i(TAG, "MediaSession active sessions listener registered on Main Looper")
        } catch (se: SecurityException) {
            Log.w(TAG, "SecurityException registering MediaSession listener", se)
            mediaListenerRegistered = false
            mediaSessionManager = null
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to register MediaSession listener", t)
            mediaListenerRegistered = false
            mediaSessionManager = null
        }
    }

    private fun unregisterMediaSessionListenerOnMain() {
        try {
            if (mediaListenerRegistered) {
                mediaSessionManager?.removeOnActiveSessionsChangedListener(activeSessionsListener)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Error removing MediaSession listener", t)
        }
        mediaListenerRegistered = false
        mediaSessionManager = null
        safeUnregisterActiveController()
    }

    private fun refreshMediaSessionsOnMain() {
        val msm = context.getSystemService(MediaSessionManager::class.java) ?: return
        val component = ComponentName(context, StationNotificationListenerService::class.java)
        val controllers = try {
            msm.getActiveSessions(component).orEmpty()
        } catch (se: SecurityException) {
            Log.w(TAG, "SecurityException calling getActiveSessions", se)
            mediaListenerRegistered = false
            emptyList()
        } catch (t: Throwable) {
            Log.e(TAG, "Error calling getActiveSessions", t)
            emptyList()
        }
        bindBestMediaControllerOnMain(controllers)
    }

    private fun safeUnregisterActiveController() {
        val previous = activeMediaController
        activeMediaController = null
        if (previous != null) {
            try {
                previous.unregisterCallback(mediaCallback)
            } catch (t: Throwable) {
                Log.w(TAG, "Error unregistering previous MediaController callback", t)
            }
        }
    }

    private fun bindBestMediaControllerOnMain(controllers: List<MediaController?>) {
        safeUnregisterActiveController()

        val valid = controllers.filterNotNull()
        val best = valid.firstOrNull { controller ->
            try {
                controller.playbackState?.state == PlaybackState.STATE_PLAYING
            } catch (_: Throwable) {
                false
            }
        } ?: valid.firstOrNull()

        if (best != null) {
            try {
                // Explicitly pass mainHandler so callback registration never crashes off-Looper
                best.registerCallback(mediaCallback, mainHandler)
                activeMediaController = best
            } catch (t: Throwable) {
                Log.w(TAG, "Could not register MediaController callback", t)
                activeMediaController = null
            }
            publishMediaFromController(best)
        } else {
            _telemetry.update {
                it.copy(
                    media = MediaInfo(
                        title = "Nothing playing",
                        artist = "",
                        sourceApp = "",
                        isPlaying = false,
                        hasActiveSession = false,
                    )
                )
            }
        }
    }

    private fun publishMediaFromController(controller: MediaController?) {
        if (controller == null) {
            _telemetry.update {
                it.copy(media = MediaInfo(title = "Nothing playing", hasActiveSession = false))
            }
            return
        }

        val state = try {
            controller.playbackState?.state
        } catch (t: Throwable) {
            Log.w(TAG, "Could not read playbackState", t)
            null
        }
        val isPlaying = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING

        val meta = try {
            controller.metadata
        } catch (t: Throwable) {
            Log.w(TAG, "Could not read MediaMetadata", t)
            null
        }

        val title = safeGetMetadataText(meta, MediaMetadata.METADATA_KEY_TITLE)
            .ifBlank { safeGetMetadataText(meta, MediaMetadata.METADATA_KEY_DISPLAY_TITLE) }

        val artist = safeGetMetadataText(meta, MediaMetadata.METADATA_KEY_ARTIST)
            .ifBlank { safeGetMetadataText(meta, MediaMetadata.METADATA_KEY_ALBUM_ARTIST) }
            .ifBlank { safeGetMetadataText(meta, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) }

        val pkg = try {
            controller.packageName.orEmpty()
        } catch (_: Throwable) {
            ""
        }
        val sourceApp = if (pkg.isNotBlank()) resolvePackageLabel(pkg) else ""

        if (title.isBlank()) {
            _telemetry.update {
                it.copy(
                    media = MediaInfo(
                        title = "Nothing playing",
                        artist = "",
                        sourceApp = sourceApp,
                        isPlaying = false,
                        hasActiveSession = true,
                    )
                )
            }
        } else {
            _telemetry.update {
                it.copy(
                    media = MediaInfo(
                        title = title,
                        artist = artist,
                        sourceApp = sourceApp,
                        isPlaying = isPlaying,
                        hasActiveSession = true,
                    )
                )
            }
        }
    }

    private fun safeGetMetadataText(meta: MediaMetadata?, key: String): String {
        if (meta == null) return ""
        return try {
            meta.getText(key)?.toString()?.trim().orEmpty()
        } catch (_: Throwable) {
            try {
                meta.getString(key)?.trim().orEmpty()
            } catch (t: Throwable) {
                Log.w(TAG, "Failed reading metadata key '$key'", t)
                ""
            }
        }
    }

    private fun resolvePackageLabel(pkg: String): String {
        if (pkg.isBlank()) return ""
        return try {
            val info = context.packageManager.getApplicationInfo(pkg, PackageManager.GET_META_DATA)
            context.packageManager.getApplicationLabel(info)?.toString().orEmpty()
                .ifBlank { fallbackLabel(pkg) }
        } catch (_: Exception) {
            fallbackLabel(pkg)
        }
    }

    private fun fallbackLabel(pkg: String): String {
        return pkg.substringAfterLast('.')
            .takeIf { it.isNotBlank() }
            ?.replaceFirstChar { it.uppercase() }
            ?: ""
    }

    private fun resolveDeviceName(): String {
        val mfr = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        return when {
            mfr.equals("Nothing", ignoreCase = true) && model.isNotBlank() -> {
                if (model.contains("Nothing", ignoreCase = true)) model else "Nothing Phone"
            }
            model.startsWith(mfr, ignoreCase = true) && model.isNotBlank() -> model
            mfr.isNotBlank() && model.isNotBlank() -> "${mfr.replaceFirstChar { it.uppercase() }} $model"
            model.isNotBlank() -> model
            else -> "Android Phone"
        }
    }

    fun stop() {
        if (!started) return
        started = false
        clockJob?.cancel()
        notifCollectJob?.cancel()
        mediaTickJob?.cancel()
        mainHandler.post { unregisterMediaSessionListenerOnMain() }
        if (batteryReceiverRegistered) {
            try {
                context.unregisterReceiver(batteryReceiver)
            } catch (_: Exception) {
            }
            batteryReceiverRegistered = false
        }
        if (timeReceiverRegistered) {
            try {
                context.unregisterReceiver(timeReceiver)
            } catch (_: Exception) {
            }
            timeReceiverRegistered = false
        }
        if (networkCallbackRegistered) {
            try {
                connectivityManager?.unregisterNetworkCallback(networkCallback)
            } catch (_: Exception) {
            }
            networkCallbackRegistered = false
        }
    }
}

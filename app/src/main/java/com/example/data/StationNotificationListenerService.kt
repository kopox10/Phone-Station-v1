package com.example.data

import android.app.Notification
import android.content.pm.PackageManager
import android.os.BadParcelableException
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.example.model.PhoneNotificationItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object StationNotificationBridge {
    private const val TAG = "PS_NotifBridge"

    private val _notifications = MutableStateFlow<List<PhoneNotificationItem>>(emptyList())
    val notifications: StateFlow<List<PhoneNotificationItem>> = _notifications.asStateFlow()

    private val _isListenerConnected = MutableStateFlow(false)
    val isListenerConnected: StateFlow<Boolean> = _isListenerConnected.asStateFlow()

    private val _mediaRefreshTick = MutableStateFlow(0L)
    val mediaRefreshTick: StateFlow<Long> = _mediaRefreshTick.asStateFlow()

    fun setListenerConnected(connected: Boolean) {
        try {
            _isListenerConnected.value = connected
            if (!connected) {
                _notifications.value = emptyList()
            }
            _mediaRefreshTick.value = System.currentTimeMillis()
            Log.i(TAG, "Listener connected state changed: $connected")
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to update listener connected state", t)
        }
    }

    fun updateNotifications(items: List<PhoneNotificationItem>) {
        try {
            _notifications.value = items
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to publish notification snapshot", t)
        }
    }

    fun notifyMediaMayHaveChanged() {
        try {
            _mediaRefreshTick.value = System.currentTimeMillis()
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to emit media refresh tick", t)
        }
    }

    fun clear() {
        _notifications.value = emptyList()
    }
}

class StationNotificationListenerService : NotificationListenerService() {

    companion object {
        private const val TAG = "PS_NotifListener"
    }

    @Volatile
    private var isConnected: Boolean = false

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "NotificationListenerService created")
    }

    override fun onDestroy() {
        isConnected = false
        try {
            StationNotificationBridge.setListenerConnected(false)
        } catch (t: Throwable) {
            Log.e(TAG, "Error during onDestroy cleanup", t)
        }
        Log.i(TAG, "NotificationListenerService destroyed")
        super.onDestroy()
    }

    override fun onListenerConnected() {
        try {
            super.onListenerConnected()
            isConnected = true
            Log.i(TAG, "onListenerConnected — notification access granted and bound")
            StationNotificationBridge.setListenerConnected(true)
            refreshActiveNotifications()
        } catch (t: Throwable) {
            Log.e(TAG, "Crash prevented in onListenerConnected", t)
        }
    }

    override fun onListenerDisconnected() {
        try {
            isConnected = false
            Log.i(TAG, "onListenerDisconnected — listener unbound or access revoked")
            StationNotificationBridge.setListenerConnected(false)
            super.onListenerDisconnected()
        } catch (t: Throwable) {
            Log.e(TAG, "Crash prevented in onListenerDisconnected", t)
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        try {
            if (!isConnected) {
                Log.w(TAG, "Ignoring onNotificationPosted while disconnected")
                return
            }
            if (sbn == null) {
                Log.w(TAG, "Received null StatusBarNotification on post")
                return
            }
            refreshActiveNotifications()
            // Only signal media refresh for media/transport notifications to avoid churn
            if (isMediaRelated(sbn)) {
                StationNotificationBridge.notifyMediaMayHaveChanged()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Crash prevented in onNotificationPosted", t)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        try {
            if (!isConnected) {
                return
            }
            refreshActiveNotifications()
            if (sbn != null && isMediaRelated(sbn)) {
                StationNotificationBridge.notifyMediaMayHaveChanged()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Crash prevented in onNotificationRemoved", t)
        }
    }

    private fun isMediaRelated(sbn: StatusBarNotification): Boolean {
        return try {
            val notification = sbn.notification ?: return false
            if (notification.category == Notification.CATEGORY_TRANSPORT) return true
            val extras = safeGetExtras(notification) ?: return false
            extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to inspect media category", t)
            false
        }
    }

    private fun refreshActiveNotifications() {
        if (!isConnected) {
            Log.w(TAG, "Skipping refreshActiveNotifications: listener not connected")
            return
        }

        val active: Array<StatusBarNotification?> = try {
            @Suppress("UNCHECKED_CAST")
            (getActiveNotifications() as Array<StatusBarNotification?>?) ?: emptyArray()
        } catch (se: SecurityException) {
            Log.w(TAG, "SecurityException reading activeNotifications (access revoked?)", se)
            isConnected = false
            StationNotificationBridge.setListenerConnected(false)
            return
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to read activeNotifications", t)
            emptyArray()
        }

        val items = mutableListOf<PhoneNotificationItem>()
        for (sbn in active) {
            if (sbn == null) continue
            try {
                if (!shouldInclude(sbn)) continue
                val mapped = mapNotification(sbn)
                if (mapped != null) {
                    items.add(mapped)
                }
            } catch (t: Throwable) {
                val safePkg = try { sbn.packageName } catch (_: Throwable) { "unknown" }
                Log.w(TAG, "Skipped malformed notification from $safePkg", t)
            }
        }

        items.sortByDescending { it.postTimeMs }
        StationNotificationBridge.updateNotifications(items)
    }

    private fun shouldInclude(sbn: StatusBarNotification): Boolean {
        val pkg = sbn.packageName
        if (pkg.isNullOrBlank()) return false
        if (pkg == packageName) return false

        val notification = sbn.notification ?: return false
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return false

        val category = notification.category
        if (category == Notification.CATEGORY_TRANSPORT) return false
        if (sbn.isOngoing && category != Notification.CATEGORY_MESSAGE) return false

        // Skip media-session notifications (handled by MediaSessionManager)
        val extras = safeGetExtras(notification)
        if (extras != null) {
            try {
                if (extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return false
            } catch (t: Throwable) {
                Log.w(TAG, "Could not inspect EXTRA_MEDIA_SESSION for $pkg", t)
            }
        }
        return true
    }

    private fun mapNotification(sbn: StatusBarNotification): PhoneNotificationItem? {
        val pkg = sbn.packageName?.takeIf { it.isNotBlank() } ?: return null
        val notification = sbn.notification ?: return null
        val extras = safeGetExtras(notification)

        val title = safeGetCharSequence(extras, Notification.EXTRA_TITLE)
        val bigText = safeGetCharSequence(extras, Notification.EXTRA_BIG_TEXT)
        val text = safeGetCharSequence(extras, Notification.EXTRA_TEXT)
        val subText = safeGetCharSequence(extras, Notification.EXTRA_SUB_TEXT)
        val ticker = try {
            notification.tickerText?.toString().orEmpty().trim()
        } catch (_: Throwable) {
            ""
        }
        val textLines = safeGetTextLines(extras)

        val content = when {
            bigText.isNotBlank() -> bigText
            text.isNotBlank() -> text
            textLines.isNotBlank() -> textLines
            subText.isNotBlank() -> subText
            ticker.isNotBlank() -> ticker
            else -> ""
        }

        val postTime = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()
        val key = try {
            sbn.key?.takeIf { it.isNotBlank() } ?: "${pkg}_${sbn.id}_$postTime"
        } catch (_: Throwable) {
            "${pkg}_${sbn.id}_$postTime"
        }

        return PhoneNotificationItem(
            key = key,
            packageName = pkg,
            appName = resolveAppLabel(pkg),
            title = title,
            content = content,
            postTimeMs = postTime,
        )
    }

    private fun safeGetExtras(notification: Notification): Bundle? {
        return try {
            notification.extras
        } catch (e: BadParcelableException) {
            Log.w(TAG, "BadParcelableException accessing notification extras", e)
            null
        } catch (t: Throwable) {
            Log.w(TAG, "Error accessing notification extras", t)
            null
        }
    }

    private fun safeGetCharSequence(extras: Bundle?, key: String): String {
        if (extras == null) return ""
        return try {
            extras.getCharSequence(key)?.toString().orEmpty().trim()
        } catch (e: BadParcelableException) {
            Log.w(TAG, "BadParcelableException reading extra '$key'", e)
            ""
        } catch (e: ClassCastException) {
            Log.w(TAG, "ClassCastException reading extra '$key'", e)
            ""
        } catch (t: Throwable) {
            Log.w(TAG, "Unexpected error reading extra '$key'", t)
            ""
        }
    }

    private fun safeGetTextLines(extras: Bundle?): String {
        if (extras == null) return ""
        return try {
            val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES) ?: return ""
            lines.asSequence()
                .mapNotNull { it?.toString()?.trim() }
                .filter { it.isNotBlank() }
                .joinToString(" • ")
        } catch (t: Throwable) {
            Log.w(TAG, "Could not read EXTRA_TEXT_LINES", t)
            ""
        }
    }

    private fun resolveAppLabel(pkg: String): String {
        if (pkg.isBlank()) return "App"
        return try {
            val pm = packageManager
            val appInfo = pm.getApplicationInfo(pkg, PackageManager.GET_META_DATA)
            pm.getApplicationLabel(appInfo)?.toString()?.takeIf { it.isNotBlank() }
                ?: fallbackAppLabel(pkg)
        } catch (_: PackageManager.NameNotFoundException) {
            fallbackAppLabel(pkg)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to resolve label for $pkg", t)
            fallbackAppLabel(pkg)
        }
    }

    private fun fallbackAppLabel(pkg: String): String {
        return pkg.substringAfterLast('.')
            .takeIf { it.isNotBlank() }
            ?.replaceFirstChar { it.uppercase() }
            ?: "App"
    }
}

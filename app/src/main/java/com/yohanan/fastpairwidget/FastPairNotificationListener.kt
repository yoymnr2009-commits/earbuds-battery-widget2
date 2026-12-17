package com.yohanan.fastpairwidget

import android.app.Notification
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Notification listener is used ONLY to retain Google's device-details action.
 * Battery percentages are authoritative only when received from the Fast Pair
 * BLE battery payload in BluetoothDiagnostics. Notification text/layouts are
 * presentation strings and must never overwrite component battery values.
 */
class FastPairNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        scanActiveNotifications()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn?.packageName == GMS_PACKAGE) rememberDeviceDetailsAction(sbn)
    }

    fun scanActiveNotifications() {
        try {
            activeNotifications?.forEach {
                if (it.packageName == GMS_PACKAGE) rememberDeviceDetailsAction(it)
            }
        } catch (_: Exception) {}
    }

    private fun rememberDeviceDetailsAction(sbn: StatusBarNotification) {
        val notification = sbn.notification ?: return
        val text = collectText(notification).joinToString(" ").lowercase()
        val belongsToP41i = text.contains("soundcore") ||
            text.contains("p41i") ||
            text.contains("a3937")
        if (!belongsToP41i) return

        // Keep Google's original device-details action only.
        // Never parse percentages, labels, charging state, or RemoteViews.
        val detailsAction = notification.contentIntent
            ?: notification.actions?.firstOrNull { it.actionIntent != null }?.actionIntent
        detailsAction?.let { BatteryStore.deviceDetailsIntent = it }
    }

    private fun collectText(notification: Notification): List<String> {
        val result = mutableListOf<String>()
        val extras = notification.extras ?: return result
        try {
            for (key in extras.keySet()) {
                appendText(result, extras.get(key), 0)
            }
            extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { line ->
                if (!line.isNullOrBlank()) result.add(line.toString())
            }
        } catch (_: Exception) {}
        return result.filter { it.isNotBlank() }.distinct()
    }

    private fun appendText(out: MutableList<String>, value: Any?, depth: Int) {
        if (value == null || depth > 3) return
        when (value) {
            is CharSequence -> out.add(value.toString())
            is Bundle -> for (key in value.keySet()) {
                appendText(out, value.get(key), depth + 1)
            }
            is Array<*> -> value.forEach { appendText(out, it, depth + 1) }
            is Iterable<*> -> value.forEach { appendText(out, it, depth + 1) }
        }
    }

    companion object {
        private const val GMS_PACKAGE = "com.google.android.gms"
    }
}

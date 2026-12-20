package com.yohanan.fastpairwidget

import android.app.Notification
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Keeps only a high-confidence Fast Pair notification action.
 * Generic Google Nearby/device notifications must never replace it.
 */
class FastPairNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        activeService = this
        scanActiveNotifications()
    }

    override fun onDestroy() {
        if (activeService === this) activeService = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn?.packageName == GMS_PACKAGE && isSpecificFastPairNotification(sbn)) {
            sbn.notification?.contentIntent?.let { action ->
                BatteryStore.deviceDetailsIntent = action
                // Preserve the Google token in a system-owned wrapper PendingIntent.
                FastPairActionVault.capture(this, action)
                // Replace the widget's click target with the durable wrapper.
                FastPairBatteryWidgetProvider.updateAllWidgets(this)
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        // Intentionally retain the wrapper token. Dismissing the shade entry
        // must not clear the last headset-specific action.
    }

    fun scanActiveNotifications(): Boolean {
        return try {
            val candidate = activeNotifications
                ?.filter {
                    it.packageName == GMS_PACKAGE &&
                        it.notification?.contentIntent != null &&
                        isSpecificFastPairNotification(it)
                }
                ?.maxByOrNull { it.postTime }
            val action = candidate?.notification?.contentIntent
            if (action != null) {
                BatteryStore.deviceDetailsIntent = action
                FastPairActionVault.capture(this, action)
                true
            } else {
                // The system-held wrapper can outlive this app process and
                // remains retrievable even when the original notification is gone.
                FastPairActionVault.existing(this) != null ||
                    BatteryStore.deviceDetailsIntent != null
            }
        } catch (_: Exception) {
            FastPairActionVault.existing(this) != null ||
                BatteryStore.deviceDetailsIntent != null
        }
    }

    private fun isSpecificFastPairNotification(sbn: StatusBarNotification): Boolean {
        val text = collectText(sbn.notification).joinToString(" ").lowercase()
        return listOf("soundcore", "p41i", "a3937", "fast pair", "fastpair")
            .any { text.contains(it) }
    }

    private fun collectText(notification: Notification): List<String> {
        val result = mutableListOf<String>()
        val extras = notification.extras ?: return result
        try {
            for (key in extras.keySet()) appendText(result, extras.get(key), 0)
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
            is Bundle -> for (key in value.keySet()) appendText(out, value.get(key), depth + 1)
            is Array<*> -> value.forEach { appendText(out, it, depth + 1) }
            is Iterable<*> -> value.forEach { appendText(out, it, depth + 1) }
        }
    }

    companion object {
        private const val GMS_PACKAGE = "com.google.android.gms"

        @Volatile
        private var activeService: FastPairNotificationListener? = null

        fun refreshFromActiveNotifications(): Boolean {
            return try {
                activeService?.scanActiveNotifications()
                    ?: (false)
            } catch (_: Exception) {
                false
            }
        }
    }
}

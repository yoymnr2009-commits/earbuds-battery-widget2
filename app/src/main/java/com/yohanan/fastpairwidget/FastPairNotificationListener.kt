package com.yohanan.fastpairwidget

import android.app.Notification
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Retains the original Google Play Services notification tap action.
 * This action is the bridge to Google's own Fast Pair device-details page.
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
        if (sbn?.packageName == GMS_PACKAGE) rememberDeviceDetailsAction(sbn)
    }

    fun scanActiveNotifications(): Boolean {
        return try {
            val candidate = activeNotifications
                ?.filter { it.packageName == GMS_PACKAGE && it.notification?.contentIntent != null }
                ?.maxWithOrNull(
                    compareBy<StatusBarNotification> { relevanceScore(it) }
                        .thenBy { it.postTime }
                )
            candidate?.let { rememberDeviceDetailsAction(it) } ?: false
        } catch (_: Exception) {
            false
        }
    }

    private fun rememberDeviceDetailsAction(sbn: StatusBarNotification): Boolean {
        val action = sbn.notification?.contentIntent ?: return false
        // Do not require the model name to appear in Google's notification text.
        // Google can omit the model name or keep it in private notification data.
        BatteryStore.deviceDetailsIntent = action
        return true
    }

    private fun relevanceScore(sbn: StatusBarNotification): Int {
        val text = collectText(sbn.notification).joinToString(" ").lowercase()
        val terms = listOf(
            "soundcore", "p41i", "a3937", "fast pair", "fastpair",
            "nearby", "connected", "device", "מכשיר", "חובר", "מחובר"
        )
        return terms.count { text.contains(it) }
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
                activeService?.scanActiveNotifications() ?: false
            } catch (_: Exception) {
                false
            }
        }
    }
}

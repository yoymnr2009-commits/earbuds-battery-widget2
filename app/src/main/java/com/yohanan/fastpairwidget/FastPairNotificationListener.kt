package com.yohanan.fastpairwidget

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Google notification listener is used only to preserve the device-details action.
 * Battery percentages must come exclusively from decoded Fast Pair BLE data.
 * Parsing translated notification text is deliberately disabled because Android/Google
 * can reorder or omit labels and can leave stale values from a previous connection.
 */
class FastPairNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        scanActiveNotifications()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn?.packageName == GMS_PACKAGE) processNotification(sbn)
    }

    private fun scanActiveNotifications() {
        try {
            activeNotifications?.forEach {
                if (it.packageName == GMS_PACKAGE) processNotification(it)
            }
        } catch (_: Exception) {
            // Notification access may be revoked while the service is connecting.
        }
    }

    private fun processNotification(sbn: StatusBarNotification) {
        val notification: Notification = sbn.notification ?: return
        val extras = notification.extras ?: return
        val identifyingText = buildString {
            append(extras.getCharSequence(Notification.EXTRA_TITLE) ?: "")
            append(' ')
            append(extras.getCharSequence(Notification.EXTRA_TEXT) ?: "")
            extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach {
                append(' ')
                append(it ?: "")
            }
        }
        if (!identifyingText.contains("soundcore", ignoreCase = true) &&
            !identifyingText.contains("P41i", ignoreCase = true)
        ) return

        // Keep Google's original device-specific action for opening its details page.
        val detailsAction = notification.contentIntent
            ?: notification.actions?.firstOrNull { it.actionIntent != null }?.actionIntent
        if (detailsAction != null) BatteryStore.deviceDetailsIntent = detailsAction
    }

    companion object {
        private const val GMS_PACKAGE = "com.google.android.gms"
    }
}

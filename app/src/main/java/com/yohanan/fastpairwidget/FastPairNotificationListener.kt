package com.yohanan.fastpairwidget

import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.widget.RemoteViews
import android.widget.Toast
import java.util.Locale

class FastPairNotificationListener : NotificationListenerService() {

    companion object {
        private const val GMS_PACKAGE = "com.google.android.gms"

        @Volatile
        private var activeService: FastPairNotificationListener? = null

        fun refreshFromActiveNotifications(): Boolean {
            return try {
                val service = activeService
                if (service != null) {
                    service.scanActiveNotifications()
                } else {
                    BatteryStore.deviceDetailsIntent != null
                }
            } catch (_: Exception) {
                BatteryStore.deviceDetailsIntent != null
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        activeService = this
        scanActiveNotifications()
    }

    override fun onDestroy() {
        if (activeService === this) {
            activeService = null
        }
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn?.packageName == GMS_PACKAGE && isSpecificFastPairNotification(sbn)) {
            val contentIntent = sbn.notification?.contentIntent
            if (contentIntent != null) {
                BatteryStore.deviceDetailsIntent = contentIntent
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
    }

    fun scanActiveNotifications(): Boolean {
        return try {
            val latest = getActiveNotifications()
                ?.filter { sbn ->
                    sbn.packageName == GMS_PACKAGE &&
                        sbn.notification?.contentIntent != null &&
                        isSpecificFastPairNotification(sbn)
                }
                ?.maxByOrNull { it.postTime }

            val contentIntent = latest?.notification?.contentIntent
            if (contentIntent != null) {
                BatteryStore.deviceDetailsIntent = contentIntent
                true
            } else {
                BatteryStore.deviceDetailsIntent != null
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun isSpecificFastPairNotification(sbn: StatusBarNotification): Boolean {
        val text = collectText(sbn.notification)
            .joinToString(" ")
            .lowercase(Locale.ROOT)
        val keywords = listOf("soundcore", "p41i", "a3937", "fast pair", "fastpair")
        return keywords.any { text.contains(it) }
    }

    private fun collectText(notification: Notification): List<String> {
        val result = ArrayList<String>()
        val extras = notification.extras ?: return result
        try {
            for (key in extras.keySet()) {
                @Suppress("DEPRECATION")
                appendText(result, extras.get(key), 0)
            }
            val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            if (lines != null) {
                for (line in lines) {
                    if (!line.isNullOrBlank()) {
                        result.add(line.toString())
                    }
                }
            }
        } catch (_: Exception) {
        }
        return result.filter { it.isNotBlank() }.distinct()
    }

    private fun appendText(out: MutableList<String>, value: Any?, depth: Int) {
        if (value == null || depth > 3) return
        when (value) {
            is CharSequence -> out.add(value.toString())
            is Bundle -> {
                for (key in value.keySet()) {
                    @Suppress("DEPRECATION")
                    appendText(out, value.get(key), depth + 1)
                }
            }
            is Array<*> -> {
                for (item in value) {
                    appendText(out, item, depth + 1)
                }
            }
            is Iterable<*> -> {
                for (item in value) {
                    appendText(out, item, depth + 1)
                }
            }
        }
    }
}

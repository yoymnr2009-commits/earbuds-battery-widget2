package com.yohanan.fastpairwidget

import android.app.Activity
import android.os.Bundle
import android.widget.Toast

/**
 * A tiny visible Activity used as the user-initiated bridge from the widget.
 * Sending Google's notification PendingIntent from a BroadcastReceiver can be
 * blocked by Android's notification-trampoline restrictions.
 */
class DeviceDetailsRouterActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        FastPairNotificationListener.refreshFromActiveNotifications()
        val detailsAction = BatteryStore.deviceDetailsIntent

        if (detailsAction == null) {
            Toast.makeText(
                this,
                "לא נמצאה פעולת פרטי מכשיר של Google. פתח פעם אחת את התראת Soundcore/Fast Pair ואז נסה שוב.",
                Toast.LENGTH_LONG
            ).show()
            finish()
            return
        }

        try {
            // Reuse the exact PendingIntent supplied by Google's headset-specific notification.
            detailsAction.send()
        } catch (_: Exception) {
            // Do not fall back to the general Nearby devices list: that is not the target page.
            BatteryStore.deviceDetailsIntent = null
            Toast.makeText(
                this,
                "פעולת פרטי המכשיר של Google כבר אינה זמינה. יש לפתוח מחדש את התראת האוזניות.",
                Toast.LENGTH_LONG
            ).show()
        }
        finish()
    }
}

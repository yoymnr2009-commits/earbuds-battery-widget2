package com.yohanan.fastpairwidget

import android.app.Activity
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/**
 * Replays Google's original headset-specific Fast Pair notification action.
 * The NotificationListener caches this PendingIntent before the notification
 * is dismissed. Only if no cached action is available do we try the exact
 * Fast Pair activity directly; never open the generic Nearby device list.
 */
class DeviceDetailsRouterActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Refresh from currently active notifications without clearing the
        // last headset-specific PendingIntent when its notification is gone.
        FastPairNotificationListener.refreshFromActiveNotifications()

        val savedAction = BatteryStore.deviceDetailsIntent
        if (savedAction != null && sendSavedGoogleAction(savedAction)) {
            finish()
            return
        }

        // Fallback only when the original notification action is unavailable.
        val target = ComponentName(
            "com.google.android.gms",
            "com.google.android.gms.fastpair.devices.DevicesListSilkActivity"
        )
        val directIntent = Intent().setComponent(target).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        )

        try {
            startActivity(directIntent)
            finish()
        } catch (_: ActivityNotFoundException) {
            showUnavailable()
        } catch (_: SecurityException) {
            showUnavailable()
        } catch (_: Exception) {
            showUnavailable()
        }
    }

    private fun sendSavedGoogleAction(action: PendingIntent): Boolean {
        return try {
            action.send()
            true
        } catch (_: PendingIntent.CanceledException) {
            if (BatteryStore.deviceDetailsIntent === action) {
                BatteryStore.deviceDetailsIntent = null
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun showUnavailable() {
        Toast.makeText(
            this,
            "לא נמצאה פעולת Fast Pair שמורה, ו-Google לא מאפשרת לפתוח ישירות את עמוד פרטי המכשיר.",
            Toast.LENGTH_LONG
        ).show()
        finish()
    }
}

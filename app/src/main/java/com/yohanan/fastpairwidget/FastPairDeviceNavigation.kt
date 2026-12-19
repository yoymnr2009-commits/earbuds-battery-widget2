package com.yohanan.fastpairwidget

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.Toast

/**
 * Navigation flow reproduced from the preview-2.0 APK:
 * 1. Refresh Google's active Fast Pair notification.
 * 2. Send its exact device-details PendingIntent when available.
 * 3. Fall back to Google's dedicated Fast Pair devices screen.
 * 4. Fall back to Google's generic nearby devices screen.
 */
object FastPairDeviceNavigation {
    fun open(
        context: Context,
        deviceDetailsAction: PendingIntent?,
        refreshActiveFastPairNotification: () -> Unit
    ) {
        refreshActiveFastPairNotification()

        // Stage 1: exact device-details action supplied by Google.
        if (deviceDetailsAction != null) {
            try {
                deviceDetailsAction.send()
                return
            } catch (_: Exception) {
                // Continue to the next fallback only if sending failed.
            }
        }

        // Stage 2: Google's dedicated Fast Pair devices screen.
        if (tryLaunchGoogleActivity(
                context,
                "com.google.android.gms.fastpair.devices.DevicesListSilkActivity"
            )
        ) return

        // Stage 3: Google's generic devices list, as the final fallback.
        if (tryLaunchGoogleActivity(
                context,
                "com.google.android.gms.nearby.discovery.devices.DevicesListActivity"
            )
        ) return

        Toast.makeText(
            context,
            "Google לא אפשרה לפתוח את מסכי המכשירים ישירות.",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun tryLaunchGoogleActivity(context: Context, activityClass: String): Boolean {
        return try {
            val intent = Intent().apply {
                component = ComponentName("com.google.android.gms", activityClass)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
package com.yohanan.fastpairwidget

import android.app.ActivityOptions
import android.app.PendingIntent
import android.os.Build
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.Toast

/**
 * Replays Google's original notification PendingIntent directly, preserving
 * the exact navigation path that worked in Preview 2.0.
 */
object FastPairDeviceNavigation {
    fun open(context: Context, deviceDetailsAction: PendingIntent?) {
        val action = deviceDetailsAction ?: BatteryStore.deviceDetailsIntent
        val opened = sendGoogleAction(action) || launchFastPair(context)
        if (!opened) {
            Toast.makeText(
                context,
                "לא נמצאה פעולת Google תקפה לפתיחת פרטי Soundcore P41i.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun sendGoogleAction(action: PendingIntent?): Boolean {
        if (action == null || action.creatorPackage != "com.google.android.gms") return false
        return try {
            if (Build.VERSION.SDK_INT >= 34) {
                // The widget tap is the user action; explicitly contribute BAL
                // privileges because the original Google PI is sent by a receiver.
                val options = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    )
                    .toBundle()
                action.send(options)
            } else {
                action.send()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun launchFastPair(context: Context): Boolean = try {
        val intent = Intent().apply {
            component = ComponentName(
                "com.google.android.gms",
                "com.google.android.gms.fastpair.devices.DevicesListSilkActivity"
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        context.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }
}

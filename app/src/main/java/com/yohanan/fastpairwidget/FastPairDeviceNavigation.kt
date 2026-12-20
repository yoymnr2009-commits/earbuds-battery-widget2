package com.yohanan.fastpairwidget

import android.app.ActivityOptions
import android.app.PendingIntent
import android.os.Build
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.Toast

/** Opens the system-held Google action first, then uses the legacy fallbacks. */
object FastPairDeviceNavigation {
    fun open(context: Context, deviceDetailsAction: PendingIntent?) {
        // Do not replay any learned UI route on the normal widget tap.
        // The stored Google action itself is the exact device-details destination.
        val durableAction = FastPairActionVault.existing(context)
            ?: deviceDetailsAction?.let { FastPairActionVault.capture(context, it) }
        val opened = send(durableAction) ||
            send(deviceDetailsAction) ||
            launchFastPair(context)

        if (!opened) {
            Toast.makeText(context, "לא ניתן לפתוח את Fast Pair כרגע.", Toast.LENGTH_LONG).show()
        }
    }

    fun openForLearning(context: Context, action: PendingIntent?) {
        val durableAction = FastPairActionVault.existing(context)
            ?: action?.let { FastPairActionVault.capture(context, it) }
        val opened = send(durableAction) || send(action) || launchFastPair(context)
        if (!opened) {
            context.getSharedPreferences(FastPairLearningService.PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(FastPairLearningService.KEY_LEARNING, false).apply()
            Toast.makeText(context, "לא ניתן לפתוח את Fast Pair. פתח את האוזניות ונסה שוב.", Toast.LENGTH_LONG).show()
        }
    }

    private fun send(action: PendingIntent?): Boolean = try {
        if (action == null) return false
        if (Build.VERSION.SDK_INT >= 34) {
            // This call occurs directly after a user taps the home-screen widget.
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

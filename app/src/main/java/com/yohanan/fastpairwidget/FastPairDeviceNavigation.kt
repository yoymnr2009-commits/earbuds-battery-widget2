package com.yohanan.fastpairwidget

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.Toast

/** Opens the original Fast Pair notification action, then replays the learned route. */
object FastPairDeviceNavigation {
    fun open(context: Context, deviceDetailsAction: PendingIntent?) {
        val replaying = FastPairLearningService.beginReplay(context)
        val opened = sendDeviceDetails(deviceDetailsAction) || launchFastPair(context)
        if (!opened) {
            context.getSharedPreferences(FastPairLearningService.PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(FastPairLearningService.KEY_REPLAY, false).apply()
            Toast.makeText(context, "לא ניתן לפתוח את Fast Pair כרגע.", Toast.LENGTH_LONG).show()
        } else if (replaying) {
            Toast.makeText(context, "פותחת את Fast Pair ומשחזרת את המסלול ששמרת…", Toast.LENGTH_SHORT).show()
        }
    }

    fun openForLearning(context: Context, action: PendingIntent?) {
        val opened = sendDeviceDetails(action) || launchFastPair(context)
        if (!opened) {
            context.getSharedPreferences(FastPairLearningService.PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(FastPairLearningService.KEY_LEARNING, false).apply()
            Toast.makeText(context, "לא ניתן לפתוח את Fast Pair. פתח את האוזניות ונסה שוב.", Toast.LENGTH_LONG).show()
        }
    }

    private fun sendDeviceDetails(action: PendingIntent?): Boolean = try {
        action?.send()
        action != null
    } catch (_: Exception) { false }

    private fun launchFastPair(context: Context): Boolean = try {
        val intent = Intent().apply {
            component = ComponentName("com.google.android.gms", "com.google.android.gms.fastpair.devices.DevicesListSilkActivity")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        context.startActivity(intent)
        true
    } catch (_: Exception) { false }
}

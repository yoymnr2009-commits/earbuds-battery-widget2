package com.yohanan.fastpairwidget

import android.app.Activity
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.Build
import android.widget.Toast

/**
 * A visible, app-owned bridge that replays the exact Google action embedded
 * in the system-held wrapper PendingIntent. This also works after our process
 * has been recreated because the nested Google token arrives in this Intent.
 */
class DeviceDetailsRouterActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // The wrapper carries Google's original token as an extra. Use it first:
        // this path does not depend on BatteryStore's process-local memory.
        val embeddedAction = FastPairActionVault.googleActionFrom(intent)
        if (embeddedAction != null && sendGoogleAction(embeddedAction)) {
            finish()
            return
        }

        // If the embedded action was canceled, refresh and try a newer live action.
        FastPairNotificationListener.refreshFromActiveNotifications(this)
        val currentAction = BatteryStore.deviceDetailsIntent
        if (currentAction != null &&
            currentAction !== embeddedAction &&
            sendGoogleAction(currentAction)
        ) {
            finish()
            return
        }

        // Last fallback only. A direct launch may be blocked if Google keeps
        // this internal activity non-exported; we never pretend this is equivalent.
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

    private fun sendGoogleAction(action: PendingIntent): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= 34) {
                // The router is visible because it was opened by the widget tap.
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
            "פעולת Google השמורה כבר אינה זמינה, ו-Google לא מאפשרת לפתוח ישירות את עמוד פרטי המכשיר.",
            Toast.LENGTH_LONG
        ).show()
        finish()
    }
}

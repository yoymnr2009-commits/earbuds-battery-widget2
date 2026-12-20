package com.yohanan.fastpairwidget

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/**
 * Opens the exact Google Fast Pair device-details activity.
 * Deliberately does not fall back to Google's generic Nearby devices list.
 */
class DeviceDetailsRouterActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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

    private fun showUnavailable() {
        Toast.makeText(
            this,
            "Google Fast Pair לא מאפשר לפתוח ישירות את עמוד פרטי המכשיר במכשיר הזה.",
            Toast.LENGTH_LONG
        ).show()
        finish()
    }
}

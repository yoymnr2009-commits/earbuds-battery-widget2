package com.yohanan.fastpairwidget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Keeps Google's original Fast Pair action inside a system-owned broadcast
 * PendingIntent. Android retains the wrapper's Intent and nested Google token
 * even if this app's process is killed.
 */
object FastPairActionVault {
    const val EXTRA_GOOGLE_ACTION = "com.yohanan.fastpairwidget.EXTRA_GOOGLE_FAST_PAIR_ACTION"
    private const val REQUEST_CODE = 41720
    private const val GOOGLE_PACKAGE = "com.google.android.gms"

    private fun wrapperIntent(context: Context): Intent =
        Intent(context, FastPairBatteryWidgetProvider::class.java).apply {
            action = FastPairBatteryWidgetProvider.ACTION_OPEN_SAVED_DETAILS
            data = Uri.parse("p41i-fastpair://saved-google-action/v1")
        }

    /** Creates or refreshes the system-held wrapper with the latest Google action. */
    fun capture(context: Context, googleAction: PendingIntent): PendingIntent {
        require(googleAction.creatorPackage == GOOGLE_PACKAGE) {
            "Only a Google Play services Fast Pair action can be saved"
        }
        val intent = wrapperIntent(context).putExtra(EXTRA_GOOGLE_ACTION, googleAction)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * Retrieves the existing wrapper without creating or overwriting it.
     * Extras are excluded from PendingIntent identity; FLAG_NO_CREATE obtains
     * the system's existing token and preserves its original nested Google action.
     */
    fun existing(context: Context): PendingIntent? =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            wrapperIntent(context),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )

    @Suppress("DEPRECATION")
    fun googleActionFrom(intent: Intent): PendingIntent? {
        val action = if (android.os.Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_GOOGLE_ACTION, PendingIntent::class.java)
        } else {
            intent.getParcelableExtra(EXTRA_GOOGLE_ACTION)
        }
        return action?.takeIf { it.creatorPackage == GOOGLE_PACKAGE }
    }
}

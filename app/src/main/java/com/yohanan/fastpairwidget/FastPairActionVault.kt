package com.yohanan.fastpairwidget

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build

/**
 * Keeps Google's original Fast Pair action inside a system-owned PendingIntent.
 *
 * The wrapper's Intent (including the nested Google PendingIntent token) is
 * retained by Android's PendingIntent manager, not only in this app process.
 * The widget can therefore reopen the wrapper after our process is recreated.
 */
object FastPairActionVault {
    const val EXTRA_GOOGLE_ACTION = "com.yohanan.fastpairwidget.EXTRA_GOOGLE_FAST_PAIR_ACTION"
    private const val ACTION_REPLAY_GOOGLE_ACTION =
        "com.yohanan.fastpairwidget.action.REPLAY_GOOGLE_FAST_PAIR_ACTION"
    private const val REQUEST_CODE = 41720

    private fun wrapperIntent(context: Context): Intent =
        Intent(context, DeviceDetailsRouterActivity::class.java).apply {
            action = ACTION_REPLAY_GOOGLE_ACTION
            data = Uri.parse("p41i-fastpair://saved-google-action/v1")
            // A fresh standard Activity instance must process each saved action.
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    /**
     * Android 15+ requires an explicit creator opt-in for a PendingIntent that
     * may launch an Activity. This token is only installed on the user's widget.
     */
    private fun creatorOptions(): android.os.Bundle? =
        if (Build.VERSION.SDK_INT >= 34) {
            ActivityOptions.makeBasic()
                .setPendingIntentCreatorBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                )
                .toBundle()
        } else null

    /** Creates or refreshes the system-held wrapper with the latest Google action. */
    fun capture(context: Context, googleAction: PendingIntent): PendingIntent {
        val intent = wrapperIntent(context).putExtra(EXTRA_GOOGLE_ACTION, googleAction)
        return PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            creatorOptions()
        )
    }

    /**
     * Retrieves the existing wrapper without creating or overwriting it.
     * Intent extras are intentionally omitted: PendingIntent identity uses
     * filterEquals fields, while FLAG_NO_CREATE returns the existing token.
     */
    fun existing(context: Context): PendingIntent? =
        PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            wrapperIntent(context),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            creatorOptions()
        )

    @Suppress("DEPRECATION")
    fun googleActionFrom(intent: Intent): PendingIntent? =
        if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_GOOGLE_ACTION, PendingIntent::class.java)
        } else {
            intent.getParcelableExtra(EXTRA_GOOGLE_ACTION)
        }
}

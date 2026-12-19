package com.yohanan.fastpairwidget

import android.app.PendingIntent
import android.content.Context

data class BatteryState(
    val deviceName: String = "soundcore P41i",
    val rightPct: Int = -1,
    val casePct: Int = -1,
    val leftPct: Int = -1,
    val rightCharging: Boolean = false,
    val caseCharging: Boolean = false,
    val leftCharging: Boolean = false
)

object BatteryStore {
    private const val PREFS = "fastpair_battery_prefs"
    private const val NAV_PREFS = "fastpair_navigation_memory"

    // PendingIntent tokens are process-local capabilities. Keep the latest usable
    // token in memory and persist only non-sensitive recovery metadata.
    @Volatile
    var deviceDetailsIntent: PendingIntent? = null
        private set

    @Volatile
    var lastKnownDeviceDetailsIntent: PendingIntent? = null
        private set

    fun rememberDeviceDetailsIntent(context: Context, action: PendingIntent) {
        val previous = deviceDetailsIntent
        if (previous != null && previous != action) {
            lastKnownDeviceDetailsIntent = previous
        }
        deviceDetailsIntent = action
        context.getSharedPreferences(NAV_PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("has_seen_fast_pair_action", true)
            .putLong("last_action_seen_at", System.currentTimeMillis())
            .apply()
    }

    fun clearCurrentDeviceDetailsIntent() {
        deviceDetailsIntent = null
    }

    fun save(context: Context, state: BatteryState) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("deviceName", state.deviceName)
            .putInt("rightPct", state.rightPct)
            .putInt("casePct", state.casePct)
            .putInt("leftPct", state.leftPct)
            .putBoolean("rightCharging", state.rightCharging)
            .putBoolean("caseCharging", state.caseCharging)
            .putBoolean("leftCharging", state.leftCharging)
            .apply()
    }

    fun load(context: Context): BatteryState {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return BatteryState(
            deviceName = prefs.getString("deviceName", "soundcore P41i") ?: "soundcore P41i",
            rightPct = prefs.getInt("rightPct", -1),
            casePct = prefs.getInt("casePct", -1),
            leftPct = prefs.getInt("leftPct", -1),
            rightCharging = prefs.getBoolean("rightCharging", false),
            caseCharging = prefs.getBoolean("caseCharging", false),
            leftCharging = prefs.getBoolean("leftCharging", false)
        )
    }
}

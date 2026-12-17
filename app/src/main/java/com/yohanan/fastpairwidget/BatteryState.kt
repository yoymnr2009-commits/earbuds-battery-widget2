package com.yohanan.fastpairwidget

import android.app.PendingIntent
import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BatteryState(
    val deviceName: String = "soundcore P41i",
    val rightPct: Int = -1,
    val casePct: Int = -1,
    val leftPct: Int = -1,
    val rightCharging: Boolean = false,
    val caseCharging: Boolean = false,
    val leftCharging: Boolean = false,
    val updatedAt: String = "--:--"
)

object BatteryStore {
    private const val PREFS = "fastpair_battery_prefs"

    // שומרים את ה-PendingIntent המקורי של התראת Google כדי שלחיצה תפתח בול את "פרטי המכשיר"
    @Volatile
    var deviceDetailsIntent: PendingIntent? = null

    fun save(context: Context, state: BatteryState) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit()
            .putString("deviceName", state.deviceName)
            .putInt("rightPct", state.rightPct)
            .putInt("casePct", state.casePct)
            .putInt("leftPct", state.leftPct)
            .putBoolean("rightCharging", state.rightCharging)
            .putBoolean("caseCharging", state.caseCharging)
            .putBoolean("leftCharging", state.leftCharging)
            .putString("updatedAt", state.updatedAt)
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
            leftCharging = prefs.getBoolean("leftCharging", false),
            updatedAt = prefs.getString("updatedAt", "--:--") ?: "--:--"
        )
    }

    fun nowTime(): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
}

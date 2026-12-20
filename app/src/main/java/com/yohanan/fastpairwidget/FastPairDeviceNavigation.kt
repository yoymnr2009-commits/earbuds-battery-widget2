package com.yohanan.fastpairwidget

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast

/**
 * Persistent, user-selectable widget destination. The selected mode is stored
 * in SharedPreferences and does not depend on the app process staying alive.
 */
object FastPairDeviceNavigation {
    const val PREFS_NAME = "navigation_settings"
    const val KEY_TARGET = "widget_open_target"

    const val TARGET_AUTO = 0
    const val TARGET_DEVICE_DETAILS = 1
    const val TARGET_FAST_PAIR = 2
    const val TARGET_NEARBY = 3
    const val TARGET_BLUETOOTH_SETTINGS = 4

    val targetLabels = arrayOf(
        "אוטומטי — פרטי P41i אם Google מספקת פעולה",
        "פרטי P41i דרך Google (דורש פעולת Fast Pair תקפה)",
        "מסך מכשירי Fast Pair",
        "מכשירים קרובים של Google",
        "הגדרות Bluetooth של Android"
    )

    fun selectedTarget(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_TARGET, TARGET_AUTO)
            .coerceIn(TARGET_AUTO, TARGET_BLUETOOTH_SETTINGS)

    fun saveTarget(context: Context, target: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putInt(KEY_TARGET, target.coerceIn(TARGET_AUTO, TARGET_BLUETOOTH_SETTINGS)).apply()
    }

    fun open(context: Context, deviceDetailsAction: PendingIntent?) {
        val target = selectedTarget(context)
        val opened = when (target) {
            TARGET_DEVICE_DETAILS -> sendDeviceDetails(deviceDetailsAction)
                || launchFastPair(context)
                || launchBluetoothSettings(context)
            TARGET_FAST_PAIR -> launchFastPair(context)
                || launchNearby(context)
                || launchBluetoothSettings(context)
            TARGET_NEARBY -> launchNearby(context)
                || launchFastPair(context)
                || launchBluetoothSettings(context)
            TARGET_BLUETOOTH_SETTINGS -> launchBluetoothSettings(context)
                || launchNearby(context)
            else -> sendDeviceDetails(deviceDetailsAction)
                || launchFastPair(context)
                || launchNearby(context)
                || launchBluetoothSettings(context)
        }

        if (!opened) {
            Toast.makeText(context, "Android או Google חסמו את כל מסכי הפתיחה הזמינים.", Toast.LENGTH_LONG).show()
        } else if (target == TARGET_DEVICE_DETAILS && deviceDetailsAction == null) {
            Toast.makeText(context, "לא נשמר קישור ישיר לפרטי P41i; נפתח מסך הגיבוי של Fast Pair.", Toast.LENGTH_LONG).show()
        }
    }

    private fun sendDeviceDetails(action: PendingIntent?): Boolean {
        if (action == null) return false
        return try {
            action.send()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun launchFastPair(context: Context): Boolean =
        launchGoogleActivity(context, "com.google.android.gms.fastpair.devices.DevicesListSilkActivity")

    private fun launchNearby(context: Context): Boolean =
        launchGoogleActivity(context, "com.google.android.gms.nearby.discovery.devices.DevicesListActivity")

    private fun launchGoogleActivity(context: Context, className: String): Boolean {
        return try {
            val intent = Intent().apply {
                component = ComponentName("com.google.android.gms", className)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun launchBluetoothSettings(context: Context): Boolean {
        return try {
            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Exception) {
            false
        }
    }
}

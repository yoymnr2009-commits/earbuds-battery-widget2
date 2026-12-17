package com.yohanan.fastpairwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.bluetooth.BluetoothAdapter
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.RemoteViews

class FastPairBatteryWidgetProvider : AppWidgetProvider() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        startLiveService(context)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { updateWidget(context, manager, it) }
        startLiveService(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        try {
            context.startService(Intent(context, FastPairTrackingService::class.java).setAction(FastPairTrackingService.ACTION_STOP))
        } catch (_: Exception) {}
    }

    private fun startLiveService(context: Context) {
        try {
            val intent = Intent(context, FastPairTrackingService::class.java).setAction(FastPairTrackingService.ACTION_START)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
        } catch (_: Exception) {
            // Explicit start in the app remains available if Android blocks this background start.
        }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) {
        super.onAppWidgetOptionsChanged(context, manager, id, newOptions)
        updateWidget(context, manager, id)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_OPEN_DETAILS) {
            openDeviceDetails(context)
        }
    }

    private fun openDeviceDetails(context: Context) {
        val state = BatteryStore.load(context)
        val address = try {
            BluetoothAdapter.getDefaultAdapter()?.bondedDevices
                ?.firstOrNull { device ->
                    val name = device.name ?: return@firstOrNull false
                    name.equals(state.deviceName, ignoreCase = true) ||
                        name.contains("P41i", ignoreCase = true) ||
                        state.deviceName.contains(name, ignoreCase = true)
                }?.address
        } catch (_: SecurityException) {
            null
        }

        // Prefer Google's original Fast Pair notification action: it opens the exact
        // device page and carries the system-owned device identity. Samsung builds do
        // not consistently support the hidden AOSP Settings action below.
        val cached = BatteryStore.deviceDetailsIntent
        if (cached != null) {
            try {
                cached.send()
                return
            } catch (_: PendingIntent.CanceledException) {
                BatteryStore.deviceDetailsIntent = null
            } catch (_: Exception) {
                BatteryStore.deviceDetailsIntent = null
            }
        }

        // Fallback only: try the device-specific Bluetooth Settings screen.
        if (!address.isNullOrBlank()) {
            val details = Intent(ACTION_BLUETOOTH_DEVICE_DETAILS).apply {
                putExtra(
                    EXTRA_SHOW_FRAGMENT_ARGUMENTS,
                    Bundle().apply { putString("device_address", address) }
                )
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            try {
                context.startActivity(details)
                return
            } catch (_: Exception) {
                // Fall through to the generic Bluetooth page.
            }
        }

        context.startActivity(
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    companion object {
        const val ACTION_OPEN_DETAILS = "com.yohanan.fastpairwidget.ACTION_OPEN_DETAILS"
        private const val ACTION_BLUETOOTH_DEVICE_DETAILS =
            "com.android.settings.BLUETOOTH_DEVICE_DETAIL_SETTINGS"
        private const val EXTRA_SHOW_FRAGMENT_ARGUMENTS = ":settings:show_fragment_args"

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, FastPairBatteryWidgetProvider::class.java))
            ids.forEach { updateWidget(context, manager, it) }
        }

        private fun updateWidget(context: Context, manager: AppWidgetManager, id: Int) {
            val state = BatteryStore.load(context)
            val prefs = context.getSharedPreferences("widget_appearance", Context.MODE_PRIVATE)
            val opacity = prefs.getInt("transparency", 85).coerceIn(20, 100) / 100f
            val thicknessLevel = prefs.getInt("ring_thickness", 1).coerceIn(0, 2)
            val options = manager.getAppWidgetOptions(id)
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
            val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 135)

            val layout = if (width < 220 || height < 120) {
                R.layout.widget_fastpair_compact
            } else {
                R.layout.widget_fastpair_battery
            }
            val views = RemoteViews(context.packageName, layout)
            views.setTextViewText(R.id.tv_device_name, state.deviceName)
            views.setFloat(R.id.widget_root, "setAlpha", opacity)

            val parts = listOf(
                Triple(R.id.img_ring_right, state.rightPct, RingRenderer.Kind.RIGHT_BUD),
                Triple(R.id.img_ring_case, state.casePct, RingRenderer.Kind.CASE),
                Triple(R.id.img_ring_left, state.leftPct, RingRenderer.Kind.LEFT_BUD)
            )
            parts.forEach { (viewId, pct, kind) ->
                val charging = when (kind) {
                    RingRenderer.Kind.RIGHT_BUD -> state.rightCharging
                    RingRenderer.Kind.CASE -> state.caseCharging
                    RingRenderer.Kind.LEFT_BUD -> state.leftCharging
                }
                views.setImageViewBitmap(
                    viewId,
                    RingRenderer.drawRing(pct, charging, kind, thicknessLevel = thicknessLevel)
                )
            }
            views.setTextViewText(R.id.tv_right_pct, "ימין: ${formatPct(state.rightPct)}")
            views.setTextViewText(R.id.tv_case_pct, "נרתיק: ${formatPct(state.casePct)}")
            views.setTextViewText(R.id.tv_left_pct, "שמאל: ${formatPct(state.leftPct)}")

            val click = Intent(context, FastPairBatteryWidgetProvider::class.java).apply { action = ACTION_OPEN_DETAILS }
            val pending = PendingIntent.getBroadcast(
                context, 0, click, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            manager.updateAppWidget(id, views)
        }

        private fun formatPct(pct: Int) = if (pct in 0..100) "$pct%" else "--%"
    }
}

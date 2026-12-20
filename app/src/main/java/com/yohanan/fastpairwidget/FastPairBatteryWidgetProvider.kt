package com.yohanan.fastpairwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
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
        } catch (_: Exception) {}
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) {
        super.onAppWidgetOptionsChanged(context, manager, id, newOptions)
        updateWidget(context, manager, id)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_OPEN_DETAILS) openDeviceDetails(context)
    }

    /**
     * Replay the exact Google notification PendingIntent captured by the
     * NotificationListenerService. This is the original Preview 2.0 path:
     * keep the token in process memory and send it directly after a widget tap.
     */
    private fun openDeviceDetails(context: Context) {
        FastPairNotificationListener.refreshFromActiveNotifications(context)
        val originalGoogleAction = BatteryStore.deviceDetailsIntent
        if (originalGoogleAction != null) {
            try {
                originalGoogleAction.send()
                return
            } catch (_: Exception) {
                BatteryStore.deviceDetailsIntent = null
            }
        }

        if (tryLaunchGoogleActivity(
                context,
                "com.google.android.gms.fastpair.devices.DevicesListSilkActivity"
            )) return

        if (tryLaunchGoogleActivity(
                context,
                "com.google.android.gms.nearby.discovery.devices.DevicesListActivity"
            )) return

        android.widget.Toast.makeText(
            context,
            "Google לא אפשרה לפתוח את מסכי המכשירים ישירות.",
            android.widget.Toast.LENGTH_LONG
        ).show()
    }

    private fun tryLaunchGoogleActivity(context: Context, className: String): Boolean {
        return try {
            val intent = Intent().apply {
                component = ComponentName("com.google.android.gms", className)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        const val ACTION_OPEN_DETAILS = "com.yohanan.fastpairwidget.ACTION_OPEN_DETAILS"
        const val ACTION_OPEN_SAVED_DETAILS = "com.yohanan.fastpairwidget.ACTION_OPEN_SAVED_DETAILS"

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

            val layout = if (width < 220 || height < 120) R.layout.widget_fastpair_compact
                else R.layout.widget_fastpair_battery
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
                views.setImageViewBitmap(viewId, RingRenderer.drawRing(pct, charging, kind, thicknessLevel = thicknessLevel))
            }
            views.setTextViewText(R.id.tv_right_pct, "ימין: ${formatPct(state.rightPct)}")
            views.setTextViewText(R.id.tv_case_pct, "נרתיק: ${formatPct(state.casePct)}")
            views.setTextViewText(R.id.tv_left_pct, "שמאל: ${formatPct(state.leftPct)}")

            // Keep the original Preview 2.0 widget click path: a direct app-owned
            // broadcast receiver replays Google's captured notification PendingIntent.
            val click = Intent(context, FastPairBatteryWidgetProvider::class.java).apply {
                action = ACTION_OPEN_DETAILS
            }
            val pending = PendingIntent.getBroadcast(
                context, 0, click,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            manager.updateAppWidget(id, views)
        }

        private fun formatPct(pct: Int) = if (pct in 0..100) "$pct%" else "--%"
    }
}

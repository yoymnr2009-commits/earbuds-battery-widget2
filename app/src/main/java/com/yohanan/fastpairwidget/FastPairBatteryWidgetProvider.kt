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

    // Restore the original Preview 2.0 widget BroadcastReceiver click path.
    // A widget tap is delivered as ACTION_OPEN_DETAILS to this provider.
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_OPEN_DETAILS -> {
                // Bootstrap path for widgets created before a Google action was captured.
                FastPairNotificationListener.refreshFromActiveNotifications(context)
                val savedWrapper = FastPairActionVault.existing(context)
                if (savedWrapper != null) {
                    try {
                        savedWrapper.send()
                    } catch (_: Exception) {
                        FastPairDeviceNavigation.open(context, BatteryStore.deviceDetailsIntent)
                    }
                } else {
                    FastPairDeviceNavigation.open(context, BatteryStore.deviceDetailsIntent)
                }
            }
            ACTION_OPEN_SAVED_DETAILS -> {
                // The system-held wrapper carries the original Google token even
                // when this receiver starts in a brand-new app process.
                val embeddedAction = FastPairActionVault.googleActionFrom(intent)
                FastPairNotificationListener.refreshFromActiveNotifications(context)
                FastPairDeviceNavigation.open(
                    context,
                    embeddedAction ?: BatteryStore.deviceDetailsIntent
                )
            }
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

            // Use the system-held broadcast wrapper when available. Its embedded
            // Google action survives this app process being killed.
            val durableAction = FastPairActionVault.existing(context)
                ?: BatteryStore.deviceDetailsIntent?.let { FastPairActionVault.capture(context, it) }
            val pending = durableAction ?: run {
                // Bootstrap path: before Google has supplied a device-specific action,
                // let the receiver inspect active notifications and refresh this widget.
                val click = Intent(context, FastPairBatteryWidgetProvider::class.java).apply {
                    action = ACTION_OPEN_DETAILS
                }
                PendingIntent.getBroadcast(
                    context, id, click,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            manager.updateAppWidget(id, views)
        }

        private fun formatPct(pct: Int) = if (pct in 0..100) "$pct%" else "--%"
    }
}

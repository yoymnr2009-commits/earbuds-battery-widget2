package com.yohanan.fastpairwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.RemoteViews

class FastPairBatteryWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { updateWidget(context, manager, it) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) {
        super.onAppWidgetOptionsChanged(context, manager, id, newOptions)
        updateWidget(context, manager, id)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_OPEN_DETAILS) {
            val cached = BatteryStore.deviceDetailsIntent
            if (cached != null) {
                try { cached.send(); return } catch (_: PendingIntent.CanceledException) {
                    BatteryStore.deviceDetailsIntent = null
                }
            }
            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    companion object {
        const val ACTION_OPEN_DETAILS = "com.yohanan.fastpairwidget.ACTION_OPEN_DETAILS"

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, FastPairBatteryWidgetProvider::class.java))
            ids.forEach { updateWidget(context, manager, it) }
        }

        private fun updateWidget(context: Context, manager: AppWidgetManager, id: Int) {
            val state = BatteryStore.load(context)
            val prefs = context.getSharedPreferences("widget_appearance", Context.MODE_PRIVATE)
            val opacity = prefs.getInt("transparency", 85).coerceIn(20, 100) / 100f
            val scale = prefs.getInt("ring_scale", 100).coerceIn(70, 130) / 100f
            val options = manager.getAppWidgetOptions(id)
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
            val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 135)

            // Keep the original three-ring horizontal design at normal widget sizes.
            // Use compact mode only when the launcher has genuinely constrained the widget.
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
                views.setImageViewBitmap(viewId, RingRenderer.drawRing(pct, charging, kind))
                views.setFloat(viewId, "setScaleX", scale)
                views.setFloat(viewId, "setScaleY", scale)
            }
            views.setTextViewText(R.id.tv_right_pct, "ימין: ${formatPct(state.rightPct)}")
            views.setTextViewText(R.id.tv_case_pct, "נרתיק: ${formatPct(state.casePct)}")
            views.setTextViewText(R.id.tv_left_pct, "שמאל: ${formatPct(state.leftPct)}")

            val click = Intent(context, FastPairBatteryWidgetProvider::class.java).apply { action = ACTION_OPEN_DETAILS }
            val pending = PendingIntent.getBroadcast(context, 0, click,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            manager.updateAppWidget(id, views)
        }

        private fun formatPct(pct: Int) = if (pct in 0..100) "$pct%" else "--%"
    }
}

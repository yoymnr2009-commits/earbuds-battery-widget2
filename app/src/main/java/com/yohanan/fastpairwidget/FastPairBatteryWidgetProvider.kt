package com.yohanan.fastpairwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.RemoteViews

class FastPairBatteryWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { id ->
            updateWidget(context, appWidgetManager, id)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_OPEN_DETAILS) {
            // פותחים ישירות את מסך "פרטי המכשיר" המקורי של Google Fast Pair
            val cached = BatteryStore.deviceDetailsIntent
            if (cached != null) {
                try {
                    cached.send()
                    return
                } catch (_: PendingIntent.CanceledException) {
                    BatteryStore.deviceDetailsIntent = null
                }
            }
            // גיבוי: פתיחת מסך ה-Bluetooth אם ההתראה נסגרה/לא בזיכרון
            val btIntent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(btIntent)
        }
    }

    companion object {
        const val ACTION_OPEN_DETAILS = "com.yohanan.fastpairwidget.ACTION_OPEN_DETAILS"

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, FastPairBatteryWidgetProvider::class.java)
            )
            ids.forEach { id -> updateWidget(context, manager, id) }
        }

        private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val state = BatteryStore.load(context)
            val views = RemoteViews(context.packageName, R.layout.widget_fastpair_battery)

            views.setTextViewText(R.id.tv_device_name, state.deviceName)
            views.setTextViewText(R.id.tv_time, state.updatedAt)

            views.setImageViewBitmap(
                R.id.img_ring_right,
                RingRenderer.drawRing(state.rightPct, state.rightCharging, RingRenderer.Kind.RIGHT_BUD)
            )
            views.setImageViewBitmap(
                R.id.img_ring_case,
                RingRenderer.drawRing(state.casePct, state.caseCharging, RingRenderer.Kind.CASE)
            )
            views.setImageViewBitmap(
                R.id.img_ring_left,
                RingRenderer.drawRing(state.leftPct, state.leftCharging, RingRenderer.Kind.LEFT_BUD)
            )

            views.setTextViewText(R.id.tv_right_pct, "ימין:\n${formatPct(state.rightPct)}")
            views.setTextViewText(R.id.tv_case_pct, "נרתיק טעינה:\n${formatPct(state.casePct)}")
            views.setTextViewText(R.id.tv_left_pct, "שמאל:\n${formatPct(state.leftPct)}")

            // לחיצה על כל הווידג'ט פותחת את "פרטי המכשיר"
            val clickIntent = Intent(context, FastPairBatteryWidgetProvider::class.java).apply {
                action = ACTION_OPEN_DETAILS
            }
            val clickPending = PendingIntent.getBroadcast(
                context,
                0,
                clickIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, clickPending)

            manager.updateAppWidget(widgetId, views)
        }

        private fun formatPct(pct: Int): String = if (pct >= 0) "$pct%" else "--%"
    }
}

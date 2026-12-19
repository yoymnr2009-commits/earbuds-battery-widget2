package com.yohanan.fastpairwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.graphics.Color
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
import android.widget.Toast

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
        when (intent.action) {
            ACTION_OPEN_DETAILS -> openDeviceDetailsWithFallback(context)
            ACTION_SCAN_WIDGET -> {
                val missing =
                    context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED ||
                    (android.os.Build.VERSION.SDK_INT >= 31 &&
                        (context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_SCAN) != android.content.pm.PackageManager.PERMISSION_GRANTED ||
                         context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != android.content.pm.PackageManager.PERMISSION_GRANTED))
                if (missing) {
                    val app = Intent(context, MainActivity::class.java)
                        .putExtra(MainActivity.EXTRA_SCAN_FROM_WIDGET, true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(app)
                } else {
                    try {
                        val scan = Intent(context, FastPairTrackingService::class.java).setAction(FastPairTrackingService.ACTION_SCAN_ONCE)
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) context.startForegroundService(scan)
                        else context.startService(scan)
                    } catch (_: Exception) {
                        val app = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(app)
                    }
                }
            }
        }
    }

    private fun openDeviceDetailsWithFallback(context: Context) {
        // Match preview-2.0: refresh Google's active Fast Pair notification first.
        FastPairNotificationListener.refreshFromActiveNotifications()

        // Stage 1: open the exact device-details action supplied by Google.
        val detailsAction = BatteryStore.deviceDetailsIntent
        if (detailsAction != null) {
            try {
                detailsAction.send()
                return
            } catch (_: Exception) {
                // Continue only when Google's notification action failed.
            }
        }

        // Stage 2: preview-2.0's dedicated Google Fast Pair devices screen.
        if (tryLaunchGoogleActivity(
                context,
                "com.google.android.gms.fastpair.devices.DevicesListSilkActivity"
            )
        ) return

        // Stage 3: the generic Google devices list, only as the final fallback.
        if (tryLaunchGoogleActivity(
                context,
                "com.google.android.gms.nearby.discovery.devices.DevicesListActivity"
            )
        ) return

        Toast.makeText(
            context,
            "Google לא אפשרה לפתוח את מסכי המכשירים ישירות.",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun tryLaunchGoogleActivity(context: Context, activityClass: String): Boolean {
        return try {
            val intent = Intent().apply {
                component = android.content.ComponentName(
                    "com.google.android.gms",
                    activityClass
                )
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
        const val ACTION_SCAN_WIDGET = "com.yohanan.fastpairwidget.ACTION_SCAN_WIDGET"

        fun updateWidgetById(context: Context, id: Int) {
            val manager = AppWidgetManager.getInstance(context)
            updateWidget(context, manager, id)
        }

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, FastPairBatteryWidgetProvider::class.java))
            ids.forEach { updateWidget(context, manager, it) }
        }

        private fun updateWidget(context: Context, manager: AppWidgetManager, id: Int) {
            try {
                updateWidgetInternal(context, manager, id)
            } catch (_: Exception) {
                // Keep the launcher widget alive if a layout or rendering update fails.
                try {
                    val fallback = RemoteViews(context.packageName, R.layout.widget_fastpair_compact)
                    fallback.setTextViewText(R.id.tv_device_name, "soundcore P41i")
                    fallback.setTextViewText(R.id.tv_right_pct, "ימין: --%")
                    fallback.setTextViewText(R.id.tv_case_pct, "נרתיק: --%")
                    fallback.setTextViewText(R.id.tv_left_pct, "שמאל: --%")
                    manager.updateAppWidget(id, fallback)
                } catch (_: Exception) { }
            }
        }

        private fun updateWidgetInternal(context: Context, manager: AppWidgetManager, id: Int) {
            val state = BatteryStore.load(context)
            val prefs = context.getSharedPreferences("widget_appearance_$id", Context.MODE_PRIVATE)
                .takeIf { it.all.isNotEmpty() }
                ?: context.getSharedPreferences("widget_appearance", Context.MODE_PRIVATE)
            val opacity = prefs.getInt("transparency", 85).coerceIn(20, 100) / 100f
            val thicknessLevel = prefs.getInt("ring_thickness", 1).coerceIn(0, 2)
            val options = manager.getAppWidgetOptions(id)
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
            val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 135)

            val layoutMode = prefs.getInt("layout_index", 0)
            val layout = when (layoutMode) {
                1 -> R.layout.widget_fastpair_vertical
                2 -> R.layout.widget_fastpair_compact
                else -> if (width < 220 || height < 120) R.layout.widget_fastpair_compact else R.layout.widget_fastpair_battery
            }
            val views = RemoteViews(context.packageName, layout)
            val styleIndex = prefs.getInt("style_index", 0).coerceIn(0, 3)
            val sizeIndex = prefs.getInt("size_index", 1).coerceIn(0, 3)
            val gradientStart = prefs.getInt("gradient_start", 80)
            val gradientEnd = prefs.getInt("gradient_end", 10)
            val paletteIndex = prefs.getInt("palette_index", 0)
            val accentColor = when (paletteIndex) {
                1 -> Color.parseColor("#00C853")
                2 -> Color.parseColor("#9C27B0")
                3 -> Color.parseColor("#FF9800")
                4 -> try { Color.parseColor(prefs.getString("custom_color", "#2196F3")) } catch (_: Exception) { Color.parseColor("#2196F3") }
                else -> Color.parseColor("#2196F3")
            }
            val showCase = prefs.getBoolean("show_case", true)
            val dynamicColors = prefs.getBoolean("dynamic_color", true)
            views.setTextViewText(R.id.tv_device_name, state.deviceName)
            views.setViewVisibility(R.id.img_ring_case, if (showCase) android.view.View.VISIBLE else android.view.View.GONE)
            views.setViewVisibility(R.id.tv_case_pct, if (showCase) android.view.View.VISIBLE else android.view.View.GONE)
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
                views.setImageViewBitmap(viewId, RingRenderer.drawRing(
                    pct, charging, kind, thicknessLevel = thicknessLevel,
                    styleIndex = styleIndex, gradientStart = gradientStart,
                    gradientEnd = gradientEnd, accentColor = accentColor,
                    dynamicColors = dynamicColors
                ))
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    val diameter = intArrayOf(50, 64, 76, 88)[sizeIndex].toFloat()
                    views.setViewLayoutWidth(viewId, diameter, android.util.TypedValue.COMPLEX_UNIT_DIP)
                    views.setViewLayoutHeight(viewId, diameter, android.util.TypedValue.COMPLEX_UNIT_DIP)
                }
            }
            views.setTextViewText(R.id.tv_right_pct, "ימין: ${formatPct(state.rightPct)}")
            views.setTextViewText(R.id.tv_case_pct, "נרתיק: ${formatPct(state.casePct)}")
            views.setTextViewText(R.id.tv_left_pct, "שמאל: ${formatPct(state.leftPct)}")

            // Route root clicks through one controlled fallback chain. A direct
            // PendingIntent on RemoteViews cannot recover if Google cancels it.
            val scanState = context.getSharedPreferences("live_tracking", Context.MODE_PRIVATE).getString("scan_state", "") ?: ""
            try {
                val pulsePhase = (android.os.SystemClock.uptimeMillis() / 420L).toInt()
                views.setImageViewBitmap(
                    R.id.btn_widget_scan,
                    ScanIconRenderer.render(scanState, accentColor, pulsePhase)
                )
                val scanClick = Intent(context, FastPairBatteryWidgetProvider::class.java).setAction(ACTION_SCAN_WIDGET)
                val scanPending = PendingIntent.getBroadcast(context, 7100 + id, scanClick,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                views.setOnClickPendingIntent(R.id.btn_widget_scan, scanPending)
            } catch (_: Exception) {}
            val click = Intent(context, FastPairBatteryWidgetProvider::class.java).apply {
                action = ACTION_OPEN_DETAILS
            }
            val pending = PendingIntent.getBroadcast(
                context, 0, click, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            manager.updateAppWidget(id, views)
        }

        private fun formatPct(pct: Int) = if (pct in 0..100) "$pct%" else "--%"
    }
}

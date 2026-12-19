package com.yohanan.fastpairwidget

import android.Manifest
import android.content.Intent
import android.content.res.ColorStateList
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationManagerCompat

class MainActivity : AppCompatActivity() {
    private lateinit var tvStatus: TextView
    private lateinit var tvBluetoothDiagnostic: TextView
    private lateinit var btnBluetoothDiagnostic: Button
    private lateinit var btnScanOnce: Button
    private var scanOnceAfterPermission = false
    private val uiHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val scanUiRefresh = object : Runnable {
        override fun run() {
            if (!::tvStatus.isInitialized) return
            updateDashboard()
            if (shouldKeepScanUiRefreshing()) {
                uiHandler.postDelayed(this, 700L)
            }
        }
    }
    private val trackingPrefs by lazy { getSharedPreferences("live_tracking", MODE_PRIVATE) }
    private val appearance by lazy { getSharedPreferences("widget_appearance", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applySavedTheme()
        setContentView(R.layout.activity_main)
        tvStatus = findViewById(R.id.tv_status)
        tvBluetoothDiagnostic = findViewById(R.id.tv_bluetooth_diagnostic)
        btnBluetoothDiagnostic = findViewById(R.id.btn_bluetooth_diagnostic)
        btnScanOnce = findViewById(R.id.btn_scan_once)

        findViewById<ImageButton>(R.id.btn_settings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<Button>(R.id.btn_refresh).setOnClickListener {
            FastPairBatteryWidgetProvider.updateAllWidgets(this)
            Toast.makeText(this, "תצוגת הווידג׳ט רועננה", Toast.LENGTH_SHORT).show()
            updateDashboard()
        }
        btnScanOnce.setOnClickListener { requestPermissionsAndScanOnce() }
        btnBluetoothDiagnostic.setOnClickListener {
            if (trackingPrefs.getBoolean("active", false)) stopLiveTracking() else requestPermissionsAndStartTracking()
        }
        refreshTrackingControls()
        updateDashboard()
        if (intent.getBooleanExtra(EXTRA_SCAN_FROM_WIDGET, false)) {
            intent.removeExtra(EXTRA_SCAN_FROM_WIDGET)
            requestPermissionsAndScanOnce()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::tvStatus.isInitialized) {
            refreshTrackingControls()
            updateDashboard()
            if (shouldKeepScanUiRefreshing()) {
                uiHandler.removeCallbacks(scanUiRefresh)
                uiHandler.post(scanUiRefresh)
            }
        }
    }

    override fun onPause() {
        uiHandler.removeCallbacks(scanUiRefresh)
        super.onPause()
    }

    private fun applySavedTheme() {
        val mode = getSharedPreferences("app_settings", MODE_PRIVATE).getString("theme", "system")
        val nightMode = when (mode) {
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        AppCompatDelegate.setDefaultNightMode(nightMode)
    }

    private fun requestPermissionsAndStartTracking() {
        val required = mutableListOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.ACCESS_FINE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= 33) required.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = required.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            requestPermissions(missing.toTypedArray(), REQUEST_TRACKING_PERMISSIONS)
            return
        }
        startLiveTracking()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_TRACKING_PERMISSIONS) {
            val granted = checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
                checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED &&
                (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
            if (granted) {
                if (scanOnceAfterPermission) startOneShotScan() else startLiveTracking()
            } else {
                scanOnceAfterPermission = false
                tvBluetoothDiagnostic.text = "חסרות הרשאות Bluetooth או התראות. אפשר לנהל אותן בהגדרות."
            }
            updateDashboard()
        }
    }

    private fun requestPermissionsAndScanOnce() {
        val required = mutableListOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.ACCESS_FINE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= 33) required.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = required.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            scanOnceAfterPermission = true
            requestPermissions(missing.toTypedArray(), REQUEST_TRACKING_PERMISSIONS)
            return
        }
        startOneShotScan()
    }

    private fun startOneShotScan() {
        scanOnceAfterPermission = false
        try {
            val intent = Intent(this, FastPairTrackingService::class.java).setAction(FastPairTrackingService.ACTION_SCAN_ONCE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
            tvBluetoothDiagnostic.text = "הסריקה החד-פעמית פעילה עד 12 שניות. פתח את מכסה הנרתיק."
            trackingPrefs.edit().putString("scan_state", "scanning").apply()
            uiHandler.removeCallbacks(scanUiRefresh)
            uiHandler.post(scanUiRefresh)
        } catch (e: Exception) {
            tvBluetoothDiagnostic.text = "לא ניתן להתחיל סריקה: ${e.javaClass.simpleName}"
        }
        updateDashboard()
    }

    private fun startLiveTracking() {
        try {
            val intent = Intent(this, FastPairTrackingService::class.java).setAction(FastPairTrackingService.ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
            trackingPrefs.edit().putBoolean("active", true).apply()
            tvBluetoothDiagnostic.text = "המעקב פעיל. פתח את מכסה הנרתיק כדי לקבל שידור Fast Pair."
        } catch (e: Exception) {
            tvBluetoothDiagnostic.text = "לא ניתן להפעיל מעקב חי: ${e.javaClass.simpleName}"
        }
        refreshTrackingControls()
        updateDashboard()
    }

    private fun stopLiveTracking() {
        try {
            startService(Intent(this, FastPairTrackingService::class.java).setAction(FastPairTrackingService.ACTION_STOP))
        } catch (_: Exception) {}
        trackingPrefs.edit().putBoolean("active", false).apply()
        tvBluetoothDiagnostic.text = "המעקב החי הופסק."
        refreshTrackingControls()
        updateDashboard()
    }

    private fun refreshTrackingControls() {
        btnBluetoothDiagnostic.text = if (trackingPrefs.getBoolean("active", false)) "עצור מעקב חי" else "הפעל מעקב סוללה חי"
    }

    private fun shouldKeepScanUiRefreshing(): Boolean {
        val state = trackingPrefs.getString("scan_state", "") ?: ""
        if (state == "scanning") return true
        if (state != "success") return false
        val finishedAt = trackingPrefs.getLong("scan_finished_at", 0L)
        return finishedAt > 0L && System.currentTimeMillis() - finishedAt < 2_200L
    }

    private fun updateDashboard() {
        val state = BatteryStore.load(this)
        val active = trackingPrefs.getBoolean("active", false)
        val scanState = trackingPrefs.getString("scan_state", "") ?: ""
        val listenerEnabled = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        val scanButtonColor = when (scanState) {
            "scanning" -> android.graphics.Color.rgb(33, 150, 243)
            "success" -> android.graphics.Color.rgb(0, 200, 83)
            "no_data", "error" -> android.graphics.Color.rgb(255, 152, 0)
            else -> android.graphics.Color.rgb(33, 150, 243)
        }
        btnScanOnce.text = when (scanState) {
            "scanning" -> "מתבצעת סריקה…"
            "success" -> "הסריקה הצליחה ✓"
            "no_data" -> "לא התקבל מידע — סרוק שוב"
            "error" -> "הסריקה נכשלה — נסה שוב"
            else -> "סרוק עכשיו"
        }
        btnScanOnce.isEnabled = scanState != "scanning"
        btnScanOnce.backgroundTintList = ColorStateList.valueOf(scanButtonColor)
        tvStatus.text = when {
            active -> "מעקב חי פעיל"
            scanState == "scanning" -> "מתבצעת סריקה…"
            scanState == "success" -> "התקבל שידור סוללה חדש"
            scanState == "no_data" -> "הסריקה הסתיימה ללא מידע חדש"
            scanState == "error" -> "הסריקה נכשלה — בדוק הרשאות ו-Bluetooth"
            else -> "נתוני הסוללה האחרונים שנקלטו"
        }
        val scanHint = when (scanState) {
            "scanning" -> "סריקה פעילה — פתח את מכסה הנרתיק והשאר אותו פתוח."
            "success" -> "נקלט שידור סוללה חדש."
            "no_data" -> "לא נקלט שידור חדש. הנתונים הקודמים נשמרו."
            "error" -> "הסריקה נכשלה. בדוק Bluetooth והרשאות."
            else -> if (active) "מעקב חי פעיל." else "מוכן לסריקה."
        }
        tvBluetoothDiagnostic.text = scanHint + if (listenerEnabled) {
            " · גישה להתראות פעילה"
        } else {
            " · גישה להתראות כבויה"
        }
        findViewById<TextView>(R.id.tv_right_pct).text = "ימין  ${format(state.rightPct)}"
        findViewById<TextView>(R.id.tv_case_pct).text = "נרתיק  ${format(state.casePct)}"
        findViewById<TextView>(R.id.tv_left_pct).text = "שמאל  ${format(state.leftPct)}"
        val thickness = appearance.getInt("ring_thickness", 1)
        val style = appearance.getInt("style_index", 0)
        val start = appearance.getInt("gradient_start", 80)
        val end = appearance.getInt("gradient_end", 10)
        val accent = when (appearance.getInt("palette_index", 0)) {
            1 -> android.graphics.Color.parseColor("#00C853")
            2 -> android.graphics.Color.parseColor("#9C27B0")
            3 -> android.graphics.Color.parseColor("#FF9800")
            4 -> try { android.graphics.Color.parseColor(appearance.getString("custom_color", "#2196F3")) } catch (_: Exception) { android.graphics.Color.BLUE }
            else -> android.graphics.Color.parseColor("#2196F3")
        }
        findViewById<ImageView>(R.id.img_ring_right).setImageBitmap(RingRenderer.drawRing(state.rightPct, state.rightCharging, RingRenderer.Kind.RIGHT_BUD, thicknessLevel = thickness, styleIndex = style, gradientStart = start, gradientEnd = end, accentColor = accent))
        findViewById<ImageView>(R.id.img_ring_case).setImageBitmap(RingRenderer.drawRing(state.casePct, state.caseCharging, RingRenderer.Kind.CASE, thicknessLevel = thickness, styleIndex = style, gradientStart = start, gradientEnd = end, accentColor = accent))
        findViewById<ImageView>(R.id.img_ring_left).setImageBitmap(RingRenderer.drawRing(state.leftPct, state.leftCharging, RingRenderer.Kind.LEFT_BUD, thicknessLevel = thickness, styleIndex = style, gradientStart = start, gradientEnd = end, accentColor = accent))
        findViewById<ImageView>(R.id.img_ring_case).visibility =
            if (appearance.getBoolean("show_case", true)) android.view.View.VISIBLE else android.view.View.GONE
    }

    private fun format(value: Int) = if (value in 0..100) "$value%" else "--%"
    companion object {
        const val EXTRA_SCAN_FROM_WIDGET = "com.yohanan.fastpairwidget.EXTRA_SCAN_FROM_WIDGET"
        private const val REQUEST_TRACKING_PERMISSIONS = 4102
    }
}

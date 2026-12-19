package com.yohanan.fastpairwidget
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat

class MainActivity : AppCompatActivity() {
    private lateinit var tvStatus: TextView
    private lateinit var tvBluetoothDiagnostic: TextView
    private lateinit var btnBluetoothDiagnostic: Button
    private var scanOnceAfterPermission = false
    private val prefs by lazy { getSharedPreferences("widget_appearance", MODE_PRIVATE) }
    private val trackingPrefs by lazy { getSharedPreferences("live_tracking", MODE_PRIVATE) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        tvStatus = findViewById(R.id.tv_status)
        tvBluetoothDiagnostic = findViewById(R.id.tv_bluetooth_diagnostic)
        btnBluetoothDiagnostic = findViewById(R.id.btn_bluetooth_diagnostic)
        val transparency = findViewById<SeekBar>(R.id.seek_transparency)
        val thickness = findViewById<SeekBar>(R.id.seek_size)
        val transparencyValue = findViewById<TextView>(R.id.tv_transparency_value)
        val thicknessValue = findViewById<TextView>(R.id.tv_size_value)
        transparency.max = 80; thickness.max = 2
        transparency.progress = (prefs.getInt("transparency", 85) - 20).coerceIn(0, 80)
        thickness.progress = prefs.getInt("ring_thickness", 1).coerceIn(0, 2)
        fun refreshLabels() {
            transparencyValue.text = (transparency.progress + 20).toString() + "% אטימות"
            thicknessValue.text = when (thickness.progress) { 0 -> "דק"; 2 -> "עבה"; else -> "בינוני" }
        }
        refreshLabels()
        val listener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                refreshLabels()
                prefs.edit().putInt("transparency", transparency.progress + 20).putInt("ring_thickness", thickness.progress).apply()
                FastPairBatteryWidgetProvider.updateAllWidgets(this@MainActivity)
            }
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        }
        transparency.setOnSeekBarChangeListener(listener); thickness.setOnSeekBarChangeListener(listener)
        findViewById<Button>(R.id.btn_grant_access).setOnClickListener { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        findViewById<Button>(R.id.btn_refresh).setOnClickListener { requestPermissionsAndScanOnce() }
        btnBluetoothDiagnostic.setOnClickListener {
            if (trackingPrefs.getBoolean("active", false)) stopLiveTracking() else requestPermissionsAndStartTracking()
        }
        refreshTrackingControls()
    }
    override fun onResume() {
        super.onResume()
        if (::tvStatus.isInitialized) { refreshTrackingControls(); updateStatusText() }
    }
    private fun requestPermissionsAndStartTracking() {
        val required = mutableListOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) required.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = required.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) { requestPermissions(missing.toTypedArray(), REQUEST_TRACKING_PERMISSIONS); return }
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
                tvBluetoothDiagnostic.text = "נדרשות הרשאות Bluetooth ומיקום מדויק כדי לסרוק BLE."
            }
        }
    }
    private fun requestPermissionsAndScanOnce() {
        val required = mutableListOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.ACCESS_FINE_LOCATION)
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
            tvBluetoothDiagnostic.text = "הסריקה החד-פעמית התחילה למשך עד 12 שניות. פתח את מכסה הקופסה והשאר אותו פתוח."
            tvStatus.text = "מחפש שידור Fast Pair חדש מהאוזניות…"
        } catch (e: Exception) {
            tvBluetoothDiagnostic.text = "לא ניתן להתחיל סריקה: ${e.javaClass.simpleName}"
        }
        updateStatusText()
    }

    private fun startLiveTracking() {
        try {
            val intent = Intent(this, FastPairTrackingService::class.java).setAction(FastPairTrackingService.ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
            trackingPrefs.edit().putBoolean("active", true).apply()
            tvBluetoothDiagnostic.text = "הסריקה פעילה. פתח עכשיו את מכסה הקופסה והשאר אותה פתוחה כמה שניות כדי שהאוזניות ישדרו את שלושת ערכי הסוללה."
        } catch (e: Exception) { tvBluetoothDiagnostic.text = "לא ניתן להפעיל מעקב חי: ${e.javaClass.simpleName}" }
        refreshTrackingControls(); updateStatusText()
    }
    private fun stopLiveTracking() {
        try { startService(Intent(this, FastPairTrackingService::class.java).setAction(FastPairTrackingService.ACTION_STOP)) } catch (_: Exception) {}
        trackingPrefs.edit().putBoolean("active", false).apply()
        tvBluetoothDiagnostic.text = "המעקב החי הופסק."
        refreshTrackingControls(); updateStatusText()
    }
    private fun refreshTrackingControls() {
        btnBluetoothDiagnostic.text = if (trackingPrefs.getBoolean("active", false)) "עצירת המעקב החי" else "הפעלת מעקב סוללה חי"
    }
    private fun updateStatusText() {
        val enabled = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        val nearbyGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
             checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
             checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
        val active = trackingPrefs.getBoolean("active", false)
        val scanState = trackingPrefs.getString("scan_state", "") ?: ""
        val state = BatteryStore.load(this)
        val hasData = state.rightPct in 0..100 || state.casePct in 0..100 || state.leftPct in 0..100
        tvStatus.text = when {
            active -> "מעקב Bluetooth חי פעיל. פתח את מכסה הקופסה כדי לקבל שידור Fast Pair.\nימין: ${format(state.rightPct)} | נרתיק: ${format(state.casePct)} | שמאל: ${format(state.leftPct)}"
            scanState == "scanning" -> "מתבצעת סריקה חד-פעמית. פתח את מכסה הקופסה והשאר אותו פתוח.\nימין: ${format(state.rightPct)} | נרתיק: ${format(state.casePct)} | שמאל: ${format(state.leftPct)}"
            scanState == "success" -> "הסריקה הסתיימה והתקבל שידור סוללה חדש.\nימין: ${format(state.rightPct)} | נרתיק: ${format(state.casePct)} | שמאל: ${format(state.leftPct)}"
            scanState == "no_data" -> "הסריקה הסתיימה, אך לא התקבל שידור חדש. פתח את מכסה הקופסה ונסה שוב.\nהנתונים הקודמים נשמרו."
            scanState == "error" -> "הסריקה נכשלה. בדוק ש-Bluetooth והרשאות הסריקה פעילים."
            hasData -> "נשמרו נתוני סוללה אחרונים של ${state.deviceName}.\nימין: ${format(state.rightPct)} | נרתיק: ${format(state.casePct)} | שמאל: ${format(state.leftPct)}"
            !nearbyGranted -> "חסרה הרשאת מכשירים קרובים או מיקום מדויק. יש לאפשר אותן כדי לסרוק BLE."
            else -> "המעקב החי כבוי. הפעל אותו ואז פתח את מכסה הקופסה."
        } + if (enabled) "\nגישה להתראות פעילה." else "\nגישה להתראות של Google אופציונלית ומשמשת לפתיחת פרטי המכשיר."
    }
    private fun format(value: Int) = if (value in 0..100) "$value%" else "--%"
    companion object { private const val REQUEST_TRACKING_PERMISSIONS = 4102 }
}
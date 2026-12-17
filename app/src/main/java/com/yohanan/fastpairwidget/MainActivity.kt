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
    private val prefs by lazy { getSharedPreferences("widget_appearance", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Discard values saved by the older text-based component mapper.
        // The next BLE scan repopulates them using Google's fixed L / R / Case field order.
        val batteryPrefs = getSharedPreferences("fastpair_battery_prefs", MODE_PRIVATE)
        if (batteryPrefs.getInt("component_mapping_version", 0) < 2) {
            BatteryStore.save(this, BatteryState())
            batteryPrefs.edit().putInt("component_mapping_version", 2).apply()
        }

        tvStatus = findViewById(R.id.tv_status)
        tvBluetoothDiagnostic = findViewById(R.id.tv_bluetooth_diagnostic)
        btnBluetoothDiagnostic = findViewById(R.id.btn_bluetooth_diagnostic)

        val transparency = findViewById<SeekBar>(R.id.seek_transparency)
        val thickness = findViewById<SeekBar>(R.id.seek_size)
        val transparencyValue = findViewById<TextView>(R.id.tv_transparency_value)
        val thicknessValue = findViewById<TextView>(R.id.tv_size_value)
        transparency.max = 80
        thickness.max = 2
        transparency.progress = (prefs.getInt("transparency", 85) - 20).coerceIn(0, 80)
        thickness.progress = prefs.getInt("ring_thickness", 1).coerceIn(0, 2)

        fun refreshLabels() {
            transparencyValue.text = (transparency.progress + 20).toString() + "% אטימות"
            thicknessValue.text = when (thickness.progress) {
                0 -> "דק"
                2 -> "עבה"
                else -> "בינוני"
            }
        }
        refreshLabels()
        val listener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                refreshLabels()
                prefs.edit()
                    .putInt("transparency", transparency.progress + 20)
                    .putInt("ring_thickness", thickness.progress)
                    .apply()
                FastPairBatteryWidgetProvider.updateAllWidgets(this@MainActivity)
            }
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        }
        transparency.setOnSeekBarChangeListener(listener)
        thickness.setOnSeekBarChangeListener(listener)

        findViewById<Button>(R.id.btn_grant_access).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        findViewById<Button>(R.id.btn_refresh).setOnClickListener {
            FastPairBatteryWidgetProvider.updateAllWidgets(this)
            updateStatusText()
        }
        btnBluetoothDiagnostic.setOnClickListener { requestBluetoothPermissionAndScan() }
    }

    override fun onResume() {
        super.onResume()
        if (::tvStatus.isInitialized) updateStatusText()
    }

    private fun requestBluetoothPermissionAndScan() {
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val missing = permissions.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            requestPermissions(missing.toTypedArray(), REQUEST_BLUETOOTH_PERMISSIONS)
            return
        }
        runBluetoothScan()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_BLUETOOTH_PERMISSIONS) {
            if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                runBluetoothScan()
            } else {
                tvBluetoothDiagnostic.text = "לא ניתנה הרשאת Nearby devices. בלי ההרשאה אי אפשר לבדוק את שידורי Bluetooth."
            }
        }
    }

    private fun runBluetoothScan() {
        btnBluetoothDiagnostic.isEnabled = false
        tvBluetoothDiagnostic.text =
            "בודק מכשירים משויכים וסורק שידורי Bluetooth LE למשך 20 שניות. השאר את האוזניות מחוברות ופתח את הקופסה."
        BluetoothDiagnostics(this).scan { result ->
            tvBluetoothDiagnostic.text = result
            btnBluetoothDiagnostic.isEnabled = true
            updateStatusText()
        }
    }

    private fun updateStatusText() {
        val enabled = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        val nearbyGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
             checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED)
        val state = BatteryStore.load(this)
        val hasData = state.rightPct in 0..100 || state.casePct in 0..100 || state.leftPct in 0..100

        tvStatus.text = when {
            hasData ->
                "נתוני סוללה נקלטו משידור Bluetooth LE של Fast Pair.\\n" + state.deviceName +
                    "\\nימין: " + format(state.rightPct) +
                    " | נרתיק: " + format(state.casePct) +
                    " | שמאל: " + format(state.leftPct) +
                    if (enabled) "\\nגישה להתראות פעילה." else "\\nגישה להתראות אינה פעילה (אופציונלית)."
            !nearbyGranted ->
                "חסרה הרשאת מכשירים קרובים (Nearby devices). אפשר להפעיל אותה דרך הרשאות האפליקציה.\\n" +
                    "גישה להתראות היא אופציונלית ואינה נדרשת לפענוח BLE."
            else ->
                "הרשאת מכשירים קרובים פעילה. עדיין אין נתוני סוללה שמורים — לחץ על בדיקת Bluetooth והשאר את האוזניות מחוברות.\\n" +
                    if (enabled) "גישה להתראות פעילה." else "גישה להתראות היא אופציונלית בלבד."
        }
    }

    private fun format(value: Int) = if (value in 0..100) value.toString() + "%" else "--%"

    companion object {
        private const val REQUEST_BLUETOOTH_PERMISSIONS = 4102
    }
}

package com.yohanan.fastpairwidget

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import androidx.core.app.NotificationCompat

/**
 * User-started foreground service that continuously listens for Fast Pair
 * battery advertisements and refreshes the widget/ongoing notification.
 */
class FastPairTrackingService : Service() {
    private var scanner: BluetoothLeScanner? = null
    private var scanCallback: ScanCallback? = null
    private val targetAddresses = mutableSetOf<String>()
    private val fastPairUuid = ParcelUuid.fromString("0000fe2c-0000-1000-8000-00805f9b34fb")
    private val targetName = Regex("soundcore|P41i|A3937", RegexOption.IGNORE_CASE)
    private val refreshHandler = Handler(Looper.getMainLooper())
    private val refreshRunnable = object : Runnable {
        override fun run() {
            if (scanCallback == null) return
            FastPairBatteryWidgetProvider.updateAllWidgets(this@FastPairTrackingService)
            refreshHandler.postDelayed(this, REFRESH_INTERVAL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTracking()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_START || intent == null) startTracking()
        return START_STICKY
    }

    private fun hasRequiredPermissions(): Boolean {
        val scanPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Manifest.permission.BLUETOOTH_SCAN
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        if (checkSelfPermission(scanPermission) != PackageManager.PERMISSION_GRANTED) return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    }

    private fun startTracking() {
        if (scanCallback != null) return
        createNotificationChannel()
        try {
            startAsForeground(buildNotification(BatteryStore.load(this)))
        } catch (e: Exception) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("active", false).apply()
            refreshHandler.removeCallbacks(refreshRunnable)
            stopSelf()
            return
        }

        if (!hasRequiredPermissions()) {
            markUnavailable("חסרה הרשאת מכשירים קרובים — יש לאשר Bluetooth Scan ו־Connect")
            return
        }

        val adapter = try {
            BluetoothAdapter.getDefaultAdapter()
        } catch (_: SecurityException) {
            markUnavailable("אין הרשאה לגשת ל־Bluetooth")
            return
        }
        if (adapter == null) {
            markUnavailable("במכשיר אין מתאם Bluetooth")
            return
        }
        val enabled = try {
            adapter.isEnabled
        } catch (_: SecurityException) {
            markUnavailable("אין הרשאה לבדוק את מצב Bluetooth")
            return
        }
        if (!enabled) {
            markUnavailable("Bluetooth כבוי — הפעילי Bluetooth כדי להמשיך")
            return
        }

        targetAddresses.clear()
        getTargetAddresses(adapter)
        val activeScanner = try {
            adapter.bluetoothLeScanner
        } catch (_: SecurityException) {
            markUnavailable("אין הרשאה להפעיל סריקת Bluetooth")
            return
        }
        if (activeScanner == null) {
            markUnavailable("סריקת Bluetooth LE אינה זמינה")
            return
        }

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                if (scanCallback !== this) return
                handleResult(result)
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                if (scanCallback !== this) return
                results.forEach(::handleResult)
            }

            override fun onScanFailed(errorCode: Int) {
                if (scanCallback !== this) return
                clearScanRegistration(this)
                markUnavailable("סריקת Bluetooth נכשלה (קוד $errorCode) — אפשר לנסות שוב")
            }
        }

        scanner = activeScanner
        scanCallback = callback
        try {
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .setReportDelay(0)
                .build()
            // Keep this unfiltered: some Fast Pair devices include FE2C service
            // data without listing FE2C in the advertised service UUID list.
            activeScanner.startScan(null, settings, callback)
            if (scanCallback !== callback) return
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("active", true).apply()
            updateNotificationText("הסריקה פעילה — פתח את מכסה הקופסה כדי לקבל את שידור הסוללה")
            refreshHandler.removeCallbacks(refreshRunnable)
            refreshHandler.postDelayed(refreshRunnable, REFRESH_INTERVAL_MS)
            FastPairBatteryWidgetProvider.updateAllWidgets(this)
        } catch (e: SecurityException) {
            clearScanRegistration(callback)
            markUnavailable("Android חסם את הסריקה — בדקי הרשאות Bluetooth")
        } catch (e: Exception) {
            clearScanRegistration(callback)
            markUnavailable("לא ניתן להתחיל מעקב Bluetooth: ${e.javaClass.simpleName}")
        }
    }

    private fun getTargetAddresses(adapter: BluetoothAdapter) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) return
        try {
            adapter.bondedDevices.orEmpty().forEach { device ->
                val name = device.name.orEmpty()
                if (targetName.containsMatchIn(name)) targetAddresses.add(device.address.uppercase())
            }
        } catch (_: SecurityException) {
            // Name/address matching remains available from advertisements when permitted.
        }
    }

    private fun handleResult(result: ScanResult) {
        val record = result.scanRecord ?: return
        val data = record.getServiceData(fastPairUuid) ?: return
        val name = try { result.device.name ?: record.deviceName ?: "" }
            catch (_: SecurityException) { record.deviceName ?: "" }
        val address = try { result.device.address.uppercase() } catch (_: Exception) { "" }
        val battery = FastPairBatteryParser.parse(data) ?: return

        // Some buds rotate their BLE address and omit their local name. In that
        // case accept the advertisement only when exactly one paired target exists.
        val matchesTarget = targetName.containsMatchIn(name) || address in targetAddresses ||
            targetAddresses.size == 1
        if (!matchesTarget) return

        val old = BatteryStore.load(this)
        val discoveredName = if (targetName.containsMatchIn(name)) name
            else old.deviceName.ifBlank { "soundcore P41i" }
        val updated = old.copy(
            deviceName = discoveredName,
            leftPct = battery.leftPct,
            rightPct = battery.rightPct,
            casePct = battery.casePct,
            leftCharging = battery.leftCharging,
            rightCharging = battery.rightCharging,
            caseCharging = battery.caseCharging
        )
        if (updated != old) {
            BatteryStore.save(this, updated)
            FastPairBatteryWidgetProvider.updateAllWidgets(this)
            updateNotification(updated)
        }
    }

    private fun clearScanRegistration(callback: ScanCallback) {
        try { scanner?.stopScan(callback) } catch (_: Exception) {}
        if (scanCallback === callback) {
            scanCallback = null
            scanner = null
        }
        refreshHandler.removeCallbacks(refreshRunnable)
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("active", false).apply()
    }

    private fun markUnavailable(message: String) {
        refreshHandler.removeCallbacks(refreshRunnable)
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("active", false).apply()
        updateNotificationText(message)
        FastPairBatteryWidgetProvider.updateAllWidgets(this)
    }

    private fun startAsForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(state: BatteryState): Notification {
        val text = "ימין ${format(state.rightPct)}  •  נרתיק ${format(state.casePct)}  •  שמאל ${format(state.leftPct)}"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_app_icon)
            .setContentTitle(state.deviceName.ifBlank { "soundcore P41i" })
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .build()
    }

    private fun updateNotification(state: BatteryState) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(state))
    }

    private fun updateNotificationText(text: String) {
        val state = BatteryStore.load(this)
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_app_icon)
            .setContentTitle(state.deviceName.ifBlank { "soundcore P41i" })
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "מעקב סוללת אוזניות", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun stopTracking() {
        val callback = scanCallback
        if (callback != null) clearScanRegistration(callback)
        else {
            refreshHandler.removeCallbacks(refreshRunnable)
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("active", false).apply()
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        val callback = scanCallback
        if (callback != null) clearScanRegistration(callback)
        else {
            refreshHandler.removeCallbacks(refreshRunnable)
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("active", false).apply()
        }
        super.onDestroy()
    }

    private fun format(value: Int) = if (value in 0..100) "$value%" else "--%"

    companion object {
        const val ACTION_START = "com.yohanan.fastpairwidget.TRACK_START"
        const val ACTION_STOP = "com.yohanan.fastpairwidget.TRACK_STOP"
        private const val PREFS = "live_tracking"
        private const val CHANNEL_ID = "p41i_live_tracking"
        private const val NOTIFICATION_ID = 4171
        private const val REFRESH_INTERVAL_MS = 20_000L
    }
}

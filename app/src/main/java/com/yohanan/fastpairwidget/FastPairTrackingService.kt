package com.yohanan.fastpairwidget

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
    private var lastState: BatteryState? = null
    private var oneShotMode = false
    private val oneShotTimeout = Runnable { finishOneShot(false, "no_data") }
    private val refreshHandler = Handler(Looper.getMainLooper())
    private val scanPulseRunnable = object : Runnable {
        override fun run() {
            if ((getSharedPreferences(PREFS, MODE_PRIVATE).getString("scan_state", "") ?: "") == "scanning") {
                FastPairBatteryWidgetProvider.updateAllWidgets(this@FastPairTrackingService)
                refreshHandler.postDelayed(this, 420L)
            }
        }
    }
    private val refreshRunnable = object : Runnable {
        override fun run() {
            // BLE scan remains continuous; this refreshes the widget from the latest verified values.
            FastPairBatteryWidgetProvider.updateAllWidgets(this@FastPairTrackingService)
            refreshHandler.postDelayed(this, REFRESH_INTERVAL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopTracking()
                return START_NOT_STICKY
            }
            ACTION_SCAN_ONCE -> {
                startTracking(oneShot = true)
                return START_NOT_STICKY
            }
            ACTION_START, null -> startTracking(oneShot = false)
        }
        return START_STICKY
    }

    private fun startTracking(oneShot: Boolean = false) {
        if (scanCallback != null) {
            if (oneShot) {
                oneShotMode = true
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("scan_state", "scanning").apply()
                refreshHandler.removeCallbacks(oneShotTimeout)
                refreshHandler.postDelayed(oneShotTimeout, ONE_SHOT_TIMEOUT_MS)
                refreshHandler.removeCallbacks(scanPulseRunnable)
                refreshHandler.post(scanPulseRunnable)
                FastPairBatteryWidgetProvider.updateAllWidgets(this)
            }
            return
        }
        oneShotMode = oneShot
        if (oneShotMode) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString("scan_state", "scanning").apply()
            refreshHandler.removeCallbacks(scanPulseRunnable)
            refreshHandler.post(scanPulseRunnable)
        }
        createNotificationChannel()
        val initial = BatteryStore.load(this)
        startAsForeground(buildNotification(initial))
        refreshHandler.removeCallbacks(refreshRunnable)
        refreshHandler.postDelayed(refreshRunnable, REFRESH_INTERVAL_MS)
        getTargetAddresses()
        val adapter = BluetoothAdapter.getDefaultAdapter()
        if (adapter == null || !adapter.isEnabled) {
            updateNotificationText("Bluetooth כבוי — הפעל Bluetooth כדי להמשיך")
            if (oneShotMode) finishOneShot(false, "error")
            return
        }
        val activeScanner = adapter.bluetoothLeScanner
        if (activeScanner == null) {
            updateNotificationText("סריקת Bluetooth LE אינה זמינה")
            if (oneShotMode) finishOneShot(false, "error")
            return
        }
        scanner = activeScanner
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                handleResult(result)
            }
            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach(::handleResult)
            }
            override fun onScanFailed(errorCode: Int) {
                updateNotificationText("סריקת Bluetooth נכשלה (קוד $errorCode)")
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("active", false).apply()
                if (oneShotMode) finishOneShot(false, "error")
            }
        }
        scanCallback = callback
        try {
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .setReportDelay(0)
                .build()
            // Do not filter by advertised service UUID: some Fast Pair devices
            // include FE2C as Service Data without listing it in the UUID list.
            // A service-UUID scan filter silently drops those battery packets.
            activeScanner.startScan(null, settings, callback)
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putBoolean("active", !oneShotMode).apply()
            updateNotificationText(
                if (oneShotMode) "סריקה חד-פעמית פעילה — פתח את מכסה הקופסה"
                else "הסריקה פעילה — פתח את מכסה הקופסה כדי לקבל את שידור הסוללה"
            )
            if (oneShotMode) refreshHandler.postDelayed(oneShotTimeout, ONE_SHOT_TIMEOUT_MS)
            FastPairBatteryWidgetProvider.updateAllWidgets(this)
        } catch (e: SecurityException) {
            scanCallback = null
            updateNotificationText("חסרה הרשאת מכשירים קרובים")
            if (oneShotMode) finishOneShot(false, "error")
        } catch (e: Exception) {
            scanCallback = null
            updateNotificationText("לא ניתן להתחיל מעקב Bluetooth")
            if (oneShotMode) finishOneShot(false, "error")
        }
    }

    private fun getTargetAddresses() {
        try {
            BluetoothAdapter.getDefaultAdapter()?.bondedDevices.orEmpty().forEach { device ->
                val name = device.name.orEmpty()
                if (targetName.containsMatchIn(name)) targetAddresses.add(device.address.uppercase())
            }
        } catch (_: Exception) {}
    }

    private fun handleResult(result: ScanResult) {
        val record = result.scanRecord ?: return
        val data = record.getServiceData(fastPairUuid) ?: return
        val name = try { result.device.name ?: record.deviceName ?: "" }
            catch (_: SecurityException) { record.deviceName ?: "" }
        val address = try { result.device.address.uppercase() } catch (_: Exception) { "" }
        // Parse a valid Fast Pair battery frame first. Some buds rotate their BLE
        // address and omit their local name; allow the sole paired Soundcore target.
        val battery = parseBattery(data) ?: return
        val matchesTarget = targetName.containsMatchIn(name) || address in targetAddresses ||
            targetAddresses.size == 1
        if (!matchesTarget) return
        val old = BatteryStore.load(this)
        val discoveredName = when {
            targetName.containsMatchIn(name) -> name
            else -> old.deviceName.ifBlank { "soundcore P41i" }
        }
        val updated = old.copy(
            deviceName = discoveredName,
            leftPct = battery[0], rightPct = battery[1], casePct = battery[2],
            leftCharging = battery[3] == 1, rightCharging = battery[4] == 1,
            caseCharging = battery[5] == 1
        )
        if (updated != old) {
            BatteryStore.save(this, updated)
            updateNotification(updated)
            lastState = updated
        }
        FastPairBatteryWidgetProvider.updateAllWidgets(this)
        if (oneShotMode) finishOneShot(true, "success")
    }

    // Fast Pair Battery Notification encodes values in L, R, Case order.
    // 0x7F is an unknown component value and is intentionally shown as --%.
    private fun parseBattery(data: ByteArray): IntArray? {
        if (data.size < 5 || (data[0].toInt() and 0xFF) != 0x00) return null
        val headerIndex = data.size - 4
        val header = data[headerIndex].toInt() and 0xFF
        if (((header ushr 4) and 0x0F) != 3) return null
        val type = header and 0x0F
        if (type != 3 && type != 4) return null
        val result = IntArray(6)
        for (i in 0..2) {
            val raw = data[headerIndex + 1 + i].toInt() and 0xFF
            val value = raw and 0x7F
            result[i] = if (value <= 100) value else -1
            result[i + 3] = if ((raw and 0x80) != 0) 1 else 0
        }
        return result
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
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(state))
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

    private fun finishOneShot(success: Boolean, state: String) {
        if (!oneShotMode) return
        oneShotMode = false
        refreshHandler.removeCallbacks(oneShotTimeout)
        refreshHandler.removeCallbacks(scanPulseRunnable)
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString("scan_state", state)
            .putLong("scan_finished_at", System.currentTimeMillis())
            .apply()
        updateNotificationText(
            if (success) "התקבל שידור סוללה חדש"
            else if (state == "error") "סריקת Bluetooth נכשלה"
            else "לא התקבל מידע חדש. נסה לפתוח את מכסה הקופסה"
        )
        FastPairBatteryWidgetProvider.updateAllWidgets(this)
        if (success) {
            refreshHandler.postDelayed({
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("scan_state", "idle").apply()
                FastPairBatteryWidgetProvider.updateAllWidgets(this)
            }, 2_000L)
        }
        stopTracking()
    }

    private fun stopTracking() {
        refreshHandler.removeCallbacks(oneShotTimeout)
        refreshHandler.removeCallbacks(scanPulseRunnable)
        try {
            val cb = scanCallback
            if (cb != null) scanner?.stopScan(cb)
        } catch (_: Exception) {}
        refreshHandler.removeCallbacks(refreshRunnable)
        scanCallback = null
        scanner = null
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("active", false).apply()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        try {
            val cb = scanCallback
            if (cb != null) scanner?.stopScan(cb)
        } catch (_: Exception) {}
        refreshHandler.removeCallbacks(refreshRunnable)
        refreshHandler.removeCallbacks(scanPulseRunnable)
        scanCallback = null
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("active", false).apply()
        super.onDestroy()
    }

    private fun format(value: Int) = if (value in 0..100) "$value%" else "--%"

    companion object {
        const val ACTION_START = "com.yohanan.fastpairwidget.TRACK_START"
        const val ACTION_STOP = "com.yohanan.fastpairwidget.TRACK_STOP"
        const val ACTION_SCAN_ONCE = "com.yohanan.fastpairwidget.SCAN_ONCE"
        private const val PREFS = "live_tracking"
        private const val CHANNEL_ID = "p41i_live_tracking"
        private const val NOTIFICATION_ID = 4171
        private const val REFRESH_INTERVAL_MS = 20_000L
        private const val ONE_SHOT_TIMEOUT_MS = 12_000L
    }
}

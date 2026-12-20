package com.yohanan.fastpairwidget

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid

class BluetoothDiagnostics(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())

    fun scan(onComplete: (String) -> Unit) {
        val scanPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Manifest.permission.BLUETOOTH_SCAN
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        if (context.checkSelfPermission(scanPermission) != PackageManager.PERMISSION_GRANTED ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
        ) {
            onComplete("חסרות הרשאות Bluetooth Scan / Connect. יש לאשר אותן בהגדרות האפליקציה.")
            return
        }

        val adapter = try { BluetoothAdapter.getDefaultAdapter() } catch (_: SecurityException) { null }
        if (adapter == null) {
            onComplete("במכשיר אין מתאם Bluetooth.")
            return
        }
        if (!adapter.isEnabled) {
            onComplete("Bluetooth כבוי. הפעל Bluetooth ונסה שוב.")
            return
        }
        val scanner: BluetoothLeScanner? = try { adapter.bluetoothLeScanner } catch (_: SecurityException) { null }
        if (scanner == null) {
            onComplete("סריקת Bluetooth LE אינה זמינה כרגע.")
            return
        }

        val lines = linkedSetOf<String>()
        val targetName = Regex("soundcore|P41i|A3937", RegexOption.IGNORE_CASE)
        val targetAddresses = mutableSetOf<String>()
        val fastPairUuid = ParcelUuid.fromString("0000fe2c-0000-1000-8000-00805f9b34fb")
        var finished = false
        var callback: ScanCallback? = null
        var timeoutRunnable: Runnable? = null

        try {
            lines.add("מכשירים משויכים:")
            adapter.bondedDevices.orEmpty().forEach { device ->
                val name = try { device.name ?: "ללא שם" } catch (_: SecurityException) { "ללא הרשאה" }
                if (targetName.containsMatchIn(name)) {
                    try { targetAddresses.add(device.address.uppercase()) } catch (_: Exception) {}
                    val uuids = try { device.uuids?.joinToString { it.uuid.toString() } ?: "לא נשמרו UUID" }
                        catch (_: Exception) { "לא ניתן לקרוא UUID" }
                    val type = when (device.type) {
                        1 -> "Classic"
                        2 -> "BLE"
                        3 -> "Dual"
                        else -> "Unknown"
                    }
                    lines.add("$name | סוג: $type | UUID: $uuids")
                }
            }
        } catch (_: SecurityException) {
            lines.add("אין הרשאת Bluetooth CONNECT לקריאת המכשירים המשויכים.")
        }

        fun finish(message: String? = null) {
            if (finished) return
            finished = true
            timeoutRunnable?.let { handler.removeCallbacks(it) }
            callback?.let { try { scanner.stopScan(it) } catch (_: Exception) {} }
            message?.let { lines.add(it) }
            val output = if (lines.size <= 1) {
                "לא נמצאו נתוני P41i בסריקה. ודא שהאוזניות מחוברות, פתח את הקופסה ונסה שוב."
            } else lines.joinToString("\n")
            onComplete(output)
        }

        timeoutRunnable = Runnable { finish("הסריקה הסתיימה לאחר 20 שניות.") }
        val scanCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                if (finished) return
                val record = result.scanRecord ?: return
                val name = try { result.device.name ?: record.deviceName ?: "" }
                    catch (_: SecurityException) { record.deviceName ?: "" }
                val serviceUuids = record.serviceUuids.orEmpty()
                val data = record.getServiceData(fastPairUuid)
                val isFastPair = serviceUuids.contains(fastPairUuid) || data != null
                val address = try { result.device.address.uppercase() } catch (_: Exception) { "" }
                val matchesTarget = targetName.containsMatchIn(name) || address in targetAddresses
                if (!matchesTarget || !isFastPair) return

                val battery = data?.let(FastPairBatteryParser::parse)
                val entry = buildString {
                    append("BLE: ")
                    append(if (name.isBlank()) "שם לא מפורסם" else name)
                    append(" | RSSI: ")
                    append(result.rssi)
                    append(" dBm | כתובת: ")
                    append(address)
                    if (serviceUuids.isNotEmpty()) {
                        append("\n  Service UUIDs: ")
                        append(serviceUuids.joinToString { it.uuid.toString() })
                    }
                    record.serviceData?.forEach { (uuid, bytes) ->
                        append("\n  ServiceData ")
                        append(uuid.uuid)
                        append(": ")
                        append(bytes.toHex())
                    }
                    val manufacturer = record.manufacturerSpecificData
                    for (i in 0 until manufacturer.size()) {
                        append("\n  Manufacturer ")
                        append(manufacturer.keyAt(i))
                        append(": ")
                        append(manufacturer.valueAt(i).toHex())
                    }
                    if (battery != null) {
                        val old = BatteryStore.load(context)
                        val updated = old.copy(
                            deviceName = "soundcore P41i",
                            leftPct = battery.leftPct,
                            rightPct = battery.rightPct,
                            casePct = battery.casePct,
                            leftCharging = battery.leftCharging,
                            rightCharging = battery.rightCharging,
                            caseCharging = battery.caseCharging
                        )
                        if (updated != old) {
                            BatteryStore.save(context, updated)
                            FastPairBatteryWidgetProvider.updateAllWidgets(context)
                        }
                        append("\n  Fast Pair סוללה: שמאל ")
                        append(if (battery.leftPct in 0..100) "${battery.leftPct}%" else "--%")
                        append(" | ימין ")
                        append(if (battery.rightPct in 0..100) "${battery.rightPct}%" else "--%")
                        append(" | קופסה ")
                        append(if (battery.casePct in 0..100) "${battery.casePct}%" else "--%")
                    }
                }
                lines.add(entry)
                if (lines.size >= 14) finish("הסריקה הסתיימה לאחר איסוף מספיק תוצאות.")
            }

            override fun onScanFailed(errorCode: Int) {
                finish("סריקת BLE נכשלה. קוד שגיאה: $errorCode")
            }
        }
        callback = scanCallback

        try {
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner.startScan(null, settings, scanCallback)
            if (!finished) {
                lines.add("סריקת BLE פעילה למשך 20 שניות…")
                handler.postDelayed(timeoutRunnable, 20_000L)
            }
        } catch (e: SecurityException) {
            finish("Android חסם את הסריקה: חסרה הרשאת Nearby devices / Bluetooth Scan.")
        } catch (e: Exception) {
            finish("לא ניתן להתחיל סריקה: ${e.javaClass.simpleName}: ${e.message ?: "לא ידוע"}")
        }
    }

    private fun ByteArray.toHex(): String =
        take(64).joinToString(" ") { "%02X".format(it) } + if (size > 64) " …" else ""
}

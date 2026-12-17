package com.yohanan.fastpairwidget

import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid

class BluetoothDiagnostics(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())

    fun scan(onComplete: (String) -> Unit) {
        val adapter = BluetoothAdapter.getDefaultAdapter()
        if (adapter == null) {
            onComplete("במכשיר אין מתאם Bluetooth.")
            return
        }
        if (!adapter.isEnabled) {
            onComplete("Bluetooth כבוי. הפעל Bluetooth ונסה שוב.")
            return
        }
        val scanner: BluetoothLeScanner? = adapter.bluetoothLeScanner
        if (scanner == null) {
            onComplete("סריקת Bluetooth LE אינה זמינה כרגע.")
            return
        }

        val lines = linkedSetOf<String>()
        val targetName = Regex("soundcore|P41i|A3937", RegexOption.IGNORE_CASE)
        val fastPairUuid = ParcelUuid.fromString("0000fe2c-0000-1000-8000-00805f9b34fb")
        var finished = false

        try {
            lines.add("מכשירים משויכים:")
            adapter.bondedDevices.orEmpty().forEach { device ->
                val name = try { device.name ?: "ללא שם" } catch (_: SecurityException) { "ללא הרשאה" }
                if (targetName.containsMatchIn(name)) {
                    val uuids = try {
                        device.uuids?.joinToString { it.uuid.toString() } ?: "לא נשמרו UUID"
                    } catch (_: Exception) { "לא ניתן לקרוא UUID" }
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

        lateinit var callback: ScanCallback
        fun finish(message: String? = null) {
            if (finished) return
            finished = true
            try { scanner.stopScan(callback) } catch (_: Exception) {}
            message?.let { lines.add(it) }
            val output = if (lines.size <= 1) {
                "לא נמצאו נתוני P41i בסריקה. ודא שהאוזניות מחוברות, פתח את הקופסה ונסה שוב."
            } else lines.joinToString("\n")
            onComplete(output)
        }

        callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val record = result.scanRecord ?: return
                val name = try {
                    result.device.name ?: record.deviceName ?: ""
                } catch (_: SecurityException) {
                    record.deviceName ?: ""
                }
                val serviceUuids = record.serviceUuids.orEmpty()
                val isFastPair = serviceUuids.contains(fastPairUuid) ||
                    record.getServiceData(fastPairUuid) != null
                if (!targetName.containsMatchIn(name) && !isFastPair) return

                val entry = buildString {
                    append("BLE: ")
                    append(if (name.isBlank()) "שם לא מפורסם" else name)
                    append(" | RSSI: ")
                    append(result.rssi)
                    append(" dBm")
                    if (serviceUuids.isNotEmpty()) {
                        append("\n  Service UUIDs: ")
                        append(serviceUuids.joinToString { it.uuid.toString() })
                    }
                    record.serviceData?.forEach { (uuid, data) ->
                        append("\n  ServiceData ")
                        append(uuid.uuid)
                        append(": ")
                        append(data.toHex())
                    }
                    val manufacturer = record.manufacturerSpecificData
                    for (i in 0 until manufacturer.size()) {
                        append("\n  Manufacturer ")
                        append(manufacturer.keyAt(i))
                        append(": ")
                        append(manufacturer.valueAt(i).toHex())
                    }
                }
                lines.add(entry)
                if (lines.size >= 14) finish("הסריקה הסתיימה לאחר איסוף מספיק תוצאות.")
            }

            override fun onScanFailed(errorCode: Int) {
                finish("סריקת BLE נכשלה. קוד שגיאה: $errorCode")
            }
        }

        try {
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner.startScan(null, settings, callback)
            lines.add("סריקת BLE פעילה למשך 20 שניות…")
            handler.postDelayed({ finish("הסריקה הסתיימה לאחר 20 שניות.") }, 20_000L)
        } catch (e: SecurityException) {
            finish("Android חסם את הסריקה: חסרה הרשאת Nearby devices / Bluetooth Scan.")
        } catch (e: Exception) {
            finish("לא ניתן להתחיל סריקה: ${e.javaClass.simpleName}: ${e.message ?: "לא ידוע"}")
        }
    }

    private fun ByteArray.toHex(): String =
        take(64).joinToString(" ") { "%02X".format(it) } + if (size > 64) " …" else ""
}

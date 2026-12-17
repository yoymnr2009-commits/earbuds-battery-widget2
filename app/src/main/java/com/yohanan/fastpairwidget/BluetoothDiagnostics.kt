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
        val targetAddresses = mutableSetOf<String>()
        val fastPairUuid = ParcelUuid.fromString("0000fe2c-0000-1000-8000-00805f9b34fb")
        var finished = false

        try {
            lines.add("מכשירים משויכים:")
            adapter.bondedDevices.orEmpty().forEach { device ->
                val name = try { device.name ?: "ללא שם" } catch (_: SecurityException) { "ללא הרשאה" }
                if (targetName.containsMatchIn(name)) {
                    try { targetAddresses.add(device.address.uppercase()) } catch (_: Exception) {}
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
                val address = try { result.device.address.uppercase() } catch (_: Exception) { "" }
                val matchesTarget = targetName.containsMatchIn(name) || address in targetAddresses
                // Never accept an arbitrary Fast Pair advertisement: it must match the paired P41i.
                if (!matchesTarget || !isFastPair) return

                val entry = buildString {
                    append("BLE: ")
                    append(if (name.isBlank()) "שם לא מפורסם" else name)
                    append(" | RSSI: ")
                    append(result.rssi)
                    append(" dBm | כתובת: ")
                    append(address)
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
                        if (uuid == fastPairUuid) {
                            val battery = parseFastPairBattery(data)
                            if (battery != null) {
                                val old = BatteryStore.load(context)
                                val updated = old.copy(
                                    deviceName = "soundcore P41i",
                                    leftPct = battery.leftPct, rightPct = battery.rightPct,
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

    private data class FastPairBattery(
        val leftPct: Int, val rightPct: Int, val casePct: Int,
        val leftCharging: Boolean, val rightCharging: Boolean, val caseCharging: Boolean
    )

    // Fast Pair Battery Notification: after Account Key Data and Salt,
    // a 0x3? / 0x4? field contains L, R, Case values in that exact order.
    private fun parseFastPairBattery(data: ByteArray): FastPairBattery? {
        if (data.size < 5 || (data[0].toInt() and 0xFF) != 0x00) return null
        var offset = 1
        while (offset < data.size) {
            val field = data[offset++].toInt() and 0xFF
            val length = (field ushr 4) and 0x0F
            val type = field and 0x0F
            if (length == 0 || offset + length > data.size) return null
            // The Fast Pair specification defines exactly three positions: left, right, case.
            // Accept only a complete 3-byte battery field; partial fields are ambiguous. 
            if ((type == 0x3 || type == 0x4) && length == 3) {
                fun level(index: Int): Int {
                    if (index >= length) return -1
                    val raw = data[offset + index].toInt() and 0xFF
                    val value = raw and 0x7F
                    return if (value in 0..100) value else -1
                }
                fun charging(index: Int): Boolean =
                    index < length && (data[offset + index].toInt() and 0x80) != 0
                return FastPairBattery(
                    leftPct = level(0), rightPct = level(1), casePct = level(2),
                    leftCharging = charging(0), rightCharging = charging(1), caseCharging = charging(2)
                )
            }
            offset += length
        }
        return null
    }

    private fun ByteArray.toHex(): String =
        take(64).joinToString(" ") { "%02X".format(it) } + if (size > 64) " …" else ""
}

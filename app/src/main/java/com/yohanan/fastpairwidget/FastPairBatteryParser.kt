package com.yohanan.fastpairwidget

/**
 * Shared decoder for the Fast Pair Battery Notification field used by P41i.
 * The final four bytes are the battery header followed by L, R and case values.
 */
internal object FastPairBatteryParser {
    data class Battery(
        val leftPct: Int,
        val rightPct: Int,
        val casePct: Int,
        val leftCharging: Boolean,
        val rightCharging: Boolean,
        val caseCharging: Boolean
    )

    fun parse(data: ByteArray): Battery? {
        if (data.size < 5 || (data[0].toInt() and 0xFF) != 0x00) return null
        val headerIndex = data.size - 4
        val header = data[headerIndex].toInt() and 0xFF
        val count = (header ushr 4) and 0x0F
        val type = header and 0x0F
        if (count != 3 || (type != 0x3 && type != 0x4)) return null

        fun value(index: Int): Int {
            val raw = data[headerIndex + 1 + index].toInt() and 0xFF
            val percent = raw and 0x7F
            return if (percent in 0..100) percent else -1
        }
        fun charging(index: Int): Boolean =
            ((data[headerIndex + 1 + index].toInt() and 0xFF) and 0x80) != 0

        return Battery(
            leftPct = value(0),
            rightPct = value(1),
            casePct = value(2),
            leftCharging = charging(0),
            rightCharging = charging(1),
            caseCharging = charging(2)
        )
    }
}

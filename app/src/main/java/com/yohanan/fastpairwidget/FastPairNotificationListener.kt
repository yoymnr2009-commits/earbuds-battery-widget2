package com.yohanan.fastpairwidget

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.widget.RemoteViews

class FastPairNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() { super.onListenerConnected(); scanActiveNotifications() }
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn?.packageName == GMS_PACKAGE) processNotification(sbn)
    }
    fun scanActiveNotifications() {
        try { activeNotifications?.forEach { if (it.packageName == GMS_PACKAGE) processNotification(it) } } catch (_: Exception) {}
    }

    private data class LabelAt(val position: Int, val value: String)
    private val labelRegex = Regex(
        """(?<![A-Za-z])(?:charging\s+case|right|left|case)(?![A-Za-z])|ימין|שמאל|נרתיק""",
        RegexOption.IGNORE_CASE
    )

    private fun processNotification(sbn: StatusBarNotification) {
        val notification = sbn.notification ?: return
        val texts = mutableListOf<String>()
        notification.extras?.let { extras ->
            listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT, Notification.EXTRA_SUB_TEXT)
                .forEach { key -> extras.getCharSequence(key)?.toString()?.let(texts::add) }
        }
        listOf(notification.bigContentView, notification.contentView).forEach { rv ->
            if (rv != null) texts.addAll(extractTextsFromRemoteViews(rv))
        }
        val joined = texts.joinToString(" | ")
        if (!listOf("soundcore", "נרתיק", "שמאל", "ימין", "right", "left", "charging case")
                .any { joined.contains(it, ignoreCase = true) }) return

        notification.contentIntent?.let { BatteryStore.deviceDetailsIntent = it }
        val prev = BatteryStore.load(this)
        val deviceName = texts.firstOrNull { it.contains("soundcore", true) }?.trim() ?: prev.deviceName
        val pctRegex = Regex("""(\d{1,3})\s*%""")
        val right = extractLabeledPercent(texts, "right", pctRegex)
        val case = extractLabeledPercent(texts, "case", pctRegex)
        val left = extractLabeledPercent(texts, "left", pctRegex)

        val updated = BatteryState(
            deviceName = deviceName,
            rightPct = right ?: if (hasLabel(texts, "right")) -1 else prev.rightPct,
            casePct = case ?: if (hasLabel(texts, "case")) -1 else prev.casePct,
            leftPct = left ?: if (hasLabel(texts, "left")) -1 else prev.leftPct,
            rightCharging = hasChargingHint(texts, listOf("ימין", "right")),
            caseCharging = hasChargingHint(texts, listOf("נרתיק", "case")),
            leftCharging = hasChargingHint(texts, listOf("שמאל", "left")),
            updatedAt = BatteryStore.nowTime()
        )
        BatteryStore.save(this, updated)
        FastPairBatteryWidgetProvider.updateAllWidgets(this)
    }

    private fun labels(texts: List<String>): List<LabelAt> =
        labelRegex.findAll(texts.joinToString("\n")).map { m ->
            val v = when (m.value.lowercase()) {
                "right", "ימין" -> "right"
                "left", "שמאל" -> "left"
                else -> "case"
            }
            LabelAt(m.range.first, v)
        }.toList()

    private fun hasLabel(texts: List<String>, wanted: String) = labels(texts).any { it.value == wanted }

    private fun extractLabeledPercent(texts: List<String>, wanted: String, pctRegex: Regex): Int? {
        val combined = texts.joinToString("\n")
        val foundLabels = labels(texts)
        if (foundLabels.isEmpty()) return null
        for (p in pctRegex.findAll(combined)) {
            val nearest = foundLabels.minByOrNull { kotlin.math.abs(it.position - p.range.first) } ?: continue
            if (nearest.value == wanted && kotlin.math.abs(nearest.position - p.range.first) <= 80) {
                val value = p.groupValues[1].toIntOrNull()
                if (value != null && value in 0..100) return value
            }
        }
        return null
    }

    private fun hasChargingHint(texts: List<String>, labels: List<String>): Boolean =
        texts.any { raw -> labels.any { raw.contains(it, true) } &&
            (raw.contains("נטען") || raw.contains("charging", true)) }

    private fun extractTextsFromRemoteViews(remoteViews: RemoteViews): List<String> {
        val result = mutableListOf<String>()
        try {
            val field = RemoteViews::class.java.declaredFields.firstOrNull { it.name == "mActions" || it.name == "actions" } ?: return result
            field.isAccessible = true
            val actions = field.get(remoteViews) as? Iterable<*> ?: return result
            for (action in actions) {
                if (action == null) continue
                val cls = action.javaClass
                val method = cls.declaredFields.firstOrNull { it.name == "mMethodName" || it.name == "methodName" } ?: continue
                val value = cls.declaredFields.firstOrNull { it.name == "mValue" || it.name == "value" } ?: continue
                method.isAccessible = true; value.isAccessible = true
                val methodName = method.get(action) as? String ?: continue
                if (methodName == "setText" || methodName == "setContentDescription") {
                    val str = (value.get(action) as? CharSequence)?.toString()?.trim()
                    if (!str.isNullOrEmpty()) result.add(str)
                }
            }
        } catch (_: Exception) {}
        return result
    }

    companion object { private const val GMS_PACKAGE = "com.google.android.gms" }
}

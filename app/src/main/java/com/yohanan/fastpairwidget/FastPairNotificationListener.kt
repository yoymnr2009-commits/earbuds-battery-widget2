package com.yohanan.fastpairwidget

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.widget.RemoteViews

class FastPairNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        scanActiveNotifications()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn?.packageName == GMS_PACKAGE) processNotification(sbn)
    }

    fun scanActiveNotifications() {
        try {
            activeNotifications?.forEach {
                if (it.packageName == GMS_PACKAGE) processNotification(it)
            }
        } catch (_: Exception) {}
    }

    private data class LabelAt(val position: Int, val value: String)

    // Include common English and Hebrew names for the charging case. Match longer
    // phrases first so "charging case" is treated as one component label.
    private val labelRegex = Regex(
        """(?<![A-Za-z])(?:charging\s+case|battery\s+case|right|left|case|cradle|box)(?![A-Za-z])|נרתיק\s*טעינה|נרתיק|קופסה|ימין|שמאל""",
        RegexOption.IGNORE_CASE
    )

    private fun processNotification(sbn: StatusBarNotification) {
        val notification = sbn.notification ?: return
        val texts = mutableListOf<String>()
        notification.extras?.let { extras ->
            listOf(
                Notification.EXTRA_TITLE,
                Notification.EXTRA_TEXT,
                Notification.EXTRA_BIG_TEXT,
                Notification.EXTRA_SUB_TEXT
            ).forEach { key ->
                extras.getCharSequence(key)?.toString()?.let(texts::add)
            }
        }
        listOf(notification.bigContentView, notification.contentView).forEach { rv ->
            if (rv != null) texts.addAll(extractTextsFromRemoteViews(rv))
        }

        val joined = texts.joinToString(" | ")
        if (!listOf("soundcore", "נרתיק", "קופסה", "שמאל", "ימין", "right", "left",
                "case", "cradle", "box").any { joined.contains(it, ignoreCase = true) }) return

        notification.contentIntent?.let { BatteryStore.deviceDetailsIntent = it }
        val previous = BatteryStore.load(this)
        val deviceName = texts.firstOrNull { it.contains("soundcore", true) }?.trim()
            ?: previous.deviceName
        val percentRegex = Regex("""(\d{1,3})\s*%""")

        val right = extractLabeledPercent(texts, "right", percentRegex)
        val case = extractLabeledPercent(texts, "case", percentRegex)
        val left = extractLabeledPercent(texts, "left", percentRegex)

        val updated = BatteryState(
            deviceName = deviceName,
            rightPct = right ?: if (hasLabel(texts, "right")) -1 else previous.rightPct,
            casePct = case ?: if (hasLabel(texts, "case")) -1 else previous.casePct,
            leftPct = left ?: if (hasLabel(texts, "left")) -1 else previous.leftPct,
            rightCharging = hasChargingHint(texts, listOf("ימין", "right")),
            caseCharging = hasChargingHint(texts, listOf("נרתיק", "קופסה", "case", "cradle", "box")),
            leftCharging = hasChargingHint(texts, listOf("שמאל", "left"))
        )
        BatteryStore.save(this, updated)
        FastPairBatteryWidgetProvider.updateAllWidgets(this)
    }

    private fun normalizeLabel(raw: String): String {
        val value = raw.lowercase()
        return when {
            value == "right" || value == "ימין" -> "right"
            value == "left" || value == "שמאל" -> "left"
            else -> "case"
        }
    }

    private fun labels(texts: List<String>): List<LabelAt> =
        labelRegex.findAll(texts.joinToString("\n")).map { match ->
            LabelAt(match.range.first, normalizeLabel(match.value))
        }.toList()

    private fun hasLabel(texts: List<String>, wanted: String) =
        labels(texts).any { it.value == wanted }

    private fun extractLabeledPercent(
        texts: List<String>,
        wanted: String,
        percentRegex: Regex
    ): Int? {
        val combined = texts.joinToString("\n")
        val foundLabels = labels(texts)
        if (foundLabels.isEmpty()) return null

        // Associate each percentage with the closest component label, regardless
        // of whether the notification writes "case 80%" or "80% case".
        for (percent in percentRegex.findAll(combined)) {
            val nearest = foundLabels.minByOrNull {
                kotlin.math.abs(it.position - percent.range.first)
            } ?: continue
            if (nearest.value == wanted &&
                kotlin.math.abs(nearest.position - percent.range.first) <= 100
            ) {
                val value = percent.groupValues[1].toIntOrNull()
                if (value != null && value in 0..100) return value
            }
        }
        return null
    }

    private fun hasChargingHint(texts: List<String>, labels: List<String>): Boolean =
        texts.any { raw ->
            labels.any { raw.contains(it, true) } &&
                (raw.contains("נטען") || raw.contains("charging", true))
        }

    private fun extractTextsFromRemoteViews(remoteViews: RemoteViews): List<String> {
        val result = mutableListOf<String>()
        try {
            val field = RemoteViews::class.java.declaredFields.firstOrNull {
                it.name == "mActions" || it.name == "actions"
            } ?: return result
            field.isAccessible = true
            val actions = field.get(remoteViews) as? Iterable<*> ?: return result
            for (action in actions) {
                if (action == null) continue
                val actionClass = action.javaClass
                val methodField = actionClass.declaredFields.firstOrNull {
                    it.name == "mMethodName" || it.name == "methodName"
                } ?: continue
                val valueField = actionClass.declaredFields.firstOrNull {
                    it.name == "mValue" || it.name == "value"
                } ?: continue
                methodField.isAccessible = true
                valueField.isAccessible = true
                val methodName = methodField.get(action) as? String ?: continue
                if (methodName == "setText" || methodName == "setContentDescription") {
                    val value = (valueField.get(action) as? CharSequence)?.toString()?.trim()
                    if (!value.isNullOrEmpty()) result.add(value)
                }
            }
        } catch (_: Exception) {}
        return result
    }

    companion object {
        private const val GMS_PACKAGE = "com.google.android.gms"
    }
}

package com.yohanan.fastpairwidget

import android.app.Notification
import android.os.Bundle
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

    private val labelRegex = Regex(
        """(?<![A-Za-z])(?:charging\\s+case|battery\\s+case|right|left|case|cradle|box)(?![A-Za-z])|נרתיק\\s*טעינה|נרתיק|קופסה|ימין|שמאל""",
        RegexOption.IGNORE_CASE
    )
    private val percentRegex = Regex("""(\\d{1,3})\\s*%""")

    private fun processNotification(sbn: StatusBarNotification) {
        val notification = sbn.notification ?: return
        val texts = collectNotificationText(notification)

        // Google Play services posts many unrelated notifications. Only retain
        // the click action for notifications that look like Fast Pair / earbuds.
        val joined = texts.joinToString(" | ")
        val relevant = listOf(
            "soundcore", "fast pair", "earbud", "headphone", "bluetooth",
            "charging case", "battery case", "right", "left", "נרתיק",
            "קופסה", "ימין", "שמאל"
        ).any { joined.contains(it, ignoreCase = true) }
        if (!relevant) return

        // Keep the original Google notification PendingIntent before attempting
        // to parse battery data. Previously the parser's early-return could
        // prevent the widget from ever learning the device-details action.
        val detailsAction = notification.contentIntent\n            ?: notification.actions?.firstOrNull { it.actionIntent != null }?.actionIntent\n        detailsAction?.let { BatteryStore.deviceDetailsIntent = it }

        val previous = BatteryStore.load(this)
        val deviceName = texts.firstOrNull { it.contains("soundcore", true) }
            ?.trim()?.take(80) ?: previous.deviceName

        val right = extractLabeledPercent(texts, "right")
        val case = extractLabeledPercent(texts, "case")
        val left = extractLabeledPercent(texts, "left")

        // A notification with the device name but no exposed battery labels is
        // still useful for the click-through action; do not overwrite good data.
        if (right == null && case == null && left == null) {
            FastPairBatteryWidgetProvider.updateAllWidgets(this)
            return
        }

        val updated = BatteryState(
            deviceName = deviceName,
            rightPct = right ?: previous.rightPct,
            casePct = case ?: previous.casePct,
            leftPct = left ?: previous.leftPct,
            rightCharging = hasChargingHint(texts, listOf("ימין", "right")),
            caseCharging = hasChargingHint(texts, listOf("נרתיק", "קופסה", "case", "cradle", "box")),
            leftCharging = hasChargingHint(texts, listOf("שמאל", "left"))
        )
        BatteryStore.save(this, updated)
        FastPairBatteryWidgetProvider.updateAllWidgets(this)
    }

    private fun collectNotificationText(notification: Notification): List<String> {
        val result = mutableListOf<String>()
        val extras = notification.extras
        if (extras != null) {
            // Read all public textual extras, not just title/text. Fast Pair has
            // used textLines and custom extras on different Play services builds.
            try {
                for (key in extras.keySet()) {
                    appendBundleValue(result, key, extras.get(key), 0)
                }
            } catch (_: Exception) {}
            try {
                extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                    ?.forEach { it?.toString()?.takeIf(String::isNotBlank)?.let(result::add) }
            } catch (_: Exception) {}
        }

        // RemoteViews inspection is best-effort only. Android may block access
        // to hidden RemoteViews internals, so it must never be the sole source.
        listOf(notification.bigContentView, notification.contentView).forEach { rv ->
            if (rv != null) result.addAll(extractTextsFromRemoteViews(rv))
        }
        return result.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    private fun appendBundleValue(out: MutableList<String>, key: String, value: Any?, depth: Int) {
        if (value == null || depth > 3) return
        when (value) {
            is CharSequence -> out.add("$key: $value")
            is String -> out.add("$key: $value")
            is Bundle -> for (child in value.keySet()) {
                appendBundleValue(out, "$key $child", value.get(child), depth + 1)
            }
            is Array<*> -> value.forEach { appendBundleValue(out, key, it, depth + 1) }
            is Iterable<*> -> value.forEach { appendBundleValue(out, key, it, depth + 1) }
            is Number -> {
                val keyText = key.lowercase()
                if (value.toInt() in 0..100 &&
                    listOf("battery", "percent", "level", "right", "left", "case").any { keyText.contains(it) }
                ) out.add("$key: ${value.toInt()}%")
            }
        }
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
        labelRegex.findAll(texts.joinToString("\\n")).map { match ->
            LabelAt(match.range.first, normalizeLabel(match.value))
        }.toList()

    private fun extractLabeledPercent(texts: List<String>, wanted: String): Int? {
        val combined = texts.joinToString("\\n")
        val foundLabels = labels(texts)
        if (foundLabels.isEmpty()) return null

        // Associate each percentage with the closest component label, regardless
        // of whether the text says "right 80%" or "80% right".
        for (percent in percentRegex.findAll(combined)) {
            val nearest = foundLabels.minByOrNull {
                kotlin.math.abs(it.position - percent.range.first)
            } ?: continue
            if (nearest.value == wanted &&
                kotlin.math.abs(nearest.position - percent.range.first) <= 120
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

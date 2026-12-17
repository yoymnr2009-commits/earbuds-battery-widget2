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

    private data class ParsedBatteries(
        val right: Int? = null,
        val case: Int? = null,
        val left: Int? = null
    ) {
        fun any() = right != null || case != null || left != null
    }

    private data class LabelAt(val position: Int, val value: String)
    private data class PercentAt(val position: Int, val value: Int)

    private val labelRegex = Regex(
        """(?<![A-Za-z])(?:charging\s+case|battery\s+case|right(?:\s+earbud)?|left(?:\s+earbud)?|case|cradle|box)(?![A-Za-z])|נרתיק\s*טעינה|נרתיק|קופסה|אוזניה\s*ימנית|אוזנייה\s*ימנית|אוזניה\s*שמאלית|אוזנייה\s*שמאלית|ימין|שמאל""",
        RegexOption.IGNORE_CASE
    )
    private val percentRegex = Regex("""(?<!\d)(\d{1,3})\s*%(?!\d)""")

    private fun processNotification(sbn: StatusBarNotification) {
        val notification = sbn.notification ?: return
        val extrasTexts = collectExtrasText(notification)
        val extrasParsed = parseBatteryValues(extrasTexts)
        val remoteTexts = if (
            extrasParsed.right == null || extrasParsed.case == null || extrasParsed.left == null
        ) collectRemoteViewsText(notification) else emptyList()
        val remoteParsed = parseBatteryValues(remoteTexts)
        val texts = extrasTexts + remoteTexts
        val joined = texts.joinToString(" | ")

        val relevant = listOf(
            "soundcore", "fast pair", "earbud", "headphone", "bluetooth",
            "charging case", "battery case", "right", "left", "נרתיק",
            "קופסה", "ימין", "שמאל", "אוזניה", "אוזנייה"
        ).any { joined.contains(it, ignoreCase = true) }
        if (!relevant) return

        // Keep Google's original notification action independently of parsing.
        val detailsAction = notification.contentIntent
            ?: notification.actions?.firstOrNull { it.actionIntent != null }?.actionIntent
        detailsAction?.let { BatteryStore.deviceDetailsIntent = it }

        val previous = BatteryStore.load(this)
        val deviceName = texts.firstOrNull { it.contains("soundcore", true) }
            ?.trim()?.take(80) ?: previous.deviceName

        val parsed = ParsedBatteries(
            right = extrasParsed.right ?: remoteParsed.right,
            case = extrasParsed.case ?: remoteParsed.case,
            left = extrasParsed.left ?: remoteParsed.left
        )
        if (!parsed.any()) {
            FastPairBatteryWidgetProvider.updateAllWidgets(this)
            return
        }

        val updated = BatteryState(
            deviceName = deviceName,
            rightPct = parsed.right ?: previous.rightPct,
            casePct = parsed.case ?: previous.casePct,
            leftPct = parsed.left ?: previous.leftPct,
            rightCharging = hasChargingHint(texts, listOf("ימין", "right")),
            caseCharging = hasChargingHint(texts, listOf("נרתיק", "קופסה", "case", "cradle", "box")),
            leftCharging = hasChargingHint(texts, listOf("שמאל", "left"))
        )
        BatteryStore.save(this, updated)
        FastPairBatteryWidgetProvider.updateAllWidgets(this)
    }

    private fun collectExtrasText(notification: Notification): List<String> {
        val result = mutableListOf<String>()
        val extras = notification.extras ?: return result
        try {
            for (key in extras.keySet()) {
                appendBundleValue(result, key, extras.get(key), 0)
            }
            extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { line ->
                if (!line.isNullOrBlank()) result.add(line.toString())
            }
        } catch (_: Exception) {}
        return result.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    private fun collectRemoteViewsText(notification: Notification): List<String> {
        val result = mutableListOf<String>()
        listOf(notification.bigContentView, notification.contentView).forEach { rv ->
            if (rv != null) result.addAll(extractTextsFromRemoteViews(rv))
        }
        return result.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    private fun appendBundleValue(out: MutableList<String>, key: String, value: Any?, depth: Int) {
        if (value == null || depth > 3) return
        when (value) {
            is CharSequence -> out.add(key + ": " + value)
            is Bundle -> for (child in value.keySet()) {
                appendBundleValue(out, key + " " + child, value.get(child), depth + 1)
            }
            is Array<*> -> value.forEach { appendBundleValue(out, key, it, depth + 1) }
            is Iterable<*> -> value.forEach { appendBundleValue(out, key, it, depth + 1) }
            is Number -> {
                val keyText = key.lowercase()
                if (value.toInt() in 0..100 &&
                    listOf("battery", "percent", "level", "right", "left", "case").any { keyText.contains(it) }
                ) out.add(key + ": " + value.toInt() + "%")
            }
        }
    }

    private fun normalizeLabel(raw: String): String {
        val value = raw.lowercase().replace(" ", "")
        return when {
            value == "right" || value == "rightearbud" ||
                value == "ימין" || value.contains("ימנית") -> "right"
            value == "left" || value == "leftearbud" ||
                value == "שמאל" || value.contains("שמאלית") -> "left"
            else -> "case"
        }
    }

    private fun parseBatteryValues(texts: List<String>): ParsedBatteries {
        val values = mutableMapOf<String, Int>()
        val usedLabelPositions = mutableSetOf<Pair<Int, Int>>()

        // Parse each notification text field independently. Never let a label
        // from one field claim a percentage from another field.
        texts.forEachIndexed { fieldIndex, raw ->
            val labels = labelRegex.findAll(raw).map {
                LabelAt(it.range.first, normalizeLabel(it.value))
            }.toList()
            val percentages = percentRegex.findAll(raw).mapNotNull { match ->
                val number = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                if (number !in 0..100) return@mapNotNull null
                PercentAt(match.range.first, number)
            }.toList()

            if (labels.isEmpty() || percentages.isEmpty()) return@forEachIndexed

            // Assign each percentage to the closest label in this same field,
            // with one-to-one matching so duplicate labels cannot steal values.
            percentages.forEach { pct ->
                val candidate = labels
                    .filter { label ->
                        kotlin.math.abs(label.position - pct.position) <= 48 &&
                            (fieldIndex to label.position) !in usedLabelPositions
                    }
                    .minByOrNull { label -> kotlin.math.abs(label.position - pct.position) }
                    ?: return@forEach
                if (candidate.value !in values) {
                    values[candidate.value] = pct.value
                    usedLabelPositions.add(fieldIndex to candidate.position)
                }
            }
        }

        // Structured Android extras often expose component identity in the key
        // itself (for example battery_left=82). Honor those explicit keys only
        // when no textual value for that component was found.
        texts.forEach { raw ->
            val key = raw.substringBefore(':', "").lowercase()
            val value = percentRegex.find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: return@forEach
            if (value !in 0..100) return@forEach
            val component = when {
                key.contains("right") -> "right"
                key.contains("left") -> "left"
                key.contains("case") || key.contains("cradle") -> "case"
                else -> null
            } ?: return@forEach
            if (component !in values) values[component] = value
        }

        return ParsedBatteries(
            right = values["right"],
            case = values["case"],
            left = values["left"]
        )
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

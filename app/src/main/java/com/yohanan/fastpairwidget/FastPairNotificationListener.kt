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
        if (sbn == null) return
        if (sbn.packageName == GMS_PACKAGE) {
            processNotification(sbn)
        }
    }

    fun scanActiveNotifications() {
        try {
            activeNotifications?.forEach { sbn ->
                if (sbn.packageName == GMS_PACKAGE) {
                    processNotification(sbn)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun processNotification(sbn: StatusBarNotification) {
        val notification = sbn.notification ?: return
        val texts = mutableListOf<String>()

        // 1. קריאת טקסטים רגילים מ-extras
        val extras = notification.extras
        if (extras != null) {
            listOf(
                Notification.EXTRA_TITLE,
                Notification.EXTRA_TEXT,
                Notification.EXTRA_BIG_TEXT,
                Notification.EXTRA_SUB_TEXT
            ).forEach { key ->
                extras.getCharSequence(key)?.toString()?.let { texts.add(it) }
            }
        }

        // 2. קריאת טקסטים מתוך RemoteViews מותאמים (הכרטיס של הטבעות)
        listOf(notification.bigContentView, notification.contentView).forEach { rv ->
            if (rv != null) {
                texts.addAll(extractTextsFromRemoteViews(rv))
            }
        }

        val joined = texts.joinToString(" | ")
        val looksLikeEarbuds = joined.contains("soundcore", ignoreCase = true) ||
            joined.contains("נרתיק", ignoreCase = true) ||
            joined.contains("שמאל", ignoreCase = true) ||
            joined.contains("ימין", ignoreCase = true)

        if (!looksLikeEarbuds) return

        // שומרים את ה-PendingIntent של התראת Google כדי לפתוח ישירות את מסך "פרטי המכשיר"
        notification.contentIntent?.let {
            BatteryStore.deviceDetailsIntent = it
        }

        val prev = BatteryStore.load(this)
        val deviceName = texts.firstOrNull {
            it.contains("soundcore", ignoreCase = true)
        }?.trim() ?: prev.deviceName

        val pctRegex = Regex("""(\d{1,3})\s*%""")
        val rightPct = extractLabeledPercent(texts, listOf("ימין", "right"), pctRegex) ?: prev.rightPct
        val casePct = extractLabeledPercent(texts, listOf("נרתיק", "case"), pctRegex) ?: prev.casePct
        val leftPct = extractLabeledPercent(texts, listOf("שמאל", "left"), pctRegex) ?: prev.leftPct

        // זיהוי גס של טעינה לפי טקסט תיאור/נגישות אם קיים בהתראה
        val rightCharging = hasChargingHint(texts, listOf("ימין", "right"))
        val caseCharging = hasChargingHint(texts, listOf("נרתיק", "case"))
        val leftCharging = hasChargingHint(texts, listOf("שמאל", "left"))

        val updated = BatteryState(
            deviceName = deviceName,
            rightPct = rightPct,
            casePct = casePct,
            leftPct = leftPct,
            rightCharging = rightCharging,
            caseCharging = caseCharging,
            leftCharging = leftCharging,
            updatedAt = BatteryStore.nowTime()
        )
        BatteryStore.save(this, updated)
        FastPairBatteryWidgetProvider.updateAllWidgets(this)
    }

    private fun extractLabeledPercent(
        texts: List<String>,
        labels: List<String>,
        pctRegex: Regex
    ): Int? {
        for (i in texts.indices) {
            val t = texts[i].lowercase()
            if (labels.any { t.contains(it.lowercase()) }) {
                pctRegex.find(texts[i])?.groupValues?.get(1)?.toIntOrNull()?.let {
                    if (it in 0..100) return it
                }
                if (i + 1 < texts.size) {
                    pctRegex.find(texts[i + 1])?.groupValues?.get(1)?.toIntOrNull()?.let {
                        if (it in 0..100) return it
                    }
                }
            }
        }
        return null
    }

    private fun hasChargingHint(texts: List<String>, labels: List<String>): Boolean {
        return texts.any { raw ->
            val lower = raw.lowercase()
            labels.any { lower.contains(it.lowercase()) } &&
                (lower.contains("נטען") || lower.contains("charging"))
        }
    }

    private fun extractTextsFromRemoteViews(remoteViews: RemoteViews): List<String> {
        val result = mutableListOf<String>()
        try {
            val actionsField = RemoteViews::class.java.declaredFields.firstOrNull {
                it.name == "mActions" || it.name == "actions"
            } ?: return result
            actionsField.isAccessible = true
            val actions = actionsField.get(remoteViews) as? Iterable<*> ?: return result
            for (action in actions) {
                if (action == null) continue
                val cls = action.javaClass
                val methodField = cls.declaredFields.firstOrNull {
                    it.name == "mMethodName" || it.name == "methodName"
                } ?: continue
                val valueField = cls.declaredFields.firstOrNull {
                    it.name == "mValue" || it.name == "value"
                } ?: continue
                methodField.isAccessible = true
                valueField.isAccessible = true
                val methodName = methodField.get(action) as? String ?: continue
                if (methodName == "setText" || methodName == "setContentDescription") {
                    val value = valueField.get(action) as? CharSequence ?: continue
                    val str = value.toString().trim()
                    if (str.isNotEmpty()) result.add(str)
                }
            }
        } catch (_: Exception) {
        }
        return result
    }

    companion object {
        private const val GMS_PACKAGE = "com.google.android.gms"
    }
}

package com.yohanan.fastpairwidget

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

/** Learns and replays a user-selected click route inside Google Fast Pair. */
class FastPairLearningService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var overlay: Button? = null
    private var replayIndex = 0
    private var replayScheduled = false
    private var replayWasActive = false
    private val prefs by lazy { getSharedPreferences(PREFS, MODE_PRIVATE) }

    override fun onServiceConnected() { super.onServiceConnected(); updateOverlay() }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.packageName?.toString() != GMS_PACKAGE) {
            updateOverlay(); return
        }
        if (prefs.getBoolean(KEY_LEARNING, false) && event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            event.source?.let { recordClick(it) }
        }
        val replayNow = prefs.getBoolean(KEY_REPLAY, false)
        if (replayNow && !replayWasActive) { replayIndex = 0; replayWasActive = true }
        if (!replayNow && replayWasActive) { replayIndex = 0; replayWasActive = false }
        if (replayNow &&
            (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
             event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) && !replayScheduled) replayNext()
        updateOverlay()
    }

    override fun onInterrupt() {}

    private fun recordClick(node: AccessibilityNodeInfo) {
        val text = node.text?.toString()?.takeIf { it.isNotBlank() } ?: ""
        val desc = node.contentDescription?.toString()?.takeIf { it.isNotBlank() } ?: ""
        val viewId = node.viewIdResourceName ?: ""
        if (text.isBlank() && desc.isBlank() && viewId.isBlank()) return
        val route = try { JSONArray(prefs.getString(KEY_ROUTE, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        if (route.length() >= MAX_STEPS) return
        route.put(JSONObject().put("text", text).put("description", desc).put("viewId", viewId))
        prefs.edit().putString(KEY_ROUTE, route.toString()).apply()
    }

    private fun updateOverlay() {
        if (!prefs.getBoolean(KEY_LEARNING, false)) { removeOverlay(); return }
        if (overlay != null) return
        try {
            val button = Button(this).apply {
                text = "שמור עמוד זה"; textSize = 12f
                setOnClickListener { finishLearning() }
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.END; x = 18; y = 180 }
            (getSystemService(WINDOW_SERVICE) as WindowManager).addView(button, params)
            overlay = button
        } catch (_: Exception) {}
    }

    private fun finishLearning() {
        val route = try { JSONArray(prefs.getString(KEY_ROUTE, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        prefs.edit().putBoolean(KEY_LEARNING, false).putBoolean(KEY_REPLAY, false)
            .putBoolean(KEY_HAS_ROUTE, route.length() > 0).apply()
        removeOverlay()
        Toast.makeText(this, if (route.length() > 0)
            "המסלול נשמר (" + route.length() + " פעולות). נסה עכשיו את הווידג׳ט."
            else "לא זוהו פעולות ניווט לשמירה. נסה שוב כשהעמוד פתוח.", Toast.LENGTH_LONG).show()
    }

    private fun replayNext() {
        val route = try { JSONArray(prefs.getString(KEY_ROUTE, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        if (replayIndex >= route.length()) {
            prefs.edit().putBoolean(KEY_REPLAY, false).apply(); replayIndex = 0; return
        }
        replayScheduled = true
        handler.postDelayed({
            replayScheduled = false
            val root = rootInActiveWindow ?: return@postDelayed
            val selector = route.optJSONObject(replayIndex) ?: return@postDelayed
            val match = findMatch(root, selector)
            if (match != null) {
                match.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                replayIndex++
                if (replayIndex >= route.length()) {
                    prefs.edit().putBoolean(KEY_REPLAY, false).apply(); replayIndex = 0
                }
            }
        }, REPLAY_DELAY_MS)
    }

    private fun findMatch(root: AccessibilityNodeInfo, selector: JSONObject): AccessibilityNodeInfo? {
        val wantedText = selector.optString("text")
        val wantedDesc = selector.optString("description")
        val wantedId = selector.optString("viewId")
        val queue = ArrayDeque<AccessibilityNodeInfo>(); queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited++ < MAX_NODES) {
            val node = queue.removeFirst()
            val text = node.text?.toString() ?: ""
            val desc = node.contentDescription?.toString() ?: ""
            val id = node.viewIdResourceName ?: ""
            val match = (wantedId.isNotBlank() && id == wantedId) ||
                (wantedText.isNotBlank() && text == wantedText) ||
                (wantedDesc.isNotBlank() && desc == wantedDesc)
            if (match && node.isEnabled && node.isClickable) return node
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
        }
        return null
    }

    private fun removeOverlay() {
        overlay?.let { try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) } catch (_: Exception) {} }
        overlay = null
    }

    override fun onDestroy() { removeOverlay(); handler.removeCallbacksAndMessages(null); super.onDestroy() }

    companion object {
        const val PREFS = "fastpair_learning"
        const val KEY_LEARNING = "learning"
        const val KEY_REPLAY = "replaying"
        const val KEY_ROUTE = "route"
        const val KEY_HAS_ROUTE = "has_route"
        const val GMS_PACKAGE = "com.google.android.gms"
        private const val MAX_STEPS = 20
        private const val MAX_NODES = 800
        private const val REPLAY_DELAY_MS = 450L

        fun isEnabled(context: android.content.Context): Boolean {
            val expected = context.packageName + "/" + FastPairLearningService::class.java.name
            val enabled = android.provider.Settings.Secure.getString(
                context.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
        }

        fun beginLearning(context: android.content.Context) {
            context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_LEARNING, true).putBoolean(KEY_REPLAY, false)
                .putBoolean(KEY_HAS_ROUTE, false).putString(KEY_ROUTE, "[]").apply()
        }

        fun beginReplay(context: android.content.Context): Boolean {
            val p = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            if (!p.getBoolean(KEY_HAS_ROUTE, false) || !isEnabled(context)) return false
            p.edit().putBoolean(KEY_REPLAY, true).apply()
            return true
        }
    }
}

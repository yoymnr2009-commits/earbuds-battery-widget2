package com.yohanan.fastpairwidget

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tv_status)
        findViewById<Button>(R.id.btn_grant_access).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        findViewById<Button>(R.id.btn_refresh).setOnClickListener {
            FastPairBatteryWidgetProvider.updateAllWidgets(this)
            updateStatusText()
        }
    }

    override fun onResume() {
        super.onResume()
        updateStatusText()
    }

    private fun updateStatusText() {
        val enabled = NotificationManagerCompat.getEnabledListenerPackages(this)
            .contains(packageName)
        val state = BatteryStore.load(this)
        tvStatus.text = if (enabled) {
            "הרשאה פעילה!\n${state.deviceName}\nימין: ${state.rightPct}% | נרתיק: ${state.casePct}% | שמאל: ${state.leftPct}%"
        } else {
            "חסרה הרשאת גישה להתראות כדי לקרוא את אחוזי הסוללה מתוך Google Fast Pair."
        }
    }
}

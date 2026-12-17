package com.yohanan.fastpairwidget

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat

class MainActivity : AppCompatActivity() {
    private lateinit var tvStatus: TextView
    private val prefs by lazy { getSharedPreferences("widget_appearance", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        tvStatus = findViewById(R.id.tv_status)

        val transparency = findViewById<SeekBar>(R.id.seek_transparency)
        val size = findViewById<SeekBar>(R.id.seek_size)
        val transparencyValue = findViewById<TextView>(R.id.tv_transparency_value)
        val sizeValue = findViewById<TextView>(R.id.tv_size_value)
        transparency.max = 80
        size.max = 60
        transparency.progress = (prefs.getInt("transparency", 85) - 20).coerceIn(0, 80)
        size.progress = (prefs.getInt("ring_scale", 100) - 70).coerceIn(0, 60)

        fun refreshLabels() {
            transparencyValue.text = (transparency.progress + 20).toString() + "% אטימות"
            sizeValue.text = (size.progress + 70).toString() + "%"
        }
        refreshLabels()
        val listener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                refreshLabels()
                prefs.edit().putInt("transparency", transparency.progress + 20)
                    .putInt("ring_scale", size.progress + 70).apply()
                FastPairBatteryWidgetProvider.updateAllWidgets(this@MainActivity)
            }
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        }
        transparency.setOnSeekBarChangeListener(listener)
        size.setOnSeekBarChangeListener(listener)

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
        if (::tvStatus.isInitialized) updateStatusText()
    }

    private fun updateStatusText() {
        val enabled = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        val state = BatteryStore.load(this)
        val hasData = state.rightPct in 0..100 || state.casePct in 0..100 || state.leftPct in 0..100

        tvStatus.text = when {
            !enabled ->
                "חסרה הרשאת גישה להתראות. יש להפעיל אותה כדי לקרוא נתוני סוללה מ-Google Fast Pair."
            !hasData ->
                "הרשאת ההתראות פעילה, אבל עדיין לא נקלטו אחוזי סוללה. חבר את האוזניות, פתח את התראת Google Fast Pair והשאר אותה מוצגת. לאחר מכן לחץ על רענון."
            else ->
                "התקבלו נתוני סוללה מ-Fast Pair.\n" + state.deviceName +
                    "\nימין: " + format(state.rightPct) +
                    " | נרתיק: " + format(state.casePct) +
                    " | שמאל: " + format(state.leftPct)
        }
    }

    private fun format(value: Int) = if (value in 0..100) value.toString() + "%" else "--%"
}

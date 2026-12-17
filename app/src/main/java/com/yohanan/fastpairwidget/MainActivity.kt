package com.yohanan.fastpairwidget

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private lateinit var tvStatus: TextView
    private val prefs by lazy { getSharedPreferences("widget_appearance", MODE_PRIVATE) }
    private var downloadReceiverRegistered = false

    private val downloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
            val completedId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
            val expectedId = getSharedPreferences("app_updates", MODE_PRIVATE).getLong("download_id", -1L)
            if (completedId == expectedId && completedId > 0) installDownloadedUpdate(completedId)
        }
    }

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
            transparencyValue.text = "${transparency.progress + 20}% אטימות"
            sizeValue.text = "${size.progress + 70}%"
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
        findViewById<Button>(R.id.btn_check_updates).setOnClickListener { checkForUpdates() }
    }

    override fun onResume() {
        super.onResume()
        if (::tvStatus.isInitialized) updateStatusText()
        if (!downloadReceiverRegistered) {
            ContextCompat.registerReceiver(
                this, downloadReceiver,
                IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            downloadReceiverRegistered = true
        }
        val pendingId = getSharedPreferences("app_updates", MODE_PRIVATE).getLong("download_id", -1L)
        if (pendingId > 0 && canInstallPackages()) installDownloadedUpdate(pendingId, showErrors = false)
    }

    override fun onPause() {
        if (downloadReceiverRegistered) {
            unregisterReceiver(downloadReceiver)
            downloadReceiverRegistered = false
        }
        super.onPause()
    }

    private fun checkForUpdates() {
        findViewById<Button>(R.id.btn_check_updates).isEnabled = false
        Toast.makeText(this, "בודקת אם קיימים עדכונים…", Toast.LENGTH_SHORT).show()
        UpdateManager.checkForUpdate { result ->
            findViewById<Button>(R.id.btn_check_updates).isEnabled = true
            result.onSuccess { release ->
                if (release == null) {
                    AlertDialog.Builder(this)
                        .setTitle("האפליקציה מעודכנת")
                        .setMessage("מותקנת אצלך הגרסה ${BuildConfig.VERSION_NAME}, ואין כרגע גרסה חדשה יותר.")
                        .setPositiveButton("סגירה", null).show()
                } else {
                    AlertDialog.Builder(this)
                        .setTitle("עדכון חדש זמין")
                        .setMessage("גרסה ${release.versionName} זמינה. להוריד ולהתקין עכשיו?")
                        .setNegativeButton("אחר כך", null)
                        .setPositiveButton("הורדה ועדכון") { _, _ ->
                            val id = UpdateManager.download(this, release)
                            if (id > 0) {
                                getSharedPreferences("app_updates", MODE_PRIVATE).edit()
                                    .putLong("download_id", id).apply()
                                Toast.makeText(this, "העדכון יורד. בסיום פתח את הודעת ההורדה להתקנה.", Toast.LENGTH_LONG).show()
                            } else {
                                Toast.makeText(this, "לא הצלחתי להתחיל את ההורדה.", Toast.LENGTH_LONG).show()
                            }
                        }.show()
                }
            }.onFailure {
                AlertDialog.Builder(this)
                    .setTitle("בדיקת העדכונים נכשלה")
                    .setMessage("בדוק את חיבור האינטרנט ונסה שוב.\n${it.localizedMessage ?: "שגיאת רשת"}")
                    .setPositiveButton("סגירה", null).show()
            }
        }
    }

    private fun canInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || packageManager.canRequestPackageInstalls()

    private fun installDownloadedUpdate(downloadId: Long, showErrors: Boolean = true) {
        val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val cursor = manager.query(DownloadManager.Query().setFilterById(downloadId)) ?: return
        val status = cursor.use {
            if (!it.moveToFirst()) return
            it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
        }
        if (status != DownloadManager.STATUS_SUCCESSFUL) return
        if (!canInstallPackages()) {
            if (showErrors) Toast.makeText(this, "יש לאשר לאפליקציה התקנת עדכונים ממקור זה.", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        val apkUri = manager.getUriForDownloadedFile(downloadId)
        if (apkUri == null) {
            if (showErrors) Toast.makeText(this, "קובץ העדכון לא נמצא.", Toast.LENGTH_LONG).show()
            return
        }
        getSharedPreferences("app_updates", MODE_PRIVATE).edit().remove("download_id").apply()
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(installIntent)
    }

    private fun updateStatusText() {
        val enabled = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        val state = BatteryStore.load(this)
        tvStatus.text = if (enabled) {
            "הרשאה פעילה!\n${state.deviceName}\nימין: ${format(state.rightPct)} | נרתיק: ${format(state.casePct)} | שמאל: ${format(state.leftPct)}"
        } else "חסרה הרשאת גישה להתראות כדי לקרוא את אחוזי הסוללה מתוך Google Fast Pair."
    }

    private fun format(value: Int) = if (value in 0..100) "$value%" else "--%"
}

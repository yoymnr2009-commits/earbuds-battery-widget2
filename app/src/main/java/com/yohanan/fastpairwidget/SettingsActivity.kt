package com.yohanan.fastpairwidget

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.NotificationManagerCompat

class SettingsActivity : AppCompatActivity() {
    private lateinit var themeSpinner: Spinner
    private lateinit var widgetSpinner: Spinner
    private lateinit var styleSpinner: Spinner
    private lateinit var sizeSpinner: Spinner
    private lateinit var layoutSpinner: Spinner
    private lateinit var paletteSpinner: Spinner
    private lateinit var notificationSwitch: SwitchCompat
    private lateinit var bluetoothSwitch: SwitchCompat
    private lateinit var postNotificationSwitch: SwitchCompat
    private lateinit var showCaseSwitch: SwitchCompat
    private lateinit var dynamicColorSwitch: SwitchCompat
    private lateinit var customColor: EditText
    private lateinit var startSeek: SeekBar
    private lateinit var endSeek: SeekBar
    private lateinit var startLabel: TextView
    private lateinit var endLabel: TextView
    private lateinit var preview: ImageView
    private var widgetIds: IntArray = intArrayOf()
    private var selectedWidgetId: Int = -1
    private var updatingSwitches = false

    private val appPrefs by lazy { getSharedPreferences("app_settings", MODE_PRIVATE) }
    private fun widgetPrefs() = getSharedPreferences(
        if (selectedWidgetId >= 0) "widget_appearance_$selectedWidgetId" else "widget_appearance",
        MODE_PRIVATE
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applySavedTheme()
        setContentView(R.layout.activity_settings)

        themeSpinner = findViewById(R.id.sp_theme)
        widgetSpinner = findViewById(R.id.sp_widget)
        styleSpinner = findViewById(R.id.sp_style)
        sizeSpinner = findViewById(R.id.sp_size)
        layoutSpinner = findViewById(R.id.sp_layout)
        paletteSpinner = findViewById(R.id.sp_palette)
        notificationSwitch = findViewById(R.id.sw_notification_access)
        bluetoothSwitch = findViewById(R.id.sw_bluetooth_access)
        postNotificationSwitch = findViewById(R.id.sw_notification_permission)
        showCaseSwitch = findViewById(R.id.sw_show_case)
        dynamicColorSwitch = findViewById(R.id.sw_dynamic_color)
        customColor = findViewById(R.id.et_custom_color)
        startSeek = findViewById(R.id.seek_gradient_start)
        endSeek = findViewById(R.id.seek_gradient_end)
        startLabel = findViewById(R.id.tv_gradient_start)
        endLabel = findViewById(R.id.tv_gradient_end)
        preview = findViewById(R.id.img_preview)

        findViewById<ImageButton>(R.id.btn_back).setOnClickListener { finish() }
        setupSpinner(themeSpinner, listOf("לפי המערכת", "בהיר", "כהה"))
        setupSpinner(styleSpinner, listOf("Samsung מקורי", "מינימלי דק", "טבעות עבות", "זוהר"))
        setupSpinner(sizeSpinner, listOf("קטן", "רגיל", "גדול", "גדול מאוד"))
        setupSpinner(layoutSpinner, listOf("שלוש טבעות בשורה", "פריסה אנכית", "קומפקטי"))
        setupSpinner(paletteSpinner, listOf("כחול", "ירוק", "סגול", "כתום", "צבע מותאם אישית"))

        val manager = AppWidgetManager.getInstance(this)
        widgetIds = manager.getAppWidgetIds(ComponentName(this, FastPairBatteryWidgetProvider::class.java))
        val widgetLabels = if (widgetIds.isEmpty()) listOf("ברירת מחדל — תחול על ווידג׳טים חדשים")
            else widgetIds.mapIndexed { index, _ -> "ווידג׳ט ${index + 1}" }
        val widgetAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, widgetLabels)
        widgetAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        widgetSpinner.adapter = widgetAdapter
        widgetSpinner.onItemSelectedListener = simpleSelection { position ->
            selectedWidgetId = widgetIds.getOrNull(position) ?: -1
            loadWidgetSettings()
        }

        themeSpinner.setSelection(when (appPrefs.getString("theme", "system")) {
            "light" -> 1
            "dark" -> 2
            else -> 0
        })
        themeSpinner.onItemSelectedListener = simpleSelection { position ->
            val mode = when (position) { 1 -> "light"; 2 -> "dark"; else -> "system" }
            if (appPrefs.getString("theme", "system") != mode) {
                appPrefs.edit().putString("theme", mode).apply()
                applySavedTheme()
            }
        }

        notificationSwitch.setOnCheckedChangeListener { _, checked ->
            if (updatingSwitches) return@setOnCheckedChangeListener
            if (checked != isNotificationListenerEnabled()) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            notificationSwitch.post { refreshPermissionSwitches() }
        }
        bluetoothSwitch.setOnCheckedChangeListener { _, checked ->
            if (updatingSwitches) return@setOnCheckedChangeListener
            if (checked && !hasBluetoothPermissions()) requestBluetoothPermissions()
            else if (!checked && hasBluetoothPermissions()) {
                Toast.makeText(this, "הרשאות Bluetooth מנוהלות דרך הגדרות Android.", Toast.LENGTH_LONG).show()
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(android.net.Uri.parse("package:$packageName")))
            }
            bluetoothSwitch.post { refreshPermissionSwitches() }
        }
        postNotificationSwitch.setOnCheckedChangeListener { _, checked ->
            if (updatingSwitches) return@setOnCheckedChangeListener
            if (Build.VERSION.SDK_INT >= 33 && checked && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_POST_NOTIFICATIONS)
            } else if (!checked && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }
            postNotificationSwitch.post { refreshPermissionSwitches() }
        }
        showCaseSwitch.setOnCheckedChangeListener { _, _ -> updatePreview() }
        dynamicColorSwitch.setOnCheckedChangeListener { _, _ -> updatePreview() }
        startSeek.setOnSeekBarChangeListener(seekListener)
        endSeek.setOnSeekBarChangeListener(seekListener)
        styleSpinner.onItemSelectedListener = simpleSelection { updatePreview() }
        sizeSpinner.onItemSelectedListener = simpleSelection { updatePreview() }
        layoutSpinner.onItemSelectedListener = simpleSelection { updatePreview() }
        paletteSpinner.onItemSelectedListener = simpleSelection { updatePreview() }
        customColor.setOnFocusChangeListener { _, hasFocus -> if (!hasFocus) updatePreview() }

        findViewById<Button>(R.id.btn_save).setOnClickListener { saveWidgetSettings() }
        findViewById<Button>(R.id.btn_refresh_widget).setOnClickListener {
            if (selectedWidgetId >= 0) FastPairBatteryWidgetProvider.updateWidgetById(this, selectedWidgetId)
            else FastPairBatteryWidgetProvider.updateAllWidgets(this)
            Toast.makeText(this, "הווידג׳ט רוענן.", Toast.LENGTH_SHORT).show()
        }
        loadWidgetSettings()
        refreshPermissionSwitches()
    }

    override fun onResume() {
        super.onResume()
        if (::notificationSwitch.isInitialized) refreshPermissionSwitches()
    }

    private fun setupSpinner(spinner: Spinner, values: List<String>) {
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, values)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinner.adapter = adapter
    }

    private fun loadWidgetSettings() {
        val p = widgetPrefs()
        styleSpinner.setSelection(p.getInt("style_index", 0).coerceIn(0, 3))
        sizeSpinner.setSelection(p.getInt("size_index", 1).coerceIn(0, 3))
        layoutSpinner.setSelection(p.getInt("layout_index", 0).coerceIn(0, 2))
        paletteSpinner.setSelection(p.getInt("palette_index", 0).coerceIn(0, 4))
        showCaseSwitch.isChecked = p.getBoolean("show_case", true)
        dynamicColorSwitch.isChecked = p.getBoolean("dynamic_color", true)
        startSeek.progress = p.getInt("gradient_start", 80).coerceIn(1, 99)
        endSeek.progress = p.getInt("gradient_end", 10).coerceIn(0, 98)
        customColor.setText(p.getString("custom_color", "#2196F3"))
        updateGradientLabels()
        updatePreview()
    }

    private fun saveWidgetSettings() {
        val color = customColor.text.toString().trim()
        if (paletteSpinner.selectedItemPosition == 4 && !color.matches(Regex("#[0-9A-Fa-f]{6}"))) {
            customColor.error = "יש להזין צבע HEX תקין, לדוגמה #2196F3"
            return
        }
        var start = startSeek.progress.coerceIn(1, 99)
        var end = endSeek.progress.coerceIn(0, 98)
        if (start <= end) {
            Toast.makeText(this, "ערך ההתחלה חייב להיות גבוה מערך הסיום.", Toast.LENGTH_LONG).show()
            return
        }
        val p = widgetPrefs().edit()
            .putInt("style_index", styleSpinner.selectedItemPosition)
            .putInt("size_index", sizeSpinner.selectedItemPosition)
            .putInt("layout_index", layoutSpinner.selectedItemPosition)
            .putInt("palette_index", paletteSpinner.selectedItemPosition)
            .putBoolean("show_case", showCaseSwitch.isChecked)
            .putBoolean("dynamic_color", dynamicColorSwitch.isChecked)
            .putInt("gradient_start", start)
            .putInt("gradient_end", end)
            .putString("custom_color", color)
            .putInt("ring_thickness", when (styleSpinner.selectedItemPosition) { 1 -> 0; 2 -> 2; else -> 1 })
        p.apply()
        if (selectedWidgetId >= 0) {
            FastPairBatteryWidgetProvider.updateWidgetById(this, selectedWidgetId)
        } else {
            FastPairBatteryWidgetProvider.updateAllWidgets(this)
        }
        Toast.makeText(this, "ההגדרות נשמרו והוחלו.", Toast.LENGTH_SHORT).show()
        updatePreview()
    }

    private fun updatePreview() {
        if (!::preview.isInitialized) return
        val pct = 42
        val style = styleSpinner.selectedItemPosition
        val thickness = when (style) { 1 -> 0; 2 -> 2; else -> 1 }
        val accent = when (paletteSpinner.selectedItemPosition) {
            1 -> android.graphics.Color.parseColor("#00C853")
            2 -> android.graphics.Color.parseColor("#9C27B0")
            3 -> android.graphics.Color.parseColor("#FF9800")
            4 -> try { android.graphics.Color.parseColor(customColor.text.toString()) } catch (_: Exception) { android.graphics.Color.parseColor("#2196F3") }
            else -> android.graphics.Color.parseColor("#2196F3")
        }
        val density = resources.displayMetrics.density
        val previewSize = intArrayOf(84, 100, 116, 132)[sizeSpinner.selectedItemPosition.coerceIn(0, 3)]
        preview.layoutParams = preview.layoutParams.apply {
            width = (previewSize * density).toInt()
            height = (previewSize * density).toInt()
        }
        preview.setImageBitmap(RingRenderer.drawRing(
            pct, false, RingRenderer.Kind.RIGHT_BUD, thicknessLevel = thickness,
            styleIndex = style, gradientStart = startSeek.progress.coerceAtLeast(1),
            gradientEnd = endSeek.progress.coerceAtMost(startSeek.progress - 1),
            accentColor = accent,
            dynamicColors = dynamicColorSwitch.isChecked
        ))
        updateGradientLabels()
    }

    private val seekListener = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
            updateGradientLabels()
            updatePreview()
        }
        override fun onStartTrackingTouch(seekBar: SeekBar?) {}
        override fun onStopTrackingTouch(seekBar: SeekBar?) {}
    }

    private fun updateGradientLabels() {
        if (::startLabel.isInitialized) startLabel.text = "${startSeek.progress}%"
        if (::endLabel.isInitialized) endLabel.text = "${endSeek.progress}%"
    }

    private fun refreshPermissionSwitches() {
        updatingSwitches = true
        notificationSwitch.isChecked = isNotificationListenerEnabled()
        bluetoothSwitch.isChecked = hasBluetoothPermissions()
        postNotificationSwitch.isChecked = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        updatingSwitches = false
    }

    private fun isNotificationListenerEnabled() =
        NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)

    private fun hasBluetoothPermissions() =
        checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun requestBluetoothPermissions() {
        requestPermissions(
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.ACCESS_FINE_LOCATION),
            REQUEST_BLUETOOTH
        )
    }

    private fun applySavedTheme() {
        val mode = when (appPrefs.getString("theme", "system")) {
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    private fun simpleSelection(block: (Int) -> Unit) =
        object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) = block(position)
        }

    companion object {
        private const val REQUEST_BLUETOOTH = 5101
        private const val REQUEST_POST_NOTIFICATIONS = 5102
    }
}

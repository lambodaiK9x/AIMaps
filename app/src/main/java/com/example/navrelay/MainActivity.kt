package com.example.navrelay

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.PowerManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch

class MainActivity : AppCompatActivity() {

    companion object {
        // Dữ liệu mẫu cho phần xem trước
        private const val S_GLYPH = "→"
        private const val S_NAME = "Rẽ phải"
        private const val S_DIST = "429 m"
        private const val S_TITLE = "429 m · Rẽ phải"
        private const val S_TEXT = "Đường Lạc Long Quân"
        private const val S_SUB = "Đến lúc 15:55"

        private val GREEN = Color.parseColor("#2E7D32")
        private val RED = Color.parseColor("#C62828")
    }

    private lateinit var tvAccess: TextView
    private lateinit var btnAccess: MaterialButton
    private lateinit var tvPost: TextView
    private lateinit var btnPost: MaterialButton
    private lateinit var btnIcons: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvAccess = findViewById(R.id.tvAccess)
        btnAccess = findViewById(R.id.btnAccess)
        tvPost = findViewById(R.id.tvPost)
        btnPost = findViewById(R.id.btnPost)
        btnIcons = findViewById(R.id.btnIcons)

        val swEnabled = findViewById<MaterialSwitch>(R.id.swEnabled)
        val swLearn = findViewById<MaterialSwitch>(R.id.swLearn)
        val swAlert = findViewById<MaterialSwitch>(R.id.swAlert)
        val rgMode = findViewById<RadioGroup>(R.id.rgMode)
        val tvModeHelp = findViewById<TextView>(R.id.tvModeHelp)
        val layMile = findViewById<View>(R.id.layMile)
        val layStep = findViewById<View>(R.id.layStep)
        val layInterval = findViewById<View>(R.id.layInterval)
        val etMile = findViewById<EditText>(R.id.etMile)
        val etStep = findViewById<EditText>(R.id.etStep)
        val etInterval = findViewById<EditText>(R.id.etInterval)
        val etTitle = findViewById<EditText>(R.id.etTitle)
        val etText = findViewById<EditText>(R.id.etText)
        val tvPreviewTitle = findViewById<TextView>(R.id.tvPreviewTitle)
        val tvPreviewBody = findViewById<TextView>(R.id.tvPreviewBody)
        val tvLegend = findViewById<TextView>(R.id.tvLegend)
        val cgTokens = findViewById<ChipGroup>(R.id.cgTokens)
        val cgPresets = findViewById<ChipGroup>(R.id.cgPresets)

        val swKeepAlive = findViewById<MaterialSwitch>(R.id.swKeepAlive)
        val swAsNew = findViewById<MaterialSwitch>(R.id.swAsNew)
        swKeepAlive.isChecked = Config.keepAlive(this)
        swAsNew.isChecked = Config.asNew(this)
        swKeepAlive.setOnCheckedChangeListener { _, c ->
            Config.setKeepAlive(this, c)
            NavRelayService.instance?.updateKeepAlive()
        }
        swAsNew.setOnCheckedChangeListener { _, c -> Config.setAsNew(this, c) }
        findViewById<MaterialButton>(R.id.btnBattery).setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            )
        }

        // ---------- Giá trị ban đầu ----------
        swEnabled.isChecked = Config.enabled(this)
        swLearn.isChecked = Config.learn(this)
        swAlert.isChecked = Config.alertEveryUpdate(this)
        etMile.setText(Config.milestonesText(this))
        etStep.setText(Config.step(this).toString())
        etInterval.setText((Config.minIntervalMs(this) / 1000.0).toString())
        etTitle.setText(Config.titleTpl(this))
        etText.setText(Config.textTpl(this))
        rgMode.check(
            when (Config.mode(this)) {
                Config.MODE_COALESCE -> R.id.rbCoalesce
                Config.MODE_MILESTONE -> R.id.rbMile
                Config.MODE_STEP -> R.id.rbStep
                else -> R.id.rbInstant
            }
        )

        fun mode(): Int = when (rgMode.checkedRadioButtonId) {
            R.id.rbCoalesce -> Config.MODE_COALESCE
            R.id.rbMile -> Config.MODE_MILESTONE
            R.id.rbStep -> Config.MODE_STEP
            else -> Config.MODE_INSTANT
        }

        fun updatePreview() {
            tvPreviewTitle.text = Templates.render(
                etTitle.text.toString().ifBlank { Config.DEFAULT_TITLE },
                S_TITLE, S_GLYPH, S_NAME, S_TITLE, S_TEXT, S_SUB, S_DIST
            )
            tvPreviewBody.text = Templates.render(
                etText.text.toString().ifBlank { Config.DEFAULT_TEXT },
                S_TEXT, S_GLYPH, S_NAME, S_TITLE, S_TEXT, S_SUB, S_DIST
            )
        }

        fun updateModeUi() {
            val m = mode()
            layMile.visibility = if (m == Config.MODE_MILESTONE) View.VISIBLE else View.GONE
            layStep.visibility = if (m == Config.MODE_STEP) View.VISIBLE else View.GONE
            layInterval.visibility = if (m == Config.MODE_COALESCE) View.VISIBLE else View.GONE
            swAlert.visibility =
                if (m == Config.MODE_COALESCE || m == Config.MODE_INSTANT) View.VISIBLE else View.GONE
            tvModeHelp.text = when (m) {
                Config.MODE_COALESCE ->
                    "Mỗi thay đổi đều được gửi. Nếu AI Maps cập nhật dồn dập thì chỉ gửi bản mới nhất sau mỗi khoảng giãn cách."
                Config.MODE_MILESTONE ->
                    "Chỉ gửi khi còn cách điểm rẽ bằng hoặc ít hơn các mốc bạn đặt, ví dụ 500, 200, 100, 50 m."
                Config.MODE_STEP ->
                    "Cứ mỗi N mét giảm đi thì gửi một lần, ví dụ 5, 10 hoặc 20 m."
                else ->
                    "AI Maps đổi gì là gửi ngay, không chờ, không gộp. Nhanh nhất, nhưng band có thể dồn nhiều thông báo."
            }
        }

        fun save() {
            Config.saveAll(
                this, mode(), etMile.text.toString(),
                etStep.text.toString().toIntOrNull() ?: 20,
                ((etInterval.text.toString().toDoubleOrNull() ?: 1.0) * 1000).toLong(),
                swAlert.isChecked,
                etTitle.text.toString().ifBlank { Config.DEFAULT_TITLE },
                etText.text.toString().ifBlank { Config.DEFAULT_TEXT }
            )
            updatePreview()
        }

        updateModeUi()
        updatePreview()

        // ---------- Chip chèn biến vào ô đang chọn ----------
        var focusField: EditText = etTitle
        etTitle.setOnFocusChangeListener { _, has -> if (has) focusField = etTitle }
        etText.setOnFocusChangeListener { _, has -> if (has) focusField = etText }

        for (tk in listOf("{glyph}", "{name}", "{dist}", "{title}", "{text}", "{sub}")) {
            cgTokens.addView(Chip(this).apply {
                text = tk
                setOnClickListener {
                    val f = focusField
                    f.text.insert(f.selectionStart.coerceAtLeast(0), tk)
                }
            })
        }
        tvLegend.text = "{glyph}  ký hiệu của icon, vd $S_GLYPH\n" +
            "{name}  tên icon, vd $S_NAME\n" +
            "{dist}  khoảng cách, vd $S_DIST\n" +
            "{title}  tiêu đề gốc của AI Maps, vd $S_TITLE\n" +
            "{text}  dòng phụ (tên đường), vd $S_TEXT\n" +
            "{sub}  dòng giờ đến, vd $S_SUB"

        fun preset(label: String, title: String, body: String) {
            cgPresets.addView(Chip(this).apply {
                text = label
                setOnClickListener {
                    etTitle.setText(title)
                    etText.setText(body)
                }
            })
        }
        preset("Giữ nguyên AI Maps", "{glyph} {title}", "{text}")
        preset("Dùng tên đã đặt", "{glyph} {dist} · {name}", "{text}")
        preset("Gọn, có giờ đến", "{glyph} {dist}", "{text} · {sub}")

        // ---------- Tự lưu mỗi khi đổi ----------
        rgMode.setOnCheckedChangeListener { _, _ ->
            updateModeUi()
            save()
        }
        swAlert.setOnCheckedChangeListener { _, _ -> save() }
        for (et in listOf(etMile, etStep, etInterval, etTitle, etText)) et.doAfterTextChanged { save() }
        swEnabled.setOnCheckedChangeListener { _, c ->
            Config.setEnabled(this, c)
            NavRelayService.instance?.updateKeepAlive()
        }
        swLearn.setOnCheckedChangeListener { _, c -> Config.setLearn(this, c) }

        // ---------- Nút ----------
        btnAccess.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        btnPost.setOnClickListener {
            if (Build.VERSION.SDK_INT >= 33) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            } else {
                startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                )
            }
        }
        findViewById<MaterialButton>(R.id.btnTest).setOnClickListener {
            RelayNotifier.post(
                this,
                Templates.render(
                    etTitle.text.toString().ifBlank { Config.DEFAULT_TITLE },
                    S_TITLE, S_GLYPH, S_NAME, S_TITLE, S_TEXT, S_SUB, S_DIST
                ),
                Templates.render(
                    etText.text.toString().ifBlank { Config.DEFAULT_TEXT },
                    S_TEXT, S_GLYPH, S_NAME, S_TITLE, S_TEXT, S_SUB, S_DIST
                )
            )
        }
        btnIcons.setOnClickListener { startActivity(Intent(this, IconsActivity::class.java)) }
        findViewById<MaterialButton>(R.id.btnLog).setOnClickListener { showLog() }
    }

    override fun onResume() {
        super.onResume()
        val granted = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        tvAccess.text = if (granted) "✓ Đã cấp quyền đọc thông báo AI Maps" else "✗ Chưa cấp quyền đọc thông báo"
        tvAccess.setTextColor(if (granted) GREEN else RED)
        btnAccess.visibility = if (granted) View.GONE else View.VISIBLE

        val postOk = NotificationManagerCompat.from(this).areNotificationsEnabled()
        tvPost.text = if (postOk) "✓ Đã cấp quyền đăng thông báo" else "✗ Chưa cấp quyền đăng thông báo"
        tvPost.setTextColor(if (postOk) GREEN else RED)
        btnPost.visibility = if (postOk) View.GONE else View.VISIBLE

        val unrestricted = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        findViewById<TextView>(R.id.tvBattery).apply {
            text = if (unrestricted) "✓ Đã bỏ tối ưu pin" else "✗ Máy đang tối ưu pin app này (dễ bị trễ)"
            setTextColor(if (unrestricted) GREEN else RED)
        }
        findViewById<View>(R.id.btnBattery).visibility = if (unrestricted) View.GONE else View.VISIBLE
        // App đang ở tiền cảnh nên bật dịch vụ nền lúc này được phép
        NavRelayService.instance?.updateKeepAlive()

        btnIcons.text = "Icon đã học (${IconStore.all(this).size})"
    }

    private fun showLog() {
        val tv = TextView(this).apply {
            text = EventLog.dump().ifEmpty { "Chưa có sự kiện nào." }
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setPadding(48, 24, 48, 24)
            setTextIsSelectable(true)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Nhật ký (mới nhất ở trên)")
            .setView(ScrollView(this).apply { addView(tv) })
            .setPositiveButton("Đóng", null)
            .setNeutralButton("Xóa") { _, _ -> EventLog.clear() }
            .show()
    }
}

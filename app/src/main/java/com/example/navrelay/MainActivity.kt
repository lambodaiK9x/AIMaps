package com.example.navrelay

import android.Manifest
import android.content.Intent
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private var btnIcons: Button? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }

        fun lbl(t: String, size: Float = 14f) {
            root.addView(TextView(this).apply {
                text = t
                textSize = size
                setPadding(0, 28, 0, 8)
            })
        }

        fun btn(t: String, onClick: () -> Unit): Button {
            val b = Button(this).apply {
                text = t
                setOnClickListener { onClick() }
            }
            root.addView(b)
            return b
        }

        lbl("Nav Relay: đọc thông báo AI Maps, học các icon chỉ dẫn, rồi đăng lại để Honor Health đẩy sang band.", 16f)

        btn("1. Cấp quyền đọc thông báo") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        btn("2. Cấp quyền đăng thông báo") {
            if (Build.VERSION.SDK_INT >= 33) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
        }
        btn("3. Gửi thử sang band") {
            RelayNotifier.post(this, "→ 429 m · Rẽ phải", "Đường Lạc Long Quân")
        }

        root.addView(CheckBox(this).apply {
            text = "Bật relay"
            isChecked = Config.enabled(this@MainActivity)
            setOnCheckedChangeListener { _, c -> Config.setEnabled(this@MainActivity, c) }
        })
        root.addView(CheckBox(this).apply {
            text = "Tự học icon mới của AI Maps"
            isChecked = Config.learn(this@MainActivity)
            setOnCheckedChangeListener { _, c -> Config.setLearn(this@MainActivity, c) }
        })

        btnIcons = btn("Icon đã học") {
            startActivity(Intent(this, IconsActivity::class.java))
        }

        // ---------- Chế độ gửi ----------
        lbl("— CÁCH GỬI THÔNG BÁO SANG BAND —")
        val group = RadioGroup(this)
        fun radio(t: String): RadioButton {
            val r = RadioButton(this).apply {
                text = t
                id = View.generateViewId()
            }
            group.addView(r)
            return r
        }
        val rbCoalesce = radio("1. Mọi thay đổi, gộp theo giãn cách (cài bên dưới)")
        val rbMile = radio("2. Theo mốc khoảng cách (vd 500, 200, 100, 50 m)")
        val rbStep = radio("3. Theo bước: cứ giảm N mét thì gửi (5, 10, 20 m...)")
        val rbInstant = radio("4. Mọi thay đổi, tức thì: không giãn cách, không gộp")
        root.addView(group)
        group.check(
            when (Config.mode(this)) {
                Config.MODE_COALESCE -> rbCoalesce.id
                Config.MODE_MILESTONE -> rbMile.id
                Config.MODE_STEP -> rbStep.id
                else -> rbInstant.id
            }
        )
        lbl("Khi AI Maps đổi sang chỉ dẫn mới (đổi icon hoặc đổi đường), app luôn gửi ngay và báo, bất kể chế độ nào.")

        lbl("Các mốc (mét, cách nhau bằng dấu phẩy) cho chế độ 2:")
        val etMile = EditText(this).apply {
            setText(Config.milestonesText(this@MainActivity))
            inputType = InputType.TYPE_CLASS_TEXT
        }
        root.addView(etMile)

        lbl("Bước (mét) cho chế độ 3:")
        val etStep = EditText(this).apply {
            setText(Config.step(this@MainActivity).toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        root.addView(etStep)

        lbl("Giãn cách tối thiểu giữa 2 lần gửi (giây), chỉ dùng cho chế độ 1:")
        val etInterval = EditText(this).apply {
            setText((Config.minIntervalMs(this@MainActivity) / 1000.0).toString())
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        root.addView(etInterval)

        val cbAlert = CheckBox(this).apply {
            text = "Rung/báo cả khi chỉ cập nhật khoảng cách (chế độ 1 và 4)"
            isChecked = Config.alertEveryUpdate(this@MainActivity)
        }
        root.addView(cbAlert)

        // ---------- Mẫu hiển thị ----------
        lbl("— MẪU CHỮ HIỂN THỊ TRÊN BAND —")
        lbl("Dùng: {glyph} ký hiệu, {name} tên icon, {title} tiêu đề gốc, {dist} khoảng cách, {text} dòng phụ, {sub} dòng giờ đến")
        val etTitle = EditText(this).apply {
            hint = "Tiêu đề"
            setText(Config.titleTpl(this@MainActivity))
            inputType = InputType.TYPE_CLASS_TEXT
        }
        root.addView(etTitle)
        val etText = EditText(this).apply {
            hint = "Nội dung"
            setText(Config.textTpl(this@MainActivity))
            inputType = InputType.TYPE_CLASS_TEXT
        }
        root.addView(etText)
        btn("Mẫu: giữ nguyên chữ AI Maps") {
            etTitle.setText("{glyph} {title}")
            etText.setText("{text}")
        }
        btn("Mẫu: dùng tên đã đặt") {
            etTitle.setText("{glyph} {dist} · {name}")
            etText.setText("{text}")
        }
        btn("Mẫu: gọn, có giờ đến") {
            etTitle.setText("{glyph} {dist}")
            etText.setText("{text} · {sub}")
        }

        btn("Lưu cài đặt") {
            val mode = when (group.checkedRadioButtonId) {
                rbCoalesce.id -> Config.MODE_COALESCE
                rbMile.id -> Config.MODE_MILESTONE
                rbStep.id -> Config.MODE_STEP
                else -> Config.MODE_INSTANT
            }
            val step = etStep.text.toString().toIntOrNull() ?: 20
            val seconds = etInterval.text.toString().toDoubleOrNull() ?: 1.0
            Config.saveAll(
                this, mode, etMile.text.toString(), step, (seconds * 1000).toLong(), cbAlert.isChecked,
                etTitle.text.toString().ifBlank { Config.DEFAULT_TITLE },
                etText.text.toString().ifBlank { Config.DEFAULT_TEXT }
            )
            Toast.makeText(this, "Đã lưu", Toast.LENGTH_SHORT).show()
        }

        lbl("— CHẨN ĐOÁN —")
        btn("Xem nhật ký (độ trễ, lý do gửi/bỏ qua)") { showLog() }

        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        btnIcons?.text = "Icon đã học (${IconStore.all(this).size}): xem, đổi tên, sửa ký hiệu"
    }

    private fun showLog() {
        val tv = TextView(this).apply {
            text = EventLog.dump().ifEmpty { "Chưa có sự kiện nào." }
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setPadding(32, 32, 32, 32)
            setTextIsSelectable(true)
        }
        AlertDialog.Builder(this)
            .setTitle("Nhật ký (mới nhất ở trên)")
            .setView(ScrollView(this).apply { addView(tv) })
            .setPositiveButton("Đóng", null)
            .setNeutralButton("Xóa") { _, _ -> EventLog.clear() }
            .show()
    }
}

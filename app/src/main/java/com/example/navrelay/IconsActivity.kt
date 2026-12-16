package com.example.navrelay

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class IconsActivity : AppCompatActivity() {

    private lateinit var list: LinearLayout

    private val glyphs = listOf(
        "←", "→", "↑", "↓", "↖", "↗", "↘", "↙", "↩", "↪", "↰", "↱",
        "↻", "↺", "⬅", "➡", "⬆", "⬇", "⤴", "⤵", "◎", "▲", "●", "⚠"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Icon đã học"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }
        root.addView(TextView(this).apply {
            text = "Mỗi lần AI Maps hiện một icon chỉ dẫn mới, app tự lưu lại ở đây. " +
                "Chạm vào một icon để đổi tên, sửa ký hiệu hiển thị trên band hoặc tắt không gửi."
            textSize = 14f
        })

        fun btn(t: String, onClick: () -> Unit) {
            root.addView(Button(this).apply {
                text = t
                setOnClickListener { onClick() }
            })
        }
        btn("Sao lưu (chép vào clipboard)") { backup() }
        btn("Khôi phục (dán từ clipboard)") { restore() }
        btn("Xóa tất cả icon đã học") {
            AlertDialog.Builder(this)
                .setTitle("Xóa tất cả?")
                .setMessage("App sẽ học lại từ đầu khi AI Maps hiện icon.")
                .setPositiveButton("Xóa") { _, _ ->
                    IconStore.clear(this)
                    refresh()
                }
                .setNegativeButton("Hủy", null)
                .show()
        }

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(list)
        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        list.removeAllViews()
        val all = IconStore.all(this)
        if (all.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "\nChưa có icon nào. Hãy bật dẫn đường trong AI Maps."
                textSize = 14f
            })
        }
        for (e in all) list.addView(row(e))
    }

    private fun row(e: IconEntry): View {
        val d = resources.displayMetrics.density
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (8 * d).toInt(), 0, (8 * d).toInt())
        }
        val iv = ImageView(this).apply {
            val bmp = IconStore.bitmap(this@IconsActivity, e.id)
            if (bmp != null) setImageBitmap(bmp)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#4F1FFF"))
            }
            val pad = (10 * d).toInt()
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams((56 * d).toInt(), (56 * d).toInt())
        }
        val tv = TextView(this).apply {
            text = "${e.glyph}  ${e.name}" + (if (e.enabled) "" else "  (tắt)") + "\n" + e.sample
            textSize = 15f
            setPadding((12 * d).toInt(), 0, 0, 0)
        }
        row.addView(iv)
        row.addView(tv)
        row.setOnClickListener { edit(e) }
        return row
    }

    private fun edit(e: IconEntry) {
        val d = resources.displayMetrics.density
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * d).toInt(), (8 * d).toInt(), (20 * d).toInt(), 0)
        }
        val etName = EditText(this).apply {
            setText(e.name)
            hint = "Tên"
        }
        val etGlyph = EditText(this).apply {
            setText(e.glyph)
            hint = "Ký hiệu hiện trên band"
        }
        box.addView(TextView(this).apply { text = "Tên" })
        box.addView(etName)
        box.addView(TextView(this).apply { text = "Ký hiệu (chữ, không phải ảnh) hiện trong tiêu đề trên band" })
        box.addView(etGlyph)

        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (g in glyphs) {
            bar.addView(Button(this).apply {
                text = g
                minWidth = 0
                minimumWidth = 0
                setOnClickListener { etGlyph.setText(g) }
            })
        }
        box.addView(HorizontalScrollView(this).apply { addView(bar) })

        val cb = CheckBox(this).apply {
            text = "Gửi icon này sang band"
            isChecked = e.enabled
        }
        box.addView(cb)

        box.addView(Button(this).apply {
            text = "Gửi thử sang band"
            setOnClickListener {
                RelayNotifier.post(
                    this@IconsActivity,
                    "${etGlyph.text} 100 m · ${etName.text}",
                    "Thử ký hiệu"
                )
            }
        })

        AlertDialog.Builder(this)
            .setTitle("Sửa icon")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Lưu") { _, _ ->
                e.name = etName.text.toString().trim().ifEmpty { e.name }
                e.glyph = etGlyph.text.toString().trim().ifEmpty { e.glyph }
                e.enabled = cb.isChecked
                IconStore.update(this)
                refresh()
            }
            .setNegativeButton("Hủy", null)
            .setNeutralButton("Xóa") { _, _ ->
                IconStore.delete(this, e.id)
                refresh()
            }
            .show()
    }

    private fun backup() {
        val cm = getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText("nav_icons", IconStore.export(this)))
        Toast.makeText(this, "Đã chép vào clipboard. Dán vào ghi chú để giữ.", Toast.LENGTH_LONG).show()
    }

    private fun restore() {
        try {
            val cm = getSystemService(ClipboardManager::class.java)
            val t = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
            val n = IconStore.import(this, t)
            refresh()
            Toast.makeText(this, "Đã khôi phục $n icon", Toast.LENGTH_SHORT).show()
        } catch (ex: Exception) {
            Toast.makeText(this, "Clipboard không có dữ liệu sao lưu hợp lệ", Toast.LENGTH_LONG).show()
        }
    }
}

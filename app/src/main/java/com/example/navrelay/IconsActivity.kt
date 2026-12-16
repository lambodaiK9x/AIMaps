package com.example.navrelay

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch

class IconsActivity : AppCompatActivity() {

    private lateinit var list: LinearLayout

    private val glyphs = listOf(
        "←", "→", "↑", "↓", "↖", "↗", "↘", "↙", "↩", "↪", "↰", "↱",
        "↻", "↺", "⬅", "➡", "⬆", "⬇", "⤴", "⤵", "◎", "▲", "●", "⚠"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_icons)

        findViewById<MaterialToolbar>(R.id.toolbar).setNavigationOnClickListener { finish() }
        list = findViewById(R.id.list)

        findViewById<MaterialButton>(R.id.btnBackup).setOnClickListener { backup() }
        findViewById<MaterialButton>(R.id.btnRestore).setOnClickListener { restore() }
        findViewById<MaterialButton>(R.id.btnClear).setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("Xóa tất cả icon đã học?")
                .setMessage("App sẽ học lại từ đầu khi AI Maps hiện icon.")
                .setPositiveButton("Xóa") { _, _ ->
                    IconStore.clear(this)
                    refresh()
                }
                .setNegativeButton("Hủy", null)
                .show()
        }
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
                text = "Chưa có icon nào. Hãy bật dẫn đường trong AI Maps, icon sẽ tự xuất hiện ở đây."
                setPadding(0, 24, 0, 0)
            })
        }
        for (e in all) list.addView(row(e))
    }

    private fun row(e: IconEntry): View {
        val v = layoutInflater.inflate(R.layout.item_icon, list, false)
        val bmp = IconStore.bitmap(this, e.id)
        if (bmp != null) v.findViewById<ImageView>(R.id.ivIcon).setImageBitmap(bmp)
        v.findViewById<TextView>(R.id.tvName).text = "${e.glyph}  ${e.name}"
        v.findViewById<TextView>(R.id.tvSample).text = "Gặp lần đầu: ${e.sample}"
        val sw = v.findViewById<MaterialSwitch>(R.id.swOn)
        sw.isChecked = e.enabled
        sw.setOnCheckedChangeListener { _, c ->
            e.enabled = c
            IconStore.update(this)
        }
        v.setOnClickListener { edit(e) }
        return v
    }

    private fun edit(e: IconEntry) {
        val v = layoutInflater.inflate(R.layout.dialog_edit_icon, null)
        val etName = v.findViewById<EditText>(R.id.etName)
        val etGlyph = v.findViewById<EditText>(R.id.etGlyph)
        val cg = v.findViewById<ChipGroup>(R.id.cgGlyphs)
        val tvPrev = v.findViewById<TextView>(R.id.tvDlgPreview)
        val sw = v.findViewById<MaterialSwitch>(R.id.swIconOn)

        etName.setText(e.name)
        etGlyph.setText(e.glyph)
        sw.isChecked = e.enabled

        fun preview() {
            tvPrev.text = "Trên band: ${etGlyph.text} 100 m · ${etName.text}"
        }
        preview()
        etName.doAfterTextChanged { preview() }
        etGlyph.doAfterTextChanged { preview() }

        for (g in glyphs) {
            cg.addView(Chip(this).apply {
                text = g
                textSize = 18f
                setOnClickListener { etGlyph.setText(g) }
            })
        }
        v.findViewById<MaterialButton>(R.id.btnDlgTest).setOnClickListener {
            RelayNotifier.post(this, "${etGlyph.text} 100 m · ${etName.text}", "Thử ký hiệu")
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Sửa icon")
            .setView(v)
            .setPositiveButton("Lưu") { _, _ ->
                e.name = etName.text.toString().trim().ifEmpty { e.name }
                e.glyph = etGlyph.text.toString().trim().ifEmpty { e.glyph }
                e.enabled = sw.isChecked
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

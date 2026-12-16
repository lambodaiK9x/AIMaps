package com.example.navrelay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.Icon
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/** Một icon chỉ dẫn đã học. name/glyph/enabled sửa được trong app. */
class IconEntry(
    val id: String,
    var name: String,
    var glyph: String,
    var enabled: Boolean = true,
    val sample: String = ""
)

/** Vẽ icon của AI Maps ra bitmap và tạo "dấu vân tay" để nhận ra cùng một icon. */
object IconRender {
    class Result(val thumb: Bitmap, val sig: String)

    fun analyze(ctx: Context, icon: Icon): Result? {
        return try {
            val d = icon.loadDrawable(ctx) ?: return null
            val size = 96
            val raw = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, size, size)
            d.draw(Canvas(raw))

            val px = IntArray(size * size)
            raw.getPixels(px, 0, size, 0, 0, size, size)
            val hasAlpha = px.any { Color.alpha(it) < 200 }

            // Thu nhỏ 16x16, lấy độ trong suốt (icon đơn sắc) hoặc độ sáng (icon đặc), lượng tử hóa 4 mức
            val small = Bitmap.createScaledBitmap(raw, 16, 16, true)
            val sp = IntArray(256)
            small.getPixels(sp, 0, 16, 0, 0, 16, 16)
            val bytes = ByteArray(256) { i ->
                val c = sp[i]
                val v = if (hasAlpha) Color.alpha(c)
                else (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)).toInt()
                (v shr 6).toByte()
            }
            val sig = MessageDigest.getInstance("SHA-1").digest(bytes)
                .joinToString("") { "%02x".format(it) }.take(12)

            Result(if (hasAlpha) whiten(raw) else raw, sig)
        } catch (e: Exception) {
            null
        }
    }

    private fun whiten(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
        }
        Canvas(out).drawBitmap(src, 0f, 0f, p)
        return out
    }
}

object IconStore {
    private val entries = LinkedHashMap<String, IconEntry>()
    private var loaded = false

    private fun dir(ctx: Context): File = File(ctx.filesDir, "icons").apply { mkdirs() }
    private fun jsonFile(ctx: Context) = File(ctx.filesDir, "icons.json")

    @Synchronized
    private fun ensure(ctx: Context) {
        if (loaded) return
        loaded = true
        try {
            val f = jsonFile(ctx)
            if (!f.exists()) return
            val arr = JSONArray(f.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val e = IconEntry(
                    o.getString("id"), o.getString("name"), o.getString("glyph"),
                    o.optBoolean("enabled", true), o.optString("sample")
                )
                entries[e.id] = e
            }
        } catch (e: Exception) {
            // file hỏng: bỏ qua, sẽ học lại
        }
    }

    @Synchronized
    private fun save(ctx: Context) {
        val arr = JSONArray()
        for (e in entries.values) {
            arr.put(
                JSONObject().put("id", e.id).put("name", e.name).put("glyph", e.glyph)
                    .put("enabled", e.enabled).put("sample", e.sample)
            )
        }
        try {
            jsonFile(ctx).writeText(arr.toString())
        } catch (e: Exception) {
        }
    }

    @Synchronized
    fun all(ctx: Context): List<IconEntry> {
        ensure(ctx)
        return entries.values.toList()
    }

    @Synchronized
    fun get(ctx: Context, id: String): IconEntry? {
        ensure(ctx)
        return entries[id]
    }

    @Synchronized
    fun learn(ctx: Context, id: String, thumb: Bitmap, sample: String, name: String, glyph: String): IconEntry {
        ensure(ctx)
        val e = IconEntry(id, name, glyph, true, sample)
        entries[id] = e
        try {
            FileOutputStream(File(dir(ctx), "$id.png")).use { thumb.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } catch (ex: Exception) {
        }
        save(ctx)
        return e
    }

    /** Gọi sau khi sửa name/glyph/enabled của một IconEntry. */
    @Synchronized
    fun update(ctx: Context) = save(ctx)

    @Synchronized
    fun delete(ctx: Context, id: String) {
        ensure(ctx)
        entries.remove(id)
        File(dir(ctx), "$id.png").delete()
        save(ctx)
    }

    @Synchronized
    fun clear(ctx: Context) {
        ensure(ctx)
        entries.keys.toList().forEach { File(dir(ctx), "$it.png").delete() }
        entries.clear()
        save(ctx)
    }

    fun bitmap(ctx: Context, id: String): Bitmap? = BitmapFactory.decodeFile(File(dir(ctx), "$id.png").path)

    /** Sao lưu toàn bộ (kèm ảnh) thành một chuỗi JSON. */
    @Synchronized
    fun export(ctx: Context): String {
        ensure(ctx)
        val arr = JSONArray()
        for (e in entries.values) {
            val o = JSONObject().put("id", e.id).put("name", e.name).put("glyph", e.glyph)
                .put("enabled", e.enabled).put("sample", e.sample)
            val f = File(dir(ctx), "${e.id}.png")
            if (f.exists()) o.put("png", Base64.encodeToString(f.readBytes(), Base64.NO_WRAP))
            arr.put(o)
        }
        return arr.toString()
    }

    /** Khôi phục từ chuỗi JSON do export() tạo ra. Trả về số icon nhập được. */
    @Synchronized
    fun import(ctx: Context, text: String): Int {
        ensure(ctx)
        val arr = JSONArray(text.trim())
        var n = 0
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val e = IconEntry(
                o.getString("id"), o.getString("name"), o.getString("glyph"),
                o.optBoolean("enabled", true), o.optString("sample")
            )
            entries[e.id] = e
            val png = o.optString("png")
            if (png.isNotEmpty()) File(dir(ctx), "${e.id}.png").writeBytes(Base64.decode(png, Base64.NO_WRAP))
            n++
        }
        save(ctx)
        return n
    }
}

package com.example.navrelay

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Đoán ký hiệu và tên cho icon mới học, dựa vào chữ trong tiêu đề AI Maps. Bạn sửa lại được trong app. */
object Maneuver {
    fun glyphFor(title: String): String {
        val s = title.lowercase()
        return when {
            "định tuyến" in s || "reroute" in s || "recalculat" in s -> "↻"
            "vòng xuyến" in s || "roundabout" in s -> "↻"
            "quay đầu" in s || "u-turn" in s -> "↩"
            "nhánh phải" in s || "keep right" in s || "fork right" in s -> "↗"
            "nhánh trái" in s || "keep left" in s || "fork left" in s -> "↖"
            "chếch phải" in s || "nhẹ phải" in s || "slight right" in s -> "↗"
            "chếch trái" in s || "nhẹ trái" in s || "slight left" in s -> "↖"
            "phải" in s || "right" in s -> "→"
            "trái" in s || "left" in s -> "←"
            else -> "↑"
        }
    }

    /** "429 m · Rẽ phải" -> "Rẽ phải" */
    fun nameFor(title: String): String =
        if ("·" in title) title.substringAfter("·").trim() else title.trim()
}

/** Nhật ký trong bộ nhớ: xem độ trễ và lý do gửi/bỏ qua. */
object EventLog {
    private val lines = ArrayDeque<String>()
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Synchronized
    fun add(msg: String) {
        lines.addFirst("${fmt.format(Date())}  $msg")
        while (lines.size > 150) lines.removeLast()
    }

    @Synchronized
    fun dump(): String = lines.joinToString("\n")

    @Synchronized
    fun clear() = lines.clear()
}

/** Ghép mẫu chữ có {glyph} {name} {dist} {title} {text} {sub}. Dùng chung cho service và phần xem trước. */
object Templates {
    fun render(
        tpl: String, fallback: String, glyph: String, name: String,
        title: String, text: String, sub: String, dist: String
    ): String {
        val s = tpl.replace("{glyph}", glyph).replace("{name}", name).replace("{title}", title)
            .replace("{text}", text).replace("{sub}", sub).replace("{dist}", dist).trim()
        return s.ifEmpty { fallback }
    }
}

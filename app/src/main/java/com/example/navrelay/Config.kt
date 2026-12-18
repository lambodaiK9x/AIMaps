package com.example.navrelay

import android.content.Context
import android.content.SharedPreferences

/** Cài đặt, lưu bằng SharedPreferences (Activity và Service cùng process nên đọc được ngay). */
object Config {
    const val MODE_COALESCE = 0   // 1. mọi thay đổi, gộp theo giãn cách
    const val MODE_MILESTONE = 1  // 2. theo mốc khoảng cách
    const val MODE_STEP = 2       // 3. theo bước
    const val MODE_INSTANT = 3    // 4. mọi thay đổi, tức thì, không giãn cách, không gộp

    const val DEFAULT_MILESTONES = "1000,500,200,100,50"
    const val DEFAULT_TITLE = "{glyph} {title}"
    const val DEFAULT_TEXT = "{text}"

    fun prefs(ctx: Context): SharedPreferences = ctx.getSharedPreferences("nav_cfg", Context.MODE_PRIVATE)

    fun mode(ctx: Context): Int = prefs(ctx).getInt("mode", MODE_INSTANT)
    fun enabled(ctx: Context): Boolean = prefs(ctx).getBoolean("enabled", true)
    fun learn(ctx: Context): Boolean = prefs(ctx).getBoolean("learn", true)

    fun keepAlive(ctx: Context): Boolean = prefs(ctx).getBoolean("keep_alive", true)
    fun asNew(ctx: Context): Boolean = prefs(ctx).getBoolean("as_new", true)
    fun setKeepAlive(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("keep_alive", v).apply()
    fun setAsNew(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("as_new", v).apply()

    fun milestonesText(ctx: Context): String =
        prefs(ctx).getString("milestones", DEFAULT_MILESTONES) ?: DEFAULT_MILESTONES

    /** Danh sách mốc (mét), sắp xếp từ lớn đến nhỏ. */
    fun milestones(ctx: Context): List<Int> {
        val list = milestonesText(ctx)
            .split(',', ';', ' ')
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it > 0 }
            .distinct()
            .sortedDescending()
        return if (list.isEmpty()) DEFAULT_MILESTONES.split(',').map { it.toInt() } else list
    }

    fun step(ctx: Context): Int = prefs(ctx).getInt("step", 20).coerceAtLeast(1)
    fun minIntervalMs(ctx: Context): Long = prefs(ctx).getLong("min_interval_ms", 1000L).coerceAtLeast(0L)
    fun alertEveryUpdate(ctx: Context): Boolean = prefs(ctx).getBoolean("alert_every_update", false)
    fun titleTpl(ctx: Context): String = prefs(ctx).getString("title_tpl", DEFAULT_TITLE) ?: DEFAULT_TITLE
    fun textTpl(ctx: Context): String = prefs(ctx).getString("text_tpl", DEFAULT_TEXT) ?: DEFAULT_TEXT

    fun setEnabled(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("enabled", v).apply()
    fun setLearn(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("learn", v).apply()

    fun saveAll(
        ctx: Context, mode: Int, milestones: String, step: Int, minIntervalMs: Long,
        alertEveryUpdate: Boolean, titleTpl: String, textTpl: String
    ) {
        prefs(ctx).edit()
            .putInt("mode", mode)
            .putString("milestones", milestones)
            .putInt("step", step)
            .putLong("min_interval_ms", minIntervalMs)
            .putBoolean("alert_every_update", alertEveryUpdate)
            .putString("title_tpl", titleTpl)
            .putString("text_tpl", textTpl)
            .apply()
    }
}

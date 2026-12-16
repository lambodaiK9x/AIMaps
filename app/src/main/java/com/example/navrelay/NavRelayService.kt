package com.example.navrelay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.graphics.drawable.Icon
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat

/** Đăng thông báo "sạch" (không ongoing) để Honor Health chuyển sang band. */
object RelayNotifier {
    const val CHANNEL_ID = "nav_relay"
    const val RELAY_ID = 1001

    fun post(ctx: Context, title: String, text: String, icon: Icon? = null) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Chỉ đường", NotificationManager.IMPORTANCE_HIGH)
        )
        val b = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setOnlyAlertOnce(false)
            .setAutoCancel(true)

        // Chép luôn small icon (mũi tên) của AI Maps sang thông báo của mình
        if (icon != null) {
            try {
                b.setSmallIcon(IconCompat.createFromIcon(ctx, icon)!!)
            } catch (e: Exception) {
                Log.w("NavRelay", "Không dùng được small icon của AI Maps: $e")
            }
        }
        nm.notify(RELAY_ID, b.build())
    }

    fun clear(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java).cancel(RELAY_ID)
    }
}

class NavRelayService : NotificationListenerService() {

    companion object {
        // Điền package thật của AI Maps (xem Logcat, tag "NavRelay"). Để trống thì dò theo tên app.
        const val TARGET_PACKAGE = ""
        const val TARGET_LABEL = "AI Maps"

        // Chỉ relay khi vượt các mốc khoảng cách này (mét), tránh band rung liên tục.
        private val STEPS = intArrayOf(1000, 500, 200, 100, 50)
    }

    private var lastManeuver = ""
    private var lastBucket = -1

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg == packageName) return

        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()

        if (TARGET_PACKAGE.isEmpty()) Log.d("NavRelay", "pkg=$pkg title=$title text=$text")
        if (!isTarget(pkg) || title.isBlank()) return

        val arrow = arrowFor(title)
        val meters = parseMeters(title)
        val bucket = if (meters == null) -1 else STEPS.count { meters <= it }
        val maneuver = arrow + text

        if (maneuver == lastManeuver && bucket == lastBucket) return
        lastManeuver = maneuver
        lastBucket = bucket

        RelayNotifier.post(this, "$arrow $title", text, sbn.notification.smallIcon)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (isTarget(sbn.packageName)) {
            lastManeuver = ""
            lastBucket = -1
            RelayNotifier.clear(this)
        }
    }

    private fun isTarget(pkg: String): Boolean {
        if (pkg == packageName) return false
        if (TARGET_PACKAGE.isNotEmpty()) return pkg == TARGET_PACKAGE
        return try {
            val pm = packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0))
                .toString().contains(TARGET_LABEL, ignoreCase = true)
        } catch (e: Exception) {
            false
        }
    }

    private fun parseMeters(s: String): Int? {
        val m = Regex("""(\d+(?:[.,]\d+)?)\s*(km|m)\b""", RegexOption.IGNORE_CASE).find(s) ?: return null
        val v = m.groupValues[1].replace(',', '.').toDouble()
        return if (m.groupValues[2].equals("km", ignoreCase = true)) (v * 1000).toInt() else v.toInt()
    }

    // Ký tự mũi tên phổ thông, band dễ hiển thị. Nếu band lỗi font thì đổi sang chữ (P, T, T...).
    private fun arrowFor(title: String): String {
        val s = title.lowercase()
        return when {
            "quay đầu" in s || "u-turn" in s -> "↩"
            "chếch phải" in s || "nhẹ phải" in s || "slight right" in s -> "↗"
            "chếch trái" in s || "nhẹ trái" in s || "slight left" in s -> "↖"
            "phải" in s || "right" in s -> "→"
            "trái" in s || "left" in s -> "←"
            "vòng xuyến" in s || "roundabout" in s -> "↻"
            else -> "↑"
        }
    }
}

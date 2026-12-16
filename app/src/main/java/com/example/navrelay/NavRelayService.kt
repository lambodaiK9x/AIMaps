package com.example.navrelay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.Looper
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

/** Đổi icon app bằng cách bật đúng 1 activity-alias, tắt các alias còn lại. */
object IconSwitcher {
    val ALIASES = listOf(
        "Reroute", "Right", "Left", "SlightRight", "SlightLeft",
        "ForkRight", "ForkLeft", "Straight", "Roundabout", "UTurn"
    )

    fun switchTo(ctx: Context, name: String) {
        val pm = ctx.packageManager
        val target = ComponentName(ctx, "com.example.navrelay.alias.$name")
        // Bật alias mới TRƯỚC, rồi mới tắt các alias khác (luôn có ít nhất 1 alias bật)
        pm.setComponentEnabledSetting(
            target, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP
        )
        for (a in ALIASES) {
            if (a == name) continue
            pm.setComponentEnabledSetting(
                ComponentName(ctx, "com.example.navrelay.alias.$a"),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        }
    }
}

class NavRelayService : NotificationListenerService() {

    companion object {
        // Điền package thật của AI Maps (xem Logcat, tag "NavRelay"). Để trống thì dò theo tên app.
        const val TARGET_PACKAGE = ""
        const val TARGET_LABEL = "AI Maps"

        // Chỉ relay khi vượt các mốc khoảng cách này (mét), tránh band rung liên tục.
        private val STEPS = intArrayOf(1000, 500, 200, 100, 50)

        // Chờ một chút sau khi đổi icon rồi mới đăng thông báo, để Honor Health kịp đọc icon mới.
        private const val ICON_DELAY_MS = 600L
    }

    private val handler = Handler(Looper.getMainLooper())
    private var lastAlias = ""
    private var lastStreet = ""
    private var lastBucket = -1

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg == packageName) return

        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()

        if (TARGET_PACKAGE.isEmpty()) Log.d("NavRelay", "pkg=$pkg title=$title text=$text")
        if (!isTarget(pkg) || title.isBlank()) return

        val (arrow, alias) = maneuverFor(title)
        val meters = parseMeters(title)
        val bucket = if (meters == null) -1 else STEPS.count { meters <= it }

        // Dòng phụ đôi khi là "Camera AI · 80 m": bỏ qua khi so sánh để khỏi relay lặp
        val street = if (text.startsWith("Camera", ignoreCase = true)) lastStreet else text

        if (alias == lastAlias && street == lastStreet && bucket == lastBucket) return
        val aliasChanged = alias != lastAlias
        lastAlias = alias
        lastStreet = street
        lastBucket = bucket

        val icon = sbn.notification.smallIcon
        val relay = { RelayNotifier.post(this, "$arrow $title", text, icon) }

        if (aliasChanged) {
            try {
                IconSwitcher.switchTo(this, alias)
            } catch (e: Exception) {
                Log.w("NavRelay", "Không đổi được icon app: $e")
            }
            handler.postDelayed(relay, ICON_DELAY_MS)
        } else {
            relay()
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (isTarget(sbn.packageName)) {
            lastAlias = ""
            lastStreet = ""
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

    /** Trả về (ký tự mũi tên cho tiêu đề, tên alias/icon app). Thứ tự kiểm tra rất quan trọng. */
    private fun maneuverFor(title: String): Pair<String, String> {
        val s = title.lowercase()
        return when {
            "định tuyến" in s || "reroute" in s || "recalculat" in s -> "↻" to "Reroute"
            "vòng xuyến" in s || "roundabout" in s -> "↻" to "Roundabout"
            "quay đầu" in s || "u-turn" in s -> "↩" to "UTurn"
            "nhánh phải" in s || "keep right" in s || "fork right" in s -> "↗" to "ForkRight"
            "nhánh trái" in s || "keep left" in s || "fork left" in s -> "↖" to "ForkLeft"
            "chếch phải" in s || "nhẹ phải" in s || "slight right" in s -> "↗" to "SlightRight"
            "chếch trái" in s || "nhẹ trái" in s || "slight left" in s -> "↖" to "SlightLeft"
            "phải" in s || "right" in s -> "→" to "Right"
            "trái" in s || "left" in s -> "←" to "Left"
            else -> "↑" to "Straight"
        }
    }
}

package com.example.navrelay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.pm.ServiceInfo
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/**
 * Callback của NotificationListenerService chạy trên main thread nên trạng thái bên dưới không cần khóa.
 */
class NavRelayService : NotificationListenerService() {

    private class Payload(
        val title: String, val body: String, val icon: Icon?, var alert: Boolean,
        val info: String, val t0: Long
    )

    companion object {
        // Điền package thật của AI Maps (xem Logcat, tag "NavRelay"). Để trống thì dò theo tên app.
        const val TARGET_PACKAGE = ""
        const val TARGET_LABEL = "AI Maps"

        // AI Maps đôi khi gỡ rồi đăng lại thông báo: chờ chừng này ms mới coi là dẫn đường đã kết thúc
        private const val END_DELAY_MS = 3000L
        private const val KEEP_CHANNEL = "keep_alive"
        private const val KEEP_ID = 3001

        /** Để màn hình cài đặt bật/tắt giữ chạy nền ngay lập tức. */
        var instance: NavRelayService? = null

        private val DIST_RE = Regex("""(\d+(?:[.,]\d+)?)\s*(km|m)\b""", RegexOption.IGNORE_CASE)
    }

    private val handler = Handler(Looper.getMainLooper())
    private val targetCache = HashMap<String, Boolean>()
    private val iconIdCache = HashMap<String, String>()

    // Trạng thái đọc từ AI Maps
    private var lastIconId = ""
    private var lastStreet = ""
    private var lastFingerprint = ""
    private var lastBucket = -1
    private var lastSentMeters = Int.MAX_VALUE

    // Trạng thái gửi (chỉ dùng cho chế độ gộp theo giãn cách)
    private var lastSendAt = 0L
    private var pending: Payload? = null

    private val flushRunnable = Runnable { pending?.let { doSend(it) } }
    private val endRunnable = Runnable { endNavigation() }

    /** Dịch vụ tiền cảnh giúp máy ít đóng băng app khi tắt màn hình. */
    fun updateKeepAlive() {
        try {
            if (!Config.keepAlive(this) || !Config.enabled(this)) {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                return
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(KEEP_CHANNEL, "Chạy nền", NotificationManager.IMPORTANCE_MIN)
            )
            val n = NotificationCompat.Builder(this, KEEP_CHANNEL)
                .setSmallIcon(R.drawable.ic_nav_straight)
                .setContentTitle("Nav Relay đang chờ chỉ đường")
                .setOngoing(true)
                .build()
            ServiceCompat.startForeground(this, KEEP_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } catch (e: Exception) {
            EventLog.add("NỀN   không bật được giữ chạy nền: ${e.javaClass.simpleName}")
        }
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onListenerConnected() {
        instance = this
        updateKeepAlive()
        // Vừa kết nối lại (sau khi bị hệ thống tắt/bật): xử lý ngay thông báo AI Maps đang có
        try {
            activeNotifications?.forEach { onNotificationPosted(it) }
        } catch (e: Exception) {
            Log.w("NavRelay", "Đọc thông báo đang có lỗi: $e")
        }
    }

    override fun onListenerDisconnected() {
        instance = null
        try {
            requestRebind(ComponentName(this, NavRelayService::class.java))
        } catch (e: Exception) {
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!isTarget(sbn.packageName) || !Config.enabled(this)) return
        handler.removeCallbacks(endRunnable)
        val t0 = SystemClock.elapsedRealtime()
        val lag = System.currentTimeMillis() - sbn.postTime

        val n = sbn.notification
        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val sub = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        if (title.isBlank()) return

        val mode = Config.mode(this)
        val m = DIST_RE.find(title)
        val distText = m?.value.orEmpty()
        val meters: Int? = m?.let {
            val v = it.groupValues[1].replace(',', '.').toDouble()
            if (it.groupValues[2].equals("km", ignoreCase = true)) (v * 1000).toInt() else v.toInt()
        }

        // Nhận diện icon chỉ dẫn (học icon mới nếu chưa có)
        val guessGlyph = Maneuver.glyphFor(title)
        val guessName = Maneuver.nameFor(title)
        val entry = resolveIcon(n.smallIcon, title, guessName, guessGlyph)
        if (entry != null && !entry.enabled) {
            EventLog.add("TẮT   ${title} (icon '${entry.name}' đang tắt)")
            return
        }
        val iconId = entry?.id ?: "none:$guessGlyph"
        val glyph = entry?.glyph ?: guessGlyph
        val name = entry?.name ?: guessName

        // Dòng phụ đôi khi là "Camera AI · 80 m": bỏ qua, giữ tên đường trước đó
        val first = text.substringBefore(" · ").trim()
        val street = if (first.startsWith("Camera", ignoreCase = true)) lastStreet else first

        val newManeuver = iconId != lastIconId || street != lastStreet
        val fingerprint = "$iconId|$title|$text|$sub"
        val changed = fingerprint != lastFingerprint
        lastFingerprint = fingerprint

        val bucket = if (mode == Config.MODE_MILESTONE && meters != null) {
            val marks = Config.milestones(this)
            marks.count { meters <= it }
        } else -1

        val reason: String? = when {
            newManeuver -> "chỉ dẫn mới"
            mode == Config.MODE_MILESTONE -> if (bucket > lastBucket) "qua mốc" else null
            mode == Config.MODE_STEP ->
                if (meters != null && lastSentMeters - meters >= Config.step(this)) "đủ bước" else null
            else -> if (changed) "đổi nội dung" else null
        }
        if (newManeuver) {
            lastIconId = iconId
            lastStreet = street
        }
        if (reason == null) {
            EventLog.add("BỎ    $title (chưa tới mốc/bước hoặc không đổi)")
            return
        }
        lastBucket = bucket
        lastSentMeters = meters ?: Int.MAX_VALUE

        val outTitle = Templates.render(Config.titleTpl(this), title, glyph, name, title, text, sub, distText)
        val outBody = Templates.render(Config.textTpl(this), text, glyph, name, title, text, sub, distText)

        // Chỉ dẫn mới, mốc, bước, và chế độ tức thì: gửi ngay. Chỉ chế độ gộp mới chờ giãn cách.
        val urgent = newManeuver || mode != Config.MODE_COALESCE
        val alert = newManeuver || mode == Config.MODE_MILESTONE || mode == Config.MODE_STEP ||
            Config.alertEveryUpdate(this)
        val screen = if (getSystemService(PowerManager::class.java).isInteractive) "bật" else "tắt"
        val info = "[$reason] màn hình $screen, trễ hệ thống ${lag}ms"
        dispatch(Payload(outTitle, outBody, n.smallIcon, alert, info, t0), urgent)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (isTarget(sbn.packageName)) handler.postDelayed(endRunnable, END_DELAY_MS)
    }

    private fun endNavigation() {
        handler.removeCallbacks(flushRunnable)
        pending = null
        lastIconId = ""
        lastStreet = ""
        lastFingerprint = ""
        lastBucket = -1
        lastSentMeters = Int.MAX_VALUE
        RelayNotifier.clear(this)
        EventLog.add("KẾT THÚC dẫn đường, đã xóa thông báo")
    }

    /** Chế độ gộp: giữ bản mới nhất, gửi khi đủ giãn cách. Các chế độ khác: gửi ngay. */
    private fun dispatch(p: Payload, urgent: Boolean) {
        pending?.let { if (it.alert) p.alert = true }
        pending = p
        handler.removeCallbacks(flushRunnable)
        val wait = lastSendAt + Config.minIntervalMs(this) - SystemClock.elapsedRealtime()
        if (urgent || wait <= 0) {
            doSend(p)
        } else {
            handler.postDelayed(flushRunnable, wait)
        }
    }

    private fun doSend(p: Payload) {
        handler.removeCallbacks(flushRunnable)
        pending = null
        lastSendAt = SystemClock.elapsedRealtime()
        RelayNotifier.post(this, p.title, p.body, p.icon, p.alert)
        EventLog.add("GỬI   ${p.info}, xử lý ${SystemClock.elapsedRealtime() - p.t0}ms → ${p.title}")
    }

    /** Tìm icon trong kho, chưa có thì học (nếu đang bật học). Trả về null nếu không nhận diện được. */
    private fun resolveIcon(icon: Icon?, title: String, guessName: String, guessGlyph: String): IconEntry? {
        if (icon == null) return null
        val key = icon.toString()
        val isRes = key.contains("RESOURCE")
        if (isRes) {
            val cachedId = iconIdCache[key]
            if (cachedId != null) {
                val e = IconStore.get(this, cachedId)
                if (e != null) return e
            }
        }
        val r = IconRender.analyze(this, icon) ?: return null
        if (isRes) iconIdCache[key] = r.sig
        val existing = IconStore.get(this, r.sig)
        if (existing != null) return existing
        if (!Config.learn(this)) return null
        EventLog.add("HỌC   icon mới ${r.sig}: '$guessName' $guessGlyph")
        return IconStore.learn(this, r.sig, r.thumb, title, guessName, guessGlyph)
    }

    /** Kết quả được nhớ lại theo package để không phải dò tên app mỗi lần có thông báo. */
    private fun isTarget(pkg: String): Boolean {
        if (pkg == packageName) return false
        return targetCache.getOrPut(pkg) { computeIsTarget(pkg) }
    }

    private fun computeIsTarget(pkg: String): Boolean {
        if (TARGET_PACKAGE.isNotEmpty()) return pkg == TARGET_PACKAGE
        return try {
            val pm = packageManager
            val label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            Log.d("NavRelay", "pkg=$pkg label=$label")
            label.contains(TARGET_LABEL, ignoreCase = true)
        } catch (e: Exception) {
            false
        }
    }
}

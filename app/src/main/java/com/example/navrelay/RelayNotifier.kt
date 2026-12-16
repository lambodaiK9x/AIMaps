package com.example.navrelay

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.graphics.drawable.Icon
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat

/** Đăng thông báo "sạch" (không ongoing) để Honor Health chuyển sang band. */
object RelayNotifier {
    const val CHANNEL_ID = "nav_relay"
    const val RELAY_ID = 1001

    private var channelReady = false

    /** alert = true: rung/báo như thông báo mới; false: cập nhật êm (không báo lại). */
    fun post(ctx: Context, title: String, text: String, icon: Icon? = null, alert: Boolean = true) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!channelReady) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Chỉ đường", NotificationManager.IMPORTANCE_HIGH)
            )
            channelReady = true
        }
        val b = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setOnlyAlertOnce(!alert)
            .setAutoCancel(true)

        // Chép small icon (mũi tên) của AI Maps sang thông báo trên điện thoại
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

package com.example.navrelay

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
        }

        root.addView(TextView(this).apply {
            text = "Nav Relay: đọc thông báo AI Maps và đăng lại để Honor Health đẩy sang band"
            textSize = 16f
        })

        fun button(label: String, onClick: () -> Unit) = root.addView(Button(this).apply {
            text = label
            setOnClickListener { onClick() }
        })

        button("1. Cấp quyền đọc thông báo") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        button("2. Cấp quyền đăng thông báo") {
            if (Build.VERSION.SDK_INT >= 33) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
        }
        button("3. Gửi thử sang band") {
            RelayNotifier.post(this, "→ 429 m · Rẽ phải", "Đường Lạc Long Quân")
        }

        setContentView(root)
    }
}

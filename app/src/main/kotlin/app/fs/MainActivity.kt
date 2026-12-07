package app.fs

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout

class MainActivity : Activity() {
    private lateinit var btn: Button
    private val sync: () -> Unit = { btn.text = if (ServerService.running) "DURDUR" else "BAŞLAT" }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        btn = Button(this)
        btn.setOnClickListener {
            if (!Environment.isExternalStorageManager()) {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
            } else {
                if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
                ServerService.toggle(this)
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            addView(btn)
        })
    }

    override fun onResume() {
        super.onResume()
        ServerService.listeners.add(sync)
        sync()
    }

    override fun onPause() {
        ServerService.listeners.remove(sync)
        super.onPause()
    }
}

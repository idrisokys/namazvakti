package app.fs

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (!Environment.isExternalStorageManager())
            startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
        val t = TextView(this).apply { textSize = 20f; gravity = Gravity.CENTER }
        val btn = Button(this)
        fun refresh() {
            btn.text = if (ServerService.running) "KAPAT" else "AÇ"
            t.text = if (ServerService.running) ServerService.url else ""
        }
        btn.setOnClickListener {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
            ServerService.toggle(this)
            btn.postDelayed({ refresh() }, 400)
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(t)
            addView(btn)
        })
        refresh()
    }
}

package app.fs

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Color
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
        val t = TextView(this).apply { textSize = 16f; gravity = Gravity.CENTER; setTextColor(Color.WHITE); setPadding(32, 0, 32, 0); setTextIsSelectable(true) }
        val btn = Button(this)
        fun refresh() {
            btn.text = if (ServerService.running) "KAPAT" else "AÇ"
            t.text = if (ServerService.running) ServerService.url +
                "\n\nMac'ten gönder:\nrclone copy ~/KLASOR \":webdav,url='${ServerService.url}',vendor=other:KLASOR\" --transfers 8 -P"
            else ""
        }
        btn.setOnClickListener {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
            ServerService.toggle(this)
            btn.postDelayed({ refresh() }, 400)
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            addView(t)
            addView(btn)
        })
        refresh()
    }
}

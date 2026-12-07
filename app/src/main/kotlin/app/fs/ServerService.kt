package app.fs

import android.app.*
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Environment
import android.os.IBinder
import android.os.PowerManager
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface

class ServerService : Service() {
    companion object {
        @Volatile var running = false
        @Volatile var url = ""
        fun toggle(c: Context) {
            val i = Intent(c, ServerService::class.java)
            if (running) c.stopService(i) else c.startForegroundService(i)
        }
    }

    private var server: FileServer? = null
    private var cpu: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(i: Intent?): IBinder? = null

    @Suppress("DEPRECATION")
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        url = "http://" + (NetworkInterface.getNetworkInterfaces().toList()
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress ?: "?") + ":8080"
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("s", "Sunucu", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "s").setContentTitle(url)
            .setSmallIcon(android.R.drawable.ic_menu_share).build())
        try {
            server = FileServer(File(Environment.getExternalStorageDirectory(), "server").also { it.mkdirs() }).also { it.start() }
        } catch (e: Exception) { stopSelf(); return START_NOT_STICKY }
        cpu = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fs:cpu").apply { acquire() }
        wifi = getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "fs:wifi").apply { acquire() }
        running = true
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        server?.stop()
        cpu?.release()
        wifi?.release()
    }
}

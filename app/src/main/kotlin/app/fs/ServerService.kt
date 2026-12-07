package app.fs

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Environment
import android.os.IBinder
import android.os.PowerManager
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.CopyOnWriteArrayList

class ServerService : Service() {
    companion object {
        @Volatile var running = false
        val listeners = CopyOnWriteArrayList<() -> Unit>()

        fun toggle(c: Context) {
            val i = Intent(c, ServerService::class.java)
            if (running) c.stopService(i)
            else if (Environment.isExternalStorageManager()) c.startForegroundService(i)
        }

        private fun changed() = listeners.forEach { it() }
    }

    private var server: FileServer? = null
    private var cpu: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(i: Intent?): IBinder? = null

    @Suppress("DEPRECATION")
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        // startForegroundService çağrısından sonra 5 sn içinde startForeground şart: ilk iş bu.
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("s", "Sunucu", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "s")
            .setContentTitle("http://${ip()}:8080")
            .setSmallIcon(android.R.drawable.ic_menu_share).build())
        if (server != null) return START_NOT_STICKY // çift dokunuşta ikinci sunucu açılmaz
        try {
            server = FileServer(File(Environment.getExternalStorageDirectory(), "server").also { it.mkdirs() }).also { it.start() }
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        cpu = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fs:cpu").apply { acquire() }
        wifi = getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "fs:wifi").apply { acquire() }
        running = true
        changed()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        server?.stop()
        server = null
        if (cpu?.isHeld == true) cpu?.release()
        if (wifi?.isHeld == true) wifi?.release()
        changed()
    }

    // Önce wlan arayüzü; arayüz listesi null dönerse veya hata olursa "?".
    private fun ip(): String = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .sortedBy { !it.name.startsWith("wlan") }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress ?: "?"
    } catch (_: Exception) { "?" }
}

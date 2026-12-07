package app.fs

import android.os.Environment
import android.service.quicksettings.TileService
import android.service.quicksettings.Tile as QsTile

class Tile : TileService() {
    override fun onStartListening() = paint(ServerService.running)

    override fun onClick() {
        val on = !ServerService.running && Environment.isExternalStorageManager()
        ServerService.toggle(this)
        paint(on)
    }

    private fun paint(on: Boolean) {
        val t = qsTile ?: return
        t.state = if (on) QsTile.STATE_ACTIVE else QsTile.STATE_INACTIVE
        t.updateTile()
    }
}

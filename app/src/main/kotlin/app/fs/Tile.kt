package app.fs

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class Tile : TileService() {
    override fun onStartListening() = paint(ServerService.running)

    override fun onClick() {
        val on = !ServerService.running
        ServerService.toggle(this)
        paint(on)
    }

    private fun paint(on: Boolean) = qsTile?.run {
        state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        updateTile()
    } ?: Unit
}

package com.omniread.app.tile

import android.content.Intent
import android.service.quicksettings.TileService
import com.omniread.app.MainActivity

/** Quick Settings tile (feature #31): opens OmniRead reader from the shade. */
class ReaderTileService : TileService() {
    override fun onClick() {
        super.onClick()
        val intent =
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra("open_reader", true)
            }
        startActivityAndCollapse(intent)
    }

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            label = "OmniRead"
            state = android.service.quicksettings.Tile.STATE_INACTIVE
            updateTile()
        }
    }
}

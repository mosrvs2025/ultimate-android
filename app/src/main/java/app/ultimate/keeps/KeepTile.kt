package app.ultimate.keeps

import android.service.quicksettings.TileService

/** Pull down and tap: this moment is kept. */
class KeepTile : TileService() {
    override fun onClick() { super.onClick(); Keeps.get(this).saveSeen() }
}

package app.ultimate.capture

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Pull down and tap: record the screen, or film with the screen off. Tap again to stop. */
abstract class CaptureTile(private val mode: Mode) : TileService() {
    override fun onStartListening() { super.onStartListening(); refresh() }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val now = Capture.state.value
        if (now.rewind && mode == Mode.Camera) { android.widget.Toast.makeText(this, "Turn off Rewind first", android.widget.Toast.LENGTH_SHORT).show(); return }
        if (now.busy) { Capture.press(this, tidy = true); if (!now.rewind) qsTile?.apply { state = Tile.STATE_INACTIVE; updateTile() }; return }
        val go = {
            val i = Capture.begin(mode, this)
            if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 140 + mode.ordinal, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)) else @Suppress("DEPRECATION") startActivityAndCollapse(i)
        }
        // Starting takes an unlocked phone; stopping never does.
        if (isLocked) unlockAndRun { go() } else go()
    }

    private fun refresh() { val s = Capture.state.value; val mine = s.busy && s.mode == mode; qsTile?.apply { state = if (mine) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; subtitle = if (mine && s.rewind) "Save last ${s.back} s" else if (mine) "Tap to stop" else if (mode == Mode.Screen) "Tap to record" else "Works screen off"; updateTile() } }
}

class ScreenTile : CaptureTile(Mode.Screen)
class CameraTile : CaptureTile(Mode.Camera)

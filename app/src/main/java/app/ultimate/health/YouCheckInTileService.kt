package app.ultimate.health

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.ultimate.MainActivity

/**
 * "Check in" Quick Settings tile: pull down from anywhere and tap to jump straight into You > Today's check-in.
 * Needs only `BIND_QUICK_SETTINGS_TILE` on the manifest service entry (no new permissions, works fully offline).
 * Never displays personal journal content on the lock screen.
 */
class YouCheckInTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_TOOL, "timeline")
            .putExtra(MainActivity.EXTRA_SOURCE, "checkin")
        if (Build.VERSION.SDK_INT >= 34) {
            val pi = PendingIntent.getActivity(
                this,
                REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun refresh() {
        val tile = qsTile ?: return
        // A shortcut needs no journal access, even while unlocked. Avoid Keystore I/O on the main thread.
        tile.state = Tile.STATE_INACTIVE
        tile.subtitle = "Tap to check in"
        tile.updateTile()
    }

    private companion object {
        const val REQUEST_CODE = 263
    }
}

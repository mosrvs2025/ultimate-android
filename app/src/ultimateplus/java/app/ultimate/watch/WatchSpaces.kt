package app.ultimate.watch

import android.os.Handler
import android.os.Looper
import androidx.compose.ui.graphics.toArgb
import app.ultimate.UltimateApp
import app.ultimate.air.SpaceWire
import app.ultimate.air.WristSpace
import app.ultimate.air.WristSpaces
import app.ultimate.launcher.LauncherRepo
import app.ultimate.launcher.goSpaceFromAfar
import app.ultimate.launcher.spacesForWatch
import app.ultimate.orb.Fresh

/** The phone's home screens, picked from the wrist. Stepping into one needs "Watch controls the phone". */
internal object WatchSpaces {
    fun receive(app: UltimateApp, text: String): Boolean {
        val to = SpaceWire.readGo(text); if (text != SpaceWire.ASK && to == null) return false
        Handler(Looper.getMainLooper()).post {
            val repo = LauncherRepo.shared(app); val may = WatchLink.enabled(app)
            if (to != null && may && repo.goSpaceFromAfar(to)) Fresh.did(app, "wrist-spaces")
            WatchLink.sendToWatch(app, SpaceWire.write(now(repo, may)))
        }
        return true
    }
    fun now(repo: LauncherRepo, may: Boolean): WristSpaces { val (at, all) = repo.spacesForWatch(); return WristSpaces(at, all.map { (id, name, colour) -> WristSpace(id, name, colour.toArgb()) }, may) }
}

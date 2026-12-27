package app.ultimate.watch

import android.media.AudioManager
import app.ultimate.UltimateApp
import app.ultimate.air.NowWire
import app.ultimate.orb.Fresh
import app.ultimate.orb.OrbMedia

/** Tells the watch what is playing and how loud, when it asks. Only looks, so it isn't behind "Watch controls the phone". */
object WatchNow {
    fun receive(app: UltimateApp, text: String, send: (String) -> Unit = { WatchLink.sendToWatch(app, it) }): Boolean {
        if (text != NowWire.ASK) return false
        Fresh.did(app, "orbit")
        val am = app.getSystemService(AudioManager::class.java); val (title, artist) = OrbMedia.titled(app) ?: ("" to "")
        send(NowWire.write(NowWire.Now(OrbMedia.playing(app), am.getStreamVolume(AudioManager.STREAM_MUSIC), am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), WatchLink.enabled(app), title, artist))); return true
    }
}

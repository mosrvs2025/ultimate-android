package app.ultimate.watch

import app.ultimate.UltimateApp
import app.ultimate.glance.Glance
import app.ultimate.inbox.Matters
import app.ultimate.inbox.MattersReader
import app.ultimate.inbox.NotificationCatcher
import app.ultimate.orb.Fresh

/** "Who needs me?" from the watch. Asked for with a press each time, so it isn't behind "Watch controls the phone"; the answer goes only to your own watch. */
object WatchGlance {
    fun receive(app: UltimateApp, text: String, send: (String) -> Unit = { WatchLink.sendToWatch(app, it) }): Boolean {
        if (text != Glance.ASK) return false
        Thread {
            Fresh.did(app, "glance")
            // Ultimate may have been woken by the question; Android needs a moment to tell it what is in the shade.
            var n = 0; while (!NotificationCatcher.listening && n++ < 15) Thread.sleep(200)
            send(if (!NotificationCatcher.listening || app.notificationLog.paused) Glance.OFF else runCatching { answer(app) }.getOrDefault(Glance.OFF))
        }.start()
        return true
    }
    internal fun answer(app: UltimateApp): String { val s = MattersReader.read(app); return Glance(s.matter.size, s.rest.size, Matters.names(s.matter).map { (n, c) -> if (c > 1) "$n ($c)" else n }).pack() }
}

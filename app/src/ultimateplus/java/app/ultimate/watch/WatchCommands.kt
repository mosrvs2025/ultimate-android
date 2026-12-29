package app.ultimate.watch

import app.ultimate.terminal.Ran
import app.ultimate.UltimateApp
import app.ultimate.air.CommandWire
import app.ultimate.air.WristCommand
import app.ultimate.air.WristCommands
import app.ultimate.air.WristRan
import app.ultimate.orb.Fresh
import app.ultimate.terminal.SavedCommand
import app.ultimate.terminal.SavedMath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference

/** Your saved commands, started from the wrist. Only the ones you marked for it, only while "Watch controls the phone" is on, and one at a time. */
internal object WatchCommands {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = AtomicReference<String?>(null)

    fun receive(app: UltimateApp, text: String): Boolean {
        val id = CommandWire.readRun(text); if (text != CommandWire.ASK && id == null) return false
        val may = WatchLink.enabled(app); val far = app.terminal.saved.far?.hosts().orEmpty().toMap()
        if (id == null) { WatchLink.sendToWatch(app, CommandWire.write(list(app.terminal.saved.all.value, far, may))); running.get()?.let { WatchLink.sendToWatch(app, CommandWire.busy(it)) }; return true }
        val c = pick(app.terminal.saved.all.value, id, may)
        if (c == null) { WatchLink.sendToWatch(app, CommandWire.write(list(app.terminal.saved.all.value, far, may))); return true }
        if (!running.compareAndSet(null, id)) { WatchLink.sendToWatch(app, CommandWire.busy(running.get() ?: id)); return true }
        WatchLink.sendToWatch(app, CommandWire.busy(id))
        scope.launch {
            val r = try { app.terminal.saved.run(c) } catch (e: Exception) { Ran(e.message ?: "It didn't work.", 1, 0) } finally { running.set(null) }
            Fresh.did(app, "wrist-commands"); WatchLink.sendToWatch(app, CommandWire.write(WristRan(id, r.code, r.seconds, SavedMath.tail(r.text, CommandWire.MOST - 2))))
        }
        return true
    }
    fun list(all: List<SavedCommand>, hosts: Map<String, String>, may: Boolean) = WristCommands(all.filter { it.wrist }.map { WristCommand(it.id, it.name, if (it.host.isEmpty()) "" else hosts[it.host] ?: "Host") }, may)
    fun pick(all: List<SavedCommand>, id: String, may: Boolean) = if (may) all.firstOrNull { it.id == id && it.wrist } else null
}

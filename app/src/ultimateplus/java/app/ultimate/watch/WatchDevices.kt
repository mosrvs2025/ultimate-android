package app.ultimate.watch

import app.ultimate.UltimateApp
import app.ultimate.mesh.MeshDevices
import app.ultimate.mesh.MeshManager
import app.ultimate.mesh.WatchDeviceList

/**
 * The watch's "My devices": the same list as the home screen's Devices card, with Ring, Flashlight and Start camera. The watch is
 * paired to this phone through Wear OS, so it acts as this phone would; each device still decides (Lend this phone, Can start this camera).
 */
object WatchDevices {
    fun receive(app: UltimateApp, text: String): Boolean {
        if (text == WatchDeviceList.ASK) { reply(app); return true }
        if (text == WatchDeviceList.START) {
            // A tap on the owner's own paired watch, like a tap here: start with the code this phone already has.
            val m = MeshManager.get(app)
            val code = m.store.loadCode()
            if (code == null) WatchLink.sendToWatch(app, WatchDeviceList.NO_CODE)
            else { m.start(code); android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ reply(app) }, 2_500) }
            return true
        }
        val (id, action) = WatchDeviceList.parse(text) ?: return false
        if (MeshDevices.devices.value.any { it.id == id && it.online }) MeshDevices.act(id, action)
        // Answer a moment later, so the list shows the flashlight or ringer that just changed.
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ reply(app) }, 1_200)
        return true
    }

    private fun reply(app: UltimateApp) {
        // Octopus Mesh registers the list when it exists; nothing yet means it was never started on this phone.
        MeshManager.get(app)
        WatchLink.sendToWatch(app, if (!MeshDevices.running.value) WatchDeviceList.OFF else WatchDeviceList.encode(MeshDevices.devices.value))
    }
}

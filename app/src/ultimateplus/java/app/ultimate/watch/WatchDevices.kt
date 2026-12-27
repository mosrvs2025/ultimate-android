package app.ultimate.watch

import app.ultimate.UltimateApp
import app.ultimate.home.QuickActions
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
            if (code == null) reply(app)
            else { m.start(code); android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ reply(app) }, 2_500) }
            return true
        }
        val (id, action) = WatchDeviceList.parse(text) ?: return false
        if (id == WatchDeviceList.PHONE) here(app, action)
        else if (MeshDevices.devices.value.any { it.id == id && it.online }) MeshDevices.act(id, action)
        // Answer a moment later, so the list shows the flashlight or ringer that just changed.
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ reply(app) }, 1_200)
        return true
    }

    private fun reply(app: UltimateApp) {
        // Octopus Mesh registers the list when it exists; nothing yet means it was never started on this phone.
        MeshManager.get(app)
        val on = MeshDevices.running.value; WatchLink.sendToWatch(app, if (on) WatchDeviceList.MESH_ON else if (MeshManager.get(app).store.loadCode() != null) WatchDeviceList.MESH_OFF else WatchDeviceList.MESH_NEW)
        WatchLink.sendToWatch(app, WatchDeviceList.encode(if (on) MeshDevices.devices.value else emptyList(), phone(app)))
    }

    /** This phone itself. The watch is linked to it already, so it needs no mesh. */
    internal fun phone(app: UltimateApp): MeshDevices.Device {
        val left = app.getSystemService(android.os.BatteryManager::class.java)?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 1..100 }
        return MeshDevices.Device(WatchDeviceList.PHONE, WatchEye.name(app), true, listOfNotNull("Your phone", left?.let { "$it%" }).joinToString(" · "), camOn = false, torchOn = QuickActions.torchOn, ringing = app.sendServer.actions.ringing, lends = true)
    }

    private fun here(app: UltimateApp, a: MeshDevices.Action) { when (a) {
        MeshDevices.Action.Ring -> app.sendServer.actions.ring(); MeshDevices.Action.StopRinging -> app.sendServer.actions.stopRing()
        MeshDevices.Action.TorchOn, MeshDevices.Action.TorchOff -> if (QuickActions.torchOn != (a == MeshDevices.Action.TorchOn)) QuickActions.toggleTorch(app)
        else -> Unit } }
}

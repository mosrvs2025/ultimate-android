package app.ultimate.mesh

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Your other devices on Octopus Mesh, for places outside the mesh screen (the home screen's Devices card). Octopus Mesh fills
 * this in when it exists (Ultimate+ only) and handles the actions; without it the list stays empty and [available] is false.
 */
object MeshDevices {
    data class Device(
        val id: String,
        val name: String,
        val online: Boolean,
        /** "Live · 75% · 2.1 m" and the like. */
        val line: String,
        val camOn: Boolean,
        val torchOn: Boolean,
        val ringing: Boolean,
        /** Whether that device lends its flashlight and ringer (Lend this phone is on there). */
        val lends: Boolean,
        /** Whether this phone is watching its camera now, and whether the live picture has arrived. */
        val watching: Boolean = false,
        val live: Boolean = false,
    )

    enum class Action { TorchOn, TorchOff, Ring, StopRinging, StartCamera, Watch, StopWatching }

    /** Draws a device's live camera picture (Ultimate+ only); null where there is no mesh. */
    @Volatile var liveView: (@androidx.compose.runtime.Composable (id: String, modifier: androidx.compose.ui.Modifier) -> Unit)? = null

    private val _devices = MutableStateFlow<List<Device>>(emptyList())
    val devices: StateFlow<List<Device>> = _devices
    /** True when Octopus Mesh is running on this phone. */
    val running = MutableStateFlow(false)
    @Volatile var available = false
    @Volatile var act: (id: String, action: Action) -> Unit = { _, _ -> }

    fun publish(list: List<Device>, on: Boolean) { available = true; _devices.value = list; running.value = on }

    /** One short line about a device: what its camera is doing, its battery and how far it is. */
    fun line(online: Boolean, camOn: Boolean, watching: Boolean, battery: Double?, metres: Double?, band: String?): String {
        if (!online) return "Out of reach"
        val cam = when { camOn && watching -> "Live"; camOn -> "Camera on"; else -> "Connected" }
        val pct = battery?.let { b -> "${(if (b <= 1.0) b * 100 else b).toInt().coerceIn(0, 100)}%" }
        val near = metres?.let { "%.1f m".format(java.util.Locale.ROOT, it) } ?: band
        return listOfNotNull(cam, pct, near).joinToString(" · ")
    }

    /** The source that opens Octopus Mesh straight on one device's hub, and reading it back. */
    fun hubSource(id: String) = "hub:$id"
    fun hubOf(source: String?): String? = source?.takeIf { it.startsWith("hub:") }?.removePrefix("hub:")?.takeIf { it.isNotBlank() }

    /** Online first, then by name; at most [max] shown on the card. */
    fun forCard(list: List<Device>, max: Int = 4): List<Device> = list.sortedWith(compareBy<Device>({ !it.online }, { it.name.lowercase() })).take(max)
}

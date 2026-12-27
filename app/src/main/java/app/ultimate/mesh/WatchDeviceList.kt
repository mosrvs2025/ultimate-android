package app.ultimate.mesh

/**
 * Your devices as the watch shows them: one line each, tab-separated (id, name, online, camera on, flashlight on, ringing, lends,
 * the short line). The watch app decodes the same format (wear/…/DevicesActivity.kt), so keep the two in step.
 */
object WatchDeviceList {
    const val ASK = "devices?"
    const val LIST = "devices:"
    const val DO = "device:"
    const val OFF = "devices:meshoff"
    /** The owner tapped Start on the watch: start Octopus Mesh with the code this phone already has. */
    const val START = "devices:start"
    /** Mesh is off and this phone has no code yet, so it can only be started on the phone. */
    const val NO_CODE = "devices:nocode"

    /** The phone the watch is linked to, always first in the list. */
    const val PHONE = "phone"
    /** Sent before the list: whether Octopus Mesh, which brings your other devices, is on. An older watch ignores it. */
    const val MESH_ON = "mesh:on"; const val MESH_OFF = "mesh:off"; const val MESH_NEW = "mesh:new"

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ')
    private fun b(v: Boolean) = if (v) "1" else "0"

    fun encode(list: List<MeshDevices.Device>, phone: MeshDevices.Device? = null): String = LIST + (listOfNotNull(phone) + MeshDevices.forCard(list, max = 8)).joinToString("\n") { d ->
        listOf(clean(d.id), clean(d.name), b(d.online), b(d.camOn), b(d.torchOn), b(d.ringing), b(d.lends), clean(d.line)).joinToString("\t")
    }

    /** "device:ring:<id>" and the like, from the watch; null for anything else. */
    fun parse(text: String): Pair<String, MeshDevices.Action>? {
        if (!text.startsWith(DO)) return null
        val (verb, id) = text.removePrefix(DO).split(':', limit = 2).takeIf { it.size == 2 && it[1].isNotBlank() } ?: return null
        val a = when (verb) {
            "ring" -> MeshDevices.Action.Ring; "ringstop" -> MeshDevices.Action.StopRinging
            "torchon" -> MeshDevices.Action.TorchOn; "torchoff" -> MeshDevices.Action.TorchOff
            "camera" -> MeshDevices.Action.StartCamera
            else -> return null
        }
        return id to a
    }
}

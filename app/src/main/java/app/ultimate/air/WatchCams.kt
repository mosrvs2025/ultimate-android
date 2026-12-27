package app.ultimate.air

/**
 * Cameras on the watch. While the watch's Cameras screen is up it says "cams:on" every few seconds (and "cams:off" when it goes);
 * the phone then opens every camera it can (your mesh cameras, and any screen or camera shared to it) and sends each new picture,
 * shrunk to watch size, on [FRAME_PATH]. With nothing to show it sends a status ([STATUS_PREFIX] + one of [Status]) instead.
 * The phone stops on its own once the watch stops asking, so a watch that dies or walks away never leaves cameras open.
 */
object WatchCams {
    /** Must match the watch's CamsActivity.FRAME_PATH. */
    const val FRAME_PATH = "/ultimate/cam"
    const val ON = "cams:on"
    const val OFF = "cams:off"
    /** This phone's own camera: open it, turn it round, take a photo. */
    const val PHONE = "cams:phone"; const val FLIP = "cams:flip"; const val SNAP = "cams:snap"
    /** The id its pictures go by. */
    const val PHONE_ID = "phone"
    const val STATUS_PREFIX = "camstatus:"
    /** How long one "cams:on" keeps the phone sending. The watch repeats it well within this. */
    const val KEEP_MS = 10_000L
    /** Pictures sent to the watch are at most this wide or tall. */
    const val MAX_SIDE = 360
    /** Cameras sent at once (a watch screen shows one or two). */
    const val MAX_CAMS = 4

    enum class Status(val key: String, val text: String) {
        MESH_OFF("meshoff", "Octopus Mesh is off on your phone. Open it there to reach your other cameras."),
        NONE("none", "No other cameras on. On a spare phone: Octopus Mesh › Use this phone as a camera."),
        TAP_PHONE("tapphone", "Look at your phone and tap the notification"),
        BUSY("busy", "Your phone's camera is already in use"),
        SAVED("saved", "Photo saved on your phone"),
        NOT_SAVED("notsaved", "That photo didn't work"),
        CONNECTING("connecting", "Connecting to your cameras…"),
    }

    fun status(s: Status) = STATUS_PREFIX + s.key
    fun parseStatus(text: String): Status? = text.removePrefix(STATUS_PREFIX).takeIf { text.startsWith(STATUS_PREFIX) }?.let { k -> Status.entries.firstOrNull { it.key == k } }

    data class Frame(val id: String, val name: String, val jpeg: ByteArray)

    /** One picture: "id\tname\n" then the JPEG bytes. */
    fun encode(id: String, name: String, jpeg: ByteArray): ByteArray {
        val head = (clean(id).take(32) + "\t" + clean(name).take(40) + "\n").toByteArray()
        return head + jpeg
    }

    fun decode(bytes: ByteArray): Frame? {
        val nl = bytes.indexOf('\n'.code.toByte()).takeIf { it in 1..200 } ?: return null
        val head = String(bytes, 0, nl).split('\t')
        if (head.size != 2 || head[0].isBlank()) return null
        val jpeg = bytes.copyOfRange(nl + 1, bytes.size)
        // A JPEG starts FF D8; anything else is not a picture.
        if (jpeg.size < 4 || jpeg[0] != 0xFF.toByte() || jpeg[1] != 0xD8.toByte()) return null
        return Frame(head[0], head[1].ifBlank { "Camera" }, jpeg)
    }

    /** The power of two to decode a [w]×[h] picture at: as small as possible while its longer side stays at least [MAX_SIDE] (then scaled exactly). */
    fun sample(w: Int, h: Int): Int { var s = 1; while (maxOf(w, h) / (s * 2) >= MAX_SIDE) s *= 2; return s }

    private fun clean(s: String) = s.filter { it >= ' ' && it != '\t' && it != '\u007f' }
}

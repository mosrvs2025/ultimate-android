package app.ultimate.mesh.home

import java.security.SecureRandom
import java.util.Base64

/**
 * Pairing a camera phone with the phone that will watch it, by scanning one QR code.
 *
 * The watching phone shows a QR with three things: the mesh pairing code (so both phones join the same encrypted mesh), its own
 * viewer key (the full public key, not the short code) and its name. The camera phone scans it, joins the mesh with that code and
 * approves exactly that key. The owner is holding both phones, so the scan *is* the approval: nothing to type, nothing to compare.
 * Anyone else still has to ask and be approved on the camera phone, as before.
 *
 * The QR carries the pairing code, so it is only ever shown on the owner's screen, on request, and never sent anywhere.
 */
object CameraPairing {
    const val PREFIX = "ultimate-cam:1;"
    /** Letters and digits that cannot be mistaken for one another when a code is read aloud or typed (no 0/O, 1/l/I). */
    private const val ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789"
    private val b64e = Base64.getUrlEncoder().withoutPadding()
    private val b64d = Base64.getUrlDecoder()

    data class Ticket(val code: String, val viewerKey: String, val viewerName: String) {
        /** The short code of the viewer's key, as both phones show it. */
        val fingerprint: String get() = ViewerAuth.fingerprint(b64d.decode(viewerKey))
    }

    fun encode(t: Ticket): String = PREFIX + "c=" + b64e.encodeToString(t.code.toByteArray()) + ";k=" + t.viewerKey + ";n=" + b64e.encodeToString(t.viewerName.take(40).toByteArray())

    /** The ticket in [text], or null if it is not a camera pairing QR or anything in it is unusable. */
    fun decode(text: String): Ticket? = runCatching {
        if (!text.startsWith(PREFIX)) return null
        val parts = text.removePrefix(PREFIX).split(';').mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        val code = String(b64d.decode(parts["c"] ?: return null)).trim()
        val key = parts["k"] ?: return null
        val keyBytes = b64d.decode(key)
        val name = String(b64d.decode(parts["n"] ?: "")).filterNot(Char::isISOControl).take(40)
        if (code.length < MIN_CODE || code.length > 200 || keyBytes.size !in 60..200) return null
        Ticket(code, key, name.ifBlank { "Unnamed device" })
    }.getOrNull()

    /** A fresh pairing code, about 80 bits ("abcd-efgh-jkmn-pqrs"), for a phone that has none yet. */
    fun newCode(random: SecureRandom = SecureRandom()): String =
        (1..4).joinToString("-") { (1..4).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("") }

    const val MIN_CODE = 6
}

/** Words for the simple camera screens. */
object EasyCameras {
    /** "Nobody is watching yet", "Z Flip6 is watching", "Z Flip6 and S21 Ultra are watching", "A, B and 2 more are watching". */
    fun watchers(names: List<String>): String {
        val n = names.distinct()
        return when (n.size) {
            0 -> "Nobody is watching yet"
            1 -> "${n[0]} is watching"
            2 -> "${n[0]} and ${n[1]} are watching"
            3 -> "${n[0]}, ${n[1]} and ${n[2]} are watching"
            else -> "${n[0]}, ${n[1]} and ${n.size - 2} more are watching"
        }
    }

    /** What the big line on the camera phone says. */
    fun headline(state: CameraState): String = when (state) {
        CameraState.Stopped -> "Camera off"
        CameraState.Starting -> "Starting the camera…"
        is CameraState.Live -> "Camera on"
        is CameraState.Reconnecting -> "Reconnecting…"
        is CameraState.Offline -> "No Wi-Fi, waiting"
        is CameraState.Error -> "Camera stopped"
    }

    /** The camera's age label for the viewing phone: "live", "2 s ago", or null when the picture is too old to show. */
    fun freshness(ageMs: Long): String? = when {
        ageMs < 1_500 -> "live"
        ageMs < 6_000 -> "${ageMs / 1000} s ago"
        else -> null
    }

    /**
     * What a connected device's card on My cameras shows. One state per card, so the screen never says two things at once:
     * LIVE (pictures arriving), CONNECTING (camera on, no picture yet or pictures paused), OFF (camera off on that phone; the last picture
     * stays, dimmed, if there was one), STOPPED (you closed it here; the camera may still be on).
     */
    enum class Card { LIVE, CONNECTING, OFF, STOPPED }

    /** [frameAgeMs] is the age of the newest picture from that device (null if none has come); [refused] means it said its camera is off. */
    fun card(camOn: Boolean, frameAgeMs: Long?, stoppedHere: Boolean, refused: Boolean = false): Card = when {
        !camOn || refused -> Card.OFF
        stoppedHere -> Card.STOPPED
        frameAgeMs != null && frameAgeMs < 6_000 -> Card.LIVE
        else -> Card.CONNECTING
    }

    fun cardStatus(c: Card): String = when (c) {
        Card.LIVE -> "Live"
        Card.CONNECTING -> "Connecting…"
        Card.OFF -> "Camera off"
        Card.STOPPED -> "Not watching"
    }

    /** The one line under a card whose camera is off: says exactly what to do, to you, on which phone. */
    fun offCue(device: String, asked: Boolean): String =
        if (asked) "Asked. On $device, tap Start camera. It shows up here by itself."
        else "Camera is off on $device. Tap Start camera on that phone, or ask it from here."
}

package app.ultimate.mesh.home

/**
 * Which network paths a camera may use. Pure (no Android, no DNS), so it is tested exactly.
 *
 * [LOCAL_ONLY] is the default: the camera answers only devices on the same LAN (private IPv4,
 * link-local, unique-local IPv6, loopback), never asks a public STUN server for its outside address, and never puts a public or
 * relayed address into a call. [PRIVATE_NETWORK] is the owner's choice per camera phone ("Away from home too"): it also
 * admits the addresses Tailscale gives the owner's own devices, and nothing else. The other rules stay: an approved viewer, no public address.
 */
enum class NetworkPolicy(val label: String) {
    LOCAL_ONLY("Only on this Wi-Fi"),
    /** Admits the CGNAT range Tailscale uses (100.64.0.0/10) and Tailscale's IPv6 range as well. */
    PRIVATE_NETWORK("This Wi-Fi and your Tailscale");

    /** Whether a public STUN server may be asked for this device's outside address. Never, under either policy: STUN reveals a public address. */
    val stunAllowed: Boolean get() = false

    /** Whether a device at [host] (a literal IP address, as the socket reports it) may use this camera. Anything unparseable is refused. */
    fun allowsPeer(host: String?): Boolean {
        val a = Addr.parse(host) ?: return false
        return a.isLan || (this == PRIVATE_NETWORK && a.isPrivateOverlay)
    }

    /** Whether an address in a call description (an ICE candidate or connection line) may stay in it. `.local` names are the browser-style hidden LAN addresses. */
    fun allowsCandidateAddress(addr: String): Boolean = addr.endsWith(".local", ignoreCase = true) || allowsPeer(addr)

    companion object {
        val DEFAULT = LOCAL_ONLY
        /** What the watching phone uses: its Tailscale address goes into the call only when the camera ([host]) is reached that way. */
        fun toWatch(host: String?) = if (LOCAL_ONLY.allowsPeer(host) || !PRIVATE_NETWORK.allowsPeer(host)) LOCAL_ONLY else PRIVATE_NETWORK
        fun of(name: String?) = entries.firstOrNull { it.name == name } ?: DEFAULT
    }

    /** A parsed literal IP address. */
    internal class Addr private constructor(private val v4: IntArray?, private val v6: IntArray?) {
        val isLan: Boolean get() = when {
            v4 != null -> v4[0] == 10 || v4[0] == 127 || (v4[0] == 172 && v4[1] in 16..31) || (v4[0] == 192 && v4[1] == 168) || (v4[0] == 169 && v4[1] == 254)
            v6 != null -> isLoopback6 || (v6[0] and 0xffc0) == 0xfe80 || ((v6[0] and 0xfe00) == 0xfc00 && !isTailscale6)
            else -> false
        }
        val isPrivateOverlay: Boolean get() = (v4 != null && v4[0] == 100 && v4[1] in 64..127) || isTailscale6
        private val isLoopback6 get() = v6 != null && v6.take(7).all { it == 0 } && v6[7] == 1
        private val isTailscale6 get() = v6 != null && v6[0] == 0xfd7a && v6[1] == 0x115c && v6[2] == 0xa1e0

        companion object {
            fun parse(raw: String?): Addr? {
                var s = raw?.trim()?.removePrefix("[")?.removeSuffix("]") ?: return null
                s = s.substringBefore('%')
                if (s.isEmpty()) return null
                if (':' !in s) return v4(s)?.let { Addr(it, null) }
                // IPv4-mapped (::ffff:a.b.c.d) is judged as the IPv4 address it carries.
                if (s.startsWith("::ffff:", ignoreCase = true) && '.' in s) return v4(s.substring(7))?.let { Addr(it, null) }
                return v6(s)?.let { Addr(null, it) }
            }
            private fun v4(s: String): IntArray? {
                val p = s.split('.')
                if (p.size != 4) return null
                val n = IntArray(4)
                for ((i, part) in p.withIndex()) {
                    if (part.isEmpty() || part.length > 3 || !part.all(Char::isDigit) || (part.length > 1 && part[0] == '0')) return null   // no leading zeros: some parsers read 010 as octal 8
                    n[i] = part.toInt()
                    if (n[i] > 255) return null
                }
                return n
            }
            private fun v6(s: String): IntArray? {
                if (!s.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' }) return null
                val halves = s.split("::")
                if (halves.size > 2) return null
                fun groups(t: String): List<Int>? {
                    if (t.isEmpty()) return emptyList()
                    val out = ArrayList<Int>()
                    for (g in t.split(':')) { if (g.isEmpty() || g.length > 4) return null; out += g.toInt(16) }
                    return out
                }
                val head = groups(halves[0]) ?: return null
                if (halves.size == 1) return if (head.size == 8) head.toIntArray() else null
                val tail = groups(halves[1]) ?: return null
                if (head.size + tail.size > 7) return null
                return (head + List(8 - head.size - tail.size) { 0 } + tail).toIntArray()
            }
        }
    }
}

/**
 * Keeps a WebRTC session description inside a [NetworkPolicy]: public, relayed and server-reflexive addresses are removed before it is sent or used.
 * It fails closed: lines are split the way libwebrtc splits them (`\r\n`, `\n` or a lone `\r`), and every candidate line that is not a plain,
 * allowed `host` candidate is dropped, however it is spelled. Connection, RTCP and origin lines with a disallowed address are blanked.
 */
object SdpPolicy {
    private val candidate = Regex("^a=candidate:\\S+\\s+\\d+\\s+\\S+\\s+\\d+\\s+(\\S+)\\s+\\d+\\s+typ\\s+(\\w+)", RegexOption.IGNORE_CASE)
    /** `c=IN IP4 x`, `a=rtcp:9 IN IP4 x` and `o=- 1 2 IN IP4 x`: any line that names an address after `IN IP4/IP6`. */
    private val addressLine = Regex("^((?:c=|o=|a=rtcp:)[^\\n]*?\\bIN\\s+IP([46])\\s+)(\\S+)(.*)$", RegexOption.IGNORE_CASE)

    fun filter(sdp: String, policy: NetworkPolicy): String {
        val out = ArrayList<String>()
        for (line in sdp.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            val trimmed = line.trimStart()
            if (trimmed.startsWith("a=candidate:", ignoreCase = true) || trimmed.startsWith("a=remote-candidates", ignoreCase = true)) {
                val c = candidate.find(trimmed)
                // srflx / prflx / relay always leave: they carry a public or relayed address. So does anything that does not parse.
                if (c != null && trimmed.startsWith("a=candidate:") && c.groupValues[2].equals("host", ignoreCase = true) && policy.allowsCandidateAddress(c.groupValues[1])) out += line
                continue
            }
            val a = addressLine.find(trimmed)
            if (a != null && !policy.allowsCandidateAddress(a.groupValues[3])) { out += a.groupValues[1] + (if (a.groupValues[2] == "4") "0.0.0.0" else "::") + a.groupValues[4]; continue }
            out += line
        }
        return out.joinToString("\r\n")
    }

    /** The addresses of the candidates in [sdp], for checks and for the camera screen. */
    fun candidateAddresses(sdp: String): List<String> = sdp.replace("\r\n", "\n").replace('\r', '\n').lineSequence().mapNotNull { candidate.find(it)?.groupValues?.get(1) }.toList()
}

package app.ultimate.mesh

/**
 * How your devices reach each other when they are not on the same Wi-Fi. Octopus Mesh listens on every network a phone has, so if
 * your devices share a private network of their own (Tailscale, or another VPN such as WireGuard or ZeroTier), each one's address on
 * it works from anywhere. Every device tells the others its addresses; each remembers them and, when a device is not around on the
 * local network, keeps trying them. Nothing goes through a server of Ultimate's: the frames are still sealed with your pairing code.
 * Plain arithmetic on address text, so it is tested.
 */
object Reach {
    enum class Via(val label: String, val rank: Int) {
        Tailscale("Tailscale", 0), Vpn("a VPN", 1), Local("this Wi-Fi", 2), Other("the internet", 3),
    }

    private fun octets(ip: String): IntArray? {
        val p = ip.trim().split('.')
        if (p.size != 4) return null
        val o = p.map { it.toIntOrNull()?.takeIf { v -> v in 0..255 } ?: return null }
        return o.toIntArray()
    }

    /**
     * What kind of network an IPv4 address belongs to: 100.64.0.0/10 is where Tailscale gives out addresses (carrier-grade NAT space,
     * which phones otherwise only see on mobile data, so [iface] settles it); private ranges are a local network, or a VPN when the
     * interface is a tunnel.
     */
    fun classify(ip: String, iface: String = ""): Via? {
        val o = octets(ip) ?: return null
        val tunnel = iface.startsWith("tun") || iface.startsWith("wg") || iface.startsWith("tailscale") || iface.startsWith("ppp") || iface.startsWith("zt")
        return when {
            o[0] == 127 || o[0] == 0 || (o[0] == 169 && o[1] == 254) || o[0] >= 224 -> null
            o[0] == 100 && o[1] in 64..127 -> if (iface.isEmpty() || tunnel || iface.startsWith("tailscale")) Via.Tailscale else null // mobile carrier NAT, not reachable
            o[0] == 10 || (o[0] == 172 && o[1] in 16..31) || (o[0] == 192 && o[1] == 168) -> if (tunnel) Via.Vpn else Via.Local
            else -> if (tunnel) Via.Vpn else null // a public address straight on a phone is mobile data: not reachable from outside
        }
    }

    /** This device's addresses worth telling the others, best first, from (interface, address) pairs. */
    fun advertise(interfaces: List<Pair<String, String>>): List<String> =
        interfaces.mapNotNull { (i, a) -> classify(a, i)?.let { a to it } }.distinctBy { it.first }.sortedBy { it.second.rank }.map { it.first }.take(6)

    fun encode(addrs: List<String>) = addrs.filter { octets(it) != null }.joinToString(",")
    fun decode(text: String?): List<String> = text.orEmpty().split(',').map { it.trim() }.filter { octets(it) != null }.distinct().take(6)

    /** Remembered addresses as stored: one device per line, "id<tab>a,b,c". */
    fun encodeBook(book: Map<String, List<String>>) = book.entries.joinToString("\n") { (id, a) -> id.replace('\t', ' ').replace('\n', ' ') + "\t" + encode(a) }
    fun decodeBook(text: String?): Map<String, List<String>> = text.orEmpty().lines().mapNotNull { l ->
        val t = l.indexOf('\t'); if (t <= 0) null else l.substring(0, t) to decode(l.substring(t + 1))
    }.filter { it.second.isNotEmpty() }.toMap()

    /**
     * Where to look for devices that are not here right now: every remembered address of every device not seen alive, private-network
     * addresses first, plus any typed by hand. Devices already here are left alone.
     */
    fun toTry(book: Map<String, List<String>>, alive: Set<String>, typed: List<String> = emptyList()): List<String> =
        (book.filterKeys { it !in alive }.values.flatten().sortedBy { classify(it)?.rank ?: 9 } + typed).distinct()

    /** How a device is being reached, from the address it is connected on. */
    fun via(host: String): Via = classify(host) ?: Via.Other
}

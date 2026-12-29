package app.ultimate.air

/** A QR code on its way to the watch: its little squares, not what it says. Pure, on both. */
class WristCode(val name: String, val n: Int, private val dark: BooleanArray) {
    init { require(n in 21..CodeWire.MOST && dark.size == n * n) }
    fun dark(x: Int, y: Int) = dark[y * n + x]
}

object CodeWire {
    private const val SAY = "qr:"
    /** More squares than this get too small to scan on a watch. */
    const val MOST = 57
    fun write(c: WristCode): String {
        val b = ByteArray((c.n * c.n + 7) / 8); for (i in 0 until c.n * c.n) if (c.dark(i % c.n, i / c.n)) b[i / 8] = (b[i / 8].toInt() or (1 shl i % 8)).toByte()
        return SAY + c.n + ":" + b.joinToString("") { "%02x".format(it) } + ":" + c.name.replace('\n', ' ').trim().take(24)
    }
    fun read(t: String): WristCode? { val p = t.removePrefix(SAY).takeIf { it != t }?.split(':', limit = 3) ?: return null; if (p.size != 3) return null
        val n = p[0].toIntOrNull()?.takeIf { it in 21..MOST } ?: return null; if (p[1].length != (n * n + 7) / 8 * 2) return null
        return runCatching { val b = p[1].chunked(2).map { it.toInt(16) }; WristCode(p[2], n, BooleanArray(n * n) { b[it / 8] shr it % 8 and 1 == 1 }) }.getOrNull() }
}

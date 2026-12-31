package app.ultimate.blades

/** What phone and watch say to each other in Beat Blades: the watch that its page is open, the phone what each cut was. */
object BladeWire {
    const val HERE = "blade:here"
    /** The watch says it every [EVERY] ms while its page is in front; after [LONG] without it the phone stops sending. */
    const val EVERY = 4_000L; const val LONG = 10_000L
    data class Cut(val right: Boolean, val good: Int, val combo: Int)
    /** [good]: 0 a mistake, 1 a cut, 2 a clean one. */
    fun cut(c: Cut) = "blade:cut:${if (c.right) 1 else 0}:${c.good.coerceIn(0, 2)}:${c.combo.coerceIn(0, 99_999)}"
    fun read(s: String): Cut? { val p = s.removePrefix("blade:cut:").takeIf { it != s }?.split(':') ?: return null; if (p.size != 3) return null; val n = p.map { it.toIntOrNull() ?: return null }; return if (n[0] in 0..1 && n[1] in 0..2 && n[2] in 0..99_999) Cut(n[0] == 1, n[1], n[2]) else null }
}

package app.ultimate.air

/** What the phone is playing, for the watch: asked for while the watch shows it, never sent by itself. Pure, on both. */
object NowWire {
    const val ASK = "now?"; private const val NOW = "now:"
    /** [able] is the phone's "Watch controls the phone": without it the buttons do nothing, and the watch says so. */
    data class Now(val playing: Boolean, val volume: Int, val most: Int, val able: Boolean, val title: String = "", val artist: String = "") { val level get() = if (most <= 0) 0f else (volume / most.toFloat()).coerceIn(0f, 1f) }
    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').trim().take(80)
    fun write(n: Now) = NOW + listOf(if (n.playing) "1" else "0", "${n.volume}", "${n.most}", if (n.able) "1" else "0", clean(n.title), clean(n.artist)).joinToString("\t")
    fun read(text: String): Now? { val p = text.removePrefix(NOW).takeIf { it != text }?.split('\t') ?: return null; if (p.size != 6) return null
        return Now(p[0] == "1", p[1].toIntOrNull() ?: return null, p[2].toIntOrNull() ?: return null, p[3] == "1", p[4], p[5]) }
}

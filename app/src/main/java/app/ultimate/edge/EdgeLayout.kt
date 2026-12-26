package app.ultimate.edge

/** Where the handle windows go. Pure sums, unit-tested. */
object EdgeLayout {
    /** The vertical spans (fractions of the height) the handles cover: neighbouring zones that are on merge into one strip. */
    fun spans(zones: Set<Zone>, split: ZoneSplit): List<Pair<Float, Float>> {
        val s = split.sane()
        val bounds = mapOf(Zone.TOP to (s.start to s.topEnd), Zone.MIDDLE to (s.topEnd to s.bottomStart), Zone.BOTTOM to (s.bottomStart to s.end))
        val out = mutableListOf<Pair<Float, Float>>()
        Zone.entries.filter { it in zones }.map { bounds.getValue(it) }.forEach { b ->
            val last = out.lastOrNull()
            if (last != null && last.second == b.first) out[out.lastIndex] = last.first to b.second else out.add(b)
        }
        return out
    }

    /** How many handle windows the settings make (what the battery check reports). */
    fun windowCount(s: EdgeSettings): Int = listOf(s.leftOn, s.rightOn).count { it } * spans(s.zonesOn, s.split).size + (if (s.top != TopPull.OFF) 1 else 0)

    /** The strip over the top edge, as wide as you chose. None on a phone lying on its side, where games and videos fill the screen. */
    fun top(t: TopPull, w: Int, h: Int, density: Float): Int? = when { t == TopPull.OFF || (w > h && h / density < 480) -> null; t == TopPull.LEFT -> w / 2; else -> w }
}

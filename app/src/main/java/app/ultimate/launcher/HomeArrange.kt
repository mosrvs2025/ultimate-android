package app.ultimate.launcher

import kotlin.math.abs
import kotlin.math.roundToInt

/** The parts of the home screen you can move and resize: the clock (with the lines under it), the cards and suggestions, and your apps. */
enum class HomePart(val label: String, val maxScale: Float) { Clock("Clock", 1.8f), Cards("Cards", 1.4f), Apps("Favourites", 1.5f) }

/**
 * Where a part sits: [x] from 0 (left) to 1 (right), or null for wherever the look puts it; [gap] is extra room above it in dp; [scale] is its size.
 * Everything is relative, so the same arrangement works on a folded and an unfolded screen.
 */
data class HomeSpot(val x: Float? = null, val gap: Int = 0, val scale: Float = 1f)

data class HomeArrange(val order: List<HomePart> = HomePart.entries, val spots: Map<HomePart, HomeSpot> = emptyMap()) {
    fun spot(p: HomePart) = spots[p] ?: HomeSpot()
    /** Kept to what is stored (a hundredth in size, a thousandth across), so it is the same after a restart. */
    fun with(p: HomePart, s: HomeSpot): HomeArrange {
        val r = s.copy(x = s.x?.let { (it * 1000).roundToInt() / 1000f }, scale = (s.scale * 100).roundToInt() / 100f)
        return copy(spots = if (r == HomeSpot()) spots - p else spots + (p to r))
    }
    val touched get() = this != HomeArrange()

    fun encode() = order.joinToString(";") { p -> val s = spot(p); "${p.name}:${s.x?.let { (it * 1000).roundToInt() } ?: ""}:${s.gap}:${(s.scale * 100).roundToInt()}" }

    companion object {
        const val MIN_SCALE = 0.7f
        const val MAX_GAP = 600

        /** Forgiving: an unknown or repeated part is skipped, a missing one goes at the end, and anything out of range is brought back in. */
        fun decode(text: String): HomeArrange {
            val order = ArrayList<HomePart>(); val spots = HashMap<HomePart, HomeSpot>()
            for (row in text.split(';')) {
                val f = row.split(':'); val p = HomePart.entries.firstOrNull { it.name == f[0] } ?: continue
                if (p in order) continue
                order += p
                val s = HomeSpot(f.getOrNull(1)?.toIntOrNull()?.let { (it / 1000f).coerceIn(0f, 1f) }, (f.getOrNull(2)?.toIntOrNull() ?: 0).coerceIn(0, MAX_GAP),
                    ((f.getOrNull(3)?.toIntOrNull() ?: 100) / 100f).coerceIn(MIN_SCALE, p.maxScale))
                if (s != HomeSpot()) spots[p] = s
            }
            return HomeArrange(order + (HomePart.entries - order.toSet()), spots)
        }
    }
}

/** A part as it is on screen now, in dp from the top of the home screen's column. */
data class PartBox(val top: Float, val height: Float)

/** What a drag or a pull on the corner comes to. Pure, so it can be tested. */
object ArrangeMath {
    /**
     * [part] was carried [dy] dp and let go. Past the middle of a neighbour, the two change places. Otherwise it stays where it was dropped: the room
     * above it grows or shrinks, and what is below stays put for as long as there is room for it ([free] is what is left at the bottom).
     */
    fun drop(a: HomeArrange, boxes: Map<HomePart, PartBox>, part: HomePart, dy: Float, free: Float, swaps: Boolean = true): HomeArrange {
        val me = boxes[part] ?: return a
        val shown = a.order.filter { it in boxes }
        val others = shown - part
        val centre = me.top + dy + me.height / 2
        val at = others.count { o -> boxes.getValue(o).let { it.top + it.height / 2 } < centre }
        val now = shown.indexOf(part)
        if (swaps && at != now) {
            val moved = others.toMutableList().apply { add(at, part) }.iterator()
            return a.copy(order = a.order.map { if (it in boxes) moved.next() else it }).with(part, a.spot(part).copy(gap = 0))
        }
        val mine = a.spot(part); val next = shown.getOrNull(now + 1)
        val below = next?.let { a.spot(it).gap } ?: 0
        val gap = (mine.gap + dy).coerceIn(0f, mine.gap + below + free.coerceAtLeast(0f)).roundToInt().coerceAtMost(HomeArrange.MAX_GAP)
        val out = a.with(part, mine.copy(gap = gap))
        return if (next == null) out else out.with(next, a.spot(next).copy(gap = (below - (gap - mine.gap)).coerceIn(0, HomeArrange.MAX_GAP)))
    }

    /** Sideways by [dx], with [room] dp to spare beside it. It clicks into the left, the middle and the right. */
    fun slide(x: Float, dx: Float, room: Float): Float {
        if (room < 8f) return x
        val to = (x + dx / room).coerceIn(0f, 1f)
        return listOf(0f, 0.5f, 1f).firstOrNull { abs(it - to) < 0.06f } ?: to
    }

    /** The size after the corner of a [w] by [h] part was pulled by [dx], [dy]; it stops growing when there is no room left below. */
    fun size(part: HomePart, scale: Float, w: Float, h: Float, dx: Float, dy: Float, free: Float): Float {
        if (w <= 0f || h <= 0f) return scale
        val want = scale * (1f + (dx / w + dy / h) / 2f)
        val fits = scale * (1f + free.coerceAtLeast(0f) / h)
        val s = want.coerceAtMost(fits.coerceAtLeast(scale)).coerceIn(HomeArrange.MIN_SCALE, part.maxScale)
        return if (abs(s - 1f) < 0.04f) 1f else s
    }
}

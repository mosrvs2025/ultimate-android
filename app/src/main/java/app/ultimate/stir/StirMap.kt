package app.ultimate.stir

import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max

/**
 * Where in a room something moves, from which lines between phones waver. Pure.
 *
 * A body disturbs a line most when it stands on it or close to it: when the way over the body is hardly longer than the straight one. Each place in the room
 * is scored by the lines it would disturb that do waver, and against those it would disturb that don't. This is the idea behind radio tomography. With two
 * phones there is one line and no place on it; from three on there is a rough one. It is a patch, never a shape, and two people make one or two patches.
 */
class StirMap(val phones: Map<String, Spot>, val across: Int = 32) {
    /** 0 to 1 over the room's longer side. */ data class Spot(val x: Float, val y: Float)
    /** [heat] row by row, 0 to 1. [at] is the likeliest place, or null when nothing moves or the lines don't say. */
    class Look(val heat: FloatArray, val at: Spot?, /** 0 to 1: how much better that place is than the rest. */ val sure: Float)

    private val lines = phones.keys.toList().let { k -> k.indices.flatMap { i -> (i + 1 until k.size).map { j -> key(k[i], k[j]) } } }
    /** How much a body at each place disturbs each line. */
    private val touch = lines.associateWith { l -> val (a, b) = l.split('|').map { phones.getValue(it) }; val d = hypot(a.x - b.x, a.y - b.y); FloatArray(across * across) { i -> val x = (i % across + 0.5f) / across; val y = (i / across + 0.5f) / across
        val longer = hypot(x - a.x, y - a.y) + hypot(x - b.x, y - b.y) - d; exp(-longer / 0.05f) } }

    /** [levels]: per line ([key]) how much it wavers, as in [Stir.level]. Lines that aren't known are left out. */
    fun look(levels: Map<String, Float>): Look { val n = across * across; val heat = FloatArray(n); val known = lines.filter { it in levels }; val on = known.associateWith { (levels.getValue(it) / 1.6f).coerceIn(0f, 1f) }
        if (known.none { levels.getValue(it) >= 1f }) return Look(heat, null, 0f)
        var top = 0f; var most = -1
        for (i in 0 until n) { var yes = 0f; var no = 0f; for (l in known) { val t = touch.getValue(l)[i]; val v = on.getValue(l); yes += t * v; no += t * (1 - v) + (1 - t) * v * 0.55f }; heat[i] = max(0f, yes - 0.6f * no); if (heat[i] > top) { top = heat[i]; most = i } }
        if (known.size < 3 || most < 0 || top < 0.05f) { if (top > 0) for (i in 0 until n) heat[i] /= top; return Look(heat, null, 0f) }
        // The middle of the best patch, not its single best square.
        var x = 0f; var y = 0f; var w = 0f; var wide = 0; for (i in 0 until n) { heat[i] /= top; if (heat[i] > 0.7f) { val q = heat[i] - 0.7f; x += q * (i % across + 0.5f); y += q * (i / across + 0.5f); w += q; wide++ } }
        return Look(heat, Spot(x / w / across, y / w / across), (1f - wide / (n * 0.25f)).coerceIn(0f, 1f)) }

    companion object { fun key(a: String, b: String) = if (a < b) "$a|$b" else "$b|$a" }
}

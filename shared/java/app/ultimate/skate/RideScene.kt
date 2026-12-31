package app.ultimate.skate

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

/** Where he stands on the picture: his middle, how wide he is, and how he's tilted, in degrees. */
class Rider(val at: Offset, val size: Float, val tilt: Float)

/** The ride as seen from behind, drawn flat with its own perspective: light enough for a watch. The big screen draws the same place in real 3D. */
class RideScene {
    private var camX = 0f; private var camY = 0f; private var turn = 0f; private var shake = 0f; private var last = -1f; private var wide = 1f
    private class Bit(var x: Float, var y: Float, var z: Float, val vx: Float, var vy: Float, val vz: Float, var life: Float, val color: Color)
    private val bits = ArrayList<Bit>(); private val path = Path(); private val stars = List(46) { i -> Offset(frac(i * 0.7548f), frac(i * 0.5698f)) }

    fun beat(b: Beat, r: Ride) { when (b) {
        Beat.Bail -> { shake = 1f; burst(r, 16, Color(0xFFFF7B9C)) }
        Beat.Star -> burst(r, 7, GOLD); Beat.Bank -> burst(r, 14, MINT); Beat.Land -> { shake = max(shake, 0.25f); burst(r, 5, Color(0xFFB9C6FF)) }
        else -> Unit } }
    private fun burst(r: Ride, n: Int, c: Color) { repeat(n) { i -> val a = i * 2.4f; val s = 1.2f + frac(i * 0.618f) * 2.2f; bits += Bit(r.x, r.y + 0.3f, r.z, cos(a) * s, 1.4f + frac(i * 0.37f) * 2.4f, sin(a) * s + r.speed * 0.8f, 0.55f + frac(i * 0.71f) * 0.4f, c) }; while (bits.size > 90) bits.removeAt(0) }

    fun advance(dt: Float, r: Ride) {
        if (last < 0) { camX = r.x; last = 0f }
        camX += (r.x - camX) * ease(dt, 5f); camY += (r.y * 0.45f - camY) * ease(dt, 5f); turn += (r.head * 0.35f - turn) * ease(dt, 3f); wide += ((1f + r.speed * 0.012f) - wide) * ease(dt, 2f); shake *= exp(-6f * dt)
        if (r.grinding) { last += dt; if (last > 0.02f) { last = 0f; val k = frac(r.z * 7.3f); bits += Bit(r.x, r.y, r.z - 0.3f, (k - 0.5f) * 3f, 1f + k * 1.8f, -k * 2f + r.speed * 0.6f, 0.4f, if (k > 0.5f) GOLD else Color.White) } }
        for (b in bits) { b.x += b.vx * dt; b.vy -= 7f * dt; b.y = max(0.02f, b.y + b.vy * dt); b.z += b.vz * dt; b.life -= dt }; bits.removeAll { it.life <= 0 }
    }

    private fun lens(w: Float, h: Float) = max(w * 1.02f, h * 0.62f) / wide

    /** Where he stands on a picture this big. Asked before it is drawn, so he never trails his board. */
    fun rider(r: Ride, w: Float, h: Float, k: Float): Rider {
        val lie = r.fall; val roll = r.roll.let { it - (it / TURN).toInt() * TURN }.coerceIn(-0.6f, 0.6f); val f = lens(w, h); val s0 = sin(turn); val c0 = cos(turn); val j = jolt(r, k)
        // He stays above the board and level with it only as far as he leans himself; off it, he tumbles.
        val x = r.x - lie * 0.9f + sin(roll) * 0.35f - camX; val y = r.y + 0.5f + r.hop + sin(lie * PI.toFloat()) * 0.8f - lie * 0.16f; val z = lie * 0.7f; val d = max(x * s0 + z * c0 + BACK, NEAR)
        return Rider(Offset(w / 2 + (x * c0 - z * s0) * f / d + j, h * HORIZON - (y - 2.3f - camY) * f / d + j), 0.64f * f / d, roll * 40f + lie * 400f)
    }
    private fun jolt(r: Ride, k: Float) = shake * sin(r.z * 90f + shake * 60) * 6 * k

    /** Draws it all but him; see [rider]. [k] is how thick lines are. */
    fun DrawScope.ride(r: Ride, k: Float) {
        val f = lens(size.width, size.height); val hz = size.height * HORIZON; val cx = size.width / 2; val s0 = sin(turn); val c0 = cos(turn); val eyeY = 2.3f + camY; val j = jolt(r, k)
        fun depth(x: Float, z: Float) = (x - camX) * s0 + (z - r.z) * c0 + BACK
        fun at(x: Float, y: Float, z: Float): Offset { val d = max(depth(x, z), NEAR); return Offset(cx + ((x - camX) * c0 - (z - r.z) * s0) * f / d + j, hz - (y - eyeY) * f / d + j) }
        drawRect(Brush.verticalGradient(0f to Color(0xFF05040F), 0.36f to Color(0xFF2A1458), 0.365f to Color(0xFF120A2C), 1f to Color(0xFF070613)))
        for ((i, s) in stars.withIndex()) drawCircle(Color.White.copy(alpha = 0.25f + 0.5f * frac(i * 0.31f)), (0.6f + frac(i * 0.77f)) * k * 0.8f, Offset(((s.x - turn * 0.25f + 2) % 1f) * size.width, s.y * hz * 0.92f))
        // A sun that never quite sets, cut by the horizon.
        val sun = Offset(cx - turn * f * 0.9f, hz); val sr = size.minDimension * 0.17f
        drawCircle(Brush.radialGradient(listOf(Color(0x66FF6FB1), Color.Transparent), sun, sr * 2.4f), sr * 2.4f, sun)
        drawArc(Brush.verticalGradient(listOf(Color(0xFFFFD27A), Color(0xFFFF6FB1), Color(0xFF8E5BFF)), sun.y - sr, sun.y), 180f, 180f, true, Offset(sun.x - sr, sun.y - sr), androidx.compose.ui.geometry.Size(sr * 2, sr * 2))
        // The floor: squares that run past, fading into the distance.
        val z0 = floor((r.z - BACK) / GRID) * GRID; val x0 = floor(camX / GRID) * GRID
        for (i in 1..22) { val z = z0 + i * GRID; val a = fade(z - r.z); if (a > 0.02f) drawLine(FLOOR.copy(alpha = a), at(camX - 60, 0f, z), at(camX + 60, 0f, z), k * 1.1f) }
        for (i in -18..18) { val x = x0 + i * GRID; val a = 0.42f * (1 - abs(i) / 19f); drawLine(Brush.verticalGradient(listOf(FLOOR.copy(alpha = 0f), FLOOR.copy(alpha = a)), hz, hz + size.height * 0.25f), at(x, 0f, r.z + 60), at(x, 0f, r.z - BACK + NEAR), k * 1.1f) }
        val (near, far) = r.things.filter { depth(it.x, it.z + it.len) > NEAR && it.z - r.z < Ride.SEE }.sortedByDescending { it.z + it.len / 2 }.partition { it.z + it.len < r.z }
        for (t in far) thing(t, r, k, ::at, ::depth)
        board(r, k, f, ::at, ::depth)
        for (t in near) thing(t, r, k, ::at, ::depth)
        for (b in bits) { val d = depth(b.x, b.z); if (d > NEAR) drawCircle(b.color.copy(alpha = (b.life * 2.2f).coerceIn(0f, 1f)), 0.035f * f / d, at(b.x, b.y, b.z)) }
    }

    private fun DrawScope.quad(c: Color, edge: Color?, k: Float, p: List<Offset>) { path.rewind(); path.moveTo(p[0].x, p[0].y); for (i in 1 until p.size) path.lineTo(p[i].x, p[i].y); path.close(); drawPath(path, c); if (edge != null) drawPath(path, edge, style = Stroke(k)) }

    private fun DrawScope.thing(t: Thing, r: Ride, k: Float, at: (Float, Float, Float) -> Offset, depth: (Float, Float) -> Float) {
        val a = (1.25f - (t.z - r.z) / Ride.SEE * 1.25f).coerceIn(0f, 1f); val l = t.x - t.w / 2; val e = t.x + t.w / 2; val zb = t.z + t.len; val zf = max(t.z, r.z - BACK + NEAR * 1.5f)
        when (t.kind) {
            Kind.Star -> { if (t.id in r.taken || t.z < r.z - 1f) return; val c = at(t.x, t.h, t.z); val s = 0.17f * size.width / depth(t.x, t.z); val w = s * abs(cos(r.z * 0.6f + t.id)).coerceAtLeast(0.2f); drawCircle(GOLD.copy(alpha = 0.22f * a), s * 2.1f, c); quad(GOLD.copy(alpha = a), Color.White.copy(alpha = 0.7f * a), k * 0.7f, listOf(Offset(c.x, c.y - s * 1.3f), Offset(c.x + w, c.y), Offset(c.x, c.y + s * 1.3f), Offset(c.x - w, c.y))) }
            Kind.Rail -> { val n = max(2, (t.len / 3).toInt()); for (i in 0..n) { val z = t.z + t.len * i / n; if (z > zf) drawLine(RAIL.copy(alpha = 0.55f * a), at(t.x, 0f, z), at(t.x, t.h, z), k * 1.4f) }
                val p = at(t.x, t.h, zf); val q = at(t.x, t.h, zb); val w = (0.1f * size.width / max(depth(t.x, zf), 0.5f)).coerceIn(k * 2, k * 9); drawLine(RAIL.copy(alpha = 0.25f * a), p, q, w * 2.6f, StrokeCap.Round); drawLine(Brush.linearGradient(listOf(Color.White.copy(alpha = a), RAIL.copy(alpha = a)), p, q), p, q, w * 0.7f, StrokeCap.Round) }
            else -> { val ramp = t.kind == Kind.Ramp; val c = if (ramp) Color(0xFFFF6FB1) else Color(0xFF6C7BFF); val h0 = if (ramp) 0f else t.h; val edge = c.copy(alpha = a); val face = Color(0xFF17103A).copy(alpha = 0.95f * a); val hf = if (ramp) t.h * (zf - t.z) / t.len else h0
                val at0 = at(l, 0f, zf); val at1 = at(e, 0f, zf); val top0 = at(l, hf, zf); val top1 = at(e, hf, zf); val b0 = at(l, t.h, zb); val b1 = at(e, t.h, zb)
                if (camX < l) quad(face, edge.copy(alpha = 0.6f * a), k, listOf(at0, top0, b0, at(l, 0f, zb))) else if (camX > e) quad(face, edge.copy(alpha = 0.6f * a), k, listOf(at1, top1, b1, at(e, 0f, zb)))
                quad(lerp(Color(0xFF1B1244), c, if (ramp) 0.42f else 0.26f).copy(alpha = 0.96f * a), edge, k * 1.5f, listOf(top0, top1, b1, b0))
                if (ramp) for (i in 1..3) { val q = i / 4f; val z = t.z + t.len * q; if (z > zf + 0.3f) { val y = t.h * q; quad(Color.Transparent, Color.White.copy(alpha = 0.55f * a), k * 1.3f, listOf(at(l + 0.7f, y - 0.1f, z - 0.3f), at(t.x, y, z), at(e - 0.7f, y - 0.1f, z - 0.3f), at(t.x, y, z))) } }
                else quad(face, edge, k * 1.2f, listOf(at0, at1, top1, top0)) }
        }
    }

    private fun DrawScope.board(r: Ride, k: Float, f: Float, at: (Float, Float, Float) -> Offset, depth: (Float, Float) -> Float) {
        val d = depth(r.x, r.z); val g = r.ground(r.x, r.z).let { if (r.grinding) 0f else it }; val sh = at(r.x, g, r.z); val sw = 0.55f * f / d * (1f - (r.y - g) * 0.22f).coerceAtLeast(0.4f)
        drawOval(Color.Black.copy(alpha = 0.5f), Offset(sh.x - sw, sh.y - sw * 0.3f), androidx.compose.ui.geometry.Size(sw * 2, sw * 0.6f))
        val lie = r.fall; val m = Pose(r.head + r.yaw + lie * 2.2f, r.pitch, r.roll + lie * 3.1f); val side = lie * 1.1f; val by = r.y + 0.17f
        fun p(x: Float, y: Float, z: Float): Offset { val (a, b, c) = m.turn(x, y, z); return at(r.x + a + side, by + b, r.z + c) }
        val rim = ArrayList<Offset>(OUT.size); val under = ArrayList<Offset>(OUT.size); for (o in OUT) { val y = bend(o.y); rim += p(o.x, y + 0.02f, o.y); under += p(o.x, y - 0.03f, o.y) }
        // Which face of the deck is towards us.
        var area = 0f; for (i in rim.indices) { val a = rim[i]; val b = rim[(i + 1) % rim.size]; area += a.x * b.y - b.x * a.y }; val top = area < 0
        fun wheels() { for (z in listOf(0.4f, -0.4f)) { drawLine(Color(0xFFC8D0EA), p(-0.17f, -0.09f, z), p(0.17f, -0.09f, z), k * 2.2f); for (x in listOf(-0.17f, 0.17f)) { val o = p(x, -0.1f, z); val w = 0.075f * f / d; drawCircle(Color(0xFFF7F3FF), w, o); drawCircle(MINT, w * 0.45f, o) } } }
        fun deck() { quad(Color(0xFF7A3BFF), null, k, (if (top) under else rim)); quad(if (top) Color(0xFF191426) else Color(0xFFFF5C8A), MINT, k * 1.4f, (if (top) rim else under))
            if (top) { for (z in listOf(0.4f, -0.4f)) for (x in listOf(-0.06f, 0.06f)) drawCircle(Color(0xFF8F97B8), k * 0.9f, p(x, 0.03f, z)) } else { quad(Color(0xFFFFE08A), null, k, listOf(p(-0.13f, -0.04f, 0.2f), p(0f, -0.04f, 0.34f), p(0.13f, -0.04f, 0.2f), p(0f, -0.04f, -0.34f))) } }
        if (top) { wheels(); deck() } else { deck(); wheels() }
    }

    /** Turned about up, then nose up, then over its long side. */
    internal class Pose(yaw: Float, pitch: Float, roll: Float) { private val sy = sin(yaw); private val cy = cos(yaw); private val sp = sin(pitch); private val cp = cos(pitch); private val sr = sin(roll); private val cr = cos(roll)
        fun turn(x: Float, y: Float, z: Float): Triple<Float, Float, Float> { val a = x * cr + y * sr; val b = -x * sr + y * cr; val c = b * cp + z * sp; val d = -b * sp + z * cp; return Triple(a * cy + d * sy, c, -a * sy + d * cy) } }

    companion object {
        const val BACK = 5f; private const val HORIZON = 0.36f; private const val NEAR = 0.5f; private const val GRID = 2.5f; private const val TURN = (2 * PI).toFloat()
        val MINT = Color(0xFF7DF3E6); val GOLD = Color(0xFFFFD27A); private val RAIL = Color(0xFF7DF3E6); private val FLOOR = Color(0xFF9A6BFF)
        private val OUT = List(28) { i -> val a = i / 28f * TURN; val s = sin(a); val c = cos(a); fun soft(v: Float, p: Double) = (if (v < 0) -1 else 1) * Math.pow(abs(v).toDouble(), p).toFloat()
            Offset(soft(c, 0.45) * 0.21f, soft(s, 0.6) * 0.78f) }
        private fun bend(z: Float) = max(0f, abs(z) - 0.52f).let { it * it * 2.6f }
        private fun frac(v: Float) = v - floor(v)
        private fun ease(dt: Float, k: Float) = 1f - exp(-k * dt)
        private fun fade(d: Float) = (0.55f - d / 90f).coerceIn(0f, 0.5f)
        private fun lerp(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t)
    }
}

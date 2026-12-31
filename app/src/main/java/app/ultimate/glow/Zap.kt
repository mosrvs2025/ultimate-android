package app.ultimate.glow

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** How long and how strong everything the electricity does is. Pure. */
object ZapMath {
    /** How long a strike lasts, in seconds. */ const val LIFE = 0.6f
    /** How long he stays charged after one. */ const val HOLDS = 9f
    /** Bright flashes come at least this far apart, whoever taps how fast: more than three a second can harm some people. */ const val APART = 0.36f
    fun fade(age: Float) = if (age !in 0f..LIFE) 0f else (1f - age / LIFE).let { it * it * (3 - 2 * it) }
    /** How far along the edge a strike has run. */ fun reach(age: Float, strong: Float) = (0.05f + 0.13f * strong) * (1f - (1f - (age / 0.22f).coerceIn(0f, 1f)).let { it * it })
    fun charge(age: Float) = if (age < 0) 0f else (1f - age / HOLDS).coerceIn(0f, 1f)
    /** Whether the wall is live for him: always while the light is up, and now and then while it only charges, so it stays a surprise. */
    fun live(plugged: Boolean, electric: Boolean, showing: Boolean, knock: Float, sinceLast: Float?) = plugged && electric && knock > 420f && (showing || knock > 1_100f && (sinceLast == null || sinceLast > 20f))
    /** Shocked again and again: he notices. */ fun onPurpose(times: List<Long>, now: Long) = times.count { now - it < 60_000 } >= 3
}

/** The electricity you and he can touch: strikes, your fingers on the edge, and him with his charge. In pixels of the whole screen. */
object Zaps {
    internal class Strike(val at: Offset, val to: Offset?, val strong: Float, val born: Long, val seed: Int, /** Too soon after a bright one: this one is dim. */ val soft: Boolean)
    internal val all = mutableStateListOf<Strike>(); internal val fingers = mutableStateMapOf<Int, Offset>()
    internal var body by mutableStateOf<Pair<Offset, Float>?>(null); internal var charged = 0L; private var bright = 0L; private var n = 0
    /** Your finger did it. */ val touched = kotlinx.coroutines.flow.MutableSharedFlow<Offset>(extraBufferCapacity = 4)
    internal fun now() = System.nanoTime()
    fun strike(at: Offset, strong: Float, to: Offset? = null) { val t = now(); all.removeAll { (t - it.born) / 1e9f > ZapMath.LIFE }; val soft = bright != 0L && (t - bright) / 1e9f < ZapMath.APART; if (!soft) bright = t; if (all.size < 6) all += Strike(at, to, strong.coerceIn(0.2f, 1f), t, n++, soft) }
    fun charge(at: Offset, r: Float) { body = at to r; charged = now() }
    fun moved(at: Offset) { body?.let { body = at to it.second } }
    val left: Float get() = if (body == null) 0f else ZapMath.charge((now() - charged) / 1e9f)
    fun drained() { body = null }
    fun finger(id: Int, at: Offset?) { val was = fingers[id]; if (at == null) { fingers -= id; return }; fingers[id] = at; if (was == null) { strike(at, 0.6f); touched.tryEmit(at) } }
    internal fun quiet() = fingers.isEmpty() && left <= 0f && all.none { (now() - it.born) / 1e9f < ZapMath.LIFE }
    fun clear() { all.clear(); fingers.clear(); body = null }
}

/** Draws them over everything. [still] is for pictures in tests. */
@Composable
internal fun ZapLayer(colors: List<Color>, corner: Dp, modifier: Modifier = Modifier, still: Long? = null) { var t by remember { mutableLongStateOf(still ?: Zaps.now()) }; if (still == null) LaunchedEffect(Unit) { while (true) withFrameNanos { t = Zaps.now() } }
    val tmp = remember { Path() }; val edges = remember { arrayOfNulls<Pair<Size, Edge>>(1) }
    Canvas(modifier) { val e = edges[0]?.takeIf { it.first == size }?.second ?: Edge(size, corner.toPx(), 2.dp.toPx()).also { edges[0] = size to it }; zapFrame(t, colors, e, tmp) } }

internal fun DrawScope.zapFrame(t: Long, colors: List<Color>, edge: Edge, tmp: Path) { val u = minOf(size.width, size.height) / 400f; val c = colors.first(); val mid = colors[colors.size / 2]; val n = (t / 50_000_000L % 100_000).toInt()
    for (s in Zaps.all) { val age = (t - s.born) / 1e9f; val a = ZapMath.fade(age) * if (s.soft) 0.4f else 1f; if (a <= 0f) continue; val q = edge.near(s.at); val far = ZapMath.reach(age, s.strong)
        bolt(edge, q, q + far, n, s.seed, 22f * u * s.strong, tmp, c, 3.2f * u, a); bolt(edge, q, q - far, n + 3, s.seed + 1, 22f * u * s.strong, tmp, mid, 2.6f * u, a)
        spark(edge.at(q), (34f + 60f * s.strong) * u * (0.6f + 0.4f * a), c, a * if (s.soft) 0.5f else 0.9f); s.to?.let { jump(edge.at(q), it, n, s.seed, 26f * u, tmp, c, 2.6f * u, a) } }
    // Fingers on the edge pull at it, and two of them close the circuit.
    val f = Zaps.fingers.values.toList(); for ((k, p) in f.withIndex()) { val q = edge.near(p); bolt(edge, q - 0.07f, q + 0.07f, n, k, 16f * u, tmp, c, 2.4f * u, 0.85f); spark(edge.at(q), 46f * u, mid, 0.6f) }
    for (i in f.indices) for (j in i + 1 until f.size) { val a = edge.at(edge.near(f[i])); val b = edge.at(edge.near(f[j])); jump(a, b, n, 1, 34f * u, tmp, c, 3f * u, 0.9f); jump(a, b, n + 5, 2, 24f * u, tmp, mid, 1.8f * u, 0.6f) }
    // He is still charged: little arcs crawl over him.
    Zaps.body?.let { (at, r) -> val a = ZapMath.charge((t - Zaps.charged) / 1e9f); if (a > 0f) for (k in 0..2) { val slow = n / 2; if (GlowMath.rnd(slow, k) > 0.35f + 0.5f * a) continue; val from = GlowMath.rnd(slow, k + 20) * 6.283f; val to = from + 0.7f + GlowMath.rnd(slow, k + 40); fun on(x: Float) = at + Offset(cos(x), sin(x)) * r * 1.06f
        jump(on(from), on(to), n, k, r * 0.22f, tmp, c, 1.7f * u, 0.4f + 0.6f * a) } } }

/** A bolt straight across, from [a] to [b]. */
private fun DrawScope.jump(a: Offset, b: Offset, n: Int, k: Int, wild: Float, tmp: Path, c: Color, w: Float, al: Float) { val d = b - a; val l = hypot(d.x, d.y); if (l < 2f) return; val side = Offset(-d.y, d.x) / l; val steps = (l / (12 * density)).toInt().coerceIn(6, 48); tmp.reset()
    for (i in 0..steps) { val q = i / steps.toFloat(); val p = a + d * q + side * (GlowMath.jag(i, n, k + 11) * wild * minOf(1f, q * 5, (1 - q) * 5)); if (i == 0) tmp.moveTo(p.x, p.y) else tmp.lineTo(p.x, p.y) }; arcs(tmp, c, w, al) }

/** Both sides can be touched. Only a strip as wide as a fingertip, so everything between stays as it was. */
@Composable
internal fun BoxScope.ZapSides() { for (right in listOf(false, true)) Box(Modifier.align(if (right) Alignment.CenterEnd else Alignment.CenterStart).width(30.dp).fillMaxHeight(0.8f).pointerInput(right) { awaitEachGesture { val d = awaitFirstDown(); d.consume(); val id = if (right) 1 else 0; val wide = size.width.toFloat(); fun put(y: Float) = Zaps.finger(id, Offset(if (right) 1e6f else 0f, y + edgeTop(size.height)))
        put(d.position.y)
    try { while (true) { val e = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break; e.consume(); if (e.changedToUp() || e.position.x !in -wide * 4..wide * 5) break; put(e.position.y) } } finally { Zaps.finger(id, null) } } }) }
/** The strips are the middle 80% of the height. */ private fun edgeTop(h: Int) = h * 0.125f

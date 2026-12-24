package app.ultimate.orb

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal val VIOLET = Color(0xFF8E7CFF); internal val BLUE = Color(0xFF4FC3F7); internal val DARK = Color(0xFF11151F)
/** The side of the goo that is away from the light. */
internal val DEEP = Color(0xFF3F32B8)

/** Thrown at you: it comes closer, lands flat on the inside of the screen, slides, and pops off again. Read only while drawing. */
class GlassMove {
    /** Seconds since it was thrown. */ var t by mutableFloatStateOf(0f)
    /** Seconds since it came off, less than 0 while it is still there. */ var off by mutableFloatStateOf(-1f)
    /** How far it has slid down, in pixels. */ var slid by mutableFloatStateOf(0f)
    /** How big it is far away, where 1 is flat on the glass. */ var small = 0.25f
    var seed = 0
}

object GlassMath {
    /** Let go faster than this (dp a second) and it comes at you, every time. */
    const val HARDEST = 5_000f
    /** How long it is on its way, how long it stays, and how long it takes to go back, in seconds. */
    const val COMES = 0.42f; const val HOLD = 4f; const val GOES = 0.34f
    /** Its body, its window's height and how far down the middle of it is, all in widths of its window. */
    const val BODY = 0.25f; const val TALL = 1.35f; const val MID = 0.52f

    /** A throw at [speed]; [hard] counts the throws hard enough to splat. The hardest always come at you, of the others every third. */
    fun atYou(speed: Float, hard: Int) = speed > HARDEST || speed > Body.SPLAT && hard % 3 == 0
    /** How big it looks after part [p] of the way: what comes at you steadily grows slowly at first and then all at once. */
    fun near(p: Float, small: Float) = small / (1f - (1f - small) * p.coerceIn(0f, 1f))

    /** One arm it throws out: which way, how long, how wide it starts and how big its end is, in bodies. */
    class Arm(val angle: Float, val long: Float, val wide: Float, val end: Float)
    fun arms(seed: Int): List<Arm> = java.util.Random(seed * 6_151L + 5).let { r -> List(9) { i -> Arm((i + 0.7f * (r.nextFloat() - 0.5f)) / 9 * 6.2832f, 0.5f + 0.34f * r.nextFloat(), 0.2f + 0.14f * r.nextFloat(), 0.075f + 0.085f * r.nextFloat()) } }
    /** Drops that landed next to it: which way, how far, how big, in bodies. */
    fun specks(seed: Int): List<Triple<Float, Float, Float>> = java.util.Random(seed * 3_571L + 9).let { r -> List(14) { Triple(r.nextFloat() * 6.2832f, 1.28f + 0.45f * r.nextFloat(), 0.018f + 0.045f * r.nextFloat() * r.nextFloat()) } }
    /** How far the arms are out: in a blink, a bit too far, and back. */
    fun reach(t: Float) = if (t <= 0f) 0f else 1f - exp(-13f * t) * cos(15f * t)
    /** Where drip [k] begins, from the middle, in bodies. */
    fun root(k: Int): Pair<Float, Float> = SplatMath.drips[k].at.let { it to 0.84f * sqrt(1f - it * it) }
    /** How long drip [k] is, in bodies. */
    fun hang(k: Int, t: Float) = SplatMath.hang(k, t) * 0.95f
}

/** An arm of goo from [from] towards [angle]: wide where it leaves the body, a thin neck, and a heavy round end. */
internal fun limb(from: Offset, angle: Float, long: Float, wide: Float, end: Float, neck: Float): Path = Path().apply {
    val c = cos(angle); val s = sin(angle); fun p(a: Float, n: Float) = Offset(from.x + c * a - s * n, from.y + s * a + c * n)
    fun curve(x: Offset, y: Offset, z: Offset) = cubicTo(x.x, x.y, y.x, y.y, z.x, z.y)
    p(0f, -wide).let { moveTo(it.x, it.y) }
    curve(p(long * 0.12f, -wide * 0.35f), p(long * 0.3f, -neck), p(long * 0.55f, -neck)); curve(p(long - end * 1.2f, -neck), p(long - end * 0.8f, -end), p(long, -end))
    curve(p(long + end * 1.3f, -end), p(long + end * 1.3f, end), p(long, end))
    curve(p(long - end * 0.8f, end), p(long - end * 1.2f, neck), p(long * 0.55f, neck)); curve(p(long * 0.3f, neck), p(long * 0.12f, wide * 0.35f), p(0f, wide)); close()
}

/** Goo with some body to it: its shadow, its dark side, and the light side a little towards the light. */
internal fun DrawScope.thick(shapes: List<Path>, light: Brush, u: Float, alpha: Float = 1f) {
    translate(0f, u * 0.07f) { for (p in shapes) drawPath(p, Color.Black, 0.16f * alpha) }
    for (p in shapes) drawPath(p, DEEP, alpha)
    translate(-u * 0.012f, -u * 0.032f) { for (p in shapes) drawPath(p, light, alpha) }
}

/** The helper on the inside of the glass, on its way there and on its way back. Its window is [GlassMath.TALL] as high as it is wide. */
@Composable
fun GlassFace(look: BuddyLook, m: GlassMove, pep: Pep = Pep(), modifier: Modifier = Modifier) {
    val flat by remember(m) { derivedStateOf { m.t >= GlassMath.COMES && m.off < 0f } }; val back by remember(m) { derivedStateOf { m.off >= 0f } }
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) { glass(look, m) }
        Box(Modifier.layout { it, c ->
            val w = c.maxWidth; val o = (w * GlassMath.BODY * 2).roundToInt(); val p = it.measure(Constraints.fixed(o, o))
            layout(c.maxWidth, c.maxHeight) { p.placeWithLayer(0, 0) {
                translationX = (w - o) / 2f; translationY = w * GlassMath.MID - o / 2f
                val on = m.t - GlassMath.COMES; val side = if (m.seed % 2 == 0) 9f else -9f
                val s = when { m.off >= 0f -> GlassMath.near(1f - m.off / GlassMath.GOES, m.small); on < 0f -> GlassMath.near(m.t / GlassMath.COMES, m.small); else -> 1f + 0.1f * SplatMath.spread(on) }
                scaleX = s; scaleY = s
                rotationZ = when { m.off >= 0f -> side * (1f - m.off / GlassMath.GOES); on < 0f -> side * (m.t / GlassMath.COMES) * 3f - 2f * side * (m.t / GlassMath.COMES).let { it * it }; else -> side }
            } }
        }) { BuddyFace(look, if (back) Mood.Happy else if (flat) Mood.Splat else Mood.Whoa, Modifier.fillMaxSize(), body = !flat, pep = pep) }
    }
}

private fun DrawScope.glass(look: BuddyLook, m: GlassMove) {
    val w = size.width; val r = w * GlassMath.BODY; val c = Offset(w / 2, w * GlassMath.MID); val on = m.t - GlassMath.COMES
    if (on < 0f) { // What comes at you throws a shadow on what is behind it.
        val k = GlassMath.near(m.t / GlassMath.COMES, m.small); drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.42f * k), Color.Transparent), c, r * 1.75f * k), r * 1.75f * k, c); return }
    val all = Brush.linearGradient(listOf(BLUE, VIOLET), c + Offset(-r, -r * 1.3f), c + Offset(r * 0.9f, r * 1.3f))
    val g = GlassMath.reach(on); val leave = if (m.off < 0f) 0f else (m.off / GlassMath.GOES).coerceIn(0f, 1f); val left = 1f - leave
    val s = if (m.off < 0f) 1f else GlassMath.near(left, m.small)
    // Where it slid.
    if (m.slid > 2f) drawPath(Path().apply { moveTo(c.x - r * 0.75f, c.y); quadraticTo(c.x - r * 0.62f, c.y - r - m.slid, c.x, c.y - r * 1.05f - m.slid); quadraticTo(c.x + r * 0.62f, c.y - r - m.slid, c.x + r * 0.75f, c.y); close() }, VIOLET, 0.24f * left * left * left * left)
    val shapes = ArrayList<Path>()
    for ((a, far, big) in GlassMath.specks(m.seed)) { val at = far * (0.55f + 0.45f * g.coerceAtMost(1f)); shapes += Path().apply { addOval(androidx.compose.ui.geometry.Rect(c + Offset(cos(a), sin(a)) * (r * at), (r * big * g.coerceIn(0f, 1f) * left).coerceAtLeast(0.1f))) } }
    // Its arms hold on to the glass at their ends while the body goes back, thinner and thinner.
    for (arm in GlassMath.arms(m.seed)) { val root = 0.8f * s; val tip = 0.8f + arm.long * g; val d = Offset(cos(arm.angle), sin(arm.angle)); val thin = left * left
        shapes += limb(c + d * (r * root), arm.angle, r * (tip - root), r * arm.wide * (0.35f + 0.65f * s) * (0.3f + 0.7f * thin), r * arm.end * (0.25f + 0.75f * left) * g.coerceIn(0f, 1f), r * arm.end * 0.62f * thin) }
    if (m.off < 0f) for (k in SplatMath.drips.indices) { val h = r * GlassMath.hang(k, on); if (h < 1f) continue; val (x, y) = GlassMath.root(k); val wide = r * SplatMath.drips[k].wide * 1.15f; shapes += limb(c + Offset(x * r, y * r), 1.5708f, h, wide, wide * 0.62f, wide * 0.26f) }
    if (m.off < 0f) shapes += blob(c, r, m.seed, SplatMath.spread(on))
    thick(shapes, all, r, left.coerceAtLeast(0.15f))
    if (m.off >= 0f) return
    if (look == BuddyLook.Dots || look == BuddyLook.Bot) { drawPath(blob(c, r * 0.84f, m.seed, SplatMath.spread(on) * 0.7f), DARK)
        // The rim of the black glass catches the light.
        drawPath(blob(c, r * 0.84f, m.seed, SplatMath.spread(on) * 0.7f), Brush.linearGradient(listOf(Color.White.copy(alpha = 0.34f), Color.Transparent, BLUE.copy(alpha = 0.28f)), c - Offset(r, r), c + Offset(r, r)), style = androidx.compose.ui.graphics.drawscope.Stroke(r * 0.018f)) }
    // Wet: a long glint and a short one.
    drawArc(Color.White.copy(alpha = 0.55f), 200f, 42f, false, c - Offset(r, r) * 0.97f, androidx.compose.ui.geometry.Size(r, r) * 1.94f, style = androidx.compose.ui.graphics.drawscope.Stroke(r * 0.05f, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    drawArc(Color.White.copy(alpha = 0.45f), 252f, 5f, false, c - Offset(r, r) * 0.97f, androidx.compose.ui.geometry.Size(r, r) * 1.94f, style = androidx.compose.ui.graphics.drawscope.Stroke(r * 0.05f, cap = androidx.compose.ui.graphics.StrokeCap.Round))
}

/** Its body flat on the glass: round, squeezed out a little unevenly. */
private fun blob(c: Offset, r: Float, seed: Int, spread: Float) = Path().apply {
    val s = seed % 7f
    for (i in 0 until 72) { val a = i / 72f * 6.2832f; val k = r * (1f + spread * (0.06f + 0.035f * sin(5 * a + s) + 0.025f * sin(8 * a + 2 * s))); if (i == 0) moveTo(c.x + k, c.y) else lineTo(c.x + cos(a) * k, c.y + sin(a) * k) }; close()
}

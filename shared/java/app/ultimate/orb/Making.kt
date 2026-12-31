package app.ultimate.orb

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * Making your own Alfie: the shape of his body, what is on it, his eyes and mouth, what floats round him, and what you draw on him yourself.
 * Everything is in shares of him: 1 is the edge of his round body, up is less.
 */

enum class Shape(val label: String) { Own("His own"), Cat("Cat"), Bear("Bear"), Bunny("Bunny"), Fox("Fox"), Frog("Frog"), Dragon("Dragon"), Ghost("Ghost"), Slime("Slime"), Octopus("Octopus"), Alien("Alien"), Star("Star"), Heart("Heart"), Cloud("Cloud"), Flower("Flower"), Flame("Flame"), Crystal("Crystal"), Cube("Cube"), Egg("Egg"), Pumpkin("Pumpkin"), Spiky("Spiky") }
enum class Skin(val label: String) { None("Plain"), Spots("Spots"), Stripes("Stripes"), Tiger("Tiger"), Stars("Stars"), Hearts("Hearts"), Scales("Scales"), Checks("Checks"), Circuit("Circuit"), Lava("Cracks"), Waves("Waves"), Drip("Drip"), Split("Two halves"), Bones("Bones") }
enum class Eyes(val label: String) { Own("His own"), Big("Big"), Sparkle("Sparkling"), Cat("Cat"), Star("Stars"), Heart("Hearts"), Visor("Visor"), One("One eye"), Three("Three eyes"), Button("Buttons"), Pixel("Pixels"), Swirl("Swirls"), Fierce("Fierce"), Lashes("Lashes") }
enum class Mouth(val label: String) { Own("His own"), Fangs("Fangs"), Kitty("Kitty"), Grin("Grin"), Beak("Beak"), Tongue("Tongue out"), Zip("Zipper"), Whiskers("Whiskers"), Stitch("Stitched"), Smirk("Smirk") }
enum class Aura(val label: String) { None("Nothing"), Sparkles("Sparkles"), Flames("Flames"), Hearts("Hearts"), Bubbles("Bubbles"), Ring("Planet ring"), Bolts("Lightning"), Snow("Snow"), Notes("Music"), Halo("Glow"), Leaves("Leaves") }

/** One line drawn on him. [dots] are x and y in turn. */
class Line(val ink: Int, val wide: Int, val dots: FloatArray)
/** What you drew on him, small enough to travel with his clothes. */
class Art(val lines: List<Line> = emptyList()) {
    val size get() = lines.sumOf { it.dots.size / 2 }
    fun plus(l: Line) = if (size + l.dots.size / 2 > MOST) this else Art(lines + l)
    fun undo() = Art(lines.dropLast(1))
    fun encode() = lines.joinToString(".") { l -> buildString { append(ABC[l.ink]); append(ABC[l.wide]); for (v in l.dots) { val n = ((v.coerceIn(-SPAN, SPAN) / SPAN + 1) / 2 * 4095).roundToInt(); append(ABC[n shr 6]); append(ABC[n and 63]) } } }
    override fun equals(other: Any?) = other is Art && other.encode() == encode()
    override fun hashCode() = encode().hashCode()
    companion object {
        const val MOST = 1_500; const val SPAN = 1.3f; private const val ABC = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        val INKS = longArrayOf(0xFFFFFFFF, 0xFF0B1030, 0xFFFF4D6D, 0xFFFF9F43, 0xFFFFE066, 0xFF5CE07F, 0xFF3FD5E8, 0xFF4B8BFF, 0xFF9B6BFF, 0xFFFF7AD9, 0xFF8B5A3C, 0xFF9AA5B8)
        val WIDTHS = floatArrayOf(0.035f, 0.075f, 0.15f)
        fun decode(s: String?): Art { var left = MOST; return Art(s.orEmpty().split('.').mapNotNull { t -> val n = IntArray(t.length) { ABC.indexOf(t[it]) }; if (n.size < 6 || (n.size - 2) % 4 != 0 || n.any { it < 0 } || n[0] >= INKS.size || n[1] >= WIDTHS.size) return@mapNotNull null
            left -= (n.size - 2) / 4; if (left < 0) return@mapNotNull null; Line(n[0], n[1], FloatArray((n.size - 2) / 2) { i -> ((n[2 + i * 2] * 64 + n[3 + i * 2]) / 4095f * 2 - 1) * SPAN }) }) }
        /** Leaves out what a line can do without, so a slow finger costs no more than a fast one. */
        fun thin(dots: List<Offset>): FloatArray { val o = ArrayList<Offset>(); for (p in dots) if (o.isEmpty() || (p - o.last()).getDistance() > 0.045f) o += p; if (o.size == 1) o += o[0] + Offset(0.004f, 0f); return FloatArray(o.size * 2) { i -> if (i % 2 == 0) o[i / 2].x else o[i / 2].y } }
    }
}

/** What you made of him. The parts he comes with are all [Shape.Own] and so on. Colours are 0xRRGGBB; -1 is what his paint says. */
data class Making(val shape: Shape = Shape.Own, val skin: Skin = Skin.None, val eyes: Eyes = Eyes.Own, val mouth: Mouth = Mouth.Own, val aura: Aura = Aura.None, val high: Int = -1, val low: Int = -1, val eye: Int = -1, val art: Art = Art()) {
    val plain get() = this == NONE
    fun encode(): List<String> = listOf(shape.name, skin.name, eyes.name, mouth.name, aura.name, hex(high), hex(low), hex(eye), art.encode())
    companion object { val NONE = Making()
        private fun hex(c: Int) = if (c < 0) "" else (c and 0xFFFFFF).toString(16).padStart(6, '0')
        private fun colour(s: String?) = s?.takeIf { it.length == 6 }?.toIntOrNull(16)?.takeIf { it >= 0 } ?: -1
        fun decode(p: List<String>): Making { fun <T : Enum<T>> at(i: Int, all: List<T>) = all.firstOrNull { it.name == p.getOrNull(i) } ?: all.first()
            return Making(at(0, Shape.entries), at(1, Skin.entries), at(2, Eyes.entries), at(3, Mouth.entries), at(4, Aura.entries), colour(p.getOrNull(5)), colour(p.getOrNull(6)), colour(p.getOrNull(7)), Art.decode(p.getOrNull(8))) } }
}

/** The outline of each body, once. [body] holds the face, [more] is what sticks out of it. */
internal class Cut(val body: Path, val more: Path?) { /** Both, for what is drawn on him. */ val all = Path().apply { addPath(body); more?.let { addPath(it) } } }
internal object Cuts {
    private val made = HashMap<Shape, Cut>()
    @Synchronized fun of(s: Shape): Cut = made.getOrPut(s) { make(s) }
    private fun round(r: Float = 1f, x: Float = 0f, y: Float = 0f, w: Float = 1f, h: Float = 1f) = Path().apply { addOval(Rect(x - r * w, y - r * h, x + r * w, y + r * h)) }
    private fun around(n: Int, build: (Float) -> Float) = Path().apply { for (i in 0..n) { val a = i * 2 * PI.toFloat() / n - PI.toFloat() / 2; val r = build(a); if (i == 0) moveTo(cos(a) * r, sin(a) * r) else lineTo(cos(a) * r, sin(a) * r) }; close() }
    private fun Path.ear(side: Int, x: Float, y: Float, tipX: Float, tipY: Float, x2: Float, y2: Float) { moveTo(side * x, y); quadraticTo(side * (x + tipX) / 2 - side * 0.04f, (y + tipY) / 2 - 0.05f, side * tipX, tipY); quadraticTo(side * (x2 + tipX) / 2 + side * 0.06f, (y2 + tipY) / 2, side * x2, y2); close() }
    private fun make(s: Shape): Cut = when (s) {
        Shape.Own -> Cut(round(), null)
        Shape.Cat -> Cut(round(0.96f, 0f, 0.05f, 1.03f, 0.94f), Path().apply { for (k in intArrayOf(-1, 1)) ear(k, 0.18f, -0.80f, 0.74f, -1.18f, 0.92f, -0.30f) })
        Shape.Fox -> Cut(Path().apply { moveTo(0f, 1f); cubicTo(-0.35f, 0.98f, -1.02f, 0.45f, -1f, -0.12f); cubicTo(-0.98f, -0.72f, -0.5f, -0.86f, 0f, -0.86f); cubicTo(0.5f, -0.86f, 0.98f, -0.72f, 1f, -0.12f); cubicTo(1.02f, 0.45f, 0.35f, 0.98f, 0f, 1f); close() }, Path().apply { for (k in intArrayOf(-1, 1)) ear(k, 0.22f, -0.76f, 0.86f, -1.26f, 0.99f, -0.2f) })
        Shape.Bear -> Cut(round(0.97f, 0f, 0.04f, 1.02f, 0.95f), Path().apply { for (k in intArrayOf(-1, 1)) addOval(Rect(Offset(k * 0.68f, -0.76f), 0.31f)) })
        Shape.Bunny -> Cut(round(0.93f, 0f, 0.09f, 1.03f, 0.95f), Path().apply { for (k in intArrayOf(-1, 1)) { moveTo(k * 0.12f, -0.7f); cubicTo(k * 0.10f, -1.35f, k * 0.44f, -1.55f, k * 0.56f, -1.18f); cubicTo(k * 0.64f, -0.95f, k * 0.60f, -0.75f, k * 0.52f, -0.62f); close() } })
        Shape.Frog -> Cut(round(0.96f, 0f, 0.08f, 1.06f, 0.88f), Path().apply { for (k in intArrayOf(-1, 1)) addOval(Rect(Offset(k * 0.5f, -0.72f), 0.33f)) })
        Shape.Dragon -> Cut(round(0.96f, 0f, 0.05f, 1.02f, 0.95f), Path().apply { for (k in intArrayOf(-1, 1)) { ear(k, 0.36f, -0.80f, 0.86f, -1.22f, 0.72f, -0.58f); moveTo(k * 0.86f, -0.24f); lineTo(k * 1.24f, -0.30f); lineTo(k * 0.99f, -0.02f); lineTo(k * 1.24f, 0.10f); lineTo(k * 0.90f, 0.32f); close() }; moveTo(-0.17f, -0.82f); lineTo(0f, -1.16f); lineTo(0.17f, -0.82f); close() })
        Shape.Ghost -> Cut(Path().apply { moveTo(-0.94f, 0.94f); lineTo(-0.94f, -0.1f); cubicTo(-0.94f, -1.28f, 0.94f, -1.28f, 0.94f, -0.1f); lineTo(0.94f, 0.94f); for (i in 0..3) { val x = 0.94f - i * 0.47f; quadraticTo(x - 0.1175f, 0.60f, x - 0.235f, 0.80f); quadraticTo(x - 0.3525f, 1.12f, x - 0.47f, 0.94f) }; close() }, null)
        Shape.Slime -> Cut(Path().apply { moveTo(-1.08f, 0.96f); cubicTo(-1.25f, 0.62f, -0.98f, 0.45f, -0.92f, 0.1f); cubicTo(-0.8f, -0.72f, -0.38f, -0.98f, 0f, -0.98f); cubicTo(0.38f, -0.98f, 0.8f, -0.72f, 0.92f, 0.1f); cubicTo(0.98f, 0.45f, 1.25f, 0.62f, 1.08f, 0.96f); close() }, null)
        Shape.Octopus -> Cut(round(0.9f, 0f, -0.1f, 1.03f, 1f), Path().apply { for (i in 0..4) { val x = -0.72f + i * 0.36f; addRoundRect(RoundRect(Rect(x - 0.16f, 0.3f, x + 0.16f, 1.08f - 0.10f * abs(i - 2) + if (i % 2 == 0) 0.04f else 0f), CornerRadius(0.16f))) } })
        Shape.Alien -> Cut(Path().apply { moveTo(0f, 1f); cubicTo(-0.42f, 1f, -1.06f, 0.2f, -1.02f, -0.3f); cubicTo(-0.96f, -1.22f, 0.96f, -1.22f, 1.02f, -0.3f); cubicTo(1.06f, 0.2f, 0.42f, 1f, 0f, 1f); close() }, Path().apply { for (k in intArrayOf(-1, 1)) { moveTo(k * 0.34f, -0.86f); lineTo(k * 0.55f, -1.2f); lineTo(k * 0.63f, -1.16f); lineTo(k * 0.46f, -0.8f); close(); addOval(Rect(Offset(k * 0.6f, -1.22f), 0.11f)) } })
        Shape.Star -> Cut(around(120) { a -> 0.97f + 0.19f * cos(5 * (a + PI.toFloat() / 2)) }, null)
        Shape.Heart -> Cut(Path().apply { moveTo(0f, 1.08f); cubicTo(-0.62f, 0.74f, -1.22f, 0.22f, -1.1f, -0.42f); cubicTo(-0.98f, -1.08f, -0.26f, -1.12f, 0f, -0.62f); cubicTo(0.26f, -1.12f, 0.98f, -1.08f, 1.1f, -0.42f); cubicTo(1.22f, 0.22f, 0.62f, 0.74f, 0f, 1.08f); close() }, null)
        Shape.Cloud -> Cut(round(0.84f, 0f, 0.05f), Path().apply { for ((x, y, r) in listOf(Triple(-0.72f, 0.28f, 0.46f), Triple(0.72f, 0.28f, 0.46f), Triple(-0.55f, -0.38f, 0.5f), Triple(0.5f, -0.46f, 0.48f), Triple(0f, -0.6f, 0.5f), Triple(-0.3f, 0.6f, 0.4f), Triple(0.34f, 0.6f, 0.4f))) addOval(Rect(Offset(x, y), r)) })
        Shape.Flower -> Cut(round(0.74f), Path().apply { for (i in 0..7) { val a = i * PI.toFloat() / 4; addOval(Rect(Offset(cos(a) * 0.76f, sin(a) * 0.76f), 0.38f)) } })
        Shape.Flame -> Cut(Path().apply { moveTo(0.02f, -1.34f); cubicTo(0.1f, -0.92f, 0.46f, -0.82f, 0.6f, -0.94f); cubicTo(0.58f, -0.6f, 1.02f, -0.35f, 1f, 0.2f); cubicTo(0.98f, 0.72f, 0.5f, 1f, 0f, 1f); cubicTo(-0.5f, 1f, -0.98f, 0.72f, -1f, 0.2f); cubicTo(-1.02f, -0.2f, -0.78f, -0.42f, -0.76f, -0.78f); cubicTo(-0.56f, -0.66f, -0.5f, -0.58f, -0.44f, -0.5f); cubicTo(-0.36f, -0.84f, -0.12f, -0.98f, 0.02f, -1.34f); close() }, null)
        Shape.Crystal -> Cut(Path().apply { moveTo(0f, -1.12f); lineTo(0.92f, -0.58f); lineTo(0.92f, 0.48f); lineTo(0f, 1.08f); lineTo(-0.92f, 0.48f); lineTo(-0.92f, -0.58f); close() }, null)
        Shape.Cube -> Cut(Path().apply { addRoundRect(RoundRect(Rect(-0.93f, -0.9f, 0.93f, 0.94f), CornerRadius(0.26f))) }, null)
        Shape.Egg -> Cut(Path().apply { moveTo(0f, -1.12f); cubicTo(0.52f, -1.12f, 0.95f, -0.32f, 0.95f, 0.2f); cubicTo(0.95f, 0.72f, 0.5f, 1.02f, 0f, 1.02f); cubicTo(-0.5f, 1.02f, -0.95f, 0.72f, -0.95f, 0.2f); cubicTo(-0.95f, -0.32f, -0.52f, -1.12f, 0f, -1.12f); close() }, null)
        Shape.Pumpkin -> Cut(round(0.94f, 0f, 0.08f, 0.62f, 0.94f), Path().apply { for (k in intArrayOf(-1, 1)) { addOval(Rect(k * 0.52f - 0.55f, -0.78f, k * 0.52f + 0.55f, 0.94f)) }; addRoundRect(RoundRect(Rect(-0.11f, -1.14f, 0.13f, -0.7f), CornerRadius(0.07f))) })
        Shape.Spiky -> Cut(around(160) { a -> val u = (a / (2 * PI.toFloat()) * 14 + 28) % 1f; 0.90f + 0.27f * (1 - abs(u * 2 - 1)) }, null)
    }
}

/** His body as you made it. [plate] is the dark face he has as Dots and Bot. */
internal fun DrawScope.madeBody(m: Making, plate: Boolean, top: Color, low: Color, d: Float, c: Offset, to: Offset) {
    val r = d * 0.47f; val cut = Cuts.of(m.shape); val ink = Color(0xFF0B1030)
    withTransform({ translate(c.x, c.y); scale(r, r, Offset.Zero) }) {
        val all = Brush.linearGradient(listOf(top, low), Offset(-1f, -1.1f), Offset(1f, 1.1f))
        cut.more?.let { drawPath(it, all); drawPath(it, Color.Black.copy(alpha = 0.10f)) }; drawPath(cut.body, all)
        if (m.skin != Skin.None && !plate) clipPath(cut.all) { skin(m.skin, top, low, 0.42f) }
        if (plate) { withTransform({ translate(to.x * 0.05f, to.y * 0.05f); scale(0.915f, 0.915f, Offset(0f, 0.04f)) }) { drawPath(cut.body, ink); if (m.skin != Skin.None) clipPath(cut.body) { skin(m.skin, top, low, 0.55f) } } }
        if (m.shape == Shape.Crystal) { val f = Color.White.copy(alpha = if (plate) 0.10f else 0.20f); for ((a, b) in listOf(Offset(0f, -1.12f) to Offset(0f, 1.08f), Offset(-0.92f, -0.58f) to Offset(0.92f, 0.48f), Offset(0.92f, -0.58f) to Offset(-0.92f, 0.48f))) drawLine(f, a, b, 0.02f) }
        if (m.shape == Shape.Pumpkin && !plate) for (k in intArrayOf(-1, 1)) drawArc(Color.Black.copy(alpha = 0.16f), if (k < 0) 100f else -80f, 160f, false, Offset(-0.56f, -0.8f), Size(1.12f, 1.75f), style = Stroke(0.045f))
        drawOval(Color.White.copy(alpha = if (plate) 0.10f else 0.24f), Offset(-0.62f + to.x * 0.2f, -0.72f + to.y * 0.2f), Size(0.46f, 0.34f))
        if (m.art.lines.isNotEmpty()) clipPath(cut.all) { for (l in m.art.lines) drawPath(line(l.dots), Color(Art.INKS[l.ink]), style = Stroke(Art.WIDTHS[l.wide], cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    }
}
private fun line(p: FloatArray) = Path().apply { if (p.size >= 4) { moveTo(p[0], p[1]); for (i in 1 until p.size / 2 - 1) quadraticTo(p[i * 2], p[i * 2 + 1], (p[i * 2] + p[i * 2 + 2]) / 2, (p[i * 2 + 1] + p[i * 2 + 3]) / 2); lineTo(p[p.size - 2], p[p.size - 1]) } }

/** What is on his skin, in shares of him. */
private fun DrawScope.skin(s: Skin, top: Color, low: Color, a: Float) {
    val light = Color.White.copy(alpha = a * 0.75f); val deep = Color(0xFF14082E).copy(alpha = a); val tint = low.copy(alpha = a + 0.2f)
    fun shape(p: Path, x: Float, y: Float, k: Float, q: Color, turn: Float = 0f) = withTransform({ translate(x, y); rotate(turn, Offset.Zero); scale(k, k, Offset.Zero) }) { drawPath(p, q) }
    when (s) { Skin.None -> Unit
        Skin.Spots -> for ((x, y, r) in SPOTS) drawCircle(light, r, Offset(x, y))
        Skin.Stripes -> for (i in -5..5) drawLine(light, Offset(i * 0.36f - 1.3f, 1.3f), Offset(i * 0.36f + 1.3f, -1.3f), 0.14f)
        Skin.Tiger -> for (k in intArrayOf(-1, 1)) for (i in 0..3) { val y = -0.72f + i * 0.44f; drawPath(Path().apply { moveTo(k * 1.3f, y - 0.1f); quadraticTo(k * 0.8f, y + 0.02f, k * (0.42f + 0.10f * (i % 2)), y + 0.1f); quadraticTo(k * 0.8f, y + 0.18f, k * 1.3f, y + 0.12f); close() }, deep) }
        Skin.Stars -> for ((i, q) in SPOTS.withIndex()) shape(STAR, q.first, q.second, q.third * 1.5f, light, i * 23f)
        Skin.Hearts -> for ((i, q) in SPOTS.withIndex()) shape(HEART, q.first, q.second, q.third * 1.35f, Color(0xFFFF5C8A).copy(alpha = a + 0.3f), (i % 3 - 1) * 14f)
        Skin.Scales -> for (j in 0..7) for (i in -4..4) drawArc(light, 0f, 180f, false, Offset(i * 0.34f - 0.17f + (j % 2) * 0.17f, -1.25f + j * 0.29f), Size(0.34f, 0.38f), style = Stroke(0.03f))
        Skin.Checks -> for (j in -4..4) for (i in -4..4) if ((i + j) % 2 == 0) drawRect(light, Offset(i * 0.33f - 0.165f, j * 0.33f - 0.165f), Size(0.33f, 0.33f))
        Skin.Circuit -> for (k in intArrayOf(-1, 1)) for ((x, y, l) in listOf(Triple(0.50f, -0.62f, 0.3f), Triple(0.72f, -0.12f, 0.24f), Triple(0.56f, 0.46f, 0.3f), Triple(0.24f, 0.74f, 0.2f))) { val q = lerp(top, Color.White, 0.35f).copy(alpha = a + 0.3f); drawPath(Path().apply { moveTo(k * x, y); lineTo(k * (x + l * 0.6f), y); lineTo(k * (x + l), y + 0.16f); lineTo(k * 1.3f, y + 0.16f) }, q, style = Stroke(0.035f)); drawCircle(q, 0.055f, Offset(k * x, y)) }
        Skin.Lava -> for (p in CRACKS) { drawPath(line(p), Color(0xFFFF7A2E).copy(alpha = a), style = Stroke(0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round)); drawPath(line(p), Color(0xFFFFE08A).copy(alpha = a + 0.4f), style = Stroke(0.04f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        Skin.Waves -> for (j in 0..5) drawPath(Path().apply { val y = -0.95f + j * 0.4f; moveTo(-1.4f, y); for (i in 0..6) { val x = -1.4f + i * 0.42f; quadraticTo(x + 0.105f, y - 0.16f, x + 0.21f, y); quadraticTo(x + 0.315f, y + 0.16f, x + 0.42f, y) } }, light, style = Stroke(0.07f))
        Skin.Drip -> drawPath(Path().apply { moveTo(-1.4f, -1.5f); lineTo(1.4f, -1.5f); lineTo(1.4f, -0.3f); for ((i, h) in floatArrayOf(0.35f, 0.02f, 0.2f, -0.12f, 0.12f, -0.02f, 0.42f).withIndex()) { val x = 1.4f - i * 0.4f; cubicTo(x - 0.04f, h, x - 0.24f, h, x - 0.26f, -0.42f); quadraticTo(x - 0.33f, -0.58f, x - 0.4f, -0.42f) }; close() }, tint.copy(alpha = 0.85f * (a + 0.35f)))
        Skin.Split -> drawRect(tint.copy(alpha = 0.9f), Offset(0f, -1.5f), Size(1.5f, 3f))
        Skin.Bones -> { val q = Color.White.copy(alpha = a + 0.25f); drawLine(q, Offset(0f, 0.52f), Offset(0f, 1f), 0.07f, StrokeCap.Round); for (j in 0..2) for (k in intArrayOf(-1, 1)) drawPath(Path().apply { val y = 0.55f + j * 0.17f; moveTo(0f, y); quadraticTo(k * 0.3f, y - 0.04f, k * (0.44f - 0.09f * j), y + 0.10f) }, q, style = Stroke(0.05f, cap = StrokeCap.Round)) }
    }
}
private val SPOTS = listOf(Triple(-0.66f, -0.44f, 0.17f), Triple(0.62f, -0.56f, 0.12f), Triple(0.80f, 0.02f, 0.15f), Triple(-0.86f, 0.18f, 0.11f), Triple(-0.52f, 0.66f, 0.16f), Triple(0.50f, 0.68f, 0.18f), Triple(0.02f, -0.78f, 0.13f), Triple(0.0f, 0.86f, 0.09f), Triple(-0.30f, -0.94f, 0.08f), Triple(0.34f, -0.90f, 0.07f), Triple(-0.95f, -0.18f, 0.07f))
private val CRACKS = listOf(floatArrayOf(-1.1f, -0.5f, -0.78f, -0.42f, -0.66f, -0.6f, -0.4f, -0.72f), floatArrayOf(-0.78f, -0.42f, -0.7f, -0.12f), floatArrayOf(1.1f, -0.2f, 0.8f, -0.1f, 0.7f, 0.16f, 0.78f, 0.4f), floatArrayOf(0.8f, -0.1f, 0.66f, -0.44f), floatArrayOf(-0.6f, 1f, -0.44f, 0.7f, -0.6f, 0.46f, -0.86f, 0.36f), floatArrayOf(0.3f, 1.1f, 0.2f, 0.78f, 0.42f, 0.62f))
internal val STAR = Path().apply { for (i in 0..9) { val a = i * PI.toFloat() / 5 - PI.toFloat() / 2; val r = if (i % 2 == 0) 1f else 0.45f; if (i == 0) moveTo(cos(a) * r, sin(a) * r) else lineTo(cos(a) * r, sin(a) * r) }; close() }
internal val HEART = Path().apply { moveTo(0f, 0.95f); cubicTo(-1.5f, -0.1f, -0.75f, -1.15f, 0f, -0.4f); cubicTo(0.75f, -1.15f, 1.5f, -0.1f, 0f, 0.95f); close() }
private fun lerp(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t)

/** Where his eyes are: shares of the usual distance from the middle, and how much bigger. */
internal fun Eyes.seats(): FloatArray = when (this) { Eyes.One -> floatArrayOf(0f); Eyes.Three -> floatArrayOf(-1.25f, 0f, 1.25f); else -> floatArrayOf(-1f, 1f) }
internal val Eyes.grow get() = when (this) { Eyes.One -> 1.75f; Eyes.Big -> 1.4f; Eyes.Sparkle -> 1.35f; Eyes.Three -> 0.85f; Eyes.Lashes, Eyes.Cat, Eyes.Star, Eyes.Heart, Eyes.Button, Eyes.Swirl -> 1.15f; else -> 1f }
/** One open eye of [r] half as wide and [h] half as high at [at]; [side] is left or right of the middle, [gaze] where it looks. */
internal fun DrawScope.madeEye(e: Eyes, at: Offset, r: Float, h: Float, side: Float, gaze: Offset, ink: Color) {
    val dark = Color(0xFF0B1030); val open = (h / r).coerceIn(0.1f, 1.4f); val g = Offset(gaze.x * r * 0.32f, gaze.y * h * 0.32f)
    fun ball(color: Color = ink) = drawOval(color, at - Offset(r, h), Size(2 * r, 2 * h))
    fun put(p: Path, k: Float, q: Color, o: Offset = at) = withTransform({ translate(o.x, o.y); scale(k, k * open.coerceAtMost(1f), Offset.Zero) }) { drawPath(p, q) }
    when (e) { Eyes.Own -> Unit
        Eyes.Big, Eyes.One, Eyes.Three -> { ball(); if (open > 0.4f) { drawCircle(dark, r * 0.55f, at + g); drawCircle(Color.White, r * 0.18f, at + g + Offset(r * 0.18f, -r * 0.2f)) } }
        Eyes.Sparkle -> { ball(); if (open > 0.4f) { drawCircle(dark, r * 0.82f, at + g * 0.4f); drawCircle(Color.White, r * 0.3f, at + g * 0.4f + Offset(r * 0.26f, -r * 0.32f)); drawCircle(Color.White, r * 0.14f, at + g * 0.4f + Offset(-r * 0.32f, r * 0.26f)); put(STAR, r * 0.2f, Color.White, at + Offset(-r * 0.1f, r * 0.45f)) } }
        Eyes.Cat -> { ball(); if (open > 0.3f) drawOval(dark, at + g - Offset(r * 0.2f, h * 0.82f), Size(r * 0.4f, h * 1.64f)) }
        Eyes.Star -> put(STAR, r * 1.25f, ink)
        Eyes.Heart -> put(HEART, r * 1.05f, ink)
        Eyes.Visor -> { drawRoundRect(ink, at - Offset(r * 1.75f, h * 0.55f), Size(r * 3.5f, h * 1.1f), CornerRadius(h * 0.5f)) }
        Eyes.Button -> { ball(); if (open > 0.4f) { drawCircle(dark.copy(alpha = 0.35f), r * 0.78f, at, style = Stroke(r * 0.1f)); for (x in intArrayOf(-1, 1)) for (y in intArrayOf(-1, 1)) drawCircle(dark, r * 0.13f, at + Offset(x * r * 0.24f, y * r * 0.24f)) } }
        Eyes.Pixel -> { val p = r * 0.52f; val rows = if (open > 0.5f) 4 else 1; for (j in 0 until rows) for (i in 0..3) if (rows == 1 || !((i == 0 || i == 3) && (j == 0 || j == rows - 1))) drawRect(ink, at + Offset((i - 2) * p, (j - rows / 2f) * p), Size(p * 0.94f, p * 0.94f)) }
        Eyes.Swirl -> if (open < 0.4f) ball() else drawPath(Path().apply { moveTo(at.x, at.y); for (i in 1..36) { val a = i * 0.42f * if (side < 0) 1 else -1; val q = r * 1.1f * i / 36; lineTo(at.x + cos(a) * q, at.y + sin(a) * q) } }, ink, style = Stroke(r * 0.2f, cap = StrokeCap.Round))
        Eyes.Fierce -> drawPath(Path().apply { val k = if (side < 0) 1f else -1f; moveTo(at.x - k * r * 1.15f, at.y - h * 0.62f); lineTo(at.x + k * r, at.y - h * 0.08f); quadraticTo(at.x + k * r * 0.5f, at.y + h * 0.95f, at.x - k * r * 0.6f, at.y + h * 0.7f); close() }, ink)
        Eyes.Lashes -> { ball(); if (open > 0.4f) { drawCircle(dark, r * 0.55f, at + g); drawCircle(Color.White, r * 0.18f, at + g + Offset(r * 0.18f, -r * 0.2f)) }; val k = if (side < 0) -1f else 1f; for (i in 0..2) { val a = -0.35f - i * 0.42f; drawLine(ink, at + Offset(k * cos(a) * r, sin(a) * h), at + Offset(k * cos(a) * r * 1.5f, sin(a) * h * 1.45f), r * 0.17f, StrokeCap.Round) } }
    }
}
/** His mouth at [m], [w] half as wide, [smile] -1 to 1. While he talks his own mouth moves instead. */
internal fun DrawScope.madeMouth(k: Mouth, m: Offset, w: Float, smile: Float, d: Float, ink: Color) {
    val low = smile * d * 0.05f; fun curve(x: Float = w, deep: Float = low) = Path().apply { moveTo(m.x - x, m.y - deep * 0.3f); quadraticTo(m.x, m.y + deep * 1.2f, m.x + x, m.y - deep * 0.3f) }
    val pen = Stroke(d * 0.028f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    when (k) { Mouth.Own -> Unit
        Mouth.Fangs -> { drawPath(curve(w * 1.25f), ink, style = pen); for (s in intArrayOf(-1, 1)) drawPath(Path().apply { val x = m.x + s * w * 0.62f; val y = m.y + low * 0.28f; moveTo(x - d * 0.018f, y); lineTo(x + d * 0.018f, y); lineTo(x, y + d * 0.05f); close() }, Color.White) }
        Mouth.Kitty, Mouth.Whiskers -> { drawPath(Path().apply { moveTo(m.x - w, m.y - d * 0.004f); quadraticTo(m.x - w * 0.5f, m.y + d * 0.042f, m.x, m.y - d * 0.004f); quadraticTo(m.x + w * 0.5f, m.y + d * 0.042f, m.x + w, m.y - d * 0.004f) }, ink, style = pen); drawOval(Color(0xFFFF8FB5), m - Offset(d * 0.021f, d * 0.028f), Size(d * 0.042f, d * 0.03f))
            if (k == Mouth.Whiskers) for (s in intArrayOf(-1, 1)) for (i in -1..1) drawLine(ink.copy(alpha = 0.8f), m + Offset(s * d * 0.15f, i * d * 0.022f), m + Offset(s * d * 0.29f, i * d * 0.05f - d * 0.01f), d * 0.012f, StrokeCap.Round) }
        Mouth.Grin -> { val p = Path().apply { moveTo(m.x - w * 1.4f, m.y - d * 0.022f); lineTo(m.x + w * 1.4f, m.y - d * 0.022f); quadraticTo(m.x + w * 1.1f, m.y + d * 0.075f, m.x, m.y + d * 0.075f); quadraticTo(m.x - w * 1.1f, m.y + d * 0.075f, m.x - w * 1.4f, m.y - d * 0.022f); close() }; drawPath(p, Color.White); clipPath(p) { for (i in -2..2) drawLine(Color(0xFF39425E), Offset(m.x + i * w * 0.5f, m.y - d * 0.03f), Offset(m.x + i * w * 0.5f, m.y + d * 0.09f), d * 0.008f); drawLine(Color(0xFF39425E), m + Offset(-w * 1.5f, d * 0.022f), m + Offset(w * 1.5f, d * 0.022f), d * 0.008f) }; drawPath(p, Color(0xFF39425E), style = Stroke(d * 0.01f)) }
        Mouth.Beak -> { drawPath(Path().apply { moveTo(m.x - d * 0.065f, m.y - d * 0.012f); quadraticTo(m.x, m.y - d * 0.065f, m.x + d * 0.065f, m.y - d * 0.012f); lineTo(m.x, m.y + d * 0.055f); close() }, Color(0xFFFFB020)); drawLine(Color(0xFFB86E00), m + Offset(-d * 0.055f, -d * 0.006f), m + Offset(d * 0.055f, -d * 0.006f), d * 0.01f) }
        Mouth.Tongue -> { drawRoundRect(Color(0xFFFF6B8E), m + Offset(-d * 0.004f, low * 0.25f), Size(d * 0.066f, d * 0.078f), CornerRadius(d * 0.033f)); drawPath(curve(w * 1.2f, low.coerceAtLeast(d * 0.02f)), ink, style = pen) }
        Mouth.Zip -> { drawLine(ink, m - Offset(w * 1.6f, 0f), m + Offset(w * 1.6f, 0f), d * 0.012f); for (i in -4..4) drawLine(ink, m + Offset(i * w * 0.38f, -d * 0.02f), m + Offset(i * w * 0.38f, d * 0.02f), d * 0.012f); drawRoundRect(Color(0xFFFFD257), m + Offset(w * 1.5f, -d * 0.012f), Size(d * 0.024f, d * 0.055f), CornerRadius(d * 0.01f)) }
        Mouth.Stitch -> { drawPath(curve(w * 1.5f), ink, style = Stroke(d * 0.016f, cap = StrokeCap.Round)); for (i in -3..3) { val x = i / 3f; val y = m.y - low * 0.3f + low * 0.75f * (1 - x * x); drawLine(ink, Offset(m.x + x * w * 1.3f, y - d * 0.02f), Offset(m.x + x * w * 1.3f, y + d * 0.02f), d * 0.013f, StrokeCap.Round) } }
        Mouth.Smirk -> drawPath(Path().apply { moveTo(m.x - w, m.y + d * 0.012f); quadraticTo(m.x + w * 0.5f, m.y + d * 0.035f, m.x + w * 1.35f, m.y - d * 0.028f) }, ink, style = pen)
    }
}

/** What floats round him: [front] what is before him, else what is behind. It moves only when he does, by [turn] degrees. */
internal fun DrawScope.aura(k: Aura, d: Float, c: Offset, turn: Float, top: Color, low: Color, front: Boolean) {
    val r = d * 0.47f; fun seat(i: Int, n: Int, far: Float): Offset { val a = (i * 360f / n + turn * 0.25f) * 0.017453f; return c + Offset(cos(a), sin(a)) * (r * far) }
    fun put(p: Path, at: Offset, s: Float, q: Color, lean: Float = 0f) = withTransform({ translate(at.x, at.y); rotate(lean, Offset.Zero); scale(s, s, Offset.Zero) }) { drawPath(p, q) }
    when (k) { Aura.None -> Unit
        Aura.Halo -> if (!front) drawCircle(Brush.radialGradient(0.6f to top.copy(alpha = 0.85f), 0.8f to low.copy(alpha = 0.35f), 1f to Color.Transparent, center = c, radius = r * 1.5f), r * 1.5f, c)
        Aura.Flames -> if (!front) for (i in 0..12) { val a = i * 360f / 13 + turn * 0.1f; val tall = r * (0.40f + 0.16f * (i * 7 % 5) / 4f); rotate(a, c) { drawPath(Path().apply { moveTo(c.x - r * 0.26f, c.y - r * 0.86f); quadraticTo(c.x - r * 0.2f, c.y - r * 0.9f - tall * 0.5f, c.x + r * 0.05f, c.y - r * 0.9f - tall); quadraticTo(c.x + r * 0.06f, c.y - r * 0.9f - tall * 0.4f, c.x + r * 0.26f, c.y - r * 0.86f); close() }, Brush.verticalGradient(listOf(Color(0x00FF5A1F), Color(0xFFFF7A1F), Color(0xFFFFE27A)), c.y - r * 0.9f - tall, c.y - r * 0.8f)) } }
        Aura.Ring -> rotate(-16f, c) { drawArc(Brush.linearGradient(listOf(Color.White, top, low), c - Offset(r, 0f), c + Offset(r, 0f)), if (front) 8f else 188f, 164f, false, c - Offset(r * 1.42f, r * 0.34f) + Offset(0f, r * 0.12f), Size(r * 2.84f, r * 0.68f), style = Stroke(r * 0.12f, cap = StrokeCap.Round)) }
        Aura.Bolts -> if (front) for (i in 0..3) put(BOLT, seat(i, 4, 1.12f) , r * 0.28f, Color(0xFFFFE45C), i * 40f - 50f)
        else -> if (front) for (i in 0..6) { val s = r * (0.10f + 0.07f * (i * 3 % 4) / 3f); val at = seat(i, 7, 1.08f + 0.08f * (i % 2)); when (k) {
            Aura.Sparkles -> { put(TWINKLE, at, s * 1.6f, Color.White); put(TWINKLE, at, s * 0.9f, top) }
            Aura.Hearts -> put(HEART, at, s, Color(0xFFFF5C8A), i * 17f - 45f)
            Aura.Bubbles -> { drawCircle(Color.White.copy(alpha = 0.22f), s * 1.2f, at); drawCircle(Color.White.copy(alpha = 0.8f), s * 1.2f, at, style = Stroke(r * 0.025f)); drawCircle(Color.White, s * 0.28f, at - Offset(s * 0.4f, s * 0.45f)) }
            Aura.Snow -> for (q in 0..2) rotate(q * 60f + i * 20f, at) { drawLine(Color.White, at - Offset(s * 1.1f, 0f), at + Offset(s * 1.1f, 0f), r * 0.035f, StrokeCap.Round) }
            Aura.Notes -> { val q = if (i % 2 == 0) Color.White else top; drawOval(q, at - Offset(s, s * 0.7f), Size(s * 1.7f, s * 1.3f)); drawLine(q, at + Offset(s * 0.62f, 0f), at + Offset(s * 0.62f, -s * 2.5f), r * 0.035f, StrokeCap.Round); drawLine(q, at + Offset(s * 0.62f, -s * 2.5f), at + Offset(s * 1.5f, -s * 1.9f), r * 0.05f, StrokeCap.Round) }
            Aura.Leaves -> put(LEAF, at, s * 1.3f, if (i % 3 == 0) Color(0xFFFFB347) else Color(0xFF6BD67A), i * 51f)
            else -> Unit } }
    }
}
private val TWINKLE = Path().apply { moveTo(0f, -1f); quadraticTo(0.12f, -0.12f, 1f, 0f); quadraticTo(0.12f, 0.12f, 0f, 1f); quadraticTo(-0.12f, 0.12f, -1f, 0f); quadraticTo(-0.12f, -0.12f, 0f, -1f); close() }
private val BOLT = Path().apply { moveTo(0.25f, -1f); lineTo(-0.5f, 0.15f); lineTo(-0.05f, 0.15f); lineTo(-0.25f, 1f); lineTo(0.5f, -0.2f); lineTo(0.05f, -0.2f); close() }
private val LEAF = Path().apply { moveTo(0f, -1f); quadraticTo(0.9f, -0.1f, 0f, 1f); quadraticTo(-0.9f, -0.1f, 0f, -1f); close() }

/** Whether a finger at ([x], [y]), in shares of him, is on his body, so drawing there makes sense. */
internal fun onHim(x: Float, y: Float) = hypot(x, y) < Art.SPAN

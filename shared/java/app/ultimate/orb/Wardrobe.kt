package app.ultimate.orb

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** The colour of his body, from the top left to the bottom right. */
enum class Paint(val label: String, val a: Long, val b: Long) {
    Sky("Sky", 0xFF8E7CFF, 0xFF4FC3F7), Bubblegum("Bubblegum", 0xFFFF8AD1, 0xFFB57BFF), Mint("Mint", 0xFF7DF3C0, 0xFF2FB9A8), Sunset("Sunset", 0xFFFFB347, 0xFFFF5F7E),
    Lava("Lava", 0xFFFF8A3D, 0xFFD7263D), Gold("Gold", 0xFFFFE27A, 0xFFE09A1B), Ocean("Ocean", 0xFF4FC3F7, 0xFF2747C9), Galaxy("Galaxy", 0xFFB44DFF, 0xFF2B1B7A), Silver("Silver", 0xFFF1F4FA, 0xFF8E99AE),
    /** The sun by day and the moon by night. */ Heaven("Sun & moon", 0xFFFFD54A, 0xFFFF9A2E)
}
enum class Topper(val label: String) { None("Nothing"), Cap("Cap"), Beanie("Beanie"), Crown("Crown"), TopHat("Top hat"), Cowboy("Cowboy hat"), Wizard("Wizard hat"), Pirate("Pirate hat"), Chef("Chef hat"), Flower("Flower"), Cat("Cat ears"), Bunny("Bunny ears"), Halo("Halo"), Horns("Horns"), Party("Party hat"), Nightcap("Nightcap"), Propeller("Propeller cap"), Space("Space helmet"), Unicorn("Unicorn horn") }
enum class Specs(val label: String) { None("Nothing"), Round("Round glasses"), Shades("Sunglasses"), Stars("Star glasses"), Hearts("Heart glasses"), Patch("Eye patch"), Monocle("Monocle"), Mustache("Mustache"), Blush("Rosy cheeks"), Freckles("Freckles") }
enum class Neck(val label: String) { None("Nothing"), Bow("Bow tie"), Tie("Tie"), Scarf("Scarf"), Cape("Red cape"), Cloak("Star cloak"), Bandana("Bandana"), Chain("Gold chain"), Bell("Bell"), Medal("Medal"), Wings("Wings"), Jetpack("Jetpack") }

/** Whether it swings when he moves. */
internal val Neck.hangs get() = this == Neck.Tie || this == Neck.Bell || this == Neck.Medal || this == Neck.Chain || this == Neck.Bow

/** How he talks when you play with him. [says] is a taste of it. */
enum class Temper(val label: String, val says: String) {
    Cheeky("Cheeky", "Is that all you've got?"), Sweet("Sweet", "You make my day, you know that?"), Chill("Chill", "Easy. We've got all day."), Hype("Hype", "LET'S GOOO!"), Grumpy("Grumpy", "Oh. You again."), Fancy("Fancy", "Good day. Splendid thumb.")
}

/** Everything you chose for him. He wears it wherever he is. */
data class Style(val paint: Paint = Paint.Sky, val top: Topper = Topper.None, val specs: Specs = Specs.None, val neck: Neck = Neck.None, val temper: Temper = Temper.Cheeky, /** What you made of his body itself. */ val made: Making = Making.NONE) {
    val high get() = if (made.high >= 0) Color(0xFF000000 or made.high.toLong()) else Color(paint.a)
    val low get() = if (made.low >= 0) Color(0xFF000000 or made.low.toLong()) else Color(paint.b)
    /** The sun and moon are round and have their own light, so they only show on his own body. */ val heavenly get() = paint == Paint.Heaven && made.shape == Shape.Own && made.high < 0
    fun encode() = (listOf(paint, top, specs, neck, temper).map { it.name } + if (made.plain) emptyList() else made.encode()).joinToString(",")
    /** The same clothes, whatever his temper. */
    fun sameLook(o: Style) = copy(temper = o.temper) == o
    companion object {
        /** Anything this version doesn't know is left off; the rest stays. */
        fun decode(text: String?): Style {
            val p = text.orEmpty().split(',')
            fun <T : Enum<T>> at(i: Int, all: List<T>) = all.firstOrNull { it.name == p.getOrNull(i) } ?: all.first()
            return Style(at(0, Paint.entries), at(1, Topper.entries), at(2, Specs.entries), at(3, Neck.entries), at(4, Temper.entries), Making.decode(p.drop(5)))
        }
        val SETS = listOf(
            "No outfit" to Style(), "Wizard" to Style(Paint.Galaxy, Topper.Wizard, Specs.None, Neck.Cloak), "Cowboy" to Style(Paint.Sunset, Topper.Cowboy, Specs.None, Neck.Bandana),
            "Hero" to Style(Paint.Ocean, Topper.None, Specs.None, Neck.Cape), "Royal" to Style(Paint.Gold, Topper.Crown, Specs.None, Neck.Cape), "Pirate" to Style(Paint.Lava, Topper.Pirate, Specs.Patch, Neck.Chain),
            "Kitty" to Style(Paint.Bubblegum, Topper.Cat, Specs.Blush, Neck.Bell), "Gentleman" to Style(Paint.Silver, Topper.TopHat, Specs.Monocle, Neck.Bow), "Rock star" to Style(Paint.Lava, Topper.Horns, Specs.Stars, Neck.Chain),
            "Cozy" to Style(Paint.Mint, Topper.Beanie, Specs.Round, Neck.Scarf), "Angel" to Style(Paint.Silver, Topper.Halo, Specs.Blush, Neck.None), "Chef" to Style(Paint.Sunset, Topper.Chef, Specs.Mustache, Neck.Bandana),
            "Sun and moon" to Style(Paint.Heaven), "Astronaut" to Style(Paint.Silver, Topper.Space, Specs.None, Neck.Jetpack), "Unicorn" to Style(Paint.Bubblegum, Topper.Unicorn, Specs.Blush, Neck.Wings), "Pilot" to Style(Paint.Sunset, Topper.Propeller, Specs.Round, Neck.Scarf),
            "Ghost" to Style(Paint.Silver, made = Making(Shape.Ghost, eyes = Eyes.Big, aura = Aura.Halo)), "Dragon" to Style(Paint.Lava, Topper.None, Specs.None, Neck.Wings, made = Making(Shape.Dragon, Skin.Scales, Eyes.Cat, Mouth.Fangs, Aura.Flames)),
            "Alien" to Style(Paint.Mint, made = Making(Shape.Alien, Skin.None, Eyes.Three, Mouth.Smirk, Aura.Ring)), "Slime" to Style(Paint.Mint, made = Making(Shape.Slime, Skin.Spots, Eyes.Sparkle, Mouth.Tongue, Aura.Bubbles)),
            "Tiger" to Style(Paint.Sunset, made = Making(Shape.Cat, Skin.Tiger, Eyes.Cat, Mouth.Whiskers)), "Monster" to Style(Paint.Galaxy, Topper.Horns, made = Making(Shape.Spiky, Skin.Spots, Eyes.One, Mouth.Grin)),
            "Robot" to Style(Paint.Silver, made = Making(Shape.Cube, Skin.Circuit, Eyes.Visor, Mouth.Zip, Aura.Bolts, eye = 0x3FF5E0)), "Skeleton" to Style(Paint.Silver, made = Making(Shape.Own, Skin.Bones, Eyes.Button, Mouth.Stitch)),
            "Crystal" to Style(Paint.Ocean, made = Making(Shape.Crystal, Skin.None, Eyes.Sparkle, Mouth.Own, Aura.Sparkles)), "Froggy" to Style(Paint.Mint, Topper.Crown, made = Making(Shape.Frog, Skin.Spots, Eyes.Big, Mouth.Own)),
            "Spring" to Style(Paint.Mint, Topper.Flower, Specs.Freckles, Neck.Bow), "Bunny" to Style(Paint.Bubblegum, Topper.Bunny, Specs.Blush, Neck.Bow),
        )
        /** Something he isn't wearing now; most of the time not everything at once. */
        fun shuffle(now: Style, r: Random = Random): Style { while (true) {
            val s = Style(Paint.entries.random(r), Topper.entries.random(r), if (r.nextInt(3) == 0) Specs.None else Specs.entries.random(r), if (r.nextInt(3) == 0) Neck.None else Neck.entries.random(r), now.temper,
                Making(if (r.nextInt(3) == 0) Shape.Own else Shape.entries.random(r), if (r.nextInt(2) == 0) Skin.None else Skin.entries.random(r), if (r.nextInt(2) == 0) Eyes.Own else Eyes.entries.random(r), if (r.nextInt(2) == 0) Mouth.Own else Mouth.entries.random(r), if (r.nextInt(3) > 0) Aura.None else Aura.entries.random(r), art = now.made.art))
            if (!s.sameLook(now) && s.top != now.top) return s
        } }
    }
}

private val EDGE = Color(0xFF11151F); private val GOLD = Color(0xFFFFC857)

/** What hangs behind him: only a cape's sides show. */
internal fun DrawScope.cape(n: Neck, d: Float, c: Offset, bx: Float = 0f, by: Float = 0f) {
    if (n != Neck.Cape && n != Neck.Cloak) return
    val (a, b) = if (n == Neck.Cape) Color(0xFFFF4B5C) to Color(0xFFA3122B) else Color(0xFF6B4DFF) to Color(0xFF1B1147)
    val p = Path().apply { // The hem goes with the wind and the shoulders stay.
        val hx = bx.coerceIn(-1f, 1f) * d * 0.2f; val hy = d * 0.49f + (by.coerceIn(-1f, 0.4f)) * d * 0.3f; val mid = hy - d * 0.07f
        moveTo(c.x - d * 0.34f, c.y + d * 0.02f); quadraticTo(c.x - d * 0.47f + hx * 0.3f, c.y + hy * 0.57f, c.x - d * 0.5f + hx, c.y + hy); for (i in 0..3) { val x = c.x - d * 0.5f + hx + d * 0.25f * i; quadraticTo(x + d * 0.125f, c.y + mid, x + d * 0.25f, c.y + hy) }; quadraticTo(c.x + d * 0.47f + hx * 0.3f, c.y + hy * 0.57f, c.x + d * 0.34f, c.y + d * 0.02f); close() }
    drawPath(p, Brush.verticalGradient(listOf(a, b), c.y, c.y + d * 0.5f)); drawPath(p, EDGE.copy(alpha = 0.35f), style = Stroke(d * 0.012f, join = StrokeJoin.Round))
    if (n == Neck.Cloak) for ((x, y) in listOf(-0.42f to 0.38f, 0.42f to 0.36f, -0.37f to 0.45f, 0.36f to 0.45f)) drawPath(Bits.star(c + Offset(x * d + bx.coerceIn(-1f, 1f) * d * 0.2f * y / 0.49f, y * d + by.coerceIn(-1f, 0.4f) * d * 0.3f * y / 0.49f), d * 0.022f), GOLD)
}

/** What is round his neck, which on a ball is low in front. It moves a little with his head. */
internal fun DrawScope.neck(n: Neck, d: Float, c: Offset) {
    val at = c + Offset(0f, d * 0.355f)
    fun band(color: Color, width: Float) = drawArc(color, 38f, 104f, false, c - Offset(d * 0.42f, d * 0.42f), Size(d * 0.84f, d * 0.8f), style = Stroke(width, cap = StrokeCap.Round))
    when (n) {
        Neck.None -> Unit
        Neck.Bow -> { for (s in intArrayOf(-1, 1)) { val p = Path().apply { moveTo(at.x, at.y); lineTo(at.x + s * d * 0.14f, at.y - d * 0.075f); quadraticTo(at.x + s * d * 0.165f, at.y, at.x + s * d * 0.14f, at.y + d * 0.075f); close() }
            drawPath(p, Color(0xFFFF4B5C)); drawPath(p, EDGE, style = Stroke(d * 0.012f, join = StrokeJoin.Round)) }; drawCircle(Color(0xFFD12B45), d * 0.035f, at) }
        Neck.Tie -> { val p = Path().apply { moveTo(at.x - d * 0.035f, at.y - d * 0.02f); lineTo(at.x + d * 0.035f, at.y - d * 0.02f); lineTo(at.x + d * 0.055f, at.y + d * 0.09f); lineTo(at.x, at.y + d * 0.135f); lineTo(at.x - d * 0.055f, at.y + d * 0.09f); close() }
            drawPath(p, Brush.linearGradient(listOf(Color(0xFF5C8DFF), Color(0xFF2747C9)), at, at + Offset(0f, d * 0.13f))); drawPath(p, EDGE, style = Stroke(d * 0.012f, join = StrokeJoin.Round))
            drawRoundRect(Color(0xFF8FB1FF), at + Offset(-d * 0.045f, -d * 0.055f), Size(d * 0.09f, d * 0.05f), CornerRadius(d * 0.015f)) }
        Neck.Scarf -> { val red = Color(0xFFFF7A59); drawRoundRect(red, c + Offset(d * 0.13f, d * 0.33f), Size(d * 0.12f, d * 0.165f), CornerRadius(d * 0.03f)); band(red, d * 0.11f)
            for (k in 0..4) { val t = (50f + k * 20f) * PI.toFloat() / 180f; val m = c + Offset(d * 0.42f * cos(t), -d * 0.02f + d * 0.4f * sin(t)); drawLine(Color.White.copy(alpha = 0.8f), m - Offset(0f, d * 0.035f), m + Offset(0f, d * 0.035f), d * 0.02f, StrokeCap.Round) } }
        Neck.Bandana -> { val p = Path().apply { moveTo(at.x - d * 0.3f, at.y - d * 0.05f); quadraticTo(at.x, at.y + d * 0.05f, at.x + d * 0.3f, at.y - d * 0.05f); lineTo(at.x, at.y + d * 0.14f); close() }
            drawPath(p, Color(0xFFE5394F)); drawPath(p, EDGE, style = Stroke(d * 0.012f, join = StrokeJoin.Round)); for ((x, y) in listOf(-0.12f to 0.02f, 0.12f to 0.02f, 0f to 0.05f, 0f to 0.1f)) drawCircle(Color.White, d * 0.012f, at + Offset(x * d, y * d)) }
        Neck.Chain -> { band(GOLD, d * 0.035f); drawPath(Bits.star(at + Offset(0f, d * 0.045f), d * 0.07f), GOLD); drawPath(Bits.star(at + Offset(0f, d * 0.045f), d * 0.07f), Color(0xFF8A5A00), style = Stroke(d * 0.01f)) }
        Neck.Bell -> { band(Color(0xFFFF4B5C), d * 0.045f); drawCircle(GOLD, d * 0.06f, at + Offset(0f, d * 0.055f)); drawLine(Color(0xFF8A5A00), at + Offset(-d * 0.055f, d * 0.05f), at + Offset(d * 0.055f, d * 0.05f), d * 0.012f); drawCircle(Color(0xFF8A5A00), d * 0.014f, at + Offset(0f, d * 0.085f)) }
        Neck.Medal -> { band(Color(0xFF4F8DFF), d * 0.04f); drawCircle(GOLD, d * 0.07f, at + Offset(0f, d * 0.055f)); drawCircle(Color(0xFF8A5A00), d * 0.07f, at + Offset(0f, d * 0.055f), style = Stroke(d * 0.012f)); drawPath(Bits.star(at + Offset(0f, d * 0.055f), d * 0.045f), Color(0xFFFFF3C4)) }
        Neck.Wings -> Unit
        Neck.Jetpack -> { for (s in intArrayOf(-1, 1)) drawLine(Color(0xFF3A435C), at + Offset(s * d * 0.33f, -d * 0.17f), at + Offset(s * d * 0.03f, d * 0.02f), d * 0.045f, StrokeCap.Round); drawCircle(Color(0xFFFF4B5C), d * 0.04f, at + Offset(0f, d * 0.02f)) }
        Neck.Cape, Neck.Cloak -> { band(if (n == Neck.Cape) Color(0xFFE5394F) else Color(0xFF6B4DFF), d * 0.05f); drawCircle(GOLD, d * 0.035f, at) }
    }
}

/** On his face, so it turns with it. The eyes are at [c] a little up, a sixth of him apart. */
internal fun DrawScope.specs(s: Specs, d: Float, c: Offset) {
    val y = c.y - d * 0.035f
    fun both(draw: (Offset, Int) -> Unit) { for (k in intArrayOf(-1, 1)) draw(Offset(c.x + k * d * 0.158f, y), k) }
    fun bridge(color: Color) = drawLine(color, Offset(c.x - d * 0.035f, y - d * 0.015f), Offset(c.x + d * 0.035f, y - d * 0.015f), d * 0.022f, StrokeCap.Round)
    when (s) {
        Specs.None, Specs.Shades -> Unit
        Specs.Round -> { both { at, k -> drawCircle(Color.White.copy(alpha = 0.10f), d * 0.125f, at); drawCircle(GOLD, d * 0.125f, at, style = Stroke(d * 0.022f)); drawLine(GOLD, at + Offset(k * d * 0.125f, -d * 0.01f), at + Offset(k * d * 0.2f, -d * 0.04f), d * 0.02f, StrokeCap.Round) }; bridge(GOLD) }
        Specs.Stars, Specs.Hearts -> { val ink = if (s == Specs.Stars) Color(0xFFFFE066) else Color(0xFFFF6FA8)
            both { at, _ -> val p = if (s == Specs.Stars) Bits.star(at, d * 0.165f) else heart(at + Offset(0f, d * 0.01f), d * 0.14f); drawPath(p, ink.copy(alpha = 0.30f)); drawPath(p, ink, style = Stroke(d * 0.026f, join = StrokeJoin.Round)) }; bridge(ink) }
        Specs.Patch -> { val at = Offset(c.x + d * 0.158f, y); drawLine(Color(0xFF3A2A22), Offset(c.x - d * 0.36f, y - d * 0.2f), Offset(c.x + d * 0.4f, y + d * 0.04f), d * 0.025f, StrokeCap.Round); drawOval(Color(0xFF3A2A22), at - Offset(d * 0.105f, d * 0.115f), Size(d * 0.21f, d * 0.23f)); drawOval(Color(0xFF6B5245), at - Offset(d * 0.105f, d * 0.115f), Size(d * 0.21f, d * 0.23f), style = Stroke(d * 0.014f)) }
        Specs.Monocle -> { val at = Offset(c.x + d * 0.158f, y); drawCircle(Color.White.copy(alpha = 0.12f), d * 0.13f, at); drawCircle(GOLD, d * 0.13f, at, style = Stroke(d * 0.026f)); drawPath(Path().apply { moveTo(at.x + d * 0.1f, at.y + d * 0.085f); quadraticTo(at.x + d * 0.17f, at.y + d * 0.2f, at.x + d * 0.09f, at.y + d * 0.3f) }, GOLD, style = Stroke(d * 0.014f, cap = StrokeCap.Round)) }
        Specs.Mustache -> { val m = Offset(c.x, c.y + d * 0.085f); for (k in intArrayOf(-1, 1)) { val p = Path().apply { moveTo(m.x, m.y - d * 0.015f); quadraticTo(m.x + k * d * 0.09f, m.y - d * 0.05f, m.x + k * d * 0.14f, m.y + d * 0.015f); quadraticTo(m.x + k * d * 0.18f, m.y + d * 0.03f, m.x + k * d * 0.19f, m.y - d * 0.03f); quadraticTo(m.x + k * d * 0.2f, m.y + d * 0.07f, m.x + k * d * 0.1f, m.y + d * 0.06f); quadraticTo(m.x + k * d * 0.03f, m.y + d * 0.055f, m.x, m.y + d * 0.02f); close() }
            drawPath(p, Color(0xFFB9743C)); drawPath(p, Color(0xFF5E3413), style = Stroke(d * 0.01f)) } }
        Specs.Blush -> both { at, k -> drawOval(Color(0xFFFF7FB0).copy(alpha = 0.65f), at + Offset(k * d * 0.09f - d * 0.06f, d * 0.105f), Size(d * 0.12f, d * 0.07f)) }
        Specs.Freckles -> both { at, k -> for ((x, dy) in listOf(0.03f to 0.13f, 0.075f to 0.115f, 0.115f to 0.135f, 0.055f to 0.165f, 0.1f to 0.17f)) drawCircle(Color(0xFFFFB38A), d * 0.013f, at + Offset(k * d * x, d * dy)) }
    }
}

private fun heart(c: Offset, r: Float) = Path().apply { moveTo(c.x, c.y + r * 0.95f); cubicTo(c.x - r * 1.5f, c.y - r * 0.1f, c.x - r * 0.75f, c.y - r * 1.15f, c.x, c.y - r * 0.4f); cubicTo(c.x + r * 0.75f, c.y - r * 1.15f, c.x + r * 1.5f, c.y - r * 0.1f, c.x, c.y + r * 0.95f); close() }

/** On his head. Nothing goes above the edge of where he is drawn, half of him from the middle. */
internal fun DrawScope.topper(t: Topper, d: Float, c: Offset, whirl: Float = 0f) {
    val top = c + Offset(0f, -d * 0.31f)
    fun p(build: Path.() -> Unit) = Path().apply(build)
    fun x(v: Float) = top.x + v * d
    fun y(v: Float) = top.y + v * d
    fun shape(path: Path, brush: Brush) { drawPath(path, brush); drawPath(path, EDGE.copy(alpha = 0.75f), style = Stroke(d * 0.012f, join = StrokeJoin.Round)) }
    fun fade(a: Long, b: Long) = Brush.verticalGradient(listOf(Color(a), Color(b)), y(-0.19f), y(0.06f))
    when (t) {
        Topper.None -> Unit
        Topper.Cap -> rotate(-7f, top) { shape(p { moveTo(x(-0.27f), y(0.02f)); cubicTo(x(-0.26f), y(-0.22f), x(0.26f), y(-0.22f), x(0.27f), y(0.02f)); close() }, fade(0xFFFF5F6D, 0xFFC4243B)); shape(p { moveTo(x(0.05f), y(0.0f)); quadraticTo(x(0.36f), y(-0.04f), x(0.44f), y(0.055f)); quadraticTo(x(0.25f), y(0.045f), x(0.05f), y(0.045f)); close() }, fade(0xFFC4243B, 0xFF8E1427)); drawCircle(Color.White, d * 0.02f, Offset(x(0f), y(-0.155f))); drawPath(Bits.star(Offset(x(-0.02f), y(-0.065f)), d * 0.05f), Color.White) }
        Topper.Beanie -> { shape(p { moveTo(x(-0.29f), y(0.03f)); cubicTo(x(-0.29f), y(-0.21f), x(0.29f), y(-0.21f), x(0.29f), y(0.03f)); close() }, fade(0xFF5EC8E5, 0xFF2D86B3)); drawRoundRect(Color(0xFFE9F7FF), Offset(x(-0.31f), y(-0.025f)), Size(d * 0.62f, d * 0.085f), CornerRadius(d * 0.04f)); for (k in -4..4) drawLine(Color(0xFFB5D8E8), Offset(x(k * 0.062f), y(-0.01f)), Offset(x(k * 0.062f), y(0.045f)), d * 0.01f, StrokeCap.Round); drawCircle(Color.White, d * 0.045f, Offset(x(0f), y(-0.14f))) }
        Topper.Crown -> { shape(p { moveTo(x(-0.21f), y(0.03f)); lineTo(x(-0.25f), y(-0.13f)); lineTo(x(-0.115f), y(-0.05f)); lineTo(x(0f), y(-0.175f)); lineTo(x(0.115f), y(-0.05f)); lineTo(x(0.25f), y(-0.13f)); lineTo(x(0.21f), y(0.03f)); close() }, fade(0xFFFFF0A3, 0xFFF0A91F)); for ((k, ink) in listOf(-0.12f to 0xFF4FC3F7, 0f to 0xFFFF4B5C, 0.12f to 0xFF7DF3C0)) drawCircle(Color(ink), d * 0.022f, Offset(x(k), y(-0.005f))); for ((k, v) in listOf(-0.25f to -0.13f, 0f to -0.165f, 0.25f to -0.13f)) drawCircle(Color.White, d * 0.018f, Offset(x(k), y(v))) }
        Topper.TopHat -> rotate(8f, top) { shape(p { moveTo(x(-0.15f), y(0.02f)); lineTo(x(-0.165f), y(-0.165f)); lineTo(x(0.165f), y(-0.165f)); lineTo(x(0.15f), y(0.02f)); close() }, fade(0xFF4A5068, 0xFF1C2030)); drawRect(Color(0xFFE5394F), Offset(x(-0.154f), y(-0.045f)), Size(d * 0.308f, d * 0.04f)); drawRoundRect(Color(0xFF343A50), Offset(x(-0.27f), y(-0.01f)), Size(d * 0.54f, d * 0.05f), CornerRadius(d * 0.025f)); drawRoundRect(Color.White.copy(alpha = 0.35f), Offset(x(-0.27f), y(-0.01f)), Size(d * 0.54f, d * 0.05f), CornerRadius(d * 0.025f), style = Stroke(d * 0.008f)) }
        Topper.Cowboy -> { shape(p { moveTo(x(-0.18f), y(0.01f)); cubicTo(x(-0.19f), y(-0.2f), x(-0.08f), y(-0.19f), x(0f), y(-0.13f)); cubicTo(x(0.08f), y(-0.19f), x(0.19f), y(-0.2f), x(0.18f), y(0.01f)); close() }, fade(0xFFD79A5B, 0xFF9A5F2A)); drawRect(Color(0xFF5E3413), Offset(x(-0.183f), y(-0.045f)), Size(d * 0.366f, d * 0.035f)); shape(p { moveTo(x(-0.44f), y(-0.075f)); quadraticTo(x(-0.36f), y(0.03f), x(0f), y(0.0f)); quadraticTo(x(0.36f), y(0.03f), x(0.44f), y(-0.075f)); quadraticTo(x(0.36f), y(0.09f), x(0f), y(0.065f)); quadraticTo(x(-0.36f), y(0.09f), x(-0.44f), y(-0.075f)); close() }, fade(0xFFC98A4B, 0xFF8A5222)) }
        Topper.Wizard -> { shape(p { moveTo(x(-0.2f), y(0.02f)); quadraticTo(x(-0.09f), y(-0.12f), x(-0.02f), y(-0.18f)); quadraticTo(x(0.12f), y(-0.19f), x(0.16f), y(-0.12f)); quadraticTo(x(0.09f), y(-0.13f), x(0.09f), y(-0.1f)); lineTo(x(0.2f), y(0.02f)); close() }, fade(0xFF7A5CFF, 0xFF2B1B7A)); shape(p { moveTo(x(-0.36f), y(0.05f)); quadraticTo(x(0f), y(-0.05f), x(0.36f), y(0.05f)); quadraticTo(x(0f), y(0.1f), x(-0.36f), y(0.05f)); close() }, fade(0xFF6B4DFF, 0xFF3A2699)); for ((a, b, r) in listOf(Triple(-0.05f, -0.06f, 0.035f), Triple(0.07f, -0.03f, 0.022f), Triple(0.01f, -0.13f, 0.018f))) drawPath(Bits.star(Offset(x(a), y(b)), d * r), GOLD) }
        Topper.Pirate -> { shape(p { moveTo(x(-0.37f), y(0.05f)); quadraticTo(x(-0.26f), y(-0.05f), x(-0.2f), y(-0.12f)); quadraticTo(x(0f), y(-0.23f), x(0.2f), y(-0.12f)); quadraticTo(x(0.26f), y(-0.05f), x(0.37f), y(0.05f)); quadraticTo(x(0f), y(-0.03f), x(-0.37f), y(0.05f)); close() }, fade(0xFF454B61, 0xFF1A1E2C)); drawPath(p { moveTo(x(-0.35f), y(0.045f)); quadraticTo(x(0f), y(-0.04f), x(0.35f), y(0.045f)) }, GOLD, style = Stroke(d * 0.018f, cap = StrokeCap.Round))
            for (k in intArrayOf(-1, 1)) drawLine(Color.White, Offset(x(-0.055f * k), y(-0.055f)), Offset(x(0.055f * k), y(-0.03f)), d * 0.016f, StrokeCap.Round); drawCircle(Color.White, d * 0.042f, Offset(x(0f), y(-0.095f))); for (k in intArrayOf(-1, 1)) drawCircle(EDGE, d * 0.011f, Offset(x(0.016f * k), y(-0.097f))) }
        Topper.Chef -> { for ((k, v, r) in listOf(Triple(-0.12f, -0.085f, 0.09f), Triple(0.12f, -0.085f, 0.09f), Triple(0f, -0.1f, 0.09f))) { drawCircle(Color.White, d * r, Offset(x(k), y(v))); drawCircle(Color(0xFFC9D2E0), d * r, Offset(x(k), y(v)), style = Stroke(d * 0.01f)) }; drawRoundRect(Color.White, Offset(x(-0.18f), y(-0.085f)), Size(d * 0.36f, d * 0.13f), CornerRadius(d * 0.02f)); drawRoundRect(Color(0xFFDDE4EE), Offset(x(-0.18f), y(0.0f)), Size(d * 0.36f, d * 0.045f), CornerRadius(d * 0.015f)) }
        Topper.Flower -> { val at = Offset(x(0.17f), y(0.01f)); for (k in 0..5) { val a = k * PI.toFloat() / 3; drawCircle(Color(0xFFFF9EC4), d * 0.055f, at + Offset(cos(a), sin(a)) * (d * 0.062f)); drawCircle(Color(0xFFD9608F), d * 0.055f, at + Offset(cos(a), sin(a)) * (d * 0.062f), style = Stroke(d * 0.007f)) }; drawCircle(GOLD, d * 0.045f, at) }
        Topper.Cat -> for (k in intArrayOf(-1, 1)) { shape(p { moveTo(x(0.33f * k), y(0.12f)); lineTo(x(0.31f * k), y(-0.15f)); lineTo(x(0.1f * k), y(-0.05f)); close() }, fade(0xFF5C6178, 0xFF2A2E40)); drawPath(p { moveTo(x(0.285f * k), y(0.045f)); lineTo(x(0.28f * k), y(-0.09f)); lineTo(x(0.17f * k), y(-0.035f)); close() }, Color(0xFFFF9EC4)) }
        Topper.Bunny -> for (k in intArrayOf(-1, 1)) rotate(k * 14f, Offset(x(0.12f * k), y(0.03f))) { val o = Offset(x(0.12f * k) - d * 0.062f, y(-0.17f)); drawOval(Color.White, o, Size(d * 0.124f, d * 0.25f)); drawOval(Color(0xFFB9C2D4), o, Size(d * 0.124f, d * 0.25f), style = Stroke(d * 0.012f)); drawOval(Color(0xFFFFB3CF), o + Offset(d * 0.032f, d * 0.04f), Size(d * 0.06f, d * 0.17f)) }
        Topper.Halo -> { val o = Offset(x(-0.21f), y(-0.165f)); drawOval(GOLD.copy(alpha = 0.35f), o - Offset(d * 0.01f, d * 0.01f), Size(d * 0.44f, d * 0.13f), style = Stroke(d * 0.055f)); drawOval(Color(0xFFFFF0A3), o, Size(d * 0.42f, d * 0.11f), style = Stroke(d * 0.03f)) }
        Topper.Horns -> for (k in intArrayOf(-1, 1)) shape(p { moveTo(x(0.12f * k), y(-0.05f)); quadraticTo(x(0.26f * k), y(-0.06f), x(0.27f * k), y(-0.17f)); quadraticTo(x(0.38f * k), y(-0.04f), x(0.26f * k), y(0.05f)); close() }, fade(0xFFFF8A5C, 0xFFB3122B))
        Topper.Nightcap -> { shape(p { moveTo(x(-0.27f), y(0.02f)); cubicTo(x(-0.24f), y(-0.19f), x(0.02f), y(-0.2f), x(0.17f), y(-0.15f)); quadraticTo(x(0.36f), y(-0.09f), x(0.38f), y(0.1f)); quadraticTo(x(0.29f), y(-0.02f), x(0.26f), y(0.02f)); close() }, fade(0xFF7C8CFF, 0xFF3B3F9E)); for ((a, b) in listOf(-0.1f to -0.07f, 0.07f to -0.1f, 0.2f to -0.05f)) drawPath(Bits.star(Offset(x(a), y(b)), d * 0.024f), Color(0xFFFFE9A8)); drawRoundRect(Color(0xFFEFF2FF), Offset(x(-0.3f), y(-0.02f)), Size(d * 0.6f, d * 0.08f), CornerRadius(d * 0.04f)); drawCircle(Color.White, d * 0.05f, Offset(x(0.38f), y(0.12f))) }
        Topper.Propeller -> { shape(p { moveTo(x(-0.26f), y(0.03f)); cubicTo(x(-0.25f), y(-0.17f), x(0.25f), y(-0.17f), x(0.26f), y(0.03f)); close() }, Brush.horizontalGradient(listOf(Color(0xFFFF5F6D), Color(0xFFFFC857), Color(0xFF4FC3F7), Color(0xFF7DF3C0)), x(-0.26f), x(0.26f))); drawLine(EDGE, Offset(x(0f), y(-0.12f)), Offset(x(0f), y(-0.165f)), d * 0.02f); val w = cos(whirl * PI.toFloat() / 180f).let { if (kotlin.math.abs(it) < 0.15f) 0.15f else it }
            for ((s, ink) in listOf(-1 to Color(0xFFFF5F6D), 1 to Color(0xFF4FC3F7))) drawOval(ink, Offset(minOf(x(0f), x(0.19f * s * w)), y(-0.185f)), Size(kotlin.math.abs(d * 0.19f * w), d * 0.04f)); drawCircle(GOLD, d * 0.022f, Offset(x(0f), y(-0.165f))) }
        Topper.Space -> { drawCircle(Brush.radialGradient(0.55f to Color.Transparent, 1f to Color(0xFF9FDBFF).copy(alpha = 0.35f), center = c, radius = d * 0.5f), d * 0.5f, c); drawCircle(Color(0xFFDCEBFF), d * 0.49f, c, style = Stroke(d * 0.022f)); drawArc(Color.White.copy(alpha = 0.75f), 200f, 48f, false, c - Offset(d * 0.42f, d * 0.42f), Size(d * 0.84f, d * 0.84f), style = Stroke(d * 0.035f, cap = StrokeCap.Round)); drawLine(Color(0xFFDCEBFF), Offset(x(0.24f), y(-0.1f)), Offset(x(0.3f), y(-0.17f)), d * 0.02f, StrokeCap.Round); drawCircle(Color(0xFFFF4B5C), d * 0.026f, Offset(x(0.3f), y(-0.17f))) }
        Topper.Unicorn -> { for (k in intArrayOf(-1, 1)) shape(p { moveTo(x(0.3f * k), y(0.08f)); lineTo(x(0.29f * k), y(-0.11f)); lineTo(x(0.14f * k), y(-0.03f)); close() }, fade(0xFFFFFFFF, 0xFFE3D5FF)); for ((k, ink) in listOf(-0.1f to 0xFFFF9EC4, -0.03f to 0xFFB79CFF, 0.05f to 0xFF7DD8FF)) drawCircle(Color(ink), d * 0.055f, Offset(x(k), y(0.035f))); shape(p { moveTo(x(-0.055f), y(0.01f)); lineTo(x(0.02f), y(-0.188f)); lineTo(x(0.065f), y(0.01f)); close() }, fade(0xFFFFF3B0, 0xFFFFB53D)); for (k in 0..2) drawLine(Color(0xFFD98A1E), Offset(x(-0.04f + k * 0.018f), y(-0.03f - k * 0.045f)), Offset(x(0.052f - k * 0.012f), y(-0.05f - k * 0.045f)), d * 0.012f, StrokeCap.Round) }
        Topper.Party -> { shape(p { moveTo(x(-0.18f), y(0.03f)); lineTo(x(0f), y(-0.16f)); lineTo(x(0.18f), y(0.03f)); close() }, Brush.linearGradient(listOf(Color(0xFF7DF3E6), Color(0xFFB7A6FF)), top - Offset(d * 0.2f, 0f), top + Offset(d * 0.2f, 0f))); for ((a, b) in listOf(-0.08f to 0f, 0.06f to -0.01f, 0f to -0.07f)) drawCircle(Color(0xFFFFE066), d * 0.02f, Offset(x(a), y(b))); drawPath(Bits.star(Offset(x(0f), y(-0.145f)), d * 0.045f), Color(0xFFFFE066)) }
    }
}

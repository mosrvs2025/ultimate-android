package app.ultimate.launcher

import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/*
 * The showy effects, after the ones Linux desktops had (Compiz): water, wobbly windows, the cube, the magic lamp, burning and shattering. Each runs only
 * for the moment something happens and then stops, so a home left alone draws nothing. All are off when animations are off on the phone.
 */

/** How something you close goes away. */
enum class Goodbye(val label: String, val sub: String) {
    Fade("Quietly", "It fades, as before"), Lamp("Magic lamp", "Poured back where it came from"), Burn("Burn", "Goes up in flames"), Shatter("Shatter", "Breaks and falls"),
    Surprise("Surprise me", "A different one each time"),
}

/** How pages turn. */
enum class PageTurn(val label: String) { Slide("Slide"), Cube("Cube"), Cards("Cards") }

data class Effects(val water: Boolean = true, val wobble: Boolean = true, val pages: PageTurn = PageTurn.Cube, val goodbye: Goodbye = Goodbye.Lamp,
    /** The main switch. Off keeps the choices for when they are switched on again. */
    val on: Boolean = true,
    /** Whether an app you leave goes away the same way. */
    val apps: Boolean = true,
    /** Stars and fireflies when the room is dark. */
    val night: Boolean = true,
    /** The galaxy behind home never quite stands still. */
    val drift: Boolean = true,
    /** The minute turns in stars, over the galaxy. */
    val stars: Boolean = true,
    /** The real sun, moon and weather over home. */
    val sky: Boolean = true) {
    /** What home does: nothing showy while they are off. */
    val now get() = if (on) this else Calm
    fun encode() = "$water,$wobble,${pages.name},${goodbye.name},$on,$apps,$night,$drift,$stars,$sky"
    companion object {
        val Calm = Effects(false, false, PageTurn.Slide, Goodbye.Fade, apps = false, night = false, drift = false, stars = false)
        val Fun = Effects()
        val Wild = Effects(goodbye = Goodbye.Burn)
        fun decode(s: String): Effects? = s.split(',').takeIf { it.size in 4..10 }?.let { p ->
            Effects(p[0].toBooleanStrictOrNull() ?: return null, p[1].toBooleanStrictOrNull() ?: return null, PageTurn.entries.firstOrNull { it.name == p[2] } ?: return null, Goodbye.entries.firstOrNull { it.name == p[3] } ?: return null,
                if (p.size >= 5) p[4].toBooleanStrictOrNull() ?: return null else true, if (p.size >= 6) p[5].toBooleanStrictOrNull() ?: return null else true, if (p.size >= 7) p[6].toBooleanStrictOrNull() ?: return null else true, if (p.size >= 8) p[7].toBooleanStrictOrNull() ?: return null else true, if (p.size >= 9) p[8].toBooleanStrictOrNull() ?: return null else true, if (p.size == 10) p[9].toBooleanStrictOrNull() ?: return null else true)
        }
    }
}

/** What the effects are set to here. Calm wherever nobody says otherwise, and with animations off. */
internal val LocalEffects = staticCompositionLocalOf { Effects.Calm }

/** The shapes, kept apart from drawing so they can be tested. A mesh is x,y pairs, row by row. */
internal object FxMath {
    private fun smooth(p: Float) = p * p * (3 - 2 * p)

    /**
     * The magic lamp: [box] poured into [into] at [t] of the way. The edge nearest the target goes first and the rest follows down the neck. Fills [out].
     */
    fun lamp(box: Rect, into: Rect, t: Float, cols: Int, rows: Int, out: FloatArray) {
        val down = into.center.y >= box.center.y
        var i = 0
        for (r in 0..rows) {
            val v = r / rows.toFloat(); val near = if (down) v else 1 - v
            val p = (t * 1.9f - (1 - near) * 0.9f).coerceIn(0f, 1f)
            val narrow = smooth((t * 2.2f - (1 - near) * 0.7f).coerceIn(0f, 1f)); val fall = p * p
            val y = box.top + box.height * v
            for (c in 0..cols) {
                val u = c / cols.toFloat(); val x = box.left + box.width * u
                out[i++] = x + (into.left + into.width * u - x) * narrow
                out[i++] = y + (into.top + into.height * v - y) * fall
            }
        }
    }

    /** One corner's way when something shatters: pieces fly from the middle, turn and fall. [seed] differs for each piece. */
    fun shard(corner: Offset, middle: Offset, box: Rect, t: Float, seed: Int): Offset {
        fun rnd(k: Int) = (((seed * 73_856_093) xor (k * 19_349_663)) and 0xFFFF) / 65_535f
        val out = middle - box.center; val s = box.width.coerceAtLeast(box.height)
        val a = (rnd(1) - 0.5f) * 5f * t; val dx = corner.x - middle.x; val dy = corner.y - middle.y; val z = 1f - 0.35f * t
        return Offset(
            middle.x + (dx * cos(a) - dy * sin(a)) * z + out.x * t * (0.5f + rnd(2)) + (rnd(3) - 0.5f) * s * 0.25f * t,
            middle.y + (dx * sin(a) + dy * cos(a)) * z + out.y * t * 0.6f - s * 0.25f * t * rnd(4) + s * 1.3f * t * t)
    }

    class Flight(val at: Offset, val size: Float, /** Degrees it leans into the bow. */ val lean: Float, val alpha: Float)
    /** An icon going home: it comes up whole in the middle while home still settles, then swings over in one bow, leaning into it. Never stretched: an icon out of shape looks broken. */
    fun flight(box: Rect, into: Rect, t: Float): Flight {
        val from = box.center; val to = into.center; val rise = Offset(from.x + (to.x - from.x) * 0.15f, from.y - box.height * 0.45f)
        fun way(q: Float) = Offset((1 - q) * (1 - q) * from.x + 2 * (1 - q) * q * rise.x + q * q * to.x, (1 - q) * (1 - q) * from.y + 2 * (1 - q) * q * rise.y + q * q * to.y)
        if (t < HOLD) { val u = t / HOLD; val out = 1 - (1 - u) * (1 - u) * (1 - u); return Flight(from, box.width * (0.6f + 0.4f * out), 0f, (u * 2f).coerceAtMost(1f)) }
        val p = ((t - HOLD) / (1 - HOLD)).coerceIn(0f, 1f); val q = smooth(p); val a = way(q)
        return Flight(a, box.width + (into.width - box.width) * q, 16f * sin(p * 3.1416f) * ((to.x - from.x) / (box.width * 1.5f)).coerceIn(-1f, 1f), 1f)
    }
    /** The part of the way it stays in the middle. */
    const val HOLD = 0.3f

    /** The turn of a page [at] pages away from the front (1 is the next one), as the face of a cube: degrees, and which edge it turns on. */
    fun cube(at: Float): Pair<Float, Float> = at.coerceIn(-1f, 1f) * 90f to if (at > 0) 0f else 1f
}

/** A sheet of jelly. Its points lag behind when it is carried and swing back, each pulling on the ones beside it. In px, as offsets from where it should be. */
internal class Jelly(val n: Int = 6) {
    private val side = n + 1
    val x = FloatArray(side * side); val y = FloatArray(side * side)
    private val vx = FloatArray(side * side); private val vy = FloatArray(side * side)
    /** Held at ([u], [v]) of its size, it moved by ([dx], [dy]): the further from the finger, the more it stays behind. */
    fun carry(dx: Float, dy: Float, u: Float, v: Float) {
        for (r in 0 until side) for (c in 0 until side) { val i = r * side + c; val lag = (hypot(c / n.toFloat() - u, r / n.toFloat() - v) * 1.1f).coerceIn(0f, 1f); x[i] -= dx * lag; y[i] -= dy * lag }
    }
    /** Moves on by [sec]. False once it has come to rest, when it is exactly flat. */
    fun step(sec: Float): Boolean {
        val steps = (sec.coerceIn(0f, 0.05f) / 0.004f).toInt() + 1; val dt = sec.coerceIn(0f, 0.05f) / steps
        var most = 0f
        repeat(steps) { s ->
            for (r in 0 until side) for (c in 0 until side) {
                val i = r * side + c; var ax = 0f; var ay = 0f; var k = 0
                if (c > 0) { ax += x[i - 1]; ay += y[i - 1]; k++ }; if (c < n) { ax += x[i + 1]; ay += y[i + 1]; k++ }
                if (r > 0) { ax += x[i - side]; ay += y[i - side]; k++ }; if (r < n) { ax += x[i + side]; ay += y[i + side]; k++ }
                vx[i] += (-150f * x[i] + 420f * (ax / k - x[i]) - 9f * vx[i]) * dt; vy[i] += (-150f * y[i] + 420f * (ay / k - y[i]) - 9f * vy[i]) * dt
            }
            for (i in x.indices) { x[i] += vx[i] * dt; y[i] += vy[i] * dt; if (s == steps - 1) most = maxOf(most, abs(x[i]), abs(y[i]), abs(vx[i]) * 0.05f, abs(vy[i]) * 0.05f) }
        }
        if (most < 0.4f) { x.fill(0f); y.fill(0f); vx.fill(0f); vy.fill(0f); return false }
        return true
    }
    fun mesh(w: Float, h: Float, out: FloatArray) { var k = 0; for (r in 0 until side) for (c in 0 until side) { val i = r * side + c; out[k++] = w * c / n + x[i]; out[k++] = h * r / n + y[i] } }
}

// ---- going away

/** Takes a picture of something on home. Tests on a computer, which has no graphics chip to ask, put their own here. */
internal object FxPicture {
    val real: suspend (GraphicsLayer, Rect) -> android.graphics.Bitmap = { l, _ -> l.toImageBitmap().asAndroidBitmap().let { if (it.config == android.graphics.Bitmap.Config.ARGB_8888) it else it.copy(android.graphics.Bitmap.Config.ARGB_8888, false) } }
    var take = real
}

/** Something on its way out: a picture of it, where it was, and where it goes. */
internal class Ghost(val picture: android.graphics.Bitmap, val box: Rect, val into: Rect, val how: Goodbye,
    /** An app's icon on its way home: it stays whole, and lands. [aim] is where its place is by now, or null when it has none on the screen. */
    val drop: Boolean = false, val aim: () -> Rect? = { null }) {
    var t by mutableFloatStateOf(0f)
    private var at: Rect? = null
    /** Where it is heading. The dock may sort itself while it is on its way, so it is asked again each time, and turns there smoothly. */
    fun heading(): Rect { val to = aim() ?: at ?: into; val was = at; val now = if (was == null || t < 0.3f) to else androidx.compose.ui.geometry.lerp(was, to, 0.3f); at = now; return now }
    val lands get() = aim() != null
}

/** Lets things leave with an effect. The real thing is gone at once, so nothing waits for the show; only a picture of it is drawn, above home. */
internal class Leaving(private val scope: CoroutineScope) {
    private class Seen(val layer: GraphicsLayer) { var box = Rect.Zero }
    private val seen = HashMap<String, Seen>()
    private val going = HashSet<String>()
    val ghosts = mutableStateListOf<Ghost>()
    /** Where the icons in the dock are, so that an app can go back into its own. */
    val icons = HashMap<String, Rect>()

    /** What it will be this time, for "surprise me". */
    fun pick(how: Goodbye) = (if (how == Goodbye.Surprise) listOf(Goodbye.Lamp, Goodbye.Burn, Goodbye.Shatter).random() else how).possible()
    private suspend fun play(g: Ghost) { ghosts += g; try { animate(0f, 1f, animationSpec = tween(if (g.drop) 640 else if (g.how == Goodbye.Lamp) 460 else 900, easing = LinearEasing)) { v, _ -> g.t = v } } finally { ghosts -= g } }

    /** Plays [picture] leaving from [box], for something that was never on home itself. One at a time: coming home again starts over. */
    suspend fun away(picture: android.graphics.Bitmap, box: Rect, into: Rect, how: Goodbye) { val kind = pick(how); if (kind != Goodbye.Fade) play(Ghost(picture, box, into, kind)) }
    /** An app whose icon is in the air: its place is empty until it lands. */
    var flying by mutableStateOf<String?>(null); private set
    /** The one that landed last, and how many did. */
    var caught by mutableStateOf("" to 0); private set
    /** [pkg]'s icon goes from the middle of the screen into its place in the dock, or down off the screen into [floor] when it has none to be seen. */
    suspend fun home(pkg: String, picture: android.graphics.Bitmap, box: Rect, floor: Rect, landed: (Offset) -> Unit) {
        val g = Ghost(picture, box, floor, Goodbye.Lamp, drop = true) { icons[pkg] }; flying = pkg
        try { play(g); icons[pkg]?.let { caught = pkg to caught.second + 1; landed(it.center) } } finally { if (flying == pkg) flying = null }
    }
    fun watch(name: String, layer: GraphicsLayer) { seen[name] = Seen(layer) }
    fun forget(name: String, layer: GraphicsLayer) { if (seen[name]?.layer === layer) seen.remove(name) }
    fun placed(name: String, box: Rect) { seen[name]?.box = box }

    /** Runs [gone] (which removes the real thing) and sends its picture into [into], or just runs [gone] when there is nothing to show. */
    fun leave(name: String, how: Goodbye, into: Rect?, gone: () -> Unit) {
        val s = seen[name]; val kind = pick(how)
        if (s == null || kind == Goodbye.Fade || s.box.width < 2 || s.box.height < 2 || s.layer.size.width < 2) { gone(); return }
        if (!going.add(name)) return
        scope.launch {
            val g = try { Ghost(FxPicture.take(s.layer, s.box), s.box, into ?: Rect(s.box.center.x - 40, s.box.bottom, s.box.center.x + 40, s.box.bottom + 8), kind) }
                catch (e: CancellationException) { going -= name; gone(); throw e } catch (e: Throwable) { android.util.Log.w("Fx", "No picture of $name", e); null }
            if (g != null) ghosts += g
            going -= name; gone()
            if (g != null) { ghosts -= g; play(g) }
        }
    }
}

/** Burning needs Android 13's shaders; before that it pours instead. */
internal fun Goodbye.possible(sdk: Int = Build.VERSION.SDK_INT) = if (this == Goodbye.Burn && sdk < 33) Goodbye.Lamp else this

internal val LocalLeaving = staticCompositionLocalOf<Leaving?> { null }

/** Marks something that can [Leaving.leave] under [name]. */
internal fun Modifier.canLeave(name: String): Modifier = composed {
    val l = LocalLeaving.current
    if (l == null || LocalEffects.current.goodbye == Goodbye.Fade) return@composed Modifier
    val layer = rememberGraphicsLayer()
    androidx.compose.runtime.DisposableEffect(l, layer) { l.watch(name, layer); onDispose { l.forget(name, layer) } }
    onGloballyPositioned { l.placed(name, Rect(it.positionInRoot(), it.size.toSize())) }.drawWithContent { layer.record { this@drawWithContent.drawContent() }; drawLayer(layer) }
}

/** Draws what is leaving. Touches go through. */
@Composable
internal fun LeavingLayer(l: Leaving, modifier: Modifier = Modifier) {
    if (l.ghosts.isEmpty()) return
    var at by remember { mutableStateOf(Offset.Zero) }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    Canvas(modifier.onGloballyPositioned { at = it.positionInRoot() }) { l.ghosts.forEach { g -> if (g.drop) drop(g, g.box.translate(-at), g.heading().translate(-at), paint) else ghost(g, g.box.translate(-at), g.into.translate(-at), paint) } }
}

/** An icon in the air, with a soft trail of light behind it. */
private fun DrawScope.drop(g: Ghost, box: Rect, into: Rect, paint: Paint) {
    val f = FxMath.flight(box, into, g.t)
    if (g.t > FxMath.HOLD) for (k in 1..6) { val b = FxMath.flight(box, into, (g.t - k * 0.028f).coerceAtLeast(FxMath.HOLD)); val r = b.size * (0.52f - 0.05f * k)
        drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(Color.White.copy(alpha = 0.16f * (1f - k / 7f)), Color.Transparent), b.at, r), r, b.at) }
    // Nowhere to land: it goes off the bottom and is gone.
    val a = f.alpha * if (g.lands) 1f else ((1f - g.t) / 0.25f).coerceIn(0f, 1f)
    drawIntoCanvas { cv -> val c = cv.nativeCanvas; paint.shader = null; paint.alpha = (255 * a).toInt(); val h = f.size / 2
        c.save(); c.translate(f.at.x, f.at.y); c.rotate(f.lean); c.drawBitmap(g.picture, null, android.graphics.RectF(-h, -h, h, h), paint); c.restore() }
}

private const val LAMP_COLS = 8
private const val LAMP_ROWS = 24
private fun DrawScope.ghost(g: Ghost, box: Rect, into: Rect, paint: Paint) = drawIntoCanvas { cv ->
    val c = cv.nativeCanvas; val b = g.picture; paint.shader = null; paint.alpha = 255
    when (g.how) {
        Goodbye.Fade, Goodbye.Surprise -> Unit
        Goodbye.Lamp -> {
            val mesh = FloatArray((LAMP_COLS + 1) * (LAMP_ROWS + 1) * 2)
            FxMath.lamp(box, into, g.t, LAMP_COLS, LAMP_ROWS, mesh); paint.alpha = (255 * ((1 - g.t) / 0.2f).coerceIn(0f, 1f)).toInt()
            c.drawBitmapMesh(b, LAMP_COLS, LAMP_ROWS, mesh, 0, null, 0, paint)
        }
        Goodbye.Shatter -> {
            val cols = 7; val rows = (cols * box.height / box.width).toInt().coerceIn(2, 14); val n = cols * rows * 6
            val pos = FloatArray(n * 2); val tex = FloatArray(n * 2); var k = 0
            fun jig(i: Int, j: Int): Offset { val edge = i == 0 || j == 0 || i == cols || j == rows; val h = (i * 7919 + j * 104_729) and 0xFF; return Offset((i + if (edge) 0f else (h / 255f - 0.5f) * 0.7f) / cols, (j + if (edge) 0f else ((h * 31 and 0xFF) / 255f - 0.5f) * 0.7f) / rows) }
            for (j in 0 until rows) for (i in 0 until cols) {
                val q = listOf(jig(i, j), jig(i + 1, j), jig(i, j + 1), jig(i + 1, j + 1))
                for (half in 0..1) {
                    val tri = if (half == 0) listOf(q[0], q[1], q[2]) else listOf(q[1], q[3], q[2])
                    val on = tri.map { Offset(box.left + it.x * box.width, box.top + it.y * box.height) }; val mid = (on[0] + on[1] + on[2]) / 3f
                    tri.forEachIndexed { m, p -> val s = FxMath.shard(on[m], mid, box, g.t, j * 100 + i * 2 + half); pos[k] = s.x; pos[k + 1] = s.y; tex[k] = p.x * b.width; tex[k + 1] = p.y * b.height; k += 2 }
                }
            }
            paint.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP); paint.alpha = (255 * ((1 - g.t) / 0.4f).coerceIn(0f, 1f)).toInt()
            c.drawVertices(android.graphics.Canvas.VertexMode.TRIANGLES, n * 2, pos, 0, tex, 0, null, 0, null, 0, 0, paint)
        }
        Goodbye.Burn -> if (Build.VERSION.SDK_INT >= 33) {
            val up = 34.dp.toPx()
            c.save(); c.translate(box.left, box.top); burn(b, box, g.t, b === AppLeaving.nothing)?.let { paint.shader = it; c.drawRect(-up, -up, box.width + up, box.height + up, paint) }; c.restore()
        }
    }
    paint.shader = null
}

/**
 * A shader from its text, or null when this phone's graphics won't take it: an effect is never worth a home screen that won't start.
 * Early versions of the language read a picture with sample(img, p) and not img.eval(p), so that spelling is tried too.
 */
@RequiresApi(33)
internal fun fxShader(text: String): RuntimeShader? = runCatching { RuntimeShader(text) }.recoverCatching { RuntimeShader(text.replace("img.eval(", "sample(img, ")) }.getOrNull()

/** [b] stretched over [w] by [h]: a card is painted smaller than it is shown. */
internal fun fitted(b: android.graphics.Bitmap, w: Float, h: Float) = BitmapShader(b, if (Build.VERSION.SDK_INT >= 31) Shader.TileMode.DECAL else Shader.TileMode.CLAMP, if (Build.VERSION.SDK_INT >= 31) Shader.TileMode.DECAL else Shader.TileMode.CLAMP)
    .apply { setLocalMatrix(android.graphics.Matrix().apply { setScale(w / b.width, h / b.height) }) }

@RequiresApi(33)
private fun burn(b: android.graphics.Bitmap, box: Rect, t: Float, bare: Boolean) = fxShader(BURN)?.apply {
    setInputShader("img", fitted(b, box.width, box.height).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR })
    setFloatUniform("size", box.width, box.height); setFloatUniform("t", t); setFloatUniform("bare", if (bare) 1f else 0f)
}

/** Fire eats upwards along a ragged line: past it nothing is left, at it embers, and just ahead of it the paper browns. With nothing to burn, [bare], it is flames alone, taller and with sparks. */
internal const val BURN = """
uniform shader img; uniform float2 size; uniform float t; uniform float bare;
float h(float2 p) { return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453); }
float n(float2 p) { float2 i = floor(p); float2 f = fract(p); f = f * f * (3.0 - 2.0 * f);
  return mix(mix(h(i), h(i + float2(1, 0)), f.x), mix(h(i + float2(0, 1)), h(i + float2(1, 1)), f.x), f.y); }
float fbm(float2 p) { return n(p) * 0.55 + n(p * 2.1) * 0.3 + n(p * 4.3) * 0.15; }
half4 main(float2 p) {
  float s = 90.0; float edge = (1.0 - p.y / size.y) + (fbm(p / s) - 0.5) * 0.45;
  float d = edge - (t * 1.75 - 0.35);
  float lick = fbm(float2(p.x / 26.0, p.y / 46.0 + t * 14.0));
  half4 c = d > 0.0 ? img.eval(p) : half4(0.0);
  c.rgb = mix(half3(0.05, 0.02, 0.01) * c.a, c.rgb, half(smoothstep(0.0, 0.16, d)));
  float inside = step(0.0, p.x) * step(p.x, size.x) * step(p.y, size.y);
  float fire = smoothstep(0.075, 0.0, abs(d + 0.012)) * (0.45 + 0.8 * lick) * inside * smoothstep(1.0, 0.86, t);
  if (bare > 0.5) {
    float u = p.x / size.x; float v = p.y / size.x;
    float2 q = float2(u * 7.0, v * 3.4 + t * 9.0); q.x += (fbm(q * 0.8 + 3.0) - 0.5) * 2.2;
    float body = fbm(q) * 0.62 + fbm(q * 2.3 + float2(0.0, t * 7.0)) * 0.38;
    float up = (1.0 - p.y / size.y) - (t * 1.62 - 0.30) - (n(float2(u * 3.0, t * 2.5)) - 0.5) * 0.14;
    float high = up > 0.0 ? 1.0 - smoothstep(0.0, 0.42, up) : 1.0 - smoothstep(0.0, 0.17, -up);
    float heat = clamp((high * 1.15 + body * 1.5 - 1.28) * 1.55, 0.0, 1.0) * smoothstep(0.0, 0.25, high) * smoothstep(1.0, 0.82, t);
    float2 g = float2(p.x / 46.0, p.y / 46.0 + t * 22.0); float2 k = floor(g); float2 o = fract(g) - 0.5 - (float2(h(k), h(k + 7.0)) - 0.5) * 0.6;
    float spark = step(0.90, h(k + 3.0)) * smoothstep(0.11, 0.03, length(o)) * smoothstep(0.55, 0.15, up) * smoothstep(0.0, 0.10, up) * smoothstep(1.0, 0.85, t);
    half3 f = half3(mix(float3(0.55, 0.04, 0.0), float3(1.0, 0.36, 0.03), smoothstep(0.05, 0.42, heat)));
    f = mix(f, half3(1.0, 0.78, 0.25), half(smoothstep(0.38, 0.78, heat))); f = mix(f, half3(1.0, 0.97, 0.82), half(smoothstep(0.76, 1.0, heat)));
    half m = half(max(smoothstep(0.0, 0.34, heat), spark)); f = mix(f, half3(1.0, 0.85, 0.5), half(spark));
    return half4(f * m, m);
  }
  half3 hot = mix(half3(0.95, 0.22, 0.03), half3(1.0, 0.86, 0.42), half(clamp(fire * 1.3 - 0.35, 0.0, 1.0)));
  half a = half(clamp(fire, 0.0, 1.0));
  return half4(c.rgb * (1.0 - a) + hot * a, max(c.a, a));
}"""

// ---- water

/** Rings spreading from where home was touched. They bend what is under them, and it stops drawing once they are gone. */
internal class Water {
    class Drop(val at: Offset, val strength: Float) { var age by mutableFloatStateOf(0f) }
    val drops = mutableStateListOf<Drop>()
    fun drop(at: Offset, strength: Float = 1f) { if (drops.size >= MOST) drops.removeAt(0); drops += Drop(at, strength) }
    companion object { const val MOST = 4; const val LIFE = 1.5f }
}
internal val LocalWater = staticCompositionLocalOf<Water?> { null }

internal fun Modifier.water(w: Water?): Modifier = if (w == null) this else composed {
    LaunchedEffect(w.drops.isNotEmpty()) {
        var last = 0L
        while (w.drops.isNotEmpty()) withFrameNanos { ns -> val dt = if (last == 0L) 0f else (ns - last) / 1e9f; last = ns; w.drops.forEach { it.age += dt.coerceAtMost(0.05f) }; w.drops.removeAll { it.age >= Water.LIFE } }
    }
    val bent = remember(w) { if (Build.VERSION.SDK_INT >= 33) refract(w) else null }
    bent ?: Modifier.drawWithContent {
        drawContent()
        w.drops.forEach { d -> val p = d.age / Water.LIFE; for (i in 0..1) { val r = (p - i * 0.12f) * size.width * 0.8f; if (r > 0) drawCircle(Color.White, r, d.at, alpha = 0.16f * (1 - p) * d.strength, style = Stroke(5.dp.toPx() * (1 - p) + 1f)) } }
    }
}

@RequiresApi(33)
private fun refract(w: Water): Modifier? {
    val shader = fxShader(WATER) ?: return null
    // Tried once before it is relied on; without it, the rings are drawn instead.
    if (runCatching { android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "img") }.isFailure) return null
    // The layer is always there, so a touch that is under way isn't disturbed when the water starts; without drops it costs nothing.
    return Modifier.graphicsLayer {
        if (w.drops.isEmpty()) { renderEffect = null; clip = false; return@graphicsLayer }
        val f = FloatArray(Water.MOST * 4)
        w.drops.take(Water.MOST).forEachIndexed { i, d -> f[i * 4] = d.at.x; f[i * 4 + 1] = d.at.y; f[i * 4 + 2] = d.age; f[i * 4 + 3] = d.strength }
        shader.setFloatUniform("drops", f); shader.setFloatUniform("dp", density)
        renderEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "img").asComposeRenderEffect()
        clip = true
    }
}

internal const val WATER = """
uniform shader img; uniform float4 drops[4]; uniform float dp;
half4 main(float2 p) {
  float2 push = float2(0.0); float shine = 0.0;
  for (int i = 0; i < 4; i++) {
    float4 d = drops[i];
    if (d.w > 0.0) {
      float2 v = p - d.xy; float r = length(v) / dp; float front = d.z * 420.0; float x = r - front;
      float a = exp(-x * x / 1500.0) * exp(-d.z * 2.4) * d.w * smoothstep(0.0, 0.08, d.z);
      float s = sin(x * 0.17) * a;
      push += (r > 0.5 ? v / (r * dp) : float2(0.0)) * s * 11.0 * dp; shine += s * a;
    }
  }
  half4 c = img.eval(p + push);
  return half4(clamp(c.rgb + half(shine * 0.22) * c.a, half3(0.0), half3(c.a)), c.a);
}"""

/** A tap anywhere drops into [w]. It only watches, so whatever was tapped still gets its touch, and a swipe leaves the water still. */
internal fun Modifier.splash(w: Water, on: () -> Boolean) = pointerInput(w) {
    awaitEachGesture {
        val d = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); val t0 = d.uptimeMillis
        while (true) {
            val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == d.id } ?: break
            if ((c.position - d.position).getDistance() > viewConfiguration.touchSlop) break
            if (!c.pressed) { if (c.uptimeMillis - t0 < 400 && on()) w.drop(d.position); break }
        }
    }
}

// ---- wobbling and turning

/** Makes what it is on wobble while carried and for a moment after. It draws the real thing whenever it lies flat. */
internal class Wobble(private val scope: CoroutineScope) {
    private val jelly = Jelly()
    private var picture by mutableStateOf<android.graphics.Bitmap?>(null)
    private var tick by mutableFloatStateOf(0f)
    private var held = false; private var running = false
    private var u = 0.5f; private var v = 0.5f
    internal var layer: GraphicsLayer? = null
    internal var box = Rect.Zero
    val moving get() = picture != null

    fun hold(u: Float, v: Float) {
        held = true; this.u = u; this.v = v
        if (picture == null) scope.launch { val l = layer ?: return@launch; val b = runCatching { FxPicture.take(l, box) }.onFailure { android.util.Log.w("Fx", "No picture to bend", it) }.getOrNull(); if (b != null && held) { picture = b; run() } }
    }
    fun carry(dx: Float, dy: Float) { if (picture != null) jelly.carry(dx, dy, u, v) }
    fun letGo() { held = false }
    private fun run() {
        if (running) return; running = true
        scope.launch {
            try { var last = 0L; while (true) { var alive = true; withFrameNanos { ns -> alive = jelly.step(if (last == 0L) 0.016f else (ns - last) / 1e9f); last = ns; tick += 1f }; if (!alive && !held) break } } finally { running = false; picture = null }
        }
    }
    fun DrawScope.jellied(paint: Paint) {
        tick.let { }
        val b = picture ?: return; val mesh = FloatArray((jelly.n + 1) * (jelly.n + 1) * 2); jelly.mesh(size.width, size.height, mesh)
        drawIntoCanvas { it.nativeCanvas.drawBitmapMesh(b, jelly.n, jelly.n, mesh, 0, null, 0, paint) }
    }
}

internal fun Modifier.wobbly(w: Wobble?): Modifier = if (w == null) this else composed {
    val layer = rememberGraphicsLayer(); w.layer = layer
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    // A real watch on the picture, so it goes back to the real thing the moment it is still.
    onGloballyPositioned { w.box = Rect(it.positionInRoot(), it.size.toSize()) }.drawWithContent { if (w.moving) with(w) { jellied(paint) } else { layer.record { this@drawWithContent.drawContent() }; drawLayer(layer) } }
}

/** A page of a pager, [at] pages from the front (0 is the front one). */
internal fun Modifier.pageTurn(how: PageTurn, at: () -> Float): Modifier = when (how) {
    PageTurn.Slide -> this
    PageTurn.Cube -> graphicsLayer {
        val (deg, edge) = FxMath.cube(at()); rotationY = deg; transformOrigin = TransformOrigin(edge, 0.5f); cameraDistance = 22f
        // The face turned away is in shadow.
        alpha = 1f - 0.45f * abs(deg) / 90f
    }
    PageTurn.Cards -> graphicsLayer {
        // The next page lies under the one you're sliding off.
        val o = at().coerceIn(-1f, 1f); if (o > 0) { translationX = -o * size.width; val s = 1f - 0.18f * o; scaleX = s; scaleY = s; alpha = 1f - o } else { rotationZ = o * 8f; transformOrigin = TransformOrigin(0.5f, 1f) }
    }
}

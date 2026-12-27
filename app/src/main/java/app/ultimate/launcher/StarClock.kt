package app.ultimate.launcher

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The stars a digit breaks into and is put together from again. Pure, so it can be tested. */
internal object StarDust {
    const val STARS = 240
    const val MS = 1_300
    /** The old digit is gone by here, and the new one starts to show from there. */
    const val GONE = 0.22f
    const val BACK = 0.72f

    /** Only a minute that turns while you look plays it. Coming home later, the right time is simply there. */
    fun plays(nowMs: Long) = Math.floorMod(nowMs, 60_000L) < 3_000L

    fun oldAlpha(p: Float) = (1f - p / GONE).coerceIn(0f, 1f)
    fun newAlpha(p: Float) = ((p - BACK) / (1f - BACK)).coerceIn(0f, 1f)
    /** How bright the stars are: they light up as the old digit fades and go out in the new one. */
    fun light(p: Float) = minOf(p / GONE, (1f - p) / (1f - BACK) * 1.4f, 1f).coerceIn(0f, 1f)

    /** [n] places inside a digit, as x and y in turn, from how solid each of its pixels is (0 to 255). Empty when there is nothing drawn. */
    fun places(solid: IntArray, width: Int, n: Int, seed: Int): FloatArray {
        val inside = solid.indices.filter { solid[it] > 110 }
        if (inside.isEmpty() || width <= 0) return FloatArray(0)
        val r = Random(seed)
        // Spread evenly over the strokes, then mixed, so stars don't travel in rows.
        val picked = List(n) { inside[((it + r.nextFloat()) / n * inside.size).toInt().coerceIn(0, inside.size - 1)] }.shuffled(r)
        return FloatArray(n * 2) { val at = picked[it / 2]; if (it % 2 == 0) at % width + r.nextFloat() else at / width + r.nextFloat() }
    }

    /** Where star [i] is at [p] (0 to 1) on its way from [from] to [to], swinging out by up to [reach] in between. */
    fun at(from: FloatArray, to: FloatArray, i: Int, p: Float, reach: Float): Offset {
        val late = (i * 37 % 100) / 100f * 0.18f
        val t = ((p - late) / (1f - 0.18f)).coerceIn(0f, 1f); val e = t * t * (3f - 2f * t)
        val out = sin(PI.toFloat() * e) * reach * (0.25f + 0.75f * ((i * 61 % 100) / 100f)); val turn = i * 2.39996f + e * 2.2f
        return Offset(from[i * 2] + (to[i * 2] - from[i * 2]) * e + cos(turn) * out, from[i * 2 + 1] + (to[i * 2 + 1] - from[i * 2 + 1]) * e + sin(turn) * out)
    }
}

/** One digit of the clock over the galaxy: when it changes it scatters into stars, which gather into the next one. */
@Composable
internal fun StarDigit(ch: Char, style: TextStyle, now: () -> Long = System::currentTimeMillis) {
    var shown by remember { mutableStateOf(ch) }
    var stars by remember { mutableStateOf<Pair<FloatArray, FloatArray>?>(null) }
    val p = remember { Animatable(1f) }
    val measurer = rememberTextMeasurer(); val density = LocalDensity.current; val direction = LocalLayoutDirection.current
    LaunchedEffect(ch) {
        if (ch == shown) { stars = null; p.snapTo(1f); return@LaunchedEffect }
        if (!StarDust.plays(now())) { shown = ch; stars = null; p.snapTo(1f); return@LaunchedEffect }
        val old = measurer.measure(shown.toString(), style); val new = measurer.measure(ch.toString(), style)
        fun picture(l: TextLayoutResult): ImageBitmap {
            val b = ImageBitmap(l.size.width.coerceAtLeast(1), l.size.height.coerceAtLeast(1))
            CanvasDrawScope().draw(density, direction, Canvas(b), Size(b.width.toFloat(), b.height.toFloat())) { drawText(l, color = Color.White) }
            return b
        }
        val a = picture(old); val b = picture(new)
        val both = withContext(Dispatchers.Default) { solid(a) to solid(b) }
        val from = StarDust.places(both.first, a.width, StarDust.STARS, 7); val to = StarDust.places(both.second, b.width, StarDust.STARS, 11)
        if (from.isEmpty() || to.isEmpty()) { shown = ch; return@LaunchedEffect }
        p.snapTo(0f); stars = from to to
        p.animateTo(1f, tween(StarDust.MS, easing = LinearEasing)) { if (value >= StarDust.GONE && shown != ch) shown = ch }
        shown = ch; stars = null
    }
    val color = style.color
    Text(shown.toString(), style = style, modifier = Modifier.graphicsLayer { alpha = if (stars == null) 1f else if (shown == ch) StarDust.newAlpha(p.value) else StarDust.oldAlpha(p.value) }.let { digit ->
        // Outside the digit's own fading layer, so the stars are seen while the digit is not.
        Modifier.drawWithContent {
            drawContent()
            val (from, to) = stars ?: return@drawWithContent
            val v = p.value; val light = StarDust.light(v); val reach = 16.dp.toPx(); val tint = if (color == Color.Unspecified) Color.White else color
            // Three sizes, each drawn in one go.
            for (k in 0..2) {
                val points = ArrayList<Offset>(StarDust.STARS / 3 + 1); var i = k
                while (i < StarDust.STARS) { points += StarDust.at(from, to, i, v, reach); i += 3 }
                drawPoints(points, PointMode.Points, tint.copy(alpha = light * (0.55f + 0.2f * k)), strokeWidth = (1.1f + 0.5f * k).dp.toPx(), cap = StrokeCap.Round)
            }
        }.then(digit)
    })
}

private fun solid(b: ImageBitmap): IntArray {
    val soft = b.asAndroidBitmap().let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }
    val px = IntArray(soft.width * soft.height); soft.getPixels(px, 0, soft.width, 0, 0, soft.width, soft.height)
    for (i in px.indices) px[i] = px[i] ushr 24
    return px
}

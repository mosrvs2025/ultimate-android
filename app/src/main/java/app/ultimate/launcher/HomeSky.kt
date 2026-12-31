package app.ultimate.launcher

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.ultimate.core.AliveField
import app.ultimate.orb.Heaven
import app.ultimate.orb.SkyMath
import app.ultimate.orb.Spot2
import app.ultimate.orb.heavenBall
import app.ultimate.orb.heavenLight
import app.ultimate.weather.Air
import app.ultimate.weather.Weather
import app.ultimate.weather.WeatherStore
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay

/**
 * What is over home right now: where the sun and the moon stand and how much light there is, and the weather, as far as it is known. Pure.
 * [cloud], [rain], [snow], [fog] go from 0 to 1; [wind] too, and at 1 it blows hard.
 */
internal data class HomeSky(val heaven: Heaven, val sun: SkyMath.Seat, val moon: SkyMath.Seat, val cloud: Float = 0f, val rain: Float = 0f, val snow: Float = 0f, val fog: Float = 0f, val storm: Boolean = false, val wind: Float = 0.15f) {
    companion object {
        fun of(t: Long, at: Spot2, w: Weather?): HomeSky {
            val h = w?.around(t); val a = h?.air
            return HomeSky(SkyMath.heaven(t, at), SkyMath.sun(t, at), SkyMath.moon(t, at), cloud = if (h == null) 0f else ((h.cloud ?: if (a == Air.Clear) 5 else if (a == Air.Part) 45 else 90) / 100f).coerceIn(if (a!!.wet) 0.6f else 0f, 1f),
                rain = if (a != null && a.wet && a != Air.Snow && h.force != null) h.force else when (a) { Air.Drizzle -> 0.3f; Air.Rain -> 0.75f; Air.Storm -> 1f; else -> 0f }, snow = if (a == Air.Snow) 0.8f else 0f, fog = if (a == Air.Fog) 1f else 0f, storm = a == Air.Storm, wind = ((h?.wind ?: 6.0) / 50.0).toFloat().coerceIn(0.05f, 1f))
        }
        /** Where something stands on the screen, as shares of it: up in the middle, over the top, down on the right. The clock and the names of your apps are on the left, and nothing bright may stand behind words. */
        fun seat(s: SkyMath.Seat) = Offset(0.50f + 0.42f * s.across.coerceIn(-0.1f, 1.1f), 0.56f - 0.48f * sin((s.high / 48.0).coerceIn(-0.2, 1.0) * PI / 2).toFloat())
        /** Only behind light text, and not where you chose plain black, a terminal or your own picture. */
        fun suits(b: Backdrop) = !b.light && b != Backdrop.Wallpaper && b != Backdrop.Terminal && b != Backdrop.Black
    }
}

/** For pictures in tests: the moment it is and where. Otherwise tests have no sky, for it would change with the hour. */
internal object SkyFixed { var at: Long? = null; var spot: Spot2? = null; val none get() = at == null && System.getProperty("screenshots.dir") != null }

/**
 * The real sky over home. It moves when the galaxy does and rests when that rests, so it adds no moving of its own. [ride]: another moment to show, while
 * the clock is slid through the day. [floor] is where rain lands, in pixels.
 */
@Composable
internal fun HomeSkyLayer(field: AliveField?, ride: (() -> Long)?, homePresses: Int, motion: Boolean, floor: () -> Float) {
    if (SkyFixed.none) return
    val c = LocalContext.current; val owner = LocalLifecycleOwner.current; val w by WeatherStore.flow.collectAsState(); var now by remember { mutableLongStateOf(SkyFixed.at ?: System.currentTimeMillis()) }; var spot by remember { androidx.compose.runtime.mutableStateOf(SkyFixed.spot ?: WeatherStore.spot()) }
    LaunchedEffect(owner) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (SkyFixed.at == null) { now = System.currentTimeMillis(); WeatherStore.refresh(c); spot = WeatherStore.spot(); delay(60_000) } } }
    // Behind other backgrounds nothing else moves, so it has a little clock that runs for some seconds after you come home.
    var own by remember { mutableFloatStateOf(0f) }
    if (field == null && motion) LaunchedEffect(homePresses) { var last = 0L; val end = own + 7f; while (own < end) withFrameNanos { t -> if (last != 0L) own += ((t - last) / 1e9f).coerceAtMost(0.05f); last = t } }
    val at = ride?.invoke() ?: now; val sky = remember(at / 60_000, spot, w) { HomeSky.of(at, spot, w) }
    Canvas(Modifier.fillMaxSize()) { homeSky(sky, field?.clock ?: own, floor()) }
}

private val DROPS = kotlin.random.Random(11).let { r -> List(110) { floatArrayOf(r.nextFloat(), r.nextFloat(), 0.6f + 0.4f * r.nextFloat()) } }
private val PUFFS = listOf(floatArrayOf(-0.62f, 0.10f, 0.52f), floatArrayOf(-0.22f, -0.12f, 0.72f), floatArrayOf(0.24f, -0.02f, 0.64f), floatArrayOf(0.62f, 0.12f, 0.46f), floatArrayOf(0f, 0.2f, 0.7f))

/** [t] is how long it has been moving, in seconds. */
internal fun DrawScope.homeSky(s: HomeSky, t: Float, floor: Float) {
    val h = s.heaven; val day = h.sun; val dull = (s.cloud * 0.75f + s.fog * 0.25f).coerceIn(0f, 1f)
    // The light of the hour. It lies over the stars, so they pale as it gets light, and it stays dark enough to read white on.
    val top = lerp(Color(0xFF174A92), Color(0xFF333F52), dull); val mid = lerp(Color(0xFF3B7AB8), Color(0xFF55657A), dull)
    if (day > 0.01f) drawRect(Brush.verticalGradient(0f to top.copy(alpha = 0.86f * day), 0.6f to mid.copy(alpha = 0.76f * day), 1f to mid.copy(alpha = 0.46f * day)))
    else if (dull > 0.05f) drawRect(Color(0xFF1A2130), alpha = 0.55f * dull)
    val low = h.low * (1f - 0.7f * dull); val seat = HomeSky.seat(s.sun)
    if (low > 0.01f) {
        drawRect(Brush.verticalGradient(0f to Color(0xFF4A2F7E).copy(alpha = 0.45f * low), 0.38f to Color(0xFFB3476B).copy(alpha = 0.42f * low), 0.62f to Color(0xFFF0803C).copy(alpha = 0.50f * low), 1f to Color(0xFF3A1D4E).copy(alpha = 0.30f * low)))
        drawRect(Brush.radialGradient(listOf(Color(0xFFFFB067).copy(alpha = 0.45f * low), Color.Transparent), Offset(seat.x * size.width, 0.58f * size.height), size.width * 0.8f))
    }
    val seen = 1f - 0.85f * dull; val d = 58.dp.toPx()
    fun ball(seat: Offset, q: Heaven, a: Float) { if (a < 0.02f) return; val c = Offset(seat.x * size.width, seat.y * size.height)
        drawRect(Brush.radialGradient(listOf((if (q.sun > 0.5f) lerp(Color(0xFFFFE9B0), Color(0xFFFF9A5C), q.low) else Color(0xFFC9D6FF)).copy(alpha = (if (q.sun > 0.5f) 0.42f else 0.26f) * a), Color.Transparent), c, d * (if (q.sun > 0.5f) 3.6f else 2.4f)))
        drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(c, d * 0.8f), androidx.compose.ui.graphics.Paint().apply { alpha = a }); if (q.sun > 0.5f) { scale(0.86f, c) { heavenLight(q, d, c, t * 5f); heavenBall(q, d, c, Offset.Zero) } } else scale(0.8f, c) { heavenBall(q, d, c, Offset.Zero) }; drawContext.canvas.restore() }
    // The moon is there by day too, only pale. A new moon can't be seen.
    if (s.moon.high > -2) ball(HomeSky.seat(s.moon), h.copy(sun = 0f), (0.95f - 0.6f * day) * seen * (if (h.phase < 0.03f || h.phase > 0.97f) 0.2f else 1f))
    if (s.sun.high > -3) ball(seat, h.copy(sun = 1f), (0.92f * seen).coerceAtLeast(0.12f))
    // Clouds go with the wind, each at its own pace.
    val n = (s.cloud * 8 + 0.4f).toInt(); val puff = lerp(Color(0xFF6E7C96), lerp(Color.White, Color(0xFFAAB4C4), s.rain * 0.8f), day); val a = 0.12f + 0.06f * day
    for (i in 0 until n) { val g = DROPS[i]; val w = size.width * (0.34f + 0.26f * g[2]); val span = size.width + 2 * w; val x = ((g[0] * span + t * (3f + 26f * s.wind) * density * (0.5f + g[1])) % span) - w; val y = size.height * (0.05f + 0.34f * ((i * 0.37f + g[1] * 0.2f) % 1f))
        for (p in PUFFS) { val r = w * 0.5f * p[2]; val c = Offset(x + p[0] * w * 0.62f, y + p[1] * w * 0.5f); drawCircle(Brush.radialGradient(0f to puff.copy(alpha = a), 0.55f to puff.copy(alpha = a * 0.6f), 1f to Color.Transparent, center = c, radius = r), r, c) } }
    if (s.fog > 0f) for (i in 0..3) { val y = size.height * (0.18f + 0.2f * i) + 14.dp.toPx() * sin(t * 0.3f + i * 1.7f); val b = size.height * 0.13f; drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFFC7D1DE).copy(alpha = 0.17f * s.fog), Color.Transparent), y - b, y + b), Offset(0f, y - b), androidx.compose.ui.geometry.Size(size.width, b * 2)) }
    val ground = if (floor > size.height * 0.3f) floor else size.height
    if (s.rain > 0f) { val lean = 0.05f + 0.35f * s.wind; for (i in 0 until (DROPS.size * s.rain).toInt()) { val g = DROPS[i]; val p = (g[1] + t * (0.75f + 0.5f * g[2])) % 1f; val y = p * ground; val long = (10f + 12f * g[2]).dp.toPx(); val x = ((g[0] + p * lean) % 1f) * size.width
        drawLine(Color(0xFFBFD9FF), Offset(x - long * lean, y - long), Offset(x, y), 1.1.dp.toPx(), StrokeCap.Round, alpha = 0.20f + 0.26f * g[2])
        // A drop that lands leaves a ring for a moment.
        val q = p / 0.16f; if (q < 1f) { val sx = ((g[0] + lean) % 1f) * size.width; val big = 0.7f + 0.6f * g[2]; val r = (2f + 15f * q).dp.toPx() * big
            drawOval(Color(0xFFCFE4FF), Offset(sx - r, ground - r * 0.3f), androidx.compose.ui.geometry.Size(r * 2, r * 0.6f), alpha = 0.6f * (1 - q), style = Stroke(1.3.dp.toPx()))
            if (q > 0.25f) { val b = r * 0.55f; drawOval(Color(0xFFCFE4FF), Offset(sx - b, ground - b * 0.3f), androidx.compose.ui.geometry.Size(b * 2, b * 0.6f), alpha = 0.4f * (1 - q), style = Stroke(1.dp.toPx())) }
            // And it bursts: three little ones hop up and fall back.
            val hop = q / 0.6f; if (hop < 1f) for (k in -1..1) drawCircle(Color(0xFFDDEBFF), (1.5f - 0.6f * hop).dp.toPx(), Offset(sx + (k * 9f + 3f * s.wind) * hop * big.dp.toPx(), ground - 4f * hop * (1 - hop) * (if (k == 0) 15f else 10f) * big.dp.toPx()), alpha = 0.7f * (1 - hop)) } } }
    if (s.snow > 0f) for (i in 0 until (DROPS.size * s.snow).toInt()) { val g = DROPS[i]; val p = (g[1] + t * (0.05f + 0.05f * g[2])) % 1f; val x = ((g[0] + p * 0.4f * s.wind + 0.03f * sin(t * (0.6f + g[2]) + i)) % 1f + 1f) % 1f; drawCircle(Color.White, (1.1f + 1.9f * g[2]).dp.toPx(), Offset(x * size.width, p * ground), alpha = 0.30f + 0.35f * g[2]) }
    // Far-off lightning: one soft glow behind the clouds now and then, never a flicker.
    if (s.storm) { val q = (t % 11f) / 0.9f; if (q < 1f) drawRect(Brush.radialGradient(listOf(Color(0xFFD9E2FF), Color.Transparent), Offset(size.width * (0.3f + 0.4f * ((t / 11f).toInt() % 2)), size.height * 0.12f), size.width * 0.9f), alpha = 0.34f * sin(q * PI.toFloat())) }
}

/** How the system shows the hour. */ @Composable internal fun h24(): Boolean = DateFormat.is24HourFormat(LocalContext.current)

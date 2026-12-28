package app.ultimate.frame

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.motionOn
import app.ultimate.journal.JournalPage
import app.ultimate.journal.JournalStore
import app.ultimate.journal.MonthSky
import app.ultimate.launcher.HomeSky
import app.ultimate.launcher.h24
import app.ultimate.launcher.homeSky
import app.ultimate.weather.WeatherStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** One thing on the screen. [n] counts up, so the clock knows where to stand and the same picture can come again. */
private data class Shown(val slide: Slide, val picture: Bitmap?, val n: Int)

/** The frame with everything it needs from this phone. [onRest] says when the room went dark, so the screen can go dark too. */
@Composable
fun Frame(step: Int = 0, onRest: (Boolean) -> Unit = {}) {
    val c = LocalContext.current; val store = remember { FrameStore.get(c) }; var ready by remember { mutableStateOf(false) }; val look by FrameStore.look.collectAsState(); val pics by store.all.collectAsState(); var pages by remember { mutableStateOf(emptyList<JournalPage>()) }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { FrameStore.read(c); store.load(); WeatherStore.load(c) }; ready = true; while (true) { WeatherStore.refresh(c); delay(10 * 60_000) } }
    LaunchedEffect(look.stars) { pages = if (look.stars && !JournalStore.locked(c)) withContext(Dispatchers.IO) { JournalStore.get(c).load() } else emptyList() }
    var rest by remember { mutableStateOf(false) }; val tell by rememberUpdatedState(onRest)
    DisposableEffect(Unit) { val m = c.getSystemService(SensorManager::class.java); val s = m?.getDefaultSensor(Sensor.TYPE_LIGHT); val room = FramePlan.Room(); var lux = Float.MAX_VALUE
        val l = object : SensorEventListener { override fun onSensorChanged(e: SensorEvent) { lux = e.values[0] }; override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit }
        // The sensor is quiet while the light stays the same, so the last value is looked at every second.
        val h = android.os.Handler(android.os.Looper.getMainLooper()); val look = object : Runnable { override fun run() { val r = room.lux(lux, android.os.SystemClock.elapsedRealtime()); if (r != rest) { rest = r; tell(r) }; h.postDelayed(this, 1_000) } }
        if (s != null) { m.registerListener(l, s, SensorManager.SENSOR_DELAY_NORMAL); h.postDelayed(look, 1_000) }
        onDispose { m?.unregisterListener(l); h.removeCallbacks(look) } }
    if (ready) FrameShow(pics.orEmpty(), look, pages, store::file, step, rest) else Box(Modifier.fillMaxSize().background(Color.Black))
}

/** Pictures, the sky and the stars, one after the other. [fixed] is the moment it shows, for pictures in tests; [first] is what they start with. */
@Composable
internal fun FrameShow(pics: List<FramePic>, look: FrameLook, pages: List<JournalPage>, file: (String) -> File, step: Int = 0, rest: Boolean = false, fixed: Long? = null, first: Slide? = null) {
    val zone = remember { ZoneId.systemDefault() }; val move = motionOn() && fixed == null; var size by remember { mutableStateOf(IntSize.Zero) }; var now by remember { mutableLongStateOf(fixed ?: System.currentTimeMillis()) }
    if (fixed == null) LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1_000L - now % 1_000) } }
    var shown by remember { mutableStateOf<Shown?>(null) }; val all by rememberUpdatedState(pics); val starry = pages.isNotEmpty()
    var queue by remember { mutableStateOf(emptyList<Slide>()) }; var n by remember { mutableIntStateOf(0) }; val seen = remember { hashSetOf<String>().apply { addAll(pics.map { it.name }) } }; var stepped by remember { mutableIntStateOf(step) }
    // A picture that was just sent doesn't wait for its turn.
    val news = pics.firstOrNull { it.from != null && it.name !in seen }?.name
    LaunchedEffect(size != IntSize.Zero, step, news, look, starry, rest) {
        if (size == IntSize.Zero || rest) return@LaunchedEffect
        suspend fun show(s: Slide): Boolean { val b = (s as? Slide.Pic)?.let { p -> withContext(Dispatchers.IO) { read(file(p.pic.name), size) } }; if (s is Slide.Pic && b == null) return false; shown = Shown(s, b, n++); return true }
        val fresh = all.firstOrNull { it.name == news }; seen += all.map { it.name }
        if (fresh != null) { queue = queue.filter { (it as? Slide.Pic)?.pic?.name != fresh.name }; if (show(Slide.Pic(fresh))) delay(maxOf(look.seconds, 15) * 1_000L) }
        else if (first != null && shown == null) { show(first); return@LaunchedEffect }
        else if (shown != null && stepped == step) delay(look.seconds * 1_000L)
        stepped = step
        while (true) {
            if (queue.isEmpty()) queue = FramePlan.round(all, look, System.currentTimeMillis(), zone, System.nanoTime(), (shown?.slide as? Slide.Pic)?.pic?.name, starry)
            val s = queue.first(); queue = queue.drop(1); val there = s !is Slide.Pic || all.any { it.name == s.pic.name }
            if (there && show(s)) delay(look.seconds * 1_000L) else delay(50)
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black).onSizeChanged { size = it }) {
        if (rest) { Resting(now, zone); return@Box }
        Crossfade(shown, animationSpec = tween(if (move) 1_600 else 400), label = "frame") { s -> if (s == null) return@Crossfade
            Box(Modifier.fillMaxSize()) {
                when (val x = s.slide) {
                    is Slide.Pic -> Picture(s.picture!!, s.n, look.seconds, move, FramePlan.words(x.pic, now, zone) ?: "A picture")
                    Slide.Sky -> Sky(now, move)
                    Slide.Stars -> Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF060A18), Color(0xFF131A3A), Color(0xFF2A1F4E))))) { MonthSky(pages, YearMonth.from(Instant.ofEpochMilli(now).atZone(zone)), null, zone, live = move, modifier = Modifier.fillMaxSize()) {} }
                }
                // Something darker behind the words, only at the edges, so they can be read on any picture.
                if (s.slide is Slide.Pic) Canvas(Modifier.fillMaxSize()) { drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.42f), 0.24f to Color.Transparent, 0.74f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f))) }
                val (end, low) = FramePlan.spot(s.n); val said = when (s.slide) { is Slide.Pic -> FramePlan.words(s.slide.pic, now, zone); Slide.Stars -> "Your " + DateTimeFormatter.ofPattern("MMMM").format(Instant.ofEpochMilli(now).atZone(zone)) + " so far"; else -> null }
                if (look.clock || s.slide == Slide.Sky) Words(now, zone, end, Modifier.align(if (low) if (end) Alignment.BottomEnd else Alignment.BottomStart else if (end) Alignment.TopEnd else Alignment.TopStart))
                if (said != null) Text(said, Modifier.align(if (low || !look.clock) if (end) Alignment.TopStart else Alignment.BottomStart else if (end) Alignment.BottomStart else Alignment.BottomEnd).padding(horizontal = 30.dp, vertical = 54.dp), color = Color.White, style = SOFT.copy(fontSize = 19.sp, fontWeight = FontWeight.Medium))
            }
        }
    }
}

private val SOFT = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 2f), 14f))

/** The hour, the day, and the weather when it is on at home. */
@Composable
private fun Words(now: Long, zone: ZoneId, end: Boolean, modifier: Modifier) { val h24 = h24(); val t = Instant.ofEpochMilli(now).atZone(zone); val w by WeatherStore.flow.collectAsState(); val f by WeatherStore.fahrenheit.collectAsState()
    Column(modifier.padding(horizontal = 30.dp, vertical = 46.dp), horizontalAlignment = if (end) Alignment.End else Alignment.Start) {
        Text(DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm").format(t), color = Color.White, style = SOFT.copy(fontSize = 64.sp, fontWeight = FontWeight.Light, letterSpacing = (-1.5).sp))
        Text(DateTimeFormatter.ofPattern("EEEE, MMMM d").format(t), color = Color.White, style = SOFT.copy(fontSize = 17.sp)); val line = remember(now / 60_000, w, f) { WeatherStore.line(now, h24) }
        if (line != null) Text(line, color = Color.White, textAlign = if (end) TextAlign.End else TextAlign.Start, style = SOFT.copy(fontSize = 15.sp)) } }

/** It drifts so slowly that you only notice it when you look for it. */
@Composable
private fun Picture(b: Bitmap, n: Int, seconds: Int, move: Boolean, what: String) { val i = remember(b) { b.asImageBitmap() }; val go = remember { Animatable(0f) }; LaunchedEffect(b) { if (move) go.animateTo(1f, tween(seconds * 1_000 + 3_000, easing = LinearEasing)) }
    var box by remember { mutableStateOf(IntSize.Zero) }; val fills = FramePlan.fills(b.width, b.height, box.width.toFloat(), box.height.toFloat())
    Box(Modifier.fillMaxSize().onSizeChanged { box = it }.semantics { contentDescription = what }) {
        // A tiny copy, drawn large, is as soft as a blur and costs nothing.
        if (!fills) { val soft = remember(b) { Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(b, 40, 40, true), 7, 7, true), 90, 90, true).asImageBitmap() }; Image(soft, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds, alpha = 0.55f, filterQuality = FilterQuality.High) }
        Image(i, null, Modifier.fillMaxSize().then(if (fills) Modifier else Modifier.melt(b.width / b.height.toFloat())).graphicsLayer { val z = if (fills) 1.02f + 0.07f * (if (n % 2 == 0) go.value else 1 - go.value) else 1f + 0.02f * go.value; scaleX = z; scaleY = z; if (fills) { val d = (go.value - 0.5f) * 0.02f; translationX = d * size.width * (if (n % 3 == 0) 1 else -1); translationY = d * size.height * (if (n % 3 == 1) 1 else -1) } },
            contentScale = if (fills) ContentScale.Crop else ContentScale.Fit, filterQuality = FilterQuality.Medium)
    } }

/** The two edges that don't reach the end of the screen fade into the soft copy behind. */
private fun Modifier.melt(shape: Float) = graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent { drawContent(); val box = size.width / size.height; val tall = shape > box
    val part = if (tall) box / shape else shape / box; val from = (1 - part) / 2; val soft = part * 0.13f; val fade = arrayOf(0f to Color.Transparent, from to Color.Transparent, from + soft to Color.Black, 1 - from - soft to Color.Black, 1 - from to Color.Transparent, 1f to Color.Transparent)
    drawRect(if (tall) Brush.verticalGradient(*fade) else Brush.horizontalGradient(*fade), blendMode = BlendMode.DstIn) }

private val STARS = kotlin.random.Random(23).let { r -> List(130) { floatArrayOf(r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat()) } }

/** What is outside right now, over the whole screen. */
@Composable
private fun Sky(now: Long, move: Boolean) { val w by WeatherStore.flow.collectAsState(); val s = remember(now / 60_000, w) { HomeSky.of(now, WeatherStore.spot(now), w) }; var t by remember { mutableFloatStateOf(0f) }
    if (move) LaunchedEffect(Unit) { var last = 0L; while (true) withFrameNanos { f -> if (last != 0L) t += ((f - last) / 1e9f).coerceAtMost(0.05f); last = f } }
    Canvas(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF070B1A), Color(0xFF101833), Color(0xFF1B2148))))) {
        // Stars, as far as it is dark and clear. Each breathes at its own pace.
        val dark = (1f - s.heaven.sun) * (1f - 0.7f * s.heaven.low) * (1f - s.cloud) * (1f - s.fog)
        if (dark > 0.02f) for (g in STARS) drawCircle(Color.White, (0.6f + 1.3f * g[2] * g[2]).dp.toPx(), Offset(g[0] * size.width, g[1] * size.height), alpha = dark * (0.25f + 0.6f * g[2]) * (0.75f + 0.25f * kotlin.math.sin(t * (0.5f + g[3]) + g[3] * 40f)))
        homeSky(s, t, size.height) } }

/** A dark room: only the hour, dim, and somewhere else every minute. */
@Composable
private fun Resting(now: Long, zone: ZoneId) { val h24 = h24(); val m = (now / 60_000).toInt(); val t = Instant.ofEpochMilli(now).atZone(zone)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm").format(t), Modifier.offset(((m * 7) % 60 - 30).dp, ((m * 13) % 160 - 80).dp), color = Color(0xFF6B5344), fontSize = 56.sp, fontWeight = FontWeight.Light) } }

/** No larger than the screen needs, so a round of big pictures doesn't fill the memory. */
private fun read(f: File, screen: IntSize): Bitmap? = runCatching {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o); val want = maxOf(screen.width, screen.height)
    BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = generateSequence(1) { it * 2 }.first { maxOf(o.outWidth, o.outHeight) / (it * 2) < want } })
}.getOrNull()

package app.ultimate.wear

import android.content.Context
import android.content.Intent
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import app.ultimate.orb.AlfieFace
import app.ultimate.orb.BuddyMove
import app.ultimate.orb.Mood
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch

/** Everything the watch app does, as planets round Alfie. */
internal enum class Planet(val label: String, val line: String, val hue: Color, val page: Class<*>?) {
    Update("Update", "A new version is ready", Color(0xFF3DDCD0), UpdateActivity::class.java),
    Music("Music", "Play, skip, louder", Color(0xFFFF7AB8), MusicActivity::class.java),
    Moment("Save this moment", "Time, place, song, heart", Color(0xFFFFC46B), KeepActivity::class.java),
    People("Who needs me", "Feel how many matter", Color(0xFF7DB8FF), GlanceActivity::class.java),
    Cameras("Cameras", "See them live", Color(0xFF6BE3C6), CamsActivity::class.java),
    Devices("My devices", "Ring, light, camera", Color(0xFFA68CFF), DevicesActivity::class.java),
    Light("Flashlight", "On your phone", Color(0xFFFFE58A), null),
    Trackpad("Trackpad", "A cursor on your phone", Color(0xFF5FD0FF), PadActivity::class.java),
    Magic("Magic", "Wave, cast, tap, flick", Color(0xFFC58BFF), MagicActivity::class.java),
    More("Your watch", "Sharing and setup", Color(0xFF9FB0CC), MoreActivity::class.java),
}

/** Where things are on the ring. [turn] counts planets: at 2.0 the third one is on top. Pure. */
internal object Ring {
    fun front(turn: Float, n: Int) = ((turn.roundToInt() % n) + n) % n
    /** In radians, 0 to the right and growing clockwise, as the screen has it. */
    fun angle(i: Int, turn: Float, n: Int) = ((i - turn) / n * 2 * PI - PI / 2).toFloat()
    /** How far [i] is from the top, in planets, the short way: 0 is on top. */
    fun away(i: Int, turn: Float, n: Int): Float { val d = (((i - turn) % n) + n) % n; return minOf(d, n - d) }
    fun size(away: Float) = if (away < 1f) 1.32f - 0.36f * away else 0.96f - 0.05f * (away - 1f)
    /** The nearest turn that puts [i] on top, so it never goes the long way round. */
    fun to(i: Int, turn: Float, n: Int): Float { val d = ((((i - turn) % n) + n + n / 2f) % n) - n / 2f; return turn + d }
    /** How far a finger went round the middle between two places, in planets. */
    fun swept(ax: Float, ay: Float, bx: Float, by: Float, n: Int): Float { var d = atan2(by, bx) - atan2(ay, ax); if (d > PI) d -= (2 * PI).toFloat(); if (d < -PI) d += (2 * PI).toFloat(); return (d / (2 * PI) * n).toFloat() }
    fun hit(x: Float, y: Float, turn: Float, n: Int, radius: Float): Int? { if (hypot(x, y) < radius * 0.62f) return null; return (0 until n).minByOrNull { away(it, turn + swept(0f, -1f, x, y, n), n) } }
}

/** What comes to the front by itself: an update, then music that is playing, then what you open most at this time of day. Kept on the watch. Pure but for [Habit]. */
internal object Front {
    fun pick(update: Boolean, playing: Boolean, uses: Map<Planet, Int>): Planet = when { update -> Planet.Update; playing -> Planet.Music; else -> uses.filter { it.key != Planet.Update && it.value >= 3 }.maxByOrNull { it.value }?.key ?: Planet.Moment }
}
internal object Habit {
    private fun prefs(c: Context) = c.getSharedPreferences("orbit", Context.MODE_PRIVATE)
    private fun key(p: Planet, hour: Int) = "${hour / 6}.${p.name}"
    fun used(c: Context, p: Planet, hour: Int) { val k = key(p, hour); prefs(c).edit().putInt(k, prefs(c).getInt(k, 0) + 1).apply() }
    fun uses(c: Context, hour: Int) = Planet.entries.associateWith { prefs(c).getInt(key(it, hour), 0) }
}

/** The first screen: Alfie in the middle, everything else round him. Turn the edge or drag the ring to bring one to the top; tap any of them to open it. */
@Composable
internal fun OrbitHome(planets: List<Planet>, front: Planet, clock: String, news: String?, sky: WatchSky, moves: Boolean, onAlfie: () -> Unit, onLight: () -> Unit, onOpen: (Planet) -> Unit, song: String? = null) = BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
    val n = planets.size; val u = LocalDensity.current.density; val view = LocalView.current; val scope = rememberCoroutineScope(); val half = minOf(maxWidth, maxHeight).value / 2f; val r = half * 0.77f; val ball = half * 0.31f
    val turn = remember(planets) { Animatable(planets.indexOf(front).coerceAtLeast(0).toFloat()) }; val out = remember { Animatable(if (moves) 0f else 1f) }; var going by remember { mutableIntStateOf(-1) }; val grow = remember { Animatable(0f) }; val crown = remember { FocusRequester() }
    var touched by remember { mutableStateOf(false) }; var mood by remember { mutableStateOf(Mood.Happy) }; val move = remember { BuddyMove() }; var wound by remember { mutableFloatStateOf(0f) }
    val top = Ring.front(turn.value, n); val open by rememberUpdatedState(onOpen); val light by rememberUpdatedState(onLight); val alfie by rememberUpdatedState(onAlfie)
    LaunchedEffect(Unit) { runCatching { crown.requestFocus() }; if (moves) out.animateTo(1f, spring(0.62f, 90f)) }
    LaunchedEffect(top) { if (touched) { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); sky.wake() } }
    // What matters may change while you look, but it never turns away under your finger.
    LaunchedEffect(front) { if (!touched) planets.indexOf(front).takeIf { it >= 0 }?.let { turn.animateTo(Ring.to(it, turn.value, n), spring(0.8f, Spring.StiffnessLow)) } }
    fun go(i: Int) { if (going >= 0) return; touched = true; val p = planets[i]; view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); val a = Ring.angle(i, turn.value, n); sky.drop(Offset((half + r * cos(a)) * u, (half + r * sin(a)) * u), 1f)
        scope.launch { turn.animateTo(Ring.to(i, turn.value, n), spring(0.7f, 500f)) }
        if (p == Planet.Light) { light(); return }
        scope.launch { going = i; if (moves) grow.animateTo(1f, tween(230)); open(p); kotlinx.coroutines.delay(500); grow.snapTo(0f); going = -1 } }

    Box(Modifier.fillMaxSize().onRotaryScrollEvent { e -> touched = true; wound += e.verticalScrollPixels / (44f * u); val by = wound.toInt(); if (by != 0) { wound -= by; val to = turn.targetValue.roundToInt() + by.coerceIn(-2, 2); scope.launch { turn.animateTo(to.toFloat(), spring(0.72f, 420f)) } }; true }.focusRequester(crown).focusable()
        .pointerInput(planets) { awaitEachGesture {
            val d = awaitFirstDown(); val mid = Offset(size.width / 2f, size.height / 2f); val from = d.position - mid; val ring = from.getDistance() > r * u * 0.62f; var gone = 0f; var last = d.position; var at = turn.value; var speed = 0f; var time = d.uptimeMillis
            // A sideways swipe closes the page, except on the ring, where it turns it. From the very edge it always closes.
            if (ring && d.position.x > size.width * 0.12f) view.parent?.requestDisallowInterceptTouchEvent(true)
            while (true) { val p = awaitPointerEvent().changes.first(); gone += (p.position - last).getDistance()
                if (ring && gone > 10 * u && !p.isConsumed) { touched = true; val a = last - mid; val b = p.position - mid; val by = -Ring.swept(a.x, a.y, b.x, b.y, n); at += by; val dt = (p.uptimeMillis - time).coerceAtLeast(1); speed = speed * 0.6f + by / dt * 0.4f; val to = at; scope.launch { turn.snapTo(to) }; p.consume() }
                last = p.position; time = p.uptimeMillis; if (!p.pressed) break }
            if (gone <= 10 * u) { val i = Ring.hit(from.x, from.y, turn.value, n, r * u); if (i != null) go(i) else if (from.y > half * u * 0.12f) go(Ring.front(turn.value, n)) else { mood = Mood.Whoa; alfie() } }
            else if (ring) { val to = (at + speed * 160f).roundToInt().toFloat(); scope.launch { turn.animateTo(to, spring(0.7f, 180f)) } }
        } }) {
        Canvas(Modifier.fillMaxSize()) { val c = Offset(size.width / 2, size.height / 2); val o = out.value.coerceIn(0f, 1f)
            drawCircle(Color.White.copy(alpha = 0.10f * o), r * u, c, style = Stroke(1.2f * u))
            for (i in planets.indices.sortedByDescending { Ring.away(it, turn.value, n) }) { val a = Ring.angle(i, turn.value, n) - (1 - out.value) * 2.4f; val away = Ring.away(i, turn.value, n); val g = if (going == i) grow.value else 0f
                val p = c + Offset(cos(a), sin(a)) * (r * u * out.value * (1 - g)) + sky.lean * (3f * u * Ring.size(away)); val b = ball * u / 2 * Ring.size(away) * (0.3f + 0.7f * o) * (1 + g * 9f); planet(planets[i], p, b, (1f - 0.35f * (away / n * 2)) * o * (1 - 0.75f * g) * (if (going >= 0 && going != i) 1 - grow.value else 1f), away < 0.5f, sky.clock) } }
        // For TalkBack and switches: each planet is a button of its own.
        planets.forEachIndexed { i, p -> val a = Ring.angle(i, turn.value, n); Box(Modifier.align(Alignment.Center).offset((r * cos(a)).dp, (r * sin(a)).dp).size(ball.dp).semantics { role = Role.Button; contentDescription = "${p.label}. ${p.line}"; onClick { go(i); true } }) }
        Column(Modifier.align(Alignment.Center).width((r * 1.32f).dp).graphicsLayer { alpha = out.value.coerceIn(0f, 1f) * (1 - grow.value); translationY = 2f * u }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(clock, fontSize = 13.sp, color = Color(0xFFB8C4E0))
            // He looks at what is on top while it turns.
            LaunchedEffect(turn.isRunning) { if (!turn.isRunning) { move.still(); mood = Mood.Calm } else mood = Mood.Happy }
            LaunchedEffect(turn.value) { move.vx = if (turn.isRunning) ((turn.targetValue - turn.value) * 0.25f).coerceIn(-0.6f, 0.6f) else 0f }
            val me by Alfie.me.collectAsStateNow(); AlfieFace(me.look, mood, Modifier.size((half * 0.46f).dp).semantics { role = Role.Button; contentDescription = "Play with ${me.name}"; onClick { alfie(); true } }, move = move, style = me.style, awake = sky.awake)
            val p = planets[top]
            Text(p.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1, color = lerp(p.hue, Color.White, 0.45f))
            Text(news ?: (if (p == Planet.Music) song else null) ?: p.line, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 14.sp, color = if (news != null) Teal else Color(0xFFB8C4E0))
        }
    }
}

@Composable private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateNow() = androidx.compose.runtime.produceState(value, this) { collect { value = it } }

/** A small world: lit from above, darker below, some with a ring, and its sign on it. */
private fun DrawScope.planet(p: Planet, c: Offset, r: Float, alpha: Float, front: Boolean, clock: Float) {
    if (alpha <= 0.01f) return
    if (front) drawCircle(Brush.radialGradient(listOf(p.hue.copy(alpha = 0.55f), Color.Transparent), c, r * 1.75f), r * 1.75f, c, alpha)
    drawCircle(Brush.radialGradient(0f to lerp(p.hue, Color.White, 0.35f), 0.5f to lerp(p.hue, Color(0xFF1B2450), 0.35f), 1f to lerp(p.hue, Color(0xFF070B1C), 0.78f), center = c - Offset(r * 0.35f, r * 0.45f), radius = r * 1.75f), r, c, alpha)
    drawCircle(Color.White.copy(alpha = 0.35f), r * 0.97f, c, alpha, Stroke(r * 0.05f)); glyph(p, c, r * 0.46f, Color.White, alpha)
}

/** The signs, drawn, so they look the same on every watch. */
internal fun DrawScope.glyph(p: Planet, c: Offset, s: Float, ink: Color, alpha: Float = 1f) {
    val w = Stroke(s * 0.24f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
    fun at(x: Float, y: Float) = Offset(c.x + x * s, c.y + y * s)
    fun line(vararg v: Float, close: Boolean = false, fill: Boolean = false) { val path = androidx.compose.ui.graphics.Path().apply { moveTo(at(v[0], v[1]).x, at(v[0], v[1]).y); for (k in 2 until v.size step 2) lineTo(at(v[k], v[k + 1]).x, at(v[k], v[k + 1]).y); if (close) close() }; if (fill) drawPath(path, ink, alpha); drawPath(path, ink, alpha, w) }
    fun dot(x: Float, y: Float, r: Float) = drawCircle(ink, r * s, at(x, y), alpha); fun ring(x: Float, y: Float, r: Float) = drawCircle(ink, r * s, at(x, y), alpha, w)
    fun star(x: Float, y: Float, r: Float) = line(x, y - r, x + r * .28f, y - r * .28f, x + r, y, x + r * .28f, y + r * .28f, x, y + r, x - r * .28f, y + r * .28f, x - r, y, x - r * .28f, y - r * .28f, close = true, fill = true)
    when (p) {
        Planet.Update -> { line(0f, -0.9f, 0f, 0.4f); line(-0.5f, -0.05f, 0f, 0.45f, 0.5f, -0.05f); line(-0.8f, 0.95f, 0.8f, 0.95f) }
        Planet.Music -> { line(-0.35f, 0.65f, -0.35f, -0.75f, 0.75f, -0.95f, 0.75f, 0.45f); dot(-0.62f, 0.65f, 0.32f); dot(0.48f, 0.45f, 0.32f) }
        Planet.Moment -> line(-0.6f, -0.9f, 0.6f, -0.9f, 0.6f, 0.95f, 0f, 0.4f, -0.6f, 0.95f, close = true)
        Planet.People -> { dot(0f, -0.45f, 0.42f); line(-0.8f, 0.85f, -0.6f, 0.35f, 0.6f, 0.35f, 0.8f, 0.85f) }
        Planet.Cameras -> { line(-0.95f, -0.5f, 0.35f, -0.5f, 0.35f, 0.55f, -0.95f, 0.55f, close = true); line(0.35f, -0.05f, 0.95f, -0.45f, 0.95f, 0.5f, 0.35f, 0.1f) }
        Planet.Devices -> { line(-0.85f, -0.8f, 0.0f, -0.8f, 0.0f, 0.85f, -0.85f, 0.85f, close = true); line(0.4f, -0.2f, 0.95f, -0.2f, 0.95f, 0.85f, 0.4f, 0.85f, close = true) }
        Planet.Light -> { line(-0.55f, -0.95f, 0.55f, -0.95f, 0.55f, -0.5f, 0.28f, -0.1f, 0.28f, 0.95f, -0.28f, 0.95f, -0.28f, -0.1f, -0.55f, -0.5f, close = true); dot(0f, 0.25f, 0.14f) }
        Planet.Trackpad -> line(-0.6f, -0.85f, 0.75f, 0.1f, 0.1f, 0.25f, -0.2f, 0.9f, close = true, fill = true)
        Planet.Magic -> { line(-0.8f, 0.85f, 0.1f, -0.05f); star(0.45f, -0.45f, 0.6f); star(-0.55f, -0.55f, 0.25f); star(0.65f, 0.6f, 0.22f) }
        Planet.More -> { line(-0.9f, -0.45f, 0.9f, -0.45f); line(-0.9f, 0.45f, 0.9f, 0.45f); dot(0.35f, -0.45f, 0.34f); dot(-0.35f, 0.45f, 0.34f) }
    }
}

internal fun openPlanet(c: Context, p: Planet) { p.page?.let { c.startActivity(Intent(c, it).apply { if (p == Planet.Update) putExtra(UpdateActivity.ASK, true) }) } }

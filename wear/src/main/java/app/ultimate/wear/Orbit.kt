package app.ultimate.wear

import android.content.Context
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.unit.IntOffset
import app.ultimate.home.GlobeMath
import app.ultimate.orb.Heaven
import app.ultimate.orb.SkyMath
import app.ultimate.orb.heavenBall
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import android.content.Intent
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.geometry.Size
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
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Everything the watch app does, as small worlds on one globe. */
internal enum class Planet(val label: String, val line: String, val hue: Color, val page: Class<*>?) {
    Update("Update", "A new version is ready", Color(0xFF3DDCD0), UpdateActivity::class.java),
    Music("Music", "Play, skip, louder", Color(0xFFFF7AB8), MusicActivity::class.java),
    Moment("Save moment", "Time, place and song", Color(0xFFFFC46B), KeepActivity::class.java),
    Tape("Recorder", "Your phone listens, you mark", Color(0xFFFF6B7A), TapeActivity::class.java),
    Homes("Spaces", "Your phone's homes", Color(0xFF9FB4FF), SpacesActivity::class.java),
    Orders("Commands", "Run yours on your phone", Color(0xFF6FE3A1), CommandsActivity::class.java),
    Page("Journal", "Say it, and it's written", Color(0xFFFFD27A), JournalActivity::class.java),
    Code("QR code", "Let someone scan your wrist", Color(0xFFE4EAFF), CodeActivity::class.java),
    Beat("Metronome", "Feel the beat", Color(0xFF7FE8A9), BeatActivity::class.java),
    Breathe("Breathe", "Close your eyes, follow it", Color(0xFF8FB8FF), BreatheActivity::class.java),
    Talk("Talk", "Hold it, say it", Color(0xFFFF7A9A), TalkActivity::class.java),
    Board("Board", "Turn through its frames", Color(0xFF9F8CFF), BoardActivity::class.java),
    Lanefall("Lanefall", "Send creatures from your wrist", Color(0xFFFF9F6B), LanefallActivity::class.java),
    Walk("Look around", "Turn inside a photo", Color(0xFF8CE6FF), WalkActivity::class.java),
    Morse("Morse", "Tap words, feel the dots", Color(0xFFFFE08A), MorseActivity::class.java),
    Strings("Strings", "A harp on your wrist", Color(0xFFB9A2FF), StringsActivity::class.java),
    Drums("Drums", "Your wrist is the stick", Color(0xFFFF9BB0), DrumsActivity::class.java),
    Blade("Blade", "Feel each cut in Beat Blades", Color(0xFF45B8FF), BladeActivity::class.java),
    Pulse("Heartbeat", "Your pulse on every screen", Color(0xFFFF7B98), PulseActivity::class.java),
    Skate("Skate", "Your arm is the board", Color(0xFFB79CFF), SkateActivity::class.java),
    Shapes("Cymatics", "Sing to the sand", Color(0xFFFFE0A8), PlateActivity::class.java),
    People("Who needs me", "Feel how many matter", Color(0xFF7DB8FF), GlanceActivity::class.java),
    Cameras("Cameras", "See them live", Color(0xFF6BE3C6), CamsActivity::class.java),
    Pictures("Pictures", "Turn through your frame", Color(0xFFFFB38A), PicsActivity::class.java),
    Devices("My devices", "Ring, light, camera", Color(0xFFA68CFF), DevicesActivity::class.java),
    Light("Flashlight", "On your phone", Color(0xFFFFE58A), null),
    Trackpad("Trackpad", "A cursor on your phone", Color(0xFF5FD0FF), PadActivity::class.java),
    Magic("Magic", "Wave, cast, tap, flick", Color(0xFFC58BFF), MagicActivity::class.java),
    Wand("Wand", "Cast spells with your arm", Color(0xFFFF9CE0), WandActivity::class.java),
    Wave("Air cursor", "Point with your arm", Color(0xFF7FE8A9), WaveActivity::class.java),
    Taps("Finger taps", "Tap fingers, no touching", Color(0xFFFFA27A), TapsActivity::class.java),
    Face("Watch face", "Alfie tells the time", Color(0xFF8FA8FF), FaceActivity::class.java),
    More("Your watch", "Sharing and setup", Color(0xFF9FB0CC), MoreActivity::class.java),
}

/** How the ball moves: thrown, it runs out and settles on what is nearest; sent somewhere, it swings there on a spring. One speed for both, so one flows into the other. Pure. */
internal class Ball(private val n: Int, first: Int) {
    private val home = List(n) { GlobeMath.place(it, n) }; private val way = GlobeMath.tour(n)
    var lie = GlobeMath.Lie.START.let { it.facing(it.of(home[first.coerceIn(0, n - 1)])) }; private set
    var right = 0f; private set
    var down = 0f; private set
    /** The one it is on its way to, or null while it runs free. */ var goal: Int? = first.coerceIn(0, n - 1); private set
    var held = false; private set
    fun spots() = home.map(lie::of)
    val front get() = GlobeMath.facing(spots())
    val speed get() = hypot(right, down)
    val still get() = !held && speed < 0.004f && goal?.let { val (r, d) = GlobeMath.toFront(lie.of(home[it])); hypot(r, d) < 0.003f } == true
    fun to(i: Int) { held = false; goal = i }
    /** [by] steps of the crown, along a way that passes everything. */
    fun step(by: Int) { held = false; val from = way.indexOf(goal ?: front); goal = way[(((from + by) % n) + n) % n] }
    fun hold() { held = true; goal = null; right = 0f; down = 0f }
    /** Under a finger, in radii, over [dt] seconds. */
    fun push(r: Float, d: Float, dt: Float) { lie = lie.roll(r, d); val t = dt.coerceAtLeast(0.004f); right = (right * 0.6f + r / t * 0.4f).coerceIn(-11f, 11f); down = (down * 0.6f + d / t * 0.4f).coerceIn(-11f, 11f) }
    fun release() { held = false }
    /** At once, for a watch with animations off. */
    fun arrive() { val g = goal ?: front; goal = g; right = 0f; down = 0f; lie = lie.facing(lie.of(home[g])) }
    fun move(seconds: Float) { if (held) return; var left = seconds.coerceIn(0f, 0.1f); while (left > 0f) { val dt = minOf(left, 0.008f); left -= dt; val g = goal
        if (g == null) { val s = kotlin.math.exp(-1.7f * dt); right *= s; down *= s; if (speed < 1.5f) goal = coming() }
        else { val (r, d) = GlobeMath.toFront(lie.of(home[g])); right += (PULL * r - DRAG * right) * dt; down += (PULL * d - DRAG * down) * dt }
        lie = lie.roll(right * dt, down * dt) } }
    /** What will be in front a moment from now, so it never turns back on itself to settle. */
    private fun coming() = GlobeMath.facing(lie.roll(right * 0.3f, down * 0.3f).let { l -> home.map(l::of) })
    companion object { const val PULL = 70f; const val DRAG = 11.5f }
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

private val dust = List(54) { GlobeMath.place(it, 54) }

/** The first screen: everything the watch can do on a globe, like the one on the phone's home, with your helper on top. Push it any way, or turn the edge to go from one to the next; tap any of them to open it. */
@Composable
internal fun GlobeHome(planets: List<Planet>, front: Planet, clock: String, news: String?, sky: WatchSky, moves: Boolean, onAlfie: () -> Unit, onLight: () -> Unit, onOpen: (Planet) -> Unit, song: String? = null, /** The moment it is, for pictures. */ at: Long? = null) = BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
    val u = LocalDensity.current.density; val view = LocalView.current; val scope = rememberCoroutineScope(); val half = minOf(maxWidth, maxHeight).value / 2f; val r = half * 0.56f; val up = half * 0.045f; val side = half * 0.20f
    val ball = remember(planets) { Ball(planets.size, planets.indexOf(front)) }; var frame by remember(planets) { mutableIntStateOf(0) }; val out = remember { Animatable(if (moves) 0f else 1f) }; var going by remember { mutableIntStateOf(-1) }; val grow = remember { Animatable(0f) }; val crown = remember { FocusRequester() }
    var touched by remember { mutableStateOf(false) }; var mood by remember { mutableStateOf(Mood.Happy) }; val move = remember { BuddyMove() }; var wound by remember { mutableFloatStateOf(0f) }
    val top by remember(planets) { derivedStateOf { frame; ball.front } }; val open by rememberUpdatedState(onOpen); val light by rememberUpdatedState(onLight); val alfie by rememberUpdatedState(onAlfie)
    /** Lets it go on; with animations off it is simply there. */
    fun stir() { if (!moves && !ball.held) ball.arrive(); frame++ }
    LaunchedEffect(Unit) { runCatching { crown.requestFocus() }; if (moves) out.animateTo(1f, spring(0.6f, 80f)) }
    LaunchedEffect(top) { if (touched) { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); sky.wake() } }
    // Every frame while it moves, and none at all once it rests.
    if (moves) LaunchedEffect(ball) { while (true) { snapshotFlow { frame; !ball.still && !ball.held }.first { it }; var last = 0L; while (!ball.still && !ball.held) withFrameNanos { t -> if (last != 0L) { ball.move((t - last) / 1e9f); move.vx = (ball.right * 0.12f).coerceIn(-0.6f, 0.6f); frame++ }; last = t }; move.still() } }
    LaunchedEffect(top) { mood = Mood.Happy; delay(900); mood = Mood.Calm }
    // What matters may change while you look, but it never turns away under your finger.
    LaunchedEffect(front) { if (!touched) planets.indexOf(front).takeIf { it >= 0 }?.let { ball.to(it); stir() } }
    /** Where one is on the screen, in dp from the middle. A turn of the wrist leans the whole ball. */
    fun lean() = ball.lie.roll(sky.lean.x * 0.16f, -sky.lean.y * 0.16f)
    fun where(s: GlobeMath.Spot) = Offset(s.x * r, -s.y * r - up)
    val places = remember(planets) { List(planets.size) { GlobeMath.place(it, planets.size) } }
    fun go(i: Int) { if (going >= 0) return; touched = true; val p = planets[i]; view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); val at = where(lean().of(places[i])); sky.drop(Offset((half + at.x) * u, (half + at.y) * u), 1f); ball.to(i); stir()
        if (p == Planet.Light) { light(); return }
        scope.launch { going = i; if (moves) grow.animateTo(1f, tween(260)); open(p); delay(500); grow.snapTo(0f); going = -1 } }

    Box(Modifier.fillMaxSize().onRotaryScrollEvent { e -> touched = true; wound += e.verticalScrollPixels / (44f * u); val by = wound.toInt(); if (by != 0) { wound -= by; ball.step(by.coerceIn(-3, 3)); stir() }; true }.focusRequester(crown).focusable()
        .pointerInput(planets) { awaitEachGesture {
            val d = awaitFirstDown(); val from = (d.position - Offset(size.width / 2f, size.height / 2f)) / u; var gone = 0f; var last = d.position; var time = d.uptimeMillis; var turning = false
            // From the very edge a swipe closes the page, as everywhere on the watch. Anywhere else it turns the ball.
            val mine = d.position.x > size.width * 0.12f; if (mine) view.parent?.requestDisallowInterceptTouchEvent(true)
            while (true) { val p = awaitPointerEvent().changes.first(); val by = p.position - last; gone += by.getDistance()
                if (mine && gone > 9 * u && !p.isConsumed) { if (!turning) { turning = true; touched = true; ball.hold() }; ball.push(by.x / (r * u), by.y / (r * u), (p.uptimeMillis - time) / 1000f); frame++; p.consume() }
                last = p.position; time = p.uptimeMillis; if (!p.pressed) break }
            if (turning) { ball.release(); stir() }
            else if (gone <= 9 * u) { val s = lean().let { l -> places.map(l::of) }
                if (from.y < -up - r * 0.98f && abs(from.x) < half * 0.24f) { mood = Mood.Whoa; alfie() } else (GlobeMath.hit(s, from.x / r, -(from.y + up) / r, 25f / r) ?: ball.front.takeIf { from.y > half * 0.52f })?.let(::go) }
        } }) {
        // Round the edge goes the day: noon at the top, midnight at the bottom, gold while the sun is up, with the sun and the real moon where they stand now.
        val ring = remember(clock) { val t = at ?: System.currentTimeMillis(); val s = Heaven.spot ?: SkyMath.guess(java.time.ZonedDateTime.now()); Triple(SkyMath.sun(t, s), SkyMath.moon(t, s), SkyMath.heaven(t, s)) }
        Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = out.value.coerceIn(0f, 1f) * (1 - grow.value) }) { val (sun, moon, h) = ring; val R = size.minDimension / 2 - 4.5f * u; val box = Size(R * 2, R * 2); val from = center - Offset(R, R)
            drawCircle(Color(0xFF7C8CFF), R, center, 0.16f, Stroke(1.2f * u)); drawArc(Color(0xFFFFC46B), (-90 - sun.set).toFloat(), (2 * sun.set).toFloat(), false, from, box, 0.42f, Stroke(1.6f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round))
            fun on(deg: Double) = center + Offset(kotlin.math.sin(deg * Math.PI / 180).toFloat(), -kotlin.math.cos(deg * Math.PI / 180).toFloat()) * R
            on(moon.past).let { heavenBall(h.copy(sun = 0f), 9 * u, it, Offset.Zero) }
            on(sun.past).let { drawCircle(Brush.radialGradient(listOf(Color(0xFFFFC46B).copy(alpha = if (sun.up) 0.8f else 0.25f), Color.Transparent), it, 10 * u), 10 * u, it); drawCircle(if (sun.up) Color(0xFFFFD98A) else Color(0xFF8A6A3A), 4 * u, it) } }
        Canvas(Modifier.fillMaxSize()) { frame; val o = out.value.coerceIn(0f, 1f); val c = Offset(size.width / 2, size.height / 2 - up * u); val l = lean(); val R = r * u * (0.35f + 0.65f * out.value); val fade = o * (1 - grow.value)
            // The ball itself: a breath of glass with light on its shoulder, and dust that shows it turning.
            drawCircle(Brush.radialGradient(0f to Color(0xFF8E7CFF).copy(alpha = 0.20f), 0.62f to Color(0xFF4FC3F7).copy(alpha = 0.08f), 1f to Color.Transparent, center = c, radius = R * 1.45f), R * 1.45f, c, fade)
            drawCircle(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.02f), Teal.copy(alpha = 0.16f)), c - Offset(R, R), c + Offset(R, R)), R, c, fade, Stroke(1.1f * u))
            for (d in dust) { val s = l.of(d); drawCircle(Color(0xFFCFE2FF), (0.5f + 0.45f * (s.z + 1) / 2) * u, c + Offset(s.x * R, -s.y * R), (0.10f + 0.34f * (s.z + 1) / 2) * fade) }
            val at = places.map(l::of); for (i in at.indices.sortedBy { at[it].z }) { val s = at[i]; val g = if (going == i) grow.value else 0f; val near = ((s.z - 0.80f) / 0.20f).coerceIn(0f, 1f)
                val b = side * u * GlobeMath.size(s.z) * (1f + 0.30f * near * near) * (0.3f + 0.7f * o) * (1 + g * 8f); val dim = GlobeMath.shine(s.z) * o * (1 - 0.75f * g) * (if (going >= 0 && going != i) 1 - grow.value else 1f)
                planet(planets[i], c + Offset(s.x * R, -s.y * R) * (1 - g), b, dim, i == top) } }
        // For TalkBack and switches: each one is a button of its own.
        planets.forEachIndexed { i, p -> Box(Modifier.align(Alignment.Center).offset { frame; val at = where(ball.lie.of(places[i])); IntOffset((at.x * u).roundToInt(), (at.y * u).roundToInt()) }.size((side * 2).dp).semantics { role = Role.Button; contentDescription = "${p.label}. ${p.line}"; onClick { go(i); true } }) }
        val shown = Modifier.graphicsLayer { alpha = out.value.coerceIn(0f, 1f) * (1 - grow.value) }
        Text(clock, Modifier.align(Alignment.TopCenter).padding(top = (half * 0.045f).dp).then(shown), fontSize = 12.sp, color = Color(0xFFB8C4E0))
        // He sits on top of the world, as on the phone, and looks where it turns.
        val me by Alfie.me.collectAsState(); AlfieFace(me.look, mood, Modifier.align(Alignment.Center).offset(y = (-up - r - half * 0.10f).dp).size((half * 0.30f).dp).then(shown).semantics { role = Role.Button; contentDescription = "Play with ${me.name}"; onClick { alfie(); true } }, move = move, style = me.style, awake = sky.awake)
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = (half * 0.075f).dp).width((half * 1.24f).dp).then(shown), horizontalAlignment = Alignment.CenterHorizontally) {
            val p = planets[top]
            Text(p.label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1, color = lerp(p.hue, Color.White, 0.45f))
            Text(news ?: (if (p == Planet.Music) song else null) ?: p.line, Modifier.width((half * 1.06f).dp), fontSize = 11.5.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (news != null) Teal else Color(0xFFB8C4E0))
        }
    }
}

/** A small world: lit from above, darker below, some with a ring, and its sign on it. */
private fun DrawScope.planet(p: Planet, c: Offset, r: Float, alpha: Float, front: Boolean) {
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
    fun dot(x: Float, y: Float, r: Float) = drawCircle(ink, r * s, at(x, y), alpha)
    fun ring(x: Float, y: Float, r: Float) = drawCircle(ink, r * s, at(x, y), alpha, w)
    fun star(x: Float, y: Float, r: Float) = line(x, y - r, x + r * .28f, y - r * .28f, x + r, y, x + r * .28f, y + r * .28f, x, y + r, x - r * .28f, y + r * .28f, x - r, y, x - r * .28f, y - r * .28f, close = true, fill = true)
    when (p) {
        Planet.Update -> { line(0f, -0.9f, 0f, 0.4f); line(-0.5f, -0.05f, 0f, 0.45f, 0.5f, -0.05f); line(-0.8f, 0.95f, 0.8f, 0.95f) }
        Planet.Music -> { line(-0.35f, 0.65f, -0.35f, -0.75f, 0.75f, -0.95f, 0.75f, 0.45f); dot(-0.62f, 0.65f, 0.32f); dot(0.48f, 0.45f, 0.32f) }
        Planet.Moment -> line(-0.6f, -0.9f, 0.6f, -0.9f, 0.6f, 0.95f, 0f, 0.4f, -0.6f, 0.95f, close = true)
        Planet.Tape -> { line(-0.32f, -0.55f, -0.32f, 0f, 0f, 0.3f, 0.32f, 0f, 0.32f, -0.55f, 0f, -0.9f, close = true); line(-0.7f, 0f, -0.45f, 0.5f, 0f, 0.65f, 0.45f, 0.5f, 0.7f, 0f); line(0f, 0.65f, 0f, 0.98f) }
        Planet.Orders -> { line(-0.85f, -0.6f, -0.2f, 0f, -0.85f, 0.6f); line(0.05f, 0.65f, 0.85f, 0.65f) }
        Planet.Homes -> { line(-0.9f, -0.6f, -0.2f, -0.85f, -0.2f, 0.85f, -0.9f, 0.6f, close = true); line(-0.2f, -0.85f, 0.9f, -0.6f, 0.9f, 0.6f, -0.2f, 0.85f) }
        Planet.Page -> { line(-0.7f, -0.85f, 0.7f, -0.85f, 0.7f, 0.85f, -0.7f, 0.85f, close = true); line(-0.35f, -0.35f, 0.35f, -0.35f); line(-0.35f, 0.05f, 0.35f, 0.05f); line(-0.35f, 0.45f, 0.1f, 0.45f) }
        Planet.Code -> { for ((x, y) in listOf(-0.55f to -0.55f, 0.55f to -0.55f, -0.55f to 0.55f)) line(x - .32f, y - .32f, x + .32f, y - .32f, x + .32f, y + .32f, x - .32f, y + .32f, close = true); dot(0.35f, 0.35f, 0.16f); dot(0.8f, 0.8f, 0.16f); dot(0.8f, 0.3f, 0.12f); dot(0.3f, 0.8f, 0.12f) }
        Planet.Strings -> { for (i in -2..2) { val x = i * 0.36f; line(x, -0.85f + 0.12f * (i + 2), x, 0.85f) }; line(-0.95f, -0.95f, 0.95f, -0.35f) }
        Planet.Talk -> { line(-0.55f, -0.5f, 0.55f, -0.5f, 0.55f, 0.95f, -0.55f, 0.95f, close = true); line(0.3f, -0.5f, 0.3f, -0.98f); line(-0.2f, -0.05f, 0.2f, -0.05f); line(-0.2f, 0.3f, 0.2f, 0.3f) }
        Planet.Breathe -> { ring(0f, 0f, 0.35f); ring(0f, 0f, 0.65f); ring(0f, 0f, 0.95f) }
        Planet.Lanefall -> { line(-0.6f, 0.9f, -0.6f, -0.3f, -0.25f, -0.3f, -0.25f, -0.9f, 0.25f, -0.9f, 0.25f, -0.3f, 0.6f, -0.3f, 0.6f, 0.9f, close = true) }
        Planet.Board -> { line(-0.9f, -0.75f, 0.9f, -0.75f, 0.9f, 0.4f, -0.9f, 0.4f, close = true); line(-0.45f, 0.4f, -0.6f, 0.95f); line(0.45f, 0.4f, 0.6f, 0.95f); line(-0.5f, -0.15f, -0.1f, -0.4f, 0.15f, -0.05f, 0.5f, -0.3f) }
        Planet.Walk -> { line(-0.9f, -0.7f, 0.9f, -0.7f, 0.9f, 0.7f, -0.9f, 0.7f, close = true); line(-0.6f, 0.45f, -0.1f, -0.15f, 0.25f, 0.2f, 0.65f, 0.45f); dot(0.35f, -0.3f, 0.18f) }
        Planet.Morse -> { dot(-0.75f, 0f, 0.2f); line(-0.25f, 0f, 0.35f, 0f); dot(0.8f, 0f, 0.2f) }
        Planet.Blade -> { line(-0.7f, 0.7f, 0.75f, -0.75f); line(-0.6f, 0.2f, -0.2f, 0.6f) }
        Planet.Pulse -> { line(-0.85f, 0.05f, -0.4f, 0.05f); line(-0.4f, 0.05f, -0.15f, -0.6f); line(-0.15f, -0.6f, 0.15f, 0.6f); line(0.15f, 0.6f, 0.38f, 0.05f); line(0.38f, 0.05f, 0.85f, 0.05f) }
        Planet.Skate -> { line(-0.85f, -0.2f, -0.6f, 0.05f); line(-0.6f, 0.05f, 0.6f, 0.05f); line(0.6f, 0.05f, 0.85f, -0.2f); ring(-0.42f, 0.38f, 0.17f); ring(0.42f, 0.38f, 0.17f) }
        Planet.Drums -> { ring(0f, 0.35f, 0.6f); line(-0.95f, -0.95f, -0.1f, 0.2f); line(0.95f, -0.95f, 0.1f, 0.2f) }
        Planet.Shapes -> { ring(0f, 0f, 0.92f); line(-0.62f, -0.62f, 0.62f, 0.62f); line(-0.62f, 0.62f, 0.62f, -0.62f); ring(0f, 0f, 0.42f) }
        Planet.Beat -> { line(-0.7f, 0.9f, -0.3f, -0.9f, 0.3f, -0.9f, 0.7f, 0.9f, close = true); line(0f, 0.45f, 0.6f, -0.6f); dot(0.42f, -0.28f, 0.15f) }
        Planet.People -> { dot(0f, -0.45f, 0.42f); line(-0.8f, 0.85f, -0.6f, 0.35f, 0.6f, 0.35f, 0.8f, 0.85f) }
        Planet.Cameras -> { line(-0.95f, -0.5f, 0.35f, -0.5f, 0.35f, 0.55f, -0.95f, 0.55f, close = true); line(0.35f, -0.05f, 0.95f, -0.45f, 0.95f, 0.5f, 0.35f, 0.1f) }
        Planet.Pictures -> { line(-0.95f, -0.75f, 0.95f, -0.75f, 0.95f, 0.75f, -0.95f, 0.75f, close = true); line(-0.6f, 0.4f, -0.15f, -0.15f, 0.2f, 0.2f, 0.45f, -0.02f, 0.65f, 0.4f); dot(0.4f, -0.38f, 0.17f) }
        Planet.Devices -> { line(-0.85f, -0.8f, 0.0f, -0.8f, 0.0f, 0.85f, -0.85f, 0.85f, close = true); line(0.4f, -0.2f, 0.95f, -0.2f, 0.95f, 0.85f, 0.4f, 0.85f, close = true) }
        Planet.Light -> { line(-0.55f, -0.95f, 0.55f, -0.95f, 0.55f, -0.5f, 0.28f, -0.1f, 0.28f, 0.95f, -0.28f, 0.95f, -0.28f, -0.1f, -0.55f, -0.5f, close = true); dot(0f, 0.25f, 0.14f) }
        Planet.Trackpad -> line(-0.6f, -0.85f, 0.75f, 0.1f, 0.1f, 0.25f, -0.2f, 0.9f, close = true, fill = true)
        Planet.Magic -> { line(-0.8f, 0.85f, 0.1f, -0.05f); star(0.45f, -0.45f, 0.6f); star(-0.55f, -0.55f, 0.25f); star(0.65f, 0.6f, 0.22f) }
        Planet.Wand -> { line(-0.85f, 0.9f, 0.25f, -0.2f); star(0.5f, -0.5f, 0.55f) }
        Planet.Wave -> { line(-0.55f, 0.9f, -0.55f, -0.9f, 0.7f, 0.25f, 0.05f, 0.3f, close = true); line(0.45f, -0.85f, 0.9f, -0.45f) }
        Planet.Taps -> { dot(0f, 0f, 0.3f); ring(0f, 0f, 0.85f) }
        Planet.Face -> { ring(0f, 0f, 0.92f); line(0f, -0.5f, 0f, 0.05f, 0.4f, 0.3f) }
        Planet.More -> { line(-0.9f, -0.45f, 0.9f, -0.45f); line(-0.9f, 0.45f, 0.9f, 0.45f); dot(0.35f, -0.45f, 0.34f); dot(-0.35f, 0.45f, 0.34f) }
    }
}

internal fun openPlanet(c: Context, p: Planet) { p.page?.let { c.startActivity(Intent(c, it).apply { if (p == Planet.Update) putExtra(UpdateActivity.ASK, true) }) } }

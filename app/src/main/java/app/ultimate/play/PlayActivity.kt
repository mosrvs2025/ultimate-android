package app.ultimate.play

import app.ultimate.core.alive.TextButton
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import app.ultimate.core.alive.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.UltimateTheme
import app.ultimate.launcher.LauncherRepo
import app.ultimate.orb.Buddy
import app.ultimate.orb.BuddyFace
import app.ultimate.orb.BuddyLook
import app.ultimate.orb.Mood
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Your apps and the helper, playing. It is a screen of its own over the wallpaper: the real home screen isn't touched. */
class PlayActivity : ComponentActivity() {
    private var first by mutableStateOf(GameKind.Pool); private var asked by mutableStateOf(0)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge(); first = kind(intent)
        setContent { UltimateTheme {
            val repo = remember { LauncherRepo.shared(this) }; var icons by remember { mutableStateOf<List<ImageBitmap>?>(null) }
            LaunchedEffect(Unit) { if (repo.apps.value.isEmpty()) runCatching { repo.load() }
                // Yours first, then the rest; never one you have hidden.
                val hidden = repo.settings.value.hidden; val favs = repo.favourites.value; val all = repo.apps.value.filter { it.pkg !in hidden }
                icons = (all.filter { it.pkg in favs }.sortedBy { favs.indexOf(it.pkg) } + all.filter { it.pkg !in favs }).asSequence().take(24).toList().mapNotNull { repo.loadIcon(it.pkg) }.take(10) }
            icons?.let { i -> androidx.compose.runtime.key(asked) { PlayRoom(first, i, Buddy.look(this).let { if (it == BuddyLook.Plain) BuddyLook.Dots else it }, onLeave = { finish() }) } }
        } }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); first = kind(intent); asked++ }
    override fun onStart() { super.onStart(); Buddy.playing.value = true }
    override fun onStop() { Buddy.playing.value = false; super.onStop() }
    private fun kind(i: Intent) = runCatching { GameKind.valueOf(i.getStringExtra("game")!!) }.getOrDefault(GameKind.Pool)
    companion object { fun open(c: Context, k: GameKind) { c.startActivity(Intent(c, PlayActivity::class.java).putExtra("game", k.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}

/** The best of each game, kept on the phone. */
internal object PlayBest {
    private fun prefs(c: Context) = c.getSharedPreferences("play", Context.MODE_PRIVATE)
    private fun key(g: Game) = "best_${g.kind.name}" + if (g is Pool) "_${g.all.size}" else ""
    fun of(c: Context, g: Game): Int? = prefs(c).getInt(key(g), -1).takeIf { it >= 0 }
    /** True when this beats an earlier one. */
    fun keep(c: Context, g: Game): Boolean { val was = of(c, g); val better = was == null || if (g.low) g.score < was else g.score > was; if (better) prefs(c).edit().putInt(key(g), g.score).apply(); return better && was != null }
}

internal fun newGame(k: GameKind, w: Float, h: Float, icons: Int): Game { val n = icons.coerceIn(1, 10); return when (k) { GameKind.Pool -> Pool(w, h, n); GameKind.Hoops -> Hoops(w, h, n); GameKind.Bowling -> Bowling(w, h, n) } }

private val Gold = Color(0xFFFFD76A); private val Night = Color(0xFF0C1020)

@Composable
internal fun PlayRoom(first: GameKind, icons: List<ImageBitmap>, look: BuddyLook, onLeave: () -> Unit, start: ((Game) -> Unit)? = null) {
    val c = LocalContext.current; val buzz = LocalHapticFeedback.current; var kind by remember { mutableStateOf(first) }; var round by remember { mutableStateOf(0) }; val still = remember { !android.animation.ValueAnimator.areAnimatorsEnabled() }
    var said by remember { mutableStateOf("") }; var line by remember { mutableStateOf("") }; var done by remember { mutableStateOf<String?>(null) }; var leaving by remember { mutableStateOf(false) }; var mood by remember { mutableStateOf(Mood.Happy) }
    fun leave() { if (still) onLeave() else leaving = true }
    BackHandler { if (leaving) onLeave() else leave() }
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Night.copy(alpha = 0.72f), Night.copy(alpha = 0.55f)))).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) { GameKind.entries.forEach { k -> val on = k == kind
                Box(Modifier.heightIn(min = 48.dp).clip(CircleShape).background(if (on) Color(0xFF6A5AE0) else Color.White.copy(alpha = 0.16f)).clickable(role = Role.Tab) { if (!on) { kind = k; round++ } }.semantics { contentDescription = "Play ${k.label}" }.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) { Text(k.label, color = Color.White, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1) } } }
            IconButton({ leave() }) { Icon(Icons.Rounded.Close, "Stop playing", tint = Color.White) }
        }
        Text(line, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        // Always as high, so the table doesn't move when he says something.
        Box(Modifier.fillMaxWidth().height(58.dp), contentAlignment = Alignment.Center) {
            AnimatedContent(said, transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.6f)) togetherWith fadeOut() }, label = "said") { s -> if (s.isNotEmpty()) Text(s, color = Color(0xFF1B1F3A), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(20.dp)).background(Color.White).padding(horizontal = 16.dp, vertical = 9.dp)) }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).clipToBounds(), contentAlignment = Alignment.Center) {
            val u = LocalDensity.current.density; val roomW = maxWidth.value; val roomH = maxHeight.value
            // The field is made once; when the phone folds or turns, the same game is shown bigger or smaller.
            val game = remember(kind, round) { val h = max(roomH, 480f); newGame(kind, min(roomW, min(480f, h * 0.72f)).coerceAtLeast(260f), h, icons.size).also { start?.invoke(it) } }
            val fit = min(roomW / game.w, roomH / game.h); val px = u * fit; val left = (roomW * u - game.w * px) / 2; val top = (roomH * u - game.h * px) / 2
            val tick = remember(game) { mutableLongStateOf(0L) }; val feel = remember(game) { Feel() }
            LaunchedEffect(game) {
                said = GameTalk.hello(game.kind); line = game.line; done = null; mood = Mood.Happy; feel.arrived = if (still || start != null) 1f else 0f; var last = 0L; var quiet = 0f
                while (true) { val now = withFrameNanos { it }; val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceIn(0f, 0.05f); last = now
                    if (leaving) { feel.arrived -= dt / 0.45f; if (feel.arrived <= 0f) { onLeave(); break } } else if (feel.arrived < 1f) feel.arrived = min(1f, feel.arrived + dt / 0.9f) else game.step(dt)
                    feel.step(dt, game); tick.longValue = now; if (game.line != line) line = game.line
                    if (game.hits.isNotEmpty()) { val hits = game.hits.toSet(); game.hits.clear()
                        if (hits.any { it in LOUD }) buzz.performHapticFeedback(HapticFeedbackType.LongPress) else if (hits.any { it == Hit.Knock || it == Hit.Wall || it == Hit.Rim }) buzz.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val best = SAYS.firstOrNull { it in hits }; if (best != null && (best in LOUD || quiet > 1.6f)) GameTalk.say(best)?.let { said = it; quiet = 0f; mood = when (best) { Hit.Scratch, Hit.Gutter -> Mood.Dizzy; Hit.Miss -> Mood.Puzzled; else -> Mood.Happy } }
                        if (Hit.Over in hits) { val record = PlayBest.keep(c, game); val b = PlayBest.of(c, game); done = if (record) "New best!" else "Best: $b" } }
                    quiet += dt; if (quiet > 3.2f && done == null && said.isNotEmpty()) { said = ""; mood = Mood.Happy } } }
            // Folding the phone halfway a swipe doesn't cut it off.
            val place by rememberUpdatedState(Triple(left, top, px)); fun at(e: Offset) = place.let { (l, t, k) -> Offset((e.x - l) / k, (e.y - t) / k) }
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = "${game.kind.label} table" }.pointerInput(game) { awaitEachGesture {
                val down = awaitFirstDown(); if (!game.ready || feel.arrived < 1f) return@awaitEachGesture; val from = at(down.position); val track = VelocityTracker(); track.addPosition(down.uptimeMillis, down.position); val ballX = game.ball.x; feel.pull = Offset.Zero
                while (true) { val e = awaitPointerEvent(); val p = e.changes.firstOrNull { it.id == down.id } ?: break; track.addPosition(p.uptimeMillis, p.position); feel.pull = at(p.position) - from; p.consume()
                    // Along the lane he goes where your finger goes, until you roll him.
                    if (game is Bowling && game.ready) game.ball.x = (ballX + feel.pull!!.x).coerceIn(game.leftX + game.ball.r, game.leftX + game.lane - game.ball.r)
                    if (!p.pressed) { val v = track.calculateVelocity(); val d = feel.pull!!; feel.pull = null
                        if (game is Pool) { val far = d.getDistance(); if (far > TAKES) { val s = Feel.power(far) * Pool.MOST; game.shoot(-d.x / far * s, -d.y / far * s) } } else game.shoot(v.x / place.third, v.y / place.third); break } }
                feel.pull = null } }) { tick.longValue; translate(left, top) { scale(px, Offset.Zero) { under(game, icons, feel) } } }
            // He is on the table, behind the front of the hoop.
            val r = game.ball.r * 1.12f
            BuddyFace(look, mood, Modifier.align(Alignment.TopStart).offset { tick.longValue; val o = feel.ball(game); IntOffset((left + (o.x - r) * px).roundToInt(), (top + (o.y - r) * px).roundToInt()) }.size((r * 2 * fit).dp).graphicsLayer { tick.longValue; val k = feel.size(game.ball) * feel.arrived; scaleX = k; scaleY = k; alpha = min(1f, k * 1.4f); rotationZ = feel.angle }, move = null, follows = false)
            Canvas(Modifier.fillMaxSize()) { tick.longValue; translate(left, top) { scale(px, Offset.Zero) { over(game, feel) } } }
            done?.let { d -> Column(Modifier.padding(24.dp).clip(RoundedCornerShape(28.dp)).background(Night.copy(alpha = 0.94f)).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(when (game) { is Pool -> "Cleared in ${game.score}"; is Hoops -> "${game.score} points"; is Bowling -> "${game.score} points" }, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black); Text(d, color = if (d.startsWith("New")) Gold else Color.White, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { app.ultimate.core.alive.Button({ round++ }) { Text("Again") }; TextButton({ leave() }) { Text("Done", color = Color.White) } } } }
        }
    }
}

private val LOUD = setOf(Hit.Over, Hit.Strike, Hit.Spare, Hit.All, Hit.Swish, Hit.Basket, Hit.Scratch, Hit.Down, Hit.Gutter)
/** What he says something about first, when it all happens at once. */
private val SAYS = listOf(Hit.Over, Hit.All, Hit.Strike, Hit.Spare, Hit.Swish, Hit.Basket, Hit.Scratch, Hit.Gutter, Hit.Down, Hit.Miss)
/** Pulled back less than this, in dp, is changing your mind. */
private const val TAKES = 16f

/** What is only for the eye: how far they have come from their places on the home screen, where your finger is, and sparks. */
internal class Feel {
    class Spark(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float, val c: Color)
    var arrived = 0f; var pull: Offset? = null; var angle = 0f; val sparks = ArrayList<Spark>(); private var seen = 0
    /** His place, a bit after your finger while you wind up. */
    fun ball(g: Game): Offset { val b = Offset(g.ball.x, g.ball.y); val p = pull ?: return b; val d = p.getDistance(); if (d < 1f || g is Bowling) return b; val far = 26f * (1f - exp(-d / 60f)); return b + p * (far / d) }
    fun size(d: Disc) = if (d.out) (1f - d.gone / 0.25f).coerceAtLeast(0f) else (d.born / 0.22f).coerceIn(0f, 1f).let { it * (2f - it) }
    /** The way from where it was on home to its place in the game, each a little after the one before. */
    fun place(i: Int, n: Int, d: Disc, g: Game): Offset { val to = Offset(d.x, d.y); if (arrived >= 1f) return to
        val home = Offset(g.w * (i % 4 + 0.5f) / 4, g.h * 0.5f + (i / 4) * g.w * 0.24f); val k = ((arrived * 1.5f - 0.5f * i / max(1, n)).coerceIn(0f, 1f)).let { it * it * (3f - 2f * it) }; val way = home + (to - home) * k; return way + Offset(sin(k * 3.1416f) * (if (i % 2 == 0) 46f else -46f), -sin(k * 3.1416f) * 30f) }
    fun step(dt: Float, g: Game) {
        // Rolling he goes round; lying still he gets the right way up again.
        if (!g.ready && !g.over) angle = g.ball.turn % 360f else { val up = Math.round(angle / 360f) * 360f; angle += (up - angle) * (1f - exp(-dt / 0.09f)) }
        for (d in g.all) if (d.out && d.gone == 0f || d.hitAt == 0f && g is Hoops) burst(d.x, d.y, 10)
        if (g is Hoops && g.points != seen) { if (g.points > seen) burst(g.hoopX, g.rimY + 20f, 22); seen = g.points }
        val i = sparks.iterator(); while (i.hasNext()) { val s = i.next(); s.life -= dt; if (s.life <= 0f) i.remove() else { s.vy += 700f * dt; s.x += s.vx * dt; s.y += s.vy * dt } }
    }
    private fun burst(x: Float, y: Float, n: Int) { if (sparks.size < 160) repeat(n) { val a = Math.random().toFloat() * 6.2832f; val v = 90f + 260f * Math.random().toFloat(); sparks += Spark(x, y, cos(a) * v, sin(a) * v - 90f, 0.35f + 0.4f * Math.random().toFloat(), COLORS[it % COLORS.size]) } }
    companion object { val COLORS = listOf(Color(0xFFFFD76A), Color(0xFF7DF3E6), Color(0xFFFF7AB6), Color(0xFF9B8CFF)); /** How hard, 0..1, for a pull of [far] dp. */ fun power(far: Float) = ((far - TAKES) / 170f).coerceIn(0.04f, 1f) }
}

/** In dp from here on: the canvas is scaled. */
private fun DrawScope.app(img: ImageBitmap, x: Float, y: Float, r: Float, turn: Float, alpha: Float = 1f, dim: Boolean = false) {
    if (r <= 0.3f) return; drawCircle(Color.Black.copy(alpha = 0.28f * alpha), r, Offset(x + 1.5f, y + 4f))
    rotate(turn, Offset(x, y)) { translate(x - r, y - r) { clipPath(Path().apply { addOval(Rect(0f, 0f, r * 2, r * 2)) }) { drawRect(Color.White.copy(alpha = alpha), Offset.Zero, Size(r * 2, r * 2)); scale(r * 2 / img.width, r * 2 / img.height, Offset.Zero) { drawImage(img, dstOffset = IntOffset.Zero, dstSize = IntSize(img.width, img.height), alpha = alpha) } } } }
    if (dim) drawCircle(Night.copy(alpha = 0.55f), r, Offset(x, y)) else drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.45f * alpha), Color.Transparent), Offset(x - r * 0.35f, y - r * 0.45f), r * 0.8f), r * 0.98f, Offset(x, y))
}

private fun DrawScope.under(g: Game, icons: List<ImageBitmap>, f: Feel) {
    val a = f.arrived; val w = g.w; val h = g.h
    when (g) {
        is Pool -> { drawRoundRect(Color(0xFF5A3A24), Offset(1f, 1f), Size(w - 2, h - 2), CornerRadius(26f), alpha = a); drawRoundRect(Brush.radialGradient(listOf(Color(0xFF1E9A78), Color(0xFF0C5A4C)), Offset(w / 2, h * 0.4f), h * 0.7f), Offset(7f, 7f), Size(w - 14, h - 14), CornerRadius(20f), alpha = a * 0.96f)
            drawLine(Color.White.copy(alpha = 0.16f * a), Offset(10f, h * 0.7f), Offset(w - 10f, h * 0.7f), 1.5f)
            for ((x, y) in g.pockets) { val p = Offset(x.coerceIn(g.pocket * 0.72f, w - g.pocket * 0.72f), y.coerceIn(g.pocket * 0.72f, h - g.pocket * 0.72f)); drawCircle(Color(0xFF2B1A10), g.pocket * 0.98f, p, a); drawCircle(Color(0xFF05070C), g.pocket * 0.82f, p, a) }
            // Where he would go, and where that one would go then.
            val d = f.pull; if (d != null && g.ready && d.getDistance() > TAKES) { val l = d.getDistance(); val ux = -d.x / l; val uy = -d.y / l; val (far, hit) = g.aim(ux, uy); val end = Offset(g.ball.x + ux * far, g.ball.y + uy * far)
                drawLine(Color.White.copy(alpha = 0.8f), Offset(g.ball.x + ux * g.ball.r, g.ball.y + uy * g.ball.r), end, 2f, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(6f, 7f))); drawCircle(Color.White.copy(alpha = 0.7f), g.ball.r, end, style = Stroke(1.6f))
                if (hit != null) { val nx = (hit.x - end.x); val ny = (hit.y - end.y); val n = hypot(nx, ny).coerceAtLeast(0.01f); drawLine(Gold, Offset(hit.x, hit.y), Offset(hit.x + nx / n * 64f, hit.y + ny / n * 64f), 2.4f, StrokeCap.Round) } } }
        is Hoops -> { val b = g.all; val x0 = b.minOf { it.x - it.r } - 14f; val x1 = b.maxOf { it.x + it.r } + 14f; val y0 = b.minOf { it.y - it.r } - 14f; val mid = max(x1 - x0, g.half * 2 + 30f)
            drawRoundRect(Color.White.copy(alpha = 0.92f), Offset(g.hoopX - mid / 2, y0), Size(mid, g.rimY - y0 - 6f), CornerRadius(18f), alpha = a); drawRoundRect(Color(0xFFFF7A3D), Offset(g.hoopX - mid / 2, y0), Size(mid, g.rimY - y0 - 6f), CornerRadius(18f), Stroke(4f), a)
            drawArc(Color(0xFFB8461B), 180f, 180f, false, Offset(g.hoopX - g.half, g.rimY - 8f), Size(g.half * 2, 16f), a, Stroke(4.5f)) }
        is Bowling -> { for (s in 0..1) drawRoundRect(Color(0xE0141828), Offset(if (s == 0) g.leftX - g.ball.r * 0.8f else g.leftX + g.lane, 0f), Size(g.ball.r * 0.8f, h), CornerRadius(8f), alpha = a)
            drawRect(Brush.verticalGradient(listOf(Color(0xFFA9703A), Color(0xFFE2B277), Color(0xFFF1CB95)), 0f, h), Offset(g.leftX, 0f), Size(g.lane, h), alpha = a * 0.97f)
            for (i in 1..7) drawLine(Color(0xFF8A5A2B).copy(alpha = 0.35f * a), Offset(g.leftX + g.lane * i / 8, 0f), Offset(g.leftX + g.lane * i / 8, h), 1f)
            for (i in -2..2) { val x = w / 2 + i * g.lane * 0.17f; val y = h * 0.58f + abs(i) * 12f; drawPath(Path().apply { moveTo(x, y - 9f); lineTo(x - 5f, y + 5f); lineTo(x + 5f, y + 5f); close() }, Color(0xFF7A3E1D), 0.7f * a) }
            drawLine(Color(0xFF7A3E1D).copy(alpha = 0.7f * a), Offset(g.leftX, h * 0.76f), Offset(g.leftX + g.lane, h * 0.76f), 2f) }
    }
    if (icons.isNotEmpty()) g.all.forEachIndexed { i, d -> val k = f.size(d); if (k > 0f) { val p = f.place(i, g.all.size, d, g); val jolt = 1f + 0.16f * exp(-d.hitAt * 9f); app(icons[i % icons.size], p.x, p.y, d.r * k * jolt, d.turn, 1f, g is Hoops && a >= 1f && !g.lit[i]) } }
    // Going up he is in front of the hoop, coming down he is in it.
    if (g is Hoops && g.up) net(g, a)
    if (a > 0.5f && !g.ball.out) f.ball(g).let { drawCircle(Color.Black.copy(alpha = 0.3f), g.ball.r, it + Offset(2f, 5f)) }
}

private fun DrawScope.net(g: Hoops, a: Float) {
    val x = g.hoopX; val y = g.rimY; val hw = g.half; val deep = g.ball.r * 2.1f
    for (i in 0..6) { val k = i / 6f * 2 - 1; for (s in intArrayOf(-1, 1)) { val e = (k + s * 0.33f).coerceIn(-1f, 1f); drawLine(Color.White.copy(alpha = 0.85f * a), Offset(x + k * hw, y + 6f * (1 - k * k)), Offset(x + e * hw * 0.62f, y + deep), 1.7f, StrokeCap.Round) } }
    drawArc(Color(0xFFFF6A2B), 0f, 180f, false, Offset(x - hw, y - 8f), Size(hw * 2, 16f), a, Stroke(5.5f, cap = StrokeCap.Round))
}

private fun DrawScope.over(g: Game, f: Feel) {
    if (g is Hoops && !g.up) net(g, f.arrived)
    val d = f.pull; if (g is Pool && d != null && g.ready && d.getDistance() > TAKES) { val k = Feel.power(d.getDistance()); val y = g.h - 20f; val x = g.w * 0.22f; val w = g.w * 0.56f
        drawRoundRect(Night.copy(alpha = 0.85f), Offset(x - 3, y - 3), Size(w + 6, 14f), CornerRadius(7f)); drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF7DF3E6), Color(0xFFFFC857), Color(0xFFFF3D7F)), x, x + w), Offset(x, y), Size(w * k, 8f), CornerRadius(4f)) }
    for (s in f.sparks) drawCircle(s.c.copy(alpha = min(1f, s.life * 4f)), 3.4f, Offset(s.x, s.y))
}

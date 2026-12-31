package app.ultimate.skate

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Skateboarding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.TextButton
import app.ultimate.orb.Buddy
import app.ultimate.orb.BuddyFace
import app.ultimate.orb.BuddyLook
import app.ultimate.orb.Fresh
import app.ultimate.orb.Mood
import app.ultimate.orb.Turned
import app.ultimate.send.QrCode
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow

/** The phone is a skateboard, and he rides it: on this screen, or on a big one. */
class SkateTool : Tool {
    override val id = "skate"
    override val title = "Skate"
    override val tagline = "Your phone is the board"
    override val icon = Icons.Rounded.Skateboarding
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("Tilt, flick, land it")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = SkateApp(onExit)
}

private tailrec fun Context.activity(): Activity? = when (this) { is Activity -> this; is ContextWrapper -> baseContext.activity(); else -> null }

/** The three sensors a board needs, while the page is in front and not a moment longer. All on the main thread, like the ride itself. */
private class BoardSense(c: Context, val grip: Grip, val onFlick: (Flick) -> Unit) : SensorEventListener {
    private val m = c.getSystemService(SensorManager::class.java); private var turnAt = 0L; private var jerkAt = 0L
    private val all = listOf(Sensor.TYPE_GRAVITY, Sensor.TYPE_GYROSCOPE, Sensor.TYPE_LINEAR_ACCELERATION).map { m?.getDefaultSensor(it) }
    val able = all.all { it != null }
    private var side = 0
    /** [turned] is how far the picture is turned on the phone, in quarters. */
    fun start(turned: Int) { if (!able) return; side = turned; turnAt = 0; jerkAt = 0; grip.level(); for (s in all) m?.registerListener(this, s, 5_000, Handler(Looper.getMainLooper())) }
    fun stop() { m?.unregisterListener(this) }
    override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
    override fun onSensorChanged(e: SensorEvent) { val v = e.values; val z = v[2]
        // The sensors know the phone as it was built; the screen may lie on its side.
        val x = when (side) { 1 -> -v[1]; 2 -> -v[0]; 3 -> v[1]; else -> v[0] }; val y = when (side) { 1 -> v[0]; 2 -> -v[1]; 3 -> -v[0]; else -> v[1] }
        when (e.sensor.type) {
            Sensor.TYPE_GRAVITY -> grip.gravity(x, y, z)
            Sensor.TYPE_GYROSCOPE -> { val dt = (e.timestamp - turnAt) / 1e9f; turnAt = e.timestamp; if (dt in 0.0005f..0.1f) grip.turn(x, y, z, dt)?.let(onFlick) }
            else -> { val dt = (e.timestamp - jerkAt) / 1e9f; jerkAt = e.timestamp; if (dt in 0.0005f..0.1f && grip.jerk(x, y, z, dt)) onFlick(Flick(Trick.Ollie, 1, 0)) } } }
}

/** What the page shows. [address] is where a browser finds the big screen; null while it is off. */
internal class SkateState(val ride: Ride, val scene: RideScene, val frame: Long, val phase: Ride.Phase, val best: Int, val newBest: Boolean, val able: Boolean, val big: Boolean, val address: String?, val watching: Int, val wrong: String? = null)
internal class SkateDo(val exit: () -> Unit = {}, val start: () -> Unit = {}, val again: () -> Unit = {}, val push: () -> Unit = {}, val trick: (Flick) -> Unit = {}, val big: () -> Unit = {}, val level: () -> Unit = {})

@Composable internal fun SkateApp(onExit: () -> Unit) {
    val c = LocalContext.current; val view = LocalView.current; BackHandler(onBack = onExit); val p = remember { c.getSharedPreferences("skate", Context.MODE_PRIVATE) }
    var ride by remember { mutableStateOf(Ride()) }; var scene by remember { mutableStateOf(RideScene()) }; val out = remember { RideOut() }; val grip = remember { Grip() }
    var phase by remember { mutableStateOf(ride.phase) }; var frame by remember { mutableLongStateOf(0L) }; var best by remember { mutableIntStateOf(p.getInt("best", 0)) }; var won by remember { mutableStateOf(false) }
    val vib = remember { c.getSystemService(Vibrator::class.java) }; val sense = remember { BoardSense(c, grip) { f -> ride.trick(f) } }
    val server = if (BuildConfig.HAS_SEND) (c.applicationContext as UltimateApp).sendServer else null; val net = server?.state?.collectAsState()?.value; val watching by BigScreen.watching.collectAsState()
    fun feel(b: Beat) { val e = when (b) { Beat.Pop -> VibrationEffect.createOneShot(18, 200); Beat.Land -> VibrationEffect.createOneShot(26, 255); Beat.Grind -> VibrationEffect.createOneShot(40, 120); Beat.Push -> VibrationEffect.createOneShot(14, 90); Beat.Star -> VibrationEffect.createOneShot(8, 80); Beat.Bail -> VibrationEffect.createWaveform(longArrayOf(0, 60, 40, 90, 50, 40), intArrayOf(0, 255, 0, 200, 0, 120), -1); Beat.Bank -> VibrationEffect.createWaveform(longArrayOf(0, 14, 50, 22), intArrayOf(0, 120, 0, 220), -1); Beat.Over -> VibrationEffect.createOneShot(120, 160) }; runCatching { vib?.vibrate(e) } }
    // Sharing that only this page turned on goes off with it.
    var mine by remember { mutableStateOf(false) }
    fun begin() { won = false; ride.start(); phase = ride.phase; Fresh.did(c, "skate") }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { sense.start(view.display?.rotation ?: 0); out.start() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { sense.stop(); out.mix.rolling = false; out.mix.grinding = false; out.stop() }
    DisposableEffect(Unit) { val a = c.activity(); val was = a?.requestedOrientation; view.keepScreenOn = true
        // Tilting it is steering, so the screen mustn't turn with it.
        a?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
        onDispose { sense.stop(); out.stop(); view.keepScreenOn = false; BigScreen.show(null); if (mine) server?.stop(); if (was != null) a.requestedOrientation = was } }
    LaunchedEffect(Unit) { var before = 0L; var sent = 0L
        while (true) { val t = withFrameNanos { it }; val dt = if (before == 0L) 0.016f else ((t - before) / 1e9f).coerceIn(0.001f, 0.05f); before = t; val r = ride
            r.step(dt, grip.lean, grip.nose)
            while (r.beats.isNotEmpty()) { val b = r.beats.removeFirst(); scene.beat(b, r); BigScreen.beat(b); out.mix.beat(b); feel(b)
                if (b == Beat.Over && r.score > best) { best = r.score; won = true; p.edit().putInt("best", best).apply() } }
            val moving = r.phase == Ride.Phase.Go || r.phase == Ride.Phase.Over && r.speed > 0.3f; out.mix.speed = r.speed; out.mix.rolling = moving && !r.air; out.mix.grinding = r.grinding
            scene.advance(dt, r); phase = r.phase; frame = t
            if (BigScreen.watching.value > 0 && t - sent > 14_000_000) { sent = t; BigScreen.show(BigScreen.line(r, best)); if (r.phase == Ride.Phase.Go) Fresh.did(c, "skate-big") } } }
    SkateFace(SkateState(ride, scene, frame, phase, best, won, sense.able, server != null, net?.address?.let { "$it/skate" }, watching, net?.error),
        SkateDo(onExit, { grip.level(); begin() }, { ride = Ride(); scene = RideScene(); grip.level(); begin() }, { ride.push() }, { ride.trick(it) }, { if (net?.running == true) { server.stop(); mine = false } else { mine = true; server?.start() } }, { grip.level() }))
}

private val GLASS = Color(0xB3140D30); private val SOFT = Color(0xFFD6CDF2)

@Composable internal fun SkateFace(s: SkateState, act: SkateDo) { val r = s.ride; val far = s.watching > 0; val riding = s.phase == Ride.Phase.Go || s.phase == Ride.Phase.Down; val now by rememberUpdatedState(act); var join by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color(0xFF070613)).pointerInput(Unit) { awaitEachGesture {
        // A tap jumps and a stroke down pushes. A stroke any other way is a trick, for whoever can't or won't turn the phone.
        val a = awaitFirstDown(); var last = a.position; while (true) { val e = awaitPointerEvent(); val ch = e.changes.firstOrNull { it.id == a.id } ?: break; last = ch.position; if (ch.changedToUp() || !ch.pressed) break }
        val d = last - a.position; val far0 = 36.dp.toPx(); when { d.getDistance() < far0 -> now.trick(Flick(Trick.Ollie, 1, 0)); abs(d.y) > abs(d.x) -> if (d.y > 0) now.push() else now.trick(Flick(Trick.Shuvit, 1, 1)); else -> now.trick(if (d.x < 0) Flick(Trick.Kickflip, 1, -1) else Flick(Trick.Heelflip, 1, 1)) } } }
        .semantics { contentDescription = "The skateboard. Tilt to steer, tap to jump"; onClick("Jump") { now.trick(Flick(Trick.Ollie, 1, 0)); true } }) {
        if (far && riding) Deck(s) else BoxWithConstraints(Modifier.fillMaxSize()) {
            Canvas(Modifier.fillMaxSize()) { @Suppress("UNUSED_EXPRESSION") s.frame; with(s.scene) { ride(r, density) } }
            val c = LocalContext.current; val look = remember { Buddy.look(c).let { if (it == BuddyLook.Plain) BuddyLook.Dots else it } }; val base = 120.dp; val px = with(LocalDensity.current) { base.toPx() }; val still = remember { Turned() }; val where = s.scene.rider(r, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), LocalDensity.current.density)
            BuddyFace(look, when { s.phase == Ride.Phase.Down -> Mood.Dizzy; s.phase == Ride.Phase.Over || r.worth > 400 -> Mood.Happy; r.hop > 0.15f -> Mood.Whoa; else -> Mood.Calm },
                Modifier.offset { IntOffset((where.at.x - px / 2).roundToInt(), (where.at.y - px / 2).roundToInt()) }.size(base).graphicsLayer { scaleX = where.size / px; scaleY = where.size / px; rotationZ = where.tilt }, turned = still, follows = false, dressing = false)
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                if (!riding) IconButton(act.exit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White) }
                if (riding) { Column(Modifier.weight(1f)) { Text("%,d".format(r.score), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold); Text(if (r.worth > 0) "%,d%s if you land it".format(r.worth, if (r.combo.size > 1) " (×${r.combo.size})" else "") else " ", color = SOFT, fontSize = 14.sp) }
                    Column(horizontalAlignment = Alignment.End) { Text("${kotlin.math.ceil(r.left).toInt()}", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold); if (s.best > 0) Text("Best %,d".format(s.best), color = SOFT, fontSize = 14.sp) } }
            }
            if (riding) { @Suppress("UNUSED_EXPRESSION") s.frame; val a = (r.saidFor * 4).coerceIn(0f, 1f); if (!far) Text(r.said, Modifier.padding(top = 18.dp).graphicsLayer { alpha = a }.semantics { liveRegion = LiveRegionMode.Polite }, color = if (s.phase == Ride.Phase.Down) Color(0xFFFF9BB5) else if (r.said.startsWith("+")) RideScene.MINT else Color.White, fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
            else if (s.phase == Ride.Phase.Ready) Ready(s, act, join) { join = it } else Over(s, act)
        } }
}

@Composable private fun Glass(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.widthIn(max = 420.dp).fillMaxWidth().background(GLASS, RoundedCornerShape(28.dp)).padding(18.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally, content)

@Composable private fun ColumnScope.Ready(s: SkateState, act: SkateDo, join: Boolean, onJoin: (Boolean) -> Unit) {
    Text("Your phone is the board", color = Color.White, fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    Text(if (s.watching > 0) "Look at the big screen, and tap Start here" else if (s.able) "Hold it the way that's comfortable. That's level." else "This phone can't feel how it's turned, so swipe instead: down to push, sideways to flip", Modifier.padding(top = 4.dp), color = SOFT, fontSize = 15.sp, textAlign = TextAlign.Center)
    Spacer(Modifier.height(14.dp))
    if (join) Glass { val at = s.address
        if (at == null) { Text(s.wrong ?: "Turning it on…", color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center) } else { Text(if (s.watching > 0) "It's on the big screen" else "Open this on a computer, a TV or another phone", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center); QrCode(at, Modifier.size(132.dp)); Text(at.removePrefix("http://"), color = RideScene.MINT, fontSize = 15.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center); Text("Same Wi-Fi. Nothing goes through the internet.", color = SOFT, fontSize = 13.sp) }
        Row { if (at != null) TextButton(act.big) { Text("Turn off", color = Color.White) }; TextButton({ onJoin(false) }) { Text("Done", color = Color.White) } } }
    else Glass { if (s.able) { How("Tilt", "to steer"); How("Swipe down", "to push"); How("Flick it over", "for a kickflip"); How("Flick it round", "for a shuvit"); How("Flick the top up", "to jump onto rails"); Text("Hold on tight. A small flick is enough, so never throw your phone.", Modifier.padding(top = 4.dp), color = RideScene.GOLD, fontSize = 13.sp, textAlign = TextAlign.Center) } else { How("Tap", "to jump"); How("Swipe sideways", "for a flip") }
        if (s.best > 0) Text("Best %,d".format(s.best), color = SOFT, fontSize = 14.sp) }
    Spacer(Modifier.weight(1f))
    Row(Modifier.padding(vertical = 16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { if (s.big && !join) OutlinedButton({ if (s.address == null) act.big(); onJoin(true) }) { Icon(Icons.Rounded.Computer, null, Modifier.size(20.dp), tint = Color.White); Spacer(Modifier.width(8.dp)); Text("Big screen", color = Color.White) }; Button(act.start) { Text("Start", Modifier.padding(horizontal = 12.dp)) } }
}

@Composable private fun How(what: String, then: String) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Text(what, Modifier.weight(1f), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End); Text(then, Modifier.weight(1.25f), color = SOFT, fontSize = 15.sp) }

@Composable private fun ColumnScope.Over(s: SkateState, act: SkateDo) { val r = s.ride
    Text("%,d".format(r.score), color = Color.White, fontSize = 56.sp, fontWeight = FontWeight.Bold); Text(if (s.newBest) "New best!" else "Best %,d".format(s.best), color = if (s.newBest) RideScene.MINT else SOFT, fontSize = 18.sp)
    Spacer(Modifier.weight(1f)); if (r.bestWorth > 0) Glass { Text("Best trick", color = SOFT, fontSize = 14.sp); Text(r.best, color = Color.White, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center); Text("+%,d".format(r.bestWorth), color = RideScene.MINT, fontSize = 18.sp, fontWeight = FontWeight.Bold) } else Glass { Text("Flick the phone in your hand for a trick. They count once you roll on.", color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center) }
    Button(act.again, Modifier.padding(vertical = 16.dp)) { Text("Again", Modifier.padding(horizontal = 12.dp)) }
}

/** With the ride on the big screen this one is only the board under your thumbs, dark and calm. */
@Composable private fun Deck(s: SkateState) { val r = s.ride; Canvas(Modifier.fillMaxSize()) { @Suppress("UNUSED_EXPRESSION") s.frame; val w = size.width * 0.62f; val h = size.height * 0.72f; val o = Offset((size.width - w) / 2, size.height * 0.17f); val lit = if (r.grinding) RideScene.GOLD else RideScene.MINT; val a = 0.35f + 0.5f * (r.hop * 2).coerceIn(0f, 1f)
    val round = androidx.compose.ui.geometry.CornerRadius(w / 2, w / 2); val box = androidx.compose.ui.geometry.Size(w, h); drawRoundRect(Color(0xFF14102A), o, box, round); drawRoundRect(lit.copy(alpha = a), o, box, round, androidx.compose.ui.graphics.drawscope.Stroke(3 * density))
    for (y in listOf(0.22f, 0.78f)) for (i in listOf(-1, 1)) for (j in listOf(-1, 1)) drawCircle(Color(0xFF8F97B8), 4 * density, Offset(size.width / 2 + i * w * 0.12f, o.y + h * y + j * h * 0.028f))
    // Swipe marks, running as fast as he rolls.
    for (i in 0..5) { val y = ((i / 6f + (r.z * 0.12f) % 1f) % 1f); val v = Offset(size.width / 2, o.y + h * (0.3f + 0.4f * y)); val q = lit.copy(alpha = 0.5f * kotlin.math.sin(y * Math.PI).toFloat()); drawLine(q, v + Offset(-w * 0.1f, -w * 0.05f), v, 3 * density); drawLine(q, v + Offset(w * 0.1f, -w * 0.05f), v, 3 * density) } }
}

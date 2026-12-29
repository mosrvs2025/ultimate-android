package app.ultimate.wear

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import app.ultimate.air.Beat
import app.ultimate.air.BeatWire
import app.ultimate.air.TapTempo
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Taps the beat on your wrist by itself. Every beat is counted from the first one, so it stays true for a whole song. */
internal class WristBeat(private val feel: (Boolean) -> Unit) { @Volatile private var on: Thread? = null; @Volatile var count = -1L; private set
    fun start(b: Beat) { stop(); val t = thread(start = false, name = "wrist-beat", priority = Thread.MAX_PRIORITY) { val from = SystemClock.elapsedRealtimeNanos() + 120_000_000L; var n = 0L
            try { while (on === Thread.currentThread()) { val left = from + (b.at(n) * 1e6).toLong() - SystemClock.elapsedRealtimeNanos(); if (left > 0) Thread.sleep(left / 1_000_000, (left % 1_000_000).toInt()); if (on !== Thread.currentThread()) break; feel(b.first(n)); count = n; n++ } } catch (e: InterruptedException) { } }
        on = t; t.start() }
    fun stop() { on?.interrupt(); on = null; count = -1 } }

/** A metronome you feel. The crown sets the tempo, a tap starts it. It works without the phone; when the phone is near it begins with the tempo there. */
class BeatActivity : ComponentActivity() {
    private val vib by lazy { getSystemService(Vibrator::class.java) }
    private val wrist = WristBeat { first -> runCatching { vib?.vibrate(VibrationEffect.createOneShot(if (first) 45 else 24, if (first) 255 else 150)) } }
    private var on by mutableStateOf(false)
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); val link = PhoneLink(this); val p = getSharedPreferences("beat", Context.MODE_PRIVATE)
        setContent { var beat by remember { mutableStateOf(Beat(p.getInt("bpm", 100).coerceIn(Beat.SLOW, Beat.FAST), p.getInt("bar", 4).coerceIn(1, 12))) }; var mine by remember { mutableStateOf(false) }; val sky = remember { WatchSky() }; var n by remember { mutableLongStateOf(-1) }
            // The phone's tempo, unless you already turned the crown here.
            DisposableEffect(Unit) { val stop = link.listen { t -> BeatWire.read(t)?.let { if (!mine && !on) beat = it } }; link.send(BeatWire.ASK); onDispose { stop() } }
            LaunchedEffect(beat, on) { p.edit().putInt("bpm", beat.bpm).putInt("bar", beat.bar).apply(); if (on) { kotlinx.coroutines.delay(150); wrist.start(beat) } else wrist.stop() }
            LaunchedEffect(on) { if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); n = -1; while (on) { withFrameNanos { }; if (wrist.count != n) n = wrist.count } }
            WatchPage(0.75f, sky, rings = false) { BeatPage(beat, on, n, { beat = it; mine = true }) { on = !on } } } }
    /** It would go on under other pages, so it stops when you leave. */
    override fun onStop() { on = false; wrist.stop(); super.onStop() }
}

@Composable
internal fun BeatPage(beat: Beat, on: Boolean, n: Long, onBeat: (Beat) -> Unit, onTap: () -> Unit) { val crown = remember { FocusRequester() }; val taps = remember { TapTempo() }; val now by rememberUpdatedState(beat); var wound by remember { mutableFloatStateOf(0f) }; val u = androidx.compose.ui.platform.LocalDensity.current.density
    val flash = remember { Animatable(0f) }; LaunchedEffect(n) { if (n >= 0) { flash.snapTo(1f); flash.animateTo(0f, tween(280)) } }; LaunchedEffect(Unit) { runCatching { crown.requestFocus() } }
    Box(Modifier.fillMaxSize().onRotaryScrollEvent { e -> wound += e.verticalScrollPixels / (14f * u); val by = wound.toInt(); if (by != 0) { wound -= by; onBeat(now.faster(by)) }; true }.focusRequester(crown).focusable()
        .clickable(remember { MutableInteractionSource() }, null, onClickLabel = if (on) "Stop" else "Start", onClick = onTap).semantics { contentDescription = "Metronome, ${beat.bpm} beats a minute" }, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { val r = size.minDimension / 2; val hue = Color(0xFF7FE8A9); val all = beat.bar.coerceAtLeast(1)
            drawCircle(hue.copy(alpha = 0.10f + 0.40f * flash.value), r * (0.56f + 0.10f * flash.value))
            for (i in 0 until all) { val t = -PI.toFloat() / 2 + 2 * PI.toFloat() * i / all; val here = on && n >= 0 && n % all == i.toLong(); drawCircle(if (here) hue else Color(0xFF9FB0CC).copy(alpha = 0.45f), r * (if (i == 0) 0.045f else 0.03f) * (if (here) 1.7f else 1f), center + Offset(cos(t), sin(t)) * (r * 0.88f)) } }
        Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("${beat.bpm}", fontSize = 52.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.graphicsLayer { val s = 1f + 0.06f * flash.value; scaleX = s; scaleY = s })
            Text(if (on) "Tap to stop" else "Tap to start", fontSize = 13.sp, color = Color(0xFFB8C4E0), textAlign = TextAlign.Center)
            Text("Tempo by tapping here", fontSize = 12.sp, color = Color(0xFF7FE8A9), textAlign = TextAlign.Center, modifier = Modifier.clickable(onClickLabel = "Tap the tempo") { taps.tap(SystemClock.uptimeMillis())?.let { onBeat(now.copy(bpm = it)) } }.padding(vertical = 14.dp)) } } }

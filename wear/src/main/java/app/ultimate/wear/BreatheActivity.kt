package app.ultimate.wear

import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import app.ultimate.inlight.Breath
import app.ultimate.orb.AlfieFace
import app.ultimate.orb.Mood
import kotlin.math.abs
import kotlinx.coroutines.delay

/** Six slow breaths a minute with Alfie. The taps grow while you breathe in and stop while you let go, so it works with your eyes closed. No phone needed, nothing measured. */
class BreatheActivity : ComponentActivity() {
    private var from by mutableStateOf<Long?>(null)
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); val vib = getSystemService(Vibrator::class.java)
        fun tap(ms: Long, hard: Int) { runCatching { vib?.vibrate(VibrationEffect.createOneShot(ms, hard)) } }
        setContent { var minutes by remember { mutableIntStateOf(getSharedPreferences("breathe", MODE_PRIVATE).getInt("minutes", 3)) }; var t by remember { mutableDoubleStateOf(0.0) }; var done by remember { mutableStateOf(false) }
            LaunchedEffect(from) { val f = from; if (f == null) { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); return@LaunchedEffect }; window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); done = false
                while (true) { withFrameNanos { }; t = (SystemClock.elapsedRealtime() - f) / 1000.0; if (t >= minutes * 60) { done = true; from = null; tap(300, 120) } } }
            LaunchedEffect(from) { val f = from ?: return@LaunchedEffect; while (true) { val now = (SystemClock.elapsedRealtime() - f) / 1000.0 % Breath.S; if (now < Breath.IN) { tap(26, (35 + 130 * Breath.full(now)).toInt()); delay(400) } else delay(((Breath.S - now) * 1000).toLong().coerceAtLeast(10)) } }
            WatchPage(0.8f, rings = false) { BreatheFace(if (from == null) null else t, done, minutes, { if (from == null) { minutes = it; done = false; tap(12, 60); getSharedPreferences("breathe", MODE_PRIVATE).edit().putInt("minutes", it).apply() } }) { from = if (from == null) SystemClock.elapsedRealtime() else null } } } }
    /** It would go on tapping under other pages. */
    override fun onStop() { from = null; super.onStop() }
}

/** [t] seconds into it, or null while it waits. */
@Composable
internal fun BreatheFace(t: Double?, done: Boolean, minutes: Int = 3, onMinutes: (Int) -> Unit = {}, onTap: () -> Unit) { val crown = remember { FocusRequester() }; LaunchedEffect(Unit) { crown.requestFocus() }; var wound by remember { mutableFloatStateOf(0f) }; val set by rememberUpdatedState(onMinutes); val now by rememberUpdatedState(minutes)
    val me by Alfie.me.collectAsState(); val full = if (t == null) 0.25f else Breath.full(t).toFloat(); val into = t != null && t % Breath.S < Breath.IN; val hue = Color(0xFF8FB8FF)
    Box(Modifier.fillMaxSize().onRotaryScrollEvent { e -> wound += e.verticalScrollPixels; if (abs(wound) > 60) { val i = (LENGTHS.indexOf(now).coerceAtLeast(0) + if (wound > 0) 1 else -1).coerceIn(LENGTHS.indices); wound = 0f; if (LENGTHS[i] != now) set(LENGTHS[i]) }; true }.focusRequester(crown).focusable().clickable(remember { MutableInteractionSource() }, null, onClickLabel = if (t == null) "Start" else "Stop", onClick = onTap).semantics { contentDescription = "Breathe with him for $minutes minutes. Turn the crown for longer or shorter" }, Alignment.Center) {
        if (t == null) Text("$minutes min", Modifier.align(Alignment.TopCenter).padding(top = 22.dp), color = hue, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Canvas(Modifier.fillMaxSize()) { if (t != null) { val w = 3.dp.toPx(); drawArc(hue.copy(alpha = 0.7f), -90f, 360f * left(t, minutes), false, topLeft = androidx.compose.ui.geometry.Offset(w, w), size = androidx.compose.ui.geometry.Size(size.width - 2 * w, size.height - 2 * w), style = Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round)) }
            val r = size.minDimension / 2 * (0.42f + 0.30f * full); drawCircle(Brush.radialGradient(listOf(hue.copy(alpha = 0.16f + 0.3f * full), Color.Transparent), radius = r), r); for (i in 0..2) drawCircle(hue.copy(alpha = (0.75f - i * 0.24f) * (0.4f + 0.6f * full)), r * (1f - i * 0.11f * full), style = Stroke((2.5f - i * 0.6f).dp.toPx())) }
        BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { val s = 0.9f + 0.2f * full; scaleX = s; scaleY = s }, Alignment.Center) { AlfieFace(me.look, if (t == null) Mood.Calm else Mood.Sleepy, Modifier.size(minOf(maxWidth, maxHeight) * 0.36f), style = me.style) }
        Text(if (t == null) (if (done) "Nice. Again?" else "Tap, then close your eyes") else if (into) "Breathe in" else "Let it go", Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp).widthIn(max = 120.dp), fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center) } }
private val LENGTHS = listOf(1, 3, 5, 10)
/** The part of [minutes] still to go after [t] seconds, for the ring round the edge. */
internal fun left(t: Double, minutes: Int) = (1 - t / (minutes * 60)).toFloat().coerceIn(0f, 1f)

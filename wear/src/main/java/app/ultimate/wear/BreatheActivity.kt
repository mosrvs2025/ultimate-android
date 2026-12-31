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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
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
import kotlinx.coroutines.delay

/** Six slow breaths a minute with Alfie. The taps grow while you breathe in and stop while you let go, so it works with your eyes closed. No phone needed, nothing measured. */
class BreatheActivity : ComponentActivity() {
    private var from by mutableStateOf<Long?>(null)
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); val vib = getSystemService(Vibrator::class.java)
        fun tap(ms: Long, hard: Int) { runCatching { vib?.vibrate(VibrationEffect.createOneShot(ms, hard)) } }
        setContent { var t by remember { mutableDoubleStateOf(0.0) }; var done by remember { mutableStateOf(false) }
            LaunchedEffect(from) { val f = from; if (f == null) { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); return@LaunchedEffect }; window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); done = false
                while (true) { withFrameNanos { }; t = (SystemClock.elapsedRealtime() - f) / 1000.0; if (t >= LONG) { done = true; from = null; tap(300, 120) } } }
            LaunchedEffect(from) { val f = from ?: return@LaunchedEffect; while (true) { val now = (SystemClock.elapsedRealtime() - f) / 1000.0 % Breath.S; if (now < Breath.IN) { tap(26, (35 + 130 * Breath.full(now)).toInt()); delay(400) } else delay(((Breath.S - now) * 1000).toLong().coerceAtLeast(10)) } }
            WatchPage(0.8f, rings = false) { BreatheFace(if (from == null) null else t, done) { from = if (from == null) SystemClock.elapsedRealtime() else null } } } }
    /** It would go on tapping under other pages. */
    override fun onStop() { from = null; super.onStop() }
    companion object { /** Three minutes. */ const val LONG = 180.0 }
}

/** [t] seconds into it, or null while it waits. */
@Composable
internal fun BreatheFace(t: Double?, done: Boolean, onTap: () -> Unit) { val me by Alfie.me.collectAsState(); val full = if (t == null) 0.25f else Breath.full(t).toFloat(); val into = t != null && t % Breath.S < Breath.IN; val hue = Color(0xFF8FB8FF)
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = if (t == null) "Start" else "Stop", onClick = onTap).semantics { contentDescription = "Breathe with him for three minutes" }, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { val r = size.minDimension / 2 * (0.42f + 0.30f * full); drawCircle(Brush.radialGradient(listOf(hue.copy(alpha = 0.16f + 0.3f * full), Color.Transparent), radius = r), r); for (i in 0..2) drawCircle(hue.copy(alpha = (0.75f - i * 0.24f) * (0.4f + 0.6f * full)), r * (1f - i * 0.11f * full), style = Stroke((2.5f - i * 0.6f).dp.toPx())) }
        BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { val s = 0.9f + 0.2f * full; scaleX = s; scaleY = s }, Alignment.Center) { AlfieFace(me.look, if (t == null) Mood.Calm else Mood.Sleepy, Modifier.size(minOf(maxWidth, maxHeight) * 0.36f), style = me.style) }
        Text(if (t == null) (if (done) "Nice. Again?" else "Tap, then close your eyes") else if (into) "Breathe in" else "Let it go", Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp).widthIn(max = 120.dp), fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center) } }

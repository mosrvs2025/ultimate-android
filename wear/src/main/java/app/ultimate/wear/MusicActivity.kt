package app.ultimate.wear

import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import app.ultimate.air.NowWire
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay

/** What your phone plays: turn the edge for louder, tap to pause. */
class MusicActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); val link = PhoneLink(this)
        setContent { var asked by remember { mutableIntStateOf(0) }; val now = rememberNow(link, asked); val sky = remember { WatchSky() }; WatchPage(0.55f, sky) { MusicFace(now, sky) { b -> link.send("button:$b"); asked++ } } }
    }
}

@Composable
internal fun MusicFace(now: NowWire.Now?, sky: WatchSky, press: (String) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
    val half = minOf(maxWidth, maxHeight).value / 2f; val u = LocalDensity.current.density; val view = LocalView.current; val crown = remember { FocusRequester() }; LaunchedEffect(Unit) { runCatching { crown.requestFocus() } }
    // Shown at once, then the phone's own answer takes over.
    var guess by remember { mutableStateOf<Float?>(null) }; var paused by remember { mutableStateOf<Boolean?>(null) }; var wound by remember { mutableFloatStateOf(0f) }; var loud by remember { mutableIntStateOf(0) }
    LaunchedEffect(now) { guess = null; paused = null }
    LaunchedEffect(loud) { if (loud > 0) delay(1_200); loud = 0 }
    val playing = paused?.not() ?: (now?.playing == true); val level by animateFloatAsState(guess ?: now?.level ?: 0f, spring(0.8f, 300f), label = "level")
    fun turn(up: Boolean) { guess = ((guess ?: now?.level ?: 0f) + (if (up) 1f else -1f) / (now?.most ?: 15).coerceAtLeast(1)).coerceIn(0f, 1f); loud++; view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); press(if (up) "volume_up" else "volume_down") }
    Box(Modifier.fillMaxSize().onRotaryScrollEvent { e -> wound += e.verticalScrollPixels / (40f * u); val by = wound.toInt(); if (by != 0) { wound -= by; turn(by > 0) }; true }.focusRequester(crown).focusable())
    Canvas(Modifier.fillMaxSize()) { val w = 7f * u; val inset = w; val box = Size(size.width - inset * 2, size.height - inset * 2)
        drawArc(Color.White.copy(alpha = 0.12f), 130f, 280f, false, Offset(inset, inset), box, style = Stroke(w, cap = StrokeCap.Round))
        if (level > 0.005f) drawArc(Brush.sweepGradient(listOf(Color(0xFFFF7AB8), Violet, Teal, Color(0xFFFF7AB8))), 130f, 280f * level, false, Offset(inset, inset), box, style = Stroke(w, cap = StrokeCap.Round)) }
    Column(Modifier.width((half * 1.5f).dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Bars that dance while it plays. They are for fun: the watch doesn't hear the music.
        Canvas(Modifier.size(44.dp, 18.dp)) { for (i in 0 until 7) { val h = if (!playing) 0.12f else 0.3f + 0.7f * (0.5f + 0.5f * sin(sky.clock * (3.1f + i * 0.7f) + i * 1.9f)); val x = size.width * (i + 0.5f) / 7; drawLine(Color(0xFFFF9CCB), Offset(x, size.height / 2 * (1 - h) + 1), Offset(x, size.height / 2 * (1 + h) - 1), 3f * u, StrokeCap.Round) } }
        Text(if (now == null) "Asking your phone…" else now.title.ifBlank { if (now.playing) "Playing" else "Nothing is playing" }, Modifier.basicMarquee(iterations = 2), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, textAlign = TextAlign.Center)
        if (loud > 0) Text("Volume ${((guess ?: now?.level ?: 0f) * 100).toInt()}%", fontSize = 13.sp, color = Teal) else Text(now?.artist.orEmpty(), fontSize = 13.sp, maxLines = 1, color = Color(0xFFB8C4E0))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Key(44, "Previous", { press("previous") }) { s -> skip(-1f, s) }
            Key(64, if (playing) "Pause" else "Play", { paused = playing; press("playpause") }, lit = true) { s -> if (playing) { for (x in listOf(-0.28f, 0.28f)) drawLine(Color.White, center + Offset(x * s, -0.42f * s), center + Offset(x * s, 0.42f * s), 0.26f * s, StrokeCap.Round) } else tri(center + Offset(0.08f * s, 0f), 0.5f * s, 1f) }
            Key(44, "Next", { press("next") }) { s -> skip(1f, s) }
        }
        Text(if (now?.able == false) "Turn on Watch controls the phone, in Watch on your phone" else "Turn the edge for volume", fontSize = 11.sp, lineHeight = 13.sp, textAlign = TextAlign.Center, color = if (now?.able == false) Color(0xFFFFC46B) else Color(0xFF8E9BBB))
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.tri(c: Offset, s: Float, way: Float) { val p = Path().apply { moveTo(c.x - s * 0.7f * way, c.y - s * 0.85f); lineTo(c.x + s * 0.85f * way, c.y); lineTo(c.x - s * 0.7f * way, c.y + s * 0.85f); close() }; drawPath(p, Color.White); drawPath(p, Color.White, style = Stroke(s * 0.25f, join = StrokeJoin.Round)) }
private fun androidx.compose.ui.graphics.drawscope.DrawScope.skip(way: Float, s: Float) { tri(center - Offset(way * 0.1f * s, 0f), 0.42f * s, way); drawLine(Color.White, center + Offset(way * 0.42f * s, -0.36f * s), center + Offset(way * 0.42f * s, 0.36f * s), 0.14f * s, StrokeCap.Round) }

/** A round glass key with a drawn sign. */
@Composable
private fun Key(size: Int, label: String, onClick: () -> Unit, lit: Boolean = false, sign: androidx.compose.ui.graphics.drawscope.DrawScope.(Float) -> Unit) {
    val view = LocalView.current
    Canvas(Modifier.size(size.dp).clip(CircleShape).clickable(onClickLabel = label) { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); onClick() }.semantics { contentDescription = label }) {
        drawCircle(if (lit) Brush.linearGradient(listOf(Color(0xFFD9488F), Color(0xFF6A4BD8))) else Brush.linearGradient(listOf(Color(0xB3263358), Color(0xB31C2744)))); drawCircle(Color.White.copy(alpha = 0.22f), style = Stroke(1.2.dp.toPx())); sign(this.size.minDimension * 0.5f) }
}

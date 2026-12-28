package app.ultimate.wear

import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material.Text
import app.ultimate.air.TapeWire
import app.ultimate.air.TapeWire.Is
import app.ultimate.air.TapeWire.Tape
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

/** Your phone's recorder from your wrist: start it, mark a moment without touching the phone, stop. The phone shows that it listens. */
class TapeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); val link = PhoneLink(this)
        setContent {
            val owner = LocalLifecycleOwner.current; var tape by remember { mutableStateOf<Tape?>(null) }; val sky = remember { WatchSky() }
            DisposableEffect(Unit) { val stop = link.listen { t -> TapeWire.read(t)?.let { n ->
                if (n.marks > (tape?.marks ?: n.marks)) getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(40, 200)); tape = n } }; onDispose { stop() } }
            // Often while it listens, so the ring follows your voice; seldom otherwise.
            LaunchedEffect(Unit) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { link.send(TapeWire.ASK); delay(if (tape?.at == Is.On) 400 else 1_200) } } }
            WatchPage(0.5f, sky) { TapeFace(tape, sky) { link.send(it) } }
        }
    }
}

@Composable
internal fun TapeFace(tape: Tape?, sky: WatchSky, say: (String) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
    val half = minOf(maxWidth, maxHeight).value / 2f; val on = tape?.at == Is.On; val going = on || tape?.at == Is.Paused; val blocked = tape?.able == false
    val loud by animateFloatAsState(if (on) (tape?.level ?: 0) / 100f else 0f, spring(0.7f, 260f), label = "loud")
    // A ring that moves with what the phone hears.
    if (going) Canvas(Modifier.fillMaxSize()) { val r = size.minDimension / 2; for (i in 0 until 72) { val a = i / 72f * 2 * PI.toFloat() - PI.toFloat() / 2; val h = 0.03f + loud * 0.13f * (0.45f + 0.55f * sin(sky.clock * 5.2f + i * 1.7f).let { it * it })
        val d = Offset(cos(a), sin(a)); drawLine(Color(0xFFFF6B7A).copy(alpha = 0.35f + 0.6f * loud), center + d * (r * 0.965f), center + d * (r * (0.965f - h)), r * 0.028f, StrokeCap.Round) } }
    Column(Modifier.width((half * 1.45f).dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        when {
            tape == null -> Text("Asking your phone…", fontSize = 16.sp, textAlign = TextAlign.Center)
            going -> {
                Text(TapeWire.clock(tape.ms), fontSize = 34.sp, fontWeight = FontWeight.Light, maxLines = 1)
                Text(if (tape.at == Is.Paused) "Paused on your phone" else if (tape.marks == 0) "Your phone is recording" else "${tape.marks} mark${if (tape.marks == 1) "" else "s"}", fontSize = 13.sp, color = Color(0xFFFFB3BB), textAlign = TextAlign.Center)
                if (!blocked) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RoundKey(62, "Mark this moment", Color(0xFFFFC46B), { say(TapeWire.MARK) }) { s -> val p = androidx.compose.ui.graphics.Path().apply { moveTo(center.x - s * .4f, center.y - s * .6f); lineTo(center.x + s * .4f, center.y - s * .6f); lineTo(center.x + s * .4f, center.y + s * .62f); lineTo(center.x, center.y + s * .25f); lineTo(center.x - s * .4f, center.y + s * .62f); close() }; drawPath(p, Color.White) }
                    RoundKey(52, "Stop and save", Color(0xFFFF6B7A), { say(TapeWire.STOP) }) { s -> drawRoundRect(Color.White, center - Offset(s * .42f, s * .42f), Size(s * .84f, s * .84f), CornerRadius(s * .16f)) }
                }
                if (!blocked) Text("Mark · Stop", fontSize = 12.sp, color = Color(0xFF9FB0CC))
            }
            // Ready for "did you see that?": one press, without taking the phone out of what it shows.
            tape.at == Is.Rewind -> {
                Text("Rewind", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                Text(if (tape.marks > 0) "Saved ${tape.marks}. It goes on" else "Your phone's last ${TapeWire.clock(tape.ms)}", fontSize = 13.sp, color = Color(0xFFFFB3BB), textAlign = TextAlign.Center)
                if (!blocked) RoundKey(72, "Save what just happened on your phone", Color(0xFFFF6B7A), { say(TapeWire.KEEP) }) { s -> drawArc(Color.White, -60f, 300f, false, center - Offset(s * .5f, s * .5f), Size(s, s), style = Stroke(s * .14f, cap = StrokeCap.Round))
                    drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(center.x + s * .02f, center.y - s * .74f); lineTo(center.x + s * .02f, center.y - s * .24f); lineTo(center.x - s * .32f, center.y - s * .49f); close() }, Color.White) }
                if (!blocked) Text("Save it", fontSize = 13.sp, color = Color(0xFF9FB0CC))
            }
            tape.at == Is.Saving -> Text("Saving…", fontSize = 18.sp)
            tape.at == Is.TapPhone -> Text("Your phone asks first. Tap its notification.", fontSize = 15.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
            else -> {
                Text(if (tape.saved.isNotBlank()) "Saved" else "Recorder", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                if (tape.saved.isNotBlank()) Text(tape.saved, fontSize = 12.sp, maxLines = 1, color = Color(0xFFB8C4E0))
                if (!blocked) RoundKey(66, "Record on your phone", Color(0xFFFF6B7A), { say(TapeWire.GO) }) { s -> drawCircle(Color.White, s * .38f) }
                if (!blocked) Text("Your phone lights up and records", fontSize = 12.sp, lineHeight = 14.sp, color = Color(0xFF9FB0CC), textAlign = TextAlign.Center)
            }
        }
        if (blocked) Text("Turn on Watch controls the phone, in Watch on your phone", fontSize = 12.sp, lineHeight = 14.sp, textAlign = TextAlign.Center, color = Color(0xFFFFC46B))
    }
}

@Composable
private fun RoundKey(size: Int, label: String, hue: Color, onClick: () -> Unit, sign: DrawScope.(Float) -> Unit) {
    val view = LocalView.current
    Box(Modifier.size(size.dp).clip(CircleShape).clickable(onClickLabel = label) { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); onClick() }.semantics { contentDescription = label }) {
        Canvas(Modifier.fillMaxSize()) { drawCircle(Brush.linearGradient(listOf(hue, hue.copy(red = hue.red * 0.55f, green = hue.green * 0.45f, blue = hue.blue * 0.75f)))); drawCircle(Color.White.copy(alpha = 0.25f), style = Stroke(1.2.dp.toPx())); sign(this.size.minDimension * 0.5f) }
    }
}

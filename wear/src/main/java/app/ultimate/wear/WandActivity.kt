package app.ultimate.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material.Text
import app.ultimate.air.SpellBook
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

/** Learning the wand by doing it: it shows the next move, feels yours, and says what it did. */
class WandActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); val link = PhoneLink(this); if (!WandService.on(this)) WandService.set(this, true) else WandService.start(this)
        setContent {
            var book by remember { mutableStateOf<SpellBook.Book?>(null) }; var list by remember { mutableStateOf(false) }; val state by WandService.state.collectAsState(); val opened = remember { System.currentTimeMillis() }; val sky = remember { WatchSky() }; val view = LocalView.current
            DisposableEffect(Unit) { view.keepScreenOn = true; val stop = link.listen { t -> SpellBook.read(t)?.let { book = it } }; onDispose { stop(); view.keepScreenOn = false } }
            LaunchedEffect(Unit) { while (book == null) { link.send(SpellBook.ASK); delay(3_000) } }
            // What it did stays long enough to read, then the first step again.
            var shown by remember { mutableStateOf<WandService.Shown?>(null) }; LaunchedEffect(state) { shown = state?.takeIf { it.at >= opened }; sky.wake(); if (shown?.step != WandService.Step.Awake) { delay(3_500); shown = null; sky.wake() } }
            androidx.activity.compose.BackHandler(list) { list = false }
            WatchPage(0.6f, sky) { if (list) SpellList(book, sky) else WandCoach(shown, book, sky, { list = true }, { WandService.set(this@WandActivity, false); finish() }) }
        }
    }
}

@Composable
internal fun WandCoach(shown: WandService.Shown?, book: SpellBook.Book?, sky: WatchSky, onSpells: () -> Unit, onOff: () -> Unit) = Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    val step = shown?.step; val cast = shown?.spell
    Canvas(Modifier.size(104.dp, 70.dp)) { if (step == WandService.Step.Awake) spell(DEMO[((sky.clock / 1.6f).toInt()) % DEMO.size], sky.clock) else if (cast != null) spell(cast, sky.clock) else twist(sky.clock) }
    val does = cast?.let { book?.does(it.key) }
    Text(when { step == WandService.Step.Awake -> "Now cast!"; cast != null -> does ?: cast.label; step == WandService.Step.Trouble -> "Hold on"; else -> "Wake it up" }, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = if (cast != null || step == WandService.Step.Awake) Teal else Color.White)
    Text(when { step == WandService.Step.Awake -> "Flick, circle, twist or push. Then hold still."; cast != null -> if (does != null) "You did: ${cast.label.lowercase()}" else "Sent to your phone"; step == WandService.Step.Trouble -> shown!!.text; step == WandService.Step.Faded -> "Too slow, or I didn't know that move. Twist again."
        book?.able == false -> "First turn on Watch controls the phone, in Watch on your phone"; else -> "Twist your wrist fast: there, back, there. You'll feel two taps." }, fontSize = 13.sp, lineHeight = 15.sp, minLines = 3, maxLines = 3, textAlign = TextAlign.Center, color = if (book?.able == false && step == null) Color(0xFFFFC46B) else Color(0xFFD3DDF5))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Spells", Color(0xE64A3AA8), onSpells); Pill("Turn off", Color(0xB3263358), onOff) }
}

@Composable internal fun Pill(text: String, back: Color, onClick: () -> Unit) = Text(text, Modifier.clip(RoundedCornerShape(50)).background(back).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), fontSize = 14.sp, fontWeight = FontWeight.Medium)

/** Every spell with its move and what it does on your phone. */
@Composable
internal fun SpellList(book: SpellBook.Book?, sky: WatchSky) = ScalingLazyColumn(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
    item { Text("Your spells", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
    items(Wand.Spell.entries.toList()) { s -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0x8C1C2744)).padding(10.dp, 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Canvas(Modifier.size(56.dp, 38.dp)) { spell(s, sky.clock) }; Column { Text(book?.does(s.key) ?: s.label, fontSize = 15.sp, fontWeight = FontWeight.Medium); if (book != null) Text(s.label, fontSize = 12.sp, color = Color(0xFFB8C4E0)) } } }
    item { Text("Change what they do on your phone: Watch, Magic wand.", Modifier.padding(12.dp, 4.dp), fontSize = 12.sp, textAlign = TextAlign.Center, color = Color(0xFFB8C4E0)) }
}

private val DEMO = listOf(Wand.Spell.Right, Wand.Spell.CircleRight, Wand.Spell.Cast, Wand.Spell.Up)

private fun DrawScope.watch(c: Offset, k: Float) { drawCircle(Color(0xFF0A1024), 9f * k, c); drawCircle(Teal, 9f * k, c, style = Stroke(2.6f * k)) }
private fun DrawScope.arrowHead(at: Offset, way: Float, k: Float, ink: Color) { for (s in listOf(-1, 1)) { val a = way + PI.toFloat() + s * 0.6f; drawLine(ink, at, at + Offset(cos(a), sin(a)) * (9f * k), 3f * k, StrokeCap.Round) } }
/** An arc round the watch with an arrow: which way the wrist turns. */
private fun DrawScope.turn(c: Offset, from: Float, sweep: Float, k: Float, ink: Color) { val r = 24f * k; drawArc(ink, from, sweep, false, c - Offset(r, r), Size(r * 2, r * 2), style = Stroke(3f * k, cap = StrokeCap.Round)); val a = Math.toRadians((from + sweep).toDouble()).toFloat(); arrowHead(c + Offset(cos(a), sin(a)) * r, a + (if (sweep > 0) 1 else -1) * (PI / 2).toFloat(), k, ink) }

/** There, back, there, with a dot for each. */
private fun DrawScope.twist(clock: Float) { val k = size.height / 70f; val c = Offset(size.width / 2, 34f * k); val q = clock % 2.4f; val n = (q / 0.4f).toInt(); val turning = n < 3; val part = ((q % 0.4f) / 0.4f)
    if (turning) turn(c, if (n % 2 == 0) -150f else -30f, (if (n % 2 == 0) 120f else -120f) * (0.25f + 0.75f * part), k, Color(0xFFC58BFF)); watch(c, k)
    val tilt = if (!turning) 0f else (if (n % 2 == 0) 1 else -1) * sin(part * PI.toFloat()); drawLine(Color.White, c, c + Offset(sin(tilt), -cos(tilt)) * (6f * k), 2f * k, StrokeCap.Round)
    for (i in 0..2) drawCircle(if (!turning || i <= n) Teal else Color(0x44FFFFFF), 3f * k, Offset(size.width / 2 + (i - 1) * 12f * k, 65f * k)) }

private fun DrawScope.spell(s: Wand.Spell, clock: Float) { val k = size.height / 70f; val c = Offset(size.width / 2, size.height / 2); val z = (clock % 1.6f) / 1.6f; val out = if (z < 0.3f) z / 0.3f else (1 - (z - 0.3f) / 0.4f).coerceAtLeast(0f); val ink = Color(0xFFC58BFF)
    fun flick(dx: Float, dy: Float) { val at = c + Offset(dx, dy) * (16f * k * out); val end = c + Offset(dx, dy) * (32f * k); drawLine(ink.copy(alpha = 0.7f), c + Offset(dx, dy) * (12f * k), end, 3f * k, StrokeCap.Round); arrowHead(end, kotlin.math.atan2(dy, dx), k, ink); watch(at, k) }
    when (s) { Wand.Spell.Left -> flick(-1f, 0f); Wand.Spell.Right -> flick(1f, 0f); Wand.Spell.Up -> flick(0f, -1f); Wand.Spell.Down -> flick(0f, 1f)
        Wand.Spell.CircleRight, Wand.Spell.CircleLeft -> { val w = if (s == Wand.Spell.CircleRight) 1 else -1; turn(c, -90f, 300f * w, k, ink); val a = -PI.toFloat() / 2 + w * z * 2 * PI.toFloat(); watch(c + Offset(cos(a), sin(a)) * (24f * k), k * 0.75f) }
        Wand.Spell.TurnRight, Wand.Spell.TurnLeft -> { val w = if (s == Wand.Spell.TurnRight) 1 else -1; turn(c, -90f - w * 60f, 120f * w, k, ink); watch(c, k); val a = w * out; drawLine(Color.White, c, c + Offset(sin(a), -cos(a)) * (6f * k), 2f * k, StrokeCap.Round) }
        // Toward you: it grows, as a hand does that comes at you.
        Wand.Spell.Cast -> { for (i in 0..2) { val g = (z + i / 3f) % 1f; drawCircle(ink, (10f + 22f * g) * k, c, 1 - g, Stroke(2.4f * k)) }; watch(c, k * (0.8f + 0.5f * out)) } } }

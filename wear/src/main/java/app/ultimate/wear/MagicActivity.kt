package app.ultimate.wear

import android.content.Intent
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.launch

/** The things you do with your hand, one to a page, each showing how it goes. */
internal enum class Trick(val label: String, val hint: String, /** Once it is on: what to do now. */ val now: String = hint) {
    Wave("Wave at Alfie", "Wave, and he waves back on your phone", "Lift your arm and wave. Watch your phone."), Wand("Magic wand", "Wake it with a twist, then cast a spell"), Taps("Finger taps", "Tap one finger twice, on a table", "Hand on a table. Tap one finger twice."),
    Flick("Flicks", "Flick, twist or shake while this is open", "Flick your wrist left or right, now"), Point("Air pointer", "Point your arm to move a cursor"),
}

class MagicActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); val link = PhoneLink(this); TapsService.load(this)
        setContent {
            WristEngine(link, hears = false); val sky = remember { WatchSky() }
            var wave by remember { mutableStateOf(WaveService.on(this)) }; var wand by remember { mutableStateOf(WandService.on(this)) }; var taps by remember { mutableStateOf(TapsService.on(this)) }; val flicks by Wrist.flicks.collectAsState()
            val waved by WaveService.seen.collectAsState(); val spell by WandService.state.collectAsState(); val tapped by TapsService.state.collectAsState(); val known by TapsService.model.collectAsState(); val felt by Wrist.last.collectAsState(); var since by remember { mutableLongStateOf(System.currentTimeMillis()) }
            fun state(t: Trick) = when (t) { Trick.Wave -> wave; Trick.Wand -> wand; Trick.Taps -> if (known == null) null else taps; Trick.Flick -> flicks; Trick.Point -> null }
            // Try it right here: what it felt takes the place of the hint.
            fun news(t: Trick) = when (t) { Trick.Wave -> if (wave && waved > since) "He saw you!" else null; Trick.Wand -> if (wand) spell?.text else null; Trick.Taps -> if (taps) tapped else null; Trick.Flick -> felt?.takeIf { flicks && it.second > since }?.first; Trick.Point -> null }
            androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { wand = WandService.on(this@MagicActivity); onPauseOrDispose { } }
            WatchPage(0.6f, sky) { MagicPages(sky, ::state, ::news) { t -> since = System.currentTimeMillis(); when (t) {
                Trick.Wave -> { wave = !wave; WaveService.set(this@MagicActivity, wave) }; Trick.Wand -> startActivity(Intent(this@MagicActivity, WandActivity::class.java))
                Trick.Taps -> if (known == null) startActivity(Intent(this@MagicActivity, TapsActivity::class.java)) else { taps = !taps; TapsService.set(this@MagicActivity, taps) }
                Trick.Flick -> Wrist.flicks.value = !flicks; Trick.Point -> startActivity(Intent(this@MagicActivity, WaveActivity::class.java)) } } }
        }
    }
}

@Composable
internal fun MagicPages(sky: WatchSky, state: (Trick) -> Boolean?, news: (Trick) -> String?, first: Int = 0, onTap: (Trick) -> Unit) {
    val pages = rememberPagerState(first) { Trick.entries.size }; val scope = rememberCoroutineScope(); val view = LocalView.current; val u = LocalDensity.current.density; val crown = remember { FocusRequester() }; var wound by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { runCatching { crown.requestFocus() } }; LaunchedEffect(pages.currentPage) { sky.wake() }
    Box(Modifier.fillMaxSize().onRotaryScrollEvent { e -> wound += e.verticalScrollPixels / (56f * u); val by = wound.toInt(); if (by != 0) { wound -= by; view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); val to = (pages.targetPage + if (by > 0) 1 else -1).coerceIn(0, Trick.entries.size - 1); scope.launch { pages.animateScrollToPage(to) } }; true }.focusRequester(crown).focusable()) {
        VerticalPager(pages, Modifier.fillMaxSize()) { i -> val t = Trick.entries[i]; val on = state(t); val said = news(t)
            Column(Modifier.fillMaxSize().padding(horizontal = 26.dp), Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                Canvas(Modifier.size(96.dp, 72.dp)) { show(t, sky.clock) }
                Text(t.label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(said ?: if (on == true) t.now else t.hint, fontSize = 12.sp, lineHeight = 14.sp, maxLines = 2, minLines = 2, textAlign = TextAlign.Center, color = if (said != null) Teal else Color(0xFFB8C4E0))
                val back by animateColorAsState(if (on == true) Color(0xE61C8F9C) else Color(0xB3263358), label = "pill")
                Text(when (on) { null -> if (t == Trick.Taps) "Teach it" else "Open"; true -> if (t == Trick.Wand) "Practice" else "On"; false -> "Turn on" }, Modifier.padding(top = 4.dp).clip(RoundedCornerShape(50)).background(back).clickable { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); sky.wake(); onTap(t) }.semantics { role = if (on == null) Role.Button else Role.Switch; if (on != null) stateDescription = if (on) "On" else "Off" }.padding(horizontal = 26.dp, vertical = 11.dp), fontSize = 15.sp, fontWeight = FontWeight.Medium)
            } }
        // Where you are, on the right edge.
        Canvas(Modifier.fillMaxSize()) { val n = Trick.entries.size; val r = size.minDimension / 2 - 8f * u; for (k in 0 until n) { val a = (k - (n - 1) / 2f) * 0.095f; val near = 1 - abs(k - (pages.currentPage + pages.currentPageOffsetFraction)).coerceAtMost(1f); drawCircle(Color.White.copy(alpha = 0.3f + 0.7f * near), (2.4f + 1.4f * near) * u, center + Offset(cos(a), sin(a)) * r) } }
    }
}

/** How each one goes, over and over while the page is awake: an arm, the watch on it, and what comes of it. */
private fun DrawScope.show(t: Trick, clock: Float) {
    val k = size.height / 72f; fun at(x: Float, y: Float) = Offset(x * k * 1f, y * k)
    val skin = Color(0xFFE7ECFF); val dim = skin.copy(alpha = 0.45f)
    fun arm(from: Offset, to: Offset) { drawLine(dim, from, to, 11f * k, StrokeCap.Round) }
    fun watch(c: Offset) { drawCircle(Color(0xFF0A1024), 8.5f * k, c); drawCircle(Teal, 8.5f * k, c, style = Stroke(2.4f * k)) }
    when (t) {
        Trick.Wave -> { val a = (-PI / 2 + 0.55 * sin(clock * 5.2)).toFloat(); val elbow = at(48f, 68f); val hand = elbow + Offset(cos(a), sin(a)) * (50f * k); arm(elbow, hand); val w = elbow + (hand - elbow) * 0.6f; watch(w)
            for (f in -2..2) { val b = a + f * 0.24f; drawLine(skin, hand, hand + Offset(cos(b), sin(b)) * (12f * k), 3.4f * k, StrokeCap.Round) } }
        Trick.Wand -> { val p = clock * 2.4f; val c = at(52f, 32f); val tip = c + Offset(cos(p), sin(p)) * (24f * k); val hand = at(34f, 62f) + Offset(cos(p), sin(p)) * (5f * k); arm(at(6f, 74f), hand); watch(hand)
            drawLine(skin, hand, tip, 3f * k, StrokeCap.Round); for (j in 1..14) { val q = p - j * 0.17f; drawCircle(if (j % 3 == 0) Color.White else Color(0xFFC58BFF), (4.2f - j * 0.24f) * k, c + Offset(cos(q), sin(q)) * (24f * k), 1f - j / 15f) }; drawCircle(Brush.radialGradient(listOf(Color(0xFFE9CCFF), Color.Transparent), tip, 11f * k), 11f * k, tip) }
        Trick.Taps -> { val q = clock % 1.9f; fun dip(at: Float) = (1 - abs(q - at) / 0.13f).coerceAtLeast(0f)
            val down = maxOf(dip(0.5f), dip(0.85f)); val palm = at(38f, 40f); arm(at(2f, 44f), palm); watch(at(16f, 43f)); drawLine(Color.White.copy(alpha = 0.25f), at(4f, 62f), at(94f, 62f), 2f * k, StrokeCap.Round)
            for (f in 0..3) { val hit = f == 1; val end = at(66f + f * 5f - f * f * 1.5f, if (hit) 44f + 15f * down else 52f - f * 3f); drawLine(if (hit) Color(0xFFFFC46B) else dim, palm, end, 5f * k, StrokeCap.Round); if (hit) for (s in listOf(0.5f, 0.85f)) { val g = (q - s) / 0.45f; if (g in 0f..1f) drawCircle(Color(0xFFFFC46B), (4f + 20f * g) * k, at(69.5f, 61f), 1 - g, Stroke(2f * k)) } } }
        Trick.Flick -> { val q = clock % 2.6f; val way = if (q < 1.3f) 1f else -1f; val z = (q % 1.3f) / 1.3f; val x = if (z < 0.18f) z / 0.18f else (1 - (z - 0.18f) / 0.4f).coerceAtLeast(0f); val c = at(48f + way * 22f * x, 36f); arm(at(48f, 76f), c + Offset(0f, 4f * k)); watch(c)
            if (z < 0.6f) for (j in 0..2) drawLine(Color(0xFF7DB8FF).copy(alpha = (1 - z / 0.6f) * 0.8f), c + Offset(-way * (14f + j * 3f) * k, (j - 1) * 7f * k), c + Offset(-way * (26f + j * 3f) * k, (j - 1) * 7f * k), 2.4f * k, StrokeCap.Round) }
        Trick.Point -> { val a = sin(clock * 1.3f); val b = sin(clock * 2.1f + 1f); val hand = at(26f + a * 3f, 46f + b * 4f); arm(at(0f, 66f), hand); watch(hand - Offset(8f, -6f) * k); drawRoundRect(Color.White.copy(alpha = 0.35f), at(54f, 8f), androidx.compose.ui.geometry.Size(34f * k, 56f * k), androidx.compose.ui.geometry.CornerRadius(6f * k), style = Stroke(2f * k))
            val dot = at(71f + a * 11f, 36f + b * 19f); drawLine(Teal.copy(alpha = 0.35f), hand, dot, 1.6f * k); drawCircle(Brush.radialGradient(listOf(Teal, Color.Transparent), dot, 9f * k), 9f * k, dot); drawCircle(Color.White, 3f * k, dot) }
    }
}

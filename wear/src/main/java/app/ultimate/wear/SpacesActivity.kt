package app.ultimate.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import app.ultimate.air.SpaceWire
import app.ultimate.air.WristSpaces
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The phone's home screens, as it last told. */
internal object Homes { val now = MutableStateFlow<WristSpaces?>(null); fun fromPhone(text: String) { SpaceWire.read(text)?.let { now.value = it } } }

/** Turn the crown to one of your phone's spaces, tap, and the phone is in it. */
class SpacesActivity : ComponentActivity() {
    private val link by lazy { PhoneLink(this) }
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { val s by Homes.now.collectAsState(); WatchPage(0.6f) { SpacesFace(s) { link.send(SpaceWire.go(it)) } } } }
    override fun onStart() { super.onStart(); Homes.now.value = null; link.send(SpaceWire.ASK) }
}

@Composable
internal fun SpacesFace(s: WristSpaces?, onGo: (String) -> Unit) {
    val quiet = Color(0xFFB8C4E0); val all = s?.all.orEmpty()
    if (all.isEmpty()) { Box(Modifier.fillMaxSize(), Alignment.Center) { Text(if (s == null) "Asking your phone…" else "Spread two fingers on your phone's home screen to make a space.", Modifier.padding(28.dp), fontSize = 15.sp, textAlign = TextAlign.Center, color = if (s == null) quiet else Color.White) }; return }
    val here = all.indexOfFirst { it.id == s?.now }.coerceAtLeast(0); var at by remember(s?.now) { mutableIntStateOf(here) }; var rest by remember { mutableFloatStateOf(0f) }
    val i = at.coerceIn(all.indices); val one = all[i]; val hue = Color(one.colour); val turn = remember { Animatable(i.toFloat()) }; LaunchedEffect(i) { turn.animateTo(i.toFloat(), spring(0.7f, 300f)) }
    val crown = remember { FocusRequester() }; LaunchedEffect(Unit) { runCatching { crown.requestFocus() } }; val buzz = LocalHapticFeedback.current
    Box(Modifier.fillMaxSize().onRotaryScrollEvent { e -> rest += e.verticalScrollPixels; if (kotlin.math.abs(rest) > 60f) { val next = (i + if (rest > 0) 1 else -1).coerceIn(all.indices); rest = 0f; if (next != i) { at = next; buzz.performHapticFeedback(HapticFeedbackType.TextHandleMove) } }; true }.focusRequester(crown).focusable()
        .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Step in", enabled = s?.may == true && one.id != s.now) { onGo(one.id) }, Alignment.Center) {
        // Little homes round the edge; the one you turned to is at the top, and bright.
        Canvas(Modifier.fillMaxSize()) { val r = size.minDimension * 0.385f; val h = size.minDimension * 0.15f; val w = h * 0.52f
            all.forEachIndexed { k, x -> val a = (k - turn.value) * (2 * PI / maxOf(all.size, 5)) - PI / 2; val c = Offset(center.x + r * cos(a).toFloat(), center.y + r * sin(a).toFloat()); val f = if (k == i) 1f else 0.62f; val sz = Size(w * (0.7f + 0.3f * f), h * (0.7f + 0.3f * f))
                val tl = Offset(c.x - sz.width / 2, c.y - sz.height / 2); drawRoundRect(Color(x.colour).copy(alpha = if (k == i) 0.75f else 0.28f), tl, sz, CornerRadius(w * 0.24f)); if (x.id == s?.now) drawRoundRect(Color.White, tl, sz, CornerRadius(w * 0.24f), style = Stroke(2.dp.toPx())) } }
        Column(Modifier.padding(horizontal = 44.dp).padding(top = 34.dp).graphicsLayer { alpha = 1f - minOf(1f, kotlin.math.abs(turn.value - i)) * 0.8f }, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
            Text(one.name, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = hue, textAlign = TextAlign.Center, maxLines = 2)
            Text(when { one.id == s?.now -> "Your phone is here"; s?.may == true -> "Tap to step in"; else -> "Turn on Watch controls the phone, on your phone" }, fontSize = 13.sp, color = quiet, textAlign = TextAlign.Center)
        }
    }
}

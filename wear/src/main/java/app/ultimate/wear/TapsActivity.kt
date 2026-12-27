package app.ultimate.wear

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Switch
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.ToggleChip
import app.ultimate.air.Finger
import app.ultimate.air.TapWire

/** Finger taps: while this is open, every knock goes to the phone, which sees the finger that made it. Afterwards it is where you turn them on. */
class TapsActivity : ComponentActivity() {
    private lateinit var link: PhoneLink
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); link = PhoneLink(this); TapsService.load(this)
        setContent { WatchPage(0.35f, rings = false) { Taps(link) } }
    }
    override fun onStart() { super.onStart(); TapsService.teaching = true; link.send(TapWire.OPEN) }
    override fun onStop() { TapsService.teaching = false; link.send(TapWire.CLOSE); super.onStop() }
}

@Composable
private fun Taps(link: PhoneLink) {
    val c = LocalContext.current; var on by remember { mutableStateOf(TapsService.on(c)) }; val model by TapsService.model.collectAsState()
    var felt by remember { mutableIntStateOf(0) }; var saw by remember { mutableStateOf<Finger?>(null) }; var able by remember { mutableStateOf(true) }
    DisposableEffect(Unit) {
        val sense = TapSense(c) { at, x, rate -> link.stream(TapWire.knock(at, x, rate)); saw = null; felt++ }; able = sense.start()
        val stop = link.listen { m -> TapWire.readSaw(m)?.let { saw = it }; if (m == "taps:hello?") link.send(TapWire.OPEN) }
        onDispose { sense.stop(); stop() }
    }
    TapsFace(TapsTalk.title(saw, felt > 0, able), felt, model?.fingers?.size ?: 0, on) { on = it; TapsService.set(c, it) }
}

@Composable
internal fun TapsFace(title: String, felt: Int, known: Int, on: Boolean, onSet: (Boolean) -> Unit) {
    val ring = remember { Animatable(1f) }; LaunchedEffect(felt) { if (felt > 0) { ring.snapTo(0f); ring.animateTo(1f, tween(500)) } }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) { val v = ring.value; if (v < 1f) drawCircle(Teal.copy(alpha = (1 - v) * 0.8f), size.minDimension * (0.15f + 0.33f * v), style = Stroke(size.minDimension * 0.025f * (1 - v) + 1f)) }
        Column(Modifier.fillMaxSize().padding(horizontal = 22.dp), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = Color.White)
            if (known == 0) Text("On your phone: Ultimate+, Watch, Finger taps, Teach", fontSize = 13.sp, textAlign = TextAlign.Center, color = Color.White.copy(alpha = 0.7f))
            else ToggleChip(on, onSet, label = { Text("Finger taps") }, secondaryLabel = { Text(if (on) "Tap a finger twice" else "Knows $known finger${if (known == 1) "" else "s"}") }, toggleControl = { Switch(on) }, modifier = Modifier.fillMaxWidth(), colors = glassToggle())
        }
    }
}

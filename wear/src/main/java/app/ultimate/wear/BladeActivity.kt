package app.ultimate.wear

import android.content.Context
import android.os.Bundle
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import app.ultimate.blades.BladeWire
import kotlinx.coroutines.delay

/** While Beat Blades runs on the phone, the wrist that cuts feels the cut. */
class BladeActivity : ComponentActivity() {
    private val link by lazy { PhoneLink(this) }; private val shaker by lazy { getSystemService(Vibrator::class.java) }; private val prefs by lazy { getSharedPreferences("blade", Context.MODE_PRIVATE) }
    private var right by mutableStateOf(false); private var cut by mutableStateOf<BladeWire.Cut?>(null); private var times by mutableIntStateOf(0); private var stop: (() -> Unit)? = null
    override fun onCreate(b: Bundle?) { super.onCreate(b); window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); right = prefs.getBoolean("right", false)
        setContent { WhileHere { while (true) { link.stream(BladeWire.HERE); delay(if (cut == null) 1_500 else BladeWire.EVERY) } }; WatchPage(0.95f) { BladeFace(right, cut, times) { right = !right; prefs.edit().putBoolean("right", right).apply() } } } }
    override fun onResume() { super.onResume(); stop = link.listen { m -> BladeWire.read(m)?.let { c -> runOnUiThread { if (c.right == right) { times++; runCatching { shaker?.vibrate(if (c.good == 0) VibrationEffect.createWaveform(longArrayOf(0, 40, 50, 40), intArrayOf(0, 120, 0, 120), -1) else VibrationEffect.createOneShot(if (c.good == 2) 26 else 16, if (c.good == 2) 255 else 170)) } }; cut = c } } } }
    override fun onPause() { stop?.invoke(); stop = null; cut = null; super.onPause() }
}

@Composable internal fun BladeFace(right: Boolean, cut: BladeWire.Cut?, times: Int, onSwap: () -> Unit) {
    val glow = remember { androidx.compose.animation.core.Animatable(0f) }; LaunchedEffect(times) { if (times > 0) { glow.snapTo(1f); glow.animateTo(0f, androidx.compose.animation.core.tween(420)) } }; val colour = if (right) Color(0xFF45B8FF) else Color(0xFFFF4D7D)
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = if (right) "I wear it on the left" else "I wear it on the right", onClick = onSwap), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { val g = glow.value; val m = center; val r = size.minDimension; val a = m + Offset(-r * 0.24f, r * 0.24f); val b = m + Offset(r * 0.24f, -r * 0.30f)
            for ((w, x) in listOf(0.16f to 0.10f, 0.09f to 0.22f, 0.05f to 0.7f)) drawLine(colour.copy(alpha = (x * (0.7f + g)).coerceAtMost(1f)), a, b, r * w * (1 + 0.5f * g), StrokeCap.Round); drawLine(Color.White, a, b, r * 0.018f, StrokeCap.Round); drawLine(Color(0xFFB9B3D6), a, a + (a - b) * 0.24f, r * 0.05f, StrokeCap.Round)
            if (g > 0) drawCircle(colour.copy(alpha = g * 0.8f), r * (0.5f - 0.22f * g), m, style = Stroke(r * 0.02f * g)) }
        Text(if (cut != null && cut.combo > 1) "${cut.combo}" else "Blade", Modifier.align(Alignment.TopCenter).padding(top = 22.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text((if (right) "Right hand" else "Left hand") + if (cut == null) "\nPlay Beat Blades\non your phone" else "\nTap to swap", Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp), fontSize = 13.sp, lineHeight = 16.sp, color = Color(0xFFD6CDF2), textAlign = TextAlign.Center) }
}

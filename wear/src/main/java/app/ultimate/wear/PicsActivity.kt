package app.ultimate.wear

import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.delay

/** The pictures of your Living Frame on your wrist. Turn the crown, or tap for the next one. They come from your phone while this is open and aren't kept here. */
class PicsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); setContent { WatchPage { Pics(PhoneLink(this@PicsActivity)) } } }

    companion object {
        /** Must match the phone's WristPic. */
        const val PATH = "/ultimate/pic"; const val ASK = "pics:"
        fun decode(b: ByteArray): Pic? { val nl = b.indexOf('\n'.code.toByte()).takeIf { it in 1..400 } ?: return null; val h = String(b, 0, nl).split('\t'); if (h.size != 3) return null
            return Pic(h[0].toIntOrNull()?.takeIf { it >= 0 } ?: return null, h[1].toIntOrNull()?.takeIf { it >= 0 } ?: return null, h[2], b.copyOfRange(nl + 1, b.size)) }
        /** Round and round, both ways. */
        fun turn(at: Int, by: Int, of: Int) = if (of <= 0) 0 else Math.floorMod(at + by, of)
    }
    class Pic(val at: Int, val of: Int, val words: String, val jpeg: ByteArray)
}

@Composable
private fun Pics(link: PhoneLink) {
    val c = LocalContext.current; val got = remember { mutableStateMapOf<Int, Pair<ImageBitmap, String>>() }; var at by remember { mutableIntStateOf(0) }; var of by remember { mutableStateOf<Int?>(null) }; var lost by remember { mutableStateOf(false) }; var way by remember { mutableIntStateOf(1) }
    DisposableEffect(Unit) { val m = Wearable.getMessageClient(c); val l = MessageClient.OnMessageReceivedListener { e -> if (e.path == PicsActivity.PATH) PicsActivity.decode(e.data)?.let { p -> of = p.of; lost = false
        BitmapFactory.decodeByteArray(p.jpeg, 0, p.jpeg.size)?.let { got[p.at] = it.asImageBitmap() to p.words }; if (got.size > 9) got.keys.filter { k -> minOf(Math.floorMod(k - at, p.of.coerceAtLeast(1)), Math.floorMod(at - k, p.of.coerceAtLeast(1))) > 3 }.forEach { got.remove(it) } } }
        m.addListener(l); onDispose { m.removeListener(l) } }
    // This one first, then the two beside it, so the next turn is there at once.
    LaunchedEffect(at, of) { val n = of; for (i in listOf(at, at + 1, at - 1).map { if (n == null) it else PicsActivity.turn(it, 0, n) }.distinct()) { if (i >= 0 && i !in got && (n == null || n > 0)) link.send(PicsActivity.ASK + i) { ok -> if (!ok) lost = true }; if (n == null) break; delay(120) } }
    PicsFace(got[at], at, of, lost, way) { by -> val n = of ?: 0; if (n > 1) { way = by; at = PicsActivity.turn(at, by, n) } }
}

@Composable
internal fun PicsFace(pic: Pair<ImageBitmap, String>?, at: Int, of: Int?, lost: Boolean, way: Int, turn: (Int) -> Unit) {
    val u = LocalDensity.current.density; val view = LocalView.current; val crown = remember { FocusRequester() }; var wound by remember { mutableFloatStateOf(0f) }; LaunchedEffect(Unit) { runCatching { crown.requestFocus() } }
    fun go(by: Int) { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); turn(by) }
    Box(Modifier.fillMaxSize().onRotaryScrollEvent { e -> wound += e.verticalScrollPixels / (70f * u); val by = wound.toInt(); if (by != 0) { wound -= by; go(if (by > 0) 1 else -1) }; true }.focusRequester(crown).focusable()
        .clickable(remember { MutableInteractionSource() }, null, enabled = (of ?: 0) > 1, onClickLabel = "Next picture") { go(1) }, contentAlignment = Alignment.Center) {
        AnimatedContent(pic, contentAlignment = Alignment.Center, label = "pics", transitionSpec = { (slideInVertically(spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow)) { it * way } + fadeIn(tween(200)) togetherWith slideOutVertically(tween(260)) { -it * way / 2 } + fadeOut(tween(220))).using(SizeTransform(clip = false)) }) { p ->
            if (p == null) Text(when { of == 0 -> "No pictures yet. On your phone, open Living Frame and add some."; lost -> "Your phone isn't in reach"; else -> "Getting your picture\u2026" }, Modifier.padding(horizontal = 34.dp), color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center)
            else Box(Modifier.fillMaxSize()) { Image(p.first, p.second.ifEmpty { "A picture" }, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (p.second.isNotEmpty()) { Canvas(Modifier.fillMaxSize()) { drawRect(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f))) }; Text(p.second, Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp, start = 40.dp, end = 40.dp), color = Color.White, fontSize = 14.sp, textAlign = TextAlign.Center) } } }
        // Where you are among them, along the edge by the crown.
        if (pic != null && of != null && of > 1) Canvas(Modifier.fillMaxSize()) { val w = 4f * u; val i = w * 1.2f; val box = Size(size.width - 2 * i, size.height - 2 * i); drawArc(Color.Black.copy(alpha = 0.35f), -25f, 50f, false, Offset(i, i), box, style = Stroke(w, cap = StrokeCap.Round)); val part = 50f / of; val long = part.coerceAtLeast(6f); drawArc(Color.White, -25f + (50f - long) * at / (of - 1), long, false, Offset(i, i), box, style = Stroke(w, cap = StrokeCap.Round)) }
    }
}

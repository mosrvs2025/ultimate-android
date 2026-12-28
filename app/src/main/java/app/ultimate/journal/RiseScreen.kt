package app.ultimate.journal

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.core.alive.Button
import app.ultimate.core.motionOn
import app.ultimate.health.LiveHeart
import kotlin.concurrent.thread
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** The seven, one after another, with your breath. [fixed] holds it at a second, for a picture. */
@Composable
internal fun RiseScreen(fixed: Float? = null, onBack: () -> Unit, onMood: (Int) -> Unit, onWrite: () -> Unit) {
    val c = LocalContext.current; val haptic = LocalHapticFeedback.current; val move = motionOn(); var s by rememberSaveable { mutableFloatStateOf(fixed ?: 0f) }; var going by remember { mutableStateOf(fixed == null) }; var sound by rememberSaveable { mutableStateOf((c.getSystemService(Context.AUDIO_SERVICE) as AudioManager).ringerMode == AudioManager.RINGER_MODE_NORMAL) }; var said by rememberSaveable { mutableStateOf<Int?>(null) }
    val done = s >= Rise.LONG; val now = Rise.at(s); val who = Inner.RISING[now.step]
    // Only a watch that is measuring right now counts, and only when it did so at both ends.
    fun heart() = LiveHeart.bpm.value?.takeIf { System.currentTimeMillis() - it.second in 0..20_000 }?.first
    val before = remember { heart() }; var after by remember { mutableStateOf<Int?>(null) }
    BackHandler(onBack = onBack); LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { going = false }
    if (going && !done) LaunchedEffect(Unit) { var last = 0L; while (s < Rise.LONG) withFrameNanos { t -> if (last != 0L) s = (s + (t - last) / 1e9f).coerceAtMost(Rise.LONG); last = t }; after = heart() }
    LaunchedEffect(now.round, now.inward, going) { if (going && !done) haptic.performHapticFeedback(if (now.inward) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove) }
    if (sound && going && !done) DisposableEffect(Unit) { val h = Hum(c, s.toDouble()); onDispose { h.stop() } }
    val view = LocalView.current; DisposableEffect(going && !done) { view.keepScreenOn = going && !done; onDispose { view.keepScreenOn = false } }
    val told = if (done) "All seven" else "${who.title}. ${if (now.inward) "Breathe in" else "Breathe out"}"
    Box(Modifier.fillMaxSize().background(NIGHT)) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = told }) { rise(s, move) }
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(4.dp)) { IconButton(onBack) { Icon(Icons.Rounded.Close, "Close", tint = Color.White) }; Spacer(Modifier.weight(1f)); if (!done) IconButton({ sound = !sound }) { Icon(if (sound) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff, if (sound) "Sound on" else "Sound off", tint = Color.White) } }
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp, 24.dp, 24.dp, 34.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (done) { Text("All seven", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.SemiBold); val a = before; val b = after; if (a != null && b != null) Text("Your heart was at $a, and is at $b now", color = SOFT, fontSize = 15.sp)
                if (said == null) { Text("How do you feel?", color = SOFT, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp)); Moods(null) { said = it; onMood(it) } } else Text("Kept with today", color = GLOW, fontSize = 15.sp)
                Button(onWrite, Modifier.padding(top = 10.dp).fillMaxWidth().height(54.dp)) { Text("Write a few words") } }
            else if (!going && fixed == null) { Text(if (s == 0f) "Seven centers, two breaths each" else "Paused", color = Color.White, fontSize = 20.sp); Button({ going = true }, Modifier.fillMaxWidth().height(54.dp)) { Text("Go on") } }
            else { Text(who.title, color = lerp(hue(who), Color.White, 0.3f), fontSize = 28.sp, fontWeight = FontWeight.SemiBold); Text(who.theme, color = SOFT, fontSize = 15.sp, textAlign = TextAlign.Center); Text(if (now.inward) "Breathe in" else "Breathe out", color = Color.White, fontSize = 20.sp, modifier = Modifier.padding(top = 12.dp)); Text("${now.left}", color = SOFT, fontSize = 15.sp) }
        }
    }
}

/** A column of light with the seven on it. The one you breathe with opens and closes; those behind you stay lit, and dust is drawn in and let go. */
private fun DrawScope.rise(s: Float, move: Boolean) {
    val w = size.width; val h = size.height; val a = Rise.at(s); val end = s >= Rise.LONG; val u = w / 360f; val who = Inner.RISING[a.step]; val b = if (end) 0.8f else a.breath
    val h0 = hue(who); drawRect(Brush.verticalGradient(listOf(lerp(NIGHT, h0, 0.10f), NIGHT, lerp(NIGHT, h0, 0.16f + 0.10f * b))))
    fun r(i: Int, k: Int) = sin(i * 12.9898 + k * 78.233).let { x -> val v = x * 43758.5453; (v - floor(v)).toFloat() }
    repeat(70) { i -> val y = ((r(i, 1) - (if (move) s else 0f) * (0.006f + 0.01f * r(i, 2))) % 1f + 1f) % 1f; drawCircle(Color.White.copy(alpha = 0.10f + 0.25f * r(i, 3)), u * (0.5f + r(i, 4)), Offset(w * r(i, 5), h * y)) }
    val top = h * 0.13f; val low = h * 0.62f; fun at(i: Int) = Offset(w * 0.5f, low - (low - top) * i / 6f)
    // How far the light has come: it climbs while you breathe out the last time.
    val into = if (end) 6f else a.step + (if (a.round % Rise.EACH == Rise.EACH - 1 && !a.inward && a.step < 6) 1 - a.breath else 0f); val head = Offset(w * 0.5f, low - (low - top) * into / 6f)
    drawLine(Color.White.copy(alpha = 0.10f), at(0), at(6), u * 1.2f); if (head.y < low) drawLine(Brush.verticalGradient(Inner.RISING.reversed().map { hue(it) }, top, low), at(0), head, u * 3f)
    Inner.RISING.forEachIndexed { i, c -> if (i != a.step || end) flower(c, at(i), u * 17f, if (end || i < a.step) 0.85f else 0.06f, turn = if (move && (end || i < a.step)) s * 3 else 0f) }
    if (!end) { val p = at(a.step); val big = u * (46f + 52f * b)
        if (move) repeat(26) { i -> val ang = r(i, 7) * 6.283f + s * 0.12f; val far = big * (1.15f + (1 - b) * (0.9f + r(i, 8)) + 0.2f * r(i, 9)); drawCircle(lerp(h0, Color.White, 0.5f).copy(alpha = 0.15f + 0.5f * b), u * (0.8f + r(i, 6)), Offset(p.x + cos(ang) * far, p.y + sin(ang) * far)) }
        flower(who, p, big, 0.35f + 0.65f * b, b, if (move) s * 4 else 0f) }
    else drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent), Offset(w / 2, (top + low) / 2), h * 0.4f), h * 0.4f, Offset(w / 2, (top + low) / 2))
}

/** The low chord under the breath, made as it plays. */
private class Hum(c: Context, from: Double) {
    @Volatile private var on = true; private val audio = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val how = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(); private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(how).build()
    init { audio.requestAudioFocus(focus); thread(name = "rise") { runCatching {
        val t = AudioTrack.Builder().setAudioAttributes(how).setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()).setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), RATE / 4)).build()
        try { t.play(); val b = ShortArray(RATE / 20); var n = (from * RATE).toLong(); var v = 0f
            // It fades in where it starts and out where it is stopped, so nothing clicks.
            while (true) { for (i in b.indices) { v = if (on) minOf(1f, v + 1f / (RATE * 0.4f)) else maxOf(0f, v - 1f / (RATE * 0.12f)); b[i] = (Rise.sound(n / RATE.toDouble()) * v * 30_000).toInt().toShort(); n++ }; if (t.write(b, 0, b.size) < 0 || (!on && v <= 0f) || n > Rise.LONG * RATE) break }; t.stop() } finally { t.release() } }; audio.abandonAudioFocusRequest(focus) } }
    fun stop() { on = false }
    private companion object { const val RATE = 24_000 }
}

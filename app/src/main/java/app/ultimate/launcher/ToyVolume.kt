package app.ultimate.launcher

import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** The media volume, 0 to 1. [now] is where your finger has it; the phone itself only has so many steps. */
@Stable
internal class Volume(private val audio: AudioManager) {
    private val top = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    var now by mutableFloatStateOf(read()); private set
    private fun read() = audio.getStreamVolume(AudioManager.STREAM_MUSIC) / top.toFloat()
    /** Changed somewhere else, such as with the keys. */
    fun look() { val r = read(); if (abs(r - now) > 0.6f / top) now = r }
    fun set(to: Float): Boolean = runCatching {
        now = to.coerceIn(0f, 1f); val step = (now * top).roundToInt()
        if (step != audio.getStreamVolume(AudioManager.STREAM_MUSIC)) audio.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0); true
    }.getOrDefault(false)
}

/** Null where the volume can't be changed. */
@Composable
internal fun rememberVolume(): Volume? {
    val context = LocalContext.current.applicationContext
    val v = remember { (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.takeIf { !it.isVolumeFixed }?.let { Volume(it) } }
    DisposableEffect(v) {
        val o = object : ContentObserver(Handler(Looper.getMainLooper())) { override fun onChange(self: Boolean) { v?.look() } }
        runCatching { context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, o) }
        v?.look()
        onDispose { runCatching { context.contentResolver.unregisterContentObserver(o) } }
    }
    return v
}

/** The ring inside the Dial's ring of apps: notches lit up to the volume, longer where it stands. */
@Composable
internal fun VolumeRing(v: Volume, centre: Offset, radius: Float, turning: Boolean) {
    val th = LocalLauncherTheme.current; val look = LocalLook.current
    Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Volume ring. Turn it for louder or softer."; progressBarRangeInfo = ProgressBarRangeInfo(v.now, 0f..1f); setProgress { v.set(it) } }) {
        val n = 24
        for (i in 0..n) {
            val part = i / n.toFloat(); val a = (180f + 90f * part) * PI.toFloat() / 180f; val on = part <= v.now + 0.001f && v.now > 0f; val here = abs(part - v.now) < 0.5f / n + 0.001f
            val long = (if (here) 26 else if (on) 16 else 9).dp.toPx() * if (turning) 1.2f else 1f
            val dir = Offset(cos(a), sin(a))
            drawLine(if (here) look.fg else if (on) th.a else look.fg.copy(alpha = 0.28f), centre + dir * (radius - long / 2), centre + dir * (radius + long / 2), (if (here) 4 else 3).dp.toPx(), StrokeCap.Round)
        }
    }
}

/** What a terminal greets you with, except that all of it is true right now. A line opens what it is about. */
@Composable
internal fun PromptStatus(toys: Toys) {
    val th = LocalLauncherTheme.current; val look = LocalLook.current
    val name = toys.things.filter { it.kind != ToyKind.Torch && it.kind != ToyKind.Note }
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        name.forEach { t ->
            val key = when (t.kind) { ToyKind.Next -> "next"; ToyKind.Battery -> "power"; ToyKind.Steps -> "steps"; else -> "music" }
            val value = when { t.fill != null -> PromptJobs.bar(t.fill) + " " + t.title; t.kind == ToyKind.Music -> (if (t.lit) "> " else "= ") + t.title; else -> listOf(t.title, t.line).filter { it.isNotBlank() }.joinToString(", ") }
            androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().clickable(onClickLabel = t.kind.label) { toys.touch(t) }.padding(vertical = 3.dp)) {
                Text(key, color = th.a, fontSize = 13.sp, fontFamily = look.face, maxLines = 1, modifier = Modifier.width(56.dp)); Text(value, color = look.fg, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face, modifier = Modifier.padding(start = 10.dp))
            }
        }
        toys.facts.waiting.groupBy { it.pkg }.values.take(3).forEach { g ->
            Text("* ${g[0].app}: ${g.size} waiting", color = th.b, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face, modifier = Modifier.fillMaxWidth().clickable { toys.news(g[0]) }.padding(vertical = 3.dp))
        }
    }
}

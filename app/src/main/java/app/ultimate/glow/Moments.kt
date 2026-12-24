package app.ultimate.glow

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** Something the phone went through. The light shows it and the helper may have a word about it. */
sealed interface Moment {
    data class Plug(val wireless: Boolean = false) : Moment
    data object Unplug : Moment
    /** Went below [mark] percent. */
    data class Low(val mark: Int) : Moment
    data object Full : Moment
    data object Hot : Moment
    data object Phones : Moment
    data class Link(val now: Net) : Moment
}
enum class Net { Wifi, Mobile, None }

/** Notices the battery going below a mark, once for each time it runs down. Pure. */
class LowWatch(private var lowest: Int) {
    val low get() = lowest
    fun seen(level: Int, plugged: Boolean): Int? {
        if (plugged) { lowest = level; return null }
        val mark = MARKS.lastOrNull { lowest > it && level <= it }
        // The lowest so far, so going to and fro around a mark counts once.
        lowest = minOf(lowest, level); return mark
    }
    companion object { val MARKS = listOf(50, 20, 10, 5) }
}

/** The numbers behind light running out. Pure. */
object DrainMath {
    const val LOW = 3.4f; const val OFF = 1.1f
    /** How high up the screen the light still stands: from the top down to [to]. */
    fun line(s: Float, to: Float, total: Float): Float { val t = ((s - total * 0.08f) / (total * 0.5f)).coerceIn(0f, 1f); return 1f - (1f - to) * t * t * (3 - 2 * t) }
    /** Two stutters and it is out. Far enough apart not to strobe. */
    fun strength(s: Float, total: Float): Float { fun dip(at: Float): Float { val x = (s - total * at) / 0.07f; return exp(-x * x) }; return (GlowMath.smooth(s / 0.12f) * (1f - 0.75f * dip(0.6f) - 0.85f * dip(0.74f)) * GlowMath.smooth((total - s) / (total * 0.22f))).coerceIn(0f, 1f) }
    /** Redder the less there is left. */
    fun colors(mark: Int) = when { mark >= 50 -> listOf(Color(0xFFFF8A3D), Color(0xFFFF4B3D), Color(0xFFFF6A3D)); mark >= 20 -> listOf(Color(0xFFFF5A4F), Color(0xFFFF2E4D), Color(0xFFFF7A3D)); else -> listOf(Color(0xFFFF1F3D), Color(0xFFD10F2E), Color(0xFFFF4A3D)) }
}

/** The chosen animation, leaking away: it sinks to [to] of the screen, drops falling off its edge, stutters and goes out. */
internal fun DrawScope.drainFrame(style: GlowStyle, colors: List<Color>, s: Float, total: Float, to: Float, edge: Edge, tmp: Path) {
    val a = DrainMath.strength(s, total); if (a <= 0f) return
    val u = minOf(size.width, size.height) / 400f; val line = DrainMath.line(s, to, total); val y = size.height * (1 - line)
    if (style == GlowStyle.Liquid) glowFrame(style, colors, 4f + s, a, (line * 100).toInt(), edge, tmp)
    else clipRect(0f, y, size.width, size.height) { glowFrame(style, colors, 2.1f + s * 0.8f, a, 50, edge, tmp) }
    // The two places where it stands, one on each side.
    var lo = 0f; var hi = 0.5f; repeat(14) { val m = (lo + hi) / 2; if (edge.place(m, 1) > y) lo = m else hi = m }
    // Electric crackles all the way up what is left of it, weaker as it goes.
    if (style == GlowStyle.Electric || style == GlowStyle.Storm) { val n = (s * 16).toInt(); val left = 1f - 0.45f * s / total; for (side in 0..1) { val foot = side.toFloat(); val top = if (side == 0) lo else 1f - lo
        bolt(edge, foot, top, n, side, 20f * u * left, tmp, colors.first(), 3f * u, a * left); bolt(edge, foot, top, n + 7, side + 2, 13f * u * left, tmp, colors[1], 1.8f * u, a * left * 0.8f) } }
    for (t in floatArrayOf(lo, 1f - lo)) spark(edge.at(t), 38f * u, colors.first(), a)
    // What falls off on the way down.
    for (i in 0 until 26) {
        val born = total * 0.06f + total * 0.55f * i / 26f; val age = s - born; if (age < 0f || age > 0.9f) continue
        val side = if (i % 2 == 0) 1 else -1; val from = size.height * (1 - DrainMath.line(born, to, total))
        val x = (if (side > 0) size.width - 6 * u else 6 * u) - side * (10f + 46f * GlowMath.rnd(i, 21)) * u * age * 1.6f; val at = from + (30f * age + 620f * age * age) * u
        val fade = a * (1f - age / 0.9f); val c = colors[i % colors.size]; val r = (1.6f + 2.2f * GlowMath.rnd(i, 22)) * u
        drawCircle(c, r * 3f, Offset(x, at), alpha = 0.25f * fade, blendMode = BlendMode.Plus); drawLine(c, Offset(x, at - 9f * u * age), Offset(x, at), r * 1.3f, StrokeCap.Round, alpha = fade, blendMode = BlendMode.Plus)
    }
}

/** Waves from the corner where the signal is shown: outwards when it is there, falling back in when it is gone. */
internal fun DrawScope.linkFrame(net: Net, s: Float) {
    val u = minOf(size.width, size.height) / 400f; val on = net == Net.Wifi; val c = when (net) { Net.Wifi -> Color(0xFF39D0C3); Net.Mobile -> Color(0xFF7C9CFF); Net.None -> Color(0xFFFF7A4F) }
    val from = Offset(size.width - 46 * u, 14 * u)
    for (k in 0..2) {
        val t = ((s - k * 0.2f) / 1.2f).coerceIn(0f, 1f); if (t <= 0f || t >= 1f) continue
        val q = if (on) 1f - (1f - t) * (1f - t) else (1f - t) * (1f - t); val r = (24f + 250f * q) * u; val a = sin(PI.toFloat() * t) * 0.8f
        for ((w, al) in listOf(10f to 0.12f, 5f to 0.25f, 2f to 0.9f)) drawArc(c, 85f, 100f, false, from - Offset(r, r), Size(2 * r, 2 * r), alpha = a * al, style = Stroke(w * u, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
    }
    spark(from, 30f * u, c, GlowMath.smooth(minOf(s / 0.2f, (LINK - s) / 0.6f)))
}
internal const val LINK = 1.7f

/** Plays [m] once. With [at] it stands still at that second. */
@Composable
internal fun MomentPlay(m: Moment, g: GlowChoice, level: Int, modifier: Modifier = Modifier, corner: Dp = 40.dp, at: Float? = null, loop: Boolean = false, onEnd: () -> Unit = {}) {
    val total = length(m); val clock = remember(m, g.style) { mutableFloatStateOf(at ?: 0f) }
    if (at == null) LaunchedEffect(m, g.style, loop) { val start = withFrameNanos { it }; while (loop || clock.floatValue < total) withFrameNanos { clock.floatValue = (it - start) / 1e9f }; onEnd() }
    val kept = remember { arrayOfNulls<Any>(2) }; val tmp = remember { Path() }
    Canvas(modifier) {
        val key = size to corner; if (kept[0] != key) { kept[0] = key; kept[1] = Edge(size, corner.toPx(), 2.5f * minOf(size.width, size.height) / 400f) }
        val s = clock.floatValue.let { if (loop) it % (total + 1f) else it }
        when (m) {
            is Moment.Low -> drainFrame(g.style, DrainMath.colors(m.mark), s, total, level / 100f, kept[1] as Edge, tmp)
            Moment.Unplug -> drainFrame(g.style, g.color.at(level), s, total, 0f, kept[1] as Edge, tmp)
            is Moment.Link -> linkFrame(m.now, s)
            else -> Unit
        }
    }
}
internal fun length(m: Moment) = when (m) { is Moment.Low -> DrainMath.LOW; Moment.Unplug -> DrainMath.OFF; is Moment.Link -> LINK; else -> 0f }

/** Wi-Fi, headphones: only what Android tells any app, or what this one was already allowed to know. */
internal class Surroundings(private val c: Context, private val tell: (Moment) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var net: Net? = null; private var heard: Net? = null; private var toldAt = 0L; private var phonesAt = 0L
    private val settle = Runnable { val n = heard ?: return@Runnable; val was = net; net = n; val t = SystemClock.elapsedRealtime()
        // The first is how things are, not news. Walking in and out of reach is told once.
        if (was != null && was != n && (toldAt == 0L || t - toldAt > 15 * 60_000L)) { toldAt = t; tell(Moment.Link(n)) } }
    internal fun hear(n: Net) { if (n == heard) return; heard = n; main.removeCallbacks(settle); main.postDelayed(settle, 6_000) }

    fun start() {
        if (sees(c)) runCatching {
            c.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(n: Network, k: NetworkCapabilities) = hear(if (k.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) Net.Wifi else Net.Mobile)
                override fun onLost(n: Network) = hear(Net.None)
            }, main)
        }
        runCatching {
            var first = true
            c.getSystemService(AudioManager::class.java).registerAudioDeviceCallback(object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(all: Array<out AudioDeviceInfo>) {
                    if (first) { first = false; return }
                    val t = SystemClock.elapsedRealtime(); if (phonesAt > 0 && t - phonesAt < 10 * 60_000L) return
                    if (all.any { it.isSink && onEars(it) }) { phonesAt = t; tell(Moment.Phones) }
                }
            }, main)
        }
    }
    /** A car sounds like headphones to Android. Only one that is known to go on your ears counts. */
    private fun onEars(d: AudioDeviceInfo): Boolean = when (d.type) {
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET -> true
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> runCatching {
            @Suppress("MissingPermission") c.getSystemService(android.bluetooth.BluetoothManager::class.java).adapter.bondedDevices.filter { it.name == d.productName.toString() }.let { l -> l.isNotEmpty() && l.all { it.bluetoothClass?.deviceClass in EARS } }
        }.getOrDefault(false)
        else -> false
    }
    companion object {
        /** Plain Ultimate has nothing to do with networks, so it can't know. */
        fun sees(c: Context) = c.checkSelfPermission(android.Manifest.permission.ACCESS_NETWORK_STATE) == android.content.pm.PackageManager.PERMISSION_GRANTED
        private val EARS = setOf(android.bluetooth.BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET, android.bluetooth.BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES)
    }
}

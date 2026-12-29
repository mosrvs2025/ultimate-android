package app.ultimate.pitch

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.air.Beat
import app.ultimate.air.TapTempo
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.Slider
import app.ultimate.core.GooeyTabs
import app.ultimate.orb.Fresh
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** A tuner that listens only while you see it, and a metronome that never drifts. */
class PitchTool : Tool {
    override val id = "tuner"
    override val title = "Tuner and metronome"
    override val tagline = "Tune a guitar, bass, ukulele, violin or your voice, and keep the beat, also on your wrist"
    override val icon = Icons.Rounded.GraphicEq
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("In tune, on the beat")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = TuneApp(onExit)
}

/** The tempo you last used, for the page and for the watch. */
object Tempo { private fun p(c: Context) = c.applicationContext.getSharedPreferences("tuner", Context.MODE_PRIVATE)
    fun get(c: Context) = Beat(p(c).getInt("bpm", 100).coerceIn(Beat.SLOW, Beat.FAST), p(c).getInt("bar", 4).coerceIn(1, 12))
    fun set(c: Context, b: Beat) { p(c).edit().putInt("bpm", b.bpm).putInt("bar", b.bar).apply() } }

@Composable
internal fun TuneApp(onExit: () -> Unit) { BackHandler(onBack = onExit); var tab by remember { mutableIntStateOf(0) }; val ink = MaterialTheme.colorScheme.onBackground
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = ink) }; Text("Tuner and metronome", color = ink, style = MaterialTheme.typography.titleLarge) }
        GooeyTabs(listOf("Tuner", "Metronome"), tab, { tab = it }); if (tab == 0) Tuner() else Metronome() } }

private val Right = Color(0xFF2FBF8F); private val Off = Color(0xFFFFA24B)

@SuppressLint("MissingPermission")
private suspend fun listen(hear: suspend (Float?) -> Unit): Boolean = withContext(Dispatchers.IO) { val rate = 44_100; val ear = PitchEar(rate); val steady = Steady()
    val r = try { AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT, maxOf(AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT), ear.need * 8)) } catch (e: IllegalArgumentException) { return@withContext false }
    try { if (r.state != AudioRecord.STATE_INITIALIZED) return@withContext false; r.startRecording(); if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) return@withContext false
        val x = FloatArray(ear.need); val step = FloatArray(1536)
        while (currentCoroutineContext().isActive) { val n = r.read(step, 0, step.size, AudioRecord.READ_BLOCKING); if (n < 0) return@withContext false; System.arraycopy(x, n, x, 0, x.size - n); System.arraycopy(step, 0, x, x.size - n, n); hear(steady.of(ear.hear(x))) }; true
    } finally { runCatching { r.stop() }; r.release() } }

@Composable
private fun ColumnScope.Tuner() { val c = LocalContext.current; var on by remember { mutableStateOf(false) }; var hz by remember { mutableStateOf<Float?>(null) }; var said by remember { mutableStateOf<String?>(null) }; val view = LocalView.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) on = true else said = "It needs the microphone to hear you. Nothing is recorded." }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { on = false }
    LaunchedEffect(on) { hz = null; if (on) { said = null; Fresh.did(c, "tuner"); if (!listen { h -> hz = h }) { on = false; said = "The microphone is busy or didn't start." } } }
    DisposableEffect(on) { view.keepScreenOn = on; onDispose { view.keepScreenOn = false } }
    TunerFace(hz, on, said) { if (on) on = false else if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) on = true else ask.launch(Manifest.permission.RECORD_AUDIO) } }

@Composable
internal fun ColumnScope.TunerFace(hz: Float?, on: Boolean, said: String?, first: Strings = Strings.Guitar, onTap: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant; var kind by remember { mutableStateOf(first) }; var a by remember { mutableFloatStateOf(440f) }; var fine by remember { mutableStateOf(false) }
    val note = hz?.let { kind.nearest(it, a) }; val off = if (hz != null && note != null) Notes.cents(hz, note, a) else null; val good = off != null && abs(off) < 5
    val lean by animateFloatAsState((off ?: 0f).coerceIn(-50f, 50f), spring(0.8f, 90f), label = "needle")
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Strings.entries.forEach { s -> FilterChip(kind == s, { kind = s }, { Text(s.label) }) } }
    Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = if (off == null) "Needle, waiting for a note" else "Needle, ${off.roundToInt()} hundredths off" }) { val r = minOf(size.width * 0.46f, size.height * 0.62f); val o = Offset(size.width / 2, size.height / 2 + r * 0.45f)
            for (k in -10..10) { val t = Math.toRadians(-90.0 + k * 6.0).toFloat(); val d = Offset(cos(t), sin(t)); drawLine(if (k == 0) Right else dim.copy(alpha = if (k % 5 == 0) 0.8f else 0.35f), o + d * (r * if (k % 5 == 0) 0.88f else 0.93f), o + d * r, 3.dp.toPx(), StrokeCap.Round) }
            drawArc(Right.copy(alpha = if (good) 0.9f else 0.3f), -96f, 12f, false, o - Offset(r * 1.05f, r * 1.05f), Size(r * 2.1f, r * 2.1f), style = Stroke(6.dp.toPx(), cap = StrokeCap.Round))
            if (off != null) { val t = Math.toRadians(-90.0 + lean * 1.2).toFloat(); val d = Offset(cos(t), sin(t)); drawLine(if (good) Right else Off, o + d * (r * 0.62f), o + d * (r * 0.97f), 7.dp.toPx(), StrokeCap.Round) } }
        Column(Modifier.offset(y = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text(note?.let(Notes::name) ?: "–", fontSize = 84.sp, fontWeight = FontWeight.Bold, color = if (good) Right else ink)
            Text(when { off == null -> if (on) "Play one string" else "Ready when you are"; good -> "In tune"; off < 0 -> "Too low. Tighten a little"; else -> "Too high. Loosen a little" }.let { if (kind == Strings.Any && off != null && !good) (if (off < 0) "A little low" else "A little high") else it }, color = if (good) Right else ink, fontSize = 18.sp)
            Text(hz?.let { "%.1f Hz".format(it) } ?: " ", color = dim, fontSize = 14.sp) } }
    if (kind.notes.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { kind.notes.forEach { n -> Text(Notes.name(n), color = if (n == note) (if (good) Right else Off) else dim, fontSize = 22.sp, fontWeight = if (n == note) FontWeight.Bold else FontWeight.Normal) } }
    said?.let { Text(it, color = ink, fontSize = 14.sp, textAlign = TextAlign.Center) }
    if (fine) { Text("A is ${a.roundToInt()} Hz", color = ink, fontSize = 14.sp); Slider(a, { a = it.roundToInt().toFloat() }, Modifier.semantics { contentDescription = "Pitch of A" }, valueRange = 430f..450f) }
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button(onTap, Modifier.weight(1f)) { Text(if (on) "Stop listening" else "Start listening") }; OutlinedButton({ fine = !fine }) { Text("A = ${a.roundToInt()}") } } }

/** Plays clicks on its own thread until it is let go. */
internal class Clicker { @Volatile var beat = Beat(); @Volatile var split = 1; @Volatile private var run = false; private val rate = 48_000; @Volatile private var maker: ClickMaker? = null; @Volatile private var track: AudioTrack? = null
    fun start() { if (run) return; run = true; thread(name = "metronome", priority = Thread.MAX_PRIORITY) { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO); val m = ClickMaker(rate); maker = m
        val t = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()).setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), 4096)).setTransferMode(AudioTrack.MODE_STREAM).build(); track = t
        try { t.play(); val b = ShortArray(480); while (run) { val k = beat; m.fill(b, k.bpm, k.bar, split); if (t.write(b, 0, b.size) < 0) break } } finally { track = null; maker = null; run = false; runCatching { t.pause(); t.flush() }; t.release() } } }
    fun stop() { run = false }
    /** The beat that can be heard right now. */ fun now(): Long? = runCatching { maker?.beatAt((track ?: return null).playbackHeadPosition.toLong() and 0xFFFFFFFFL) }.getOrNull() }

@Composable
private fun ColumnScope.Metronome() { val c = LocalContext.current; val view = LocalView.current; val k = remember { Clicker() }; var on by remember { mutableStateOf(false) }; var beat by remember { mutableStateOf(Tempo.get(c)) }; var split by remember { mutableIntStateOf(1) }; var n by remember { mutableStateOf<Long?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { on = false }
    SideEffect { k.beat = beat; k.split = split }; LaunchedEffect(beat) { Tempo.set(c, beat) }
    DisposableEffect(on) { view.keepScreenOn = on; if (on) { k.start(); Fresh.did(c, "tuner") }; onDispose { k.stop(); view.keepScreenOn = false } }
    LaunchedEffect(on) { n = null; if (on) while (true) { withFrameMillis { }; val now = k.now(); if (now != n) n = now } }
    BeatFace(beat, split, on, n, { beat = it }, { split = it }) { on = !on } }

@Composable
internal fun ColumnScope.BeatFace(beat: Beat, split: Int, on: Boolean, n: Long?, onBeat: (Beat) -> Unit, onSplit: (Int) -> Unit, onTap: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant; val taps = remember { TapTempo() }; val main = MaterialTheme.colorScheme.primary
    val flash = remember { androidx.compose.animation.core.Animatable(0f) }; LaunchedEffect(n) { if (n != null) { flash.snapTo(1f); flash.animateTo(0f, androidx.compose.animation.core.tween(260)) } }
    Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { val r = minOf(size.width, size.height) * 0.36f; drawCircle(main.copy(alpha = 0.10f + 0.35f * flash.value), r * (1f + 0.06f * flash.value)); val all = beat.bar.coerceAtLeast(1)
            for (i in 0 until all) { val t = Math.toRadians(-90.0 + 360.0 * i / all).toFloat(); val here = on && n != null && n % all == i.toLong(); drawCircle(if (here) main else dim.copy(alpha = 0.4f), (if (i == 0) 9 else 6).dp.toPx() * if (here) 1.5f else 1f, center + Offset(cos(t), sin(t)) * (r * 1.2f)) } }
        Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("${beat.bpm}", fontSize = 84.sp, fontWeight = FontWeight.Bold, color = ink); Text(Beat.word(beat.bpm), color = dim, fontSize = 17.sp) } }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedButton({ onBeat(beat.faster(-1)) }, Modifier.semantics { contentDescription = "One slower" }) { Text("−") }
        Slider(beat.bpm.toFloat(), { onBeat(beat.copy(bpm = it.roundToInt())) }, Modifier.weight(1f).semantics { contentDescription = "Tempo" }, valueRange = Beat.SLOW.toFloat()..Beat.FAST.toFloat()); OutlinedButton({ onBeat(beat.faster(1)) }, Modifier.semantics { contentDescription = "One faster" }) { Text("+") } }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(1 to "No bar", 2 to "2", 3 to "3", 4 to "4", 5 to "5", 6 to "6", 7 to "7").forEach { (b, t) -> FilterChip(beat.bar == b, { onBeat(beat.copy(bar = b)) }, { Text(t) }) } }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(1 to "Beats", 2 to "Halves", 3 to "Triplets", 4 to "Quarters").forEach { (s, t) -> FilterChip(split == s, { onSplit(s) }, { Text(t) }) } }
    if (app.ultimate.BuildConfig.FLAVOR == "ultimateplus") Text("On your watch, open Metronome to feel this tempo on your wrist.", color = dim, fontSize = 13.sp, textAlign = TextAlign.Center)
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button(onTap, Modifier.weight(1f)) { Text(if (on) "Stop" else "Start") }; OutlinedButton({ taps.tap(SystemClock.uptimeMillis())?.let { onBeat(beat.copy(bpm = it)) } }, Modifier.weight(1f)) { Text("Tap the tempo") } } }

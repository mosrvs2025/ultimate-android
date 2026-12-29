package app.ultimate.plate

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.core.GooeyTabs
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.Slider
import app.ultimate.orb.Fresh
import kotlin.concurrent.thread
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/** Sound you can see: sand on a shaking plate, drawn from the tones around you or from one you play. */
class PlateTool : Tool {
    override val id = "cymatics"
    override val title = "Cymatics"
    override val tagline = "See sound: sand, light and water shaped by the tones around you"
    override val icon = Icons.Rounded.Grain
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("Sing to the sand")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = PlateApp(onExit)
}

/** Plays one gliding tone on its own thread until it is let go. */
internal class ToneOut { @Volatile var hz = 220f; @Volatile private var on = false; @Volatile private var alive: Thread? = null
    @Synchronized fun start() { on = true; if (alive?.isAlive == true) return; alive = thread(name = "tone") { val rate = 48_000; val m = ToneMaker(rate)
        val t = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()).setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), 4096)).setTransferMode(AudioTrack.MODE_STREAM).build()
        try { t.play(); val b = ShortArray(480); while (true) { m.fill(b, hz, on); if (t.write(b, 0, b.size) < 0 || !on && m.silent) break } } finally { runCatching { t.stop() }; t.release() } } }
    fun stop() { on = false } }

@Composable internal fun PlateApp(onExit: () -> Unit) {
    val c = LocalContext.current; val view = LocalView.current; BackHandler(onBack = onExit)
    val scene = remember { PlateScene(9_000) }; val out = remember { ToneOut() }
    var tab by remember { mutableIntStateOf(0) }; var look by remember { mutableStateOf(PlateLook.Sand) }; var on by remember { mutableStateOf(false) }; var hz by remember { mutableFloatStateOf(scene.plate.clear().first { it > 200f }) }
    var heard by remember { mutableStateOf(Heard.Quiet) }; var said by remember { mutableStateOf<String?>(null) }; var frame by remember { mutableLongStateOf(0L) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) on = true else said = "It needs the microphone to hear. Nothing is recorded." }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { on = false }
    LaunchedEffect(on, tab) { heard = Heard.Quiet; if (on && tab == 0) { said = null; Fresh.did(c, "cymatics"); if (!listenForTones { heard = it }) { on = false; said = "The microphone is busy or didn't start." } } }
    DisposableEffect(on, tab) { view.keepScreenOn = on; if (on && tab == 1) { Fresh.did(c, "cymatics"); out.start() }; onDispose { out.stop(); view.keepScreenOn = false } }
    SideEffect { out.hz = hz }
    val now by rememberUpdatedState(if (tab == 1) (if (on) Heard(listOf(Tone(hz, 1f)), 0.85f) else Heard.Quiet) else heard); val kind by rememberUpdatedState(look)
    LaunchedEffect(Unit) { var before = 0L; while (true) { val t = withFrameNanos { it }; val dt = if (before == 0L) 0.016f else ((t - before) / 1e9f).coerceIn(0.004f, 0.05f); before = t; withContext(Dispatchers.Default) { scene.advance(now, kind, (t / 1_000_000L % 600_000L) / 1000f, dt) }; frame = t } }
    PlateFace(scene, frame, tab, look, on, now, hz, said, onExit, { on = false; tab = it }, { look = it }, { hz = it }) {
        if (on) on = false else if (tab == 1 || c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) on = true else ask.launch(Manifest.permission.RECORD_AUDIO) }
}

@Composable internal fun PlateFace(scene: PlateScene, frame: Long, tab: Int, look: PlateLook, on: Boolean, now: Heard, hz: Float, said: String?, onExit: () -> Unit, onTab: (Int) -> Unit, onLook: (PlateLook) -> Unit, onHz: (Float) -> Unit, onTap: () -> Unit) {
    var alone by remember { mutableStateOf(false) }; val dim = Color(0xFFB6BFD6); val top = now.tones.firstOrNull()
    fun next(by: Int) { val l = scene.plate.clear().filter { it in Slide.LOW..Slide.HIGH }; val i = if (by > 0) l.firstOrNull { it > hz * 1.002f } else l.lastOrNull { it < hz * 0.998f }; onHz(i ?: if (by > 0) l.first() else l.last()) }
    Column(Modifier.fillMaxSize().background(Color(0xFF05070E)).systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedVisibility(!alone) { Column(Modifier.padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White) }; Text("Cymatics", color = Color.White, fontSize = 21.sp) }
            GooeyTabs(listOf("Listen", "Play a tone"), tab, onTab) } }
        Canvas(Modifier.weight(1f).fillMaxWidth().semantics { contentDescription = "The plate. Tap to hide the controls, hold to shake it at another point, double tap to scatter the sand" }.pointerInput(Unit) { detectTapGestures(onDoubleTap = { scene.scatter() }, onTap = { alone = !alone },
            onLongPress = { p -> val r = PlateScene.square(androidx.compose.ui.geometry.Size(size.width.toFloat(), size.height.toFloat()), 0.94f); val x = (p.x - r.left) / r.width; val y = (p.y - r.top) / r.height; if (x in 0f..1f && y in 0f..1f) scene.plate.at = if (kotlin.math.abs(x - 0.5f) < 0.08f && kotlin.math.abs(y - 0.5f) < 0.08f) 0.5f to 0.5f else x to y }) }) {
            @Suppress("UNUSED_EXPRESSION") frame; with(scene) { draw(PlateScene.square(size, 0.94f), false) } }
        AnimatedVisibility(!alone) { Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            Text(if (top != null) "${Hue.note(top.hz)} · ${top.hz.roundToInt()} Hz" + if (now.tones.size > 1) " and ${now.tones.size - 1} more" else "" else if (tab == 1) "${Hue.note(hz)} · ${hz.roundToInt()} Hz" else if (on) "Sing, whistle or play something" else " ", color = if (top != null) PlateScene.tint(top.hz, 0.45f) else dim, fontSize = 17.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { PlateLook.entries.forEach { l -> FilterChip(look == l, { onLook(l) }, { Text(l.label, color = Color.White) }) } }
            if (tab == 1) { Slider(Slide.at(hz), { onHz(Slide.hz(it)) }, Modifier.fillMaxWidth().semantics { contentDescription = "Pitch" }); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedButton({ next(-1) }) { Text("Figure before", color = Color.White) }; OutlinedButton({ next(1) }) { Text("Next figure", color = Color.White) } } }
            Text(said ?: if (tab == 1) "Start quietly: a pure tone sounds louder than music. Another phone on Listen shows it too." else "Hold a spot to shake the plate there. Double tap throws the sand up again.", color = dim, fontSize = 13.sp, textAlign = TextAlign.Center)
            Button(onTap, Modifier.fillMaxWidth().padding(bottom = 12.dp)) { Text(if (on) "Stop" else if (tab == 1) "Play it" else "Start listening") } } }
    }
}

package app.ultimate.morse

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Size as Pixels
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.ultimate.core.GooeyTabs
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.Slider
import app.ultimate.orb.Buddy
import app.ultimate.orb.BuddyFace
import app.ultimate.orb.Fresh
import app.ultimate.orb.Mood
import java.util.concurrent.Executors
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Morse code: sent with the flashlight, sound, a buzz or Alfie himself, and read back from sound, light and taps. Works without any network. */
class MorseTool : Tool {
    override val id = "morse"
    override val title = "Morse code"
    override val tagline = "Send words with light, sound or buzzes, and read them back with the microphone or camera. No network needed"
    override val icon = Icons.Rounded.MoreHoriz
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("Talk with light")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = MorsePage(onExit)
}

@Composable
internal fun MorsePage(onExit: () -> Unit, first: Int = 0) { BackHandler(onBack = onExit); var tab by remember { mutableIntStateOf(first) }; val ink = MaterialTheme.colorScheme.onBackground
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = ink) }; Text("Morse code", color = ink, style = MaterialTheme.typography.titleLarge) }
        GooeyTabs(listOf("Send", "Read", "Tap"), tab, { tab = it }); when (tab) { 0 -> Send(); 1 -> Read(); else -> TapIt() } } }

private val Lit = Color(0xFFFFE08A)
/** Where a message goes out. */
internal enum class Way(val label: String) { Light("Flashlight"), Sound("Sound"), Buzz("Buzz"), Screen("Screen");
    companion object { /** The whole screen never flashes more than three times a second: faster can harm some people. */ const val CALM = 7 } }

/** A steady tone that can be let through or not, without a click. */
private class Tone { @Volatile var on = false; @Volatile private var run = true
    init { thread(name = "morse-tone", priority = Thread.MAX_PRIORITY) { val rate = 48_000; val t = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()).setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        .setBufferSizeInBytes(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)).setTransferMode(AudioTrack.MODE_STREAM).build()
        try { t.play(); val b = ShortArray(192); var at = 0L; var g = 0f; while (run) { for (i in b.indices) { g += ((if (on) 1f else 0f) - g) * 0.012f; b[i] = (g * 15_000 * sin(2 * PI * 700 * at++ / rate)).toInt().toShort() }; if (t.write(b, 0, b.size) < 0) break } } finally { runCatching { t.pause(); t.flush() }; t.release() } } }
    fun close() { run = false; on = false } }

private fun flash(c: Context): Pair<CameraManager, String>? = runCatching { val m = c.getSystemService(CameraManager::class.java); m.cameraIdList.firstOrNull { m.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true && m.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.LENS_FACING) == android.hardware.camera2.CameraCharacteristics.LENS_FACING_BACK }?.let { m to it } }.getOrNull()

@Composable
private fun ColumnScope.Send() { val c = LocalContext.current; val view = LocalView.current; val scope = rememberCoroutineScope(); val focus = LocalFocusManager.current; val torch = remember { flash(c) }
    var words by remember { mutableStateOf("SOS") }; var way by remember { mutableStateOf(if (torch != null) Way.Light else Way.Screen) }; var speed by remember { mutableIntStateOf(8) }; var again by remember { mutableStateOf(false) }
    var going by remember { mutableStateOf(false) }; var at by remember { mutableIntStateOf(-1) }; var said by remember { mutableStateOf<String?>(null) }; val phones = remember { MorseTo.phones() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { going = false }; DisposableEffect(going) { view.keepScreenOn = going; onDispose { view.keepScreenOn = false } }
    LaunchedEffect(going) { if (!going) { at = -1; return@LaunchedEffect }; val unit = Morse.unit(if (way == Way.Screen) minOf(speed, Way.CALM) else speed); val times = Morse.times(words, unit); if (times.isEmpty()) { going = false; said = "There's nothing in it Morse has signs for."; return@LaunchedEffect }
        said = null; Fresh.did(c, "morse"); val tone = if (way == Way.Sound) Tone() else null; val shaker = c.getSystemService(Vibrator::class.java); val out = way
        fun put(on: Boolean, ms: Long) { when (out) { Way.Light -> torch?.let { (m, id) -> try { m.setTorchMode(id, on) } catch (_: android.hardware.camera2.CameraAccessException) { said = "The flashlight is busy: another app is using the camera."; going = false } }; Way.Sound -> tone?.on = on; Way.Buzz -> if (on) shaker?.vibrate(VibrationEffect.createOneShot(ms, 255)); Way.Screen -> Unit } }
        try { withContext(Dispatchers.Default) { if (tone != null) delay(150)
            do { var next = SystemClock.elapsedRealtime(); times.forEachIndexed { i, ms -> val on = i % 2 == 0; at = i; put(on, ms); next += ms; delay((next - SystemClock.elapsedRealtime()).coerceAtLeast(0)) }; put(false, 0); at = -1; if (again) delay(unit * 9) } while (again && currentCoroutineContext().isActive) }
        } finally { runCatching { if (out == Way.Light) torch?.let { (m, id) -> m.setTorchMode(id, false) } }; tone?.close(); at = -1 }
        going = false }
    SendFace(words, { words = it }, way, { going = false; way = it }, torch != null, speed, { speed = it }, again, { again = it }, going, at, said, phones, { focus.clearFocus(); going = !going }, { p -> focus.clearFocus(); scope.launch { said = "Sending to ${p.name}…"; said = MorseTo.send(p.id, words)?.let { "${p.name}: $it" } ?: "${p.name} has it." } }) }

@Composable
internal fun ColumnScope.SendFace(words: String, onWords: (String) -> Unit, way: Way, onWay: (Way) -> Unit, light: Boolean, speed: Int, onSpeed: (Int) -> Unit, again: Boolean, onAgain: (Boolean) -> Unit, going: Boolean, at: Int, said: String?, phones: List<MorseTo.Phone>, onGo: () -> Unit, onPhone: (MorseTo.Phone) -> Unit) {
    val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant; val lit = going && at >= 0 && at % 2 == 0; val c = LocalContext.current
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(if (way == Way.Screen) 260.dp else 190.dp).padding(top = 12.dp).clip(RoundedCornerShape(28.dp)).background(if (lit && way == Way.Screen) Color.White else Color.Transparent), Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) { if (lit && way != Way.Screen) drawCircle(Brush.radialGradient(listOf(Lit.copy(alpha = 0.75f), Color.Transparent), radius = size.minDimension * 0.62f), size.minDimension * 0.62f) }
            BuddyFace(Buddy.look(c), if (!going) Mood.Calm else if (lit) Mood.Whoa else Mood.Sleepy, Modifier.size(118.dp), follows = !going) }
        // Which letters are out already.
        val letters = remember(words) { Morse.clean(words) }; val gone = remember(letters, at) { if (at < 0) -1 else { var n = 0; var k = 0; for (ch in letters) { val s = Morse.sign(ch); if (s != null) { if (at < n + s.length * 2) break; n += s.length * 2 }; k++ }; k } }
        Text(buildAnnotatedString { letters.forEachIndexed { i, ch -> withStyle(SpanStyle(color = if (gone < 0) ink else if (i < gone) dim else if (i == gone) Lit else ink)) { append(if (ch == ' ') "  /  " else Morse.sign(ch)!!.replace('.', '•').replace('-', '—') + "  ") } } }, Modifier.padding(vertical = 10.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        OutlinedTextField(words, { onWords(it.take(Morse.MAX)) }, Modifier.fillMaxWidth(), enabled = !going, label = { Text("What to send") }, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Characters, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { onGo() }, maxLines = 3)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Way.entries.filter { it != Way.Light || light }.forEach { w -> FilterChip(way == w, { onWay(w) }, { Text(w.label) }) } }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text("Speed", Modifier.width(64.dp), color = ink, fontSize = 15.sp); Slider(speed.toFloat(), { onSpeed(it.roundToInt()) }, Modifier.weight(1f).semantics { contentDescription = "Speed" }, enabled = !going, valueRange = 4f..20f) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(again, { onAgain(!again) }, { Text("Over and over") }); phones.take(3).forEach { p -> FilterChip(false, { onPhone(p) }, { Text("To ${p.name}") }) } }
        said?.let { Text(it, Modifier.padding(top = 8.dp), color = ink, fontSize = 14.sp, textAlign = TextAlign.Center) } }
    Button(onGo, Modifier.fillMaxWidth().padding(vertical = 12.dp)) { Text(if (going) "Stop" else "Send") } }

// ---- reading ----

@SuppressLint("MissingPermission")
private suspend fun listen(log: MorseLog, hear: (MorseEar) -> Unit): Boolean = withContext(Dispatchers.IO) { val rate = 16_000; val from = SystemClock.elapsedRealtime(); val ear = MorseEar(rate) { on, ms -> log.set(on, from + ms) }
    val r = try { AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), rate / 2)) } catch (_: IllegalArgumentException) { return@withContext false }
    try { if (r.state != AudioRecord.STATE_INITIALIZED) return@withContext false; r.startRecording(); if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) return@withContext false; val b = ShortArray(640)
        while (currentCoroutineContext().isActive) { val n = r.read(b, 0, b.size); if (n < 0) return@withContext false; ear.add(b, n); hear(ear) }; true } finally { runCatching { r.stop() }; r.release() } }

/** How bright each square of the picture is, as it stands on the screen. */
internal fun squares(p: ImageProxy, out: FloatArray, across: Int, down: Int) { val y = p.planes[0]; val b = y.buffer; val row = y.rowStride; val px = y.pixelStride; val w = p.width; val h = p.height; val turn = p.imageInfo.rotationDegrees; val sum = FloatArray(out.size); val n = IntArray(out.size)
    var j = 0; while (j < h) { var i = 0; while (i < w) { val v = b.get(j * row + i * px).toInt() and 0xFF; val u = (i + 0.5f) / w; val q = (j + 0.5f) / h
        val (sx, sy) = when (turn) { 90 -> 1 - q to u; 180 -> 1 - u to 1 - q; 270 -> q to 1 - u; else -> u to q }; val k = (sy * down).toInt().coerceIn(0, down - 1) * across + (sx * across).toInt().coerceIn(0, across - 1); sum[k] += v; n[k]++; i += 4 }; j += 4 }
    for (k in out.indices) if (n[k] > 0) out[k] = sum[k] / n[k] }

@Composable
private fun ColumnScope.Read() { val c = LocalContext.current; val view = LocalView.current; var how by remember { mutableIntStateOf(0) }; val log = remember { MorseLog() }; val seen = remember { MorseLog(45) }; var heard by remember { mutableStateOf<MorseRead.Heard?>(null) }; var level by remember { mutableFloatStateOf(0f) }; var pitch by remember { mutableStateOf<Int?>(null) }; var said by remember { mutableStateOf<String?>(null) }; var spot by remember { mutableIntStateOf(-1) }
    val now = if (how == 2) seen else log; fun may(p: String) = c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) how = 1 else said = "It needs the microphone to hear beeps. Nothing is recorded." }
    val cam = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) how = 2 else said = "It needs the camera to see a light blink. Nothing is saved." }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { how = 0 }; DisposableEffect(how) { view.keepScreenOn = how != 0; onDispose { view.keepScreenOn = false } }
    LaunchedEffect(how) { if (how != 0) { said = null; now.clear(); while (true) { heard = now.read(SystemClock.elapsedRealtime()).also { if (it.text.length > 1) Fresh.did(c, "morse-read") }; level = if (how == 2) (if (seen.on) 1f else 0f) else level; delay(80) } } else { level = 0f; pitch = null; spot = -1 } }
    LaunchedEffect(how) { if (how == 1 && !listen(log) { e -> level = e.level; pitch = if (log.empty) null else e.pitch }) { how = 0; said = "The microphone is busy or didn't start." } }
    ReadFace(how, heard, level, pitch, said, spot, { how = 0; if (it == 1) { if (may(Manifest.permission.RECORD_AUDIO)) how = 1 else mic.launch(Manifest.permission.RECORD_AUDIO) } else if (it == 2) { if (may(Manifest.permission.CAMERA)) how = 2 else cam.launch(Manifest.permission.CAMERA) } }, { log.clear(); seen.clear(); heard = null }) { Eye(seen) { spot = it } } }

@Composable
private fun Eye(log: MorseLog, onSpot: (Int) -> Unit) { val c = LocalContext.current; val owner = LocalLifecycleOwner.current; val tell by rememberUpdatedState(onSpot)
    val work = remember { Executors.newSingleThreadExecutor() }; val lens = remember { LifecycleCameraController(c).apply { setEnabledUseCases(CameraController.IMAGE_ANALYSIS) } }
    DisposableEffect(owner) { val eye = MorseEye { on, ms -> log.set(on, ms) }; val cells = FloatArray(eye.across * eye.down)
        lens.setImageAnalysisAnalyzer(work) { p -> p.use { squares(it, cells, eye.across, eye.down); eye.add(cells, SystemClock.elapsedRealtime()); tell(eye.at) } }; lens.bindToLifecycle(owner); onDispose { lens.clearImageAnalysisAnalyzer(); lens.unbind(); work.shutdown() } }
    AndroidView({ PreviewView(it).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FIT_CENTER; controller = lens } }, Modifier.fillMaxSize()) }

@Composable
internal fun ColumnScope.ReadFace(how: Int, heard: MorseRead.Heard?, level: Float, pitch: Int?, said: String?, spot: Int, onHow: (Int) -> Unit, onClear: () -> Unit, eye: @Composable () -> Unit) {
    val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant; val c = LocalContext.current
    Box(Modifier.weight(1f).fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(28.dp)).background(if (how == 2) Color.Black else Color.Transparent), Alignment.Center) {
        if (how == 2) { eye(); if (spot < 0) Text("Point it at the blinking light and hold still", Modifier.align(Alignment.BottomCenter).padding(16.dp), color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center) }
        else { Canvas(Modifier.fillMaxSize()) { val r = size.minDimension * 0.3f; if (level > 0) drawCircle(Brush.radialGradient(listOf(Lit.copy(alpha = 0.7f * level), Color.Transparent), radius = r * 1.8f), r * 1.8f); if (how == 1) drawCircle(Lit.copy(alpha = 0.3f + 0.7f * level), r * (1.05f + 0.12f * level), style = Stroke(3.dp.toPx())) }
            BuddyFace(Buddy.look(c), if (how == 0) Mood.Calm else if (level > 0.3f) Mood.Whoa else Mood.Listening, Modifier.size(130.dp)) } }
    Column(Modifier.fillMaxWidth().heightIn(min = 120.dp).padding(vertical = 10.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        val t = heard?.text.orEmpty(); Text(if (t.isNotEmpty()) t.takeLast(120) else if (how == 0) "I'll read it for you" else if (how == 1) "Listening for beeps" else "Looking for a blinking light", color = if (t.isNotEmpty()) ink else dim, fontSize = if (t.isEmpty()) 19.sp else if (t.length > 40) 20.sp else 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(heard?.open?.replace('.', '•')?.replace('-', '—')?.takeIf { it.isNotEmpty() } ?: " ", color = Lit, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(said ?: if (how == 1 && pitch != null && t.isNotEmpty()) "$pitch hertz, about ${(1200 / heard!!.unit).roundToInt()} words a minute" else if (t.contains('·')) "A dot in the middle is a letter I couldn't make out" else " ", color = dim, fontSize = 13.sp, textAlign = TextAlign.Center) }
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { if (how != 0) { Button({ onHow(0) }, Modifier.weight(1f)) { Text("Stop") }; OutlinedButton(onClear) { Text("Clear") } } else { Button({ onHow(1) }, Modifier.weight(1f)) { Text("Listen") }; Button({ onHow(2) }, Modifier.weight(1f)) { Text("Look") } } } }

// ---- tapping ----

@Composable
private fun ColumnScope.TapIt() { val c = LocalContext.current; val log = remember { MorseLog(15) }; var heard by remember { mutableStateOf<MorseRead.Heard?>(null) }; val shaker = remember { c.getSystemService(Vibrator::class.java) }; val scope = rememberCoroutineScope(); var said by remember { mutableStateOf<String?>(null) }; val phones = remember { MorseTo.phones() }
    var here by remember { mutableStateOf(true) }; LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { here = false }; LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { here = true }; var tone by remember { mutableStateOf<Tone?>(null) }; var down by remember { mutableStateOf(false) }
    DisposableEffect(here) { tone = if (here) Tone() else null; onDispose { tone?.close(); tone = null } }
    LaunchedEffect(here) { if (here) while (true) { if (!log.empty) heard = log.read(SystemClock.elapsedRealtime()); delay(80) } }
    TapFace(heard, down, said, phones, { on -> down = on; log.set(on, SystemClock.elapsedRealtime()); tone?.on = on; if (on) { Fresh.did(c, "morse"); runCatching { shaker?.vibrate(VibrationEffect.createOneShot(4_000, 120)) } } else runCatching { shaker?.cancel() } }, { log.clear(); heard = null; said = null },
        { p -> val w = heard?.text.orEmpty(); scope.launch { said = "Sending to ${p.name}…"; said = MorseTo.send(p.id, w)?.let { "${p.name}: $it" } ?: "${p.name} has it." } }) }

@Composable
internal fun ColumnScope.TapFace(heard: MorseRead.Heard?, down: Boolean, said: String?, phones: List<MorseTo.Phone>, onKey: (Boolean) -> Unit, onClear: () -> Unit, onPhone: (MorseTo.Phone) -> Unit) {
    val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant; val c = LocalContext.current; val key by rememberUpdatedState(onKey); val t = heard?.text.orEmpty()
    Column(Modifier.fillMaxWidth().heightIn(min = 130.dp).padding(top = 14.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Text(t.takeLast(80).ifEmpty { "Short for a dot, long for a dash" }, color = if (t.isEmpty()) dim else ink, fontSize = if (t.isEmpty()) 18.sp else 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(heard?.open?.replace('.', '•')?.replace('-', '—')?.takeIf { it.isNotEmpty() } ?: " ", color = Lit, fontSize = 26.sp, fontWeight = FontWeight.Bold); said?.let { Text(it, color = dim, fontSize = 13.sp, textAlign = TextAlign.Center) } }
    Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { Canvas(Modifier.fillMaxSize()) { val r = size.minDimension * 0.42f; if (down) drawCircle(Brush.radialGradient(listOf(Lit.copy(alpha = 0.8f), Color.Transparent), radius = r * 1.25f), r * 1.25f); drawCircle(if (down) Lit else dim.copy(alpha = 0.5f), r * if (down) 0.94f else 1f, style = Stroke(4.dp.toPx())) }
        Box(Modifier.fillMaxHeight(0.84f).aspectRatio(1f, true).clip(CircleShape).semantics { role = Role.Button; contentDescription = "Morse key" }.pointerInput(Unit) { detectTapGestures(onPress = { key(true); tryAwaitRelease(); key(false) }) }, Alignment.Center) { BuddyFace(Buddy.look(c), if (down) Mood.Whoa else Mood.Calm, Modifier.size(140.dp), follows = false) } }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedButton(onClear) { Text("Clear") }; if (t.isNotEmpty()) phones.take(3).forEach { p -> Button({ onPhone(p) }) { Text("To ${p.name}") } } }
}

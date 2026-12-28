package app.ultimate.capture

import app.ultimate.core.orSay
import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon as Pic
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.IconButton
import androidx.compose.material3.MaterialTheme
import app.ultimate.core.alive.OutlinedButton
import androidx.compose.material3.Surface
import app.ultimate.core.alive.Switch
import androidx.compose.material3.Text
import app.ultimate.core.alive.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.R
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Scaffold
import app.ultimate.core.alive.TopAppBar
import app.ultimate.core.motionOn
import app.ultimate.drive.DriveSignal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin

/** Record the screen, or film with the screen off. */
class CaptureTool : Tool {
    override val id = "capture"
    override val title = "Capture"
    override val tagline = "Record your screen, or film with the screen off"
    override val icon = Icons.Rounded.RadioButtonChecked
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("Your screen, or the camera")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) {
        val recorder = (LocalContext.current.applicationContext as app.ultimate.UltimateApp).tools.filterIsInstance<app.ultimate.recorder.RecorderTool>().first()
        RecordHub(recorder, onExit, launch, if (launch.source == "camera") RecordKind.Video else RecordKind.Screen)
    }
}

@Composable
internal fun CaptureScreen(onExit: () -> Unit, mode: Mode, onKind: (RecordKind) -> Unit) {
    BackHandler(onBack = onExit)
    val c = LocalContext.current; val s by Capture.state.collectAsStateWithLifecycle(); val level = Capture.level.collectAsStateWithLifecycle(); val saved by Capture.saved.collectAsStateWithLifecycle()
    var look by remember { mutableStateOf(Capture.look(c)) }
    var clips by remember { mutableStateOf(emptyList<Clip>()) }; LaunchedEffect(saved) { clips = withContext(Dispatchers.IO) { Capture.clips(c) } }
    LaunchedEffect(s.busy, s.mode) { if (s.busy) onKind(RecordKind.of(s.mode)) }
    CapturePage(s, { level.value }, mode, look, clips, onExit, onKind, { look = it; Capture.keep(c, it) },
        onMain = { if (s.busy) Capture.stop(c) else runCatching { c.startActivity(Capture.begin(mode, c)) }.orSay(c) }, onPause = { Capture.pause(c) }, onRewind = { runCatching { c.startActivity(Capture.rewind(c)) }.orSay(c) }, onKeep = { Capture.keepBack(c) },
        live = { if (mode == Mode.Camera && !s.busy) Viewfinder(look.front) })
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun CapturePage(
    s: CaptureState, level: () -> Float, mode: Mode, look: CaptureLook, clips: List<Clip>, onExit: () -> Unit, onKind: (RecordKind) -> Unit, onLook: (CaptureLook) -> Unit,
    onMain: () -> Unit, onPause: () -> Unit, onRewind: () -> Unit = {}, onKeep: () -> Unit = {}, live: @Composable () -> Unit = {},
) {
    val c = LocalContext.current; val film = mode == Mode.Camera
    Scaffold(topBar = { TopAppBar(title = { Text("Record") }, navigationIcon = { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
            RecordSwitch(RecordKind.of(mode), enabled = !s.busy, onKind)
            Lens(s, level, mode, onMain, live)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(when (s.phase) { Phase.Idle -> if (film) "Tap to film" else "Tap to record"; Phase.Count -> "Starting"; Phase.Rolling -> if (s.rewind) "Rewind is on" else if (film) "Filming" else "Recording"; Phase.Paused -> "Paused"; Phase.Saving -> "Saving" }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(s.note ?: if (s.rewind && s.busy) (if (s.kept > 0) "Saved ${s.kept} so far. It goes on" else "Kept in memory only. Locking the phone turns it off") else if (s.phase == Phase.Paused) "Nothing is recorded until you go on" else if (s.busy) (if (film) "Lock your phone or open anything, it keeps filming" else "Tap to stop. Locking the phone saves it too") else if (film) "Keeps filming with the screen off or in other apps" else "The whole screen, or just one app",
                    textAlign = TextAlign.Center, color = if (s.note != null && !s.busy) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (s.rewind && s.phase == Phase.Rolling) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Big("Save the last ${Rewind.says(s.back)}", Icons.Rounded.Replay, REC, Color(0xFF2A0907), onKeep)
                Big("Turn off", Icons.Rounded.Stop, MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface, onMain)
            }
            else if (s.phase == Phase.Rolling || s.phase == Phase.Paused) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val p = s.phase == Phase.Paused
                Big(if (p) "Go on" else "Pause", if (p) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface, onPause)
                Big("Stop", Icons.Rounded.Stop, REC, Color(0xFF2A0907), onMain)
            }
            if (!s.busy) {
                if (!film) Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.Replay, null, tint = WARM, modifier = Modifier.size(28.dp)); Column(Modifier.padding(start = 14.dp)) { Text("Rewind", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text("Something just happened? Save it after the fact. Only the last bit waits in memory, and it uses battery while it is on.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                    Pick("Keep the last", Rewind.CHOICES.map { it to Rewind.says(it) }, look.back) { onLook(look.copy(back = it)) }
                    Button(onRewind, Modifier.fillMaxWidth().height(52.dp)) { Text("Turn on Rewind") }
                }
                Panel {
                    if (film) {
                        Pick("Camera", listOf(false to "Back", true to "Front"), look.front) { onLook(look.copy(front = it)) }
                        Pick("Picture", listOf(Sharp.Full to "4K", Sharp.Normal to "Full HD", Sharp.Small to "Small file"), look.cameraSharp) { onLook(look.copy(cameraSharp = it)) }
                        Flip("Sound", "Records what's around you", look.cameraSound) { onLook(look.copy(cameraSound = it)) }
                    } else {
                        Pick("Sound", Hear.entries.map { it to it.label }, look.hear) { onLook(look.copy(hear = it)) }
                        if (look.hear.phone) Text("Calls stay private, and some music apps don't allow their sound to be recorded.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Pick("Picture", Sharp.entries.map { it to it.label }, look.sharp) { onLook(look.copy(sharp = it)) }
                        val m = c.resources.displayMetrics; val (w, h) = CaptureMath.size(m.widthPixels, m.heightPixels, look.sharp.short)
                        Text("Aims for about ${CaptureMath.size(CaptureMath.minute(w, h, if (look.smooth) 60 else 30, look.hear))} a minute. Ready to send, nothing to compress.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Flip("Show my taps", "A dot follows your finger in Ultimate. In other apps, what you press gets a ring", look.taps) { onLook(look.copy(taps = it)) }
                        if (look.taps && !Taps.android(c)) TextButton({ runCatching { c.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }.recoverCatching { c.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) }.orSay(c) }) { Text("Want the dot in every app? Turn on Show taps in Android's developer options") }
                        Flip("Pen on the screen", "Waits at the edge. Tap it to draw or point while you talk", look.pen && Settings.canDrawOverlays(c)) { v ->
                            onLook(look.copy(pen = v)); if (v && !Settings.canDrawOverlays(c)) runCatching { c.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${c.packageName}"))) }.orSay(c)
                        }
                        Flip("Extra smooth", "60 pictures a second, for games", look.smooth) { onLook(look.copy(smooth = it)) }
                        Flip("My face in a bubble", "Drag it around, tap it to change its size", look.face) { v ->
                            onLook(look.copy(face = v)); if (v && !Settings.canDrawOverlays(c)) runCatching { c.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${c.packageName}"))) }.orSay(c)
                        }
                        Flip("Clean ending", "Cuts out the moment you pull down to stop", look.tidy) { onLook(look.copy(tidy = it)) }
                    }
                }
                if (film) Text("A notification stays up while it films, and Android shows its green dot. Let people know when you film them.", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (Build.VERSION.SDK_INT >= 33) OutlinedButton({ addTile(c, mode) }, Modifier.fillMaxWidth().height(52.dp)) { Text(if (film) "Add a film button to the pull-down" else "Add a record button to the pull-down") }
                else Text("Pull down twice and tap the pencil to add its button to Quick Settings.", style = MaterialTheme.typography.bodySmall)
            }
            if (clips.isNotEmpty()) Clips(clips)
        }
    }
}

private fun addTile(c: Context, mode: Mode) {
    if (Build.VERSION.SDK_INT < 33) return
    val film = mode == Mode.Camera
    runCatching { c.getSystemService(StatusBarManager::class.java).requestAddTileService(ComponentName(c, if (film) CameraTile::class.java else ScreenTile::class.java), if (film) "Film" else "Record screen", Pic.createWithResource(c, R.drawable.ic_stat_recorder), c.mainExecutor) { r ->
        if (r == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) android.widget.Toast.makeText(c, "It's already there", android.widget.Toast.LENGTH_SHORT).show()
    } }
}

/** The one big button: a lens. Quiet it breathes; while it records its rays are how loud it really is. */
@Composable
private fun Lens(s: CaptureState, level: () -> Float, mode: Mode, tap: () -> Unit, live: @Composable () -> Unit) {
    val moving = motionOn(); val busy = s.busy; val film = mode == Mode.Camera; val still = MaterialTheme.colorScheme.onSurface
    val t = if (moving) rememberInfiniteTransition(label = "lens").animateFloat(0f, 1f, infiniteRepeatable(tween(4_200, easing = LinearEasing), RepeatMode.Restart), label = "t") else remember { mutableStateOf(0.2f) }
    val open by animateFloatAsState(if (busy) 0.76f else 1f, spring(0.55f, 260f), label = "open"); val hum by animateFloatAsState(if (s.phase == Phase.Rolling) level() else 0f, tween(90), label = "hum")
    val what = if (busy) "Stop" else if (film) "Start filming" else "Start recording the screen"
    Box(Modifier.size(272.dp).semantics { contentDescription = what }.clip(CircleShape).clickable(role = Role.Button, onClick = tap), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            drawCircle(Brush.radialGradient(listOf(REC.copy(alpha = if (busy) 0.5f else 0.26f), Color.Transparent)), r)
            val n = 72
            repeat(n) { i ->
                val a = (i.toFloat() / n + t.value * if (busy) 0.02f else 0.05f) * 6.2832f; val wave = 0.5f + 0.5f * sin(i * 0.9f + t.value * 25.13f)
                val len = r * if (busy) 0.03f + hum * (0.05f + 0.14f * wave) else 0.018f + 0.026f * (0.5f + 0.5f * sin(i * 0.35f + t.value * 6.2832f))
                val from = r * 0.80f; val d = Offset(cos(a), sin(a))
                drawLine((if (busy) REC else still).copy(alpha = if (busy) 0.95f else 0.45f), center + d * from, center + d * (from + len), 3.dp.toPx(), StrokeCap.Round)
            }
        }
        Box(Modifier.size(200.dp).graphicsLayer { scaleX = open; scaleY = open }.clip(CircleShape).background(Brush.radialGradient(listOf(Color(0xFF26313F), Color(0xFF0A0E14)))), contentAlignment = Alignment.Center) {
            live()
            Canvas(Modifier.fillMaxSize()) {
                if (!busy && !film) phone(t.value)
                drawCircle(Brush.linearGradient(listOf(WARM, REC, Color(0xFFB4264A))), size.minDimension / 2 - 3.dp.toPx(), style = Stroke(6.dp.toPx()))
                if (!busy) { drawCircle(Color.Black.copy(alpha = 0.35f), 33.dp.toPx()); drawCircle(REC, 25.dp.toPx()) }
            }
            if (busy) AnimatedContent(s.phase == Phase.Count && s.mode == Mode.Screen, label = "time") { count ->
                Text(if (count) "${s.left}" else CaptureMath.clock(s.ms), color = Color.White.copy(alpha = if (s.phase == Phase.Paused) 0.55f else 1f), fontSize = if (count) 72.sp else if (s.ms >= 3_600_000) 40.sp else 52.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

/** A small phone whose screen scrolls: what is about to be recorded. */
private fun DrawScope.phone(t: Float) {
    val h = size.height * 0.72f; val w = h * 0.5f; val at = Offset(center.x - w / 2, center.y - h / 2)
    drawRoundRect(Color.White.copy(alpha = 0.10f), at, Size(w, h), CornerRadius(14.dp.toPx())); drawRoundRect(Color.White.copy(alpha = 0.42f), at, Size(w, h), CornerRadius(14.dp.toPx()), style = Stroke(2.5.dp.toPx()))
    val row = h / 5.2f
    for (i in 0..5) { val y = at.y + 9.dp.toPx() + ((i - t * 1f).mod(6f)) * row; val k = 1f - kotlin.math.abs((y + row / 2 - center.y) / (h / 2)); if (y < at.y + 5.dp.toPx() || y + row * 0.6f > at.y + h - 5.dp.toPx()) continue
        drawRoundRect(WARM.copy(alpha = 0.10f + 0.28f * k.coerceIn(0f, 1f)), Offset(at.x + 9.dp.toPx(), y), Size((w - 18.dp.toPx()) * if (i % 2 == 0) 1f else 0.7f, row * 0.6f), CornerRadius(6.dp.toPx())) }
}

/** What the camera sees, only while this page shows and nothing films. */
@Composable
private fun Viewfinder(front: Boolean) {
    val c = LocalContext.current; val owner = LocalLifecycleOwner.current
    if (LocalInspectionMode.current || ContextCompat.checkSelfPermission(c, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED || DriveSignal.dashLive) return
    val view = remember { PreviewView(c).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FILL_CENTER } }
    DisposableEffect(front, owner) {
        val use = Preview.Builder().build(); var p: ProcessCameraProvider? = null; var gone = false; val f = ProcessCameraProvider.getInstance(c)
        f.addListener({ if (!gone) runCatching { p = f.get(); use.surfaceProvider = view.surfaceProvider; p?.bindToLifecycle(owner, if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, use) } }, ContextCompat.getMainExecutor(c))
        onDispose { gone = true; runCatching { p?.unbind(use) } }
    }
    AndroidView({ view }, Modifier.fillMaxSize().clip(CircleShape))
}

@Composable private fun Panel(content: @Composable ColumnScope.() -> Unit) = Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content) }

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun <T> Pick(name: String, all: List<Pair<T, String>>, now: T, pick: (T) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(name, fontWeight = FontWeight.SemiBold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { all.forEach { (v, label) ->
        val on = v == now; val back by animateColorAsState(if (on) WARM else MaterialTheme.colorScheme.surfaceContainerHighest, label = "chip")
        Text(label, Modifier.clip(CircleShape).background(back).selectable(on, role = Role.RadioButton) { pick(v) }.padding(horizontal = 16.dp, vertical = 12.dp), color = if (on) Color(0xFF2A0907) else MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
    } }
}

@Composable private fun Flip(name: String, about: String, on: Boolean, set: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(name, fontWeight = FontWeight.SemiBold); Text(about, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    Switch(on, set, Modifier.semantics { contentDescription = name })
}

@Composable private fun Big(name: String, icon: androidx.compose.ui.graphics.vector.ImageVector, back: Color, ink: Color, tap: () -> Unit) = Row(Modifier.clip(CircleShape).background(back).clickable(role = Role.Button, onClick = tap).padding(horizontal = 24.dp, vertical = 15.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    Icon(icon, null, tint = ink); Text(name, color = ink, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
}

@Composable
private fun Clips(clips: List<Clip>) = Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    val c = LocalContext.current; var gone by remember { mutableStateOf<Clip?>(null) }
    Text("Yours", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(clips, key = { it.uri.toString() }) { k ->
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.width(196.dp).animateItem()) { Column {
            Box(Modifier.fillMaxWidth().aspectRatio(1.35f).background(Color(0xFF10151C)).clickable(onClickLabel = "Play") { runCatching { c.startActivity(CaptureService.play(c, k.uri)) }.orSay(c) }, contentAlignment = Alignment.Center) {
                var pic by remember(k.uri) { mutableStateOf<ImageBitmap?>(null) }; LaunchedEffect(k.uri) { pic = withContext(Dispatchers.IO) { runCatching { c.contentResolver.loadThumbnail(k.uri, android.util.Size(480, 480), null).asImageBitmap() }.getOrNull() } }
                pic?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                Icon(Icons.Rounded.PlayArrow, "Play", Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)).padding(8.dp), tint = Color.White)
                Text(CaptureMath.clock(k.ms), Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 8.dp, vertical = 2.dp), color = Color.White, fontSize = 13.sp)
            }
            Text((if (k.mode == Mode.Screen) "Screen" else "Camera") + ", " + CaptureMath.size(k.bytes), Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp), fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(DateUtils.getRelativeTimeSpanString(k.at).toString(), Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                IconButton({ runCatching { c.startActivity(CaptureService.share(k.uri)) }.orSay(c) }) { Icon(Icons.Rounded.Share, "Share") }
                IconButton({ runCatching { c.startActivity(CaptureService.shrink(c, k.uri)) }.orSay(c) }) { Icon(Icons.Rounded.Compress, "Make smaller") }
                IconButton({ gone = k }) { Icon(Icons.Rounded.Delete, "Delete") }
            }
        } }
    } }
    gone?.let { k -> AlertDialog({ gone = null }, title = { Text("Delete this video?") }, text = { Text("It's gone from your gallery too.") }, confirmButton = { TextButton({ Capture.delete(c, k); gone = null }) { Text("Delete") } }, dismissButton = { TextButton({ gone = null }) { Text("Keep") } }) }
}

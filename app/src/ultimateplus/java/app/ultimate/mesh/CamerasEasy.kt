package app.ultimate.mesh

import android.app.Activity
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.ultimate.core.QrScanner
import app.ultimate.mesh.home.ArmProblem
import app.ultimate.mesh.home.CameraPairing
import app.ultimate.mesh.home.CameraState
import app.ultimate.mesh.home.CameraStatus
import app.ultimate.mesh.home.EasyCameras
import app.ultimate.mesh.home.ViewerGrants
import app.ultimate.send.CamRegistry
import app.ultimate.send.QrCode
import app.ultimate.send.SendServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

/** The two things most people come to Octopus Mesh for, as two big buttons at the top of the screen. */
@Composable
fun CameraChoice(camOn: Boolean, cameras: Int, onCamera: () -> Unit, onWatch: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(16.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ChoiceTile(Icons.Rounded.Videocam, "Use this phone as a camera", if (camOn) "On now · tap to see it" else "Leave it propped up anywhere", camOn, onCamera, Modifier.weight(1f))
        ChoiceTile(Icons.Rounded.Visibility, "Watch my cameras", when (cameras) { 0 -> "See your other phones live"; 1 -> "1 camera on"; else -> "$cameras cameras on" }, cameras > 0, onWatch, Modifier.weight(1f))
    }
}

@Composable
private fun ChoiceTile(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, detail: String, lit: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val bg = if (lit) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (lit) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.clip(RoundedCornerShape(22.dp)).background(bg).clickable(onClick = onClick).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(34.dp))
        Text(title, color = fg, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 21.sp)
        Text(detail, color = fg.copy(alpha = 0.8f), fontSize = 13.sp, lineHeight = 17.sp)
    }
}

/** Who this phone is linked to, for the camera screens: shown at the top so you always see whether the phones are connected. */
data class LinkInfo(val running: Boolean, val phones: List<String>, val joining: String? = null)

/** Everything the camera phone's screen needs from the Mesh screen, which owns the permission prompts and the mesh. */
class CameraPhoneActions(
    val onStart: () -> Unit, val onStop: () -> Unit, val onPaired: (CameraPairing.Ticket) -> Unit,
    val onApprove: (String) -> Unit, val onDeny: (String) -> Unit, val onClose: () -> Unit, val onSettings: () -> Unit,
    val onShowCode: () -> Unit = {},
)

/** "Connected to Z Flip6 and S21 Ultra", "Not connected to another phone yet", or what is happening right now. */
fun linkLine(l: LinkInfo): String = when {
    l.joining != null -> l.joining
    !l.running -> "Not connected yet. Show your code to your other phone, or scan its code."
    l.phones.isEmpty() -> "Waiting for your other phone: it needs this code (same Wi-Fi)."
    else -> "Connected to " + l.phones.joinToString(", ")
}

/** The connection strip: a dot, who this phone is linked to, and the two ways to link another: show this phone's code, or scan the other's. */
@Composable
fun ConnectStrip(l: LinkInfo, onShowCode: () -> Unit, onScan: (() -> Unit)?, onDark: Boolean, modifier: Modifier = Modifier) {
    val fg = if (onDark) Color.White else MaterialTheme.colorScheme.onSurface
    val ok = l.running && l.phones.isNotEmpty()
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (onDark) Color(0x66000000) else MaterialTheme.colorScheme.surfaceVariant).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(if (ok) Color(0xFF4CAF50) else if (l.running || l.joining != null) Color(0xFFFFB300) else Color(0xFF9E9E9E)))
            Spacer(Modifier.width(8.dp))
            Text(linkLine(l), color = fg, fontSize = 14.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onShowCode, Modifier.weight(1f)) { Text("Show my code") }
            if (onScan != null) OutlinedButton(onScan, Modifier.weight(1f)) { Icon(Icons.Rounded.QrCodeScanner, null, tint = fg); Spacer(Modifier.width(6.dp)); Text("Scan a code", color = fg) }
        }
    }
}

/** This phone's code, as a QR and as text: the other phone scans it (or types the text into the pairing code box). Shown only on request. */
@Composable
fun CodeDialog(qr: String?, code: String?, onClose: () -> Unit) {
    androidx.compose.ui.window.Dialog(onClose) {
        Column(Modifier.clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surface).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Connect another phone", style = MaterialTheme.typography.titleLarge)
            if (qr != null) Box(Modifier.size(244.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(10.dp)) { QrCode(qr, Modifier.fillMaxSize()) }
            else Text("Couldn't make the QR on this phone; type the code below on the other phone instead.", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            code?.let { Text(it, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace) }
            Text("On the other phone open Ultimate+ → Octopus Mesh → Use this phone as a camera or Watch my cameras → Scan a code, and point it here. Both phones on the same Wi-Fi.",
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            Text("This code lets a phone into your mesh: show it only to your own phones.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            TextButton(onClose) { Text("Done") }
        }
    }
}

/** The scanner for another phone's code, with the right words. */
@Composable
fun CodeScanner(onTicket: (CameraPairing.Ticket) -> Unit, onClose: () -> Unit) =
    QrScanner("Scan the code on your other phone (Show my code)", accept = { CameraPairing.decode(it) != null },
        wrongKind = "That isn't an Ultimate+ phone code. On the other phone: Octopus Mesh → Show my code.",
        onResult = { text -> onClose(); CameraPairing.decode(text)?.let(onTicket) }, onClose = onClose)

/**
 * This phone as a camera, full screen: who it is connected to and how to connect another phone (show this phone's code, or scan
 * the other's), one Start button, and once on, what the camera sees (the same picture viewers get), who is watching, anyone asking to
 * watch, and one big Stop. Leaving this screen does not stop the camera; only Stop (here or in the notification) does.
 */
@Composable
fun CameraPhoneScreen(status: CameraStatus, grants: List<ViewerGrants.Grant>, problems: List<ArmProblem>, link: LinkInfo, busy: String?, a: CameraPhoneActions) {
    val st = status.state
    val armed = st.armed
    var scanning by remember { mutableStateOf(false) }
    var dim by rememberSaveable { mutableStateOf(false) }
    val view = LocalView.current
    // While the camera screen is up and the camera is on, the screen stays on, so a propped-up phone shows it is filming.
    DisposableEffect(armed) { view.keepScreenOn = armed; onDispose { view.keepScreenOn = false } }
    val activity = LocalContext.current as? Activity
    DisposableEffect(dim && armed) {
        val w = activity?.window
        val before = w?.attributes?.screenBrightness
        if (dim && armed && w != null) w.attributes = w.attributes.apply { screenBrightness = 0.01f }
        onDispose { if (w != null && before != null) w.attributes = w.attributes.apply { screenBrightness = before } }
    }
    val pending = grants.filter { it.state == ViewerGrants.State.PENDING }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (armed) LivePreview(Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(a.onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, if (armed) "Back (the camera keeps running)" else "Back", tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(EasyCameras.headline(st), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(status.config.name.ifBlank { Build.MODEL }, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (armed) LiveDot(st is CameraState.Live)
                TextButton(a.onSettings) { Text("Settings", color = Color.White) }
            }
            // Always on top: whether this phone is linked to your others, and the two ways to link one.
            ConnectStrip(link, a.onShowCode, if (armed) null else ({ scanning = true }), onDark = true, modifier = Modifier.padding(horizontal = 12.dp))
            Spacer(Modifier.weight(1f))
            if (!armed) Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Icon(Icons.Rounded.Videocam, null, tint = Color.White, modifier = Modifier.size(64.dp))
                (st as? CameraState.Error)?.let { Text("It stopped: ${it.message}", color = Color(0xFFFFB4A9), textAlign = TextAlign.Center) }
                problems.forEach { Text(it.message, color = Color(0xFFFFB4A9), textAlign = TextAlign.Center, fontSize = 14.sp) }
                busy?.let { Text(it, color = Color.White, textAlign = TextAlign.Center) }
                Text("Use this phone as a camera", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                Text("1. Connect it to the phone you'll watch from (above).\n2. Tap Start camera and leave it propped up.\nYou'll see what it films here. A notification stays up the whole time, with Stop.",
                    color = Color.White.copy(alpha = 0.8f), textAlign = TextAlign.Center)
                Button(a.onStart, Modifier.fillMaxWidth().height(56.dp)) { Text("Start camera", fontSize = 17.sp) }
            } else Column(Modifier.fillMaxWidth().background(Color(0x99000000)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(EasyCameras.watchers(status.viewers), color = Color.White, fontSize = 16.sp)
                if (st is CameraState.Starting) Text("Opening the camera…", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                (st as? CameraState.Reconnecting)?.let { Text("Lost the link (${it.reason}); trying again.", color = Color(0xFFFFD58A), fontSize = 13.sp) }
                (st as? CameraState.Offline)?.let { Text("No Wi-Fi. It keeps filming and reconnects when the network is back.", color = Color(0xFFFFD58A), fontSize = 13.sp) }
                pending.forEach { g ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0x33FFFFFF)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${g.name} wants to watch", color = Color.White, fontSize = 15.sp)
                            Text("Code ${g.fingerprint}: it should match the one on that phone", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        }
                        TextButton({ a.onDeny(g.fingerprint) }) { Text("No", color = Color.White) }
                        Button({ a.onApprove(g.fingerprint) }) { Text("Allow") }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton({ dim = true }, Modifier.weight(1f)) { Text("Dim screen", color = Color.White) }
                    Button(a.onStop, Modifier.weight(1f).height(52.dp), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Stop", fontSize = 17.sp) }
                }
                Text("You can leave this screen or switch apps: the camera keeps going until you press Stop.", color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
            }
        }
        AnimatedVisibility(dim && armed, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { dim = false }, contentAlignment = Alignment.Center) {
                Text("Camera on · ${EasyCameras.watchers(status.viewers).lowercase()}\nTap to wake", color = Color(0xFF555555), fontSize = 13.sp, textAlign = TextAlign.Center)
            }
        }
    }
    if (scanning) CodeScanner(a.onPaired) { scanning = false }
}

@Composable private fun LiveDot(live: Boolean) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(if (live) Color(0xFFD32F2F) else Color(0xFF8A5A00)).padding(10.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(Color.White))
        Spacer(Modifier.width(6.dp))
        Text(if (live) "LIVE" else "WAIT", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

/** The camera's own video, drawn straight from the track viewers get (no extra camera, no copy). Empty until the camera has started. */
@Composable
fun LivePreview(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var track by remember { mutableStateOf<VideoTrack?>(null) }
    // The track appears a moment after the camera opens, and goes when it closes; this follows it.
    LaunchedEffect(Unit) { while (true) { val t = CameraRtc.video; if (t !== track) track = t; delay(250) } }
    val renderer = remember {
        SurfaceViewRenderer(context).apply {
            init(LiveRtc.egl.eglBaseContext, null)
            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
            setEnableHardwareScaler(true)
        }
    }
    DisposableEffect(Unit) { onDispose { runCatching { renderer.release() } } }
    DisposableEffect(track) {
        val t = track
        // A track that was just closed throws; there is then nothing to draw, which is right.
        if (t != null) runCatching { t.addSink(renderer) }
        onDispose { if (t != null) runCatching { t.removeSink(renderer) }; runCatching { renderer.clearImage() } }
    }
    AndroidView({ renderer }, modifier)
}

/** What the watching screen needs from the Mesh screen. */
class WatchActions(val onClose: () -> Unit, val onShowCode: () -> Unit, val onScanned: (CameraPairing.Ticket) -> Unit, val onWatch: (String) -> Unit, val onStopWatching: (String) -> Unit, val onDismissNotice: (String) -> Unit)

/**
 * Every camera of yours, live, in a grid: phones in camera mode on the mesh are opened as soon as this screen is up (and closed again
 * when it goes, unless something else was already showing them). Tap a camera to see it full screen. "Add a camera" shows the code
 * a new camera phone scans.
 */
@Composable
fun WatchScreen(manager: MeshManager, server: SendServer, link: LinkInfo, a: WatchActions) {
    val s by manager.state.collectAsState()
    val tick by server.camTick.collectAsState()
    var clock by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1_000); clock++ } }
    val cams = remember(tick, clock) { server.cams.list() }
    val livePeers = s.peers.filter { it.id in s.alive && it.profile.camOn }
    val idle = s.peers.filter { it.id in s.alive && !it.profile.camOn && Cap.Camera in it.profile.caps }
    // Open every camera that is on, and close only what this screen opened.
    val opened = remember { mutableSetOf<String>() }
    // Asked again every few seconds, so a camera that was waiting for you to tap Allow on it shows up once you have.
    LaunchedEffect(Unit) {
        while (true) {
            val st = manager.state.value
            st.peers.filter { it.id in st.alive && it.profile.camOn && it.id !in st.viewing }.forEach { p -> opened += p.id; a.onWatch(p.id) }
            delay(5_000)
        }
    }
    DisposableEffect(Unit) { onDispose { opened.forEach(a.onStopWatching); opened.clear() } }
    var big by remember { mutableStateOf<String?>(null) }
    var scanning by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyVerticalGrid(GridCells.Adaptive(300.dp), Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(a.onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                    Text("My cameras", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { ConnectStrip(link, a.onShowCode, { scanning = true }, onDark = false) }
            s.notices.takeLast(2).forEach { n ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.tertiaryContainer).padding(12.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(n, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                        TextButton({ a.onDismissNotice(n) }) { Text("OK") }
                    }
                }
            }
            val shownIds = cams.map { it.id }.toSet()
            items(cams, key = { it.id }) { cam -> CamTile(cam, onOpen = { big = cam.id }) }
            // Cameras that are on but whose first picture has not arrived yet.
            items(livePeers.filter { manager.camId(it.id) !in shownIds }, key = { "wait-" + it.id }) { p ->
                Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(18.dp)).background(Color(0xFF111418)), contentAlignment = Alignment.Center) {
                    Text("Connecting to ${p.name}…", color = Color.White)
                }
            }
            if (cams.isEmpty() && livePeers.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Videocam, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("No cameras on yet", style = MaterialTheme.typography.titleMedium)
                    Text("On the phone you want as a camera: Octopus Mesh → Use this phone as a camera. Connect the two phones with Show my code / Scan a code, then tap Start camera there. It appears here by itself.",
                        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                }
            }
            if (idle.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(idle.joinToString(", ") { it.name } + (if (idle.size == 1) " is" else " are") + " connected with the camera off. On that phone tap Use this phone as a camera → Start camera.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (scanning) CodeScanner(a.onScanned) { scanning = false }
        big?.let { id ->
            val cam = cams.firstOrNull { it.id == id }
            if (cam == null) big = null else Box(Modifier.fillMaxSize().background(Color.Black).clickable { big = null }) {
                CamPicture(cam, Modifier.fillMaxSize(), ContentScale.Fit, sample = 1)
                Row(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ big = null }) { Icon(Icons.Rounded.Close, "Close", tint = Color.White) }
                    Text(cam.name, color = Color.White, fontSize = 16.sp)
                }
            }
        }
    }
}

@Composable
private fun CamTile(cam: CamRegistry.Cam, onOpen: () -> Unit) {
    Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(18.dp)).background(Color.Black).clickable(onClick = onOpen)) {
        CamPicture(cam, Modifier.fillMaxSize(), ContentScale.Crop, sample = 2)
        val age = System.currentTimeMillis() - cam.at
        Row(Modifier.align(Alignment.BottomStart).padding(8.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x99000000)).padding(8.dp, 3.dp), verticalAlignment = Alignment.CenterVertically) {
            if (age < 1_500) { Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFFF5252))); Spacer(Modifier.width(5.dp)) }
            Text(cam.name + (EasyCameras.freshness(age)?.takeIf { it != "live" }?.let { " · $it" } ?: ""), color = Color.White, fontSize = 12.sp, maxLines = 1)
        }
    }
}

@Composable
private fun CamPicture(cam: CamRegistry.Cam, modifier: Modifier, scale: ContentScale, sample: Int) {
    var bmp by remember(cam.id) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(cam.at) {
        val decoded = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(cam.frame, 0, cam.frame.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap() }
        if (decoded != null) bmp = decoded   // a picture that fails to read leaves the last good one up
    }
    bmp?.let { Image(it, "Camera: ${cam.name}", modifier, contentScale = scale) }
}

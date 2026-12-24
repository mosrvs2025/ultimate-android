package app.ultimate.mesh

import app.ultimate.core.alive.Card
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
import androidx.compose.material.icons.rounded.Settings
import app.ultimate.mesh.home.DeviceNames
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import app.ultimate.core.alive.Button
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
                    Text(status.config.name.ifBlank { DeviceNames.friendly(Build.MODEL) }, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (armed) LiveDot(st is CameraState.Live)
                IconButton(a.onSettings) { Icon(Icons.Rounded.Settings, "Camera settings: name, quality, sound, approved viewers", tint = Color.White) }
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
class WatchActions(val onClose: () -> Unit, val onShowCode: () -> Unit, val onScanned: (CameraPairing.Ticket) -> Unit, val onWatch: (String) -> Unit, val onStopWatching: (String) -> Unit, val onDismissNotice: (String) -> Unit,
    /** Opens that device's hub (all its controls). */
    val onOpenHub: (String) -> Unit = {})

/** What one device's card shows; built from the mesh state so the card itself stays simple to test. */
data class DeviceCardView(val id: String, val label: String, val model: String, val card: EasyCameras.Card, val note: String?, val asked: Boolean)

/** What a device's card can do. */
class DeviceCardActions(
    val onOpen: () -> Unit, val onAsk: () -> Unit, val onFlip: () -> Unit, val onSnapshot: () -> Unit,
    val onStop: () -> Unit, val onWatch: () -> Unit, val onRename: () -> Unit,
    /** Opens the device's hub: flashlight, ring, talk, sensors, quality. */
    val onHub: () -> Unit = {},
)

/**
 * Every device of yours that has a camera, one card each: its live picture with Full screen / Flip / Snapshot / Stop, or, when its camera
 * is off, the last picture dimmed (or the two steps) with Ask to start camera. Cameras that are on are opened as soon as this screen is up
 * (and closed again when it goes, unless something else was already showing them). The pairing buttons live under "+ Add device" once a
 * phone is connected.
 */
@Composable
fun WatchScreen(manager: MeshManager, server: SendServer, link: LinkInfo, a: WatchActions) {
    val s by manager.state.collectAsState()
    val tick by server.camTick.collectAsState()
    var clock by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1_000); clock++ } }
    val cams = remember(tick, clock) { server.cams.list() }
    val context = LocalContext.current
    // The newest picture from each camera, kept after it stops, so a card can show it dimmed instead of going blank.
    val last = remember { androidx.compose.runtime.mutableStateMapOf<String, CamRegistry.Cam>() }
    LaunchedEffect(cams) { cams.forEach { last[it.id] = it } }
    // Cameras you closed here: not reopened by themselves until you tap Watch.
    var stopped by remember { mutableStateOf(setOf<String>()) }
    val stoppedNow by androidx.compose.runtime.rememberUpdatedState(stopped)
    val devices = s.peers.filter { it.id in s.alive && (it.profile.camOn || Cap.Camera in it.profile.caps) }
    // Open every camera that is on, and close only what this screen opened.
    val opened = remember { mutableSetOf<String>() }
    // Asked again every few seconds, so a camera that was waiting for you to tap Allow on it shows up once you have.
    LaunchedEffect(Unit) {
        while (true) {
            val st = manager.state.value
            st.peers.filter { it.id in st.alive && it.profile.camOn && it.id !in st.viewing && it.id !in stoppedNow }.forEach { p -> opened += p.id; a.onWatch(p.id) }
            delay(5_000)
        }
    }
    DisposableEffect(Unit) { onDispose { opened.forEach(a.onStopWatching); opened.clear() } }
    var big by remember { mutableStateOf<String?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<DeviceCardView?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(toast) { if (toast != null) { delay(2_500); toast = null } }
    val now = System.currentTimeMillis()
    fun snapshot(label: String, cam: CamRegistry.Cam?) {
        toast = if (cam == null) "No picture to save yet" else CamSnapshot.save(context, label, cam.frame)?.let { "Saved to Pictures/Ultimate" } ?: "Couldn't save the picture"
    }
    val views = devices.map { p ->
        val cam = cams.firstOrNull { it.id == manager.camId(p.id) }
        DeviceCardView(p.id, manager.label(p), p.name,
            EasyCameras.card(p.profile.camOn, cam?.let { now - it.at }, p.id in stopped, refused = p.id in s.camOff),
            s.camNotes[p.id], p.id in s.asked)
    }
    val deviceCamIds = devices.map { manager.camId(it.id) }.toSet()

    androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(GridCells.Adaptive(300.dp), Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(a.onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                    Text("My cameras", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    if (link.phones.isNotEmpty()) AddDeviceButton(a.onShowCode) { scanning = true }
                }
            }
            // Not connected to anything yet: the two pairing buttons up front, and what to do.
            if (link.phones.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { ConnectStrip(link, a.onShowCode, { scanning = true }, onDark = false) }
                if (cams.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.Videocam, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                        Text("No phones connected yet", style = MaterialTheme.typography.titleMedium)
                        Text("Tap Show my code and scan it with the phone you want as a camera. It asks to start its camera, and appears here.",
                            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                    }
                }
            }
            items(views, key = { it.id }) { v ->
                val cam = cams.firstOrNull { it.id == manager.camId(v.id) } ?: last[manager.camId(v.id)]
                DeviceCard(v, cam, DeviceCardActions(
                    onOpen = { big = manager.camId(v.id) },
                    onAsk = { manager.askCamera(v.id) },
                    onFlip = { manager.flipCamera(v.id) },
                    onSnapshot = { snapshot(v.label, cam) },
                    onStop = { stopped = stopped + v.id; opened -= v.id; a.onStopWatching(v.id) },
                    onWatch = { stopped = stopped - v.id; opened += v.id; a.onWatch(v.id) },
                    onRename = { renaming = v },
                    onHub = { a.onOpenHub(v.id) },
                ), liveVideo = LiveTracks.tracks.collectAsState().value[v.id]?.video != null)
            }
            // Cameras that are not one of your phones (a browser or headset using the Cameras page).
            items(cams.filter { it.id !in deviceCamIds }, key = { it.id }) { cam -> CamTile(cam, onOpen = { big = cam.id }) }
        }
        if (scanning) CodeScanner(a.onScanned) { scanning = false }
        renaming?.let { v -> RenameDialog(v.label, v.model, onSave = { manager.setNickname(v.id, it); renaming = null }, onClose = { renaming = null }) }
        big?.let { id ->
            val cam = cams.firstOrNull { it.id == id }
            val v = views.firstOrNull { manager.camId(it.id) == id }
            if (cam == null) big = null else Box(Modifier.fillMaxSize().background(Color.Black)) {
                // Sharp live video with pinch to zoom when the call is up; the newest picture otherwise.
                if (v != null && LiveTracks.tracks.collectAsState().value[v.id]?.video != null) LiveVideo(v.id, Modifier.fillMaxSize(), fill = false, zoomable = true)
                else CamPicture(cam, Modifier.fillMaxSize(), ContentScale.Fit, sample = 1)
                Row(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ big = null }) { Icon(Icons.Rounded.Close, "Close", tint = Color.White) }
                    Text(v?.label ?: cam.name, color = Color.White, fontSize = 16.sp)
                }
                if (v != null) FeedToolbar(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp), full = true,
                    onFull = { big = null }, onFlip = { manager.flipCamera(v.id) }, onSnapshot = { snapshot(v.label, cam) },
                    onStop = { big = null; stopped = stopped + v.id; opened -= v.id; a.onStopWatching(v.id) })
            }
        }
        toast?.let { t ->
            Text(t, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp).clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.inverseSurface).padding(14.dp, 10.dp), color = MaterialTheme.colorScheme.inverseOnSurface)
        }
    } }
}

/** "+ Add device": the pairing buttons, out of the way once a phone is connected. */
@Composable
fun AddDeviceButton(onShowCode: () -> Unit, onScan: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton({ open = true }) { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Add device") }
        androidx.compose.material3.DropdownMenu(open, { open = false }) {
            androidx.compose.material3.DropdownMenuItem({ Text("Show my code") }, { open = false; onShowCode() }, leadingIcon = { Icon(Icons.Rounded.QrCode2, null) })
            androidx.compose.material3.DropdownMenuItem({ Text("Scan a code") }, { open = false; onScan() }, leadingIcon = { Icon(Icons.Rounded.QrCodeScanner, null) })
        }
    }
}

/** One device: name and one status, the picture (or what to do), and the buttons that make sense for that state. */
@Composable
fun DeviceCard(v: DeviceCardView, cam: CamRegistry.Cam?, a: DeviceCardActions, liveVideo: Boolean = false) {
    val live = v.card == EasyCameras.Card.LIVE
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(when (v.card) {
                    EasyCameras.Card.LIVE -> Color(0xFFFF5252); EasyCameras.Card.CONNECTING -> Color(0xFFFFB74D); else -> MaterialTheme.colorScheme.outline }))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(v.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(EasyCameras.cardStatus(v.card), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(a.onHub) { Text("Controls") }
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More for ${v.label}") }
                    androidx.compose.material3.DropdownMenu(menu, { menu = false }) {
                        androidx.compose.material3.DropdownMenuItem({ Text("Rename") }, { menu = false; a.onRename() }, leadingIcon = { Icon(Icons.Rounded.Edit, null) })
                    }
                }
            }
            Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(16.dp)).background(Color(0xFF111418))
                .then(if (live) Modifier.clickable(onClick = a.onOpen) else Modifier), contentAlignment = Alignment.Center) {
                if (liveVideo && v.card != EasyCameras.Card.OFF && v.card != EasyCameras.Card.STOPPED) LiveVideo(v.id, Modifier.fillMaxSize(), fill = true)
                else if (cam != null) {
                    CamPicture(cam, Modifier.fillMaxSize(), ContentScale.Crop, sample = 1)
                    if (!live) Box(Modifier.fillMaxSize().background(Color(0xB3000000)))
                }
                when (v.card) {
                    EasyCameras.Card.LIVE -> {
                        Row(Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x99000000)).padding(8.dp, 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFFF5252))); Spacer(Modifier.width(5.dp))
                            Text("LIVE", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        FeedToolbar(Modifier.align(Alignment.BottomCenter).padding(8.dp), full = false, onFull = a.onOpen, onFlip = a.onFlip, onSnapshot = a.onSnapshot, onStop = a.onStop)
                    }
                    EasyCameras.Card.CONNECTING -> Text(if (cam != null) "Reconnecting…" else "Connecting to ${v.label}…", color = Color.White)
                    EasyCameras.Card.STOPPED -> Text("Not watching", color = Color.White)
                    EasyCameras.Card.OFF -> if (cam != null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.VideocamOff, null, tint = Color.White)
                        Text("Camera off", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    } else Steps()
                }
            }
            when (v.card) {
                EasyCameras.Card.OFF -> {
                    Text(EasyCameras.offCue(v.label, v.asked), style = MaterialTheme.typography.bodyMedium)
                    if (v.asked) OutlinedButton(a.onAsk, Modifier.fillMaxWidth()) { Text("Try again") }
                    else Button(a.onAsk, Modifier.fillMaxWidth()) { Icon(Icons.Rounded.Videocam, null); Spacer(Modifier.width(8.dp)); Text("Start its camera") }
                }
                EasyCameras.Card.STOPPED -> Button(a.onWatch, Modifier.fillMaxWidth()) { Icon(Icons.Rounded.Visibility, null); Spacer(Modifier.width(8.dp)); Text("Watch") }
                else -> {}
            }
            v.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
    }
}

/** "1. Connected ✓ → 2. Waiting for camera": where you are with a phone whose camera is off. */
@Composable
private fun Steps() {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CheckCircle, null, Modifier.size(20.dp), tint = Color(0xFF69F0AE)); Spacer(Modifier.width(6.dp))
            Text("1. Connected", color = Color.White)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.HourglassTop, null, Modifier.size(20.dp), tint = Color(0xFFFFB74D)); Spacer(Modifier.width(6.dp))
            Text("2. Waiting for camera", color = Color.White)
        }
    }
}

/** Full screen, Flip camera, Snapshot, Stop: on the live picture. */
@Composable
fun FeedToolbar(modifier: Modifier, full: Boolean, onFull: () -> Unit, onFlip: () -> Unit, onSnapshot: () -> Unit, onStop: () -> Unit) {
    Row(modifier.clip(RoundedCornerShape(24.dp)).background(Color(0x99000000)).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onFull) { Icon(if (full) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, if (full) "Exit full screen" else "Full screen", tint = Color.White) }
        IconButton(onFlip) { Icon(Icons.Rounded.Cameraswitch, "Flip camera", tint = Color.White) }
        IconButton(onSnapshot) { Icon(Icons.Rounded.PhotoCamera, "Snapshot", tint = Color.White) }
        IconButton(onStop) { Icon(Icons.Rounded.Stop, "Stop watching", tint = Color.White) }
    }
}

/** Your name for a device ("Desk cam"); empty goes back to its model name. */
@Composable
fun RenameDialog(current: String, model: String, onSave: (String) -> Unit, onClose: () -> Unit) {
    var text by remember { mutableStateOf(current) }
    androidx.compose.material3.AlertDialog(onClose,
        title = { Text("Name this device") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.OutlinedTextField(text, { text = it.take(DeviceNames.MAX_NICKNAME) }, singleLine = true, label = { Text("Name") }, placeholder = { Text("Desk cam, Living room…") })
                Text("Model: ${DeviceNames.friendly(model)}. Leave empty to use it.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton({ onSave(text) }) { Text("Save") } },
        dismissButton = { TextButton(onClose) { Text("Cancel") } })
}

/** "Galaxy Z Fold6 wants to use this phone as a camera": the in-app ask. Start is your tap on this phone; nothing starts without it. */
@Composable
fun CameraAskDialog(who: String, onStart: () -> Unit, onNotNow: () -> Unit) {
    androidx.compose.material3.AlertDialog(onNotNow,
        icon = { Icon(Icons.Rounded.Videocam, null) },
        title = { Text("Use this phone as a camera?") },
        text = { Text("$who wants to see this phone's camera. You'll see the picture here and who is watching, and you can stop it any time.") },
        confirmButton = { Button(onStart) { Text("Start camera") } },
        dismissButton = { TextButton(onNotNow) { Text("Not now") } })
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

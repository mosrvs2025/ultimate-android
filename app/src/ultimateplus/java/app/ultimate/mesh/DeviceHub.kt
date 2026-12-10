package app.ultimate.mesh

import android.content.ClipboardManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.unit.sp
import app.ultimate.mesh.home.CameraQuality
import app.ultimate.send.CamRegistry

/** Everything one device's hub shows, from the mesh state. */
data class HubView(
    val label: String, val status: String, val alive: Boolean,
    val camOn: Boolean, val watching: Boolean, val liveVideo: Boolean, val picture: CamRegistry.Cam?,
    val quality: CameraQuality?, val muted: Boolean, val asked: Boolean, val camNote: String?,
    val torchLit: Boolean, val ringing: Boolean, val recording: Boolean,
    val battery: Int?, val distance: String?, val health: String?, val about: String,
)

class HubActions(
    val onClose: () -> Unit, val onRename: () -> Unit,
    val onWatch: (Boolean) -> Unit, val onAskCamera: () -> Unit, val onStopCamera: () -> Unit,
    val onQuality: (CameraQuality) -> Unit, val onMute: (Boolean) -> Unit, val onFlip: () -> Unit, val onSnapshot: () -> Unit,
    val onTorch: (Boolean) -> Unit, val onRing: (Boolean) -> Unit, val onSay: (String) -> Unit, val onClip: (String) -> Unit,
    val onRange: () -> Unit, val onRecord: (Boolean) -> Unit,
)

/**
 * One device, everything you can do with it in one place: its camera (sharp live video you can open full screen and zoom, with quality,
 * sound, flip, snapshot and stop right on it), then Controls, Talk and Sensors. Every button shows what is really on over there.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeviceHub(p: MeshNode.Peer, v: HubView, a: HubActions, extra: @Composable () -> Unit = {}) {
    val context = LocalContext.current
    val lends = p.profile.lends
    val hasCam = Cap.Camera in p.profile.caps
    var full by rememberSaveable(p.id) { mutableStateOf(false) }
    var saying by rememberSaveable(p.id) { mutableStateOf(false) }
    var say by rememberSaveable(p.id) { mutableStateOf("") }
    androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(a.onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                Box(Modifier.size(10.dp).clip(CircleShape).background(if (v.alive) Color(0xFF4CAF50) else Color(0xFF9E9E9E)))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(v.label, style = MaterialTheme.typography.titleLarge, maxLines = 1)
                    Text(v.status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More for ${v.label}") }
                    DropdownMenu(menu, { menu = false }) { DropdownMenuItem({ Text("Rename") }, { menu = false; a.onRename() }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }) }
                }
            }
            if (!v.alive) {
                Text("Out of reach. It comes back here by itself when it's on the same Wi-Fi with Octopus Mesh on.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
                return@Column
            }
            // ---- Camera ----
            if (hasCam || v.camOn) {
                Section("Camera")
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(18.dp)).background(Color(0xFF111418))
                        .clickable(enabled = v.watching) { full = true }, contentAlignment = Alignment.Center) {
                        when {
                            v.watching && v.liveVideo -> LiveVideo(p.id, Modifier.fillMaxSize(), fill = true)
                            v.watching && v.picture != null -> InlinePicture(v.picture)
                            v.watching -> Text("Connecting to its camera…", color = Color.White)
                            v.camOn -> Button({ a.onWatch(true) }) { Icon(Icons.Rounded.Visibility, null); Spacer(Modifier.width(8.dp)); Text("View camera") }
                            else -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Rounded.VideocamOff, null, tint = Color.White)
                                Text("Camera off", color = Color.White, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                        if (v.watching) {
                            Row(Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x99000000)).padding(8.dp, 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFFF5252))); Spacer(Modifier.width(5.dp))
                                Text("LIVE", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            PlayerBar(Modifier.align(Alignment.BottomCenter).padding(8.dp), v, full = false, onFull = { full = true }, a = a)
                        }
                    }
                    if (v.watching) QualityChips(v.quality, a.onQuality)
                    if (v.camOn) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (v.watching) OutlinedButton({ a.onWatch(false) }) { Icon(Icons.Rounded.VisibilityOff, null); Spacer(Modifier.width(6.dp)); Text("Hide here") }
                        OutlinedButton(a.onStopCamera) { Icon(Icons.Rounded.Stop, null); Spacer(Modifier.width(6.dp)); Text("Stop its camera") }
                    } else if (hasCam) {
                        Text(app.ultimate.mesh.home.EasyCameras.offCue(v.label, v.asked), style = MaterialTheme.typography.bodyMedium)
                        Button(a.onAskCamera, Modifier.fillMaxWidth()) { Icon(Icons.Rounded.Videocam, null); Spacer(Modifier.width(8.dp)); Text(if (v.asked) "Ask again" else "Ask to start camera") }
                        Text("Only someone at ${v.label} can start its camera: that's on purpose, so a phone never starts filming without a tap on it.",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    v.camNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    v.health?.let { Text("Camera: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            // ---- Controls ----
            Section("Controls")
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile(if (v.torchLit) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff, if (v.torchLit) "Flashlight on" else "Flashlight", v.torchLit, lends, lit = Color(0xFFFFC107)) { a.onTorch(!v.torchLit) }
                Tile(Icons.Rounded.NotificationsActive, if (v.ringing) "Stop ringing" else "Ring it", v.ringing, lends, lit = Color(0xFFFF7043)) { a.onRing(!v.ringing) }
            }
            // ---- Talk ----
            Section("Talk")
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile(Icons.Rounded.RecordVoiceOver, "Say something", saying, lends) { saying = !saying }
                Tile(Icons.Rounded.ContentPaste, "Send clipboard", false, true) {
                    val text = RemoteMath.clip(context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context))
                    if (text != null) a.onClip(text) else android.widget.Toast.makeText(context, "Your clipboard is empty: copy something first", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            AnimatedVisibility(saying && lends) {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(say, { say = it.take(Cmd.SAY_MAX) }, Modifier.weight(1f), singleLine = true, label = { Text("Say out loud on ${v.label}") })
                    TextButton({ a.onSay(say); say = ""; saying = false }, enabled = say.isNotBlank()) { Text("Say") }
                }
            }
            // ---- Sensors ----
            Section("Sensors")
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                v.battery?.let { b -> Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.BatteryFull, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Battery $b%") } }
                v.distance?.let { d -> Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.Straighten, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(d) } }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (p.profile.canRange) Tile(Icons.Rounded.Straighten, "Measure distance", false, true, onClick = a.onRange)
                    if (p.profile.canRecordMotion) Tile(Icons.Rounded.DirectionsRun, if (v.recording) "Recording… Stop" else "Record motion", v.recording, true, lit = Color(0xFFFF5252)) { a.onRecord(!v.recording) }
                }
                Text(v.about, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { extra() }
            if (!lends) Text("To use the flashlight, ring, speak, measure or record on ${v.label}: on that phone, Octopus Mesh → turn on \"Lend this phone to my other devices\".",
                Modifier.padding(16.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
        }
        // Full screen: the whole picture, pinch to zoom and drag to look around, the same controls on top.
        if (full && v.watching) Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (v.liveVideo) LiveVideo(p.id, Modifier.fillMaxSize(), fill = false, zoomable = true)
            else v.picture?.let { ZoomPicture(it) }
            Row(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ full = false }) { Icon(Icons.Rounded.Close, "Close full screen", tint = Color.White) }
                Text(v.label, color = Color.White, fontSize = 16.sp)
            }
            Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                QualityChips(v.quality, a.onQuality, onDark = true)
                PlayerBar(Modifier, v, full = true, onFull = { full = false }, a = a)
            }
        }
    } }
}

@Composable
private fun Section(title: String) {
    Text(title, Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

/** Sound, flip, snapshot, full screen: right on the picture. */
@Composable
private fun PlayerBar(modifier: Modifier, v: HubView, full: Boolean, onFull: () -> Unit, a: HubActions) {
    Row(modifier.clip(RoundedCornerShape(24.dp)).background(Color(0x99000000)).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ a.onMute(!v.muted) }) { Icon(if (v.muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp, if (v.muted) "Turn sound on" else "Mute sound", tint = Color.White) }
        IconButton(a.onFlip) { Icon(Icons.Rounded.Cameraswitch, "Flip camera", tint = Color.White) }
        IconButton(a.onSnapshot) { Icon(Icons.Rounded.PhotoCamera, "Snapshot", tint = Color.White) }
        IconButton(onFull) { Icon(if (full) Icons.Rounded.Close else Icons.Rounded.Fullscreen, if (full) "Exit full screen" else "Full screen", tint = Color.White) }
    }
}

/** Low / Standard / High for that camera, changed while it runs: the fix for a blurry picture is one tap. */
@Composable
fun QualityChips(current: CameraQuality?, onPick: (CameraQuality) -> Unit, onDark: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!onDark) Text("Quality", style = MaterialTheme.typography.labelLarge)
        CameraQuality.entries.forEach { q ->
            val name = q.label.substringBefore(" (")
            FilterChip(current == q, { onPick(q) }, label = { Text(name) },
                colors = if (onDark) FilterChipDefaults.filterChipColors(containerColor = Color(0x99000000), labelColor = Color.White) else FilterChipDefaults.filterChipColors())
        }
    }
}

/** A still picture, full screen, with pinch to zoom (when live video isn't available). */
@Composable
private fun ZoomPicture(cam: CamRegistry.Cam) {
    var scale by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize()
        .pointerInput(Unit) { detectTransformGestures { _, p, z, _ -> scale = (scale * z).coerceIn(1f, 5f); pan = if (scale == 1f) Offset.Zero else pan + p } }
        .graphicsLayer { scaleX = scale; scaleY = scale; translationX = pan.x; translationY = pan.y }) { InlinePicture(cam, fit = true) }
}

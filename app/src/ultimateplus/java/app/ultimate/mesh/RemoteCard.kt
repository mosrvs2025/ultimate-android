package app.ultimate.mesh

import android.content.ClipboardManager
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.send.CamRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What one device's remote shows: everything comes from the mesh state, so every button reflects what is really happening there. */
data class RemoteView(
    val alive: Boolean, val watching: Boolean, val torchLit: Boolean, val ringing: Boolean,
    /** The newest picture from its camera while you are watching it, shown right in the card. */
    val picture: CamRegistry.Cam?,
)

class RemoteActions(
    val onWatch: () -> Unit, val onAskCamera: () -> Unit, val onTorch: (Boolean) -> Unit, val onRing: (Boolean) -> Unit,
    val onSay: (String) -> Unit, val onClip: (String) -> Unit, val onRange: () -> Unit, val onRecord: () -> Unit,
)

/**
 * One of your other devices, as a remote: its camera live in the card, and big buttons that light up while they are on (the flashlight
 * stays lit while it is really on over there, even if someone turns it off there). Everything here shows a notice on the other device.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemoteCard(p: MeshNode.Peer, v: RemoteView, status: String, bandNote: String?, a: RemoteActions) {
    val context = LocalContext.current
    var saying by rememberSaveable(p.id) { mutableStateOf(false) }
    var say by rememberSaveable(p.id) { mutableStateOf("") }
    val lends = p.profile.lends
    val hasCam = Cap.Camera in p.profile.caps
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(if (v.alive) Color(0xFF4CAF50) else Color(0xFF9E9E9E)))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium)
                    Text(status + (bandNote?.let { " · $it" } ?: ""), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // Its camera, right here.
            AnimatedVisibility(v.watching) {
                Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(16.dp)).background(Color.Black).clickable(onClick = a.onWatch), contentAlignment = Alignment.Center) {
                    val cam = v.picture
                    if (cam == null) Text("Connecting to its camera…", color = Color.White)
                    else {
                        InlinePicture(cam)
                        Row(Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x99000000)).padding(8.dp, 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFFF5252))); Spacer(Modifier.width(5.dp))
                            Text("LIVE", color = Color.White, fontSize = 11.sp)
                        }
                    }
                }
            }
            if (!v.alive) Text("Out of reach. It comes back here by itself when it's on the same Wi-Fi with Octopus Mesh on.", style = MaterialTheme.typography.bodySmall)
            else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (p.profile.camOn) Tile(if (v.watching) Icons.Rounded.VideocamOff else Icons.Rounded.Videocam, if (v.watching) "Hide camera" else "View camera", v.watching, true, onClick = a.onWatch)
                    else if (hasCam) Tile(Icons.Rounded.Videocam, "Ask to start camera", false, true, onClick = a.onAskCamera)
                    Tile(if (v.torchLit) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff, if (v.torchLit) "Flashlight on" else "Flashlight", v.torchLit, lends,
                        lit = Color(0xFFFFC107)) { a.onTorch(!v.torchLit) }
                    Tile(Icons.Rounded.NotificationsActive, if (v.ringing) "Stop ringing" else "Ring it", v.ringing, lends, lit = Color(0xFFFF7043)) { a.onRing(!v.ringing) }
                    Tile(Icons.Rounded.RecordVoiceOver, "Say something", saying, lends) { saying = !saying }
                    Tile(Icons.Rounded.ContentPaste, "Send clipboard", false, true) {
                        val text = RemoteMath.clip(context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context))
                        if (text != null) a.onClip(text) else android.widget.Toast.makeText(context, "Your clipboard is empty: copy something first", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    if (p.profile.canRange) Tile(Icons.Rounded.Straighten, "Distance", false, true, onClick = a.onRange)
                    if (p.profile.canRecordMotion) Tile(Icons.Rounded.DirectionsRun, "Record motion", false, true, onClick = a.onRecord)
                }
                AnimatedVisibility(saying && lends) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(say, { say = it.take(Cmd.SAY_MAX) }, Modifier.weight(1f), singleLine = true, label = { Text("Say out loud on ${p.name}") })
                        TextButton({ a.onSay(say); say = ""; saying = false }, enabled = say.isNotBlank()) { Text("Say") }
                    }
                }
                if (!lends) Text("To use the flashlight, ring or speak on ${p.name}: on that phone, Octopus Mesh → turn on \"Lend this phone to my other devices\".",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                if (p.profile.camOn) cameraHealthLine(p.profile.health)?.let { Text("Camera: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text(p.profile.describe(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** A big square button: lit while its thing is on over there, dimmed when that device doesn't allow it. */
@Composable
internal fun Tile(icon: ImageVector, label: String, on: Boolean, enabled: Boolean, lit: Color = MaterialTheme.colorScheme.primary, onClick: () -> Unit) {
    val bg by animateColorAsState(when { on -> lit; else -> MaterialTheme.colorScheme.surfaceVariant }, label = "tile")
    val fg = when { on -> Color(0xFF1A1300); enabled -> MaterialTheme.colorScheme.onSurfaceVariant; else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f) }
    Column(Modifier.width(88.dp).clip(RoundedCornerShape(18.dp)).background(bg).clickable(enabled = enabled, onClick = onClick)
        .semantics { role = Role.Button; stateDescription = if (on) "On" else "Off" }.padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(28.dp))
        Text(label, color = fg, fontSize = 12.sp, lineHeight = 14.sp, textAlign = TextAlign.Center, maxLines = 2)
    }
}

@Composable
internal fun InlinePicture(cam: CamRegistry.Cam, fit: Boolean = false) {
    var bmp by remember(cam.id) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(cam.at) {
        val decoded = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(cam.frame, 0, cam.frame.size, BitmapFactory.Options().apply { inSampleSize = if (fit) 1 else 2 })?.asImageBitmap() }
        if (decoded != null) bmp = decoded
    }
    bmp?.let { Image(it, "Camera: ${cam.name}", Modifier.fillMaxSize(), contentScale = if (fit) ContentScale.Fit else ContentScale.Crop) }
}

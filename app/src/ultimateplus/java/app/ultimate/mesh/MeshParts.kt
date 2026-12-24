package app.ultimate.mesh

import app.ultimate.core.glassFill
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

/** One of your devices on the overview: name, how it is right now, and a chevron that says "tap me". */
@Composable
fun DeviceRow(label: String, line: String, alive: Boolean, live: Boolean, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp))
        .glassFill(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onOpen).padding(14.dp, 12.dp)
        .semantics { role = Role.Button }, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(when { live -> Color(0xFFFF5252); alive -> Color(0xFF4CAF50); else -> Color(0xFF9E9E9E) }))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (live) { Icon(Icons.Rounded.Videocam, "Live", tint = Color(0xFFFF5252)); Spacer(Modifier.width(6.dp)) }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Open $label", tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A section that folds: a filled card with a title, what's inside, and a chevron that turns when it opens. */
@Composable
fun Accordion(title: String, inside: String, open: Boolean, onToggle: () -> Unit) {
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp))
        .background(MaterialTheme.colorScheme.secondaryContainer).clickable(onClick = onToggle).padding(16.dp, 12.dp)
        .semantics { role = Role.Button; stateDescription = if (open) "Open" else "Closed" }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(inside, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Icon(Icons.Rounded.ExpandMore, if (open) "Close $title" else "Open $title", Modifier.rotate(turn), tint = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

/** How long a short message stays up. */
const val TOAST_MS = 4_000L

/** The newest short message, at the bottom, for a few seconds: never a banner that stays and follows you to other screens. */
@Composable
fun MeshToast(toast: Pair<String, Long>?, onGone: () -> Unit) {
    val t = toast ?: return
    val left = TOAST_MS - (System.currentTimeMillis() - t.second)
    LaunchedEffect(t) { delay(left.coerceAtLeast(0)); onGone() }
    if (left <= 0) return
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Text(t.first, Modifier.navigationBarsPadding().padding(20.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.inverseSurface)
            .clickable(onClick = onGone).padding(16.dp, 12.dp), color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.bodyMedium)
    }
}

/** The camera's own settings (name, quality, sound, approved viewers), behind the gear on the camera screen. */
@Composable
fun CameraSettingsDialog(onClose: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClose) { Icon(Icons.Rounded.Close, "Close settings") }
                    Text("Camera settings", style = MaterialTheme.typography.titleLarge)
                }
                content()
                Spacer(Modifier.padding(16.dp))
            }
        }
    }
}

package app.ultimate.mesh

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import app.ultimate.core.alive.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.ultimate.mesh.home.ArmProblem
import app.ultimate.mesh.home.CameraHealth
import app.ultimate.mesh.home.CameraQuality
import app.ultimate.mesh.home.CameraState
import app.ultimate.mesh.home.CameraStatus
import app.ultimate.mesh.home.LinkQuality
import app.ultimate.mesh.home.NetworkPolicy
import app.ultimate.mesh.home.RestoreNotice
import app.ultimate.mesh.home.ThermalLevel
import app.ultimate.mesh.home.ViewerGrants

/** What the camera card tells the rest of the screen. Every one comes from a tap on this phone. */
class CameraModeActions(
    val onArm: () -> Unit = {}, val onStop: () -> Unit = {},
    val onName: (String) -> Unit = {}, val onQuality: (CameraQuality) -> Unit = {}, val onAudio: (Boolean) -> Unit = {}, val onAway: (Boolean) -> Unit = {},
    val onApprove: (String) -> Unit = {}, val onRevoke: (String) -> Unit = {}, val onForget: (String) -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    /** Approved viewers allowed to start this camera from their phone, and the switch that changes it (a tap here only). */
    val starters: Set<String> = emptySet(), val onMayStart: (String, Boolean) -> Unit = { _, _ -> },
    /** Whether Android lets this phone start its camera from the background ("Display over other apps"), and the button that opens that setting. */
    val canStartInBackground: Boolean = true, val onAllowBackgroundStart: () -> Unit = {},
)

/**
 * Camera mode: this phone as a home camera. Off until the owner taps Arm here; when armed it shows its state (Live, Reconnecting, Offline,
 * Error), its health, who is watching and which viewers are approved, with one Stop button. Settings can only be changed while stopped.
 * Audio is off unless switched on, and only devices on the same Wi-Fi can watch unless "Away from home too" is switched on.
 */
@Composable
fun CameraModeCard(status: CameraStatus, grants: List<ViewerGrants.Grant>, problems: List<ArmProblem>, viewerCode: String, actions: CameraModeActions, modifier: Modifier = Modifier) {
    val st = status.state
    val armed = st.armed
    Column(modifier.fillMaxWidth().padding(16.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Camera mode", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            StateChip(st)
        }
        Text("Turns this phone into a camera your other phones can watch. It starts when you tap Arm here, or from one of your phones you allow below; never by itself after a restart. A notification stays up while it is on, says who is watching, and has Stop.",
            style = MaterialTheme.typography.labelSmall)

        if (!armed && status.restore is RestoreNotice.Interrupted) Banner("Camera was stopped — tap to re-arm. It was running when Ultimate+ or the phone was shut down, and it never restarts by itself.", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer) {
            TextButton(actions.onArm) { Text("Re-arm") }
        }
        (st as? CameraState.Error)?.let { Banner("Camera stopped: ${it.message}", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer) }
        problems.forEach { p ->
            Banner(p.message, MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer) {
                if (p == ArmProblem.CAMERA_PERMISSION || p == ArmProblem.MIC_PERMISSION || p == ArmProblem.NOTIFICATIONS_BLOCKED) TextButton(actions.onOpenSettings) { Text("Settings") }
            }
        }

        // Settings: changeable only while the camera is off, so sound and quality never change under a viewer.
        OutlinedTextField(status.config.name, actions.onName, label = { Text("Camera name (shown to viewers)") }, singleLine = true, enabled = !armed, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CameraQuality.entries.forEach { q -> FilterChip(status.config.quality == q, { actions.onQuality(q) }, label = { Text(q.label.substringBefore(" (")) }, enabled = !armed) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Include sound", style = MaterialTheme.typography.bodyMedium)
                Text(if (status.config.audio) "On: the microphone is used while the camera is on, and the notification says so." else "Off (default): the microphone is never opened.", style = MaterialTheme.typography.labelSmall)
            }
            Switch(status.config.audio, actions.onAudio, enabled = !armed)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val away = status.config.policy == NetworkPolicy.PRIVATE_NETWORK
                Text("Away from home too", style = MaterialTheme.typography.bodyMedium)
                Text(if (away) "On: the devices you allow below can also watch over your Tailscale, from anywhere. The picture goes straight between your devices, never through a server of Ultimate's."
                    else "Off (default): only devices on this Wi-Fi can watch. To watch from work or on a trip, put Tailscale on both phones and switch this on.", style = MaterialTheme.typography.labelSmall)
            }
            Switch(status.config.policy == NetworkPolicy.PRIVATE_NETWORK, actions.onAway, Modifier.semantics { contentDescription = "Away from home too" }, enabled = !armed)
        }

        if (armed) Button(actions.onStop, Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Stop camera") }
        else Button(actions.onArm, Modifier.fillMaxWidth()) { Text(if (st is CameraState.Error) "Arm camera again" else "Arm camera") }

        if (armed) {
            val v = status.viewers
            Text(if (v.isEmpty()) "Nobody is watching right now." else v.joinToString(", ") + (if (v.size == 1) " is watching." else " are watching."), style = MaterialTheme.typography.bodyMedium)
            (st as? CameraState.Reconnecting)?.let { Text("Lost the link (${it.reason}). Trying again, try ${it.attempt}.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary) }
            (st as? CameraState.Offline)?.let { Text("No Wi-Fi. The camera stays open and reconnects as soon as the network is back.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary) }
            HealthPanel(status.health)
        }

        Viewers(grants, actions, viewerCode)
    }
}

@Composable private fun StateChip(st: CameraState) {
    val (bg, fg) = when (st) {
        is CameraState.Live -> Color(0xFF1B5E20) to Color.White
        is CameraState.Reconnecting, is CameraState.Offline, CameraState.Starting -> Color(0xFF8A5A00) to Color.White
        is CameraState.Error -> MaterialTheme.colorScheme.error to MaterialTheme.colorScheme.onError
        CameraState.Stopped -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(st.label, Modifier.background(bg, RoundedCornerShape(50)).padding(12.dp, 4.dp), color = fg, style = MaterialTheme.typography.labelMedium)
}

@Composable private fun Banner(text: String, bg: Color, fg: Color, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().background(bg, RoundedCornerShape(12.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), color = fg, style = MaterialTheme.typography.bodySmall)
        action()
    }
}

/** Battery, charging, temperature, link quality, uptime, last error, and what the camera is capturing (lowered when the phone is hot). */
@Composable fun HealthPanel(h: CameraHealth, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("Camera health", style = MaterialTheme.typography.titleSmall)
        HealthRow("Battery", h.batteryPct?.let { "$it%" + if (h.charging == true) " · charging" else if (h.charging == false) " · on battery" else "" } ?: "unknown")
        HealthRow("Temperature", (h.tempC?.let { "%.1f °C".format(java.util.Locale.ROOT, it) } ?: "unknown") + " · " + h.thermal.label.lowercase())
        HealthRow("Connection", h.link.label)
        HealthRow("Running for", CameraHealth.uptimeText(h.uptimeMs))
        HealthRow("Capturing", h.profile?.let { "${it.width}×${it.height} at ${it.fps} fps" + if (h.throttled) " (lowered: the phone is warm)" else "" } ?: "—")
        HealthRow("Last problem", h.lastError ?: "none")
    }
}

@Composable private fun HealthRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(0.4f), style = MaterialTheme.typography.labelMedium)
        Text(value, Modifier.weight(0.6f), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable private fun Viewers(grants: List<ViewerGrants.Grant>, actions: CameraModeActions, viewerCode: String) {
    Text("Who can watch", style = MaterialTheme.typography.titleSmall)
    Text("Only phones you approve here can watch. A phone that asks appears below with its code; check that the code matches the one on that phone's Octopus Mesh screen, then approve it. Remove a phone at any time to cut it off at once.", style = MaterialTheme.typography.labelSmall)
    if (grants.isEmpty()) Text("No phone has asked yet.", style = MaterialTheme.typography.bodySmall)
    grants.forEach { g ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(g.name, style = MaterialTheme.typography.bodyMedium)
                Text("${g.fingerprint} · " + when (g.state) { ViewerGrants.State.PENDING -> "waiting for your approval"; ViewerGrants.State.APPROVED -> "approved"; ViewerGrants.State.REVOKED -> "removed" },
                    style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
            }
            when (g.state) {
                ViewerGrants.State.PENDING -> { TextButton({ actions.onForget(g.fingerprint) }) { Text("Deny") }; Button({ actions.onApprove(g.fingerprint) }) { Text("Approve") } }
                ViewerGrants.State.APPROVED -> OutlinedButton({ actions.onRevoke(g.fingerprint) }) { Text("Remove") }
                ViewerGrants.State.REVOKED -> TextButton({ actions.onForget(g.fingerprint) }) { Text("Forget") }
            }
        }
        if (g.state == ViewerGrants.State.APPROVED) {
            val on = g.fingerprint in actions.starters
            Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Can start this camera", style = MaterialTheme.typography.bodySmall)
                    Text(if (on) "${g.name} can turn this camera on without asking. The notification still shows here." else "Off: ${g.name} has to ask, and you tap Start here.",
                        style = MaterialTheme.typography.labelSmall)
                }
                Switch(on, { actions.onMayStart(g.fingerprint, it) })
            }
            if (on && !actions.canStartInBackground) Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("While Ultimate+ is closed, Android also needs \"Display over other apps\" for this.", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                TextButton(actions.onAllowBackgroundStart) { Text("Allow") }
            }
        }
    }
    Text("This phone's viewer code: $viewerCode", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
}

/** One line of a peer's camera health, for the viewing phone. Null when the peer sends none. */
fun cameraHealthLine(h: CameraHealth?): String? = h?.let {
    listOfNotNull(
        it.batteryPct?.let { b -> "battery $b%" + if (it.charging == true) " (charging)" else "" },
        it.tempC?.let { t -> "%.0f °C".format(java.util.Locale.ROOT, t) + if (it.thermal != ThermalLevel.NORMAL) " · ${it.thermal.label.lowercase()}" else "" },
        "link ${it.link.label.lowercase()}".takeIf { _ -> it.link != LinkQuality.NONE },
        "up ${CameraHealth.uptimeText(it.uptimeMs)}",
        it.lastError?.let { e -> "last problem: $e" },
    ).joinToString(" · ")
}

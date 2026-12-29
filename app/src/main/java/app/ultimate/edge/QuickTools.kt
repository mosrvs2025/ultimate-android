package app.ultimate.edge

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.Liquid
import kotlin.math.roundToInt

/** What Quick tools shows. Plain values, read once when it opens and updated by the toggles themselves. */
data class QuickToolsState(
    val brightness: Float = 0.6f, val volume: Float = 0.4f, val canWriteSettings: Boolean = true, val auto: Boolean = false, val playing: Boolean = false,
    val torch: Boolean = false, val muted: Boolean = false, val rotationLocked: Boolean = false, val quiet: Boolean = false, val timeoutMs: Long = 60_000,
    val tools: List<QuickTool> = QuickTool.FIRST,
)

/** Every button Quick tools can have. [honest] is said for the ones Android doesn't let apps switch directly. */
enum class QuickTool(val label: String, val icon: ImageVector, val honest: String = "") {
    Wifi("Wi-Fi", Icons.Rounded.Wifi, "opens the Wi-Fi panel"),
    Mute("Vibrate", Icons.Rounded.Vibration),
    Bluetooth("Bluetooth", Icons.Rounded.Bluetooth, "opens Bluetooth"),
    Rotation("Rotate", Icons.Rounded.ScreenRotation),
    Notifications("Alerts", Icons.Rounded.Notifications),
    Screenshot("Screenshot", Icons.Rounded.Screenshot),
    Lock("Lock", Icons.Rounded.ScreenLockPortrait),
    Torch("Torch", Icons.Rounded.FlashlightOn),
    Quiet("Quiet", Icons.Rounded.Bedtime),
    Record("Record", Icons.Rounded.Videocam),
    Timeout("Screen off", Icons.Rounded.Timer),
    Close("Close", Icons.Rounded.Close),
    Split("Split", Icons.Rounded.VerticalSplit),
    Settings("Quick set", Icons.Rounded.Tune),
    Power("Power", Icons.Rounded.PowerSettingsNew),
    Apps("Apps", Icons.Rounded.Apps),
    Note("Note", Icons.Rounded.EditNote),
    Terminal("Terminal", Icons.Rounded.Terminal);

    companion object {
        /** The twelve it starts with, in the order of One Hand Operation +'s. */
        val FIRST = entries.take(12)
        fun read(s: String?): List<QuickTool> = s?.split(',')?.mapNotNull { n -> entries.firstOrNull { it.name == n } }?.distinct()?.takeIf { it.size == FIRST.size } ?: FIRST
        fun write(l: List<QuickTool>) = l.joinToString(",") { it.name }
        /** [new] goes where [old] was. If it already had a place, the two change places. */
        fun put(l: List<QuickTool>, old: QuickTool, new: QuickTool) = l.map { when (it) { old -> new; new -> old; else -> it } }
    }
}

/** How long the screen stays on: the steps the button goes through, and how it says them. Pure. */
object ScreenTimeout {
    val STEPS = listOf(30_000L, 60_000L, 120_000L, 300_000L, 600_000L)
    fun next(ms: Long) = STEPS.firstOrNull { it > ms } ?: STEPS.first()
    fun says(ms: Long) = if (ms < 60_000) "${ms / 1000} s" else if (ms < 3_600_000) "${ms / 60_000} min" else "Stays on"
}

/** Everything by the thumb: light, sound and music on top, twelve buttons under it. It comes out of the edge you swiped, level with your finger. Hold a button to put another in its place. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuickToolsPanel(
    state: QuickToolsState, colour: Color, edge: Edge = Edge.RIGHT, fingerY: Float = 0f, moving: Boolean = true,
    onBrightness: (Float) -> Unit = {}, onVolume: (Float) -> Unit = {}, onAuto: () -> Unit = {}, onVolumePanel: () -> Unit = {}, onAllowBrightness: () -> Unit = {}, onGear: () -> Unit = {},
    onMedia: (Int) -> Unit = {}, onScroll: (up: Boolean) -> Unit = {}, onSwap: (QuickTool, QuickTool) -> Unit = { _, _ -> }, onTool: (QuickTool) -> Unit = {},
) {
    val right = edge == Edge.RIGHT; val come = remember { Animatable(if (moving) 0f else 1f) }; LaunchedEffect(Unit) { come.animateTo(1f, spring(0.74f, 620f)) }
    var swapping by remember { mutableStateOf<QuickTool?>(null) }
    Column(
        Modifier.layout { m, c ->
            val gap = 12.dp.roundToPx(); val end = 44.dp.roundToPx(); val p = m.measure(c.copy(minWidth = 0, minHeight = 0))
            layout(c.maxWidth, c.maxHeight) { p.place(if (right) c.maxWidth - p.width - gap else gap, (fingerY - p.height * 0.45f).roundToInt().coerceIn(end, maxOf(end, c.maxHeight - p.height - end))) }
        }.graphicsLayer { transformOrigin = TransformOrigin(if (right) 1f else 0f, 0.45f); val s = 0.55f + 0.45f * come.value; scaleX = s; scaleY = s; alpha = come.value.coerceIn(0f, 1f) }
            .width(312.dp).clip(RoundedCornerShape(30.dp)).background(Color(0xF2141A24)).border(1.dp, colour.copy(alpha = 0.35f), RoundedCornerShape(30.dp)).pointerInput(Unit) { detectTapGestures { } }.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Round(if (state.auto) Icons.Rounded.BrightnessAuto else Icons.Rounded.BrightnessMedium, if (state.auto) "Adaptive brightness, on" else "Adaptive brightness, off", state.auto, colour, 42, onAuto)
            if (!state.canWriteSettings) Text("Allow brightness", color = Color(0xFF0A0E14), fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(50)).background(colour).clickable(onClick = onAllowBrightness).padding(vertical = 10.dp))
            else GooSlider(state.brightness, colour, Modifier.weight(1f), "Brightness", onBrightness)
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0x0FFFFFFF)).border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(24.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Round(Icons.AutoMirrored.Rounded.VolumeUp, "All volumes", false, colour, 38, onVolumePanel); GooSlider(state.volume, colour, Modifier.weight(1f), "Volume", onVolume)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Key(Icons.Rounded.SkipPrevious, "Previous track") { onMedia(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
                Key(if (state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (state.playing) "Pause" else "Play") { onMedia(android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }
                Key(Icons.Rounded.SkipNext, "Next track") { onMedia(android.view.KeyEvent.KEYCODE_MEDIA_NEXT) }
                Key(Icons.Rounded.KeyboardArrowUp, "To the top of the page") { onScroll(true) }
                Key(Icons.Rounded.KeyboardArrowDown, "To the bottom of the page") { onScroll(false) }
            }
        }
        val old = swapping
        if (old != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Text("What goes where ${old.label} is?", color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f)); Text("Back", color = colour, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(50)).clickable { swapping = null }.padding(8.dp))
        }
        (if (old != null) QuickTool.entries.filter { it != old } else state.tools).chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { t ->
                    val on = old == null && when (t) { QuickTool.Torch -> state.torch; QuickTool.Mute -> state.muted; QuickTool.Rotation -> !state.rotationLocked; QuickTool.Quiet -> state.quiet; else -> false }
                    val says = if (t == QuickTool.Timeout && old == null) ScreenTimeout.says(state.timeoutMs) else t.label
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                        .combinedClickable(onLongClickLabel = "Put another button here", onLongClick = { if (old == null) swapping = t }) { if (old == null) onTool(t) else { onSwap(old, t); swapping = null } }.padding(vertical = 3.dp)
                        .semantics { contentDescription = (if (t == QuickTool.Timeout) "${t.label} after $says" else t.label) + (if (on) ", on" else "") + (if (t.honest.isNotEmpty()) ", ${t.honest}" else "") }) {
                        Box(Modifier.size(48.dp).clip(CircleShape).background(if (on) colour else Color(0x1FFFFFFF)), contentAlignment = Alignment.Center) { Icon(t.icon, null, tint = if (on) Color(0xFF0A0E14) else Color.White, modifier = Modifier.size(23.dp)) }
                        Text(says, color = if (on) Color.White else Liquid.dim, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                repeat(4 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
        if (old != null) Text("All swipe settings", color = colour, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onGear).padding(6.dp))
    }
}

@Composable
private fun Round(icon: ImageVector, label: String, on: Boolean, colour: Color, size: Int, onClick: () -> Unit) =
    Icon(icon, label, tint = if (on) Color(0xFF0A0E14) else Color.White, modifier = Modifier.size(size.dp).clip(CircleShape).background(if (on) colour else Color(0x1FFFFFFF)).clickable(onClick = onClick).padding(9.dp))

@Composable
private fun Key(icon: ImageVector, label: String, onClick: () -> Unit) = Icon(icon, label, tint = Color.White, modifier = Modifier.size(46.dp).clip(CircleShape).clickable(onClick = onClick).padding(9.dp))

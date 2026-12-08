package app.ultimate.edge

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.Liquid

/* The floating panels and the Compose copy of the goo: plain state in, callbacks out, so they draw the same in the overlay,
 * on the settings page and in the screenshot tests. Dark smoked glass with a hairline of the handle colour and a small
 * "instrument" label: the Ultimate look rather than a stock Material card. */

private val PanelBg = Brush.verticalGradient(listOf(Color(0xF21A2230), Color(0xF20C1118)))
private val Mono = FontFamily.Monospace

/** The goo for one [frame], drawn with Compose: the settings preview, the test pad and the screenshots. */
fun DrawScope.drawGoo(frame: GooFrame, colour: Color, density: Float) {
    val sizes = GooGeometry.GooSizes.of(density)
    val m = GooGeometry.membrane(frame.edge, frame.screenW, frame.startY, frame.finger, frame.direction, sizes)
    val goo = 1f - frame.hold.coerceIn(0f, 1f)
    if (goo > 0.01f) {
        val p = Path().apply { moveTo(m.start.x, m.start.y); m.curves.forEach { cubicTo(it.c1.x, it.c1.y, it.c2.x, it.c2.y, it.end.x, it.end.y) }; close() }
        drawPath(p, colour.copy(alpha = 0.45f * goo))
        drawPath(p, colour.copy(alpha = 0.70f * goo), style = Stroke(1.5f * density))
        if (m.arrow.isNotEmpty()) {
            val a = Path().apply { moveTo(m.arrow[0].x, m.arrow[0].y); m.arrow.drop(1).forEach { lineTo(it.x, it.y) }; close() }
            drawPath(a, colour.copy(alpha = 0.95f * goo))
        }
    }
    if (frame.hold > 0f) {
        val r = GooGeometry.holdRadius(frame.hold, sizes)
        drawCircle(colour, r, Offset(m.finger.x, m.finger.y))
        drawCircle(Color.White, r, Offset(m.finger.x, m.finger.y), style = Stroke(1.5f * density))
    }
}

/** A phone-sized picture of the goo over a mock home screen, for the preview and screenshots. */
@Composable
fun GooStage(frame: (w: Float, h: Float) -> GooFrame, colour: Color, modifier: Modifier = Modifier, backdrop: Boolean = true) {
    val d = LocalDensity.current.density
    Canvas(modifier) {
        if (backdrop) mockHome(this)
        val f = frame(size.width, size.height)
        // Small previews draw the goo smaller too, in proportion to a 390 dp wide phone.
        drawGoo(f, colour, d * (size.width / (390f * d)).coerceAtMost(1f))
    }
}

/** A quiet made-up home screen behind the goo: a soft dusk gradient and a few blank app tiles. */
private fun mockHome(s: DrawScope) = with(s) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF10233A), Color(0xFF1A1030), Color(0xFF07090D))))
    drawCircle(Brush.radialGradient(listOf(Color(0x553DDCD0), Color.Transparent), Offset(size.width * 0.2f, size.height * 0.25f), size.width * 0.7f), size.width * 0.7f, Offset(size.width * 0.2f, size.height * 0.25f))
    val cols = 4; val cell = size.width / (cols + 1)
    for (r in 0 until 5) for (c in 0 until cols) {
        val x = cell * (c + 0.5f) + cell * 0.1f; val y = size.height * 0.42f + r * cell * 1.05f
        if (y + cell * 0.7f < size.height * 0.92f) drawRoundRect(Color(0x22FFFFFF), Offset(x, y), Size(cell * 0.72f, cell * 0.72f), CornerRadius(cell * 0.22f))
    }
}

@Composable
private fun PanelShell(colour: Color, title: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    Column(
        modifier.widthIn(max = 360.dp).fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(PanelBg)
            .border(BorderStroke(1.dp, Brush.verticalGradient(listOf(colour.copy(alpha = 0.55f), Color(0x14FFFFFF)))), RoundedCornerShape(30.dp))
            .pointerInput(Unit) { detectTapGesturesNoop() }
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).background(colour, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(title.uppercase(), color = Liquid.dim, fontFamily = Mono, fontSize = 11.sp, letterSpacing = 2.sp, modifier = Modifier.weight(1f))
            trailing?.invoke()
        }
        content()
    }
}

/** Swallows taps on the card itself so they don't reach the scrim behind it (which closes the panel). */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectTapGesturesNoop() =
    detectTapGestures { }

/** What Quick tools shows. Plain values, read once when it opens and updated by the toggles themselves. */
data class QuickToolsState(
    val brightness: Float = 0.6f, val volume: Float = 0.4f, val sliderIsBrightness: Boolean = true, val canWriteSettings: Boolean = true,
    val torch: Boolean = false, val muted: Boolean = false, val rotationLocked: Boolean = false,
)

/** Every button in Quick tools. [honest] is said under the grid for the ones Android doesn't let apps switch directly. */
enum class QuickTool(val label: String, val icon: ImageVector, val honest: String = "") {
    Wifi("Wi-Fi", Icons.Rounded.Wifi, "opens the Wi-Fi panel"),
    Bluetooth("Bluetooth", Icons.Rounded.Bluetooth, "opens Bluetooth"),
    Torch("Torch", Icons.Rounded.FlashlightOn),
    Mute("Mute", Icons.Rounded.VolumeOff),
    Rotation("Rotate", Icons.Rounded.ScreenRotation),
    Screenshot("Capture", Icons.Rounded.Screenshot),
    Lock("Lock", Icons.Rounded.ScreenLockPortrait),
    Split("Split", Icons.Rounded.VerticalSplit),
    Notifications("Alerts", Icons.Rounded.Notifications),
    Settings("Quick set", Icons.Rounded.Tune),
    Power("Power", Icons.Rounded.PowerSettingsNew),
    Record("Record", Icons.Rounded.FiberManualRecord, "opens Quick settings for the recorder tile"),
}

@Composable
fun QuickToolsPanel(
    state: QuickToolsState, colour: Color, modifier: Modifier = Modifier,
    onSlider: (Float) -> Unit = {}, onSwitchSlider: () -> Unit = {}, onAllowBrightness: () -> Unit = {}, onGear: () -> Unit = {},
    onMedia: (Int) -> Unit = {}, onTool: (QuickTool) -> Unit = {},
) {
    PanelShell(colour, "Quick tools", modifier, trailing = {
        Icon(Icons.Rounded.Settings, "Edge gestures settings", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onGear).padding(6.dp))
    }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val bright = state.sliderIsBrightness
            Icon(if (bright) Icons.Rounded.BrightnessMedium else Icons.Rounded.VolumeUp, if (bright) "Brightness. Tap for volume" else "Volume. Tap for brightness",
                tint = colour, modifier = Modifier.size(38.dp).clip(CircleShape).background(Color(0x1FFFFFFF)).clickable(onClick = onSwitchSlider).padding(8.dp))
            if (bright && !state.canWriteSettings) {
                Text("Allow brightness", color = Color(0xFF0A0E14), fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(50)).background(colour).clickable(onClick = onAllowBrightness).padding(vertical = 10.dp))
            } else GooSlider(if (bright) state.brightness else state.volume, colour, Modifier.weight(1f), onSlider)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            MediaButton(Icons.Rounded.SkipPrevious, "Previous track") { onMedia(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
            Box(Modifier.size(54.dp).clip(CircleShape).background(colour).clickable { onMedia(android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }.semantics { contentDescription = "Play or pause" }, contentAlignment = Alignment.Center) {
                Row { Icon(Icons.Rounded.PlayArrow, null, tint = Color(0xFF0A0E14), modifier = Modifier.size(22.dp)); Icon(Icons.Rounded.Pause, null, tint = Color(0xFF0A0E14), modifier = Modifier.size(22.dp)) }
            }
            MediaButton(Icons.Rounded.SkipNext, "Next track") { onMedia(android.view.KeyEvent.KEYCODE_MEDIA_NEXT) }
        }
        QuickTool.entries.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { t ->
                    val on = when (t) { QuickTool.Torch -> state.torch; QuickTool.Mute -> state.muted; QuickTool.Rotation -> state.rotationLocked; else -> false }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(70.dp).clip(RoundedCornerShape(16.dp)).clickable { onTool(t) }.padding(vertical = 4.dp)
                        .semantics { contentDescription = t.label + (if (on) ", on" else "") + (if (t.honest.isNotEmpty()) ", ${t.honest}" else "") }) {
                        Box(Modifier.size(50.dp).clip(CircleShape).background(if (on) colour else Color(0x1AFFFFFF)).border(1.dp, if (on) Color.White.copy(alpha = 0.7f) else Color(0x22FFFFFF), CircleShape), contentAlignment = Alignment.Center) {
                            Icon(t.icon, null, tint = if (on) Color(0xFF0A0E14) else Color.White, modifier = Modifier.size(22.dp))
                        }
                        Text(t.label, color = if (on) Color.White else Liquid.dim, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 5.dp))
                    }
                }
            }
        }
        Text("Wi-Fi and Bluetooth open their panels (Android doesn't let apps switch them). Record opens Quick settings.", color = Liquid.dim, fontSize = 10.sp, lineHeight = 13.sp)
    }
}

@Composable
private fun MediaButton(icon: ImageVector, label: String, onClick: () -> Unit) =
    Icon(icon, label, tint = Color.White, modifier = Modifier.size(46.dp).clip(CircleShape).background(Color(0x14FFFFFF)).clickable(onClick = onClick).padding(10.dp))

/** A fat liquid slider: a glowing fill you drag with your thumb (no stock Material slider). */
@Composable
fun GooSlider(value: Float, colour: Color, modifier: Modifier = Modifier, onChange: (Float) -> Unit) {
    var v by remember(value) { mutableStateOf(value.coerceIn(0f, 1f)) }
    Box(modifier.height(38.dp).clip(RoundedCornerShape(50)).background(Color(0x1FFFFFFF))
        .pointerInput(Unit) {
            detectHorizontalDragGestures { change, _ -> v = (change.position.x / size.width).coerceIn(0f, 1f); onChange(v) }
        }
        .pointerInput(Unit) { detectTapGestures { p -> v = (p.x / size.width).coerceIn(0f, 1f); onChange(v) } }
        .drawBehind {
            val w = size.width * v
            drawRoundRect(Brush.horizontalGradient(listOf(colour.copy(alpha = 0.55f), colour)), Offset.Zero, Size(w.coerceAtLeast(size.height), size.height), CornerRadius(size.height / 2))
            drawCircle(Color.White, size.height * 0.30f, Offset((w - size.height / 2).coerceAtLeast(size.height / 2), size.height / 2))
        }
        .semantics { contentDescription = "${(v * 100).toInt()} percent" })
}

/** One app in the floating drawer. */
data class DrawerApp(val pkg: String, val label: String, val icon: ImageBitmap?)

@Composable
fun AppDrawerPanel(apps: List<DrawerApp>, colour: Color, modifier: Modifier = Modifier, onOpen: (String) -> Unit = {}) {
    PanelShell(colour, "Apps", modifier) {
        if (apps.isEmpty()) Text("No apps picked yet. Choose them in Edge gestures.", color = Liquid.dim, fontSize = 13.sp)
        apps.take(16).chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { a ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(72.dp).clip(RoundedCornerShape(16.dp)).clickable { onOpen(a.pkg) }.padding(vertical = 6.dp)) {
                        if (a.icon != null) Image(a.icon, a.label, Modifier.size(48.dp))
                        else Box(Modifier.size(48.dp).clip(RoundedCornerShape(15.dp)).background(Brush.linearGradient(listOf(colour.copy(alpha = 0.8f), Color(0xFF3B2F7A)))), contentAlignment = Alignment.Center) {
                            Text(a.label.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        }
                        Text(a.label, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.width(72.dp)) }
            }
        }
    }
}

/** The quick note card: type, save, and the last few notes under it. Everything stays on the phone. */
@Composable
fun QuickNoteCard(recent: List<String>, colour: Color, modifier: Modifier = Modifier, onSave: (String) -> Unit = {}, onClose: () -> Unit = {}) {
    var text by remember { mutableStateOf("") }
    PanelShell(colour, "Quick note", modifier, trailing = {
        Icon(Icons.Rounded.Close, "Close", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onClose).padding(6.dp))
    }) {
        BasicTextField(text, { text = it }, textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(colour),
            modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp).clip(RoundedCornerShape(16.dp)).background(Color(0x14FFFFFF)).padding(14.dp),
            decorationBox = { inner -> if (text.isEmpty()) Text("Jot it before it's gone…", color = Liquid.dim, fontSize = 16.sp); inner() })
        Text("Save", color = Color(0xFF0A0E14), fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, fontSize = 15.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(if (text.isBlank()) colour.copy(alpha = 0.4f) else colour).clickable(enabled = text.isNotBlank()) { onSave(text); text = "" }.padding(vertical = 11.dp))
        recent.take(3).forEach { Text("· $it", color = Liquid.dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

/** The small pill that says what just happened ("Paste"), near the thumb. */
@Composable
fun EdgePill(text: String, colour: Color, modifier: Modifier = Modifier) =
    Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
        modifier = modifier.clip(RoundedCornerShape(50)).background(Color(0xE6141B24)).border(1.dp, colour.copy(alpha = 0.6f), RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 9.dp))

/** A tiny square used for previews where a phone shape is wanted. */
@Composable
fun PhoneFrame(modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    Box(modifier.aspectRatio(0.46f).clip(RoundedCornerShape(26.dp)).border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(26.dp))) { content() }

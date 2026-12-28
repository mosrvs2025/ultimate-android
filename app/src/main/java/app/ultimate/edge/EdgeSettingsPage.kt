package app.ultimate.edge

import app.ultimate.core.orSay
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.ultimate.core.GlassCard
import app.ultimate.core.Liquid
import app.ultimate.core.motionOn
import app.ultimate.launcher.Chip
import app.ultimate.launcher.Toggle
import kotlinx.coroutines.withTimeoutOrNull

private val Mono = FontFamily.Monospace

/** True when Android lists Edge gestures among the switched-on accessibility services (it may be on but not connected yet). */
fun edgeServiceEnabled(c: Context): Boolean = runCatching {
    val on = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
    on.split(':').any { it.startsWith(c.packageName + "/") && it.endsWith("EdgeGestureService") }
}.getOrDefault(false)

/** The goo demo loop for the preview: drag in (0–0.45), hold forms (0.45–0.7), snap back (0.7–1). */
fun demoFrame(t: Float, w: Float, h: Float, density: Float, label: String): GooFrame {
    val start = EdgePoint(w, h * 0.52f)
    val end = EdgePoint(w - w * 0.40f, h * 0.36f)
    fun lerp(a: EdgePoint, b: EdgePoint, p: Float) = EdgePoint(a.x + (b.x - a.x) * p, a.y + (b.y - a.y) * p)
    return when {
        t < 0.45f -> { val p = GooGeometry.easeOutBack((t / 0.45f).coerceIn(0f, 1f)).coerceAtMost(1.05f); GooFrame(Edge.RIGHT, w, start.y, lerp(start, end, p), if (p > 0.15f) Direction.DIAGONAL_UP else null) }
        t < 0.70f -> GooFrame(Edge.RIGHT, w, start.y, end, Direction.DIAGONAL_UP, hold = ((t - 0.45f) / 0.12f).coerceIn(0f, 1f), label = label)
        else -> GooFrame(Edge.RIGHT, w, start.y, GooGeometry.release(Edge.RIGHT, w, start.y, end, (t - 0.70f) / 0.30f), null, hold = 1f - ((t - 0.70f) / 0.12f).coerceIn(0f, 1f))
    }
}

/**
 * The Edge gestures settings page: status and the one permission, a live goo preview and a test pad, a 3×2 grid of slots
 * per edge, how it feels, and an honest battery check. Every change is saved at once; the service hears it (no polling).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EdgeSettingsPage(initial: EdgeSettings? = null, serviceOnOverride: Boolean? = null, scrollable: Boolean = false) {
    val ctx = LocalContext.current
    var s by remember { mutableStateOf(initial ?: EdgeStore.load(ctx)) }
    fun edit(f: (EdgeSettings) -> EdgeSettings) { s = f(s); if (initial == null) EdgeStore.save(ctx, s) }
    val running by EdgeGestureService.isRunning.collectAsState()
    val windows by EdgeGestureService.windowCount.collectAsState()
    val on = serviceOnOverride ?: (running || edgeServiceEnabled(ctx))
    val colour = Color(s.colour.argb)
    var picking by remember { mutableStateOf<Slot?>(null) }
    var choosingDrawer by remember { mutableStateOf(false) }
    val labels = remember { mutableMapOf<String, String>() }
    fun appLabel(p: String): String? = labels.getOrPut(p) { runCatching { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(p, 0)).toString() }.getOrDefault(p.substringAfterLast('.')) }

    val col = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).let { if (scrollable) it.verticalScroll(rememberScrollState()) else it }
    Column(col, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Status and the one permission.
        val active = on && s.on
        fun accessibility() = runCatching { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(ctx)
        GlassCard(title = if (active) "Edge gestures is on" else "Edge gestures is off", live = active, accent = if (active) colour else Liquid.amber) {
            // One switch for all of it. Only the very first time does Android want to be asked, on its own page.
            Toggle("Edge gestures", if (active) "Swipe in from the left or right edge. Hold at the end of a swipe for its second action." else if (on) "Your swipes are kept. Nothing is on the edges now." else "Turn on \"Ultimate Edge gestures\" on the page that opens. Android asks for this once.", active) { v ->
                edit { it.copy(on = v) }; if (v && !on) accessibility() }
            if (on) Text("Open Accessibility", color = colour, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { accessibility() }.padding(vertical = 6.dp))
            Text("Why Accessibility: it's the only way an app can press Back, Home and Recents, take a screenshot or lock the screen, and it lets the thin handles sit over other apps without \"Display over other apps\". Edge gestures listens to no screen events. It only touches what's on screen when you choose Paste (it asks the box you're typing in to paste) or Scroll to top, or, if you turn on \"The real screen\" in Effects, when you swipe Home (one picture, in memory for two seconds at most, never saved). Nothing leaves the phone.",
                color = Liquid.dim, fontSize = 12.sp, lineHeight = 16.sp)
        }

        if (initial == null) EdgeSwapCard(colour, s.isLikeSamsung(Edge.RIGHT)) { edit { it.likeSamsung(Edge.RIGHT) } }

        // Live preview and test pad.
        GlassCard(title = "Feel it", accent = colour) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                LivePreview(s, colour, Modifier.width(118.dp))
                TestPad(s, colour, ::appLabel, Modifier.weight(1f).height(256.dp))
            }
        }

        for (edge in listOf(Edge.RIGHT, Edge.LEFT)) EdgeCard(edge, s, colour, ::appLabel, { edit(it) }) { picking = it }

        GlassCard(title = "Pull down from the top", accent = colour) {
            Text(when (s.top) {
                TopPull.OFF -> "Brings down Ultimate's shade, in any app: your controls, music and notifications, in home's colours."
                TopPull.LEFT -> "The left half brings down Ultimate's shade. The right half is still Android's."
                TopPull.WHOLE -> "The whole top edge brings down Ultimate's shade. Android's own is one tap away at the bottom of it."
            }, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, lineHeight = 18.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { TopPull.entries.forEach { t -> Chip(t.label, s.top == t, colour) { edit { it.copy(top = t) } } } }
            Text("Taps on the status bar stop there too, so an app that scrolls up when you tap it won't. Not on the lock screen, and not on a phone lying on its side.", color = Liquid.dim, fontSize = 12.sp, lineHeight = 16.sp)
        }

        GlassCard(title = "Feel", accent = colour) {
            SliderRow("Handle width", "${s.handleWidthDp} dp", (s.handleWidthDp - EdgeSettings.WIDTH_MIN).toFloat() / (EdgeSettings.WIDTH_MAX - EdgeSettings.WIDTH_MIN), colour) { v ->
                edit { it.copy(handleWidthDp = (EdgeSettings.WIDTH_MIN + v * (EdgeSettings.WIDTH_MAX - EdgeSettings.WIDTH_MIN)).toInt()) } }
            val split = s.split.sane()
            SliderRow("Handle length", "${(split.length * 100).toInt()}% of the edge", (split.length - 0.2f) / 0.8f, colour) { v -> edit { it.copy(split = it.split.placed(0.2f + v * 0.8f, it.split.centre)) } }
            if (split.length < 0.98f) SliderRow("Position", when { split.centre < 0.45f -> "Higher"; split.centre > 0.55f -> "Lower"; else -> "Middle" }, ((split.start) / (1f - split.length)), colour) { v ->
                edit { val l = it.split.sane().length; it.copy(split = it.split.placed(l, l / 2f + v * (1f - l))) } }
            SliderRow("Sensitivity", "×" + "%.1f".format(s.sensitivity), (s.sensitivity - 0.6f) / 1f, colour) { v -> edit { it.copy(sensitivity = 0.6f + v) } }
            SliderRow("Hold time", "${s.holdMs} ms", (s.holdMs - EdgeSettings.HOLD_MIN).toFloat() / (EdgeSettings.HOLD_MAX - EdgeSettings.HOLD_MIN), colour) { v ->
                edit { it.copy(holdMs = (EdgeSettings.HOLD_MIN + v * (EdgeSettings.HOLD_MAX - EdgeSettings.HOLD_MIN)).toInt()) } }
            Toggle("Haptics", "A tick when a swipe counts, a thump when a hold arms.", s.haptics) { v -> edit { it.copy(haptics = v) } }
            Toggle("Show handles", "A faint line where the handles are.", s.showHandle) { v -> edit { it.copy(showHandle = v) } }
            Text("Goo colour", color = Color.White, fontSize = 15.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GooColour.entries.forEach { c ->
                    Box(Modifier.size(36.dp).clip(CircleShape).background(Color(c.argb))
                        .border(if (c == s.colour) BorderStroke(3.dp, Color.White) else BorderStroke(1.dp, Color(0x33FFFFFF)), CircleShape)
                        .clickable { edit { it.copy(colour = c) } }.semantics { contentDescription = c.label + if (c == s.colour) ", selected" else "" })
                }
            }
        }

        GlassCard(title = "Floating app drawer", accent = colour) {
            Text(if (s.drawerApps.isEmpty()) "Shows your first 16 apps A to Z. Pick your own:" else "${s.drawerApps.size} of 16 picked.", color = Liquid.dim, fontSize = 12.sp)
            Chip("Pick drawer apps", false, colour) { choosingDrawer = true }
        }

        GlassCard(title = "Battery check", accent = Liquid.green) {
            EdgeBatteryCheck.facts(s, on, if (running) windows else -1).forEach { f ->
                Row(verticalAlignment = Alignment.Top) {
                    Text(if (f.ok) "✓" else "!", color = if (f.ok) Liquid.green else Liquid.amber, fontFamily = Mono, fontSize = 13.sp, modifier = Modifier.width(18.dp))
                    Text(f.text, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, lineHeight = 16.sp)
                }
            }
            Text("Check it yourself: Settings › Battery › Ultimate after a day of use.", color = Liquid.dim, fontSize = 11.sp)
        }
    }

    picking?.let { slot -> ActionPicker(slot, s.actionFor(slot), colour, onPick = { a -> edit { it.with(slot, a) }; picking = null }, onClose = { picking = null }) }
    if (choosingDrawer) AppChooser("Drawer apps (up to 16)", s.drawerApps, multi = true, colour = colour, onDone = { l -> edit { it.copy(drawerApps = l.take(16)) }; choosingDrawer = false })
}

@Composable
private fun LivePreview(s: EdgeSettings, colour: Color, modifier: Modifier) {
    val d = LocalDensity.current.density
    val label = s.actionFor(Slot(Edge.RIGHT, Zone.MIDDLE, Direction.DIAGONAL_UP, Variant.HOLD)).action.label
    // Loops only while this page is on screen and animations are on; otherwise one still frame mid-swipe. The time is read
    // inside the drawing, so each frame only redraws the little canvas instead of recomposing the preview.
    val t = if (motionOn()) rememberInfiniteTransition(label = "edge-demo").animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "t") else null
    PhoneFrame(modifier) {
        GooStage({ w, h -> demoFrame(t?.value ?: 0.35f, w, h, d, label) }, colour, Modifier.fillMaxSize())
    }
}

/** A pad to try gestures on: drag in from its left or right side. It names the slot and the action, but runs nothing. */
@Composable
private fun TestPad(s: EdgeSettings, colour: Color, appLabel: (String) -> String?, modifier: Modifier) {
    val d = LocalDensity.current.density
    var frame by remember { mutableStateOf<GooFrame?>(null) }
    var said by remember { mutableStateOf("Drag in from either side of this pad.") }
    val threshold = 28f * d
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0x14FFFFFF)).border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(18.dp))
            .semantics { contentDescription = "Test pad. $said" }
            .pointerInput(s) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val w = size.width.toFloat(); val h = size.height.toFloat()
                    val edge = when { down.position.x > w * 0.8f -> Edge.RIGHT; down.position.x < w * 0.2f -> Edge.LEFT; else -> null }
                    if (edge == null) { said = "Start right at the left or right side."; return@awaitEachGesture }
                    val start = EdgePoint(if (edge == Edge.RIGHT) w else 0f, down.position.y)
                    var now = start; var rest = start; var held = false; var passed = false; var dir: Direction? = null
                    while (true) {
                        val ev = withTimeoutOrNull(s.holdMs.toLong()) { awaitPointerEvent() }
                        if (ev == null) { if (passed && !held) { held = true; frame = frame?.copy(hold = 1f, label = s.actionFor(Slot(edge, Zone.MIDDLE, dir ?: Direction.STRAIGHT, Variant.HOLD)).label(appLabel)) }; continue }
                        val c = ev.changes.firstOrNull() ?: break
                        if (!c.pressed) break
                        now = EdgePoint(c.position.x, c.position.y); c.consume()
                        if (c.positionChange() != Offset.Zero) {
                            EdgeClassifier.liveDirection(edge, start, now, 6f * d)?.let { dir = it }
                            passed = passed || EdgeClassifier.passed(edge, start, now, threshold, s.sensitivity)
                            if (!EdgeClassifier.stillHolding(rest, now, 10f * d)) rest = now
                            frame = GooFrame(edge, w, start.y, now, dir, hold = if (held) 1f else 0f, label = frame?.label)
                        }
                    }
                    val g = EdgeClassifier.classify(edge, start, now, h, held, threshold, s.sensitivity, ZoneSplit(0f, 0.33f, 0.66f, 1f))
                    said = if (g == null) "Too short or too vertical: nothing would happen." else g.describe() + " → " + s.actionFor(Slot(g.edge, g.zone, g.direction, g.variant)).label(appLabel)
                    frame = null
                }
            }) {
            val f = frame
            Canvas(Modifier.fillMaxSize()) {
                drawRoundRect(colour.copy(alpha = 0.35f), Offset(size.width - 4.dp.toPx(), size.height * 0.2f), Size(2.dp.toPx(), size.height * 0.6f), CornerRadius(2.dp.toPx()))
                drawRoundRect(colour.copy(alpha = 0.35f), Offset(2.dp.toPx(), size.height * 0.2f), Size(2.dp.toPx(), size.height * 0.6f), CornerRadius(2.dp.toPx()))
                if (f != null) drawGoo(f, colour, d * (size.width / (390f * d)).coerceIn(0.55f, 1f))
            }
            if (f == null) Text("TEST PAD", color = Liquid.dim, fontFamily = Mono, fontSize = 11.sp, letterSpacing = 2.sp, modifier = Modifier.align(Alignment.Center))
        }
        Text(said, color = Color.White.copy(alpha = 0.85f), fontFamily = Mono, fontSize = 11.sp, lineHeight = 14.sp, modifier = Modifier.heightIn(min = 30.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EdgeCard(edge: Edge, s: EdgeSettings, colour: Color, appLabel: (String) -> String?, edit: ((EdgeSettings) -> EdgeSettings) -> Unit, onPick: (Slot) -> Unit) {
    var zone by remember { mutableStateOf(Zone.MIDDLE) }
    GlassCard(title = "${edge.label} edge", accent = colour) {
        Toggle("On", null, s.edgeOn(edge)) { v -> edit { if (edge == Edge.LEFT) it.copy(leftOn = v) else it.copy(rightOn = v) } }
        if (!s.edgeOn(edge)) return@GlassCard
        // One tap for the layout people know from Samsung's app, and one tap back to your own.
        var mine by remember { mutableStateOf<EdgeSettings?>(null) }
        val same = s.isLikeSamsung(edge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Like One Hand Operation +" + if (same) "  ✓" else "", same, colour) { if (!same) { mine = s; edit { it.likeSamsung(edge) } } }
            mine?.takeIf { same }?.let { was -> Chip("Undo", false, colour) { edit { it.copy(map = was.map) }; mine = null } }
        }
        Text("ZONES", color = Liquid.dim, fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.5.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Zone.entries.forEach { z -> Chip(z.label, z in s.zonesOn, colour) { edit { it.copy(zonesOn = if (z in it.zonesOn) it.zonesOn - z else it.zonesOn + z) } } }
        }
        Toggle("All zones same", "Off lets each zone have its own six actions.", s.allZonesSame) { v -> edit { it.copy(allZonesSame = v) } }
        if (!s.allZonesSame) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Zone.entries.filter { it in s.zonesOn }.forEach { z -> Chip("Edit " + z.label.lowercase(), z == zone, colour) { zone = z } }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Spacer(Modifier.width(64.dp))
            Variant.entries.forEach { v -> Text(v.label.uppercase(), color = Liquid.dim, fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.sp, modifier = Modifier.weight(1f)) }
        }
        Direction.entries.forEach { dir ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                DirectionGlyph(edge, dir, colour, Modifier.width(64.dp))
                Variant.entries.forEach { v ->
                    val slot = Slot(edge, if (s.allZonesSame) Zone.MIDDLE else zone, dir, v)
                    val a = s.actionFor(slot)
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (a.action == EdgeAction.None) Color(0x0DFFFFFF) else Color(0x1AFFFFFF))
                        .border(1.dp, if (v == Variant.HOLD) colour.copy(alpha = 0.35f) else Color(0x1FFFFFFF), RoundedCornerShape(14.dp))
                        .clickable { onPick(slot) }.padding(horizontal = 10.dp, vertical = 9.dp)
                        .semantics { contentDescription = "${edge.label} ${dir.label} ${v.label}: ${a.label(appLabel)}. Tap to change." }) {
                        Text(a.label(appLabel), color = if (a.action == EdgeAction.None) Liquid.dim else Color.White, fontSize = 13.sp, maxLines = 2, lineHeight = 16.sp)
                    }
                }
            }
        }
    }
}

/** A small arrow drawn from the edge, the way that row's swipe goes. */
@Composable
private fun DirectionGlyph(edge: Edge, dir: Direction, colour: Color, modifier: Modifier) {
    Column(modifier) {
        Canvas(Modifier.size(40.dp, 26.dp)) {
            val v = GooGeometry.dirVector(edge, dir)
            val from = Offset(if (edge == Edge.RIGHT) size.width - 4f else 4f, size.height / 2 - v.y * size.height * 0.3f)
            val to = Offset(from.x + v.x * size.width * 0.7f, from.y + v.y * size.height * 0.75f)
            drawLine(colour.copy(alpha = 0.35f), Offset(from.x, 0f), Offset(from.x, size.height), 3f)
            drawLine(colour, from, to, 4f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawCircle(colour, 5f, to)
        }
        Text(dir.label, color = Liquid.dim, fontSize = 10.sp, maxLines = 1)
    }
}

@Composable
private fun SliderRow(title: String, value: String, fraction: Float, colour: Color, onChange: (Float) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row { Text(title, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f)); Text(value, color = colour, fontFamily = Mono, fontSize = 13.sp) }
        GooSlider(fraction.coerceIn(0f, 1f), colour, Modifier.fillMaxWidth(), onChange = onChange)
    }
}

/** The action picker: grouped, each with its honest note. Open an app asks which app next. */
@Composable
private fun ActionPicker(slot: Slot, current: SlotAction, colour: Color, onPick: (SlotAction) -> Unit, onClose: () -> Unit) {
    var chooseApp by remember { mutableStateOf(false) }
    if (chooseApp) { AppChooser("Open which app?", listOfNotNull(current.pkg), multi = false, colour = colour) { l -> if (l.isNotEmpty()) onPick(SlotAction(EdgeAction.LaunchApp, l.first())) else onClose() }; return }
    Dialog(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().heightIn(max = 620.dp).clip(RoundedCornerShape(26.dp)).background(Liquid.glass).border(1.dp, colour.copy(alpha = 0.4f), RoundedCornerShape(26.dp))
            .verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${slot.edge.label} · ${slot.direction.label.lowercase()} · ${slot.variant.label.lowercase()}", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            EdgeAction.grouped().forEach { (g, actions) ->
                Text(g.label.uppercase(), color = Liquid.dim, fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.5.sp, modifier = Modifier.padding(top = 8.dp))
                actions.forEach { a ->
                    val sel = a == current.action
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (sel) colour.copy(alpha = 0.18f) else Color.Transparent)
                        .clickable { if (a == EdgeAction.LaunchApp) chooseApp = true else onPick(SlotAction(a)) }.padding(horizontal = 10.dp, vertical = 8.dp)) {
                        Text(a.label + if (sel) "  ✓" else "", color = if (sel) colour else Color.White, fontSize = 15.sp)
                        val note = listOf(a.limit, if (a.needs != Need.NONE) a.needs.label else "").filter { it.isNotBlank() }.joinToString(" ")
                        if (note.isNotBlank()) Text(note, color = Liquid.dim, fontSize = 11.sp, lineHeight = 14.sp)
                    }
                }
            }
        }
    }
}

/** Pick one app, or up to 16 for the drawer. */
@Composable
private fun AppChooser(title: String, picked: List<String>, multi: Boolean, colour: Color, onDone: (List<String>) -> Unit) {
    val ctx = LocalContext.current
    val apps = remember { EdgeApps.launchable(ctx) }
    var chosen by remember { mutableStateOf(picked) }
    Dialog(onDismissRequest = { onDone(if (multi) chosen else emptyList()) }) {
        Column(Modifier.fillMaxWidth().heightIn(max = 620.dp).clip(RoundedCornerShape(26.dp)).background(Liquid.glass).border(1.dp, colour.copy(alpha = 0.4f), RoundedCornerShape(26.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (multi) Chip("Done", true, colour) { onDone(chosen) }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                if (apps.isEmpty()) Text("No apps found.", color = Liquid.dim, fontSize = 13.sp)
                apps.forEach { (pkg, label) ->
                    val sel = pkg in chosen
                    Text((if (sel) "● " else "○ ") + label, color = if (sel) colour else Color.White, fontSize = 15.sp,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable {
                            if (!multi) onDone(listOf(pkg)) else chosen = if (sel) chosen - pkg else if (chosen.size < 16) chosen + pkg else chosen
                        }.padding(horizontal = 8.dp, vertical = 9.dp))
                }
            }
        }
    }
}

/** The small picture at the top of the settings page for Edge gestures (beside the page title). */
@Composable
fun EdgeHeaderThumb(scale: Float = 1f) {
    val ctx = LocalContext.current
    val s = remember { EdgeStore.load(ctx) }
    val d = LocalDensity.current.density
    PhoneFrame(Modifier.width((96 * scale).dp)) {
        GooStage({ w, h -> demoFrame(0.3f, w, h, d, "") }, Color(s.colour.argb), Modifier.fillMaxSize())
    }
}

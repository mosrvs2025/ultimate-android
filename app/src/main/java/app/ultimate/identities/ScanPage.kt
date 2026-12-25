package app.ultimate.identities

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.relativeTime
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** What the Scan page shows. [place] is where the phone is sure it is, or null; [blueprint] is that place's, if one was saved. */
data class ScanState(val scanning: Boolean = false, val heard: List<Heard> = emptyList(), val at: Long = 0, val note: String? = null, val place: String? = null, val label: String = "", val blueprint: Blueprint? = null)

class ScanActions(val scan: () -> Unit = {}, val save: () -> Unit = {}, val forget: () -> Unit = {}, val fresh: (Boolean) -> Unit = {}, val allow: (() -> Unit)? = null)

internal fun LookTokens.of(kind: RadioKind) = when (kind) { RadioKind.Wifi -> pulse; RadioKind.Tower -> if (light) Color(0xFFB26A00) else Color(0xFFFFB454); RadioKind.Bluetooth -> ok }

private fun spotOn(h: Heard, size: Float): Offset {
    val r = size / 2f * (0.16f + 0.78f * (1f - Nearness.of(h.kind, h.dbm))); val a = Nearness.spot(h.key) * PI.toFloat() / 180f
    return Offset(size / 2f + r * cos(a), size / 2f + r * sin(a))
}

internal fun LazyListScope.scanPage(s: ScanState, act: ScanActions, motion: Boolean, chosen: String?, only: RadioKind?, onChoose: (String?) -> Unit, onOnly: (RadioKind?) -> Unit) {
    val compared = s.blueprint?.takeIf { s.heard.isNotEmpty() && !s.scanning }?.let { Blueprints.compare(it, s.heard) }
    item("radar") { HudCard {
        RadarView(s, motion, chosen, compared?.new.orEmpty(), only, onChoose)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RadioKind.entries.forEach { k ->
                KindPill(k, s.heard.count { it.kind == k }, only == k, Modifier.weight(1f)) { onOnly(if (only == k) null else k) }
            }
        }
        Spacer(Modifier.height(10.dp))
        val look = LocalLook.current
        if (s.scanning) Text("Listening…", color = look.dim, fontSize = 13.sp, fontFamily = look.face)
        else HudActionButton(if (s.heard.isEmpty()) "Scan what's around me" else "Scan again", Icons.Rounded.Radar, act.scan)
        s.note?.let { Text(it, Modifier.padding(top = 8.dp), color = look.dim, fontSize = 12.sp, fontFamily = look.face); act.allow?.let { a -> Spacer(Modifier.height(6.dp)); HudSecondaryButton("Allow it", onClick = a) } }
        Text("Nearer the middle is stronger, not always closer. A phone can't tell which way a signal comes from, so each one just keeps its own spot.", Modifier.padding(top = 8.dp), color = look.dim, fontSize = 11.sp, fontFamily = look.face)
    } }
    if (s.heard.isNotEmpty() && !s.scanning || s.blueprint != null) item("blueprint") { BlueprintCard(s, compared, act) }
    if (s.heard.isNotEmpty()) {
        val list = s.heard.filter { only == null || it.kind == only }
        item("heard-title") { SectionHeader(if (only == null) "HEARD RIGHT NOW" else only.many.uppercase(), "${list.size}") }
        items(list, key = { it.key }) { HeardRow(it, it.key == chosen, it.key in compared?.new.orEmpty()) { onChoose(if (it.key == chosen) null else it.key) } }
    }
}

@Composable
internal fun RadarView(s: ScanState, motion: Boolean, chosen: String?, new: Set<String>, only: RadioKind?, onChoose: (String?) -> Unit) {
    val look = LocalLook.current; val sweep = remember { Animatable(0f) }
    LaunchedEffect(s.scanning, motion) { if (s.scanning && motion) sweep.animateTo(sweep.value + 360f, infiniteRepeatable(tween(2_400, easing = LinearEasing), RepeatMode.Restart)) }
    val born = remember { HashMap<String, Animatable<Float, *>>() }
    val pops = s.heard.associate { h -> h.key to born.getOrPut(h.key) { Animatable(if (motion && s.scanning) 0f else 1f) } }
    s.heard.forEach { h -> key(h.key) { LaunchedEffect(Unit) { pops.getValue(h.key).animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) } } }
    val heard by rememberUpdatedState(s.heard.filter { only == null || it.kind == only })
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.widthIn(max = 420.dp).fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "Radar: " + RadioKind.entries.joinToString { k -> "${s.heard.count { it.kind == k }} ${k.many}" } }
            .pointerInput(Unit) { detectTapGestures { at -> onChoose(heard.minByOrNull { (spotOn(it, size.width.toFloat()) - at).getDistance() }?.takeIf { (spotOn(it, size.width.toFloat()) - at).getDistance() < 28.dp.toPx() }?.key) } }) {
            val c = center; val r = size.width / 2f
            drawCircle(Brush.radialGradient(listOf(look.pulse.copy(alpha = 0.16f), Color.Transparent), c, r), r)
            for (i in 1..4) drawCircle(look.grid, r * i / 4f - 1f, style = Stroke(1.dp.toPx()))
            if (s.scanning && motion) rotate(sweep.value, c) {
                drawCircle(Brush.sweepGradient(0f to Color.Transparent, 0.75f to Color.Transparent, 1f to look.pulse.copy(alpha = 0.45f), center = c), r)
                drawLine(look.pulse, c, Offset(c.x + r, c.y), 2.dp.toPx())
            }
            // You, in the middle.
            drawCircle(look.fg, 5.dp.toPx())
            heard.forEach { h ->
                val at = spotOn(h, size.width); val color = look.of(h.kind); val k = pops[h.key]?.value ?: 1f; val big = (if (h.yours) 7 else 5).dp.toPx() * k
                if (h.yours || h.key == chosen) drawLine(color.copy(alpha = 0.45f), c, at, 1.5.dp.toPx())
                drawCircle(color.copy(alpha = 0.22f), big * 2.2f, at); drawCircle(if (h.named) color else color.copy(alpha = 0.5f), big, at)
                if (h.key in new) drawCircle(look.fg, big * 1.6f, at, style = Stroke(1.5.dp.toPx()))
                if (h.key == chosen) drawCircle(look.fg, big * 2.4f, at, style = Stroke(2.dp.toPx()))
            }
        }
        s.heard.firstOrNull { it.key == chosen }?.let { h ->
            Column(Modifier.align(Alignment.BottomCenter).clip(RoundedCornerShape(14.dp)).background(look.sheet).padding(horizontal = 14.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(h.name, color = look.fg, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(line(h), color = look.dim, fontSize = 12.sp, fontFamily = look.face)
            }
        }
    }
}

private fun line(h: Heard) = listOf(h.kind.label, Nearness.words(Nearness.of(h.kind, h.dbm)), h.detail).filter { it.isNotBlank() }.joinToString(" · ")

@Composable
internal fun HeardRow(h: Heard, on: Boolean, new: Boolean, onClick: () -> Unit) {
    val look = LocalLook.current; val color = look.of(h.kind)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (on) color.copy(alpha = 0.18f) else cardSurface(look)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Column(Modifier.weight(1f)) {
            Text(h.name, color = if (h.named) look.fg else look.dim, fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(line(h), color = look.dim, fontSize = 11.sp, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (new) HudTag("NEW", look.fg)
        val near = Nearness.of(h.kind, h.dbm)
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) { repeat(4) { i -> Box(Modifier.size(4.dp, (6 + i * 4).dp).clip(RoundedCornerShape(2.dp)).background(if (near * 4f >= i + 0.2f) color else look.grid)) } }
    }
}

@Composable
private fun BlueprintCard(s: ScanState, compared: Compared?, act: ScanActions) {
    val look = LocalLook.current; val b = s.blueprint
    HudCard(borderColor = if (b != null) look.ok.copy(alpha = 0.45f) else null) {
        if (s.place == null) {
            Text("Save this as a blueprint?", color = look.fg, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
            Text("Say where you are first, on the Now page. Then this can be kept as what that place looks like.", color = look.dim, fontSize = 12.sp, fontFamily = look.face)
            return@HudCard
        }
        if (b == null) {
            Text("Keep this as ${s.label}'s blueprint", color = look.fg, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
            Text("Then the next scan here shows what's new and what's gone. The names you see are kept on this phone, and nowhere else.", Modifier.padding(vertical = 6.dp), color = look.dim, fontSize = 12.sp, fontFamily = look.face)
            HudActionButton("Save the blueprint", Icons.Rounded.BookmarkAdd, act.save)
            return@HudCard
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text("${b.label}'s blueprint", color = look.fg, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
                Text("${b.regulars.size} things that belong here · ${b.scans} scan${if (b.scans == 1) "" else "s"} · last ${relativeTime(b.lastMs)}", color = look.dim, fontSize = 12.sp, fontFamily = look.face)
            }
            compared?.match?.let { Column(horizontalAlignment = Alignment.End) { Text("${(it * 100).roundToInt()}%", color = look.ok, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = look.face); Text("the same", color = look.dim, fontSize = 11.sp, fontFamily = look.face) } }
        }
        compared?.let { c ->
            Text(when { c.new.isEmpty() && c.missing.isEmpty() -> "Just like last time."; else -> listOfNotNull(c.new.size.takeIf { it > 0 }?.let { "$it new" }, c.missing.size.takeIf { it > 0 }?.let { "$it missing" }).joinToString(" · ") }, Modifier.padding(top = 8.dp), color = look.fg, fontSize = 13.sp, fontFamily = look.face)
            c.missing.take(4).forEach { m -> Text("Not here now: ${m.name}", color = look.dim, fontSize = 12.sp, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Keep it fresh", color = look.fg, fontSize = 13.sp, fontFamily = look.face); Text("A short scan every six hours or so, only while you're here and Places is on.", color = look.dim, fontSize = 11.sp, fontFamily = look.face)
            }
            Switch(b.fresh, act.fresh)
        }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (compared != null && compared.new.isNotEmpty()) HudSecondaryButton("Add this scan to it", onClick = act.save)
            HudSecondaryButton("Forget it", onClick = act.forget, tint = look.hazard)
        }
    }
}

/** How many of one kind there are; tapped, it shows only those. */
@Composable
internal fun KindPill(k: RadioKind, n: Int, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val look = LocalLook.current
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(look.of(k).copy(alpha = if (on) 0.3f else 0.1f)).clickable(onClick = onClick).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$n", color = look.of(k), fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = look.face); Text(k.label, color = look.fg, fontSize = 11.sp, fontFamily = look.face, maxLines = 1)
    }
}

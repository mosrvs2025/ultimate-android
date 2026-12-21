package app.ultimate.drive

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val mint = Color(0xFF71F6D3)
private val haze = Color(0xFFB4C9DA)
private val panel = Color(0xFF142439)
private val dimInk = Color(0xFF0C1A2A)

/** What each tile draws beside its title: a small live picture of the reading. */
internal enum class Glyph { Wave, Glow, Compass, Level, Gauge, Pin, Rings, Bars, Dot }

internal data class Tile(val reading: BlueprintSense.Reading, val glyph: Glyph, val extra: Any? = null)

/** The tiles for what the phone senses right now, from [feed]. Only readings this phone actually has are shown. */
internal fun tiles(feed: BlueprintFeed, graph: List<Float>, location: Boolean, bluetooth: Boolean, now: Long): List<Tile> = buildList {
    add(Tile(BlueprintSense.motion(BlueprintSense.spread(graph)), Glyph.Wave, graph))
    feed.lux?.let { add(Tile(BlueprintSense.light(it), Glyph.Glow)) }
    feed.azimuth?.let { add(Tile(BlueprintSense.heading(it), Glyph.Compass, it)) }
    feed.gravity?.let { g -> add(Tile(BlueprintSense.tilt(g[0], g[1], g[2]), Glyph.Level, g)) }
    feed.pressure?.let { add(Tile(BlueprintSense.pressure(it, feed.pressureChange(now)), Glyph.Bars)) }
    feed.fieldUt?.let { add(Tile(BlueprintSense.magnetic(it), Glyph.Gauge)) }
    if (location && feed.fixTime != null) add(Tile(BlueprintSense.gps(feed.accuracyM, feed.speedMps, ((now - (feed.fixTime ?: now)) / 1_000_000_000L).coerceAtLeast(0)), Glyph.Pin))
    if (bluetooth) feed.devices(now).let { (n, best) -> add(Tile(BlueprintSense.bluetooth(n, best), Glyph.Rings)) }
    if (feed.wifiSeen.isNotEmpty()) add(Tile(BlueprintSense.wifi(feed.wifiSeen), Glyph.Rings))
    feed.near?.let { add(Tile(BlueprintSense.proximity(it), Glyph.Dot)) }
    feed.humidity?.let { add(Tile(BlueprintSense.humidity(it), Glyph.Gauge)) }
    feed.temperature?.let { add(Tile(BlueprintSense.temperature(it), Glyph.Gauge)) }
}

/**
 * "Around you": a grid of plain-language tiles. Each says what the phone senses in a word or two ("Dim", "Facing north-east",
 * "12 devices around"), the number underneath, and a tap opens one sentence on what it means.
 */
@Composable
internal fun AroundYou(tiles: List<Tile>) {
    var open by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                pair.forEach { t ->
                    SenseTile(t, open == t.reading.title, Modifier.weight(1f).fillMaxHeight()) {
                        open = if (open == t.reading.title) null else t.reading.title
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
            // The meaning of the tapped tile opens full width under its row, so it has room to read.
            pair.firstOrNull { it.reading.title == open }?.let { t ->
                Text(t.reading.meaning, color = Color.White, fontSize = 14.sp, lineHeight = 19.sp,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(dimInk).border(1.dp, mint.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
                        .clickable { open = null }.padding(14.dp))
            }
        }
    }
}

@Composable
private fun SenseTile(t: Tile, expanded: Boolean, modifier: Modifier, onTap: () -> Unit) {
    val r = t.reading
    Column(modifier.clip(RoundedCornerShape(18.dp))
        .background(Brush.verticalGradient(listOf(Color(0xFF173049), panel)))
        .border(1.dp, if (expanded) mint.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.06f), RoundedCornerShape(18.dp))
        .clickable(onClick = onTap).semantics { contentDescription = "${r.title}: ${r.label}, ${r.value}. Tap for what this means." }
        .padding(12.dp).animateContentSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlyphView(t, Modifier.size(26.dp))
            Spacer(Modifier.width(8.dp))
            Text(r.title, color = haze, fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f))
            Text(if (expanded) "×" else "?", color = mint.copy(alpha = 0.7f), fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text(r.label, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, lineHeight = 20.sp, maxLines = 2)
        Text(r.value, color = mint, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
private fun GlyphView(t: Tile, modifier: Modifier) {
    val level by animateFloatAsState(t.reading.level, spring(stiffness = 120f), label = "level")
    when (t.glyph) {
        Glyph.Compass -> {
            // The needle turns the short way round, so it doesn't spin all the way when crossing north.
            var shown by remember { mutableFloatStateOf((t.extra as? Float) ?: 0f) }
            val target = (t.extra as? Float) ?: 0f
            val delta = ((target - shown % 360 + 540) % 360) - 180
            val angle by animateFloatAsState(shown + delta, spring(stiffness = 80f), label = "needle")
            LaunchedEffect(target) { shown += delta }
            Canvas(modifier.rotate(-angle)) {
                drawCircle(haze.copy(alpha = 0.35f), style = Stroke(1.2.dp.toPx()))
                val c = center; val r = size.minDimension / 2 - 2.dp.toPx()
                drawPath(Path().apply { moveTo(c.x, c.y - r); lineTo(c.x - 3.5.dp.toPx(), c.y); lineTo(c.x + 3.5.dp.toPx(), c.y); close() }, Color(0xFFFF7A6B))
                drawPath(Path().apply { moveTo(c.x, c.y + r); lineTo(c.x - 3.5.dp.toPx(), c.y); lineTo(c.x + 3.5.dp.toPx(), c.y); close() }, haze)
            }
        }
        Glyph.Level -> {
            // A spirit level: the bubble drifts the way the phone leans.
            val g = t.extra as? FloatArray
            val bx by animateFloatAsState(((g?.get(0) ?: 0f) / 9.81f).coerceIn(-1f, 1f), spring(stiffness = 90f), label = "bx")
            val by by animateFloatAsState(((g?.get(1) ?: 0f) / 9.81f).coerceIn(-1f, 1f), spring(stiffness = 90f), label = "by")
            Canvas(modifier) {
                val r = size.minDimension / 2
                drawCircle(haze.copy(alpha = 0.35f), style = Stroke(1.2.dp.toPx()))
                drawCircle(haze.copy(alpha = 0.25f), r * 0.3f, style = Stroke(1.dp.toPx()))
                drawCircle(mint, 4.dp.toPx(), Offset(center.x - bx * (r - 5.dp.toPx()), center.y + by * (r - 5.dp.toPx())))
            }
        }
        Glyph.Wave -> {
            val values = (t.extra as? List<*>)?.filterIsInstance<Float>().orEmpty().takeLast(40)
            Canvas(modifier) {
                if (values.size < 2) return@Canvas
                val m = values.average().toFloat()
                val path = Path()
                values.forEachIndexed { i, v ->
                    val x = size.width * i / (values.size - 1)
                    val y = center.y - ((v - m) / 1.5f).coerceIn(-1f, 1f) * center.y
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, mint, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        Glyph.Glow -> Canvas(modifier) {
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE08A).copy(alpha = 0.25f + 0.75f * level), Color.Transparent)), size.minDimension / 2)
            drawCircle(Color(0xFFFFE08A).copy(alpha = 0.4f + 0.6f * level), size.minDimension * (0.12f + 0.12f * level))
        }
        Glyph.Gauge -> Canvas(modifier) {
            val s = Size(size.width - 4.dp.toPx(), size.height - 4.dp.toPx()); val tl = Offset(2.dp.toPx(), 2.dp.toPx())
            drawArc(haze.copy(alpha = 0.3f), 140f, 260f, false, tl, s, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
            drawArc(mint, 140f, 260f * level.coerceIn(0.02f, 1f), false, tl, s, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
        }
        Glyph.Bars -> Canvas(modifier) {
            val w = size.width / 4
            listOf(0.35f, 0.55f, 0.75f).forEachIndexed { i, h -> drawRect(mint.copy(alpha = 0.4f + 0.2f * i), Offset(w * i + w * 0.5f, size.height * (1 - h)), Size(w * 0.7f, size.height * h)) }
        }
        Glyph.Pin -> Canvas(modifier) {
            drawCircle(mint.copy(alpha = 0.18f + 0.3f * level), size.minDimension / 2)
            drawCircle(mint, 4.dp.toPx())
        }
        Glyph.Rings -> Canvas(modifier) {
            val n = (1 + (level * 3).toInt()).coerceIn(1, 3)
            for (i in 1..3) drawCircle(if (i <= n) mint else haze.copy(alpha = 0.25f), size.minDimension / 2 * i / 3f, style = Stroke(1.5.dp.toPx()))
        }
        Glyph.Dot -> Canvas(modifier) { drawCircle(if (t.reading.value == "near") Color(0xFFFFB86B) else mint, 5.dp.toPx()) }
    }
}

/**
 * An optional source: what it is, whether it's on, and what it has found. Its dot breathes while it's still looking (searching for
 * satellites, scanning for devices) and holds still once it has something, so it's clear at a glance what each is doing.
 */
@Composable
internal fun SourceChip(name: String, state: String, on: Boolean, looking: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val pulse = if (looking) {
        val t = rememberInfiniteTransition(label = "look")
        t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a").value
    } else 1f
    Row(Modifier.clip(RoundedCornerShape(50)).background(if (on) Color(0xFF173F45) else panel)
        .border(1.dp, if (on) mint.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.08f), RoundedCornerShape(50))
        .clickable(enabled = enabled, onClick = onClick).semantics { contentDescription = "$name: $state. Tap to turn ${if (on) "off" else "on"}." }
        .heightIn(min = 44.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(if (on) mint.copy(alpha = pulse) else haze.copy(alpha = 0.35f)))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.padding(vertical = 6.dp)) {
            Text(name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(state, color = if (on) mint else haze, fontSize = 11.sp, maxLines = 1)
        }
    }
}

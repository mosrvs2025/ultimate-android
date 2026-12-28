package app.ultimate.alfie

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.TextButton
import app.ultimate.core.motionOn
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.launch

/** The web of your days, as he sees it. */
@Composable
internal fun Mind(onExit: () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); var found by remember { mutableStateOf<Pair<List<Link>, Int>?>(null) }; var crossed by remember { mutableIntStateOf(LinkMemory.wrong(c).size) }
    var keeps by remember { mutableStateOf(DayBook.on(c)) }
    LaunchedEffect(Unit) { found = LinkMemory.all(c) }
    fun again() { crossed = LinkMemory.wrong(c).size; scope.launch { found = LinkMemory.all(c) } }
    MindPage(found?.first, found?.second ?: 0, crossed, { LinkMemory.cross(c, it); again() }, { LinkMemory.forgive(c); again() }, keeps, { DayBook.set(c, it); keeps = it; again() }, onExit)
}

private val GLOW = Color(0xFF7DF3E6); private val STAR = Color(0xFFB9A7FF)

/** [links] null: still looking. */
@Composable
internal fun MindPage(links: List<Link>?, days: Int, crossed: Int, onWrong: (Link) -> Unit, onForgive: () -> Unit, keeps: Boolean, onKeep: (Boolean) -> Unit, onExit: () -> Unit) {
    var picked by remember { mutableStateOf<String?>(null) }; val all = links.orEmpty()
    val measured = remember { Measure.entries.flatMap { listOf(Links.low(it), Links.high(it)) }.toSet() }; val dots = remember(all) { MindMap.place(all) { it in measured } }; val at = remember(dots) { dots.associateBy { it.thing } }
    LaunchedEffect(at) { if (picked !in at) picked = null }
    val moves = motionOn(); var s by remember { mutableFloatStateOf(0f) }
    // Thirty pictures a second, and only while you look.
    if (moves && all.isNotEmpty()) LaunchedEffect(Unit) { val t0 = withFrameNanos { it }; var last = 0L; while (true) withFrameNanos { if (it - last > 30_000_000) { last = it; s = (it - t0) / 1e9f } } }
    Column(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF231C52), Color(0xFF0A0C22), Color(0xFF05060F)))).systemBarsPadding()) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White) }; Text("What goes with what", color = Color.White, style = MaterialTheme.typography.titleLarge) }
        val names = rememberTextMeasurer(); val pick by rememberUpdatedState(picked); val now by rememberUpdatedState(dots)
        Canvas(Modifier.fillMaxWidth().weight(1f).semantics { contentDescription = "${all.size} links between ${dots.size} things" }.pointerInput(Unit) { detectTapGestures { p -> val rx = size.width / 2f - 44.dp.toPx(); val ry = size.height / 2f - 40.dp.toPx()
            val hit = now.minByOrNull { hypot(size.width / 2f + it.x * rx - p.x, size.height / 2f + it.y * ry - p.y) }?.takeIf { hypot(size.width / 2f + it.x * rx - p.x, size.height / 2f + it.y * ry - p.y) < 44.dp.toPx() }?.thing; picked = hit.takeIf { it != pick } } }) {
            val u = 1.dp.toPx(); val rx = size.width / 2 - 44 * u; val ry = size.height / 2 - 40 * u
            fun spot(d: MindMap.Dot, i: Int) = Offset(size.width / 2 + d.x * rx + sin(s * 0.5f + i * 1.7f) * 3 * u, size.height / 2 + d.y * ry + sin(s * 0.4f + i * 2.3f) * 3 * u)
            for (i in 0 until 60) drawCircle(Color.White, (0.5f + (i % 3) * 0.35f) * u, Offset((i * 0.618f % 1f) * size.width, (i * 0.379f % 1f) * size.height), alpha = 0.16f + 0.12f * sin(s + i))
            val where = dots.mapIndexed { i, d -> d.thing to spot(d, i) }.toMap()
            for ((i, l) in all.withIndex()) {
                val a = where[l.cause] ?: continue; val b = where[l.effect] ?: continue; val on = picked == null || picked == l.cause || picked == l.effect; val k = if (on) 1f else 0.15f
                val m = Offset((a.x + b.x) / 2 + (b.y - a.y) * 0.14f, (a.y + b.y) / 2 - (b.x - a.x) * 0.14f); val w = (1.2f + 3.5f * (l.with - l.without).toFloat()) * u; val line = Path().apply { moveTo(a.x, a.y); quadraticTo(m.x, m.y, b.x, b.y) }
                drawPath(line, STAR, 0.12f * k, Stroke(w * 3.5f, cap = StrokeCap.Round)); drawPath(line, Brush.linearGradient(listOf(STAR, GLOW), a, b), 0.6f * k, Stroke(w, cap = StrokeCap.Round))
                // A spark runs from what came first to what followed.
                if (moves && on) { val t = (s * 0.32f + i * 0.37f) % 1f; val q = 1 - t; val p = Offset(q * q * a.x + 2 * q * t * m.x + t * t * b.x, q * q * a.y + 2 * q * t * m.y + t * t * b.y); drawCircle(GLOW, 7 * u, p, 0.25f); drawCircle(Color.White, 2.6f * u, p, sin(t * 3.14f)) }
            }
            for (d in dots) { val p = where.getValue(d.thing); val on = picked == null || picked == d.thing || all.any { picked == it.cause && it.effect == d.thing || picked == it.effect && it.cause == d.thing }; val k = if (on) 1f else 0.25f; val r = (if (d.measured) 13 else 8) * u; val ink = if (d.measured) GLOW else STAR
                drawCircle(Brush.radialGradient(listOf(ink.copy(alpha = 0.55f * k), Color.Transparent), p, r * 2.6f), r * 2.6f, p); drawCircle(ink, r, p, k); drawCircle(Color.White, r * 0.45f, p - Offset(r * 0.2f, r * 0.25f), 0.7f * k)
                if (picked == d.thing) drawCircle(Color.White, r + 4 * u, p, style = Stroke(1.6f * u))
                val t = names.measure(d.thing, TextStyle(Color.White.copy(alpha = k), 13.sp, if (d.measured) FontWeight.SemiBold else FontWeight.Normal), TextOverflow.Ellipsis, maxLines = 1, constraints = androidx.compose.ui.unit.Constraints(maxWidth = (118 * u).toInt()))
                drawText(t, topLeft = Offset((p.x - t.size.width / 2).coerceIn(4 * u, (size.width - t.size.width - 4 * u).coerceAtLeast(4 * u)), p.y + r + 3 * u)) }
        }
        Column(Modifier.padding(12.dp).fillMaxWidth().heightIn(max = 270.dp).clip(RoundedCornerShape(26.dp)).background(Color(0xCC161A38)).verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val soft = Color(0xFFB8BEDB); val mine = all.filter { picked == it.cause || picked == it.effect }
            when {
                links == null -> Text("Looking through your days\u2026", color = soft)
                all.isEmpty() -> { Text("Nothing sure yet", color = Color.White, style = MaterialTheme.typography.titleMedium); Text(if (days == 0) "I can't see your days. Unlock You, and connect Health Connect or tell me about your shifts." else "I looked at $days days. I only show what is clearly more than chance, and that takes a few weeks.", color = soft) }
                mine.isEmpty() -> { Text("${all.size} ${if (all.size == 1) "thing goes" else "things go"} together in $days days", color = Color.White, style = MaterialTheme.typography.titleMedium); Text("Tap a star. They happen together more often than chance would do it, but that doesn't prove one causes the other.", color = soft) }
                else -> mine.sortedBy { it.chance }.forEach { l -> Row(verticalAlignment = Alignment.CenterVertically) { Text(MindMap.say(l), Modifier.weight(1f), color = Color.White); TextButton({ onWrong(l) }) { Text("Not true") } } }
            }
            if (crossed > 0 && mine.isEmpty()) TextButton(onForgive) { Text(if (crossed == 1) "Bring back the one you crossed out" else "Bring back the $crossed you crossed out") }
            // Kept longer only when you say so, and thrown away the moment you say that.
            if (links != null && mine.isEmpty()) { var sure by remember(keeps) { mutableStateOf(false) }
                if (!keeps) { OutlinedButton({ onKeep(true) }, Modifier.fillMaxWidth()) { Text("Remember my days for a year") }; Text("Your phone forgets after a month, and which apps you used after a week. With more days I find more. They stay on this phone.", color = soft, style = MaterialTheme.typography.bodySmall) }
                else TextButton({ if (sure) onKeep(false) else sure = true }) { Text(if (sure) "Tap again to throw away the days I kept" else "I remember your days for a year. Stop") } }
        }
    }
}

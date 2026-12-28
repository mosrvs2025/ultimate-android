package app.ultimate.shift

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.ultimate.core.alive.Button
import java.time.ZoneId
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.launch

/** A shift as it was felt, ready to be drawn. */
internal class Felts(val story: List<Felt>, val path: List<Path.Dot>, val runs: List<Pair<String, Int>>) {
    companion object {
        /** Walking comes last: there is always more of it than of anything you would count. Standing about isn't something you count. */
        private val STILL = setOf("standing", "break", "waiting")
        fun of(looks: List<Look>, lessons: Map<String, List<Look>>): Felts? { if (looks.size < 10) return null; val mind = Feel.mind(lessons) ?: return null; val s = Feel.story(looks, mind)
            return Felts(s, Path.of(looks), lessons.keys.filter { it.lowercase() !in STILL }.map { it to Feel.runs(s, it).size }.filter { it.second > 0 }.sortedWith(compareBy({ it.first.equals("Walking", true) }, { -it.second }))) }
    }
}
internal val FEEL_STARTERS = listOf("Pushing carts", "Walking", "Sweeping", "Standing")
private val INK = listOf(Color(0xFF5DE4C7), Color(0xFFFFB454), Color(0xFFB79BFF), Color(0xFF7FB8FF), Color(0xFFFF8FA3), Color(0xFFA5E075))
internal fun ink(what: String?, known: Collection<String>): Color = if (what == null) Color(0xFF6B7280) else INK[known.sorted().indexOf(what).coerceAtLeast(0) % INK.size]

/** Teaching it, and the switch. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FeelTeach(st: FeelStore.State, on: Boolean, now: Long, onSwitch: (Boolean) -> Unit, onTeach: (String) -> Unit, onStop: () -> Unit, onForget: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    val say = MaterialTheme.typography; val dim = MaterialTheme.colorScheme.onSurfaceVariant; var pick by rememberSaveable { mutableStateOf<String?>(null) }; var other by rememberSaveable { mutableStateOf("") }
    Text("Count my runs", style = say.titleMedium, fontWeight = FontWeight.SemiBold)
    val t = st.teaching
    if (t != null) { val away = now < st.from; Text(if (away) "Phone in your pocket: ${((st.from - now + 999) / 1000)}" else t, style = say.headlineSmall, fontWeight = FontWeight.Bold); Text(if (away) "Put it where you carry it at work. It buzzes when it starts." else "Keep going. It buzzes when it's done.", color = dim)
        LinearProgressIndicator({ if (away) 0f else ((now - st.from).toFloat() / (st.to - st.from).coerceAtLeast(1)).coerceIn(0f, 1f) }, Modifier.fillMaxWidth()); TextButton(onStop) { Text("Stop") }; return@Column }
    val ready = st.lessons.count { it.value.size >= 10 } >= 2
    Text(if (ready) "It guesses what you're doing from how your pocket moves, and counts it." else "Do something for one minute with the phone in your pocket, and it learns how that feels. Teach it at least two things.", color = dim)
    st.said?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
    val exam = remember(st.lessons) { Feel.exam(st.lessons) }
    st.lessons.forEach { (n, l) -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Canvas(Modifier.height(12.dp).aspectRatio(1f)) { drawCircle(ink(n, st.lessons.keys)) }
        Column(Modifier.weight(1f)) { Text("  $n"); exam[n]?.let { e -> Text("   " + if (e > 0.85) "I know this well" else if (e > 0.6) "I mix this up sometimes. Teach it once more" else "Too much like something else", style = say.bodySmall, color = dim) } }
        TextButton({ onTeach(n) }) { Text(if (l.size < 20) "Again" else "More") }; IconButton({ onForget(n) }) { Icon(Icons.Rounded.Close, "Forget $n") } } }
    val left = FEEL_STARTERS - st.lessons.keys
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { left.forEach { n -> FilterChip(pick == n, { pick = if (pick == n) null else n }, { Text(n) }) }; FilterChip(pick == "", { pick = if (pick == "") null else "" }, { Text("Something else") }) }
    if (pick == "") OutlinedTextField(other, { other = it.take(24).replace('\n', ' ') }, Modifier.fillMaxWidth(), placeholder = { Text("What do you call it?") }, singleLine = true, shape = RoundedCornerShape(20.dp))
    pick?.let { p -> val n = p.ifEmpty { other.trim() }; Button({ onTeach(n); pick = null; other = "" }, enabled = n.isNotEmpty()) { Text(if (n.isEmpty()) "Teach it" else "Teach it ${n.lowercase()}") } }
    if (ready || on) Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Feel my shifts"); Text(if (st.feeling) "Feeling now. The notification has a Stop button." else "Only while a shift is running. Motion only, and it stays on this phone.", style = say.bodySmall, color = dim) }; Switch(on, onSwitch) }
}

/** The shift again: what it felt like, how many times, and the way you went. Drag along it, or let it play. */
@Composable
internal fun FeelReplay(f: Felts, known: Collection<String>, h24: Boolean, start: Float = 1f) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    val say = MaterialTheme.typography; val dim = MaterialTheme.colorScheme.onSurfaceVariant; val at = remember(f.story.size) { Animatable(start) }; val scope = rememberCoroutineScope(); val from = f.story.first().from; val to = max(f.story.last().to, from + 1); val t = from + ((to - from) * at.value).toLong(); val here = f.story.lastOrNull { it.from <= t } ?: f.story.first()
    if (f.runs.isEmpty()) Text("Nothing it knows yet in this shift.") else { val (n, k) = f.runs.first(); Text("$k ${if (k == 1) "run" else "runs"} of ${n.lowercase()}", style = say.headlineSmall, fontWeight = FontWeight.Bold); val each = remember(f) { Feel.runs(f.story, n).map { it.seconds }.sorted().let { if (it.isEmpty()) 0L else it[it.size / 2] } }; Text("Usually ${if (each < 90) "$each seconds" else "${(each + 30) / 60} minutes"} each", color = dim); if (f.runs.size > 1) Text(f.runs.drop(1).joinToString(", ") { "${it.first} ${it.second}×" }, color = dim) }
    if (f.path.size > 5) Way(f, known, t)
    // The whole shift as a ribbon.
    Canvas(Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).pointerInput(f) { detectHorizontalDragGestures { c, _ -> c.consume(); scope.launch { at.snapTo((c.position.x / size.width).coerceIn(0f, 1f)) } } }) {
        for (x in f.story) { val a = (x.from - from).toFloat() / (to - from) * size.width; val b = (x.to - from).toFloat() / (to - from) * size.width; drawRect(ink(x.what, known).copy(alpha = if (x.what == null) 0.3f else 0.45f + 0.5f * x.sure.toFloat()), Offset(a, 0f), Size((b - a).coerceAtLeast(1f), size.height)) }
        val p = at.value * size.width; drawLine(Color.White, Offset(p, 0f), Offset(p, size.height), 3.dp.toPx(), StrokeCap.Round) }
    Row(verticalAlignment = Alignment.CenterVertically) { Text(app.ultimate.schedule.ScheduleMath.time(t, ZoneId.systemDefault(), h24) + ", " + (here.what?.let { if (here.sure > 0.8) it else "maybe ${it.lowercase()}" } ?: "not sure"), Modifier.weight(1f)); TextButton({ scope.launch { if (at.isRunning) at.stop() else { if (at.value > 0.98f) at.snapTo(0f); at.animateTo(1f, tween((16_000 * (1 - at.value)).toInt(), easing = LinearEasing)) } } }) { Text(if (at.isRunning) "Pause" else "Play it back") } }
    Text("These are guesses. The way you went is worked out from steps and turns, so its shape is about right, not its place on a map.", style = say.bodySmall, color = dim)
}

/** The way as a ribbon of light over a floor, later parts higher. Drag to turn it. */
@Composable
private fun Way(f: Felts, known: Collection<String>, t: Long) {
    var round by remember { mutableFloatStateOf(0.5f) }; val p = f.path; val step = (p.size / 1500).coerceAtLeast(1); val dots = remember(f) { val s = f.story.iterator(); var cur = s.next(); p.filterIndexed { i, _ -> i % step == 0 }.map { d -> while (d.at >= cur.to && s.hasNext()) cur = s.next(); d to cur.what } }
    val mx = remember(f) { (p.minOf { it.x } + p.maxOf { it.x }) / 2 }; val my = remember(f) { (p.minOf { it.y } + p.maxOf { it.y }) / 2 }; val wide = remember(f) { p.maxOf { kotlin.math.hypot(it.x - mx, it.y - my) }.coerceAtLeast(5.0) }; val t0 = p.first().at; val long = (p.last().at - t0).coerceAtLeast(1)
    Canvas(Modifier.fillMaxWidth().aspectRatio(1.25f).clip(RoundedCornerShape(22.dp)).background(Color(0xFF070B1C)).pointerInput(Unit) { detectHorizontalDragGestures { c, d -> c.consume(); round += d / size.width * 3.2f } }) {
        val c = cos(round.toDouble()); val s = sin(round.toDouble()); val k = size.width * 0.43 / wide; val lift = size.height * 0.34
        fun at(x: Double, y: Double, h: Double): Offset { val a = (x - mx) * c - (y - my) * s; val b = (x - mx) * s + (y - my) * c; return Offset((size.width / 2 + a * k).toFloat(), (size.height * 0.66 - b * k * 0.42 - h * lift).toFloat()) }
        for (i in -4..4) { val q = i / 4.0 * wide; val g = Color(0xFF5DE4C7).copy(alpha = 0.09f); drawLine(g, at(mx + q, my - wide, 0.0), at(mx + q, my + wide, 0.0), 1.dp.toPx()); drawLine(g, at(mx - wide, my + q, 0.0), at(mx + wide, my + q, 0.0), 1.dp.toPx()) }
        var last: Offset? = null; var head: Pair<Offset, Color>? = null
        for ((d, w) in dots) { if (d.at > t) break; val o = at(d.x, d.y, (d.at - t0).toDouble() / long); val col = ink(w, known); last?.let { l -> drawLine(col.copy(alpha = 0.16f), l, o, 9.dp.toPx(), StrokeCap.Round); drawLine(col, l, o, 2.6.dp.toPx(), StrokeCap.Round) }; last = o; head = o to col }
        head?.let { (o, col) -> drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.8f), Color.Transparent), o, 22.dp.toPx()), 22.dp.toPx(), o); drawCircle(Color.White, 5.dp.toPx(), o) }
    }
}

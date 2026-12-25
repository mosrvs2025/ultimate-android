package app.ultimate.echo

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** What Echo hears, kept from frame to frame: how much moves at each distance, fading, and the last seconds of it. */
class Sight {
    /** For each distance, near first: 0 is as still as usual, 1 a clear hand. */
    val glow = FloatArray(BANDS); val past = Waterfall(150, BANDS)
    var frame: SonarFrame? = null; private set
    var tick by mutableIntStateOf(0)
    fun add(f: SonarFrame) {
        if (f === frame) return; frame = f; val m = f.fix.motion
        for (b in 0 until BANDS) { val lo = b * m.size / BANDS; val hi = ((b + 1) * m.size / BANDS).coerceIn(lo + 1, maxOf(lo + 1, m.size)); var top = 0f; for (i in lo until minOf(hi, m.size)) top = maxOf(top, m[i])
            glow[b] = maxOf(glow[b] * 0.8f, level(top)) }
        past.push(FloatArray(BANDS) { glow[it] }) { heat(it) }; tick++
    }
    val cm get() = frame?.fix?.rangeM?.takeIf { !it.isNaN() }?.let { Math.round(it * 100).toInt() }
    /** How far above the room's usual jitter the hand is, 0 to 1. */
    val clear get() = frame?.fix?.confidence?.let { level(it.toFloat()) } ?: 0f
    val loud get() = frame?.fix?.interference == true
    companion object { const val BANDS = 36; /** 2 times the usual change is nothing, 20 times is very clear. */ fun level(times: Float) = ((times - 2f) / 18f).coerceIn(0f, 1f) }
}

/** Looking out from the phone like a bat: a band for each distance, lit by what moves there. Which side it is on isn't known, so it goes all the way across. */
@Composable
fun EchoSight(sight: Sight, modifier: Modifier) {
    val tick = sight.tick; val cm = sight.cm.takeIf { tick >= 0 }
    Box(modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFF05070D))) {
        Canvas(Modifier.matchParentSize()) {
            if (tick < 0) return@Canvas
            val from = Offset(size.width / 2, size.height - 16.dp.toPx()); val far = size.height - 58.dp.toPx(); val band = far / Sight.BANDS
            fun arc(r: Float, c: Color, w: Float) = drawArc(c, 218f, 104f, false, Offset(from.x - r, from.y - r), Size(r * 2, r * 2), style = Stroke(w, cap = StrokeCap.Round))
            for (m in listOf(0.25f, 0.5f, 0.75f, 1f)) arc(far * m, Color.White.copy(alpha = 0.13f), 1.dp.toPx())
            for (b in 0 until Sight.BANDS) { val v = sight.glow[b]; if (v > 0.03f) arc((b + 0.5f) * band, Color(heat(0.35f + 0.65f * v)).copy(alpha = 0.25f + 0.7f * v), band * 1.05f) }
            cm?.let { val r = (it / 100f).coerceAtMost(1f) * far; arc(r, Color(0xFFFF8A5C).copy(alpha = 0.3f), 12.dp.toPx()); arc(r, Color(0xFFFFB38F), 3.5.dp.toPx()) }
            drawRoundRect(Color.White.copy(alpha = 0.85f), Offset(from.x - 17.dp.toPx(), from.y - 2.dp.toPx()), Size(34.dp.toPx(), 5.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
        }
        Column(Modifier.padding(10.dp)) {
            Text(cm?.let { "$it cm" } ?: if (sight.frame == null) "Starting…" else "Listening", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(if (sight.loud) "Other sound in the way" else if (cm != null) "to your hand" else "nothing moving", color = if (sight.loud) Color(0xFFFFC857) else Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
        }
    }
}

/** The last few seconds, distance upwards: a swipe is a short bright mark, a push a line that comes down. */
@Composable
fun EchoPast(sight: Sight, modifier: Modifier) {
    val tick = sight.tick
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFF05070D))) {
        Canvas(Modifier.matchParentSize()) { if (tick >= 0) drawImage(sight.past.bitmap.asImageBitmap(), IntOffset.Zero, IntSize(sight.past.width, sight.past.height), IntOffset.Zero, IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Low) }
        Text("1 m", Modifier.align(Alignment.TopStart).padding(5.dp).background(Color(0xB305070D), RoundedCornerShape(6.dp)).padding(5.dp, 1.dp), color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp); Text("the phone", Modifier.align(Alignment.BottomStart).padding(5.dp).background(Color(0xB305070D), RoundedCornerShape(6.dp)).padding(5.dp, 1.dp), color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp); Text("now", Modifier.align(Alignment.BottomEnd).padding(5.dp).background(Color(0xB305070D), RoundedCornerShape(6.dp)).padding(5.dp, 1.dp), color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp)
    }
}

/** A bar with what it measures next to it. */
@Composable
fun EchoMeter(label: String, value: Float, words: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    val v by animateFloatAsState(value.coerceIn(0f, 1f), spring(0.9f, 500f), label = "meter")
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Text(label, Modifier.width(96.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        Canvas(Modifier.weight(1f).height(8.dp)) { val y = size.height / 2; val r = size.height / 2; drawLine(color.copy(alpha = 0.18f), Offset(r, y), Offset(size.width - r, y), size.height, StrokeCap.Round); if (v > 0.01f) drawLine(color, Offset(r, y), Offset(r + (size.width - 2 * r) * v, y), size.height, StrokeCap.Round) }
        Text(words, Modifier.width(84.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** The examples of a gesture: in each place the sound that was kept, time across and distance up. Green when Echo had guessed it. */
@Composable
fun EchoTakes(takes: List<Teaching.Take>, of: Int, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) { repeat(of) { i -> val t = takes.getOrNull(i); val pop = remember(t == null) { Animatable(if (t == null) 1f else 0.4f) }
        LaunchedEffect(t == null) { pop.animateTo(1f, spring(0.45f, 420f)) }
        val idle = MaterialTheme.colorScheme.surfaceContainerHighest
        Box(Modifier.weight(1f).height(52.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }.clip(RoundedCornerShape(10.dp)).background(if (t == null) idle else Color(0xFF05070D)), Alignment.Center) {
            if (t == null) Text("${i + 1}", color = MaterialTheme.colorScheme.onSurfaceVariant) else Canvas(Modifier.matchParentSize()) {
                val top = t.picture.maxOf { it.max() }.coerceAtLeast(1f); val w = size.width / t.picture.size; val h = size.height / SonarFeatures.BINS
                t.picture.forEachIndexed { x, f -> f.forEachIndexed { b, v -> val k = (v / top).let { it * it }; if (k > 0.08f) drawRect(Color(heat(k)), Offset(x * w, size.height - (b + 1) * h), Size(w + 1, h + 1), alpha = 0.3f + 0.7f * k) } }
                drawRoundRect(if (t.guess == null) Color(0xFF7FD3FF) else if (t.right) Color(0xFF3DDC97) else Color(0xFFFFC857), style = Stroke(2.5.dp.toPx()), cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()))
            }
        } } }
}

/** What Echo makes of it, in words that can be checked. */
fun learningWords(t: Teaching, label: String): String { val s = t.score(label); return when {
    t.of(label).isEmpty() -> "Each one you do shows up here as the sound Echo keeps"
    s == null -> "Kept. From the next one on, Echo guesses first, by sound alone"
    s.second == 1 -> if (s.first == 1) "Echo knew the last one by sound alone" else "Echo didn't know the last one yet. It learned from it"
    else -> "By sound alone Echo got ${s.first} of the last ${s.second} right"
} }

/** Teaching one gesture: what the camera sees next to what Echo hears, and what has been kept so far. */
@Composable
fun TeachBoard(label: String, how: String, at: String, of: Int, teach: Teaching, kind: String, sight: Sight, note: String?, good: Boolean, camera: @Composable (Modifier) -> Unit) {
    val takes = teach.of(kind)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column { Text(at, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold); Text(how, style = MaterialTheme.typography.bodyMedium) }
        Row(Modifier.fillMaxWidth().height(230.dp), Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) { Text("The camera sees", Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.labelMedium); camera(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(20.dp)).background(Color.Black)) }
            Column(Modifier.weight(1f)) { Text("Echo hears", Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.labelMedium); EchoSight(sight, Modifier.fillMaxWidth().weight(1f)) }
        }
        val c = if (note == null) MaterialTheme.colorScheme.onSurfaceVariant else if (good) Color(0xFF3DDC97) else Color(0xFFFFC857)
        Text(note ?: "Do it when you're ready", Modifier.fillMaxWidth(), color = c, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { EchoTakes(takes, of)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Text(learningWords(teach, kind), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall); Text("${takes.size} of $of", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold) } }
        val tick = sight.tick; EchoMeter("Your hand", if (tick < 0) 0f else sight.clear, if (sight.loud) "too noisy" else if (sight.cm == null) "not heard" else if (sight.clear > 0.5f) "very clear" else if (sight.clear > 0.2f) "clear" else "faint")
        EchoPast(sight, Modifier.fillMaxWidth().height(76.dp))
    }
}

/** What Echo already knows: how many examples of each, and how often it is right about the ones it hasn't seen. */
@Composable
fun EchoKnows(m: GestureModel, right: Map<String, Double>) { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    LearnedNames.TEACHABLE.filter { m.count(it.first) > 0 }.forEach { (k, l) -> val n = m.count(k); EchoMeter(l, (right[k] ?: 0.0).toFloat(), (right[k]?.let { "${Math.round(it * 100)}% · " } ?: "") + "$n", color = if ((right[k] ?: 1.0) >= 0.8) MaterialTheme.colorScheme.primary else Color(0xFFFFC857)) }
    Text("How often Echo is right by sound alone, and how many examples it has.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
} }

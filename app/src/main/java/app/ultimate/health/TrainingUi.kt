package app.ultimate.health

import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.TextButton
import app.ultimate.core.alive.Slider
import app.ultimate.core.alive.FilterChip
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.ultimate.air.BodyPose
import app.ultimate.alfie.Conversation
import app.ultimate.alfie.LocalChat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.*

@Composable
internal fun OrbitGoal(value: Int, goal: Int, label: String) {
    if (goal <= 0) return
    val fill by animateFloatAsState((value.toFloat() / goal).coerceIn(0f, 1f), tween(360), label = "Daily progress")
    Row(Modifier.fillMaxWidth().background(Color(0xED10172C), RoundedCornerShape(24.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Canvas(Modifier.size(54.dp)) {
            val radius = size.minDimension * .42f
            val mint = Color(0xFF67FFE1)
            drawCircle(Color.White.copy(alpha = .15f), radius, style = Stroke(4.dp.toPx()))
            drawArc(Brush.sweepGradient(listOf(mint, Color(0xFFA799FF), mint)), -90f, fill * 360, false,
                Offset(center.x - radius, center.y - radius), androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
            val a = (fill * 2 * PI - PI / 2).toFloat()
            val star = center + Offset(cos(a), sin(a)) * radius
            drawCircle(mint.copy(alpha = .25f), 7.dp.toPx(), star)
            drawCircle(Color.White, 3.dp.toPx(), star)
            for (side in listOf(-1, 1)) drawCircle(Color.White, 2.5.dp.toPx(), center + Offset(side * 6.dp.toPx(), -2.dp.toPx()))
            drawArc(mint, 20f, 140f, false, center + Offset(-5.dp.toPx(), 0f),
                androidx.compose.ui.geometry.Size(10.dp.toPx(), 8.dp.toPx()), style = Stroke(1.6.dp.toPx()))
        }
        Column(Modifier.weight(1f)) {
            Text(if (value >= goal) "Goal reached ✦" else "Today · $label", color = Color(0xFF80F6DE))
            Text("$value / $goal" + if (value >= goal) " · $label" else "", color = Color.White, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
internal fun GoalEditor(ex: Exercise, goal: Int, set: (Int) -> Unit) {
    var editing by remember(ex) { mutableStateOf(false) }
    if (editing) {
        var input by remember { mutableStateOf(if (goal == 0) "" else goal.toString()) }
        AlertDialog(onDismissRequest = { editing = false }, title = { Text("Daily goal · ${ex.label}") },
            text = { OutlinedTextField(input, { input = it.filter { ch -> ch in '0'..'9' }.take(4) },
                label = { Text("Daily ${Training.units(ex)}") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) },
            confirmButton = { TextButton({ set(input.toInt()); editing = false }, enabled = (input.toIntOrNull() ?: 0) > 0) { Text("Save") } },
            dismissButton = { Row {
                if (goal > 0) TextButton({ set(0); editing = false }) { Text("Remove") }
                TextButton({ editing = false }) { Text("Cancel") }
            } })
    }
    TextButton({ editing = true }) { Text(if (goal > 0) "Edit daily goal · $goal ${Training.units(ex)}" else "Set a daily goal") }
}

@Composable
internal fun TrainingHub(store: WorkoutStore, sets: List<WorkoutSet>, today: Long) {
    val c = androidx.compose.ui.platform.LocalContext.current; var ex by remember { mutableStateOf(Exercise.PUSH_UP) }
    var goal by remember(ex) { mutableIntStateOf(store.target(ex)) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Exercise.entries.forEach { e -> FilterChip(ex == e, { ex = e }, { Text(e.label) }) }
    }
    GoalEditor(ex, goal) { goal = it; store.target(ex, it); app.ultimate.orb.Fresh.did(c, "goal") }
    OrbitGoal(Training.total(sets, today, ex), goal, ex.label + " · " + Training.units(ex))
    val days = (6 downTo 0).map { Training.total(sets, today - it, ex) }
    if (days.any { it > 0 }) {
        Text("Last 7 days · ${days.sum()} ${Training.units(ex)}", style = MaterialTheme.typography.labelMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            days.forEachIndexed { index, n ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$n", style = MaterialTheme.typography.labelSmall)
                    Box(Modifier.height(32.dp), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.width(14.dp).height((2f + 30f * n / days.maxOrNull()!!.toFloat()).dp)
                            .background(if (index == 6) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary, RoundedCornerShape(5.dp)))
                    }
                    Text(if (index == 6) "Now" else java.time.LocalDate.ofEpochDay(today - 6 + index).dayOfWeek.name.take(2), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
    var deleted by remember(sets) { mutableStateOf(false) }
    val clipId = store.replayId()
    val last = sets.firstOrNull { it.id == clipId }
    if (!deleted && last != null) {
        var show by remember { mutableStateOf(false) }
        TextButton({ show = !show }) { Text(if (show) "Hide replay" else "Replay · ${last.kind?.label} · ${java.time.LocalDate.ofEpochDay(last.day)}") }
        if (show) {
            MotionPlayer(store.replay(last.id))
            TextButton({ store.eraseReplay(); deleted = true }) { Text("Delete replay") }
        }
    }
}

@Composable
internal fun MotionPlayer(data: String) {
    val count = data.length / MotionStrip.WIDTH
    if (count == 0) return
    var frame by remember(data) { mutableIntStateOf(0) }
    var playing by remember(data) { mutableStateOf(false) }
    LaunchedEffect(playing, data) {
        while (playing && frame < count - 1) { delay(160); if (playing) frame++ }
        playing = false
    }
    Canvas(Modifier.fillMaxWidth().height(190.dp).background(Color(0xFF09132B), RoundedCornerShape(18.dp))) {
        fun point(i: Int): Offset? {
            if (i !in BodyPose.L_SHOULDER..BodyPose.R_ANKLE) return null
            val k = frame * MotionStrip.WIDTH + (i - BodyPose.L_SHOULDER) * 2
            val x = MotionStrip.decode(data[k]) ?: return null
            val y = MotionStrip.decode(data[k+1]) ?: return null
            return Offset(x * size.width, y * size.height)
        }
        BodyPose.BONES.forEach { (a,b) ->
            val p = point(a); val q = point(b)
            if (p != null && q != null) {
                drawLine(Color(0x4462E9FF), p, q, 9.dp.toPx(), StrokeCap.Round)
                drawLine(Color(0xFF7BFDE3), p, q, 2.dp.toPx(), StrokeCap.Round)
                drawCircle(Color.White, 3.dp.toPx(), p)
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton({
            if (frame == count - 1) frame = 0
            playing = !playing
        }) { Text(if (playing) "Pause" else "Play") }
        if (count > 1) Slider(frame.toFloat(), { playing = false; frame = it.roundToInt() }, Modifier.weight(1f), valueRange = 0f..(count - 1).toFloat())
    }
    Text("Approximate movement only · ${frame+1} / $count frames", style = MaterialTheme.typography.labelSmall)
}

@Composable
internal fun SetReview(set: WorkoutSet, prior: Int, total: Int, goal: Int) {
    val c = LocalContext.current
    val engine = LocalChat.engine ?: return
    if (!engine.ready(c)) return
    val scope = rememberCoroutineScope()
    var answer by remember(set.id) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    if (answer.isEmpty()) OutlinedButton({
        busy = true
        scope.launch {
            try {
                answer = engine.answer(c, Training.prompt(set, prior, total, goal), Conversation())?.takeIf { it.isNotBlank() } ?: "Alfie couldn't summarize this set."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { answer = "${app.ultimate.orb.Called.now} can't answer right now." }
            finally { busy = false }
        }
    }, enabled = !busy) { Text(if (busy) "Reading totals…" else "Ask ${app.ultimate.orb.Called.now} about my numbers") }
    else Text("${app.ultimate.orb.Called.now}, on this phone. May be wrong.\n$answer")
}

package app.ultimate.health

import app.ultimate.core.alive.Button
import app.ultimate.core.glassFill
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.clickable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import app.ultimate.core.alive.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import app.ultimate.core.alive.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.screentime.ScreenTime
import app.ultimate.screentime.UsageMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Health: everything your phone and watch record about your body, in one place, read from Health Connect (where
 * Samsung Health puts what the watch measures), plus live heart rate from the watch. Then the part no single app does:
 * patterns between your health and how you use your phone. Read-only, on the phone, only the kinds you allow.
 */
class HealthTool(private val context: android.content.Context) : Tool {
    override val id = "health"
    override val title = "Health"
    override val tagline = "Steps, sleep, heart and body from your watch, and how they relate to your phone use"
    override val icon = Icons.Rounded.MonitorHeart
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline: StateFlow<String> = MutableStateFlow("Your health, in one place")
    override val library: StateFlow<List<LibraryItem>> = MutableStateFlow(emptyList())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
    @Composable
    override fun Screen(onExit: () -> Unit, launch: ToolLaunch) {
        BackHandler(onBack = onExit)
        val c = LocalContext.current
        val available = remember { HealthReader.available(c) }
        var granted by remember { mutableStateOf<Set<HealthKind>>(emptySet()) }
        var days by remember { mutableStateOf<List<HealthDay>>(emptyList()) }
        var phone by remember { mutableStateOf<List<PhoneDay>>(emptyList()) }
        var loading by remember { mutableStateOf(true) }
        var reload by remember { mutableIntStateOf(0) }
        val live by LiveHeart.bpm.collectAsStateWithLifecycle()
        val ask = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { reload++ }

        LaunchedEffect(reload) {
            loading = true
            if (available) {
                granted = HealthReader.granted(c)
                days = withContext(Dispatchers.IO) { runCatching { HealthReader.days(c, HealthReader.readable(c)) }.getOrDefault(emptyList()) }
            }
            phone = withContext(Dispatchers.IO) { phoneDays(c) }
            loading = false
        }
        val today = app.ultimate.core.rememberToday()
        val byDay = days.associateBy { it.day }
        val workoutStore = remember { WorkoutStore(c) }
        var sets by remember { mutableStateOf(workoutStore.all()) }
        var counting by remember { mutableStateOf(false) }
        // The camera counter fills the screen (and has its own Back); it is only there in builds that carry body tracking.
        if (counting) { WorkoutCameraHook.content?.invoke(workoutStore) { counting = false; sets = workoutStore.all() }; if (WorkoutCameraHook.content != null) return }

        Scaffold(topBar = { TopAppBar(title = { Text("Health") }, navigationIcon = { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }) }) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                live?.takeIf { System.currentTimeMillis() - it.second < 30_000 }?.let { (bpm, _) -> LiveHeartCard(bpm) }

                if (!available) Card("Health Connect isn't available", "It's built into Android 14 and later; on older phones, install \"Health Connect\" from the Play Store. Your watch's data reaches it through Samsung Health.")
                // Setup: what's allowed, one kind at a time.
                if (available && granted.size < HealthKind.entries.size) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (granted.isEmpty()) "Connect your health data" else "Add more", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text("Choose what Ultimate may read. It's read-only and stays on this phone.", style = MaterialTheme.typography.bodySmall)
                    HealthKind.entries.forEach { k ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) { Text(k.title, fontWeight = FontWeight.SemiBold); Text(k.what, style = MaterialTheme.typography.bodySmall) }
                            Switch(k in granted, { if (k !in granted) ask.launch(k.permissions) })
                        }
                    }
                    Text("Watch data missing? In Samsung Health: Settings → Health Connect → allow Samsung Health to share each type.", style = MaterialTheme.typography.bodySmall)
                }

                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                else if (granted.isNotEmpty() && days.isEmpty()) Card("Nothing recorded yet", "Health Connect has no data for these kinds in the last 60 days. If your watch records them, turn on sharing in Samsung Health (Settings → Health Connect).")

                // Today, at a glance.
                if (days.isNotEmpty()) {
                    val t = byDay[today]; val night = byDay[today]?.sleepMin ?: byDay[today - 1]?.sleepMin
                    Text("Today", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        t?.steps?.let { Tile("Steps", "%,d".format(it)) }
                        night?.let { Tile("Sleep", HealthInsights.hm(it.toInt())) }
                        (t?.restingHr ?: days.lastOrNull { it.restingHr != null }?.restingHr)?.let { Tile("Resting heart", "$it bpm") }
                        (t?.hrvMs ?: days.lastOrNull { it.hrvMs != null }?.hrvMs)?.let { Tile("HRV", "${it.roundToInt()} ms") }
                        t?.activeKcal?.let { Tile("Active", "${it.roundToInt()} kcal") }
                        t?.distanceM?.let { Tile("Distance", "%.1f km".format(it / 1000)) }
                        (t?.spo2 ?: days.lastOrNull { it.spo2 != null }?.spo2)?.let { Tile("Blood oxygen", "${it.roundToInt()}%") }
                        days.lastOrNull { it.weightKg != null }?.weightKg?.let { Tile("Weight", "%.1f kg".format(it)) }
                    }
                    // This week against last: each card says how much, which way, and whether that is the good way.
                    val deltas = remember(days) { HealthDepth.weekly(days, today) }
                    if (deltas.isNotEmpty()) {
                        Text("This week vs last", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { deltas.forEach { DeltaCard(it) } }
                    }
                    // Steps goal: seven days at a glance, tap a day for its count.
                    val goal = remember(days) { HealthDepth.stepGoal(days, today) }
                    if (goal.days.any { it.second != null }) GoalStrip(goal, byDay)
                    // Sleep by stage for the last week.
                    val nights = remember(days) { HealthDepth.nights(days, today) }
                    if (nights.isNotEmpty()) SleepStages(nights)
                    HealthDepth.worthDoing(days, today).takeIf { it.isNotEmpty() }?.let { todo ->
                        Text("Worth doing", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.tertiaryContainer).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            todo.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer) }
                            Text("Plain observations from your own numbers, not medical advice.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.7f))
                        }
                    }
                }

                // The new part: health and phone use, together.
                val insights = remember(days, phone) { HealthInsights.find(days, phone) }
                Text("Patterns", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (insights.isEmpty()) Text(
                    if (phone.isEmpty()) "Allow usage access (Screen time asks for it) to set your phone use beside your health." else "No clear patterns yet. They appear once there are at least ${HealthInsights.MIN_DAYS} days with both sides recorded and a strong enough link.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                insights.forEach { i ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerHigh).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(i.title, fontWeight = FontWeight.SemiBold)
                        Text(i.text, style = MaterialTheme.typography.bodyMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Strength ", style = MaterialTheme.typography.labelSmall)
                            LinearProgressIndicator({ i.strength.toFloat() }, Modifier.width(120.dp))
                        }
                    }
                }

                if (days.isNotEmpty()) {
                    Text("Last 30 days", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Bars("Steps", (today - 29..today).map { byDay[it]?.steps?.toFloat() }, MaterialTheme.colorScheme.primary, (today - 29..today).toList())
                    Bars("Sleep (hours)", (today - 29..today).map { byDay[it]?.sleepMin?.let { m -> m / 60f } }, Color(0xFF8B7CF6), (today - 29..today).toList())
                    Bars("Resting heart rate", (today - 29..today).map { byDay[it]?.restingHr?.toFloat() }, Color(0xFFFF6B6B), (today - 29..today).toList())
                    val w = days.filter { it.day >= today - 29 }; val count = w.sumOf { it.workouts }
                    if (count > 0) Text("Workouts: $count in 30 days, ${HealthInsights.hm(w.sumOf { it.workoutMin }.toInt())} in all", style = MaterialTheme.typography.bodyMedium)
                }

                WorkoutCard(workoutStore, sets, { sets = it }, if (WorkoutCameraHook.content != null) ({ counting = true }) else null)
                FoodCard()
                Card("What Android doesn't share", "ECG readings, the raw signals behind body composition, and blood pressure from Samsung's own monitor stay inside Samsung Health Monitor: they're regulated medical features that other apps can't read. Everything else your watch records can show up here once Samsung Health shares it.")
                TextButton({ reload++ }) { Text("Refresh") }
            }
        }
    }
}

@Composable
private fun LiveHeartCard(bpm: Int) {
    val beat = rememberInfiniteTransition(label = "beat")
    val scale by beat.animateFloat(1f, 1.18f, infiniteRepeatable(tween((60_000 / bpm.coerceAtLeast(30)) / 2), RepeatMode.Reverse), label = "scale")
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFF3A1720)).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Favorite, null, Modifier.graphicsLayer { scaleX = scale; scaleY = scale }, tint = Color(0xFFFF6B6B))
        Column(Modifier.padding(start = 14.dp)) {
            Text("$bpm bpm", fontSize = 28.sp, fontWeight = FontWeight.Black, color = Color.White)
            Text("Live from your watch", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f))
        }
    }
}

@Composable
private fun DeltaCard(d: HealthDepth.Delta) {
    val good = Color(0xFF3DDC97); val bad = Color(0xFFFF8A65)
    val tint = when (d.good) { true -> good; false -> bad; null -> MaterialTheme.colorScheme.onSurfaceVariant }
    fun fmt(v: Double) = when (d.metric) {
        HealthDepth.Metric.Steps -> "%,d".format(v.roundToInt()); HealthDepth.Metric.Sleep -> HealthInsights.hm(v.roundToInt())
        HealthDepth.Metric.RestingHr -> "${v.roundToInt()} bpm"; HealthDepth.Metric.Hrv -> "${v.roundToInt()} ms"; HealthDepth.Metric.Active -> "${v.roundToInt()} kcal"
    }
    Column(Modifier.width(165.dp).clip(RoundedCornerShape(16.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp)) {
        Text(d.metric.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(fmt(d.now), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text((if (d.flat) "• " else if (d.up) "▲ " else "▼ ") + HealthDepth.pctText(d), color = tint, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Text("was ${fmt(d.before)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Two weeks as a small line, this week bolder.
        val pts = d.daily; val max = pts.filterNotNull().maxOrNull() ?: 1.0; val min = pts.filterNotNull().minOrNull() ?: 0.0
        Canvas(Modifier.fillMaxWidth().height(28.dp).padding(top = 6.dp)) {
            fun y(v: Double) = size.height * (1f - ((v - min) / (max - min).coerceAtLeast(1e-6)).toFloat().coerceIn(0f, 1f))
            val step = size.width / (pts.size - 1).coerceAtLeast(1)
            var prev: Offset? = null
            pts.forEachIndexed { i, v -> val o = v?.let { Offset(i * step, y(it)) }; if (o != null && prev != null) drawLine(tint.copy(alpha = if (i >= 7) 1f else 0.4f), prev!!, o, strokeWidth = if (i >= 7) 4f else 2.5f); prev = o }
        }
    }
}

/** Food and water, by hand: today's meals with an optional calorie guess, a glass counter, and the week at a glance. Stays on the phone. */
@Composable
private fun FoodCard() {
    val context = LocalContext.current
    val store = remember { FoodJournalStore(context) }
    var entries by remember { mutableStateOf(store.entries()) }
    var water by remember { mutableStateOf(store.water()) }
    var adding by remember { mutableStateOf(false) }
    val today = app.ultimate.core.rememberToday()
    val now = FoodJournal.day(entries, water, today)
    val week = FoodJournal.week(entries, water, today)
    if (adding) AddFoodDialog({ adding = false }) { meal, text, kcal -> entries = store.add(FoodEntry(java.util.UUID.randomUUID().toString(), today, System.currentTimeMillis(), meal, text, kcal)); adding = false }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerHigh).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Food and water", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            now.kcal?.let { Text("$it kcal today", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("💧 ${now.glasses} of ${FoodJournal.WATER_GOAL} glasses", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            androidx.compose.material3.OutlinedButton({ water = store.setWater(today, now.glasses - 1) }, enabled = now.glasses > 0) { Text("−") }
            Spacer(Modifier.width(8.dp))
            androidx.compose.material3.FilledTonalButton({ water = store.setWater(today, now.glasses + 1) }) { Text("+ Glass") }
        }
        androidx.compose.material3.LinearProgressIndicator({ (now.glasses.toFloat() / FoodJournal.WATER_GOAL).coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
        if (now.entries.isEmpty()) Text("Nothing logged today. Tap Add to note a meal or snack.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        now.entries.forEach { e ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(e.text, style = MaterialTheme.typography.bodyMedium); Text(e.meal + (e.kcal?.let { " · $it kcal" } ?: ""), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                androidx.compose.material3.TextButton({ entries = store.remove(e.id) }) { Text("✕") }
            }
        }
        Button({ adding = true }, Modifier.fillMaxWidth()) { Text("Add food or a drink") }
        FoodJournal.summary(week)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Text("Kept on this phone only.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddFoodDialog(onDismiss: () -> Unit, onAdd: (String, String, Int?) -> Unit) {
    var meal by remember { mutableStateOf(FoodJournal.MEALS[(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)).let { h -> if (h < 11) 0 else if (h < 16) 1 else if (h < 21) 2 else 3 }]) }
    var text by remember { mutableStateOf("") }
    var kcal by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Add to today") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FoodJournal.MEALS.forEach { m -> androidx.compose.material3.FilterChip(meal == m, { meal = m }, { Text(m) }) } }
            androidx.compose.material3.OutlinedTextField(text, { text = it }, label = { Text("What was it?") }, singleLine = true)
            androidx.compose.material3.OutlinedTextField(kcal, { kcal = it.filter { c -> c.isDigit() }.take(5) }, label = { Text("Calories (optional)") }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
        } },
        confirmButton = { TextButton({ onAdd(meal, text.trim(), kcal.toIntOrNull()) }, enabled = text.isNotBlank()) { Text("Add") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

/** The step goal over the last week: a ring for how many days hit it, and a bar for each day that can be tapped. */
@Composable
private fun GoalStrip(g: HealthDepth.Goal, byDay: Map<Long, HealthDay>) {
    var picked by remember { mutableStateOf<Long?>(null) }
    val shown = picked ?: g.days.last().first
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerHigh).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // What the tapped bar says, big, so a tap visibly does something: the day, its steps, and how close it came to the goal.
        val steps = byDay[shown]?.steps
        Row(verticalAlignment = Alignment.Bottom) {
            Text(steps?.let { "%,d".format(it) } ?: "–", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text("  steps · " + java.time.LocalDate.ofEpochDay(shown).let { "${it.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())} ${it.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())} ${it.dayOfMonth}" } + (steps?.let { "  ·  ${(it * 100 / 8000).coerceAtMost(999)}% of goal" } ?: "  ·  nothing recorded"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 4.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Steps goal · 8,000", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("${g.hit} of ${g.days.size} days" + if (g.streak >= 2) " · ${g.streak} in a row 🔥" else "", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Row(Modifier.fillMaxWidth().height(64.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            val max = (g.days.mapNotNull { byDay[it.first]?.steps }.maxOrNull() ?: 8000L).coerceAtLeast(8000L)
            g.days.forEach { (d, hit) ->
                val steps = byDay[d]?.steps ?: 0L
                Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp)).clickable { picked = d }, contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.fillMaxWidth().fillMaxHeight((steps.toFloat() / max).coerceIn(0.04f, 1f)).clip(RoundedCornerShape(8.dp))
                        .background(when (hit) { true -> Color(0xFF3DDC97).copy(alpha = if (shown == d) 1f else 0.6f); false -> MaterialTheme.colorScheme.primary.copy(alpha = if (shown == d) 1f else 0.45f); null -> MaterialTheme.colorScheme.outlineVariant })
                        .then(if (shown == d) Modifier.border(2.dp, Color.White, RoundedCornerShape(8.dp)) else Modifier))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            g.days.forEach { (d, _) -> Text(java.time.LocalDate.ofEpochDay(d).dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** Seven nights as stacked bars: deep, REM and light sleep. Tap a night for its breakdown. */
@Composable
private fun SleepStages(nights: List<HealthDepth.Night>) {
    var picked by remember { mutableStateOf<HealthDepth.Night?>(null) }
    val deep = Color(0xFF5E4BDB); val rem = Color(0xFFB388FF); val light = Color(0xFF8B7CF6).copy(alpha = 0.45f)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerHigh).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Sleep by stage", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("avg ${HealthInsights.hm(nights.map { it.total }.average().roundToInt())}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        val max = nights.maxOf { it.total }.coerceAtLeast(8 * 60L)
        Row(Modifier.fillMaxWidth().height(80.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            nights.forEach { n ->
                Column(Modifier.weight(1f).fillMaxHeight(n.total.toFloat() / max).clip(RoundedCornerShape(8.dp)).clickable { picked = n }) {
                    Box(Modifier.fillMaxWidth().weight(n.light.coerceAtLeast(1).toFloat()).background(light))
                    if (n.rem > 0) Box(Modifier.fillMaxWidth().weight(n.rem.toFloat()).background(rem))
                    if (n.deep > 0) Box(Modifier.fillMaxWidth().weight(n.deep.toFloat()).background(deep))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            nights.forEach { n -> Text(java.time.LocalDate.ofEpochDay(n.day).dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Text(picked?.let { "${HealthInsights.hm(it.total.toInt())}: deep ${HealthInsights.hm(it.deep.toInt())}, REM ${HealthInsights.hm(it.rem.toInt())}, light ${HealthInsights.hm(it.light.toInt())}" } ?: "Tap a night. Dark is deep sleep, purple is REM, pale is light.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Tile(label: String, value: String) {
    Column(Modifier.width(150.dp).clip(RoundedCornerShape(16.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Card(title: String, text: String) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerHigh).padding(14.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold); Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
    }
}

/**
 * A day-by-day bar chart; gaps are days with nothing recorded. Tap a bar, or drag across the chart, to read that day's date and
 * value; letting go leaves it showing. With nothing touched it shows the latest day.
 */
@Composable
private fun Bars(title: String, values: List<Float?>, color: Color, days: List<Long>) {
    val max = values.filterNotNull().maxOrNull()?.takeIf { it > 0 } ?: return
    var picked by remember(values) { mutableStateOf<Int?>(null) }
    val shown = picked ?: values.indexOfLast { it != null }
    val v = values.getOrNull(shown)
    fun fmt(x: Float) = if (x >= 100) "%,d".format(x.roundToInt()) else "%.1f".format(x)
    val label = days.getOrNull(shown)?.let { d -> java.time.LocalDate.ofEpochDay(d).let { "${it.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())} ${it.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())} ${it.dayOfMonth}" } }
    Column {
        Row {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            if (label != null) Text(label + " · " + (v?.let { fmt(it) } ?: "no data"), style = MaterialTheme.typography.labelLarge, color = color)
        }
        Box(Modifier.fillMaxWidth().height(70.dp).padding(top = 4.dp)) {
            Canvas(
                Modifier.fillMaxSize().pointerInput(values) {
                    detectTapGestures { o -> picked = (o.x / (size.width / values.size)).toInt().coerceIn(0, values.size - 1) }
                }.pointerInput(values) {
                    detectHorizontalDragGestures(onDragStart = { o -> picked = (o.x / (size.width / values.size)).toInt().coerceIn(0, values.size - 1) }) { change, _ ->
                        picked = (change.position.x / (size.width / values.size)).toInt().coerceIn(0, values.size - 1)
                    }
                },
            ) {
                val w = size.width / values.size
                values.forEachIndexed { i, x ->
                    if (x != null) { val h = size.height * (x / max); drawRect(if (i == shown) color else color.copy(alpha = if (picked == null) 1f else 0.45f), Offset(i * w + w * 0.15f, size.height - h), Size(w * 0.7f, h)) }
                    else if (i == shown) drawRect(color.copy(alpha = 0.25f), Offset(i * w + w * 0.15f, size.height - 3.dp.toPx()), Size(w * 0.7f, 3.dp.toPx()))
                }
            }
        }
    }
}

/** Each day's screen time and its midnight-to-5am part, from Android's usage log (needs usage access). */
internal fun phoneDays(c: android.content.Context, count: Int = 60): List<PhoneDay> = runCatching {
    val st = ScreenTime(c); val now = System.currentTimeMillis()
    val today = UsageMath.startOfDay(now); val from = today - (count - 1) * 86_400_000L
    val events = st.events(from - 3_600_000L, now)
    if (events.isEmpty()) return emptyList()
    (0 until count).map { d ->
        val start = from + d * 86_400_000L
        val total = UsageMath.totals(events, start, minOf(start + 86_400_000L, now)).values.sum()
        val late = UsageMath.totals(events, start, minOf(start + 5 * 3_600_000L, now)).values.sum()
        PhoneDay(Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay(), total / 60_000, late / 60_000)
    }
}.getOrDefault(emptyList())

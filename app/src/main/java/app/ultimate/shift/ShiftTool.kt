package app.ultimate.shift

import app.ultimate.core.orSay
import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.core.GooeySwitch
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.Scaffold
import app.ultimate.core.alive.TopAppBar
import app.ultimate.core.motionOn
import app.ultimate.schedule.ScheduleMath
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What you did at work: hours, steps, and which job took them. */
class ShiftTool : Tool {
    override val id = "shift"
    override val title = "My shift"
    override val tagline = "Your steps, hours and jobs at work"
    override val icon = Icons.Rounded.Badge
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("Steps, hours and jobs")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = ShiftScreen(Shifts.get(LocalContext.current), onExit)
}

private val COLORS = listOf(Color(0xFF2FB8FF), Color(0xFFFF9F43), Color(0xFF9B7BFF), Color(0xFF2ED6A1), Color(0xFFFF6B9A), Color(0xFFFFD23F))
private val REST = Color(0xFF7C8AA0)
/** The same colour for a job everywhere. */
internal fun tint(job: String?, jobs: List<Job>): Color = when { job == null -> Color(0xFF5B8DB8); job.equals(Job.BREAK, true) -> REST; else -> COLORS[(jobs.filter { !it.rest }.indexOfFirst { it.name.equals(job, true) }.takeIf { it >= 0 } ?: (job.hashCode() and 0xff)) % COLORS.size] }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ShiftScreen(shifts: Shifts, onExit: () -> Unit, fixed: Long? = null) {
    BackHandler(onBack = onExit)
    val c = LocalContext.current; val s by shifts.now.collectAsStateWithLifecycle(); val past by shifts.past.collectAsStateWithLifecycle(); val jobs by shifts.jobs.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(fixed ?: System.currentTimeMillis()) }; if (fixed == null) LaunchedEffect(s) { while (true) { now = System.currentTimeMillis(); delay(15_000) } }
    val snack = remember { SnackbarHostState() }; val scope = rememberCoroutineScope(); val h24 = android.text.format.DateFormat.is24HourFormat(c); val miles = ShiftMath.milesHere()
    var counts by remember { mutableStateOf(ShiftKeeper.mayCount(c)) }; var adding by remember { mutableStateOf(false) }; var open by remember { mutableStateOf<Long?>(null) }
    val askCount = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> counts = ok; if (ok && shifts.now.value != null) ShiftKeeper.listen(c) }
    val feels = remember { FeelStore.get(c) }; val feel by feels.state.collectAsStateWithLifecycle(); var feeling by remember { mutableStateOf(FeelService.wanted(c)) }; LaunchedEffect(Unit) { FeelService.follow(c) }
    fun begin() { shifts.begin(); if (!counts) askCount.launch(Manifest.permission.ACTIVITY_RECOGNITION) }

    Scaffold(topBar = { TopAppBar(title = { Text("My shift") }, navigationIcon = { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }) }, snackbarHost = { SnackbarHost(snack) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val cur = s
            if (cur == null) Panel {
                Text(if (past.isEmpty()) "At work?" else "Ready when you are", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Start your shift and tell your helper what you're on: \u201cI'm on carts\u201d. It counts your steps, and asks when your pace changes.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button({ begin() }, Modifier.fillMaxWidth().height(54.dp)) { Text("Start my shift", fontSize = 17.sp) }
            } else {
                Panel {
                    val steps by animateIntAsState(cur.steps, tween(if (motionOn()) 900 else 0), label = "steps")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(tint(cur.job, jobs))); Text(cur.job?.let { "On $it" } ?: "At work", Modifier.weight(1f).padding(start = 9.dp), fontWeight = FontWeight.SemiBold)
                        Text(ShiftMath.time(cur.lasted(now)) + if (shifts.rate > 0f && cur.until != null && cur.until > now) ", " + money(shifts.rate, cur.lasted(now)) else "", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(verticalAlignment = Alignment.Bottom) { Text(ShiftMath.num(steps), fontSize = 58.sp, fontWeight = FontWeight.Bold, lineHeight = 60.sp); Text("  steps", Modifier.padding(bottom = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Fact("Around", ShiftMath.far(cur.steps, miles), Modifier.weight(1f)); Fact("Last 10 min", ShiftMath.num(ShiftMath.steps(cur, now - 10 * ShiftMath.MIN, now)), Modifier.weight(1f))
                        if (cur.until != null && cur.until > now) Fact("To go", ShiftMath.time(cur.until - now), Modifier.weight(1f)) else if (shifts.rate > 0f) Fact("So far", money(shifts.rate, cur.lasted(now)), Modifier.weight(1f))
                    }
                    ShiftGraph(cur, now, jobs, h24)
                    if (!counts) TextButton({ askCount.launch(Manifest.permission.ACTIVITY_RECOGNITION) }) { Text("Let it count your steps") }
                    else if (!ShiftKeeper.canCount(c)) Text("This phone has no step counter, so only time is kept.", style = MaterialTheme.typography.bodySmall)
                }
                Panel {
                    Text("What are you on?", fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        jobs.forEach { j -> JobChip(j.name, tint(j.name, jobs), cur.job.equals(j.name, true)) { shifts.on(j.name) } }
                        JobChip("New", MaterialTheme.colorScheme.outline, false, plus = true) { adding = true }
                    }
                }
                val hours = Hours.all(cur, now)
                if (hours.isNotEmpty()) Panel {
                    Text("Hour by hour", fontWeight = FontWeight.SemiBold); Text("Know your hours already? Fill them in and it won't ask.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val pick = Hours.recent(cur, jobs)
                    hours.forEach { h -> val live = now in h until h + Hours.H; val had = cur.plan[h]
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).then(if (live) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest) else Modifier).padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(Hours.label(h, ZoneId.systemDefault(), h24), Modifier.width(70.dp), fontWeight = if (live) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { (pick.map { it.name } + "").forEach { n -> HourChip(n.ifBlank { "Nothing" }, if (n.isBlank()) REST else tint(n, jobs), had != null && had.equals(n, true)) { shifts.hour(h, n) } } }
                        } }
                }
                val by = ShiftMath.byJob(cur, now).filter { it.first != null }
                if (by.isNotEmpty()) Panel { Text("So far", fontWeight = FontWeight.SemiBold); JobBars(by, jobs) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Started ${ScheduleMath.time(cur.start, ZoneId.systemDefault(), h24)}", Modifier.weight(1f))
                    TextButton({ shifts.change { ShiftMath.startAt(it, it.start - 5 * ShiftMath.MIN, now) } }) { Text("5 min earlier") }; TextButton({ shifts.change { ShiftMath.startAt(it, it.start + 5 * ShiftMath.MIN, now) } }) { Text("later") }
                }
                Button({ val before = past; shifts.finish()?.let { d -> open = d.start; scope.launch { snack.showSnackbar(if (d.lasted(0) < 5 * ShiftMath.MIN) "Under five minutes, so it wasn't kept" else ShiftTalk.recap(d, before, miles)) } } }, Modifier.fillMaxWidth().height(54.dp)) { Text("End my shift", fontSize = 17.sp) }
            }

            cur?.let { x -> felts(feels, x.start, feel)?.let { f -> Panel { FeelReplay(f, feel.lessons.keys, h24) } } }
            Panel { var tick by remember { mutableLongStateOf(now) }; if (feel.teaching != null) LaunchedEffect(feel.teaching) { while (true) { tick = System.currentTimeMillis(); delay(250) } }
                FeelTeach(feel, feeling, if (fixed != null) fixed else tick, { feeling = it; FeelService.wanted(c, it) }, { FeelService.teach(c, it) }, { FeelService.stopTeaching(c) }, { feels.forget(it) }) }

            if (past.isNotEmpty()) {
                Panel {
                    Text("Your shifts", fontWeight = FontWeight.SemiBold)
                    val best = past.maxBy { it.steps }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { Fact("A usual one", ShiftMath.num(past.map { it.steps }.sorted()[past.size / 2]) + " steps", Modifier.weight(1f)); Fact("Your record", ShiftMath.num(best.steps) + " steps", Modifier.weight(1f)) }
                    val pace = remember(past) { ShiftMath.learned(past, now) }.filterKeys { it != Job.BREAK.lowercase() }
                    if (pace.isNotEmpty()) Text("Your pace: " + pace.entries.sortedByDescending { it.value }.joinToString(", ") { (j, p) -> "${jobs.firstOrNull { it.name.equals(j, true) }?.name ?: j} ${p.toInt()} a minute" }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                past.take(30).forEach { p -> Panel(Modifier.clickable(onClickLabel = "Show it") { open = if (open == p.start) null else p.start }) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(Instant.ofEpochMilli(p.start).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())), fontWeight = FontWeight.SemiBold); Text(ShiftMath.time(p.lasted(now)) + if (shifts.rate > 0f) ", " + money(shifts.rate, p.lasted(now)) else "", style = MaterialTheme.typography.bodySmall) }; Text(ShiftMath.num(p.steps), fontSize = 22.sp, fontWeight = FontWeight.Bold) }
                    if (open == p.start) {
                        ShiftGraph(p, p.end ?: now, jobs, h24); JobBars(ShiftMath.byJob(p, now).filter { it.first != null }, jobs)
                        ShiftMath.busiest(p)?.let { (at, n) -> Text("Busiest hour: from ${ScheduleMath.time(at, ZoneId.systemDefault(), h24)}, ${ShiftMath.num(n)} steps", style = MaterialTheme.typography.bodyMedium) }
                        felts(feels, p.start, feel)?.let { f -> FeelReplay(f, feel.lessons.keys, h24) }
                        TextButton({ shifts.remove(p); scope.launch { if (snack.showSnackbar("Shift deleted", "Undo") == SnackbarResult.ActionPerformed) shifts.restore(p) else feels.remove(p.start) } }) { Text("Delete this shift") }
                    }
                } }
            }
            Setup(shifts, jobs, snack)
            Spacer(Modifier.height(24.dp))
        }
    }
    if (adding) { var name by remember { mutableStateOf("") }
        AlertDialog({ adding = false }, title = { Text("A new job") }, text = { OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true) }, dismissButton = { TextButton({ adding = false }) { Text("Cancel") } },
            confirmButton = { TextButton({ shifts.addJob(name)?.let { if (shifts.now.value != null) shifts.on(it.name) }; adding = false }, enabled = name.isNotBlank()) { Text("Add") } }) }
}

private fun money(rate: Float, ms: Long): String = java.text.NumberFormat.getCurrencyInstance().format(rate * ms / 3_600_000.0)

/** What a shift felt like, worked out away from the screen, and again when more came in or something new was taught. */
@Composable private fun felts(store: FeelStore, start: Long, st: FeelStore.State): Felts? { var f by remember(start) { mutableStateOf<Felts?>(null) }; LaunchedEffect(start, st.version, st.lessons) { f = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { Felts.of(store.looks(start), st.lessons) } }; return f }
@Composable private fun Panel(m: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) = Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).then(m)) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content) }
@Composable private fun Fact(label: String, value: String, m: Modifier) = Column(m.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = 10.dp, vertical = 11.dp)) { Text(label, maxLines = 1, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(value, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, letterSpacing = 0.sp, maxLines = 1) }

@Composable private fun JobChip(name: String, color: Color, on: Boolean, plus: Boolean = false, click: () -> Unit) {
    val back by animateColorAsState(if (on) color else color.copy(alpha = 0.16f), label = "chip"); val big by animateFloatAsState(if (on) 1.05f else 1f, spring(0.45f, 420f), label = "size")
    Row(Modifier.graphicsLayer { scaleX = big; scaleY = big }.clip(CircleShape).background(back).clickable(onClick = click).padding(horizontal = 20.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        if (plus) Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Text(name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = if (on) Color(0xFF0B1220) else MaterialTheme.colorScheme.onSurface) }
}

@Composable private fun HourChip(name: String, color: Color, on: Boolean, click: () -> Unit) { val back by animateColorAsState(if (on) color else color.copy(alpha = 0.14f), label = "hour")
    Box(Modifier.clip(CircleShape).background(back).selectable(on, onClick = click).heightIn(min = 44.dp).padding(horizontal = 13.dp), contentAlignment = Alignment.Center) { Text(name, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, color = if (on) Color(0xFF0B1220) else MaterialTheme.colorScheme.onSurface) } }

@Composable private fun JobBars(by: List<Pair<String?, Span>>, jobs: List<Job>) { val most = by.maxOfOrNull { it.second.to }?.coerceAtLeast(1) ?: 1
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { by.forEach { (j, x) -> Column { Row { Text(j.orEmpty(), Modifier.weight(1f)); Text("${ShiftMath.time(x.to)}, ${ShiftMath.num(x.steps)} steps", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        val w by animateFloatAsState(x.to.toFloat() / most, spring(0.7f, 200f), label = "bar"); Box(Modifier.padding(top = 4.dp).fillMaxWidth(w.coerceIn(0.02f, 1f)).height(8.dp).clip(CircleShape).background(tint(j, jobs))) } } } }

/** The whole shift: a bar for each stretch of minutes, in the colour of what you were on. */
@Composable private fun ShiftGraph(s: Shift, now: Long, jobs: List<Job>, h24: Boolean) {
    val end = s.end ?: now; val spans = remember(s, now) { ShiftMath.spans(s, end) }; val bars = 48
    val each = ((maxOf(end, s.start + 30 * ShiftMath.MIN) - s.start) / bars).coerceAtLeast(ShiftMath.MIN)
    val v = remember(s, now) { FloatArray(bars).also { a -> s.minutes.forEachIndexed { i, n -> val k = (i * ShiftMath.MIN / each).toInt(); if (k < bars) a[k] += n.toFloat() } } }; val top = v.max().coerceAtLeast(100f)
    Column(Modifier.semantics { contentDescription = "Steps through the shift" }) {
        Canvas(Modifier.fillMaxWidth().height(96.dp)) { val w = size.width / bars
            for (i in 0 until bars) { val t = s.start + i * each + each / 2; if (t > end) break; val j = spans.lastOrNull { it.from <= t }?.job; val h = maxOf(4.dp.toPx(), size.height * v[i] / top); drawRoundRect(tint(j, jobs), Offset(i * w + w * 0.14f, size.height - h), Size(w * 0.72f, h), CornerRadius(w * 0.36f)) } }
        Row(Modifier.padding(top = 4.dp)) { val z = ZoneId.systemDefault(); Text(ScheduleMath.time(s.start, z, h24), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall); Text(if (s.end == null) "now" else ScheduleMath.time(end, z, h24), style = MaterialTheme.typography.bodySmall) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Setup(shifts: Shifts, jobs: List<Job>, snack: SnackbarHostState) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); var notice by remember { mutableStateOf(shifts.noticing) }; var place by remember { mutableStateOf(shifts.place) }; var always by remember { mutableStateOf(ShiftKeeper.mayAlways(c)) }; var looking by remember { mutableStateOf(false) }
    fun mark() { looking = true; scope.launch { val l = ShiftKeeper.whereAmI(c); looking = false; if (l == null) snack.showSnackbar("Couldn't find where you are. Is Location on?") else if (l.accuracy > 400) snack.showSnackbar("Only a rough spot right now. Try again near a window") else { shifts.place = l.latitude to l.longitude; place = shifts.place; ShiftKeeper.wake(); snack.showSnackbar("Got it. This is work") } } }
    val askPlace = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (ShiftKeeper.mayPlace(c)) mark() }
    val askAlways = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { always = ShiftKeeper.mayAlways(c) }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Notice when I'm at work", fontWeight = FontWeight.SemiBold); Text("Starts and ends your shift from your hours and the place you mark", style = MaterialTheme.typography.bodySmall) }; GooeySwitch(notice, { notice = it; shifts.noticing = it; ShiftKeeper.wake() }) }
        if (notice) {
            if (place == null) Button({ if (ShiftKeeper.mayPlace(c)) mark() else askPlace.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }, enabled = !looking) { Text(if (looking) "Looking\u2026" else "I'm at work now, remember this place") }
            else { Row(verticalAlignment = Alignment.CenterVertically) { Text("It knows where work is", Modifier.weight(1f)); TextButton({ shifts.place = null; place = null }) { Text("Forget") } }
                if (!always) { Text("Android only tells it where you are while Ultimate is open. To notice by itself, choose \u201cAllow all the time\u201d.", style = MaterialTheme.typography.bodySmall); TextButton({ if (android.os.Build.VERSION.SDK_INT >= 29) askAlways.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }) { Text("Choose it") } } }
            UsualHours(shifts)
            if (!app.ultimate.schedule.ScheduleReader.allowed(c)) Text("With your calendar allowed in Schedule, it also knows your hours.", style = MaterialTheme.typography.bodySmall)
        }
        var hourly by remember { mutableStateOf(shifts.hourly) }
        Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Ask me every hour", fontWeight = FontWeight.SemiBold); Text("At the top of each hour of a shift: which job, or nothing", style = MaterialTheme.typography.bodySmall) }; GooeySwitch(hourly, { hourly = it; shifts.hourly = it; ShiftKeeper.wake() }) }
        if (!app.ultimate.orb.Reminders.canNotify(c)) TextButton({ runCatching { c.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)) }.orSay(c) }) { Text("Allow notifications, for questions in your pocket") }
    }
    Panel {
        Text("Your jobs", fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { jobs.forEach { j -> Row(Modifier.clip(CircleShape).background(tint(j.name, jobs).copy(alpha = 0.18f)).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) { Text(j.name); if (j.rest) Spacer(Modifier.size(14.dp, 48.dp)) else IconButton({ shifts.removeJob(j) }) { Icon(Icons.Rounded.Close, "Remove ${j.name}", Modifier.size(16.dp)) } } } }
        var name by remember { mutableStateOf("") }
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Add a job") }, singleLine = true, trailingIcon = { IconButton({ if (shifts.addJob(name) != null) name = "" }, enabled = name.isNotBlank()) { Icon(Icons.Rounded.Add, "Add") } })
        var rate by remember { mutableStateOf(shifts.rate.takeIf { it > 0 }?.let { if (it % 1f == 0f) "${it.toInt()}" else "$it" }.orEmpty()) }
        OutlinedTextField(rate, { v -> rate = v.filter { it.isDigit() || it == '.' }.take(7); shifts.rate = rate.toFloatOrNull() ?: 0f }, Modifier.fillMaxWidth(), label = { Text("Pay per hour, if you like") }, supportingText = { Text("Shows what you've earned so far: before tax, breaks counted") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
    }
    Text("Kept on this phone only. Steps are counted from when a shift starts until it ends.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The hours you usually work, for when your calendar says nothing. */
@Composable private fun UsualHours(shifts: Shifts) {
    val c = LocalContext.current; val h24 = android.text.format.DateFormat.is24HourFormat(c); var u by remember { mutableStateOf(shifts.usual) }
    fun save(v: Usual?) { u = v; shifts.usual = v; ShiftKeeper.wake() }
    fun say(m: Int) = java.time.LocalTime.of(m / 60, m % 60).format(DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm a", Locale.getDefault()))
    fun ask(title: String, at: Int, then: (Int) -> Unit) = android.app.TimePickerDialog(c, { _, h, m -> then(h * 60 + m) }, at / 60, at % 60, h24).apply { setTitle(title) }.show()
    val now = u
    if (now == null) TextButton({ ask("Work starts at", 9 * 60) { a -> ask("And ends at", (a + 8 * 60) % 1440) { b -> save(Usual(a, b)) } } }) { Text("Set my usual hours") }
    else {
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Usually", Modifier.weight(1f)); TextButton({ ask("Work starts at", now.from) { save(now.copy(from = it)) } }) { Text(say(now.from)) }; Text("to"); TextButton({ ask("Work ends at", now.to) { save(now.copy(to = it)) } }) { Text(say(now.to)) }; IconButton({ save(null) }) { Icon(Icons.Rounded.Close, "Forget my usual hours", Modifier.size(18.dp)) } }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { (1..7).forEach { d -> val on = d in now.days; val day = java.time.DayOfWeek.of(d)
            Box(Modifier.size(42.dp).clip(CircleShape).background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest).selectable(on) { save(now.copy(days = if (on) now.days - d else now.days + d)) }.semantics { contentDescription = day.getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault()) }, contentAlignment = Alignment.Center) { Text(day.getDisplayName(java.time.format.TextStyle.NARROW, Locale.getDefault()), color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) } } }
    }
}

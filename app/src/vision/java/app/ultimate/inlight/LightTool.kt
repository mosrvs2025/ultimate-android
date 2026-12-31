package app.ultimate.inlight

import android.content.Context
import android.graphics.Bitmap
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.TextButton
import app.ultimate.health.LiveHeart
import app.ultimate.journal.JournalStore
import app.ultimate.orb.Fresh
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Light on closed eyes that makes you see patterns, at the speed that works best for you, and what you saw kept in your journal. */
class LightTool : Tool {
    override val id = "inner-light"
    override val title = "Inner light"
    override val tagline = "Close your eyes and let the flashlight paint patterns. It finds your speed and keeps what you saw"
    override val icon = Icons.Rounded.Flare
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("See with your eyes closed")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = LightPage(onExit)
}

private val Night = Color(0xFF070611); private val Pale = Color(0xFFEDE9FF); private val Dim = Color(0xFFB4AFCF); private val Gold = Color(0xFFFFC978)

/** What this phone remembers. The answers stay here and go nowhere. */
private class LightMemory(c: Context) { private val p = c.getSharedPreferences("inner-light", Context.MODE_PRIVATE); private fun day() = System.currentTimeMillis() / 86_400_000
    fun may() = LightRules.mayFlash(p.getString("ever", "").orEmpty().map { if (it == '0') false else if (it == '1') true else null }, day() - p.getLong("asked", 0))
    val asked get() = p.contains("asked") && day() - p.getLong("asked", 0) in 0..LightRules.ASK_AGAIN_DAYS && p.getString("ever", "")?.length == LightRules.ever.size
    fun answer(yes: List<Boolean>) = p.edit().putString("ever", yes.joinToString("") { if (it) "1" else "0" }).putLong("asked", day()).apply()
    var tried: Boolean get() = p.getBoolean("tried", false); set(v) = p.edit().putBoolean("tried", v).apply()
    var taste: LightTaste get() = LightTaste.of(p.getString("taste", null)); set(v) = p.edit().putString("taste", v.save()).apply() }

private enum class Step { Ask, Pick, Ready, On, After }

@Composable
private fun LightPage(onExit: () -> Unit) { val c = LocalContext.current; val view = LocalView.current; val scope = rememberCoroutineScope(); val memory = remember { LightMemory(c) }; val torch = remember { Torch.of(c) }; var taste by remember { mutableStateOf(memory.taste) }
    var may by remember { mutableStateOf(memory.may()) }; var step by remember { mutableStateOf(if (memory.asked) Step.Pick else Step.Ask) }; var plan by remember { mutableStateOf(LightPlan.still) }; var sound by remember { mutableStateOf(true) }
    var engine by remember { mutableStateOf<LightEngine?>(null) }; var end by remember { mutableStateOf<LightEngine.End?>(null) }; var before by remember { mutableStateOf<Int?>(null) }; var after by remember { mutableStateOf<Int?>(null) }; var said by remember { mutableStateOf<String?>(null) }
    fun heart() = LiveHeart.bpm.value?.takeIf { System.currentTimeMillis() - it.second < 120_000 }?.first
    BackHandler { when (step) { Step.On -> engine?.stop(); Step.Ready, Step.After -> step = Step.Pick; else -> onExit() } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { engine?.stop() }; DisposableEffect(Unit) { onDispose { engine?.stop() } }
    DisposableEffect(step) { val w = (c as? ComponentActivity)?.window; if (step == Step.On) { view.keepScreenOn = true; w?.attributes = w?.attributes?.apply { screenBrightness = 0.02f } }; onDispose { view.keepScreenOn = false; w?.attributes = w?.attributes?.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } } }
    fun begin() { val flashes = plan.parts.any { it.from > 0 }; if (flashes && !memory.may()) { may = false; step = Step.Ask; return }; before = heart(); end = null; lateinit var e: LightEngine
        e = LightEngine(c, plan, torch, sound, taste) { why -> view.post { if (engine === e) { engine = null; end = why; after = heart(); if (flashes) { memory.taste = taste; taste = memory.taste; if (e.seconds > 40) memory.tried = true }; if (why == LightEngine.End.Done) Fresh.did(c, "inner-light"); step = Step.After } } }
        engine = e; step = Step.On; e.start() }
    Box(Modifier.fillMaxSize().background(Night)) { when (step) {
        Step.Ask -> AskFace(onExit) { memory.answer(it); may = memory.may(); step = Step.Pick }
        Step.Pick -> PickFace(may, memory.tried, torch != null, torch?.steps ?: 0, taste, onExit, { step = Step.Ask }) { plan = it; step = Step.Ready }
        Step.Ready -> ReadyFace(plan, sound, { sound = it }, (torch?.steps ?: 0) > 1, { step = Step.Pick }) { begin() }
        Step.On -> OnFace({ engine?.tap() }) { engine?.stop() }
        Step.After -> AfterFace(end, plan, before, after, taste, said, { step = Step.Pick; said = null }) { mood, words, art -> scope.launch { val store = JournalStore.get(c); val ok = withContext(Dispatchers.IO) { runCatching { val pic = art?.let { b -> store.keep { f -> f.outputStream().use { check(b.compress(Bitmap.CompressFormat.JPEG, 90, it)) } } }
            val pulse = if (before != null && after != null) "\n\nHeart rate before $before, after $after." else ""; store.put(store.blank().copy(text = "Inner light: ${plan.name}\n\n${words.trim()}$pulse\n\n#innerlight", mood = mood, photos = listOfNotNull(pic))) }.getOrNull() != null }
            if (ok) { Fresh.did(c, "inner-light-draw"); step = Step.Pick; said = null } else said = "It couldn't be saved. Is the phone full?" } } } } }

@Composable private fun Head(text: String, onBack: () -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Pale) }; Text(text, color = Pale, fontSize = 21.sp) }
@Composable private fun Body(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 18.dp), content = content)

@Composable
internal fun AskFace(onExit: () -> Unit, onDone: (List<Boolean>) -> Unit) { val yes = remember { mutableStateListOf<Boolean?>().apply { addAll(LightRules.ever.map { null }) } }
    Body { Head("Before the first time", onExit); Text("Flashing light can set off a seizure, even in people who never had one, and closed eyes don't protect you. So please answer honestly. Your answers stay on this phone.", color = Pale, fontSize = 15.sp)
        LightRules.ever.forEachIndexed { i, q -> Text(q, Modifier.padding(top = 16.dp), color = Pale, fontSize = 15.sp); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(yes[i] == false, { yes[i] = false }, { Text("No") }); FilterChip(yes[i] == true, { yes[i] = true }, { Text("Yes") }) } }
        Button({ onDone(yes.map { it == true }) }, Modifier.fillMaxWidth().padding(top = 20.dp), enabled = yes.none { it == null }) { Text("Continue") }
        Text("This is not a medical check. If you aren't sure, ask a doctor first.", Modifier.padding(top = 8.dp), color = Dim, fontSize = 13.sp) } }

@Composable
internal fun PickFace(may: Boolean, tried: Boolean, torch: Boolean, steps: Int, taste: LightTaste, onExit: () -> Unit, onAsk: () -> Unit, onPick: (LightPlan) -> Unit) = Body { Head("Inner light", onExit); val best = taste.best
    if (!torch) Text("This phone has no flashlight, so there's only the sound.", color = Dim, fontSize = 14.sp)
    if (!may) Text("Because of one of your answers it never flashes for you. The slow light and the sound are yours.", color = Pale, fontSize = 15.sp)
    else if (torch && !tried) Card("First look", "A minute, to find out how it feels. The others open after it.", LightPlan.first, onPick)
    else if (torch) { Card("Dive", "Seven and a half minutes, strong, at your speed", LightPlan.deep(best), onPick); Card("Drift", "Five and a half minutes, soft and slower", LightPlan.calm(best), onPick)
        Card(if (taste.known) "Find my speed again" else "Find my speed", if (taste.known) "Yours is ${best.toInt()} flashes a second, from where you tapped" else "It tries five speeds. You tap when the patterns get strong, and it learns yours.", LightPlan.finder(), onPick) }
    Card("Slow light", "Five minutes without any flashing. " + if (steps > 1) "The light breathes, and you with it." else "The light stays on and the sound breathes.", LightPlan.still, onPick)
    TextButton(onAsk) { Text("Answer the questions again") } }

@Composable private fun Card(title: String, more: String, plan: LightPlan, onPick: (LightPlan) -> Unit) = Column(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(Color(0xFF2A2157), Color(0xFF15233F)))).padding(18.dp)) { Text(title, color = Pale, fontSize = 19.sp, fontWeight = FontWeight.Medium); Text(more, Modifier.padding(top = 4.dp, bottom = 10.dp), color = Dim, fontSize = 14.sp); Button({ onPick(plan) }) { Text(title) } }

@Composable
internal fun ReadyFace(plan: LightPlan, sound: Boolean, onSound: (Boolean) -> Unit, swells: Boolean, onBack: () -> Unit, onGo: () -> Unit) = Body { val ok = remember(plan) { mutableStateListOf<Boolean>().apply { addAll(LightRules.now.map { false }) } }; val flashes = plan.parts.any { it.from > 0 }; Head(plan.name, onBack)
    Text("Prop the phone up at arm's length, with the flashlight towards your face. Close your eyes before it starts and keep them closed." + if (flashes) "\n\nTap anywhere on the screen when the patterns get strong." else "", color = Pale, fontSize = 16.sp)
    Text("To stop at once: press a volume button, or turn or push the phone." + if (flashes && !swells) " On this phone the light has only one brightness, so start further away." else "", Modifier.padding(top = 10.dp), color = Gold, fontSize = 16.sp)
    if (flashes) { Text("If you can, have someone with you the first times. Stop if your body twitches, or you feel sick, dizzy, scared or get a headache, and don't do it again.", Modifier.padding(top = 10.dp), color = Dim, fontSize = 14.sp); Text("Tap each one that's true right now", Modifier.padding(top = 16.dp), color = Pale, fontSize = 15.sp)
        LightRules.now.forEachIndexed { i, t -> FilterChip(ok[i], { ok[i] = !ok[i] }, { Text(t) }) } }
    FilterChip(sound, { onSound(!sound) }, { Text("Sound that breathes") }, Modifier.padding(top = 10.dp))
    Button(onGo, Modifier.fillMaxWidth().padding(top = 16.dp), enabled = !flashes || LightRules.ready(ok)) { Text("Start") } }

/** Nearly black, because you don't look at it. All of it is one button. */
@Composable
internal fun OnFace(onTap: () -> Unit, onStop: () -> Unit) { val focus = remember { FocusRequester() }; LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { onStop(); true }.focusRequester(focus).focusable().pointerInput(Unit) { detectTapGestures { onTap() } }.semantics { onClick("It's strong now") { onTap(); true } }.systemBarsPadding().padding(24.dp), Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
        Spacer(Modifier.height(1.dp)); Text("Tap when it gets strong\n\nA volume button stops it", color = Dim, fontSize = 18.sp, textAlign = TextAlign.Center); OutlinedButton(onStop, Modifier.fillMaxWidth().height(72.dp)) { Text("Stop") } } }

private class Line(val color: Color, val points: MutableList<Offset> = mutableStateListOf())
private val Inks = listOf(Color(0xFFFFFFFF), Color(0xFFFFD166), Color(0xFFFF6B8A), Color(0xFFB07CFF), Color(0xFF4DA3FF), Color(0xFF3DDCB0))

@Composable
internal fun AfterFace(end: LightEngine.End?, plan: LightPlan, before: Int?, after: Int?, taste: LightTaste, said: String?, onSkip: () -> Unit, onSave: (Int?, String, Bitmap?) -> Unit) { var mood by remember { mutableStateOf<Int?>(null) }; var words by remember { mutableStateOf("") }; val lines = remember { mutableStateListOf<Line>() }; var ink by remember { mutableStateOf(Inks[1]) }; var turns by remember { mutableIntStateOf(6) }; var size by remember { mutableStateOf(IntSize.Zero) }
    Body { Head(end?.say ?: "Welcome back", onSkip); Text("Take a moment before you get up.", color = Dim, fontSize = 14.sp); if (before != null && after != null) Text("Your heart: $before before, $after now", Modifier.padding(top = 6.dp), color = Pale, fontSize = 15.sp)
        if (plan.name == "Find my speed" && end == LightEngine.End.Done) Text(if (taste.known) "Your speed is ${taste.best.toInt()} flashes a second. The other sessions use it now." else "Not enough taps to know your speed yet. Ten a second suits most people.", Modifier.padding(top = 6.dp), color = Gold, fontSize = 15.sp)
        Text("What did you see? Draw it", Modifier.padding(top = 14.dp, bottom = 8.dp), color = Pale, fontSize = 17.sp)
        Canvas(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(24.dp)).background(Color.Black).clipToBounds().pointerInput(Unit) { size = this.size; detectDragGestures(onDragStart = { lines += Line(ink).also { l -> l.points += it } }) { ch, _ -> ch.consume(); lines.lastOrNull()?.points?.add(ch.position) } }) {
            for (l in lines) for (k in 0 until turns) { val a = Math.toRadians(360.0 * k / turns); fun at(p: Offset): Offset { val d = p - center; val s = kotlin.math.sin(a).toFloat(); val o = kotlin.math.cos(a).toFloat(); return center + Offset(d.x * o - d.y * s, d.x * s + d.y * o) }; for (i in 1 until l.points.size) drawLine(l.color, at(l.points[i - 1]), at(l.points[i]), 3.dp.toPx(), StrokeCap.Round) } }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { Inks.forEach { q -> Box(Modifier.size(34.dp).clip(RoundedCornerShape(17.dp)).background(if (q == ink) q else q.copy(alpha = 0.45f)).pointerInput(q) { detectTapGestures { ink = q } }) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(1 to "Once", 6 to "Six ways", 12 to "Twelve").forEach { (n, t) -> FilterChip(turns == n, { turns = n }, { Text(t) }) }; if (lines.isNotEmpty()) TextButton({ lines.removeAt(lines.lastIndex) }) { Text("Undo") } }
        OutlinedTextField(words, { words = it }, Modifier.fillMaxWidth().padding(top = 8.dp), textStyle = TextStyle(color = Pale), label = { Text("Or in words") }); Text("How do you feel?", Modifier.padding(top = 12.dp), color = Pale, fontSize = 15.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("Rough", "Low", "Okay", "Good", "Great").forEachIndexed { i, t -> FilterChip(mood == i + 1, { mood = if (mood == i + 1) null else i + 1 }, { Text(t, fontSize = 12.sp) }) } }
        said?.let { Text(it, color = Gold, fontSize = 14.sp) }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ onSave(mood, words, if (lines.isEmpty() || size.width == 0) null else paint(lines, turns, size)) }, Modifier.weight(1f), enabled = mood != null || words.isNotBlank() || lines.isNotEmpty()) { Text("Keep in my journal") }; OutlinedButton(onSkip) { Text("Skip") } } } }

private fun paint(lines: List<Line>, turns: Int, size: IntSize): Bitmap { val s = 1_200; val q = s.toFloat() / size.width; val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b); c.drawColor(android.graphics.Color.BLACK); val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 9f; strokeCap = android.graphics.Paint.Cap.ROUND }
    for (k in 0 until turns) { c.save(); c.rotate(360f * k / turns, s / 2f, s / 2f); for (l in lines) { p.color = l.color.toArgb(); for (i in 1 until l.points.size) c.drawLine(l.points[i - 1].x * q, l.points[i - 1].y * q, l.points[i].x * q, l.points[i].y * q, p) }; c.restore() }; return b }

package app.ultimate.whisper

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.UltimateApp
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.Card
import app.ultimate.core.alive.Scaffold
import app.ultimate.core.alive.TopAppBar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Your devices call to each other near the top of hearing, each with a song of its own. */
class WhisperTool(private val app: UltimateApp) : Tool {
    override val id = "whisper"
    override val title = "Whisper"
    override val tagline = "Your phones find and message each other by sound, with no network"
    override val icon = Icons.Rounded.MusicNote
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline: StateFlow<String> = MutableStateFlow("Every device has a song")
    override val library: StateFlow<List<LibraryItem>> = MutableStateFlow(emptyList())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit

    @Composable
    override fun Screen(onExit: () -> Unit, launch: ToolLaunch) {
        BackHandler(onBack = onExit); val c = LocalContext.current; val engine = remember { WhisperEngine(app) }; val st by engine.state.collectAsStateWithLifecycle()
        var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(c, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }; val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
        val screen = LocalView.current; DisposableEffect(Unit) { screen.keepScreenOn = true; onDispose { screen.keepScreenOn = false } }
        // The microphone goes on with this page and off with it.
        LifecycleResumeEffect(allowed) { if (allowed) engine.start(); onPauseOrDispose { engine.stop() } }
        WhisperPage(st, allowed, engine.quiet(), WhisperDo(onExit, { ask.launch(Manifest.permission.RECORD_AUDIO) }, { app.tools.firstOrNull { it.id == "mesh" }?.let { app.shell.open(it) } }, engine::whosThere, engine::send, engine::sos, engine::check, engine::music, engine::lower, engine::name, engine::forget, engine::aloud, engine::choir))
    }
}

internal class WhisperDo(val exit: () -> Unit = {}, val allow: () -> Unit = {}, val mesh: () -> Unit = {}, val who: () -> Unit = {}, val send: (String, Boolean) -> Unit = { _, _ -> }, val sos: (String) -> Unit = {}, val check: () -> Unit = {}, val music: (Boolean) -> Unit = {}, val lower: (Boolean) -> Unit = {}, val name: (String) -> Unit = {}, val forget: (String) -> Unit = {}, val sing: (Birdcall) -> Unit = {}, val choir: () -> Unit = {})

private val INKS = mapOf(Voice.Glass to Color(0xFF7FE9FF), Voice.Bell to Color(0xFFFFC46B), Voice.Flute to Color(0xFFB79BFF), Voice.Pluck to Color(0xFF7FF0A8), Voice.Pulse to Color(0xFFFF8FB4))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WhisperPage(st: WhisperEngine.State, allowed: Boolean, quiet: Boolean, act: WhisperDo) = Scaffold(topBar = { TopAppBar(title = { Text("Whisper") }, navigationIcon = { IconButton(act.exit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }) }) { pad ->
    val say = MaterialTheme.typography; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(14.dp)) {
        if (!allowed) { Text("It listens for your other devices", style = say.headlineMedium, fontWeight = FontWeight.SemiBold); Text("The microphone is on only while this page is open. Nothing it hears is recorded or sent.", style = say.bodyLarge, color = dim); Button(act.allow) { Text("Allow the microphone") }; return@Column }
        Sky(st, act.sing)
        val names = st.birds.map { it.name }
        Text(when { st.why != null -> st.why; st.asking -> if (names.isEmpty()) "Listening for answers…" else names.joinToString(", "); names.isEmpty() -> "Who's nearby?"; names.size == 1 -> "${names[0]} is here"; else -> "${names.size} of your devices are here" }, Modifier.fillMaxWidth(), style = say.headlineSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(when { !st.linked -> "To know your own devices, they need the same Octopus Mesh code. Open messages and sounds work without it."; names.isNotEmpty() -> "The louder one is, the closer it is to the middle. Tap one to hear its song."; else -> "Open Whisper on your other devices too, then call out. The dot in the middle is this phone: tap it to hear its song." }, Modifier.fillMaxWidth(), style = say.bodyMedium, color = dim, textAlign = TextAlign.Center)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) { if (st.linked) Button(act.who, enabled = st.on && !st.asking && !st.speaking) { Text("Call out") } else Button(act.mesh) { Text("Open Octopus Mesh") }; TextButton({ if (names.isEmpty()) act.sing(Birdcall.alfie((System.currentTimeMillis() / 1000 % 100_000).toInt())) else act.choir() }, enabled = st.on) { Text(if (names.isEmpty()) "Let ${app.ultimate.orb.Called.now} sing" else "Play them together") } }
        if (quiet) Text("Turn the volume up past half. The calls are as loud as your media volume, even though you can hardly hear them.", style = say.bodySmall, color = MaterialTheme.colorScheme.tertiary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(st.music, { act.music(!st.music) }, { Text("Hear the network") }); FilterChip(st.lower, { act.lower(!st.lower) }, { Text("Hear the invisible") }) }
        if (st.lower) Text("Sounds above hearing, brought down to where you can hear them. Headphones are best.", style = say.bodySmall, color = dim)
        Talk(st, act)
        Steady(st, act)
        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(6.dp)) { Text("Can this phone do it?", style = say.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(when (st.check) { WhisperEngine.Check.Not -> "It calls, and listens for itself. Not every speaker and microphone reaches this high."; WhisperEngine.Check.Running -> "Calling and listening…"; WhisperEngine.Check.Good -> "Yes. It heard itself clearly."; WhisperEngine.Check.Weak -> "Yes, but only just. Keep it close to the others."; WhisperEngine.Check.Deaf -> "It didn't hear itself. Turn the volume up, take off the case and try again. If it stays like this, this phone can't." }, style = say.bodyMedium, color = dim)
            TextButton(act.check, enabled = st.on && st.check != WhisperEngine.Check.Running && !st.speaking) { Text(if (st.check == WhisperEngine.Check.Not) "Test it" else "Test again") } } }
        Text("Some people, most children and many animals can hear these calls. While this page is open, this phone answers when another one calls out. Only your own devices can tell which one it is.", style = say.bodySmall, color = dim)
    }
}

/** The sky over your devices: this phone in the middle, the others round it, nearer when louder, and the sounds above hearing falling behind them. */
@Composable
private fun Sky(st: WhisperEngine.State, onSing: (Birdcall) -> Unit) {
    val text = rememberTextMeasurer(); val ring = remember { Animatable(1f) }; LaunchedEffect(st.speaking) { if (st.speaking) while (true) { ring.snapTo(0f); ring.animateTo(1f, tween(1_100, easing = LinearEasing)) } else ring.snapTo(1f) }
    val sing = remember { Animatable(1f) }; LaunchedEffect(st.singing) { if (st.singing != null) { sing.snapTo(0f); sing.animateTo(1f, tween(1_600)) } }
    // Spread evenly round the middle: which way a sound came from is not known, so the direction means nothing.
    val order = st.birds.map { it.id }.sorted()
    fun place(b: WhisperEngine.Bird, w: Float, h: Float): Offset { val a = (order.indexOf(b.id) + 0.12) / order.size.coerceAtLeast(2) * 2 * PI - PI / 2; val near = ((b.loud + 95) / 50).coerceIn(0f, 1f); val r = w * (0.41f - 0.19f * near); return Offset(w / 2 + (r * cos(a)).toFloat(), h / 2 + (r * sin(a) * 0.86).toFloat()) }
    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(32.dp)).background(Color(0xFF070B1C))) { Canvas(Modifier.fillMaxSize().pointerInput(st.birds) { detectTapGestures { p -> if ((Offset(size.width / 2f, size.height / 2f) - p).getDistance() < 36.dp.toPx()) { st.mine?.let(onSing); return@detectTapGestures }; st.birds.minByOrNull { b -> (place(b, size.width.toFloat(), size.height.toFloat()) - p).getDistance() }?.takeIf { b -> (place(b, size.width.toFloat(), size.height.toFloat()) - p).getDistance() < 44.dp.toPx() }?.let { onSing(it.call) } } }) {
        // The live picture of what is above hearing: left is lower, right is higher, and time runs upwards.
        val lines = st.sky; val lh = size.height / WhisperEngine.LINES; val cw = size.width / WhisperEngine.STEPS
        lines.forEachIndexed { i, l -> val y = size.height - (lines.size - i) * lh; for (k in l.indices) { val v = l[k]; if (v > 0.24f) drawRect(Color(0.45f + 0.5f * v, 0.35f + 0.6f * v * v, 1f, (v - 0.2f) * 0.9f * (0.35f + 0.65f * i / lines.size)), Offset(k * cw, y), Size(cw + 1, lh + 1)) } }
        for (r in 1..3) drawCircle(Color.White.copy(alpha = 0.06f), size.width * 0.145f * r, style = Stroke(1.dp.toPx()))
        if (ring.value < 1f) for (k in 0..2) { val v = (ring.value + k / 3f) % 1f; drawCircle(Color(0xFF6FF3E0).copy(alpha = (1 - v) * 0.6f), size.width * 0.48f * v, style = Stroke(2.5.dp.toPx())) }
        drawCircle(Brush.radialGradient(listOf(Color(0xFF6FF3E0).copy(alpha = 0.7f), Color.Transparent), center, 40.dp.toPx()), 40.dp.toPx()); drawCircle(Color.White, 8.dp.toPx())
        for (b in st.birds) { val p = place(b, size.width, size.height); val ink = INKS.getValue(b.call.voice); val v = if (st.singing?.first == b.id) sing.value else 1f
            // Its song, drawn as notes on an arc round it.
            val low = b.call.notes.minOf { it.step }; val span = (b.call.notes.maxOf { it.step } - low).coerceAtLeast(1); for (n in b.call.notes) { val a = -PI * 0.95 + n.at / b.call.seconds * PI * 1.9; val r = (26 + 14f * (n.step - low) / span).dp.toPx(); drawCircle(ink.copy(alpha = 0.9f), (if (v < 1f && v * 1.6 > n.at) 5 else 3).dp.toPx(), p + Offset((r * sin(a)).toFloat(), (-r * cos(a)).toFloat())) }
            if (v < 1f) drawCircle(ink.copy(alpha = 1 - v), (24 + 60 * v).dp.toPx(), p, style = Stroke(2.dp.toPx())); drawCircle(Brush.radialGradient(listOf(ink, ink.copy(alpha = 0f)), p, 24.dp.toPx()), 24.dp.toPx(), p); drawCircle(Color.White, 6.dp.toPx(), p)
            val t = text.measure(b.name, TextStyle(color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium), maxLines = 1); drawText(t, topLeft = Offset((p.x - t.size.width / 2f).coerceIn(8f, (size.width - t.size.width - 8f).coerceAtLeast(8f)), p.y + 44.dp.toPx())) } }
        Text("14 kHz", Modifier.align(Alignment.BottomStart).padding(14.dp, 8.dp), color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp); Text("22 kHz", Modifier.align(Alignment.BottomEnd).padding(14.dp, 8.dp), color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp) }
}

@Composable
private fun Talk(st: WhisperEngine.State, act: WhisperDo) = Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
    val say = MaterialTheme.typography; var words by rememberSaveable { mutableStateOf("") }; var open by rememberSaveable { mutableStateOf(false) }; val all = open || !st.linked; var help by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) { Text("Ghost messages", Modifier.weight(1f), style = say.titleMedium, fontWeight = FontWeight.SemiBold); TextButton({ help = !help }, enabled = st.on && !st.speaking) { Text("SOS", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) } }
    st.said.takeLast(6).forEach { m -> val ink = if (m.sos) MaterialTheme.colorScheme.error else if (m.mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface; Text(if (m.mine) "You" else m.from ?: if (m.open) "Someone nearby" else "One of yours", style = say.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Text((if (m.sos) "SOS: " else "") + m.text, style = say.bodyLarge, color = ink) }
    OutlinedTextField(words, { words = WhisperTalk.cut(it.replace('\n', ' '), if (all) WhisperCode.MOST else WhisperTalk.TEXT).let { c -> if (it.endsWith(' ') && c.isNotEmpty()) "$c " else c } }, Modifier.fillMaxWidth(), placeholder = { Text("Say something without a network") }, singleLine = true, shape = RoundedCornerShape(22.dp), trailingIcon = { IconButton({ act.send(words, all); words = "" }, enabled = words.isNotBlank() && st.on && !st.speaking) { Icon(Icons.AutoMirrored.Rounded.Send, "Send by sound") } })
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { if (st.linked) FilterChip(!open, { open = false }, { Text("Only my devices") }); FilterChip(all, { open = true }, { Text("Anyone nearby") }) }
    if (help) { var t by remember { mutableStateOf("I need help") }
        Text("Only phones with Whisper open, a few steps away, can hear it. It doesn't call anyone. In an emergency, call your emergency number first.", style = say.bodyMedium); OutlinedTextField(t, { t = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { Button({ act.sos(t); help = false }, enabled = t.isNotBlank()) { Text("Send it three times") }; TextButton({ help = false }) { Text("Never mind") } } }
} }

/** Something steady up there, and what you called it. */
@Composable
private fun Steady(st: WhisperEngine.State, act: WhisperDo) = Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
    val say = MaterialTheme.typography; val h = st.hum; var name by rememberSaveable { mutableStateOf("") }
    Text("Sounds things make", style = say.titleMedium, fontWeight = FontWeight.SemiBold)
    Text(when { h == null -> "Nothing steady right now. Hold the phone near a charger, a screen or a lamp: many of them whine too high to notice."; st.humName != null -> "That sounds like ${st.humName}."; else -> "Something I don't know, at ${h.hz.take(2).joinToString(" and ") { "%.1f".format(it / 1000) }} kHz." }, style = say.bodyLarge)
    if (h != null) Row(verticalAlignment = Alignment.CenterVertically) { OutlinedTextField(name, { name = it.take(30) }, Modifier.weight(1f), placeholder = { Text(if (st.humName != null) "Not right? Name it" else "What is it?") }, singleLine = true, shape = RoundedCornerShape(22.dp)); TextButton({ act.name(name); name = "" }, enabled = name.isNotBlank()) { Text("Remember") } }
    st.named.forEach { (n, l) -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(n, Modifier.weight(1f), style = say.bodyLarge); Text("${"%.1f".format(l.last().hz.first() / 1000)} kHz", style = say.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant); IconButton({ act.forget(n) }) { Icon(Icons.Rounded.Close, "Forget $n") } } }
} }

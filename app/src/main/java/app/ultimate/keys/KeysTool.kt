package app.ultimate.keys

import app.ultimate.core.orSay
import app.ultimate.core.glassFill
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Keyboard
import app.ultimate.core.alive.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import app.ultimate.core.alive.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.core.BackBar
import app.ultimate.core.GooeySwitch
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.launcher.Accent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class KeysTool : Tool {
    override val id = "keys"
    override val title = "Keyboard"
    override val tagline = "Your own keyboard, in every app"
    override val icon = Icons.Rounded.Keyboard
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline: StateFlow<String> = MutableStateFlow("Seven looks, swipe typing, every key yours")
    override val library: StateFlow<List<LibraryItem>> = MutableStateFlow(emptyList())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = true
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = KeysPage(onExit)
}

/** How far along the setting up is. */
enum class KeysReady { Off, Allowed, InUse;
    companion object {
        fun of(c: Context): KeysReady {
            val mine = c.packageName + "/"
            if (Settings.Secure.getString(c.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty().startsWith(mine)) return InUse
            return if (runCatching { c.getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == c.packageName } }.getOrDefault(false)) Allowed else Off
        }
    }
}

private enum class Part(val label: String) { Look("Look"), Feel("Feel"), Shape("Shape"), Keys("Keys"), Words("Words") }

@Composable
internal fun KeysPage(onExit: () -> Unit, ready: KeysReady? = null, first: Int = 0) {
    val c = LocalContext.current; val s by KeyStore.flow(c).collectAsState(); fun set(n: KeySettings) = KeyStore.set(c, n)
    var state by remember { mutableStateOf(ready ?: KeysReady.of(c)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (ready == null) state = KeysReady.of(c) }
    var part by rememberSaveable { mutableIntStateOf(first) }; var chosen by remember { mutableStateOf<Key?>(null) }; var trade by remember { mutableStateOf<String?>(null) }
    var photo by remember { mutableIntStateOf(0) }
    val editing = Part.entries[part] == Part.Keys
    Scaffold(topBar = { BackBar(onExit, "Keyboard") }, bottomBar = {
        // The board itself, always there to touch while you change it.
        Board(s, photo, editing, chosen?.id) { k -> val a = trade; if (a != null) { set(s.swap(a, k.id)); trade = null }; chosen = k }
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (state != KeysReady.InUse) Setup(state) { if (ready == null) state = KeysReady.of(c) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Part.entries.forEach { p -> FilterChip(p.ordinal == part, { part = p.ordinal; chosen = null; trade = null }, { Text(p.label) }) } }
            when (Part.entries[part]) {
                Part.Look -> Looks(s, ::set) { photo++ }
                Part.Feel -> Feels(s, ::set)
                Part.Shape -> Shapes(s, ::set)
                Part.Keys -> Editor(s, chosen, trade, ::set, { trade = it }) { chosen = null; trade = null }
                Part.Words -> Words(s, ::set)
            }
        }
    }
}

@Composable private fun Board(s: KeySettings, photo: Int, editing: Boolean, chosen: String?, onKey: (Key) -> Unit) {
    val c = LocalContext.current; val sounds = remember { KeySounds(c) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { sounds.close() } }; LaunchedEffect(s.sound) { sounds.wear(s.sound) }
    val pick = androidx.compose.runtime.rememberUpdatedState(onKey); val now = androidx.compose.runtime.rememberUpdatedState(s)
    AndroidView({ x ->
        KeysView(x).apply {
            val v = this
            on = object : KeysView.Told {
                override fun down(k: Key?) { sounds.buzz(now.value.buzz); sounds.play(k, k?.let { q -> keys.firstOrNull { it.key.id == q.id }?.let { it.cx / v.width } } ?: 0.5f) }
                override fun key(k: Key, tap: Tap?) { when (k.act) { Act.Shift -> v.shift = (v.shift + 1) % 3; Act.Symbols -> v.page = Page.Symbols; Act.More -> v.page = Page.More; Act.Letters -> v.page = Page.Letters; else -> Unit } }
                override fun swiped(line: List<FloatArray>) = true
                override fun chosen(k: Key) = pick.value(k)
            }
        }
    }, Modifier.fillMaxWidth().semantics { contentDescription = "Your keyboard" }) { v ->
        photo.let { }; if (v.settings !== s || v.tag != photo) { v.wear(s); v.tag = photo }; if (v.editing != editing) { v.editing = editing; v.page = Page.Letters }; if (v.chosen != chosen) v.chosen = chosen
    }
}

@Composable private fun Setup(state: KeysReady, again: () -> Unit) {
    val c = LocalContext.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).glassFill(MaterialTheme.colorScheme.primaryContainer).padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val ink = MaterialTheme.colorScheme.onPrimaryContainer
        if (state == KeysReady.Off) {
            Text("1 of 2: switch it on", color = ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("Android warns that a keyboard could collect what you type. It says so for every one. This one keeps only the words you use, on this phone, and never in password fields.", color = ink)
            Button({ runCatching { c.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }.orSay(c) }) { Text("Switch it on") }
        } else {
            Text("2 of 2: pick it", color = ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("Your old keyboard stays. The globe on this one takes you back to it.", color = ink)
            Button({ runCatching { c.getSystemService(InputMethodManager::class.java).showInputMethodPicker() } }) { Text("Pick it") }
            // The picker is a window of its own, so this page is never paused by it.
            LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1_000); again() } }
        }
    }
}

@Composable private fun Card(content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
@Composable private fun Line(title: String, on: Boolean, sub: String? = null, set: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.SemiBold); if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }; GooeySwitch(on, set, Modifier.semantics { contentDescription = title })
}
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun <T> Choose(title: String, all: List<T>, now: T, label: (T) -> String, set: (T) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(title, fontWeight = FontWeight.SemiBold); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { all.forEach { x -> FilterChip(x == now, { set(x) }, { Text(label(x)) }) } }
}
@Composable private fun Slide(title: String, v: Float, range: ClosedFloatingPointRange<Float>, set: (Float) -> Unit) { Column { Text(title, fontWeight = FontWeight.SemiBold); Slider(v, set, Modifier.semantics { contentDescription = title }, valueRange = range) } }

@Composable private fun Looks(s: KeySettings, set: (KeySettings) -> Unit, photoChanged: () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) scope.launch { if (keepPhoto(c, u)) { set(KeyStore.flow(c).value.copy(back = KeyBack.Photo)); photoChanged() } } }
    Card { Line("Match my home screen", s.home, "Its colours, and the look that fits it: honeycomb keys with Hive, caps with Metro") { set(s.copy(home = it)) } }
    if (!s.home) {
        KeyLook.entries.chunked(2).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { r.forEach { l -> Tile(l, s, Modifier.weight(1f)) { set(s.copy(look = l)) } }; if (r.size == 1) Box(Modifier.weight(1f)) } }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Accent.entries.filter { it != Accent.Ink }.forEach { a -> val on = a == s.accent
                val dots = if (a == Accent.Wallpaper) KeyPaint.of(s, KeyLook.Glass, a).let { listOf(Color(it.a), Color(it.b)) } else listOf(a.a, a.b)
                Box(Modifier.size(46.dp).clip(CircleShape).border(3.dp, if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape).padding(6.dp).clip(CircleShape).background(Brush.linearGradient(dots)).clickable(role = Role.RadioButton) { set(s.copy(accent = a)) }.semantics { contentDescription = a.label; selected = on }) }
        }
    }
    Card {
        Choose("Behind the keys", KeyBack.entries.toList(), s.back, { it.label }) { if (it == KeyBack.Photo && !KeyStore.photo(c).exists()) pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) else set(s.copy(back = it)) }
        if (s.back == KeyBack.Photo) TextButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Another photo") }
    }
    Card { Line("Your helper on the keyboard", s.buddy, "His eyes follow your fingers. Touch him and tell him what to do, in any app") { set(s.copy(buddy = it)) } }
}

/** One look, drawn with real keys. */
@Composable private fun Tile(l: KeyLook, s: KeySettings, m: Modifier, onClick: () -> Unit) {
    val on = l == s.look
    Column(m.clip(RoundedCornerShape(20.dp)).border(2.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(20.dp)).clickable(role = Role.RadioButton, onClick = onClick).semantics(mergeDescendants = true) { selected = on }.glassFill(MaterialTheme.colorScheme.surfaceContainerLow)) {
        // The top left corner of the board, at its real size.
        Box(Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(20.dp))) { AndroidView({ x -> KeysView(x).apply { still = true; importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS } }, Modifier.fillMaxWidth()) { v -> val q = s.copy(look = l, home = false, buddy = false, hints = false, numbers = false, side = KeySide.Full, height = 0.86f, tweaks = emptyMap()); v.crop = true; v.wear(q) }; Box(Modifier.matchParentSize().clickable(role = Role.RadioButton, onClick = onClick)) }
        Column(Modifier.padding(12.dp)) { Text(l.label, fontWeight = FontWeight.SemiBold); Text(l.blurb, minLines = 2, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable private fun Feels(s: KeySettings, set: (KeySettings) -> Unit) {
    Card { Choose("A press makes", KeyFx.entries.toList(), s.fx, { it.label }) { set(s.copy(fx = it)) } }
    Card { Choose("Sound", KeySound.entries.toList(), s.sound, { it.label }) { set(s.copy(sound = it)) }; Text(if (s.sound == KeySound.Music) "Every key is a note, higher to the right. Whatever you type is a tune." else "Never while the phone is on silent.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    Card { Choose("Buzz", listOf(0, 1, 2, 3), s.buzz, { listOf("Off", "Soft", "Firm", "Strong")[it] }) { set(s.copy(buzz = it)) } }
    Card { Line("Letter pops up", s.balloon) { set(s.copy(balloon = it)) } }
}

@Composable private fun Shapes(s: KeySettings, set: (KeySettings) -> Unit) {
    Card { Slide("Height", s.height, 0.7f..1.5f) { set(s.copy(height = it)) }; Slide("Space between keys", s.gap, 0f..2.5f) { set(s.copy(gap = it)) }; Slide("Letter size", s.text, 0.7f..1.5f) { set(s.copy(text = it)) } }
    Card { Choose("For which hand", KeySide.entries.toList(), s.side, { it.label }) { set(s.copy(side = it)) }; if (s.side == KeySide.Split) Text("Split shows on a wide screen, like an open Fold", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    Card { Line("Number row", s.numbers) { set(s.copy(numbers = it)) }; Line("Small signs on the keys", s.hints, "What holding a key types") { set(s.copy(hints = it)) } }
}

@Composable private fun Editor(s: KeySettings, k: Key?, trade: String?, set: (KeySettings) -> Unit, onTrade: (String?) -> Unit, done: () -> Unit) {
    if (k == null) Card { Text("Touch a key below to make it yours", fontWeight = FontWeight.SemiBold); Text("Make it wider, colour it, swap it with another, or let holding it type a whole sentence, like your address.") }
    else {
        val t = s.tweaks[k.id] ?: Tweak(); val name = when (k.act) { Act.Type -> k.out.uppercase(); Act.Space -> "Space"; Act.Delete -> "Delete"; Act.Enter -> "Enter"; Act.Shift -> "Shift"; Act.Emoji -> "Emoji"; else -> k.out }
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) { Text(name, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold); TextButton(done) { Text("Done") } }
            Slide("Width", t.width, 0.5f..2.5f) { w -> set(s.tweak(k.id) { it.copy(width = if (kotlin.math.abs(w - 1f) < 0.06f) 1f else w) }) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                (listOf<Color?>(null) + COLORS).forEach { x -> val on = t.color == x?.toArgb()
                    Box(Modifier.size(42.dp).clip(CircleShape).border(3.dp, if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape).padding(6.dp).clip(CircleShape).background(x ?: MaterialTheme.colorScheme.surfaceContainerHighest).clickable(role = Role.RadioButton) { set(s.tweak(k.id) { it.copy(color = x?.toArgb()) }) }.semantics { contentDescription = if (x == null) "No colour of its own" else "Colour ${COLORS.indexOf(x) + 1}"; selected = on }) }
            }
            if (k.act == Act.Type) OutlinedTextField(t.hold.orEmpty(), { v -> set(s.tweak(k.id) { it.copy(hold = v.take(300).ifEmpty { null }) }) }, Modifier.fillMaxWidth(), label = { Text("Holding it types") }, placeholder = { Text("On my way!") })
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton({ onTrade(if (trade == null) k.id else null) }) { Text(if (trade == null) "Swap it" else "Now touch the other one") }
                if (!t.plain) TextButton({ set(t.swap?.let { s.swap(k.id, partner(s, k.id) ?: k.id) }?.tweak(k.id) { Tweak() } ?: s.tweak(k.id) { Tweak() }) }) { Text("As it was") }
            }
        }
    }
    if (s.tweaks.isNotEmpty()) OutlinedButton({ set(s.copy(tweaks = emptyMap())); done() }) { Text("All keys as they were") }
}
/** The place that now does what [id] used to. */
private fun partner(s: KeySettings, id: String) = s.tweaks.entries.firstOrNull { it.value.swap == id }?.key
private val COLORS = listOf(0xFFFF5D5D, 0xFFFF9F43, 0xFFFFD93D, 0xFF6BCB77, 0xFF2EC4B6, 0xFF4D96FF, 0xFF9B5DE5, 0xFFFF7EB3, 0xFFFFFFFF, 0xFF20252E).map { Color(it) }

@Composable private fun Words(s: KeySettings, set: (KeySettings) -> Unit) {
    val c = LocalContext.current; val learned = remember { KeyStore.learned(c) }; var n by remember { mutableIntStateOf(learned.count) }; var sure by remember { mutableStateOf(false) }
    Card {
        Line("Offer words", s.suggest) { set(s.copy(suggest = it)) }
        if (s.suggest) { Line("Fix slips by itself", s.fix, "Delete straight after puts yours back, and it's remembered") { set(s.copy(fix = it)) }; Line("Swipe to type", s.swipe) { set(s.copy(swipe = it)) } }
        Line("Capital at the start", s.caps) { set(s.copy(caps = it)) }
    }
    Card {
        Line("Learn my words", s.learn, "On this phone only. Never in passwords, or in private browsing") { set(s.copy(learn = it)) }
        if (sure) Row(verticalAlignment = Alignment.CenterVertically) { Text("Forget them all?", Modifier.weight(1f)); TextButton({ sure = false }) { Text("Keep") }; TextButton({ learned.forgetAll(); n = 0; sure = false }) { Text("Forget") } }
        else Row(verticalAlignment = Alignment.CenterVertically) { Text(if (n == 0) "Nothing learned yet" else if (n == 1) "1 word of yours" else "$n words of yours", Modifier.weight(1f)); TextButton({ sure = true }) { Text("Forget all") } }
    }
    Card { Text("Good to know", fontWeight = FontWeight.SemiBold); Text("Slide on the space bar to move the cursor. Slide left from delete to take whole words. Type 12*4= for the answer. Hold any key for its sign. English words, for now.") }
}

/** Keeps a copy no bigger than the keyboard needs, so the original is never touched. */
private suspend fun keepPhoto(c: Context, u: Uri): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, u)) { d, i, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; val big = maxOf(i.size.width, i.size.height); if (big > 1600) d.setTargetSize((i.size.width * 1600L / big).toInt().coerceAtLeast(1), (i.size.height * 1600L / big).toInt().coerceAtLeast(1)) }
        val f = KeyStore.photo(c); f.parentFile?.mkdirs(); f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 88, it) }; f.setLastModified(System.currentTimeMillis()); true
    }.getOrDefault(false)
}

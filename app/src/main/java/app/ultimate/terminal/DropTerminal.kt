package app.ultimate.terminal

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.core.GooeySwitch
import app.ultimate.core.Liquid
import app.ultimate.orb.Fresh
import com.termux.view.TerminalView
import kotlinx.coroutines.launch

/* The terminal, hanging from the top of the screen over whatever is open. It shows the same shells as the terminal's own page,
 * so what you start here goes on there. Its window exists only while it is out. */

/** How tall it is, as a part of the screen, and what a pull on its lower edge does. Pure. */
object DropMath {
    const val LEAST = 0.28f; const val MOST = 0.92f; const val FIRST = 0.5f
    fun held(part: Float) = part.coerceIn(LEAST, MOST)
    /** Let go at [part] while moving at [speed] screens a second: thrown up, or pushed well under its least, it goes away. */
    fun away(part: Float, speed: Float) = speed < -1.6f || part < LEAST * 0.7f
    /** What is left of it above the keyboard. */
    fun height(part: Float, screen: Float, keyboard: Float) = minOf(part.coerceAtMost(MOST) * screen, (screen - keyboard) * 0.98f).coerceAtLeast(0f)
}

data class DropTab(val name: String, val on: Boolean)
/** What came back from a command that ran somewhere without a screen. [ran] is null while it runs. */
data class DropResult(val name: String, val where: String, val ran: Ran?)

private val Mono = FontFamily.Monospace
private val Glass = Brush.verticalGradient(listOf(Color(0xF20A0E14), Color(0xF5101722)))

/** Everything but the terminal itself, which is [screen]: plain state in, callbacks out. */
@Composable
fun DropPanel(
    tabs: List<DropTab>, saved: List<SavedCommand>, colour: Color, modifier: Modifier = Modifier, lit: Set<String> = emptySet(), error: String? = null, result: DropResult? = null, hosts: List<Pair<String, String>> = emptyList(), start: SavedCommand? = null, watch: Boolean = BuildConfig.HAS_SEND,
    onTab: (Int) -> Unit = {}, onCloseTab: (Int) -> Unit = {}, onNew: () -> Unit = {}, onFull: () -> Unit = {}, onClose: () -> Unit = {}, onRun: (SavedCommand) -> Unit = {}, onSave: (SavedCommand) -> Unit = {}, onRemove: (String) -> Unit = {},
    onKey: (String) -> Unit = {}, onResultGone: () -> Unit = {}, make: () -> SavedCommand = { SavedCommand("new", "", "") }, handle: Modifier = Modifier, screen: @Composable (Modifier) -> Unit,
) {
    var editing by remember { mutableStateOf(start) }; val shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(Glass).border(1.dp, Brush.verticalGradient(listOf(Color.Transparent, colour.copy(alpha = 0.7f))), shape).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                tabs.forEachIndexed { i, t ->
                    Row(Modifier.clip(RoundedCornerShape(50)).background(if (t.on) colour.copy(alpha = 0.22f) else Color.Transparent).clickable(role = Role.Tab) { onTab(i) }.semantics { selected = t.on }.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(t.name, color = if (t.on) Color.White else Liquid.dim, fontSize = 13.sp, maxLines = 1)
                        if (t.on) Small(Icons.Rounded.Close, "Close ${t.name}", 40) { onCloseTab(i) } else Box(Modifier.size(14.dp, 40.dp))
                    }
                }
                Small(Icons.Rounded.Add, "New shell", 44, onNew)
            }
            Small(Icons.Rounded.OpenInFull, "Open the whole terminal", 44, onFull); Small(Icons.Rounded.Close, "Put it away", 44, onClose)
        }
        error?.let { Text(it, Modifier.fillMaxWidth().background(Color(0x33FF6B6B)).padding(14.dp, 10.dp), color = Color(0xFFFFC4C4), fontSize = 13.sp) }
        val edit = editing
        Box(Modifier.weight(1f).fillMaxWidth()) {
            // The terminal stays under a form or a result, so nothing in it is lost.
            screen(Modifier.fillMaxSize().padding(horizontal = 8.dp))
            if (edit != null) SavedForm(edit, colour, hosts, watch, Modifier.fillMaxSize().background(Color(0xFF0D131C)), isNew = saved.none { it.id == edit.id }, onDone = { editing = null }, onSave = { onSave(it); editing = null }, onRemove = { onRemove(edit.id); editing = null })
            else if (result != null) ResultView(result, colour, Modifier.fillMaxSize().background(Color(0xFF0D131C)), onResultGone)
        }
        if (edit == null) {
            SavedRow(saved, colour, Modifier.padding(top = 6.dp), onRun, { editing = it }) { editing = make() }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 4.dp), Arrangement.spacedBy(4.dp)) {
                DROP_KEYS.forEach { k -> val on = k in lit
                    Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(if (on) colour else Color(0x14FFFFFF)).clickable(role = Role.Button) { onKey(k) }.semantics { selected = on }.padding(horizontal = 13.dp), Alignment.Center) { Text(k, color = if (on) Color(0xFF0A0E14) else Color(0xFFD5DEEC), fontFamily = Mono, fontSize = 13.sp) }
                }
            }
        }
        Box(handle.fillMaxWidth().height(28.dp).semantics { contentDescription = "Pull to make it taller or shorter, throw up to put it away" }, Alignment.Center) { Box(Modifier.size(46.dp, 5.dp).clip(CircleShape).background(colour.copy(alpha = 0.8f))) }
    }
}

internal val DROP_KEYS = listOf("TAB", "CTRL", "↑", "↓", "←", "→", "ESC", "|", "/", "-", "~", "PASTE", "COPY")

@Composable
private fun Small(icon: ImageVector, label: String, size: Int, onClick: () -> Unit) = Icon(icon, label, tint = Color(0xFFD5DEEC), modifier = Modifier.size(size.dp).clip(CircleShape).clickable(onClick = onClick).padding((size * 0.27f).dp))

/** Your commands: a tap runs one, holding it changes it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SavedRow(saved: List<SavedCommand>, colour: Color, modifier: Modifier = Modifier, onRun: (SavedCommand) -> Unit, onEdit: (SavedCommand) -> Unit, onAdd: () -> Unit) {
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        saved.forEach { c ->
            Box(Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50)).background(colour.copy(alpha = 0.16f)).border(1.dp, colour.copy(alpha = 0.4f), RoundedCornerShape(50))
                .combinedClickable(role = Role.Button, onLongClickLabel = "Change it", onLongClick = { onEdit(c) }) { onRun(c) }.padding(horizontal = 15.dp), Alignment.Center) { Text(c.name, color = Color.White, fontSize = 13.sp, maxLines = 1) }
        }
        Small(Icons.Rounded.Add, "Keep a command", 44, onAdd)
    }
}

@Composable
internal fun ResultView(r: DropResult, colour: Color, modifier: Modifier, onGone: () -> Unit) = Column(modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(r.name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium); Text(r.where + " · " + RanTalk.short(r.ran), color = if (r.ran?.well == false) Color(0xFFFFA8A0) else Liquid.dim, fontSize = 13.sp) }
        Text("Back", color = colour, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onGone).padding(12.dp))
    }
    r.ran?.let { SelectionContainer(Modifier.weight(1f).verticalScroll(rememberScrollState())) { Text(it.text.ifEmpty { "It printed nothing." }, color = Color(0xFFD5DEEC), fontFamily = Mono, fontSize = 12.sp) } }
}

/** How a run went, in a few words. Pure. */
object RanTalk { fun short(r: Ran?) = when { r == null -> "Running…"; r.code == null -> "Stopped after ${r.seconds} s"; r.code == 0 -> "Done in ${r.seconds} s"; else -> "Ended with ${r.code}" } }

/** One command: its name, what it runs, where, and whether your watch may. */
@Composable
fun SavedForm(start: SavedCommand, colour: Color, hosts: List<Pair<String, String>>, watch: Boolean, modifier: Modifier = Modifier, isNew: Boolean, onDone: () -> Unit, onSave: (SavedCommand) -> Unit, onRemove: () -> Unit) {
    var c by remember(start) { mutableStateOf(start) }; val ready = c.name.isNotBlank() && c.command.isNotBlank()
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp)) {
        Field(c.name, "Name, like Restart the site", colour, false) { c = c.copy(name = it.replace("\n", "").take(30)) }
        Field(c.command, "Command", colour, true) { c = c.copy(command = it.take(2_000)) }
        if (hosts.isNotEmpty()) {
            Text("Where it runs", color = Liquid.dim, fontSize = 13.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { (listOf("" to "This phone") + hosts).forEach { (id, name) -> val on = c.host == id
                Box(Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50)).background(if (on) colour else Color(0x14FFFFFF)).clickable(role = Role.RadioButton) { c = c.copy(host = id) }.semantics { selected = on }.padding(horizontal = 14.dp), Alignment.Center) { Text(name, color = if (on) Color(0xFF0A0E14) else Color.White, fontSize = 13.sp) } } }
        }
        if (watch) Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("Also from my watch", color = Color.White, fontSize = 15.sp); Text("Open Commands on it and tap. It needs Watch controls the phone.", color = Liquid.dim, fontSize = 12.sp) }
            GooeySwitch(c.wrist, { c = c.copy(wrist = it) })
        }
        if (c.wrist && CommandTalk.changes(c.command)) Text("This one can change or delete things, and the watch doesn't ask twice.", color = Color(0xFFFFC46B), fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Save", color = Color(0xFF0A0E14), fontWeight = FontWeight.Medium, fontSize = 15.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(if (ready) colour else colour.copy(alpha = 0.35f)).clickable(enabled = ready) { onSave(c.copy(name = c.name.trim(), command = c.command.trim())) }.padding(horizontal = 26.dp, vertical = 12.dp))
            Text("Cancel", color = Color.White, fontSize = 15.sp, modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onDone).padding(14.dp, 12.dp))
            if (!isNew) Text("Remove", color = Color(0xFFFFA8A0), fontSize = 15.sp, modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onRemove).padding(14.dp, 12.dp))
        }
    }
}

@Composable
private fun Field(text: String, hint: String, colour: Color, code: Boolean, onChange: (String) -> Unit) = BasicTextField(text, onChange, Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0x14FFFFFF)).padding(14.dp),
    textStyle = TextStyle(color = Color.White, fontSize = 15.sp, fontFamily = if (code) Mono else null), cursorBrush = SolidColor(colour), singleLine = !code, decorationBox = { inner -> if (text.isEmpty()) Text(hint, color = Liquid.dim, fontSize = 15.sp); inner() })

/** The live one: comes down on a spring, its lower edge follows your finger, and it goes back up when you throw it, tap beside it or [leave] turns true. */
@Composable
fun DropTerminal(app: UltimateApp, colour: Color, moving: Boolean, leave: Boolean = false, onFull: () -> Unit, onGone: () -> Unit) {
    val c = LocalContext.current; val m = app.terminal; val sessions by m.sessions.collectAsState(); val current by m.current.collectAsState(); val changes by m.changes.collectAsState(); val saved by m.saved.all.collectAsState()
    val ctrl by m.ctrl.collectAsState(); val error by m.error.collectAsState(); val prefs = remember { c.getSharedPreferences("terminal", Context.MODE_PRIVATE) }; val scope = rememberCoroutineScope()
    var part by remember { mutableFloatStateOf(DropMath.held(prefs.getFloat("drop", DropMath.FIRST))) }; val down = remember { Animatable(if (moving) 0f else 1f) }; var going by remember { mutableStateOf(false) }; var result by remember { mutableStateOf<DropResult?>(null) }
    fun away() { if (going) return; going = true; scope.launch { if (moving) down.animateTo(0f, spring(1f, 700f)); onGone() } }
    LaunchedEffect(leave) { if (leave) away() }
    LaunchedEffect(Unit) { if (m.current.value?.isRunning != true) m.open(); Fresh.did(c, "dropterm"); down.animateTo(1f, spring(0.82f, 420f)) }
    DisposableEffect(Unit) { onDispose { m.ctrl.value = false; m.alt.value = false } }
    val keys = WindowInsets.ime.getBottom(LocalDensity.current).toFloat()
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f * down.value.coerceIn(0f, 1f))).clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Put the terminal away") { away() }) {
        val screen = constraints.maxHeight.toFloat(); val tall = DropMath.height(part, screen, keys); val px = LocalDensity.current
        val pull = rememberDraggableState { d -> part = ((part * screen + d) / screen).coerceIn(0.05f, DropMath.MOST) }
        // Names change while a shell runs; [changes] says when.
        val tabs = remember(sessions, current, changes) { sessions.mapIndexed { i, s -> DropTab((m.labelOf(s) ?: s.title?.takeIf { it.isNotBlank() })?.take(16) ?: "Shell ${i + 1}", s == current) } }
        DropPanel(tabs, saved, colour, Modifier.height(with(px) { tall.toDp() }).graphicsLayer { translationY = -(1f - down.value) * size.height }.clickable(remember { MutableInteractionSource() }, null) {},
            lit = if (ctrl) setOf("CTRL") else emptySet(), error = error, result = result, hosts = remember { m.saved.far?.hosts().orEmpty() },
            onTab = { sessions.getOrNull(it)?.let(m::select) }, onCloseTab = { sessions.getOrNull(it)?.let(m::close) }, onNew = { m.open() }, onFull = onFull, onClose = ::away,
            onRun = { s -> if (s.host.isEmpty()) { m.type(s.command, true) } else if (result?.let { it.ran == null } != true) { val r = DropResult(s.name, m.saved.far?.hosts()?.firstOrNull { it.first == s.host }?.second ?: "Host", null); result = r; scope.launch { result = r.copy(ran = m.saved.run(s)) } } },
            onSave = m.saved::put, onRemove = m.saved::remove, onResultGone = { result = null }, make = m.saved::new,
            onKey = { if (it == "COPY") m.copyAll() else extraKey(m, it) },
            handle = Modifier.draggable(pull, Orientation.Vertical, onDragStopped = { v -> if (DropMath.away(part, v / screen)) away() else { part = DropMath.held(part); prefs.edit().putFloat("drop", part).apply() } }),
        ) { mod -> if (current != null) Shell(m, prefs.getInt("font", (13 * c.resources.displayMetrics.scaledDensity).toInt()), mod) { prefs.edit().putInt("font", it).apply() } }
    }
}

@Composable
private fun Shell(m: TerminalManager, startPx: Int, modifier: Modifier, onFont: (Int) -> Unit) {
    val current by m.current.collectAsState(); var px by remember { mutableStateOf(startPx.coerceIn(18, 80)) }; val mine = remember { arrayOfNulls<TerminalView>(1) }
    AndroidView(factory = { ctx -> TerminalView(ctx, null).apply {
        // Holding a word would open Android's own copy bar, which can't stand on a window like this one. COPY does that here.
        prepare(viewClient(m, this, px, select = false) { px = it; onFont(it) }, px); setBackgroundColor(android.graphics.Color.TRANSPARENT); mine[0] = this; m.show(this)
        postDelayed({ if (isAttachedToWindow) showKeyboard(this) }, 260)
    } }, update = { v ->
        if (v.getTag(SIZE_TAG) != px) { v.setTextSize(px); v.setTag(SIZE_TAG, px) }
        current?.let { s -> if (v.currentSession != s) { v.attachSession(s); v.requestFocus() } }
    }, modifier = modifier)
    DisposableEffect(Unit) { onDispose { mine[0]?.let(m::hide) } }
}

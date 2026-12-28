package app.ultimate.alfie

import app.ultimate.core.alive.Switch
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilledIconButton
import androidx.compose.material3.Icon
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import app.ultimate.core.alive.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import app.ultimate.core.alive.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.core.nightFill
import app.ultimate.launcher.LauncherRepo
import app.ultimate.orb.Buddy
import app.ultimate.orb.BuddyFace
import app.ultimate.orb.BuddyLook
import app.ultimate.orb.Called
import app.ultimate.orb.Mood
import app.ultimate.voice.Say
import app.ultimate.voice.VoiceHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.launch

/** Talking with him, typed. What you hint at he offers to do, and it happens when you tap. */
class ChatActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        // What you talk about doesn't show in the list of recent apps.
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        setContent { UltimateTheme { Surface(Modifier.fillMaxSize().nightFill(MaterialTheme.colorScheme.background), color = androidx.compose.ui.graphics.Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) { if (intent.getBooleanExtra("mind", false)) Mind(::finish) else ChatHome(intent.getStringExtra("draft").orEmpty().take(800), intent.getLongExtra("chat", 0L), intent.getStringExtra("diary")) { finish() } } } }
    }
}

internal enum class Step { Missing, Getting, Waiting, Checking, Trying, Ready }

/** One thing said. [offer] is something he can do about it. */
internal data class Line(val mine: Boolean, val words: String, val offer: String? = null, val from: List<Note> = emptyList())

@Composable
private fun ChatHome(draft: String, going: Long, opened: String?, onExit: () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(if (BrainFile.ready(c)) Step.Ready else Step.Missing) }; var part by remember { mutableStateOf(0f) }; var wrong by remember { mutableStateOf<String?>(null) }; var manage by remember { mutableStateOf(false) }
    suspend fun settle() {
        step = Step.Checking; part = 0f
        if (!BrainFile.ready(c) && !BrainFile.check(c) { part = it }) { BrainGet.stop(c); BrainFile.forget(c); wrong = "The file didn't arrive whole. Try again."; step = Step.Missing; return }
        BrainGet.done(c); step = Step.Trying
        if (Brain.tryOut(c)) { app.ultimate.orb.Fresh.did(c, "brain"); wrong = null; step = Step.Ready } else { wrong = "This phone couldn't run it."; step = Step.Missing }
    }
    // Follows the download while you look; without you it goes on by itself.
    LaunchedEffect(step == Step.Missing || step == Step.Getting || step == Step.Waiting) {
        while (isActive && step != Step.Ready) {
            when (val a = BrainGet.at(c)) {
                is BrainGet.At.Going -> { part = a.part; step = if (a.waits) Step.Waiting else Step.Getting }
                BrainGet.At.Here -> { settle(); break }
                is BrainGet.At.Broke -> { BrainGet.stop(c); wrong = a.why; step = Step.Missing }
                BrainGet.At.None -> if (step != Step.Missing) step = Step.Missing
            }
            delay(700)
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) scope.launch {
        step = Step.Checking; wrong = null
        try { if (BrainFile.bring(c, uri) { part = it }) settle() else { wrong = "That isn't the right file."; step = Step.Missing } } catch (e: CancellationException) { throw e } catch (e: Exception) { wrong = "That file couldn't be read."; step = Step.Missing }
    } }
    when {
        step != Step.Ready -> BrainSetup(step, part, wrong ?: BrainFile.cant(c) ?: if (step == Step.Missing && !BrainFile.room(c)) "Free up 3 GB on the phone first." else null, BrainFile.cant(c) == null && (step != Step.Missing || BrainFile.room(c)), BrainGet.CAN,
            { any -> wrong = null; BrainGet.start(c, any); step = Step.Getting; part = 0f }, { pick.launch(arrayOf("*/*")) }, { BrainGet.stop(c); BrainFile.forget(c); step = Step.Missing }, onExit)
        manage -> { var facts by remember { mutableStateOf(Known.all(c)) }
            BrainManage(facts, { f -> facts = facts - f; Known.keep(c, facts) }, { scope.launch { Brain.remove(c); manage = false; step = Step.Missing } }) { manage = false } }
        else -> Talk(draft, going, opened, { manage = true }, onExit)
    }
}

@Composable
private fun Talk(draft: String, going: Long, opened: String?, onManage: () -> Unit, onExit: () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val memory = remember { Conversation(stays = true) }; val lines = remember { mutableStateListOf<Line>() }
    val helper = remember { (c.applicationContext as UltimateApp).let { VoiceHelper(it, LauncherRepo.shared(it)) } }
    var growing by remember { mutableStateOf<String?>(null) }; var work by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(Unit) { LocalChat.engine?.wake(c, memory); helper.look() }
    var lab by remember { mutableStateOf<String?>(null) }; var past by remember { mutableStateOf(false) }; var diary by remember { mutableStateOf(opened) }; val saved by ChatStore.all.collectAsState()
    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ChatStore.load(c); ScreenDays.runCatching { note(c) } } }
    fun pickUp(x: Chat) { memory.resume(x, android.os.SystemClock.elapsedRealtime()); lines.clear(); x.lines.takeLast(80).forEach { l -> lines += Line(l.mine, l.text, from = l.from.map { Note(it, it.sees) }) } }
    // Out of his card and into the chat: what you just said to him is here.
    LaunchedEffect(Unit) { if (going != 0L) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ChatStore.load(c) }.firstOrNull { it.id == going }?.let { if (lines.isEmpty()) pickUp(it) } }
    val tools = remember { (c.applicationContext as UltimateApp).tools }
    fun say(text: String) {
        val said = text.trim(); if (said.isEmpty() || growing != null) return
        val route = OrbitRules.page(said, app.ultimate.BuildConfig.HAS_NETWORK)
        if (route == "Memory") { onManage(); return }
        if (route != null) { app.ultimate.orb.Fresh.did(c, "lab"); lab = route; return }
        if (said.startsWith("open ", true)) {
            val target = tools.singleOrNull { it.title.equals(said.drop(5).trim(), true) }
            if (target != null) {
                lines += Line(true, said)
                lines += Line(false, "Open this Ultimate tool?", "open " + target.title)
                while (lines.size > 80) lines.removeAt(0)
                return
            }
        }
        // His own news and his wardrobe are answered from the app itself, never guessed.
        when (helper.understand(listOf(said))) {
            Say.News -> { lines += Line(true, said); scope.launch { val r = helper.run(Say.News); lines += Line(false, r.title + "\n\n" + r.detail, tools.firstOrNull { t -> r.rows.any { it.title == "Try " + t.title } }?.let { "open " + it.title }) }; return }
            Say.Try -> { lines += Line(true, said); scope.launch { val r = helper.run(Say.Try); lines += Line(false, r.title + "\n\n" + r.detail + "\n\nTap my version number in settings and I'll take you through it.") }; return }
            Say.Wardrobe -> tools.firstOrNull { it.id == "orb" }?.let { t -> lines += Line(true, said); lines += Line(false, "Outfits, colors, my name and how I talk are all on my page.", "open " + t.title); return }
            else -> Unit
        }
        lines += Line(true, said); growing = ""
        work = scope.launch {
            try {
                Known.read(said)?.let { f -> Known.keep(c, Known.add(Known.all(c), f)) }
                val offer = if (Conversation.direct(said) || Notes.wide(said)) null else LocalChat.engine?.meant(c, said)
                if (offer != null) lines += Line(false, "Want me to do that?", offer)
                else { val a = LocalChat.engine?.answer(c, said.replaceFirst(Regex("^chat about ", RegexOption.IGNORE_CASE), ""), memory) { growing = it }; if (a != null && memory.used.isNotEmpty()) app.ultimate.orb.Fresh.did(c, "aboutme"); lines += Line(false, a ?: "I lost my train of thought. Say that again?", from = if (a == null) emptyList() else memory.used) }
                while (lines.size > 80) lines.removeAt(0)
            } finally { growing = null }
        }
    }
    fun act(l: Line) {
        val tool = tools.singleOrNull { l.offer == "open " + it.title }
        if (tool != null) {
            c.startActivity(android.content.Intent(c, app.ultimate.MainActivity::class.java)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(app.ultimate.MainActivity.EXTRA_TOOL, tool.id))
            return
        }
        scope.launch { val r = helper.run(helper.understand(listOf(l.offer!!))); val i = lines.indexOf(l); val told = listOf(r.title, r.detail).filter { it.isNotBlank() }.joinToString("\n").ifBlank { "Done" }; if (i >= 0) lines[i] = Line(false, told); r.act?.invoke() } }
    lab?.let { page ->
        OrbitLab(page, { lab = null; say(it) }, { lab = null })
        return
    }
    if (diary != null) {
        androidx.activity.compose.BackHandler { if (opened != null) onExit() else diary = null }
        val pages by DiaryStore.all.collectAsState(); val told by DiaryStore.weeks.collectAsState(); var on by remember { mutableStateOf(DiaryStore.on(c)) }; var busy by remember { mutableStateOf(false) }; var note by remember { mutableStateOf<String?>(null) }; val today = java.time.LocalDate.now()
        LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { DiaryStore.load(c); DiaryStore.loadWeeks(c) } }
        fun off(f: () -> Unit) { scope.launch(kotlinx.coroutines.Dispatchers.IO) { f() } }
        // Behind the lock it may not be you.
        val shut = remember { c.getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == true }
        val l = pages
        if (l != null && told != null && !shut) DiaryPage(l, on, busy, note, DiaryStore.cost(c), diary?.takeIf { it.isNotEmpty() }, today, told.orEmpty(), DiaryStore.asked(c), { WeekPhotos.of(c, it) }, { on = it; DiaryStore.set(c, it); if (it) app.ultimate.orb.Fresh.did(c, "diary") },
            { busy = true; note = null; scope.launch { try { val u = c.applicationContext as app.ultimate.UltimateApp; if (l.none { it.day == today.minusDays(1) }) { if (Nights.write(u, today.minusDays(1)) == null) note = "I couldn't find anything about yesterday that I'm allowed to see. If You is locked, unlock it first." } else if (Nights.week(u, Weeks.end(today)) != null) app.ultimate.orb.Fresh.did(c, "week") else note = "I don't know enough about last week yet. I need at least four days of it." } finally { busy = false } } },
            { p -> off { DiaryStore.put(c, p) } }, { p -> off { DiaryStore.delete(c, p.day) } }, { w -> off { DiaryStore.dropWeek(c, w.end) } }, { off { DiaryStore.clear(c) } }, { if (opened != null) onExit() else diary = null })
        return
    }
    if (past) {
        androidx.activity.compose.BackHandler { past = false }; var saves by remember { mutableStateOf(ChatStore.saves(c)) }
        fun fresh() { work?.cancel(); lines.clear(); memory.clear() }
        // Writing happens off the screen's thread, one after the other.
        fun off(f: () -> Unit) { scope.launch(kotlinx.coroutines.Dispatchers.IO) { f() } }
        ChatHistory(saved.orEmpty(), saves, { x -> fresh(); pickUp(x); past = false; app.ultimate.orb.Fresh.did(c, "chats") },
            { fresh(); past = false }, { x -> off { ChatStore.star(c, x.id, !x.star) } }, { x -> if (x.id == memory.id) fresh(); off { ChatStore.delete(c, x.id) } }, { fresh(); off { ChatStore.clear(c) } }, { saves = it; ChatStore.setSaves(c, it) }, { past = false })
        return
    }
    ChatPage(lines, growing, draft, ::say, ::act, { work?.cancel() }, onManage, onExit, onHear = { got -> hearing(c, got) }, onDiary = { diary = "" }) { past = true }
}

/** Listens once, for the chat. [got] hears the words as they come, and at the end what you said, or null. Returns how to stop it: true to send what it has, false to drop it. */
private fun hearing(c: android.content.Context, got: (String, Boolean) -> Unit): (Boolean) -> Unit {
    val audio = c.getSystemService(android.media.AudioManager::class.java); val hold = android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE).build(); audio.requestAudioFocus(hold)
    val ear = app.ultimate.voice.VoiceEar(c, {}, { got(it, false) }) { r -> audio.abandonAudioFocusRequest(hold)
        when (r) { is app.ultimate.voice.VoiceEar.Result.Heard -> null; is app.ultimate.voice.VoiceEar.Result.Failed -> r.why; else -> "I didn't hear anything. Try again." }?.let { android.widget.Toast.makeText(c, it, android.widget.Toast.LENGTH_LONG).show() }
        got((r as? app.ultimate.voice.VoiceEar.Result.Heard)?.text.orEmpty(), true) }
    ear.start(c.getSharedPreferences("voice", android.content.Context.MODE_PRIVATE).getBoolean("typing", false)); return { send -> if (send) ear.done() else { ear.cancel(); audio.abandonAudioFocusRequest(hold) } }
}

@Composable
private fun Face(mood: Mood, size: Int) { val c = LocalContext.current; val look = Buddy.look(c); BuddyFace(if (look == BuddyLook.Plain) BuddyLook.Dots else look, mood, Modifier.size(size.dp)) }

@Composable
internal fun ChatPage(lines: List<Line>, growing: String?, draft: String, onSay: (String) -> Unit, onDo: (Line) -> Unit, onStop: () -> Unit, onManage: () -> Unit, onExit: () -> Unit, onHear: (((String, Boolean) -> Unit) -> ((Boolean) -> Unit))? = null, onDiary: () -> Unit = {}, onPast: () -> Unit = {}) {
    var text by remember { mutableStateOf(draft) }; val list = rememberLazyListState(); val name by Called.flow.collectAsState()
    LaunchedEffect(lines.size, growing) { val n = lines.size + if (growing != null) 1 else 0; if (n > 0) list.scrollToItem(n - 1, 100_000) }
    fun send() { onSay(text); text = "" }
    // Talking instead of typing: it listens only while the button glows, and what you said is sent when you stop.
    var ear by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }; androidx.compose.runtime.DisposableEffect(Unit) { onDispose { ear?.invoke(false) } }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { ear?.let { it(false); ear = null; text = "" } }
    val talk = { onHear?.let { h -> var over = false; val stop = h { words, end -> if (end) { over = true; ear = null; if (words.isNotBlank()) text = words; if (text.isNotBlank()) send() } else text = words }; if (!over) ear = stop }; Unit }
    val here = LocalContext.current; val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) talk() }
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Face(when { growing == null -> if (lines.lastOrNull()?.offer != null) Mood.Curious else Mood.Calm; growing.isEmpty() -> Mood.Thinking; else -> Mood.Talking }, 48)
            Column(Modifier.weight(1f).padding(start = 12.dp)) { Text(name, style = MaterialTheme.typography.titleLarge); Text("Can be wrong", maxLines = 1, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            IconButton(onDiary) { Icon(Icons.AutoMirrored.Rounded.MenuBook, "Diary") }
            IconButton(onPast) { Icon(Icons.Rounded.History, "Your chats") }
            IconButton({ onSay("alfie lab") }, enabled = growing == null) { Icon(Icons.Rounded.Science, "Lab") }
            IconButton(onManage) { Icon(Icons.Rounded.Settings, "What he knows, and his brain") }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom)) {
            if (lines.isEmpty() && growing == null) item { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // What you often ask around this time comes first, and the usual examples make room.
                val chats by ChatStore.all.collectAsState(); val often = remember(chats) { Often.now(chats.orEmpty(), System.currentTimeMillis(), java.time.ZoneId.systemDefault()) }
                if (often.isNotEmpty()) { Text("You often ask this around now", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    often.forEach { s -> Button({ app.ultimate.orb.Fresh.did(here, "often"); onSay(s) }) { Text(s) } } }
                listOf("What do you know about me?", "Do I sleep better on days I walk more?", "I had a long day", "Remember that my favorite color is green").filter { it !in often }.drop(often.size).forEach { s -> OutlinedButton({ onSay(s) }) { Text(s) } } } }
            items(lines) { l -> Bubble(l.mine, l.words) { l.offer?.let { o -> Button({ onDo(l) }, Modifier.padding(top = 8.dp)) { Text(o.replaceFirstChar { it.uppercase() }) } }; From(l.from) } }
            if (growing != null) item { if (growing.isEmpty()) Box(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) { app.ultimate.orb.ThinkingDots(MaterialTheme.colorScheme.primary, 9.dp) } else Bubble(false, growing) }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(text, { text = it.take(800) }, Modifier.weight(1f), maxLines = 5, shape = RoundedCornerShape(26.dp), placeholder = { Text(if (ear != null) "Listening" else "Say anything") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() }))
            if (growing != null) FilledIconButton(onStop, Modifier.size(54.dp)) { Icon(Icons.Rounded.Stop, "Stop") }
            else if (ear != null) FilledIconButton({ ear?.invoke(true) }, Modifier.size(54.dp)) { Icon(Icons.Rounded.Stop, "Done talking") }
            else if (text.isBlank() && onHear != null) FilledIconButton({ if (here.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) talk() else ask.launch(android.Manifest.permission.RECORD_AUDIO) }, Modifier.size(54.dp)) { Icon(Icons.Rounded.Mic, "Talk") }
            else FilledIconButton({ send() }, Modifier.size(54.dp), enabled = text.isNotBlank()) { Icon(Icons.AutoMirrored.Rounded.Send, "Send") }
        }
    }
}

/** What an answer rests on: folded to one line, each a way to the records themselves. */
@Composable
private fun From(notes: List<Note>) {
    if (notes.isEmpty()) return
    val c = LocalContext.current; var open by remember { mutableStateOf(false) }; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    TextButton({ open = !open }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp)) { Text(if (open) "Hide" else "From " + notes.map { it.kind.label }.distinct().joinToString(", "), style = MaterialTheme.typography.bodySmall) }
    if (open) notes.forEach { n -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(enabled = n.kind.tool.isNotEmpty(), onClickLabel = "Open ${n.kind.label}") { NotesReader.open(c, n.kind) }.padding(vertical = 8.dp)) { Text(n.kind.label, style = MaterialTheme.typography.labelMedium, color = dim); Text(n.text, style = MaterialTheme.typography.bodyMedium) } }
}

@Composable
private fun Bubble(mine: Boolean, words: String, more: @Composable () -> Unit = {}) = Box(Modifier.fillMaxWidth(), if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
    Column(Modifier.widthIn(max = 420.dp).padding(start = if (mine) 48.dp else 0.dp, end = if (mine) 0.dp else 48.dp).clip(RoundedCornerShape(22.dp, 22.dp, if (mine) 6.dp else 22.dp, if (mine) 22.dp else 6.dp))
        .background(if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh).animateContentSize().padding(horizontal = 16.dp, vertical = 12.dp)) { Text(words, color = if (mine) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface); more() }
}

@Composable
internal fun BrainSetup(step: Step, part: Float, wrong: String?, able: Boolean, online: Boolean, onGet: (Boolean) -> Unit, onPick: () -> Unit, onStop: () -> Unit, onExit: () -> Unit) {
    val name by Called.flow.collectAsState()
    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth()) { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }
        Face(when (step) { Step.Missing -> Mood.Curious; Step.Getting -> Mood.Happy; Step.Waiting -> Mood.Calm; else -> Mood.Thinking }, 150)
        Text(when (step) { Step.Missing -> "Give $name a brain"; Step.Getting -> "It's on its way"; Step.Waiting -> "Waiting for Wi-Fi"; Step.Checking -> "Making sure it's the real one"; Step.Trying -> "Waking up"; Step.Ready -> "Ready" }, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        when (step) {
            Step.Missing -> {
                Text("Talk about anything, and hint at what you want instead of saying it just right. It all happens on this phone: no account, no internet, nobody listening.", textAlign = TextAlign.Center)
                wrong?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
                if (online) { Button({ onGet(false) }, Modifier.fillMaxWidth().widthIn(max = 420.dp), enabled = able) { Text("Download on Wi-Fi · 2.6 GB", Modifier.padding(vertical = 6.dp)) }; TextButton({ onGet(true) }, enabled = able) { Text("Use mobile data too") } }
                else { Text("This edition never goes online. On a computer or in your browser, get ${BrainFile.NAME} from huggingface.co (litert-community, Gemma 4 E2B), then pick it here.", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center); Button(onPick, enabled = able) { Text("Pick the file") } }
                Text("The model is Gemma 4 by Google, free to use (Apache 2.0).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            Step.Trying -> { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("The first time takes the longest.") }
            else -> { LinearProgressIndicator({ part }, Modifier.fillMaxWidth()); Text("${(part * 100).toInt()}%"); if (step != Step.Checking) { Text("You can leave. It carries on, and you'll see it in your notifications.", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center); TextButton(onStop) { Text("Cancel") } } }
        }
    }
}

/** He goes over your chats at night, and all he picked up is here, with your own words under it. */
@Composable
private fun Learning() {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val dim = MaterialTheme.colorScheme.onSurfaceVariant; var on by remember { mutableStateOf(PickStore.on(c)) }; var busy by remember { mutableStateOf<Float?>(null) }; var told by remember { mutableStateOf<String?>(null) }
    val all = PickStore.all.collectAsState().value ?: remember { PickStore.load(c) }; val left = remember(all, busy) { PickStore.left(c) }; var asked by remember { mutableStateOf<Pick?>(null) }; var more by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(on, role = androidx.compose.ui.semantics.Role.Switch) { on = it; PickStore.set(c, it); told = null }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Learn from our chats"); Text("At night, on the charger, he picks out what is worth remembering. You see all of it here", style = MaterialTheme.typography.bodySmall, color = dim) }; Switch(on, null) }
    if (on && left) { val b = busy; if (b == null) app.ultimate.core.alive.OutlinedButton({ busy = 0f; scope.launch { val n = try { PickStore.go(c) { busy = it } } finally { busy = null }; told = when (n) { null -> "He couldn't just now. He tries again tonight."; 0 -> "Nothing new worth keeping."; 1 -> "He picked up 1 thing."; else -> "He picked up $n things." } } }, Modifier.fillMaxWidth()) { Text("Go over them now") } else { Text("Reading our chats, ${(b * 100).toInt()}%", color = dim) } }
    told?.let { Text(it) }
    if (all.isNotEmpty()) { Text("What he picked up", style = MaterialTheme.typography.titleSmall); val today = java.time.LocalDate.now()
        (if (more) all else all.take(5)).forEach { p -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 10.dp)) { Text(p.text); Text("${Picks.date(p.day, today)}, from \u201c${p.said}\u201d", style = MaterialTheme.typography.bodySmall, color = dim, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            if (asked == p) TextButton({ PickStore.forget(c, p); asked = null }) { Text("Forget it", color = MaterialTheme.colorScheme.error) } else IconButton({ asked = p }) { Icon(Icons.Rounded.Close, "Forget this") } } }
        if (all.size > 5 && !more) TextButton({ more = true }) { Text("Show all ${all.size}") } }
}

@Composable
internal fun BrainManage(facts: List<String>, onForget: (String) -> Unit, onRemove: () -> Unit, onExit: () -> Unit) {
    val name by Called.flow.collectAsState(); var sure by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }; Text("What $name knows about you", style = MaterialTheme.typography.titleLarge) }
        Learning()
        Text("What you told him", style = MaterialTheme.typography.titleSmall)
        if (facts.isEmpty()) Text("Nothing yet. Tell him something like \u201cremember that my dog is called Rex\u201d.")
        var asked by remember { mutableStateOf<String?>(null) }
        var find by remember { mutableStateOf("") }
        if (facts.size > 5) OutlinedTextField(find, { find = it.take(80) }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(26.dp), placeholder = { Text("Find something you told him") })
        val found = facts.filter { find.isBlank() || OrbitRules.matches(find, it) }
        if (facts.isNotEmpty() && found.isEmpty()) Text("Nothing like that.")
        found.forEach { f -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) { Text(f, Modifier.weight(1f)); if (asked == f) TextButton({ onForget(f); asked = null }) { Text("Forget it", color = MaterialTheme.colorScheme.error) } else IconButton({ asked = f }) { Icon(Icons.Rounded.Close, "Forget this") } } }
        val c = LocalContext.current; Text("When you ask about yourself, he may use:", style = MaterialTheme.typography.titleSmall)
        NoteKind.entries.forEach { k -> var on by remember { mutableStateOf(NotesReader.sees(c, k)) }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(on, role = androidx.compose.ui.semantics.Role.Switch) { on = it; NotesReader.set(c, k, it) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(k.label); Text(k.sees, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }; Switch(on, null) } }
        app.ultimate.core.alive.OutlinedButton({ c.startActivity(android.content.Intent(c, ChatActivity::class.java).putExtra("mind", true)) }, Modifier.fillMaxWidth()) { Text("See what goes with what") }
        var plans by remember { mutableStateOf(PlanCatch.on(c)) }; Text("On his own", style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(plans, role = androidx.compose.ui.semantics.Role.Switch) { plans = it; PlanCatch.set(c, it) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Catch plans in messages"); Text("He reads messages that name a day, here on the phone, and asks before adding anything", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }; Switch(plans, null) }
        Text("All of this stays on the phone. He keeps what you ask him to remember, and what he picks up when you let him, never on the lock screen or his page on a computer, and you can look back at your chats, or stop saving them, from the clock at the top of the chat.", style = MaterialTheme.typography.bodySmall)
        TextButton({ if (sure) onRemove() else sure = true }) { Text(if (sure) "Tap again to remove his brain (2.6 GB)" else "Remove his brain", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Medium) }
    }
}

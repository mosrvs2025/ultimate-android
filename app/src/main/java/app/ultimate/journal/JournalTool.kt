package app.ultimate.journal

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import app.ultimate.core.alive.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import app.ultimate.core.alive.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.UltimateApp
import app.ultimate.alfie.Meaning
import app.ultimate.alfie.near
import app.ultimate.alfie.NotesReader
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.Scaffold
import app.ultimate.core.alive.TopAppBar
import app.ultimate.health.ChakraCenter
import app.ultimate.health.SecureWindowEffect
import app.ultimate.launcher.HomeNotes
import app.ultimate.orb.Fresh
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A diary that fills with stars. */
class JournalTool : Tool {
    override val id = "journal"
    override val title = "Journal"
    override val tagline = "Write, talk or tap your day. Every day you do becomes a star"
    override val icon = Icons.Rounded.AutoStories
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("Say \u201cdear diary\u201d")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) {
        val c = LocalContext.current; val app = c.applicationContext as UltimateApp
        Lock(onExit) { val door = remember { YouDoor(app) { app.youLock.unlock(c) } }; if (app.youLock.enabled) SecureWindowEffect(); LaunchedEffect(app.youLock.locked, app.youJournal.version.collectAsState().value) { door.refresh() }
            JournalScreen(remember { JournalStore.get(c) }, onExit, launch.query?.toLongOrNull(), door = door, start = launch.query, day = { d -> NotesReader.day(app, d).map { it.text } }, place = { NotesReader.placeNow(app).orEmpty() }) }
    }
}

/** Your finger or screen lock first, when you asked for that, and again after a minute away. */
@Composable
private fun Lock(onExit: () -> Unit, inside: @Composable () -> Unit) {
    val c = LocalContext.current; val on = remember { JournalStore.locked(c) }; var open by remember { mutableStateOf(!on) }; var left by remember { mutableLongStateOf(0L) }; var said by remember { mutableStateOf<String?>(null) }
    fun ask() { val a = generateSequence(c) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<FragmentActivity>().firstOrNull() ?: return; unlock(a, { said = it }) { open = true; said = null } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { left = android.os.SystemClock.elapsedRealtime() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { if (JournalStore.locked(c) && left > 0 && android.os.SystemClock.elapsedRealtime() - left > 60_000) open = false }
    if (open) { if (JournalStore.locked(c)) SecureWindowEffect(); inside(); return }
    BackHandler(onBack = onExit); LaunchedEffect(Unit) { ask() }
    Column(Modifier.fillMaxSize().background(NIGHT).padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Rounded.Lock, null, tint = Color.White, modifier = Modifier.size(40.dp)); Spacer(Modifier.height(16.dp)); Text("Your journal is locked", color = Color.White, fontSize = 20.sp)
        said?.let { Text(it, color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp)) }; Spacer(Modifier.height(20.dp)); Button(::ask) { Text("Unlock") }
    }
}
private const val AUTH = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
private fun unlock(a: FragmentActivity, no: (String) -> Unit, yes: () -> Unit) {
    // With no screen lock at all there is nothing to ask for, and nobody may be shut out of their own words.
    if (BiometricManager.from(a).canAuthenticate(AUTH) in listOf(BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED, BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE)) return yes()
    BiometricPrompt(a, a.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { if (!a.isDestroyed) yes() }
        override fun onAuthenticationError(code: Int, says: CharSequence) { if (code == BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL) yes() else if (code != BiometricPrompt.ERROR_USER_CANCELED && code != BiometricPrompt.ERROR_CANCELED) no(says.toString()) }
    }).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Open your journal").setAllowedAuthenticators(AUTH).build())
}

internal val NIGHT = Color(0xFF0B0E22); internal val PAPER = Color(0xFF151934); internal val SOFT = Color.White.copy(alpha = 0.66f); internal val GLOW = Color(0xFF7DE8D8)
@Composable internal fun Pill(text: String, on: Boolean = false, icon: ImageVector? = null, onClick: () -> Unit) = Row(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onClick).semantics { selected = on }, verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(if (on) GLOW else Color.White.copy(alpha = 0.10f)).padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        val ink = if (on) Color(0xFF06231F) else Color.White; if (icon != null) Icon(icon, null, tint = ink, modifier = Modifier.size(17.dp)); Text(text, color = ink, fontSize = 14.sp, maxLines = 1) } }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun JournalScreen(store: JournalStore, onExit: () -> Unit, first: Long? = null, fixed: Long? = null, live: Boolean = true, day: suspend (LocalDate) -> List<String> = { emptyList() }, place: () -> String = { "" }, door: InnerDoor? = null, start: String? = null) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val snack = remember { SnackbarHostState() }; val zone = remember { ZoneId.systemDefault() }
    val read by store.all.collectAsState(); LaunchedEffect(Unit) { withContext(Dispatchers.IO) { store.load() } }
    val now = fixed ?: System.currentTimeMillis(); val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    /** The page that is open: its number, 0 for a new one, null for none. */
    var open by rememberSaveable { mutableStateOf(first) }; var fresh by rememberSaveable { mutableLongStateOf(now) }; var ways by rememberSaveable { mutableStateOf(false) }
    var words by rememberSaveable { mutableStateOf("") }; var seeking by rememberSaveable { mutableStateOf(false) }; var tag by rememberSaveable { mutableStateOf<String?>(null) }; var star by rememberSaveable { mutableStateOf(false) }
    var ym by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }; val month = YearMonth.parse(ym); var picked by rememberSaveable { mutableStateOf<String?>(null) }; val on = picked?.let(LocalDate::parse)
    var about by rememberSaveable { mutableStateOf(start?.takeIf { Inner.find(it) != null }) }; var rising by rememberSaveable { mutableStateOf(start == "rise") }; LaunchedEffect(Unit) { if (about != null && open == null) open = 0L }
    val checks = door?.checks?.collectAsState()?.value.orEmpty(); val trouble = door?.trouble?.collectAsState()?.value; LaunchedEffect(trouble) { trouble?.let { snack.showSnackbar(it) } }
    val all = read ?: run { Box(Modifier.fillMaxSize().background(NIGHT)); return }

    val days = remember(all, checks) { Inner.days(all, checks, zone) }
    fun write(at: Long = fixed ?: System.currentTimeMillis()) { fresh = at; open = 0L }
    fun gone(p: JournalPage) { open = null; if (store.remove(p.id) != null) { door?.gone(p); scope.launch { if (snack.showSnackbar("Page deleted", "Undo", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) store.put(p)?.let { door?.mood(it, zone) } } } }
    val at = open; val page = if (at == 0L) remember(fresh) { store.blank(fresh).copy(place = if (java.time.Instant.ofEpochMilli(fresh).atZone(zone).toLocalDate() == today) place() else "") } else at?.let { x -> all.firstOrNull { it.id == x } }
    if (rising) { RiseScreen(onBack = { rising = false }, onMood = { door?.breathed(it); Fresh.did(c, "inner") }) { rising = false; about = null; write() }; return }
    if (at != null && page != null) { key(at, fresh) { PageScreen(store, page, today, zone, live, day, { open = null; about = null }, ::gone, door, checks, Inner.find(about)) }; return }
    if (ways) { WaysScreen(store, all, Journal.find(all, words, tag, star, on, zone).takeIf { words.isNotBlank() || tag != null || star || on != null }, month, today, zone) { ways = false }; return }

    BackHandler { if (seeking || words.isNotEmpty() || tag != null || star || on != null) { seeking = false; words = ""; tag = null; star = false; picked = null } else onExit() }
    val shown = remember(all, words, tag, star, on) { Journal.find(all, words, tag, star, on, zone) }; val plain = words.isBlank() && tag == null && !star && on == null
    val close = near("journal", remember(all) { all.map { it.id to it.text } }, if (tag == null && !star && on == null) words else ""); val also = close.ids.mapNotNull { id -> all.firstOrNull { it.id == id } }.filter { it !in shown }
    val tags = remember(all) { Journal.tags(all) }; val back = remember(all, today) { Journal.back(all, today, zone) }; var menu by remember { mutableStateOf(false) }; var locked by remember { mutableStateOf(JournalStore.locked(c)) }
    val notes = remember { HomeNotes.get(c) }; val quick by notes.all.collectAsState(); val waiting = quick.filter { n -> all.none { it.at / 60_000 == n.id / 60_000 && it.text == n.text } }
    Box(Modifier.fillMaxSize().background(NIGHT)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 110.dp)) {
            item(key = "sky") { Box(Modifier.fillMaxWidth().height(330.dp)) {
                MonthSky(all, month, on, zone, live, Modifier.fillMaxSize(), days) { picked = it?.toString() }
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(60.dp).background(Brush.verticalGradient(listOf(Color.Transparent, NIGHT))))
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White) }; Text("Journal", color = Color.White, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton({ seeking = !seeking; if (!seeking) words = "" }) { Icon(Icons.Rounded.Search, "Search", tint = Color.White) }
                    Box { IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More", tint = Color.White) }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Export or bring in") }, { menu = false; ways = true }, leadingIcon = { Icon(Icons.Rounded.IosShare, null) })
                            DropdownMenuItem({ Text(if (locked) "Unlock for good" else "Lock with my finger or PIN") }, { menu = false; locked = !locked; JournalStore.lock(c, locked); scope.launch { snack.showSnackbar(if (locked) "Locked from now on. Alfie can add pages, but not read them." else "It opens without asking now.") } }, leadingIcon = { Icon(if (locked) Icons.Rounded.LockOpen else Icons.Rounded.Lock, null) })
                            if (days.isNotEmpty() || all.isNotEmpty()) DropdownMenuItem({ Text("Share this sky") }, { menu = false; scope.launch { val f = withContext(Dispatchers.IO) { runCatching { val (b, n) = fonts(c); val x = Poster.draw(all, days, month, zone, b, n); File(File(c.cacheDir, "exports").apply { mkdirs() }, "my-sky-$month.png").also { f -> f.outputStream().use { x.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } } }.getOrNull() }
                                if (f == null) snack.showSnackbar("That picture couldn't be made") else { val u = FileProvider.getUriForFile(c, "${c.packageName}.files", f); c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(null, u) }, null)) } } }, leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null) })
                            if (Meaning.engine?.ready(c) == true) DropdownMenuItem({ Text("Remove finding by meaning") }, { menu = false; scope.launch { Meaning.engine?.remove(c); snack.showSnackbar("Removed. Searching finds the exact words again.") } }, leadingIcon = { Icon(Icons.Rounded.DeleteSweep, null) })
                            if (waiting.isNotEmpty()) DropdownMenuItem({ Text("Copy in ${waiting.size} quick ${if (waiting.size == 1) "note" else "notes"}") }, { menu = false; scope.launch { val n = withContext(Dispatchers.IO) { waiting.count { store.put(JournalPage(0, it.id, it.text)) != null } }; snack.showSnackbar("$n copied in. They're still on your home screen too.") } }, leadingIcon = { Icon(Icons.Rounded.StickyNote2, null) })
                        } }
                }
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ ym = month.minusMonths(1).toString(); picked = null }) { Icon(Icons.Rounded.ChevronLeft, "Month before", tint = SOFT) }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Text(DateTimeFormatter.ofPattern(if (month.year == today.year) "MMMM" else "MMMM yyyy", Locale.US).format(month), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        val n = remember(all, month, days) { SkyMap.stars(all, month, zone, days).size }; Text(on?.let { Journal.ago(it, today) } ?: if (n == 0) "Waiting for its first star" else if (n == 1) "1 star" else "$n stars", color = SOFT, fontSize = 13.sp) }
                    IconButton({ ym = month.plusMonths(1).toString(); picked = null }, enabled = month < YearMonth.from(today)) { Icon(Icons.Rounded.ChevronRight, "Month after", tint = if (month < YearMonth.from(today)) SOFT else SOFT.copy(alpha = 0.2f)) }
                }
            } }
            if (seeking) item(key = "seek") { OutlinedTextField(words, { words = it }, Modifier.fillMaxWidth().padding(16.dp, 8.dp), placeholder = { Text("A word, a place, a mood or a date") }, singleLine = true, shape = RoundedCornerShape(18.dp)) }
            if (tags.isNotEmpty() || all.any { it.star }) item(key = "tags") { LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (all.any { it.star }) item { Pill("Starred", star, Icons.Rounded.Star) { star = !star } }; items(tags.take(30)) { t -> Pill("#$t", tag == t) { tag = if (tag == t) null else t } } } }
            if (store.unread > 0) item(key = "bad") { Text("${store.unread} ${if (store.unread == 1) "page" else "pages"} couldn't be read. The files are still there, untouched.", color = MOOD[1], fontSize = 14.sp, modifier = Modifier.padding(18.dp, 8.dp)) }
            if (plain) {
                if (days[today]?.mood == null && all.none { it.day(zone) == today }) item(key = "today") { Today(today, { open = 0L; fresh = fixed ?: System.currentTimeMillis() }) { m -> scope.launch { val p = store.put(store.blank(fixed ?: System.currentTimeMillis()).copy(mood = m, place = place())); if (p == null) snack.showSnackbar(FULL) else { door?.mood(p, zone); Fresh.did(c, "journal"); if (snack.showSnackbar("Today has its star.", "Add words") == SnackbarResult.ActionPerformed) open = p.id } } } }
                else if (door != null) item(key = "inner") { InnerCard(today, days[today], false, door, { rising = true }, null) { about = "center:${it.id}"; write() } }
                back.firstOrNull()?.let { (ago, p) -> item(key = "back") { Column(Modifier.padding(16.dp, 10.dp)) { Text(ago, color = GLOW, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)); Card(store, p, zone) { open = p.id } } } }
            }
            if (on != null && door != null && words.isBlank() && tag == null && !star) item(key = "inner") { InnerCard(on, days[on], true, door, null, all) { about = "center:${it.id}"; write(if (on == today) fixed ?: System.currentTimeMillis() else on.atTime(LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()) } }
            if (shown.isEmpty() && !plain && also.isEmpty() && close.busy == null) item(key = "none") { Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text(if (on != null) "Nothing here yet" else "Nothing found", color = SOFT, fontSize = 15.sp); if (on != null) Pill("Write about this day") { write(on.atTime(LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()) } } }
            val lifts = if (plain) Inner.lifts(all, days, zone, today) else emptyList(); if (lifts.isNotEmpty()) item(key = "lifts") { Lifts(lifts) }
            var last: LocalDate? = null
            shown.forEach { p -> val d = p.day(zone); if (d != last) { last = d; item(key = "d$d") { Text(Journal.ago(d, today), color = SOFT, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(20.dp, 14.dp, 20.dp, 6.dp)) } }
                item(key = p.id) { Box(Modifier.padding(16.dp, 5.dp)) { Card(store, p, zone) { open = p.id } } } }
            if (words.isNotBlank()) {
                close.busy?.let { b -> item(key = "busy") { Text(b, color = SOFT, fontSize = 13.sp, modifier = Modifier.padding(20.dp, 14.dp)) } }
                if (also.isNotEmpty()) { item(key = "near") { Text("Close in meaning", color = GLOW, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(20.dp, 18.dp, 20.dp, 6.dp)) }
                    also.forEach { p -> item(key = "n${p.id}") { Box(Modifier.padding(16.dp, 5.dp)) { Card(store, p, zone) { open = p.id } } } } }
                if (close.offer) item(key = "offer") { Column(Modifier.padding(16.dp, 14.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(PAPER).padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Find it by what it means", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold); Text("\u201CWhen did my leg hurt\u201D finds the day you wrote \u201Cmy knee is killing me\u201D. It works on this phone, after one download of 165 MB.", color = SOFT, fontSize = 14.sp)
                    close.wrong?.let { Text(it, color = MOOD[1], fontSize = 14.sp) }; Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Get it on Wi-Fi") { close.get(false) }; Pill("Use mobile data too") { close.get(true) } } } }
            }
        }
        Button({ write(on?.takeIf { it != today }?.atTime(LocalTime.NOON)?.atZone(zone)?.toInstant()?.toEpochMilli() ?: fixed ?: System.currentTimeMillis()) }, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(18.dp).widthIn(max = 420.dp).fillMaxWidth().height(56.dp)) { Icon(Icons.Rounded.Edit, null, Modifier.size(20.dp)); Text(if (on != null && on != today) "  Write about ${Journal.ago(on, today).substringBefore(",")}" else "  Write", fontSize = 17.sp) }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 80.dp))
    }
}
internal const val FULL = "That couldn't be saved. Your phone may be out of space."

/** The seven of a day, and what you told You about it. */
@Composable
private fun InnerCard(day: LocalDate, felt: Felt?, past: Boolean, door: InnerDoor, onRise: (() -> Unit)?, pages: List<JournalPage>?, onWrite: (ChakraCenter) -> Unit) = Column(Modifier.padding(16.dp, 10.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(PAPER).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val locked = door.locked; Row(verticalAlignment = Alignment.CenterVertically) { Text(if (past) "How it felt" else "Your seven centers", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); if (onRise != null) Pill("Breathe", icon = Icons.Rounded.SelfImprovement, onClick = onRise) }
    if (locked) Pill("Your check-ins are locked. Unlock", icon = Icons.Rounded.Lock) { door.unlock() } else {
        SevenLights(felt?.centers.orEmpty(), ask = { Inner.question(it, day) }, onRate = { c, n -> door.rate(day, c, n) }, onWrite = onWrite)
        val own = pages?.mapTo(HashSet()) { Inner.idOf(it.id) }.orEmpty(); if (past) felt?.checks.orEmpty().filter { it.id !in own }.forEach { e -> val t = Inner.told(e); if (t.isNotEmpty() || !e.note.isNullOrBlank()) Column { if (t.isNotEmpty()) Text(DateTimeFormatter.ofPattern("h:mm a", Locale.US).format(java.time.Instant.ofEpochMilli(e.atMs).atZone(ZoneId.systemDefault())) + "  " + t, color = SOFT, fontSize = 13.sp); e.note?.takeIf { it.isNotBlank() }?.let { Text(it, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp) } } }
    }
}
@Composable
private fun Lifts(l: List<Lift>) = Column(Modifier.padding(20.dp, 14.dp, 20.dp, 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text("What goes with better days", color = GLOW, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    l.forEach { x -> Row(verticalAlignment = Alignment.CenterVertically) { Icon(if (x.up) Icons.Rounded.TrendingUp else Icons.Rounded.TrendingDown, null, tint = if (x.up) MOOD[3] else MOOD[1], modifier = Modifier.size(18.dp)); Text("  " + x.text, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp) } }
    Text("Counted from your last 90 days. It shows what goes together, not why.", color = SOFT, fontSize = 12.sp)
}

/** One tap is a whole entry on a day you're too tired to write. */
@Composable
private fun Today(today: LocalDate, onAsk: () -> Unit, onMood: (Int) -> Unit) = Column(Modifier.padding(16.dp, 10.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(PAPER).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Text("How was today?", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold); Moods(null, onMood)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onAsk).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Text(Journal.question(today, 0), color = SOFT, fontSize = 15.sp, modifier = Modifier.weight(1f)); Icon(Icons.Rounded.ChevronRight, null, tint = SOFT) }
}
@Composable
internal fun Moods(now: Int?, onPick: (Int) -> Unit) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Journal.MOODS.forEachIndexed { i, l -> val on = now == i + 1
    Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.RadioButton) { onPick(i + 1) }.semantics { selected = on; contentDescription = l }.padding(8.dp, 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(if (on) 34.dp else 28.dp).clip(CircleShape).background(Brush.radialGradient(listOf(Color.White.copy(alpha = if (on || now == null) 0.95f else 0.3f), MOOD[i].copy(alpha = if (on || now == null) 1f else 0.35f)))))
        Text(l, color = if (on) Color.White else SOFT, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) } } }

@Composable
private fun Card(store: JournalStore, p: JournalPage, zone: ZoneId, onOpen: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(PAPER).clickable(onClickLabel = "Open", onClick = onOpen).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(9.dp).clip(CircleShape).background(mood(p.mood))); Text("  " + listOfNotNull(DateTimeFormatter.ofPattern("h:mm a", Locale.US).format(java.time.Instant.ofEpochMilli(p.at).atZone(zone)), p.place.ifBlank { null }, p.mood?.let { Journal.MOODS[it - 1] }).joinToString(" \u00b7 "), color = SOFT, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); if (p.star) Icon(Icons.Rounded.Star, "Starred", tint = MOOD[2], modifier = Modifier.padding(start = 6.dp).size(15.dp)) }
        if (p.title.isNotEmpty()) Text(p.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
        if (p.more.isNotEmpty()) Text(p.more, color = Color.White.copy(alpha = 0.76f), fontSize = 14.sp, lineHeight = 20.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
    }
    p.photos.firstOrNull()?.let { Photo(store, it, 220, Modifier.padding(start = 12.dp).size(74.dp).clip(RoundedCornerShape(16.dp))) }
}

/** Everything you wrote, in four ways, and the way back in. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WaysScreen(store: JournalStore, all: List<JournalPage>, shown: List<JournalPage>?, month: YearMonth, today: LocalDate, zone: ZoneId, onBack: () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val snack = remember { SnackbarHostState() }; var which by rememberSaveable { mutableIntStateOf(if (shown != null) 2 else 0) }; var busy by remember { mutableStateOf(false) }; var way by rememberSaveable { mutableStateOf(JournalAs.Book.name) }
    val sets = listOf("Everything" to all, DateTimeFormatter.ofPattern("MMMM", Locale.US).format(month) to all.filter { YearMonth.from(it.day(zone)) == month }) + listOfNotNull(shown?.let { "What I found" to it }); val pick = sets[which.coerceAtMost(sets.lastIndex)].second; val kind = JournalAs.valueOf(way)
    fun run(done: String?, f: suspend () -> String?) { if (busy) return; busy = true; scope.launch { val r = try { withContext(Dispatchers.IO) { f() } ?: done } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { e.message?.takeIf { it.length < 80 } ?: "That didn't work" }; busy = false; r?.let { snack.showSnackbar(it) } } }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { u -> if (u != null) run("Saved") { checkNotNull(c.contentResolver.openOutputStream(u, "wt")) { "Couldn't write there" }.use { JournalExport.write(kind, pick, store, zone, it) }; null } }
    val bring = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l -> if (l.isNotEmpty()) run(null) { var new = 0; var had = 0; l.forEach { u -> val (n, t) = about(c, u); checkNotNull(c.contentResolver.openInputStream(u)) { "Couldn't open that" }.use { JournalExport.read(n, it, t, store, zone) }.let { new += it.new; had += it.had } }
        if (new == 0 && had == 0) "No pages in there" else "$new brought in" + if (had > 0) ", $had were here already" else "" } }
    BackHandler(onBack = onBack)
    Scaffold(containerColor = NIGHT, topBar = { TopAppBar(title = { Text("Take it with you") }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }) }, snackbarHost = { SnackbarHost(snack) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { sets.forEachIndexed { i, (l, s) -> Pill("$l \u00b7 ${s.size}", which == i) { which = i } } } }
            items(JournalAs.entries) { a -> val on = a == kind; Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (on) GLOW.copy(alpha = 0.16f) else PAPER).clickable(role = Role.RadioButton) { way = a.name }.semantics { selected = on }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(when (a) { JournalAs.Book -> Icons.Rounded.AutoStories; JournalAs.Notes -> Icons.Rounded.FolderZip; JournalAs.Web -> Icons.Rounded.Language; JournalAs.Text -> Icons.Rounded.Notes }, null, tint = if (on) GLOW else SOFT); Column(Modifier.weight(1f).padding(start = 14.dp)) { Text(a.label, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold); Text(a.sub, color = SOFT, fontSize = 13.sp) } } }
            item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                Button({ save.launch(JournalExport.name(kind, today)) }, Modifier.weight(1f).height(52.dp), enabled = pick.isNotEmpty() && !busy) { Text(if (busy) "Working\u2026" else "Save") }
                Button({ run(null) { val f = File(File(c.cacheDir, "exports").apply { mkdirs() }, JournalExport.name(kind, today)); f.outputStream().buffered().use { JournalExport.write(kind, pick, store, zone, it) }; val u = FileProvider.getUriForFile(c, "${c.packageName}.files", f)
                    withContext(Dispatchers.Main) { c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(kind.mime).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(null, u) }, null)) }; null } }, Modifier.weight(1f).height(52.dp), enabled = pick.isNotEmpty() && !busy) { Text("Send") } } }
            item { Text("An exported file isn't locked. Anyone who gets it can read it. For a locked copy, use Back up and restore.", color = SOFT, fontSize = 13.sp) }
            item { Column(Modifier.padding(top = 18.dp)) { Text("Bring pages in", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold); Text("Text or Markdown files, or a zip of them, from here or another app. Dates, moods, tags and photos come along when they're in there.", color = SOFT, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)); Pill("Choose files", icon = Icons.Rounded.FileOpen) { bring.launch(arrayOf("text/*", "application/zip", "application/x-zip-compressed", "application/octet-stream")) } } }
        }
    }
}
private fun about(c: Context, u: Uri): Pair<String, Long> { val now = System.currentTimeMillis(); return runCatching { c.contentResolver.query(u, null, null, null, null)?.use { q -> if (!q.moveToFirst()) null else (q.getString(q.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) ?: "page.txt") to (q.getColumnIndex("last_modified").takeIf { it >= 0 }?.let { q.getLong(it) }?.takeIf { it > 0 } ?: now) } }.getOrNull() ?: ("page.txt" to now) }

private fun fonts(c: Context) = runCatching { androidx.core.content.res.ResourcesCompat.getFont(c, app.ultimate.R.font.outfit_semibold)!! to androidx.core.content.res.ResourcesCompat.getFont(c, app.ultimate.R.font.outfit_regular)!! }.getOrElse { android.graphics.Typeface.DEFAULT_BOLD to android.graphics.Typeface.DEFAULT }

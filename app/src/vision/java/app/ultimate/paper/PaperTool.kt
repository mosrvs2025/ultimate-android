package app.ultimate.paper

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.LinearProgressIndicator
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.TextButton
import app.ultimate.core.orSay
import app.ultimate.orb.Fresh
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Paper into PDF, and PDFs taken apart, put together, signed and made smaller. All of it on the phone. */
class PaperTool : Tool {
    override val id = "paper"
    override val title = "Scan and PDF"
    override val tagline = "Scan paper, and merge, split, sign and shrink PDFs. No ads, nothing uploaded"
    override val icon = Icons.Rounded.DocumentScanner
    override val acceptedMimePrefixes = listOf("application/pdf", "image/")
    override val headline = MutableStateFlow("Point at a page")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) { val c = LocalContext.current; var store by remember { mutableStateOf<PaperStore?>(null) }
        LaunchedEffect(Unit) { store = withContext(Dispatchers.IO) { PaperStore(c.applicationContext) } }
        val s = store; if (s == null) BackHandler(onBack = onExit) else PaperApp(s, onExit, if (launch.consumed) emptyList() else launch.uris.also { launch.consumed = true }) }
}

/** What is being worked on, one thing at a time, and what went wrong with it. */
@Stable internal class PaperWork(private val c: Context, val store: PaperStore, private val scope: CoroutineScope) {
    var busy by mutableStateOf<String?>(null); var part by mutableFloatStateOf(0f); var said by mutableStateOf<String?>(null)
    /** A PDF that waits for its password, and whether the last one was wrong. */
    var locked by mutableStateOf<Pair<Uri, Boolean>?>(null); private var then: ((List<Sheet>) -> Unit)? = null
    fun run(what: String, work: suspend () -> Unit) { if (busy != null) return; busy = what; part = 0f; said = null
        scope.launch { try { work() } catch (e: CancellationException) { throw e } catch (e: Throwable) { android.util.Log.w("Ultimate", "Paper: $what", e); said = when (e) { is OutOfMemoryError -> "That was too much for this phone's memory. Try fewer pages at once"; is Pdfs.Locked -> "This PDF has a password"; else -> e.message?.takeIf { it.length in 1..90 && '/' !in it } ?: "That didn't work. The original is still as it was" } } finally { busy = null } } }
    /** Photos and PDFs into pages, in the order given. */
    fun take(uris: List<Uri>, done: (List<Sheet>) -> Unit) = run("Adding your pages\u2026") { val got = ArrayList<Sheet>(); var lost = 0
        withContext(Dispatchers.IO) { for ((i, u) in uris.withIndex()) { part = i.toFloat() / uris.size; val pdf = c.contentResolver.getType(u) == "application/pdf" || u.toString().endsWith(".pdf", true)
            try { if (pdf) got += store.pdf(u) else got += store.photo(u) } catch (e: Pdfs.Locked) { if (uris.size == 1) withContext(Dispatchers.Main) { then = done; locked = u to e.tried } else lost++ } catch (e: CancellationException) { throw e } catch (e: Exception) { lost++ } } }
        if (lost > 0) said = if (lost == 1) "One of them couldn't be opened. If it has a password, add it by itself" else "$lost of them couldn't be opened"
        if (got.isNotEmpty()) done(got) }
    fun unlock(word: String) { val (u, _) = locked ?: return; val done = then ?: return; locked = null
        run("Opening it\u2026") { try { done(withContext(Dispatchers.IO) { store.pdf(u, word) }) } catch (e: Pdfs.Locked) { locked = u to true } } }
}

internal fun titleNow(now: LocalDateTime = LocalDateTime.now()) = "Scan " + now.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
internal fun fileName(title: String) = title.map { if (it in "\\/:*?\"<>|" || it.isISOControl()) '-' else it }.joinToString("").trim().trim('.').take(80).ifBlank { "Scan" } + ".pdf"

@Composable
internal fun PaperApp(store: PaperStore, onExit: () -> Unit, given: List<Uri> = emptyList()) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val work = remember { PaperWork(c, store, scope) }; val all by store.all.collectAsState()
    var open by remember { mutableStateOf<String?>(null) }; var page by remember { mutableStateOf<String?>(null) }; var camera by remember { mutableStateOf(false) }
    val paper = all.firstOrNull { it.id == open }
    fun add(s: List<Sheet>) { val p = store.find(open.orEmpty()); val n = if (p != null) p.copy(sheets = p.sheets + s) else Paper(UUID.randomUUID().toString(), titleNow(), System.currentTimeMillis(), s); store.put(n); open = n.id; Fresh.did(c, "paper") }
    LaunchedEffect(Unit) { if (given.isNotEmpty()) work.take(given, ::add) }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { if (it.isNotEmpty()) work.take(it, ::add) }
    val pdfs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if (it.isNotEmpty()) work.take(it, ::add) }
    val images = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    when {
        camera -> PageCamera(store, onPages = { s -> if (s.isNotEmpty()) add(s); camera = false }, onExit = { camera = false })
        paper != null && page != null && paper.sheets.any { it.id == page } -> PageEditor(paper, paper.sheets.first { it.id == page }, store, work, onGo = { page = it }) { page = null }
        paper != null -> PaperPages(paper, store, work, onPage = { page = it }, onScan = { camera = true }, onPhotos = { photos.launch(images) }, onPdf = { pdfs.launch(arrayOf("application/pdf")) }, onOpen = { open = it }) { open = null }
        else -> PaperHome(all, store, work, onOpen = { open = it }, onScan = { camera = true }, onPhotos = { photos.launch(images) }, onPdf = { pdfs.launch(arrayOf("application/pdf")) }, onExit)
    }
    work.locked?.let { (_, wrong) -> var word by remember { mutableStateOf("") }
        AlertDialog({ work.locked = null }, { Button({ work.unlock(word) }, enabled = word.isNotEmpty()) { Text("Open") } }, dismissButton = { TextButton({ work.locked = null }) { Text("Cancel") } }, title = { Text("This PDF has a password") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { Text(if (wrong) "That wasn't it. Try again." else "Type it to work with a copy. The original keeps its password."); OutlinedTextField(word, { word = it }, singleLine = true, visualTransformation = PasswordVisualTransformation(), label = { Text("Password") }) } }) }
}

@Composable
internal fun Working(w: PaperWork) { w.busy?.let { Text(it, color = MaterialTheme.colorScheme.onBackground, fontSize = 15.sp); LinearProgressIndicator({ w.part }, Modifier.fillMaxWidth()) }; w.said?.let { Text(it, color = MaterialTheme.colorScheme.onBackground, fontSize = 15.sp) } }

/** The page small, drawn off the main thread. */
@Composable
internal fun rememberPage(store: PaperStore, s: Sheet, side: Int, ink: Boolean = true): ImageBitmap? { var b by remember(s.id) { mutableStateOf<ImageBitmap?>(null) }; LaunchedEffect(s, side, ink) { b = withContext(Dispatchers.IO) { runCatching { store.draw(s, side, ink)?.asImageBitmap() }.getOrNull() } ?: b }; return b }

@Composable
private fun Leaf(store: PaperStore, s: Sheet, label: String, modifier: Modifier = Modifier) { val b = rememberPage(store, s, 480)
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Color.White).semantics { contentDescription = label }, Alignment.Center) { if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) } }

@Composable
private fun PaperHome(all: List<Paper>, store: PaperStore, work: PaperWork, onOpen: (String) -> Unit, onScan: () -> Unit, onPhotos: () -> Unit, onPdf: () -> Unit, onExit: () -> Unit) {
    BackHandler(onBack = onExit); val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = ink) }; Text("Scan and PDF", color = ink, style = MaterialTheme.typography.titleLarge) }
        LazyVerticalGrid(GridCells.Fixed(2), Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
            if (work.busy != null || work.said != null) item(span = { GridItemSpan(2) }) { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Working(work) } }
            if (all.isEmpty()) item(span = { GridItemSpan(2) }) { Text("Hold the phone over a page and it takes the picture by itself, flat and without shadows. Or bring in PDFs to put together, take apart, sign or shrink.\n\nEverything stays on this phone until you share it.", color = dim, fontSize = 16.sp) }
            items(all, key = { it.id }) { p -> Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable { onOpen(p.id) }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                p.sheets.firstOrNull()?.let { Leaf(store, it, "First page of ${p.title}", Modifier.fillMaxWidth().aspectRatio(0.77f)) }
                Text(p.title, color = ink, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis); Text(if (p.sheets.size == 1) "1 page" else "${p.sheets.size} pages", color = dim, fontSize = 13.sp) } }
        }
        // Where the thumb is.
        Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onScan, Modifier.fillMaxWidth(), enabled = work.busy == null) { Icon(Icons.Rounded.DocumentScanner, null); Spacer(Modifier.width(8.dp)); Text("Scan a page") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedButton(onPdf, Modifier.weight(1f), enabled = work.busy == null) { Icon(Icons.Rounded.PictureAsPdf, null); Spacer(Modifier.width(8.dp)); Text("Open PDFs") }; OutlinedButton(onPhotos, Modifier.weight(1f), enabled = work.busy == null) { Icon(Icons.Rounded.AddPhotoAlternate, null); Spacer(Modifier.width(8.dp)); Text("Photos") } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaperPages(p: Paper, store: PaperStore, work: PaperWork, onPage: (String) -> Unit, onScan: () -> Unit, onPhotos: () -> Unit, onPdf: () -> Unit, onOpen: (String) -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current; val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    var picked by remember(p.id) { mutableStateOf<Set<String>?>(null) }; var name by remember { mutableStateOf(false) }; var send by remember { mutableStateOf(false) }; var gone by remember { mutableStateOf(false) }
    val sel = picked.orEmpty().let { s -> p.sheets.filter { it.id in s } }
    BackHandler { if (picked != null) picked = null else onBack() }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton({ if (picked != null) picked = null else onBack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = ink) }
            Text(if (picked != null) "${sel.size} picked" else p.title, Modifier.weight(1f).clickable(enabled = picked == null, onClickLabel = "Rename") { name = true }.padding(vertical = 10.dp), color = ink, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (picked == null) { TextButton({ picked = emptySet() }) { Text("Pick") }; IconButton({ gone = true }) { Icon(Icons.Rounded.Delete, "Delete this scan", tint = ink) } } else TextButton({ picked = p.sheets.mapTo(HashSet()) { it.id } }) { Text("All") } }
        LazyVerticalGrid(GridCells.Fixed(2), Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
            if (work.busy != null || work.said != null) item(span = { GridItemSpan(2) }) { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Working(work) } }
            itemsIndexed(p.sheets, key = { _, s -> s.id }) { i, s -> val on = picked?.contains(s.id) == true
                Column(Modifier.animateItem().clip(RoundedCornerShape(14.dp)).then(if (on) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp)) else Modifier).clickable(onClickLabel = if (picked != null) "Pick" else "Open") { val k = picked; if (k == null) onPage(s.id) else picked = if (on) k - s.id else k + s.id }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Leaf(store, s, "Page ${i + 1}" + if (on) ", picked" else "", Modifier.fillMaxWidth().aspectRatio(0.77f)); Text("${i + 1}", color = if (on) MaterialTheme.colorScheme.primary else dim, fontSize = 13.sp) } }
        }
        val free = work.busy == null
        if (picked != null) FlowRow(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { val some = sel.isNotEmpty() && free
            Button({ val n = Paper(UUID.randomUUID().toString(), p.title.take(60) + " (part)", System.currentTimeMillis(), sel.map { it.copy(id = UUID.randomUUID().toString()) }); store.put(n); picked = null; onOpen(n.id) }, enabled = some) { Text("New PDF from these") }
            OutlinedButton({ store.put(p.copy(sheets = p.sheets.map { if (it in sel) it.turned() else it })) }, enabled = some) { Text("Turn") }
            OutlinedButton({ store.put(p.copy(sheets = sel + p.sheets.filter { it !in sel })) }, enabled = some) { Text("To the front") }
            OutlinedButton({ store.put(p.copy(sheets = p.sheets.filter { it !in sel } + sel)) }, enabled = some) { Text("To the end") }
            OutlinedButton({ store.put(p.copy(sheets = p.sheets.filter { it !in sel })); picked = null }, enabled = some && sel.size < p.sheets.size) { Text("Remove") }
        } else Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedButton(onScan, Modifier.weight(1f), enabled = free) { Text("Scan") }; OutlinedButton(onPdf, Modifier.weight(1f), enabled = free) { Text("Add PDF") }; OutlinedButton(onPhotos, Modifier.weight(1f), enabled = free) { Text("Photos") } }
            Button({ send = true }, Modifier.fillMaxWidth(), enabled = free) { Icon(Icons.Rounded.Share, null); Spacer(Modifier.width(8.dp)); Text("Share or save") }
        }
    }
    if (name) { var t by remember { mutableStateOf(p.title) }; AlertDialog({ name = false }, { Button({ store.put(p.copy(title = t.trim())); name = false }, enabled = t.isNotBlank()) { Text("Save") } }, dismissButton = { TextButton({ name = false }) { Text("Cancel") } }, title = { Text("Name") }, text = { OutlinedTextField(t, { t = it.take(80) }, singleLine = true) }) }
    if (gone) AlertDialog({ gone = false }, { Button({ gone = false; store.remove(p.id); onBack() }) { Text("Delete") } }, dismissButton = { TextButton({ gone = false }) { Text("Keep it") } }, title = { Text("Delete this scan?") }, text = { Text("Its pages go from this app. PDFs you saved or shared stay where they are.") })
    if (send) SendSheet(p, store, work) { send = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SendSheet(p: Paper, store: PaperStore, work: PaperWork, onClose: () -> Unit) {
    val c = LocalContext.current; var weight by remember { mutableStateOf(Weight.Normal) }; var lock by remember { mutableStateOf("") }; var locking by remember { mutableStateOf(false) }
    suspend fun make(f: File) = withContext(Dispatchers.IO) { f.outputStream().use { Pdfs.write(c, store, p.sheets, it, weight, p.title, if (locking) lock else "") { k -> work.part = k } } }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u -> if (u != null) { onClose(); work.run("Making your PDF\u2026") { val f = File.createTempFile("paper", ".pdf", c.cacheDir)
        try { make(f); withContext(Dispatchers.IO) { c.contentResolver.openOutputStream(u, "w")!!.use { o -> f.inputStream().use { it.copyTo(o) } } }; Fresh.did(c, "paper"); work.said = "Saved, ${android.text.format.Formatter.formatShortFileSize(c, f.length())}" } finally { f.delete() } } } }
    AlertDialog(onClose, confirmButton = { Button({ onClose(); work.run("Making your PDF\u2026") { val dir = File(c.cacheDir, "exports").apply { withContext(Dispatchers.IO) { deleteRecursively(); mkdirs() } }; val f = File(dir, fileName(p.title)); make(f); Fresh.did(c, "paper")
        val u = FileProvider.getUriForFile(c, "${c.packageName}.files", f); runCatching { c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, u).apply { clipData = ClipData.newRawUri(null, u) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)) }.orSay(c) } }, enabled = !locking || lock.isNotEmpty()) { Text("Share") } },
        dismissButton = { TextButton({ runCatching { save.launch(fileName(p.title)) }.orSay(c) }, enabled = !locking || lock.isNotEmpty()) { Text("Save to phone") } }, title = { Text("Your PDF") },
        text = { SendChoices(weight, { weight = it }, locking, { locking = it }, lock, { lock = it }) })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SendChoices(weight: Weight, onWeight: (Weight) -> Unit, locking: Boolean, onLocking: (Boolean) -> Unit, lock: String, onLock: (String) -> Unit) = Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Weight.entries.forEach { w -> FilterChip(weight == w, { onWeight(w) }, { Text(w.label) }) }; FilterChip(locking, { onLocking(!locking) }, { Text("Password") }) }
    if (locking) { OutlinedTextField(lock, { onLock(it.take(60)) }, singleLine = true, label = { Text("Its password") }); Text("Nobody can open it without this, you included. It isn't kept anywhere.", fontSize = 13.sp) }
    Text("No watermark. Your scan here stays as it is.", fontSize = 13.sp)
}

package app.ultimate.paper

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.provider.CalendarContract
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke as Line
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.alfie.Conversation
import app.ultimate.alfie.LocalChat
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.Slider
import app.ultimate.core.alive.TextButton
import app.ultimate.core.orSay
import app.ultimate.orb.Called
import java.io.File
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Your signature, drawn once and kept in the app's own folder. */
internal object Autograph {
    private fun file(c: Context) = File(File(c.filesDir, "paper").apply { mkdirs() }, "signature.ink")
    fun read(c: Context): List<Stroke> = runCatching { PaperJson.read(file(c).readText()).sheets[0].ink }.getOrDefault(emptyList())
    fun save(c: Context, s: List<Stroke>) = file(c).writeText(PaperJson.write(Paper("signature", "", 0, listOf(Sheet("signature", "none", ink = s)))))
    fun forget(c: Context) { file(c).delete() }
    /** [ink] cut to its own edges: x from 0 to 1 over its width, y in the same measure. Its height is the second value. */
    fun tight(ink: List<Stroke>, ratio: Float): Pair<List<Stroke>, Float>? { val all = ink.flatMap { it.points }; if (all.size < 4) return null; val l = all.minOf { it.x }; val r = all.maxOf { it.x }; val t = all.minOf { it.y }; val b = all.maxOf { it.y }; val w = (r - l).coerceAtLeast(0.02f)
        return ink.map { s -> Stroke(s.points.map { Spot((it.x - l) / w, (it.y - t) * ratio / w) }, s.width / w, s.color) } to (b - t) * ratio / w }
    /** A tight signature on a page: its middle at [at], [wide] of the page's width. [ratio] is the page's height over its width. */
    fun on(tight: List<Stroke>, tall: Float, at: Spot, wide: Float, ratio: Float) = tight.map { s -> Stroke(s.points.map { Spot(at.x + (it.x - 0.5f) * wide, at.y + (it.y - tall / 2) * wide / ratio) }, s.width * wide, s.color) }
}

private enum class Doing { Look, Corners, Sign, Draw }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PageEditor(p: Paper, s: Sheet, store: PaperStore, work: PaperWork, onGo: (String) -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current; val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant; val n = p.sheets.indexOf(s); val free = work.busy == null
    var doing by remember(s.id) { mutableStateOf(Doing.Look) }; fun put(x: Sheet) { store.put(p.copy(sheets = p.sheets.map { if (it.id == s.id) x else it })) }
    var quad by remember(s.id) { mutableStateOf(s.quad) }; var sign by remember { mutableStateOf(Autograph.read(c)) }; var pad by remember { mutableStateOf(false) }; var at by remember(s.id) { mutableStateOf(Spot(0.6f, 0.8f)) }; var wide by remember { mutableFloatStateOf(0.34f) }; var fresh by remember(s.id) { mutableStateOf(emptyList<Stroke>()) }; var words by remember(s.id) { mutableStateOf<String?>(null) }
    val name by Called.flow.collectAsState(); val mind = LocalChat.engine; val ready = remember { mind?.ready(c) == true }
    BackHandler { if (doing != Doing.Look) doing = Doing.Look else onBack() }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton({ if (doing != Doing.Look) doing = Doing.Look else onBack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = ink) }; Text("Page ${n + 1} of ${p.sheets.size}", Modifier.weight(1f), color = ink, style = MaterialTheme.typography.titleMedium)
            if (doing == Doing.Look) { IconButton({ onGo(p.sheets[n - 1].id) }, enabled = n > 0) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Page before", tint = ink) }; IconButton({ onGo(p.sheets[n + 1].id) }, enabled = n < p.sheets.size - 1) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next page", tint = ink) } } }
        Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp), Alignment.Center) {
            if (doing == Doing.Corners) { val b = rememberWhole(store, s); if (b != null) Corners(b, quad) { quad = it } }
            else { val b = rememberPage(store, s, 1500); if (b != null) { val ratio = b.height.toFloat() / b.width; val t = remember(sign, ratio) { Autograph.tight(sign, 0.45f) }
                Box(Modifier.aspectRatio(1 / ratio).clip(RoundedCornerShape(8.dp)).background(Color.White)) { Image(b, "Page ${n + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    if (doing == Doing.Sign && t != null) Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Your signature. Drag it into place" }.pointerInput(Unit) { detectDragGestures { ch, d -> ch.consume(); at = Spot((at.x + d.x / size.width).coerceIn(0f, 1f), (at.y + d.y / size.height).coerceIn(0f, 1f)) } }) { Autograph.on(t.first, t.second, at, wide, ratio).forEach { stroke(it) } }
                    if (doing == Doing.Draw) DrawPad(fresh, 0.006f, Modifier.fillMaxSize()) { fresh = it } } } }
        }
        Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Working(work)
            when (doing) {
                Doing.Corners -> { Text("Drag the dots to the corners of the page.", color = dim, fontSize = 14.sp); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ put(s.copy(quad = quad)); doing = Doing.Look }, enabled = quad.sound) { Text("Done") }; OutlinedButton({ quad = Quad.WHOLE }) { Text("Whole picture") } } }
                Doing.Sign -> { Text("Drag it where it belongs.", color = dim, fontSize = 14.sp); Slider(wide, { wide = it }, Modifier.semantics { contentDescription = "Size of your signature" }, valueRange = 0.12f..0.8f)
                    val b = rememberPage(store, s, 480); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ val r = b!!.height.toFloat() / b.width; Autograph.tight(sign, 0.45f)?.let { (t, h) -> put(s.copy(ink = s.ink + Autograph.on(t, h, at, wide, r))) }; doing = Doing.Look }, enabled = b != null) { Text("Put it here") }; OutlinedButton({ pad = true }) { Text("Sign again") } } }
                Doing.Draw -> { Text("Draw with your finger.", color = dim, fontSize = 14.sp); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ put(s.copy(ink = s.ink + fresh)); fresh = emptyList(); doing = Doing.Look }, enabled = fresh.isNotEmpty()) { Text("Done") }; OutlinedButton({ fresh = fresh.dropLast(1) }, enabled = fresh.isNotEmpty()) { Text("Undo") } } }
                Doing.Look -> {
                    if (!s.pdf) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Look.entries.forEach { l -> FilterChip(s.look == l, { put(s.copy(look = l)) }, { Text(l.label) }) } }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ if (sign.isEmpty()) pad = true else doing = Doing.Sign }) { Text("Sign") }; OutlinedButton({ doing = Doing.Draw }) { Text("Draw") }
                        OutlinedButton({ put(s.turned()) }) { Text("Turn") }
                        if (!s.pdf) OutlinedButton({ quad = s.quad; doing = Doing.Corners }) { Text("Corners") }
                        if (s.ink.isNotEmpty()) OutlinedButton({ put(s.copy(ink = emptyList())) }) { Text("Remove ink") }
                        OutlinedButton({ read(c, store, s, work, false) { words = it } }, enabled = free && (ready || s.pdf)) { Text("Copy the words") }
                        if (ready) OutlinedButton({ read(c, store, s, work, true) { words = it } }, enabled = free) { Text("Ask $name about it") }
                    } }
            }
        }
    }
    if (pad) SignPad({ pad = false }) { Autograph.save(c, it); sign = it; pad = false; doing = Doing.Sign }
    words?.let { w -> val dates = remember(w) { app.ultimate.lens.Offers.text(w, java.time.LocalDateTime.now()).filterIsInstance<app.ultimate.lens.Offer.Date>().take(2) }
        AlertDialog({ words = null }, { Button({ c.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("Page", w)); words = null }) { Text("Copy") } }, dismissButton = { TextButton({ words = null }) { Text("Close") } },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) { SelectionContainer { Text(w) }; dates.forEach { d -> OutlinedButton({ val z = java.time.ZoneId.systemDefault(); val from = (d.time?.let { d.day.atTime(it) } ?: d.day.atStartOfDay()).atZone(if (d.time == null) java.time.ZoneId.of("UTC") else z).toInstant().toEpochMilli()
                runCatching { c.startActivity(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE, p.title).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, from).putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, d.time == null)) }.orSay(c) }) { Text(d.label) } }
                if (ready) Text("He can be wrong. Check anything that matters on the page itself.", fontSize = 13.sp, color = dim) } }) }
}

/** The words of a page, or what it wants from you. A PDF's own text is taken as it is; a picture is read by his brain, on this phone. */
private fun read(c: Context, store: PaperStore, s: Sheet, work: PaperWork, ask: Boolean, then: (String) -> Unit) = work.run(if (ask) "Reading it\u2026" else "Finding the words\u2026") {
    val own = if (s.pdf && !ask) withContext(Dispatchers.IO) { Pdfs.text(c, store.file(s), s.index) } else ""
    if (own.length > 8) { then(own); return@run }
    val mind = LocalChat.engine?.takeIf { it.ready(c) }; if (mind == null) { work.said = "This page is a picture. Reading those needs his brain, in his settings"; return@run }
    val f = File.createTempFile("page", ".jpg", c.cacheDir)
    try { withContext(Dispatchers.IO) { val b = store.draw(s, 1280) ?: error("That page couldn't be read"); f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }; b.recycle() }
        val t = if (ask) mind.look(c, f.path, "This is a page someone gave me. In a few short sentences: what is it, what does it want me to do, and by when? Only say what is written on it.", Conversation()) else mind.read(c, f.path)
        if (t.isNullOrBlank()) work.said = "I couldn't make out any words here" else then(t) } finally { f.delete() }
}

/** The untouched photo with its corners on it. */
@Composable private fun rememberWhole(store: PaperStore, s: Sheet): ImageBitmap? { var b by remember(s.id) { mutableStateOf<ImageBitmap?>(null) }; LaunchedEffect(s.id) { b = withContext(Dispatchers.IO) { store.draw(s.copy(quad = Quad.WHOLE, look = Look.Photo, turn = 0, ink = emptyList()), 1500)?.asImageBitmap() } }; return b }

@Composable
internal fun Corners(b: ImageBitmap, q: Quad, onChange: (Quad) -> Unit) { val now by rememberUpdatedState(q); val change by rememberUpdatedState(onChange); val line = MaterialTheme.colorScheme.primary
    Box(Modifier.aspectRatio(b.width.toFloat() / b.height)) { Image(b, "The photo", Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.FillBounds)
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Corners of the page" }.pointerInput(Unit) { awaitEachGesture { val d = awaitFirstDown()
            fun far(s: Spot) = hypot(s.x * size.width - d.position.x, s.y * size.height - d.position.y)
            val i = now.corners.indices.minBy { far(now.corners[it]) }; if (far(now.corners[i]) > 90.dp.toPx()) return@awaitEachGesture; d.consume()
            // The finger stays beside the corner it holds, so you can see it.
            drag(d.id) { ch -> val m = ch.position - ch.previousPosition; val s = now.corners[i]; ch.consume(); change(now.with(i, Spot(s.x + m.x / size.width, s.y + m.y / size.height))) } } }) {
            val p = Path(); q.corners.forEachIndexed { i, s -> if (i == 0) p.moveTo(s.x * size.width, s.y * size.height) else p.lineTo(s.x * size.width, s.y * size.height) }; p.close(); drawPath(p, line.copy(alpha = 0.15f)); drawPath(p, line, style = Line(3.dp.toPx())); q.corners.forEach { s -> val o = Offset(s.x * size.width, s.y * size.height); drawCircle(line, 14.dp.toPx(), o, 0.35f); drawCircle(Color.White, 7.dp.toPx(), o) } } } }

internal fun DrawScope.stroke(s: Stroke) { if (s.points.isEmpty()) return; val p = Path(); s.points.forEachIndexed { i, q -> if (i == 0) p.moveTo(q.x * size.width, q.y * size.height) else p.lineTo(q.x * size.width, q.y * size.height) }; if (s.points.size == 1) p.lineTo(s.points[0].x * size.width + 0.1f, s.points[0].y * size.height); drawPath(p, Color(s.color), style = Line(s.width * size.width, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)) }

@Composable
internal fun DrawPad(ink: List<Stroke>, width: Float, modifier: Modifier, onInk: (List<Stroke>) -> Unit) { val now by rememberUpdatedState(ink); val put by rememberUpdatedState(onInk); var live by remember { mutableStateOf<Stroke?>(null) }
    Canvas(modifier.semantics { contentDescription = "Draw here" }.pointerInput(Unit) { awaitEachGesture { fun at(o: Offset) = Spot((o.x / size.width).coerceIn(0f, 1f), (o.y / size.height).coerceIn(0f, 1f))
        val d = awaitFirstDown(); d.consume(); live = Stroke(listOf(at(d.position)), width, INK)
        drag(d.id) { ch -> ch.consume(); live = live?.let { it.copy(points = it.points + at(ch.position)) } }; live?.let { put(now + it) }; live = null } }) { ink.forEach { stroke(it) }; live?.let { stroke(it) } } }
private const val INK = 0xFF14213D.toInt()

@Composable
private fun SignPad(onClose: () -> Unit, onDone: (List<Stroke>) -> Unit) { var ink by remember { mutableStateOf(emptyList<Stroke>()) }
    AlertDialog(onClose, { Button({ onDone(ink) }, enabled = ink.sumOf { it.points.size } >= 4) { Text("Use it") } }, dismissButton = { TextButton({ if (ink.isEmpty()) onClose() else ink = emptyList() }) { Text(if (ink.isEmpty()) "Cancel" else "Clear") } }, title = { Text("Your signature") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { DrawPad(ink, 0.012f, Modifier.fillMaxWidth().aspectRatio(1 / 0.45f).clip(RoundedCornerShape(14.dp)).background(Color.White)) { ink = it }; Text("It's kept only in this app, on this phone.", fontSize = 13.sp) } }) }

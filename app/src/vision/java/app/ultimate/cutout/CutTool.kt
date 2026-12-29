package app.ultimate.cutout

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.UltimateApp
import app.ultimate.alfie.BrainGet
import app.ultimate.core.LibraryItem
import app.ultimate.core.LocalShellNav
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.LinearProgressIndicator
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.TextButton
import app.ultimate.orb.Fresh
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Touch a thing in a photo to lift it out, or to make it go away. All of it on the phone. */
class CutTool : Tool {
    override val id = "cutout"
    override val title = "Cut out and erase"
    override val tagline = "Touch a thing in a photo to lift it out or make it vanish. No watermark, nothing uploaded"
    override val icon = Icons.Rounded.ContentCut
    override val acceptedMimePrefixes = listOf("image/")
    override val headline = MutableStateFlow("Touch it, lift it")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) { val c = LocalContext.current; val scope = rememberCoroutineScope(); val w = remember { CutWork(c.applicationContext, scope) { MagicCutter(c.applicationContext) } }
        DisposableEffect(w) { onDispose { w.close() } }
        LaunchedEffect(launch) { if (!launch.consumed) { launch.consumed = true; launch.uris.firstOrNull()?.let(w::open) } }
        CutApp(w, onExit) }
}

/** One photo, what is picked in it and the way back. */
@Stable internal class CutWork(private val c: Context, private val scope: CoroutineScope, private val maker: () -> Cutter) {
    var photo by mutableStateOf<Bitmap?>(null); private set
    var veil by mutableStateOf<Veil?>(null)
    /** Counts what was changed in the picture itself, so it is drawn again. */ var turn by mutableIntStateOf(0); private set
    var busy by mutableStateOf<String?>(null); private set; var said by mutableStateOf<String?>(null)
    var piece by mutableStateOf<Bitmap?>(null); private set
    var erased by mutableStateOf(false); private set
    private var cutter: Cutter? = null; private var closed = false
    private sealed interface Was { class Picked(val v: Veil?) : Was; class Looked(val at: Rect, val old: Bitmap, val v: Veil?) : Was }
    private val back = ArrayDeque<Was>(); var steps by mutableIntStateOf(0); private set
    private fun keep(w: Was) { back.addLast(w); while (back.size > 30 || back.sumOf { if (it is Was.Looked) it.old.width.toLong() * it.old.height else 0L } > 40_000_000L && back.size > 1) (back.removeFirst() as? Was.Looked)?.old?.recycle(); steps = back.size }

    private fun run(what: String, work: suspend () -> Unit) { if (busy != null) return; busy = what; said = null
        scope.launch { try { work() } catch (e: CancellationException) { throw e } catch (e: Throwable) { android.util.Log.w("Ultimate", "Cut out: $what", e); said = if (e is OutOfMemoryError) "That was too much for this phone's memory just now." else "That didn't work. Your photo is as it was." } finally { busy = null } } }

    fun open(u: Uri) = run("Opening your photo\u2026") { start(withContext(Dispatchers.IO) { load(c, u) }) }
    fun start(b: Bitmap) { back.clear(); steps = 0; veil = null; piece = null; erased = false; photo = b; turn++ }
    fun leave() { back.clear(); steps = 0; veil = null; piece = null; erased = false; photo = null; said = null }

    fun touch(x: Float, y: Float, add: Boolean) { val b = photo ?: return; val now = veil ?: Veil.over(b.width, b.height)
        run("Looking\u2026") { val found = withContext(Dispatchers.Default + NonCancellable) { val m = cutter ?: maker().also { if (closed) it.close() else cutter = it }; m.at(b, x, y, now.w, now.h).also { if (closed) runCatching { m.close() } } }
            if (found == null) said = "I couldn't tell what that is. Rub over it with your finger instead." else { keep(Was.Picked(veil)); veil = now.with(found, add).takeUnless { it.empty } } } }
    private var rubbing: Veil? = null
    fun rub(x0: Float, y0: Float, x1: Float, y1: Float, thick: Float, add: Boolean, first: Boolean) { val b = photo ?: return; if (busy != null) return
        if (first || rubbing == null) { keep(Was.Picked(veil)); rubbing = veil?.copy() ?: Veil.over(b.width, b.height) }
        val v = rubbing!!; v.rub(x0, y0, x1, y1, thick, add); veil = Veil(v.w, v.h, v.a) }
    fun lifted() { rubbing = null; if (veil?.empty == true) veil = null }
    fun nothing() { if (veil != null) { keep(Was.Picked(veil)); veil = null } }

    fun erase() { val b = photo ?: return; val v = veil ?: return
        run("Making it vanish\u2026") { val did = withContext(Dispatchers.Default + NonCancellable) { val smart = SmartFill.of(c)
                (if (smart == null) null else try { Cuts.erase(b, v, smart) } catch (e: Exception) { null } catch (e: LinkageError) { null } catch (e: OutOfMemoryError) { null }) ?: Cuts.erase(b, v, PatchFill) }
            if (did != null) { keep(Was.Looked(did.first, did.second, v)); veil = null; erased = true; turn++; Fresh.did(c, "cutout") } } }
    fun undo() { if (busy != null) return; when (val w = back.removeLastOrNull()) { is Was.Picked -> veil = w.v; is Was.Looked -> { photo?.let { android.graphics.Canvas(it).drawBitmap(w.old, w.at.left.toFloat(), w.at.top.toFloat(), null) }; veil = w.v; w.old.recycle(); turn++ }; null -> Unit }; steps = back.size; erased = back.any { it is Was.Looked } }

    fun lift(behind: Behind, edge: Boolean, other: Bitmap?) { val b = photo ?: return; val v = veil ?: return; run("Cutting it out\u2026") { piece = withContext(Dispatchers.Default) { Cuts.piece(b, v, behind, edge, other) }; Fresh.did(c, "cutout") } }
    fun put() { piece = null }
    fun onto(u: Uri, edge: Boolean, then: (Bitmap) -> Unit) { val b = photo ?: return; val v = veil ?: return
        run("Opening that photo\u2026") { val p = withContext(Dispatchers.IO) { load(c, u) }; piece = withContext(Dispatchers.Default) { Cuts.piece(b, v, Behind.Photo, edge, p) }; then(p) } }

    fun save(b: Bitmap, clear: Boolean, then: (Uri) -> Unit) = run("Saving\u2026") { then(withContext(Dispatchers.IO) { store(c, b, clear) }) }
    fun close() { closed = true; if (busy == null) runCatching { cutter?.close() }; cutter = null }

    companion object {
        const val SIDE = 4096
        fun load(c: Context, u: Uri): Bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, u)) { d, i, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.isMutableRequired = true
            val s = min(1f, SIDE.toFloat() / max(i.size.width, i.size.height)); if (s < 1) d.setTargetSize(max(1, (i.size.width * s).roundToInt()), max(1, (i.size.height * s).roundToInt())) }
            .let { if (it.config == Bitmap.Config.ARGB_8888 && it.isMutable) it else it.copy(Bitmap.Config.ARGB_8888, true) }
        fun store(c: Context, b: Bitmap, clear: Boolean, name: String = if (clear) "Cutout" else "Photo"): Uri { val r = c.contentResolver
            val v = ContentValues().apply { put(MediaStore.Images.Media.DISPLAY_NAME, "$name ${System.currentTimeMillis()}.${if (clear) "png" else "jpg"}"); put(MediaStore.Images.Media.MIME_TYPE, if (clear) "image/png" else "image/jpeg"); put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Ultimate"); put(MediaStore.Images.Media.IS_PENDING, 1) }
            val u = r.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v) ?: error("no storage")
            try { r.openOutputStream(u)!!.use { check(b.compress(if (clear) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 95, it)) }; r.update(u, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null) } catch (e: Exception) { r.delete(u, null, null); throw e }
            return u }
    }
}

@Composable
internal fun CutApp(w: CutWork, onExit: () -> Unit) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(w::open) }; val choose = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    when { w.photo == null -> CutHome(w, choose, onExit); w.piece != null -> PiecePage(w); else -> CutPage(w) }
}

@Composable private fun Top(title: String, onBack: () -> Unit, end: @Composable RowScope.() -> Unit = {}) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { val ink = MaterialTheme.colorScheme.onBackground
    IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = ink) }; Text(title, Modifier.weight(1f), color = ink, style = MaterialTheme.typography.titleLarge, maxLines = 1); end() }
@Composable private fun Says(w: CutWork) { (w.said ?: w.busy)?.let { Text(it, color = MaterialTheme.colorScheme.onBackground, fontSize = 15.sp) }; if (w.busy != null) LinearProgressIndicator(Modifier.fillMaxWidth()) }

@Composable
private fun CutHome(w: CutWork, choose: () -> Unit, onExit: () -> Unit) { BackHandler(onBack = onExit); val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp)) { Top("Cut out and erase", onExit)
        Column(Modifier.weight(1f).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Touch a person or a thing in a photo. Lift it out as a sticker, put something else behind it, or make it vanish.\n\nYour photo stays as it is: you save a copy. Nothing leaves this phone.", color = dim, fontSize = 16.sp)
            Says(w); if (SmartFill.CAN) SmartRow() }
        Button(choose, Modifier.fillMaxWidth().padding(vertical = 12.dp), enabled = w.busy == null) { Icon(Icons.Rounded.AddPhotoAlternate, null); Spacer(Modifier.width(8.dp)); Text("Choose a photo") } } }

/** The better eraser, which comes separately because of its size. */
@Composable
internal fun SmartRow() { val c = LocalContext.current; val dim = MaterialTheme.colorScheme.onSurfaceVariant; val ink = MaterialTheme.colorScheme.onBackground; val scope = rememberCoroutineScope()
    var here by remember { mutableStateOf(EraserFile.ready(c)) }; var part by remember { mutableStateOf<Float?>(null) }; var said by remember { mutableStateOf(EraserFile.cant(c)) }; var going by remember { mutableIntStateOf(0) }
    LaunchedEffect(going) { if (here) return@LaunchedEffect
        while (true) { when (val a = BrainGet.at(c, EraserFile)) {
            is BrainGet.At.Going -> { part = a.part; said = if (a.waits) "Waiting for Wi-Fi" else null }
            is BrainGet.At.Broke -> { BrainGet.stop(c, EraserFile); part = null; said = a.why; return@LaunchedEffect }
            BrainGet.At.None -> { part = null; return@LaunchedEffect }
            BrainGet.At.Here -> { part = 1f; if (EraserFile.check(c)) { BrainGet.done(c, EraserFile); here = true } else { BrainGet.stop(c, EraserFile); EraserFile.forget(c); said = "The file didn't arrive whole. Try again." }; part = null; return@LaunchedEffect } }
            delay(700) } }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Text("Smart eraser", color = ink, fontSize = 16.sp)
        Text(if (here) "On. It imagines what was behind a thing, on this phone." else "Erasing works right away. This makes it a lot better with busy backgrounds: a 92 MB download, once, and then it works without internet.", color = dim, fontSize = 14.sp)
        said?.let { Text(it, color = ink, fontSize = 14.sp) }
        val p = part; when { here -> TextButton({ EraserFile.forget(c); here = false }) { Text("Remove it") }
            p != null -> { LinearProgressIndicator({ p }, Modifier.fillMaxWidth()); TextButton({ BrainGet.stop(c, EraserFile); part = null; going++ }) { Text("Stop") } }
            EraserFile.cant(c) == null -> OutlinedButton({ if (EraserFile.room(c)) { said = null; BrainGet.start(c, false, EraserFile); scope.launch { going++ } } else said = "There isn't enough space on the phone." }) { Text("Get it over Wi-Fi") } } } }

private val Glow = Color(0xFF35E0C2)

/** Where the picture lies inside a space, before anyone zooms. */
private fun fit(space: Size, w: Int, h: Int): Pair<Offset, Float> { val s = min(space.width / w, space.height / h); return Offset((space.width - w * s) / 2, (space.height - h * s) / 2) to s }

@Composable
private fun CutPage(w: CutWork) {
    val b = w.photo ?: return; val c = LocalContext.current; val dim = MaterialTheme.colorScheme.onSurfaceVariant; val ink = MaterialTheme.colorScheme.onBackground
    var add by remember { mutableStateOf(true) }; var zoom by remember(b) { mutableFloatStateOf(1f) }; var pan by remember(b) { mutableStateOf(Offset.Zero) }; var saved by remember { mutableStateOf<Uri?>(null) }
    var sure by remember { mutableStateOf(false) }; val leave = { if (w.steps > 0 && saved == null && !sure) sure = true else w.leave() }
    BackHandler(onBack = leave); LaunchedEffect(w.turn) { saved = null; sure = false }
    val picture = remember(b, w.turn) { b.asImageBitmap() }; val v = w.veil; val tint = remember(v) { v?.bitmap(android.graphics.Color.rgb(53, 224, 194))?.asImageBitmap() }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp)) {
        Top("Touch what you want", leave) { IconButton({ w.undo(); saved = null }, enabled = w.steps > 0 && w.busy == null) { Icon(Icons.AutoMirrored.Rounded.Undo, "Undo", tint = if (w.steps > 0) ink else dim.copy(alpha = 0.4f)) } }
        Canvas(Modifier.weight(1f).fillMaxWidth().clipToBounds().semantics { contentDescription = "Your photo. Touch a thing to pick it, or rub over it. Two fingers move and enlarge it" }.pointerInput(b) {
            awaitEachGesture { val (o, s) = fit(Size(size.width.toFloat(), size.height.toFloat()), b.width, b.height); val mid = Offset(size.width / 2f, size.height / 2f)
                fun at(p: Offset): Offset { val q = (p - mid - pan) / zoom + mid - o; return Offset(q.x / (b.width * s), q.y / (b.height * s)) }
                fun inside(p: Offset) = p.x in 0f..1f && p.y in 0f..1f
                val d = awaitFirstDown(); val start = d.position; var last = start; var rubbed = false; var two = false
                while (true) { val e = awaitPointerEvent(); val on = e.changes.filter { it.pressed }
                    if (on.isEmpty()) break
                    if (on.size > 1 && !rubbed) { two = true; val by = e.calculateZoom(); val z = (zoom * by).coerceIn(1f, 8f); val mark = e.calculateCentroid() - mid; pan = (pan - mark) * (z / zoom) + mark + e.calculatePan(); zoom = z
                        val mx = size.width * (z - 1) / 2; val my = size.height * (z - 1) / 2; pan = Offset(pan.x.coerceIn(-mx, mx), pan.y.coerceIn(-my, my)); e.changes.forEach { it.consume() }
                    } else if (!two) { val p = on.first().position; if (rubbed || (p - start).getDistance() > viewConfiguration.touchSlop) { val a = at(last); val z = at(p); w.rub(a.x, a.y, z.x, z.y, 14.dp.toPx() / zoom / (b.width * s), add, !rubbed); rubbed = true; last = p; on.first().consume() } } }
                if (rubbed) w.lifted() else if (!two) at(start).let { if (inside(it)) w.touch(it.x, it.y, add) } }
        }) { val (o, s) = fit(size, b.width, b.height); val mid = center; val tl = (o - mid) * zoom + mid + pan; val to = IntOffset(tl.x.roundToInt(), tl.y.roundToInt()); val by = IntSize((b.width * s * zoom).roundToInt(), (b.height * s * zoom).roundToInt())
            drawImage(picture, dstOffset = to, dstSize = by); tint?.let { drawImage(it, dstOffset = to, dstSize = by, alpha = 0.55f) } }
        Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when { sure -> { Text("Leave without saving a copy?", color = ink, fontSize = 15.sp); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ sure = false }) { Text("Stay") }; OutlinedButton({ w.leave() }) { Text("Leave") } } }
                w.busy != null || w.said != null -> Says(w)
                saved != null -> Text("Saved in Pictures, Ultimate. Your original is untouched.", color = ink, fontSize = 15.sp)
                else -> Text(if (v == null) "Touch it, or rub over it. Two fingers to get closer." else if (add) "Touch more to add it, or rub over what is missing." else "Touch or rub what shouldn't be in it.", color = dim, fontSize = 14.sp) }
            if (v != null) { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(add, { add = true }, { Text("Add") }); FilterChip(!add, { add = false }, { Text("Take away") }); FilterChip(false, { w.nothing(); add = true }, { Text("Start over") }) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ w.lift(Behind.Nothing, false, null) }, Modifier.weight(1f), enabled = w.busy == null) { Icon(Icons.Rounded.ContentCut, null); Spacer(Modifier.width(8.dp)); Text("Cut out") }
                    Button({ add = true; w.erase() }, Modifier.weight(1f), enabled = w.busy == null) { Icon(Icons.Rounded.AutoFixHigh, null); Spacer(Modifier.width(8.dp)); Text("Erase") } }
            } else if (w.erased) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ w.save(b, false) { saved = it } }, Modifier.weight(1f), enabled = w.busy == null && saved == null) { Icon(Icons.Rounded.Save, null); Spacer(Modifier.width(8.dp)); Text("Save a copy") }
                OutlinedButton({ val u = saved; if (u != null) share(c, u, "image/jpeg") else w.save(b, false) { saved = it; share(c, it, "image/jpeg") } }, Modifier.weight(1f), enabled = w.busy == null) { Icon(Icons.Rounded.Share, null); Spacer(Modifier.width(8.dp)); Text("Share") } }
        }
    }
}

private fun share(c: Context, u: Uri, mime: String) { c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).also { it.clipData = ClipData.newRawUri("", u) }, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

private fun DrawScope.squares() { val s = 12.dp.toPx(); var y = 0; while (y * s < size.height) { var x = 0; while (x * s < size.width) { drawRect(if ((x + y) % 2 == 0) Color(0xFFDADDE2) else Color(0xFFF4F5F7), Offset(x * s, y * s), Size(min(s, size.width - x * s), min(s, size.height - y * s))); x++ }; y++ } }

@Composable
private fun PiecePage(w: CutWork) {
    val piece = w.piece ?: return; val c = LocalContext.current; val nav = LocalShellNav.current; val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    var behind by remember { mutableStateOf(Behind.Nothing) }; var edge by remember { mutableStateOf(false) }; var other by remember { mutableStateOf<Bitmap?>(null) }; var saved by remember { mutableStateOf<Uri?>(null) }
    BackHandler { w.put() }; fun again(b: Behind = behind, e: Boolean = edge, o: Bitmap? = other) { behind = b; edge = e; other = o; saved = null; w.lift(b, e, o) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) w.onto(u, edge) { p -> behind = Behind.Photo; other = p; saved = null } }
    val clear = behind == Behind.Nothing; val mime = if (clear) "image/png" else "image/jpeg"; val shown = remember(piece) { piece.asImageBitmap() }
    val films = remember { runCatching { (c.applicationContext as UltimateApp).studioManager }.getOrNull() }; val film = films?.project?.collectAsState()?.value; val studio = nav?.tools?.firstOrNull { it.id == "studio" }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp)) { Top("Cut out", { w.put() })
        Canvas(Modifier.weight(1f).fillMaxWidth().semantics { contentDescription = "What you cut out" }) { val (o, s) = fit(size, piece.width, piece.height); val by = Size(piece.width * s, piece.height * s)
            if (clear) drawContext.canvas.let { val t = drawContext.transform; it.save(); t.translate(o.x, o.y); t.clipRect(0f, 0f, by.width, by.height); squares(); it.restore() }
            drawImage(shown, dstOffset = IntOffset(o.x.roundToInt(), o.y.roundToInt()), dstSize = IntSize(by.width.roundToInt(), by.height.roundToInt())) }
        Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Says(w)
            if (saved != null && w.busy == null) Text("Saved in Pictures, Ultimate.", color = ink, fontSize = 15.sp)
            Text("Behind it", color = dim, fontSize = 14.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Behind.entries.forEach { b -> FilterChip(behind == b, { if (b == Behind.Photo) pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) else again(b) }, { Text(b.label) }) } }
            Row { FilterChip(edge, { again(e = !edge) }, { Text("White edge, like a sticker") }) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ w.save(piece, clear) { saved = it } }, Modifier.weight(1f), enabled = w.busy == null && saved == null) { Icon(Icons.Rounded.Save, null); Spacer(Modifier.width(8.dp)); Text("Save") }
                OutlinedButton({ val u = saved; if (u != null) share(c, u, mime) else w.save(piece, clear) { saved = it; share(c, it, mime) } }, Modifier.weight(1f), enabled = w.busy == null) { Icon(Icons.Rounded.Share, null); Spacer(Modifier.width(8.dp)); Text("Share") } }
            // Only when there is a film to put it on.
            if (films != null && studio != null && film?.clips?.isNotEmpty() == true) OutlinedButton({ if (films.addPicture(piece, 0) != null) nav.send(studio, emptyList()) }, Modifier.fillMaxWidth(), enabled = w.busy == null) { Icon(Icons.Rounded.Movie, null); Spacer(Modifier.width(8.dp)); Text("Put it on ${film.name}", maxLines = 1) }
        } }
}

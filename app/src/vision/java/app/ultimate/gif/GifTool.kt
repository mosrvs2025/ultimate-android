package app.ultimate.gif

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.AnimatedImageDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.GifBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.LinearProgressIndicator
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.Slider
import app.ultimate.core.orSay
import app.ultimate.orb.Fresh
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Turns a bit of video into a GIF, and puts big white words on GIFs and pictures. Nobody's name in the corner. */
class GifTool : Tool {
    override val id = "gif"
    override val title = "GIFs and memes"
    override val tagline = "Turn a bit of video into a GIF, or put words on a picture. No watermark"
    override val icon = Icons.Rounded.GifBox
    override val acceptedMimePrefixes = listOf("video/", "image/")
    override val headline = MutableStateFlow("A few seconds, over and over")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) { val c = LocalContext.current; LaunchedEffect(launch) { if (!launch.consumed) { launch.consumed = true; launch.uris.firstOrNull()?.let { GifWork.open(c, it) } } }; GifApp(onExit) }
}

/** The words and where they go. */
object Words { private val face by lazy { Typeface.create("sans-serif-condensed", Typeface.BOLD) }
    private fun lines(t: String, p: Paint, wide: Float): List<String> = t.trim().split("\n").flatMap { l -> val out = ArrayList<String>(); var now = ""; for (w in l.split(" ")) { val more = if (now.isEmpty()) w else "$now $w"; if (now.isNotEmpty() && p.measureText(more) > wide) { out += now; now = w } else now = more }; out + now }
    /** Big white letters with a black edge, above and below, as large as fits. */
    fun draw(b: Bitmap, top: String, low: String) { if (top.isBlank() && low.isBlank()) return; val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textAlign = Paint.Align.CENTER; strokeJoin = Paint.Join.ROUND }; val wide = b.width * 0.94f
        for ((t, up) in listOf(top to true, low to false)) { if (t.isBlank()) continue; var size = min(b.width, b.height) * 0.16f; var l: List<String>; do { p.textSize = size; l = lines(t, p, wide); if (l.size * size * 1.1f <= b.height * 0.38f && l.all { p.measureText(it) <= wide }) break; size *= 0.92f } while (size > 7f)
            val step = size * 1.08f; var y = if (up) size * 1.02f else b.height - size * 0.28f - step * (l.size - 1); for (s in l) { p.style = Paint.Style.STROKE; p.strokeWidth = size * 0.16f; p.color = 0xFF000000.toInt(); c.drawText(s, b.width / 2f, y, p); p.style = Paint.Style.FILL; p.color = 0xFFFFFFFF.toInt(); c.drawText(s, b.width / 2f, y, p); y += step } } }
}

/** What is open and what is being made. It goes on when you look at something else. */
internal object GifWork { private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default); private var job: Job? = null
    sealed interface What { class Film(val uri: Uri, val ms: Long, val w: Int, val h: Int) : What; class Still(val b: Bitmap) : What }
    var what by mutableStateOf<What?>(null); var said by mutableStateOf<String?>(null); var making by mutableStateOf<Float?>(null); var made by mutableStateOf<File?>(null); var opening by mutableStateOf(false)
    fun open(c: Context, u: Uri) { val app = c.applicationContext; close(); opening = true; job = scope.launch { try { val type = app.contentResolver.getType(u).orEmpty()
                what = if (type.startsWith("image/")) What.Still(still(app, u)) else MediaMetadataRetriever().let { r -> try { r.setDataSource(app, u); fun n(k: Int) = r.extractMetadata(k)?.toLongOrNull() ?: 0
                    val turned = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0L; val w = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt(); val h = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt(); if (w == 0 || h == 0) throw IOException(); What.Film(u, n(MediaMetadataRetriever.METADATA_KEY_DURATION), if (turned) h else w, if (turned) w else h) } finally { r.release() } }
            } catch (e: CancellationException) { throw e } catch (_: Throwable) { said = "I couldn't open that." } finally { opening = false } } }
    private fun still(c: Context, u: Uri) = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, u)) { d, i, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.isMutableRequired = true; val (w, h) = Cut.size(i.size.width, i.size.height, 2400); d.setTargetSize(w, h) }
    fun close() { job?.cancel(); what = null; said = null; making = null; made = null; opening = false }
    fun stop() { job?.cancel(); making = null }

    /** One picture of the film, no larger than [side], with nothing on it. */
    fun frame(r: MediaMetadataRetriever, f: What.Film, ms: Long, side: Int, square: Boolean): Bitmap? { val (w, h) = Cut.size(f.w, f.h, if (square) side * max(f.w, f.h) / min(f.w, f.h) else side); val raw = r.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST, w, h) ?: return null
        val b = if (square) min(raw.width, raw.height).let { s -> Bitmap.createBitmap(raw, (raw.width - s) / 2, (raw.height - s) / 2, s, s) } else raw; return if (b.isMutable && b.config == Bitmap.Config.ARGB_8888) b else b.copy(Bitmap.Config.ARGB_8888, true) }

    fun make(c: Context, cut: Cut, side: Int, square: Boolean, top: String, low: String) { val f = what as? What.Film ?: return; val app = c.applicationContext; making = 0f; said = null
        job = scope.launch { val r = MediaMetadataRetriever(); val out = File(app.cacheDir, "exports").apply { mkdirs() }.resolve("ultimate.gif"); try { r.setDataSource(app, f.uri); write(out, cut, { ms -> frame(r, f, ms, side, square)?.also { Words.draw(it, top, low) } }) { p -> making = p; isActive }; withContext(Dispatchers.Main) { if (isActive) { made = out; Fresh.did(app, "gif") } } }
            catch (e: CancellationException) { throw e } catch (e: OutOfMemoryError) { said = "The phone ran out of memory. Make it smaller or shorter." } catch (_: Throwable) { said = "That didn't work with this video." } finally { runCatching { r.release() }; making = null } } }
    /** Twice through the film: once to choose the colours, once to write. Going back uses the pictures from the way there. They wait in a file, because a phone has more room there than in memory. */
    fun write(out: File, cut: Cut, at: (Long) -> Bitmap?, on: (Float) -> Boolean) { val all = cut.moments; val kinds = all.distinct(); var w = 0; var h = 0; val maker = Palette.Maker(); val keep = HashMap<Long, Int>(); var last = -1; val wait = File(out.path + ".tmp"); try { java.io.RandomAccessFile(wait, "rw").use { raf -> raf.setLength(0); lateinit var buf: java.nio.ByteBuffer; lateinit var px: IntArray
        kinds.forEachIndexed { i, ms -> if (!on(0.8f * i / kinds.size)) throw CancellationException(); val b = at(ms); if (b != null) { if (w == 0) { w = b.width; h = b.height; buf = java.nio.ByteBuffer.allocate(w * h * 4); px = IntArray(w * h) }; val x = if (b.width == w && b.height == h) b else Bitmap.createScaledBitmap(b, w, h, true); x.getPixels(px, 0, w, 0, 0, w, h); maker.seen(px); buf.asIntBuffer().put(px); raf.write(buf.array()); last++ }; if (last >= 0) keep[ms] = last }
        if (keep.isEmpty()) throw IOException("no pictures"); val shown = all.mapNotNull { keep[it] }
        GifWriter(out.outputStream().buffered(1 shl 16), w, h, maker.make()).use { g -> shown.forEachIndexed { i, k -> if (!on(0.8f + 0.2f * i / shown.size)) throw CancellationException(); raf.seek(k.toLong() * w * h * 4); raf.readFully(buf.array()); buf.asIntBuffer().get(px); g.add(px, cut.stay(i)) } } } } finally { wait.delete() } }

    fun store(c: Context, name: String, mime: String, write: (java.io.OutputStream) -> Unit): Uri { val r = c.contentResolver; val u = r.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentValues().apply { put(MediaStore.Images.Media.DISPLAY_NAME, name); put(MediaStore.Images.Media.MIME_TYPE, mime); put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Ultimate"); put(MediaStore.Images.Media.IS_PENDING, 1) }) ?: throw IOException("The phone wouldn't make a file")
        try { (r.openOutputStream(u) ?: throw IOException("The phone wouldn't open the file")).use(write); r.update(u, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null) } catch (e: Throwable) { r.delete(u, null, null); throw e }; return u }
}

internal fun share(c: Context, f: File, mime: String) { val u = FileProvider.getUriForFile(c, "${c.packageName}.files", f); c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).also { it.clipData = ClipData.newRawUri("", u) }, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
internal fun size(n: Long) = if (n < 1_000_000) "${n / 1000} KB" else "%.1f MB".format(n / 1e6)

@Composable
internal fun GifApp(onExit: () -> Unit) { val c = LocalContext.current; val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant; val what = GifWork.what; val made = GifWork.made
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let { u -> GifWork.open(c, u) } }
    fun back() { if (made != null) GifWork.made = null else if (what != null || GifWork.opening) GifWork.close() else onExit() }; BackHandler { back() }
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(horizontal = 16.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { IconButton(::back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = ink) }; Text(if (made != null) "Your GIF" else "GIFs and memes", color = ink, style = MaterialTheme.typography.titleLarge) }
        when { made != null -> MadePage(made); what is GifWork.What.Film -> FilmPage(what); what is GifWork.What.Still -> StillPage(what.b)
            else -> { Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { Text("Pick a few seconds of a video and they become a GIF. Or put words on a picture. Nothing is added in the corner, and nothing leaves your phone.", color = dim, fontSize = 16.sp); GifWork.said?.let { Text(it, color = ink, fontSize = 16.sp) } }
                Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Button({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }, Modifier.fillMaxWidth(), enabled = !GifWork.opening) { Text("Pick a video") }; OutlinedButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth(), enabled = !GifWork.opening) { Text("Pick a picture") } } } } } }

@Composable
private fun WordFields(top: String, low: String, on: (String, String) -> Unit) { val k = KeyboardOptions(capitalization = KeyboardCapitalization.Characters)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedTextField(top, { on(it.take(120), low) }, Modifier.weight(1f), label = { Text("Words on top") }, maxLines = 2, keyboardOptions = k, shape = RoundedCornerShape(16.dp)); OutlinedTextField(low, { on(top, it.take(120)) }, Modifier.weight(1f), label = { Text("Words below") }, maxLines = 2, keyboardOptions = k, shape = RoundedCornerShape(16.dp)) } }

@Composable
private fun ColumnScope.FilmPage(f: GifWork.What.Film) { val c = LocalContext.current; val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    var from by remember(f) { mutableLongStateOf(0L) }; var len by remember(f) { mutableLongStateOf(min(3_000L, f.ms)) }; var speed by remember { mutableFloatStateOf(1f) }; var back by remember { mutableStateOf(false) }; var square by remember { mutableStateOf(false) }; var side by remember { mutableIntStateOf(480) }; var top by remember { mutableStateOf("") }; var low by remember { mutableStateOf("") }
    val frames = remember(f) { mutableStateListOf<Bitmap>() }; var i by remember { mutableIntStateOf(0) }
    // Eight quick looks at the part that is chosen, played over and over while you decide.
    LaunchedEffect(f, from, len, square) { delay(250); withContext(Dispatchers.IO) { val r = MediaMetadataRetriever(); try { r.setDataSource(c, f.uri); val got = ArrayList<Bitmap>(); for (k in 0 until 8) { if (!isActive) return@withContext; GifWork.frame(r, f, from + len * k / 8, 420, square)?.let { got += it }; if (k == 0) withContext(Dispatchers.Main) { frames.clear(); frames += got } }; withContext(Dispatchers.Main) { frames.clear(); frames += got } } catch (e: CancellationException) { throw e } catch (_: Exception) { } finally { runCatching { r.release() } } } }
    LaunchedEffect(len, speed) { while (true) { delay((len / 8 / speed).toLong().coerceAtLeast(60)); i++ } }
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().height(280.dp), Alignment.Center) { val n = frames.size; if (n > 0) { val k = if (back && n > 2) (i % (2 * n - 2)).let { if (it < n) it else 2 * n - 2 - it } else i % n; val b = remember(frames[k], top, low) { frames[k].copy(Bitmap.Config.ARGB_8888, true).also { Words.draw(it, top, low) } }; Image(b.asImageBitmap(), "A quick look. The GIF is smoother", Modifier.fillMaxHeight().clip(RoundedCornerShape(20.dp))) } }
        Text("Starts at ${sec(from)}", color = ink, fontSize = 14.sp); Row(verticalAlignment = Alignment.CenterVertically) { OutlinedButton({ from = (from - 100).coerceAtLeast(0) }, Modifier.semantics { contentDescription = "A little earlier" }) { Text("−") }; Slider(from.toFloat(), { from = it.toLong() }, Modifier.weight(1f).padding(horizontal = 6.dp).semantics { contentDescription = "Start" }, valueRange = 0f..max(1f, (f.ms - len).toFloat())); OutlinedButton({ from = (from + 100).coerceAtMost(max(0, f.ms - len)) }, Modifier.semantics { contentDescription = "A little later" }) { Text("+") } }
        Text("Lasts ${sec(len)}", color = ink, fontSize = 14.sp); Slider(len.toFloat(), { len = it.toLong(); from = from.coerceAtMost(max(0, f.ms - len)) }, Modifier.semantics { contentDescription = "Length" }, valueRange = min(300f, f.ms.toFloat() - 1).coerceAtLeast(0f)..min(Cut.LONGEST, f.ms).toFloat().coerceAtLeast(1f))
        WordFields(top, low) { a, b -> top = a; low = b }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(back, { back = !back }, { Text("There and back") }); FilterChip(square, { square = !square }, { Text("Square") }); Cut.SPEEDS.forEach { s -> FilterChip(speed == s, { speed = s }, { Text(if (s == 1f) "Normal speed" else "${if (s % 1f == 0f) "${s.toInt()}" else "$s"}×") }) } }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(320 to "Small", 480 to "Medium", 640 to "Large").forEach { (s, n) -> FilterChip(side == s, { side = s }, { Text(n) }) } }; GifWork.said?.let { Text(it, color = ink, fontSize = 14.sp) }; if (len / speed > 15_000) Text("That's long for a GIF, so it gets fewer pictures a second.", color = dim, fontSize = 13.sp) }
    val m = GifWork.making; if (m != null) Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) { LinearProgressIndicator({ m }, Modifier.weight(1f)); Spacer(Modifier.width(12.dp)); OutlinedButton({ GifWork.stop() }) { Text("Stop") } }
    else Button({ GifWork.make(c, Cut(from, len, speed, back), side, square, top, low) }, Modifier.fillMaxWidth().padding(vertical = 12.dp)) { Text("Make the GIF") } }

private fun sec(ms: Long) = if (ms < 60_000) "%.1f s".format(ms / 1000f) else "%d:%04.1f".format(ms / 60_000, ms % 60_000 / 1000f)

@Composable
private fun ColumnScope.MadePage(f: File) { val c = LocalContext.current; val scope = rememberCoroutineScope(); val dim = MaterialTheme.colorScheme.onSurfaceVariant; var saved by remember(f) { mutableStateOf(false) }; val pic = remember(f) { runCatching { ImageDecoder.decodeDrawable(ImageDecoder.createSource(f)) }.getOrNull() }
    Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { AndroidView({ ImageView(it).apply { adjustViewBounds = true; contentDescription = "Your GIF, playing"; setImageDrawable(pic); (pic as? AnimatedImageDrawable)?.start() } }, Modifier.fillMaxWidth()) }
    Text("${size(f.length())}. This is exactly what you save." + if (f.length() > 15_000_000) " Some chats only take small ones: make it shorter or smaller." else "", color = dim, fontSize = 14.sp)
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ scope.launch { runCatching { withContext(Dispatchers.IO) { GifWork.store(c, "GIF ${System.currentTimeMillis()}.gif", "image/gif") { o -> f.inputStream().use { it.copyTo(o) } } }; saved = true }.orSay(c) } }, Modifier.weight(1f), enabled = !saved) { Text(if (saved) "Saved" else "Save") }; OutlinedButton({ runCatching { share(c, f, "image/gif") }.orSay(c) }, Modifier.weight(1f)) { Text("Share") } } }

@Composable
internal fun ColumnScope.StillPage(b: Bitmap, a: String = "", z: String = "") { val c = LocalContext.current; val scope = rememberCoroutineScope(); var top by remember(b) { mutableStateOf(a) }; var low by remember(b) { mutableStateOf(z) }; var saved by remember(top, low) { mutableStateOf(false) }
    val shown = remember(b, top, low) { val (w, h) = Cut.size(b.width, b.height, 1000); Bitmap.createScaledBitmap(b, w, h, true).let { if (it === b || !it.isMutable) it.copy(Bitmap.Config.ARGB_8888, true) else it }.also { Words.draw(it, top, low) } }; fun whole() = b.copy(Bitmap.Config.ARGB_8888, true).also { Words.draw(it, top, low) }
    Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp), Alignment.Center) { Image(shown.asImageBitmap(), "Your picture with the words", Modifier.clip(RoundedCornerShape(20.dp))) }; WordFields(top, low) { x, y -> top = x; low = y }
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { val on = top.isNotBlank() || low.isNotBlank()
        Button({ scope.launch { runCatching { withContext(Dispatchers.IO) { GifWork.store(c, "Meme ${System.currentTimeMillis()}.jpg", "image/jpeg") { check(whole().compress(Bitmap.CompressFormat.JPEG, 93, it)) } }; saved = true; Fresh.did(c, "gif") }.orSay(c) } }, Modifier.weight(1f), enabled = on && !saved) { Text(if (saved) "Saved" else "Save") }
        OutlinedButton({ scope.launch { runCatching { share(c, withContext(Dispatchers.IO) { File(c.cacheDir, "exports").apply { mkdirs() }.resolve("meme.jpg").also { f -> f.outputStream().use { check(whole().compress(Bitmap.CompressFormat.JPEG, 93, it)) } } }, "image/jpeg"); Fresh.did(c, "gif") }.orSay(c) } }, Modifier.weight(1f), enabled = on) { Text("Share") } } }

package app.ultimate.fix

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.LibraryItem
import app.ultimate.core.LocalShellNav
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.LinearProgressIndicator
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.orSay
import app.ultimate.cutout.CutWork
import app.ultimate.orb.Fresh
import app.ultimate.paper.Look
import app.ultimate.paper.PaperStore
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Makes a small, blurry or faded picture larger and clearer, on this phone. The original stays as it is. */
class FixTool : Tool {
    override val id = "photofix"
    override val title = "Old photo fixer"
    override val tagline = "Make small, blurry and faded pictures large and clear again. The original stays"
    override val icon = Icons.Rounded.AutoFixHigh
    override val acceptedMimePrefixes = listOf("image/")
    override val headline = MutableStateFlow("Give an old picture its sparkle back")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) { val c = LocalContext.current; LaunchedEffect(launch) { if (!launch.consumed) { launch.consumed = true; launch.uris.firstOrNull()?.let { FixWork.open(c, it) } } }; FixApp(onExit) }
}

/** What to do to a picture. */
internal data class Wish(val sharp: Boolean = true, val colors: Boolean = false, val straight: Boolean = false)

/** The picture that is open. It goes on being fixed when you look at something else. */
internal object FixWork { private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default); private var job: Job? = null
    var from by mutableStateOf<Bitmap?>(null); /** What the fixed one is compared with: the original, or its straightened print. */ var before by mutableStateOf<Bitmap?>(null); var done by mutableStateOf<Bitmap?>(null); var part by mutableStateOf<Float?>(null); var said by mutableStateOf<String?>(null); var saved by mutableStateOf<Uri?>(null)
    fun open(c: Context, u: Uri) { close(); val app = c.applicationContext; job = scope.launch { try { val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(app.contentResolver, u)) { d, i, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; val s = 2600f / max(i.size.width, i.size.height); if (s < 1) d.setTargetSize(max(1, (i.size.width * s).toInt()), max(1, (i.size.height * s).toInt())) }; withContext(Dispatchers.Main) { from = b; before = b } } catch (e: CancellationException) { throw e } catch (_: Throwable) { said = "I couldn't open that picture." } } }
    fun close() { job?.cancel(); from = null; before = null; done = null; part = null; said = null; saved = null }
    fun stop() { job?.cancel(); part = null }
    fun go(c: Context, w: Wish, lens: () -> Lens = { EsrganLens(c.applicationContext) }) { val b = from ?: return; val app = c.applicationContext; part = 0f; said = null; saved = null
        job = scope.launch { try { var x = b; var note: String? = null
                if (w.straight) { val q = PaperStore.find(b); if (q == null) note = "I couldn't find the edges of a print, so I left the shape alone." else x = PaperStore.flatten(b, q, Look.Photo, 2600) }; val seen = x
                if (w.sharp) { val s = Sharpen.IN.toFloat() / max(x.width, x.height); val small = if (s < 1) Bitmap.createScaledBitmap(x, max(1, (x.width * s).toInt()), max(1, (x.height * s).toInt()), true) else x; x = lens().use { l -> Sharpen.up(small, l) { p -> part = p * 0.95f; isActive } } ?: throw CancellationException() }
                if (w.colors) x = Faded.fix(if (x === b || x === seen) x.copy(Bitmap.Config.ARGB_8888, true) else x)
                withContext(Dispatchers.Main) { if (isActive) { before = seen; done = x; said = note; Fresh.did(app, "photofix") } }
            } catch (e: CancellationException) { throw e } catch (_: OutOfMemoryError) { said = "The phone ran out of memory. Close some apps and try again." } catch (_: Throwable) { said = "That didn't work with this picture." } finally { part = null } } }
}

@Composable
internal fun FixApp(onExit: () -> Unit) { val c = LocalContext.current; val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant; val scope = rememberCoroutineScope(); val nav = LocalShellNav.current; val from = FixWork.from; val done = FixWork.done; val part = FixWork.part; var wish by remember { mutableStateOf(Wish()) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let { u -> FixWork.open(c, u) } }
    fun back() { if (done != null) { FixWork.done = null; FixWork.before = from; FixWork.said = null } else if (from != null) FixWork.close() else onExit() }; BackHandler { back() }
    fun save(then: (Uri) -> Unit) { val b = FixWork.done ?: return; scope.launch { runCatching { val u = FixWork.saved ?: withContext(Dispatchers.IO) { CutWork.store(c, b, false, "Fixed photo") }; FixWork.saved = u; then(u) }.orSay(c) } }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { IconButton(::back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = ink) }; Text("Old photo fixer", color = ink, style = MaterialTheme.typography.titleLarge) }
        if (from == null) { Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { Text("For pictures that are small, blurry, blocky or faded, and for prints you photographed.", color = dim, fontSize = 16.sp); Text("It fills in detail that fits, not detail it can know. In a small face that can look a little different from the person.", color = dim, fontSize = 14.sp); FixWork.said?.let { Text(it, color = ink, fontSize = 16.sp) } }
            Button({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth().padding(vertical = 12.dp)) { Text("Pick a picture") }
        } else { val b = FixWork.before ?: from; Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp), Alignment.Center) { Compare(b, done) }
            FixWork.said?.let { Text(it, color = ink, fontSize = 14.sp) }
            if (done != null) { Text("${done.width} × ${done.height}, before it was ${b.width} × ${b.height}. Drag across to compare.", color = dim, fontSize = 14.sp)
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ save {} }, Modifier.weight(1f), enabled = FixWork.saved == null) { Text(if (FixWork.saved == null) "Save a copy" else "Saved") }
                    val cut = nav?.tools?.firstOrNull { it.id == "cutout" }; if (cut != null) OutlinedButton({ save { u -> nav.send(cut, listOf(u)) } }, Modifier.weight(1f)) { Text("Erase scratches") } }
            } else if (part != null) Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) { LinearProgressIndicator({ part }, Modifier.weight(1f)); Spacer(Modifier.width(12.dp)); OutlinedButton({ FixWork.stop() }) { Text("Stop") } }
            else { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(wish.sharp, { wish = wish.copy(sharp = !wish.sharp) }, { Text("Larger and clearer") }); FilterChip(wish.colors, { wish = wish.copy(colors = !wish.colors) }, { Text("Faded colors") }); FilterChip(wish.straight, { wish = wish.copy(straight = !wish.straight) }, { Text("Photo of a print") }) }
                Button({ FixWork.go(c, wish) }, Modifier.fillMaxWidth().padding(vertical = 12.dp), enabled = wish != Wish(false)) { Text("Fix it") } } } } }

/** Before on the left of the line, after on the right. Drag the line. */
@Composable
internal fun Compare(before: Bitmap, after: Bitmap?, start: Float = 0.5f) { var x by remember(after) { mutableFloatStateOf(start) }; val a = remember(before) { before.asImageBitmap() }; val z = remember(after) { after?.asImageBitmap() }; val shape = (after ?: before).let { it.width.toFloat() / it.height }
    Canvas(Modifier.aspectRatio(shape, matchHeightConstraintsFirst = shape < 0.7f).clip(RoundedCornerShape(20.dp)).semantics { contentDescription = if (after == null) "Your picture" else "Before on the left, after on the right" }.pointerInput(after) { if (after != null) awaitEachGesture { val d = awaitFirstDown(); x = (d.position.x / size.width).coerceIn(0f, 1f); drag(d.id) { x = (it.position.x / size.width).coerceIn(0f, 1f); it.consume() } } }) {
        val to = IntSize(size.width.toInt(), size.height.toInt()); drawImage(a, dstOffset = IntOffset.Zero, dstSize = to, filterQuality = FilterQuality.Medium)
        if (z != null) { val at = size.width * x; clipRect(left = at) { drawImage(z, dstOffset = IntOffset.Zero, dstSize = to, filterQuality = FilterQuality.Medium) }; drawLine(Color.Black.copy(alpha = 0.35f), Offset(at, 0f), Offset(at, size.height), 5.dp.toPx()); drawLine(Color.White, Offset(at, 0f), Offset(at, size.height), 2.dp.toPx()); drawCircle(Color.Black.copy(alpha = 0.35f), 15.dp.toPx(), Offset(at, size.height / 2)); drawCircle(Color.White, 13.dp.toPx(), Offset(at, size.height / 2)) } } }

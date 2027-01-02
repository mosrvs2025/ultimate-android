package app.ultimate.retouch

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Compare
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.LinearProgressIndicator
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.Slider
import app.ultimate.cutout.SmartRow
import app.ultimate.cutout.SmartFill
import app.ultimate.cutout.Veil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow

/** The photo editor: enhance, filters, light and color, touch-ups, erasing, backgrounds, crop. No face or body reshaping. */
class PhotoEditTool : Tool {
    override val id = "retouch"
    override val title = "Photo editor"
    override val tagline = "Enhance, filters, touch-ups and erasing. No watermark, no limits, nothing uploaded"
    override val icon = Icons.Rounded.AutoAwesome
    override val acceptedMimePrefixes = listOf("image/")
    override val headline = MutableStateFlow("Make it look good")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit

    @Composable
    override fun Screen(onExit: () -> Unit, launch: ToolLaunch) {
        val c = LocalContext.current; val scope = rememberCoroutineScope()
        val w = remember { EditWork(c.applicationContext, scope) }
        LaunchedEffect(launch) { launch.uris.firstOrNull()?.let(w::open) }
        EditApp(w, onExit)
    }
}

private enum class Tab(val label: String) { Filters("Filters"), Light("Adjust"), Touch("Touch up"), Magic("Magic"), Crop("Crop") }
private enum class Tapping { Nothing, Blemish, Erase, Subject }

private val LIPS = listOf("None" to 0, "Rose" to 0xC2546A, "Red" to 0xB0203A, "Berry" to 0x8A2552, "Coral" to 0xE0664F, "Nude" to 0xB07060)
private val DIALS: List<Triple<String, (Look) -> Float, (Look, Float) -> Look>> = listOf(
    Triple("Light", { it.light }, { l, v -> l.copy(light = v) }), Triple("Contrast", { it.contrast }, { l, v -> l.copy(contrast = v) }),
    Triple("Highlights", { it.highlights }, { l, v -> l.copy(highlights = v) }), Triple("Shadows", { it.shadows }, { l, v -> l.copy(shadows = v) }),
    Triple("Color", { it.color }, { l, v -> l.copy(color = v) }), Triple("Warmth", { it.warmth }, { l, v -> l.copy(warmth = v) }),
    Triple("Tint", { it.tint }, { l, v -> l.copy(tint = v) }), Triple("Fade", { it.fade }, { l, v -> l.copy(fade = v) }),
    Triple("Sharpen", { it.sharp }, { l, v -> l.copy(sharp = v) }), Triple("Vignette", { it.vignette }, { l, v -> l.copy(vignette = v) }),
    Triple("Grain", { it.grain }, { l, v -> l.copy(grain = v) }), Triple("Black & white", { it.mono }, { l, v -> l.copy(mono = v) }),
)
private val ONE_WAY = setOf("Fade", "Grain", "Black & white")

@Composable
private fun EditApp(w: EditWork, onExit: () -> Unit) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(w::open) }
    var walk by remember { mutableStateOf(false) }; var wantsWalk by remember { mutableStateOf(false) }
    val choose = { then: Boolean -> wantsWalk = then; pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    val photo = w.shown ?: w.base
    // Chosen from "Walk into a photo": go straight in once it is open.
    LaunchedEffect(w.base, wantsWalk) { if (wantsWalk && w.base != null) { walk = true; wantsWalk = false } }
    when {
        walk && photo != null -> WalkIn.Screen(photo) { walk = false }
        w.base == null -> Home(w, { choose(false) }, { choose(true) }, onExit)
        else -> Editor(w) { walk = true }
    }
}

@Composable
private fun Home(w: EditWork, choose: () -> Unit, walk: () -> Unit, onExit: () -> Unit) {
    BackHandler(onBack = onExit); val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = ink) }; Text("Photo editor", color = ink, style = MaterialTheme.typography.titleLarge) }
        Column(Modifier.weight(1f).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Enhance in one tap, try a look, soften skin, fix a spot, make something vanish or blur the background.\n\nYour photo stays as it is: you save a copy. Nothing leaves this phone.", color = dim, fontSize = 16.sp)
            (w.said ?: w.busy)?.let { Text(it, color = ink) }
        }
        if (WalkIn.CAN) OutlinedButton(walk, Modifier.fillMaxWidth(), enabled = w.busy == null) { Text("Walk into a photo") }
        Button(choose, Modifier.fillMaxWidth().padding(vertical = 12.dp), enabled = w.busy == null) { Icon(Icons.Rounded.AddPhotoAlternate, null); Spacer(Modifier.width(8.dp)); Text("Choose a photo") }
    }
}

@Composable
private fun Chips(content: @Composable RowScope.() -> Unit) = Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), content = content)

/** A slider that counts as one step for Undo, however long it is dragged. */
@Composable
private fun Dial(w: EditWork, label: String, value: Float, from: Float, set: (Float) -> Unit) {
    var held by remember { mutableStateOf(false) }
    Column {
        Text("$label  ${(value * 100).roundToInt()}", color = MaterialTheme.colorScheme.onBackground, fontSize = 13.sp)
        Slider(value, { if (!held) { held = true; w.mark() }; set(it) }, Modifier.semantics { contentDescription = label }, valueRange = from..1f, onValueChangeFinished = { held = false })
    }
}

@Composable
private fun Editor(w: EditWork, walk: () -> Unit) {
    val c = LocalContext.current; val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    var tab by remember { mutableStateOf(Tab.Filters) }; var tapping by remember { mutableStateOf(Tapping.Nothing) }
    var dial by remember { mutableIntStateOf(0) }; var before by remember { mutableStateOf(false) }; var sure by remember { mutableStateOf(false) }
    val s = w.now
    val leave = { if (w.steps > 0 && w.saved == null && !sure) sure = true else { sure = false; w.close() } }
    BackHandler(onBack = leave)
    val many = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(100)) { if (it.isNotEmpty()) w.batch(it) }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(leave) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = ink) }
            Spacer(Modifier.weight(1f))
            IconButton({ w.undo() }, enabled = w.steps > 0 && w.busy == null) { Icon(Icons.AutoMirrored.Rounded.Undo, "Undo", tint = if (w.steps > 0) ink else dim.copy(alpha = 0.4f)) }
            IconButton({ before = !before }) { Icon(Icons.Rounded.Compare, if (before) "Showing the original. Tap for your edit" else "Show the original", tint = if (before) MaterialTheme.colorScheme.primary else ink) }
            IconButton({ w.save { u -> share(c, u) } }, enabled = w.busy == null) { Icon(Icons.Rounded.Share, "Share", tint = ink) }
            IconButton({ w.save() }, enabled = w.busy == null && w.saved == null) { Icon(Icons.Rounded.Save, "Save a copy", tint = if (w.saved == null) ink else dim.copy(alpha = 0.4f)) }
        }
        Picture(w, before, tapping, Modifier.weight(1f).fillMaxWidth())
        Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (sure) { Text("Leave without saving a copy?", color = ink); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ sure = false }) { Text("Stay") }; OutlinedButton({ sure = false; w.close() }) { Text("Leave") } } }
            if (w.busy != null) { Text(w.busy.orEmpty(), color = ink, fontSize = 14.sp); LinearProgressIndicator(Modifier.fillMaxWidth()) }
            else w.said?.let { Text(it, color = ink, fontSize = 14.sp) }
            if (w.saved != null) Text("Saved in Pictures, Ultimate. Your original is untouched.", color = ink, fontSize = 14.sp)
            if (before) Text("This is your photo before the sliders and looks.", color = dim, fontSize = 13.sp)
            when (tab) {
                Tab.Filters -> {
                    Chips {
                        Button({ w.enhance() }, enabled = w.busy == null) { Icon(Icons.Rounded.AutoAwesome, null); Spacer(Modifier.width(6.dp)); Text("Enhance") }
                        FilterChip(s.filter == null, { w.change(s.copy(filter = null)) }, { Text("None") })
                        for ((name, _) in w.filters) FilterChip(s.filter == name, { w.change(s.copy(filter = name, strength = 1f)) }, { Text(name) })
                    }
                    if (s.filter != null) Dial(w, "Strength", s.strength, 0f) { w.set(w.now.copy(strength = it)) }
                    Chips {
                        OutlinedButton({ w.keepLook() }) { Text("Save as my look") }
                        if (w.mine.any { it.first == s.filter }) OutlinedButton({ w.forget(s.filter.orEmpty()) }) { Text("Delete this look") }
                        OutlinedButton({ many.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = w.busy == null) { Text("Apply to more photos") }
                    }
                }
                Tab.Light -> {
                    Chips { DIALS.forEachIndexed { i, d -> FilterChip(dial == i, { dial = i }, { Text(if (d.second(s.adjust) != 0f) "${d.first} •" else d.first) }) } }
                    val (label, get, put) = DIALS[dial]
                    key(label) { Dial(w, label, get(s.adjust), if (label in ONE_WAY) 0f else -1f) { w.set(w.now.copy(adjust = put(w.now.adjust, it))) } }
                    OutlinedButton({ w.change(s.copy(adjust = Look())) }, enabled = !s.adjust.plain) { Text("Reset adjustments") }
                }
                Tab.Touch -> {
                    Dial(w, "Smooth skin", s.smooth, 0f) { w.set(w.now.copy(smooth = it)) }
                    Dial(w, "Blush", s.blush, 0f) { w.set(w.now.copy(blush = it)) }
                    Chips {
                        Text("Lips", color = dim, modifier = Modifier.align(Alignment.CenterVertically))
                        for ((name, tone) in LIPS) FilterChip(s.lip == tone, { if (tone == 0) w.change(s.copy(lip = 0)) else w.needFace { w.change(w.now.copy(lip = tone)) } }, { Text(name) })
                    }
                    Chips { FilterChip(tapping == Tapping.Blemish, { tapping = if (tapping == Tapping.Blemish) Tapping.Nothing else Tapping.Blemish }, { Text("Fix a spot") }) }
                    if (tapping == Tapping.Blemish) Text("Tap a blemish or a speck on the photo.", color = dim, fontSize = 13.sp)
                    LaunchedEffect(s.smooth > 0f || s.blush > 0f) { if (s.smooth > 0f || s.blush > 0f) w.needFace { } }
                }
                Tab.Magic -> {
                    Chips {
                        if (WalkIn.CAN) Button(walk, enabled = w.busy == null) { Text("Walk into it") }
                        FilterChip(tapping == Tapping.Erase, { tapping = if (tapping == Tapping.Erase) Tapping.Nothing else Tapping.Erase; w.rubbed = null }, { Text("Erase something") })
                        FilterChip(tapping == Tapping.Subject, { tapping = if (tapping == Tapping.Subject) Tapping.Nothing else Tapping.Subject }, { Text("Change background") })
                    }
                    if (tapping == Tapping.Erase) {
                        Text("Rub over what should go, then tap Erase.", color = dim, fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ w.erase() }, enabled = w.rubbed != null && w.busy == null) { Text("Erase") }; OutlinedButton({ w.rubbed = null }, enabled = w.rubbed != null) { Text("Start over") } }
                        if (SmartFill.CAN) SmartRow()
                    }
                    if (tapping == Tapping.Subject) {
                        Text(if (s.subject == null) "Tap the person or thing to keep." else "Tap again to add more of it.", color = dim, fontSize = 13.sp)
                        if (s.subject != null) Chips { for (b in Back.values()) FilterChip(s.back == b, { w.change(s.copy(back = b)) }, { Text(b.label) }) }
                    }
                }
                Tab.Crop -> Chips {
                    for ((name, a, d) in listOf(Triple("Square", 1, 1), Triple("4:5", 4, 5), Triple("3:4", 3, 4), Triple("Story 9:16", 9, 16), Triple("16:9", 16, 9))) OutlinedButton({ w.crop(a, d) }, enabled = w.busy == null) { Text(name) }
                    OutlinedButton({ w.turn() }, enabled = w.busy == null) { Text("Turn") }
                    OutlinedButton({ w.flip() }, enabled = w.busy == null) { Text("Mirror") }
                }
            }
            Chips { for (t in Tab.values()) FilterChip(tab == t, { tab = t; tapping = Tapping.Nothing; w.rubbed = null; w.said = null }, { Text(t.label) }) }
        }
    }
}

/** The photo, with taps and rubbing turned into places on it (0..1 across and down). */
@Composable
private fun Picture(w: EditWork, before: Boolean, tapping: Tapping, modifier: Modifier) {
    val base = w.base ?: return
    val shown = if (before) base else w.shown ?: base
    val picture = remember(shown) { shown.asImageBitmap() }
    val rub = w.rubbed
    val tint = remember(rub) { rub?.bitmap(android.graphics.Color.rgb(53, 224, 194))?.asImageBitmap() }
    val now by rememberUpdatedState(tapping)
    Canvas(modifier.clipToBounds().semantics { contentDescription = "Your photo" }.pointerInput(base) {
        awaitEachGesture {
            val s = min(size.width.toFloat() / base.width, size.height.toFloat() / base.height)
            val o = Offset((size.width - base.width * s) / 2, (size.height - base.height * s) / 2)
            fun at(p: Offset) = Offset((p.x - o.x) / (base.width * s), (p.y - o.y) / (base.height * s))
            val down = awaitFirstDown(); var last = at(down.position)
            val veil = if (now == Tapping.Erase) w.rubbed?.copy() ?: Veil.over(base.width, base.height) else null
            fun paint(a: Offset, b: Offset) { veil?.let { it.rub(a.x, a.y, b.x, b.y, 14.dp.toPx() / (base.width * s), true); w.rubbed = Veil(it.w, it.h, it.a) } }
            paint(last, last)
            var moved = false
            while (true) {
                val e = awaitPointerEvent(); val p = e.changes.firstOrNull { it.pressed } ?: break
                if ((p.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                if (veil != null) { val next = at(p.position); paint(last, next); last = next; p.consume() }
            }
            val spot = at(down.position)
            if (!moved && spot.x in 0f..1f && spot.y in 0f..1f) when (now) {
                Tapping.Blemish -> w.blemish(spot.x, spot.y, 10.dp.toPx() / (base.width * s))
                Tapping.Subject -> w.pickSubject(spot.x, spot.y)
                else -> Unit
            }
        }
    }) {
        val s = min(size.width / shown.width, size.height / shown.height)
        val to = IntOffset(((size.width - shown.width * s) / 2).roundToInt(), ((size.height - shown.height * s) / 2).roundToInt())
        val by = IntSize((shown.width * s).roundToInt(), (shown.height * s).roundToInt())
        drawImage(picture, dstOffset = to, dstSize = by)
        tint?.let { drawImage(it, dstOffset = to, dstSize = by, alpha = 0.55f) }
    }
}

private fun share(c: Context, u: Uri) {
    c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

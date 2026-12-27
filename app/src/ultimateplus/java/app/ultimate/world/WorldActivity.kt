package app.ultimate.world

import android.content.Intent
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.core.copyText
import app.ultimate.fusion.MapCamera
import app.ultimate.fusion.WebMercator
import app.ultimate.identities.RadioKind
import app.ultimate.movement.TileStore
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** All your places on one map: when you're there, what's around them, and one file of it for an AI. */
class WorldActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge(); val app = application as UltimateApp
        setContent { UltimateTheme { WorldHome(app) { finish() } } }
    }
}

/** The places as the map needs them, from what Places already keeps. */
internal fun worldPlaces(app: UltimateApp): List<WorldPlace> {
    val s = app.identitiesManager.state.value
    return s.details.values.map { b ->
        val p = s.places.firstOrNull { it.id == b.place } ?: s.places.firstOrNull { it.label == b.label }
        WorldPlace(b.label, b.spot?.lat, b.spot?.lon, b.spot?.within, b.firstMs, b.lastMs, b.scans, p?.hourHistogram?.toList().orEmpty().map { it.toInt() }, b.regulars.map { PlaceThing(it.kind.label, it.name, it.dbm, it.seen.toFloat() / b.scans.coerceAtLeast(1)) })
    }.sortedByDescending { it.looks }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorldHome(app: UltimateApp, onExit: () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val s by app.identitiesManager.state.collectAsState()
    val places = remember(s.details, s.places) { worldPlaces(app) }
    val store = remember { WorldStore(c) }; var kept by remember { mutableStateOf<List<Hearing>>(emptyList()) }
    val walk = remember { WorldWalk(c, app.identitiesManager.scanner) }; val live by walk.live.collectAsState(); var walking by remember { mutableStateOf(false) }
    val tiles = remember { TileStore.get(c) }; val arrived by tiles.arrived.collectAsState(); var allowed by remember { mutableStateOf(tiles.allowed) }; var sharing by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { walking = true }
    LaunchedEffect(Unit) { kept = withContext(Dispatchers.IO) { store.load() } }
    fun done() { walking = false; val all = WorldMath.thin(kept + live.heard); kept = all; scope.launch(Dispatchers.IO) { runCatching { store.save(all) } } }
    if (walking) LaunchedEffect(Unit) { walk.walk() }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { if (walking) done() }
    BackHandler(walking) { done() }
    val pins = remember(kept, walking, live.heard.size / 20) { WorldMath.pins(if (walking) kept + live.heard else kept) }
    WorldPage(places, pins, walking, live.step, live.stuck, allowed, { t -> arrived; tiles.get(t) }, onTiles = { tiles.allowed = it; allowed = it },
        onWalk = { if (walking) done() else app.identitiesManager.scanner.needed().let { n -> if (n.isEmpty()) walking = true else ask.launch(n.toTypedArray()) } }, onShare = { sharing = true }, onExit)
    if (sharing) ModalBottomSheet({ sharing = false }) { SharePage(places, pins, { copyText(c, "My places", it) }) { t -> c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), "Share with")) } }
}

private fun ink(kind: String) = when (kind) { RadioKind.Wifi.label -> Color(0xFF3DDCD0); RadioKind.Bluetooth.label -> Color(0xFF9D8CFF); else -> Color(0xFFFFC857) }
private val Glass = Color(0xE6101824)

/** How much of the time at [hour] was spent at a place, 0 to 1 against its busiest hour. */
internal fun lit(p: WorldPlace, hour: Int): Float { val most = p.hours.maxOrNull() ?: 0; return if (most == 0 || p.hours.size != 24) 0f else p.hours[hour].toFloat() / most }
/** A name on the map; the lower [rank] gets its place first. */
internal class Name(val text: String, val at: Offset, val rank: Int, val alpha: Int)

/** Where each name goes so none covers another: under its dot, else over it, else beside it, else not at all. */
internal fun spread(names: List<Name>, wide: (String) -> Float, tall: Float, gap: Float, taken: List<Rect> = emptyList()): List<Pair<Name, Rect>> {
    val used = ArrayList(taken); val out = ArrayList<Pair<Name, Rect>>(); val h = tall * 1.3f
    for (q in names.sortedBy { it.rank }) { val w = wide(q.text); val x = q.at.x; val y = q.at.y
        val spot = listOf(Rect(x - w / 2, y + gap, x + w / 2, y + gap + h), Rect(x - w / 2, y - gap - h, x + w / 2, y - gap), Rect(x + gap, y - h / 2, x + gap + w, y + h / 2), Rect(x - gap - w, y - h / 2, x - gap, y + h / 2)).firstOrNull { r -> used.none { it.overlaps(r) } } ?: continue
        used += spot; out += q to spot }
    return out
}

/** The night behind the map when no streets are shown. The stars slide a little as you move over it, the near ones more. */
private fun DrawScope.night(e: Double, n: Double, scale: Double) {
    drawRect(Brush.radialGradient(listOf(Color(0xFF12303A), Color.Transparent), Offset(size.width * 0.15f, size.height * 0.12f), size.width * 0.9f)); drawRect(Brush.radialGradient(listOf(Color(0xFF241C48), Color.Transparent), Offset(size.width * 0.95f, size.height * 0.5f), size.width * 0.9f))
    val r = kotlin.random.Random(7); repeat(90) { val deep = 0.02f + 0.06f * r.nextFloat(); val x = (r.nextFloat() * size.width - (e * scale * deep).toFloat()).mod(size.width); val y = (r.nextFloat() * size.height + (n * scale * deep).toFloat()).mod(size.height); drawCircle(Color.White.copy(alpha = 0.12f + 0.45f * r.nextFloat()), (0.5f + deep * 14f).dp.toPx() * 0.8f, Offset(x, y)) }
}
internal fun clockHour(h: Int) = when { h == 0 -> "12 am"; h < 12 -> "$h am"; h == 12 -> "noon"; else -> "${h - 12} pm" }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorldPage(places: List<WorldPlace>, pins: List<Pin>, walking: Boolean, you: Step?, stuck: String?, streets: Boolean?, tile: (WebMercator.Tile) -> android.graphics.Bitmap?, onTiles: (Boolean) -> Unit, onWalk: () -> Unit, onShare: () -> Unit, onExit: () -> Unit) {
    val placed = remember(places) { places.filter { it.lat != null && it.lon != null } }
    val anchor = remember(placed.firstOrNull()?.name, pins.isEmpty(), you == null) { placed.firstOrNull()?.let { it.lat!! to it.lon!! } ?: pins.firstOrNull()?.let { it.lat to it.lon } ?: you?.let { it.lat to it.lon } }
    fun local(lat: Double, lon: Double) = WebMercator.toLocal(lat, lon, anchor!!.first, anchor.second)
    var room by remember { mutableStateOf(Size.Zero) }; var hour by remember { mutableStateOf<Int?>(null) }; var picked by remember { mutableStateOf<WorldPlace?>(null) }
    var e by remember { mutableStateOf(0.0) }; var n by remember { mutableStateOf(0.0) }; var scale by remember { mutableStateOf(0.0) }
    val scope = rememberCoroutineScope(); val fly = remember { Animatable(1f) }
    /** Glides there: out a little first when it is far, so you see how the two places lie. */
    fun go(toE: Double, toN: Double, toScale: Double) { val e0 = e; val n0 = n; val s0 = scale.coerceAtLeast(1e-6); val far = hypot(toE - e0, toN - n0); val out = min(1.0, (min(s0, toScale) * far / max(1f, room.width * 0.6f)).let { if (it > 1) 1 / it else 1.0 })
        scope.launch { fly.snapTo(0f); fly.animateTo(1f, spring(1f, 60f)) { val f = value.toDouble(); e = e0 + (toE - e0) * f; n = n0 + (toN - n0) * f; scale = Math.exp(Math.log(s0) * (1 - f) + Math.log(toScale) * f + Math.log(out) * 4 * f * (1 - f)) } } }
    fun all(): Triple<Double, Double, Double>? { if (anchor == null || room.width <= 0) return null
        val pts = placed.map { local(it.lat!!, it.lon!!) }.ifEmpty { pins.map { local(it.lat, it.lon) } }.ifEmpty { listOfNotNull(you?.let { local(it.lat, it.lon) }) }.ifEmpty { return null }
        val w = pts.minOf { it[0] }; val x = pts.maxOf { it[0] }; val s = pts.minOf { it[1] }; val t = pts.maxOf { it[1] }
        return Triple((w + x) / 2, (s + t) / 2, min(room.width / max(160.0, (x - w) * 1.5), room.height * 0.55 / max(160.0, (t - s) * 1.5))) }
    LaunchedEffect(anchor, room, placed.size) { if (scale <= 0) all()?.let { e = it.first; n = it.second; scale = it.third } }
    // While you walk, the map stays with you.
    // It comes in close once; after that the zoom is yours.
    var close by remember(walking) { mutableStateOf(false) }
    LaunchedEffect(walking, you, room.width > 0) { if (walking && you != null && anchor != null && room.width > 0) { val p = local(you.lat, you.lon); go(p[0], p[1], if (close) scale else max(scale, room.width / 60.0)); close = true } }
    BackHandler(picked != null && !walking) { picked = null; all()?.let { go(it.first, it.second, it.third) } }

    Box(Modifier.fillMaxSize().background(Color(0xFF080B10)).onSizeChanged { room = Size(it.width.toFloat(), it.height.toFloat()) }) {
        val density = androidx.compose.ui.platform.LocalDensity.current; val label = remember(density) { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textSize = with(density) { 13.sp.toPx() }; textAlign = Paint.Align.CENTER; setShadowLayer(6f, 0f, 1f, 0xFF000000.toInt()) } }
        val picture = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
        fun cam() = MapCamera(e, n, scale.coerceAtLeast(1e-6))
        val cx = room.width / 2; val cy = room.height * 0.40f; val depth = room.height * 1.6
        if (streets != true) Canvas(Modifier.fillMaxSize()) { night(e, n, scale) }
        if (anchor != null) Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Map of ${placed.size} places" }
            .pointerInput(Unit) { detectTransformGestures { _, pan, zoom, _ -> if (scale > 0) { scale = (scale * zoom).coerceIn(0.0005, 60.0); e -= pan.x / scale; n += pan.y / scale } } }
            .pointerInput(placed) { detectTapGestures(onDoubleTap = { picked = null; all()?.let { go(it.first, it.second, it.third) } }) { at ->
                val near = placed.minByOrNull { p -> val l = local(p.lat!!, p.lon!!); val s = MapCamera(e, n, scale).project(l[0], l[1], 0.0, size.width / 2f, size.height * 0.40f, size.height * 1.6)!!; hypot(s[0] - at.x, s[1] - at.y) } ?: return@detectTapGestures
                val l = local(near.lat!!, near.lon!!); val s = MapCamera(e, n, scale).project(l[0], l[1], 0.0, size.width / 2f, size.height * 0.40f, size.height * 1.6)!!
                if (hypot(s[0] - at.x, s[1] - at.y) < 48.dp.toPx()) { picked = near; go(l[0], l[1], 3.0) } } }) {
            if (scale <= 0) return@Canvas
            val m = cam()
            fun at(lat: Double, lon: Double): Offset? = local(lat, lon).let { l -> m.project(l[0], l[1], 0.0, cx, cy, depth)?.let { Offset(it[0], it[1]) } }
            if (streets == true) { val w = e - cx / scale; val x = e + cx / scale; val s = n - (size.height - cy) / scale; val t = n + cy / scale; val mx = Matrix(); val to = FloatArray(8)
                drawIntoCanvas { k -> for (g in WebMercator.tilesFor(w, s, x, t, anchor.first, anchor.second, WebMercator.zoomFor(scale, anchor.first), cap = 64)) { val b = tile(g) ?: continue
                    WebMercator.corners(g, anchor.first, anchor.second).forEachIndexed { i, q -> val o = m.project(q[0], q[1], 0.0, cx, cy, depth)!!; to[i * 2] = o[0]; to[i * 2 + 1] = o[1] }
                    val z = b.width.toFloat(); mx.setPolyToPoly(floatArrayOf(0f, 0f, z, 0f, z, z, 0f, z), 0, to, 0, 4); k.nativeCanvas.drawBitmap(b, mx, picture) } } }
            val names = ArrayList<Name>()
            // Signals: only near enough to tell apart. The circle is how far off each may be.
            if (scale > 0.6) pins.forEach { p -> val o = at(p.lat, p.lon) ?: return@forEach; if (o.x !in -200f..size.width + 200 || o.y !in -200f..size.height + 200) return@forEach
                val c = ink(p.kind); drawCircle(c.copy(alpha = 0.06f), (p.within * scale).toFloat(), o); drawCircle(c.copy(alpha = 0.28f), (p.within * scale).toFloat(), o, style = Stroke(1f)); drawCircle(c, (if (p.yours) 6.dp else 4.dp).toPx(), o)
                if (scale > 2.5 && (p.yours || p.best > -62) && p.name.isNotBlank()) names += Name(p.name.take(22), o, if (p.yours) 1 else 2, 255) }
            placed.forEach { p -> val o = at(p.lat!!, p.lon!!) ?: return@forEach; val on = hour?.let { lit(p, it) } ?: 0.6f; val r = max(26.dp.toPx() * (0.7f + 0.8f * on), ((p.within ?: 0) * scale).toFloat().coerceAtMost(size.width))
                val c = if (p === picked) Color.White else Color(0xFF7DF3E6); drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.12f + 0.5f * on), Color.Transparent), o, r), r, o); drawCircle(c.copy(alpha = 0.35f + 0.65f * on), 6.dp.toPx(), o)
                names += Name(p.name, o, if (walking) 3 else 0, (110 + 145 * on).toInt().coerceAtMost(255)) }
            if (walking && you != null) at(you.lat, you.lon)?.let { drawCircle(Color.White.copy(alpha = 0.12f), (you.within * scale).toFloat(), it); drawCircle(Color.White, 8.dp.toPx(), it) }
            val taken = ArrayList<Rect>(); if (walking && you != null) at(you.lat, you.lon)?.let { taken += Rect(it, 10.dp.toPx()) }
            drawIntoCanvas { k -> for (q in spread(names, { label.measureText(it) }, 13.sp.toPx(), 12.dp.toPx(), taken)) { label.alpha = q.first.alpha; k.nativeCanvas.drawText(q.first.text, q.second.center.x, q.second.bottom - 3.dp.toPx(), label) } }; label.alpha = 255
        }
        Row(Modifier.fillMaxWidth().systemBarsPadding().padding(12.dp), Arrangement.SpaceBetween) {
            IconButton(onExit, Modifier.background(Glass, CircleShape)) { Icon(Icons.Rounded.Close, "Close", tint = Color.White) }
            if (streets == true) Text("© OpenStreetMap contributors", color = Color(0x99B8C4D6), fontSize = 9.sp)
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Glass).navigationBarsPadding().padding(20.dp), Arrangement.spacedBy(10.dp)) {
            val p = picked; val dim = MaterialTheme.colorScheme.onSurfaceVariant; val text = MaterialTheme.colorScheme.onSurface
            when {
                walking -> { Text("Walk around slowly", color = text, style = MaterialTheme.typography.titleLarge)
                    Text(stuck ?: if (you == null) "Finding where you are…" else if (you.within > 35) "Not sharp enough yet: within ${you.within} m. Outside or near a window helps." else "${pins.size} things so far, you're within ${you.within} m. Wi-Fi updates every half minute.", color = dim); Button(onWalk, Modifier.fillMaxWidth()) { Text("Done") } }
                anchor == null -> { Text("Your places will show up here", color = text, style = MaterialTheme.typography.titleLarge); Text("Turn on Places so your phone learns where you go, or map where you are now.", color = dim); Button(onWalk, Modifier.fillMaxWidth()) { Text("Map this place") } }
                streets == null -> { Text("Show streets?", color = text, style = MaterialTheme.typography.titleLarge); Text("Map pictures come from OpenStreetMap over the internet, so their server sees which areas you look at. They're kept on the phone afterwards.", color = dim)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ onTiles(true) }) { Text("Show streets") }; TextButton({ onTiles(false) }) { Text("No thanks") } } }
                p != null -> { Text(p.name, color = text, style = MaterialTheme.typography.titleLarge); Text(WorldExport.usual(p.hours)?.let { "Usually here: $it" } ?: "Not seen here often enough to know your hours yet", color = dim)
                    Column(Modifier.heightIn(max = 170.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) { p.things.groupBy { it.kind }.forEach { (kind, l) -> Text("$kind · ${l.size}", color = ink(kind), style = MaterialTheme.typography.labelLarge); Text(l.sortedByDescending { it.dbm }.take(12).joinToString(", ") { it.name }, color = text, style = MaterialTheme.typography.bodyMedium) } }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button(onWalk) { Text("Map this place") }; TextButton({ picked = null; all()?.let { go(it.first, it.second, it.third) } }) { Text("All places") } } }
                else -> { val h = hour; val there = h?.let { x -> placed.maxByOrNull { lit(it, x) }?.takeIf { lit(it, x) > 0.2f } }
                    Text(if (h == null) "Your world" else "${clockHour(h)} · ${there?.name ?: "nowhere known"}", color = text, style = MaterialTheme.typography.titleLarge)
                    Slider((h ?: 12).toFloat(), { hour = it.toInt().coerceIn(0, 23) }, valueRange = 0f..23f, modifier = Modifier.semantics { contentDescription = "Hour of the day" })
                    Text(if (h == null) "Slide through your day and see where you usually are" else "Brighter means you're there more at this hour", color = dim, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button(onShare, Modifier.weight(1f)) { Text("Give it to an AI") }; OutlinedButton(onWalk, Modifier.weight(1f)) { Text("Map this place") } } }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SharePage(places: List<WorldPlace>, pins: List<Pin>, onCopy: (String) -> Unit, onShare: (String) -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp), Arrangement.spacedBy(10.dp)) {
    var c by remember { mutableStateOf(WorldChoice()) }; val t = remember(c, places, pins) { WorldExport.markdown(places, pins, c, System.currentTimeMillis()) }
    Text("Your places, for your AI", style = MaterialTheme.typography.titleLarge); Text("It goes nowhere unless you share it. Read it first.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(c.wifi, { c = c.copy(wifi = !c.wifi) }, { Text("Wi-Fi") }); FilterChip(c.bluetooth, { c = c.copy(bluetooth = !c.bluetooth) }, { Text("Bluetooth") }); FilterChip(c.times, { c = c.copy(times = !c.times) }, { Text("When I'm there") }); FilterChip(c.exact, { c = c.copy(exact = !c.exact) }, { Text("Exact locations") })
    }
    if (c.exact) Text("Anyone who gets this file can see where you live.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    Text(t, Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).verticalScroll(rememberScrollState()).padding(14.dp), style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Button({ onShare(t) }, Modifier.weight(1f)) { Text("Share") }; OutlinedButton({ onCopy(t) }, Modifier.weight(1f)) { Text("Copy") } }
}

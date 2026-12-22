package app.ultimate.drive

import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sqrt

private val Panel = Color(0xFF141A22)
private val Soft = Color(0xFFA9B3C1)
private val Teal = Color(0xFF39D0C3)
private val Violet = Color(0xFFC4A6FF)
private val Amber = Color(0xFFFFB300)

/** Every Wi-Fi network heard on a drive: where on the route, and which. */
@Composable
internal fun WifiPage(trip: Trip, onBack: () -> Unit) {
    val c = LocalContext.current
    var all by remember { mutableStateOf<List<WifiSpot>?>(null) }
    var before by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    LaunchedEffect(trip.startMs) { withContext(Dispatchers.IO) { WifiLog.read(c, trip.startMs) to WifiLog.before(c, trip.startMs) }.let { (a, b) -> before = b; all = a } }
    var filter by remember { mutableStateOf(WifiFilter.All) }
    var query by remember { mutableStateOf("") }
    /** A name tapped in the list, or a dot tapped on the map. */
    var name by remember { mutableStateOf<String?>(null) }
    var dot by remember { mutableStateOf<List<WifiSpot>?>(null) }
    val list = all.orEmpty()
    val pool = remember(list, filter, before) { WifiMath.filter(list, filter, before) }
    val names = remember(pool, query, dot) { WifiMath.names(dot ?: pool, query) }
    val clock = remember { DateFormat.getTimeFormat(c) }
    fun map(s: WifiSpot) {
        val at = String.format(Locale.US, "%.5f,%.5f", s.lat, s.lon)
        runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$at?q=$at(${Uri.encode(s.name.ifBlank { "Hidden network" })})"))) }.onFailure { Toast.makeText(c, "No map app on this phone", Toast.LENGTH_SHORT).show() }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onBack).semantics { contentDescription = "Back" }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.ArrowBack, null, tint = Color.White) }
            Column(Modifier.padding(start = 8.dp)) {
                Text(if (all == null) "Wi-Fi you passed" else "${list.size} Wi-Fi networks", color = Color.White, fontSize = 22.sp)
                Text(java.text.SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date(trip.startMs)) + " at " + clock.format(Date(trip.startMs)), color = Soft, fontSize = 14.sp)
            }
        }
        if (all != null) WifiMap(trip.route, pool, name, dot, Modifier.fillMaxWidth().weight(0.8f)) { d -> dot = if (d == null || d == dot) null else d; name = null }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WifiFilter.entries.forEach { f ->
                        val n = remember(list, before) { WifiMath.filter(list, f, before).size }
                        if (n > 0 || f == WifiFilter.All) Text("${f.label} $n", color = if (filter == f) Color(0xFF0B0F14) else Color.White, fontSize = 14.sp,
                            modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(if (filter == f) Teal else Panel).clickable { filter = f; dot = null; name = null }.padding(horizontal = 14.dp, vertical = 12.dp))
                    }
                }
            }
            val facts = WifiMath.facts(list, before)
            if (facts.isNotEmpty()) item { Text(facts.joinToString(" ") { f -> f.replaceFirstChar { it.uppercase() } + "." }, color = Soft, fontSize = 14.sp, lineHeight = 20.sp) }
            item {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Panel).padding(horizontal = 18.dp, vertical = 14.dp)) {
                    if (query.isEmpty()) Text("Find a name", color = Soft, fontSize = 16.sp)
                    BasicTextField(query, { query = it }, Modifier.fillMaxWidth().semantics { contentDescription = "Find a network by name" }, singleLine = true, textStyle = TextStyle(Color.White, 16.sp), cursorBrush = SolidColor(Teal))
                }
            }
            dot?.let { d -> item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${d.size} heard here at ${clock.format(Date(d.minOf { it.atMs }))}", color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Text("Open in maps", color = Teal, fontSize = 15.sp, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { map(d[0]) }.padding(10.dp))
                    Text("Show all", color = Soft, fontSize = 15.sp, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { dot = null }.padding(10.dp))
                }
            } }
            if (all != null && names.isEmpty()) item { Text(if (list.isEmpty()) "No list was kept for this drive." else "Nothing matches.", color = Soft, fontSize = 15.sp) }
            items(names, key = { it.name }) { n ->
                val on = name == n.name; val b = n.best
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on) Color(0xFF22303B) else Panel).clickable { name = if (on) null else n.name }.heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(n.name.ifBlank { "Hidden names" } + if (n.spots.size > 1) "  ×${n.spots.size}" else "", color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val again = n.spots.maxOf { before[it.id] ?: 0 }
                        Text(listOfNotNull("${clock.format(Date(b.atMs))}, ${WifiMath.strength(b.dbm)}", b.band.ifBlank { null }, if (n.open) "no password" else null, if (n.moving) "moved with you" else null,
                            if (again > 0) "on $again earlier drive${if (again == 1) "" else "s"}" else null).joinToString(" · "), color = Soft, fontSize = 13.sp)
                    }
                    if (on) Text("Map", color = Teal, fontSize = 15.sp, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { map(b) }.padding(12.dp))
                }
            }
            item { Text("A dot is where your phone was when it heard the network best, not the router's exact spot. This list stays on this phone.", color = Soft, fontSize = 13.sp, lineHeight = 18.sp) }
        }
    }
}

/** The route with a dot wherever networks were heard, bigger for more. Two fingers zoom and move it. Drawn from the drive itself, so nothing is fetched. */
@Composable
private fun WifiMap(route: List<Pair<Double, Double>>, spots: List<WifiSpot>, name: String?, picked: List<WifiSpot>?, modifier: Modifier, onPick: (List<WifiSpot>?) -> Unit) {
    var size by remember { mutableStateOf(Size.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    // Zoomed in, a dot stands for a smaller stretch of road.
    val points = remember(route, spots) { route.ifEmpty { spots.map { it.lat to it.lon } } }
    if (points.isEmpty()) return
    val across = remember(points) { TripLog.metres(points.minOf { it.first }, points.minOf { it.second }, points.maxOf { it.first }, points.maxOf { it.second }) }
    val level = generateSequence(1) { it * 2 }.first { it * 2 > zoom }
    val step = (across * 0.035 / level).coerceAtLeast(8.0)
    val dots = remember(spots, step) { WifiMath.dots(spots, step) }
    val lat0 = points.minOf { it.first }; val lat1 = points.maxOf { it.first }; val k = cos(Math.toRadians((lat0 + lat1) / 2)).coerceAtLeast(0.01)
    val lon0 = points.minOf { it.second }; val lon1 = points.maxOf { it.second }
    fun at(lat: Double, lon: Double, s: Size): Offset {
        val pad = s.minDimension * 0.1f
        val scale = minOf((s.width - 2 * pad) / ((lon1 - lon0) * k).coerceAtLeast(1e-5), (s.height - 2 * pad) / (lat1 - lat0).coerceAtLeast(1e-5)) * zoom
        return Offset((s.width / 2 + (lon - (lon0 + lon1) / 2) * k * scale).toFloat() + pan.x, (s.height / 2 - (lat - (lat0 + lat1) / 2) * scale).toFloat() + pan.y)
    }
    Box(modifier.clip(RoundedCornerShape(22.dp)).background(Color(0xFF0B1016))) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Map of the route with ${spots.size} Wi-Fi networks" }.onSizeChanged { size = it.toSize() }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val e = awaitPointerEvent()
                        val fingers = e.changes.count { it.pressed }
                        // One finger moves the map only once it is zoomed in.
                        if (fingers >= 2 || fingers == 1 && zoom > 1.01f) {
                            val z = if (fingers >= 2) e.calculateZoom() else 1f; val next = (zoom * z).coerceIn(1f, 40f); val real = next / zoom
                            val mid = if (fingers >= 2) e.calculateCentroid() else Offset.Zero; val from = Offset(size.width / 2, size.height / 2)
                            pan = if (next <= 1.01f) Offset.Zero else (if (mid.isSpecifiedPoint()) (pan - (mid - from)) * real + (mid - from) else pan * real) + e.calculatePan()
                            zoom = next
                            e.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (e.changes.any { it.pressed })
                }
            }
            .pointerInput(dots) {
                detectTapGestures(onDoubleTap = { p -> if (zoom > 1.01f) { zoom = 1f; pan = Offset.Zero } else { val f = Offset(size.width / 2, size.height / 2); zoom = 4f; pan = (f - p) * 4f } }) { p ->
                    val hit = dots.minByOrNull { (at(it[0].lat, it[0].lon, size) - p).getDistance() }
                    onPick(hit?.takeIf { (at(it[0].lat, it[0].lon, size) - p).getDistance() < 28.dp.toPx() })
                }
            }) {
            val s = this.size
            if (route.size >= 2) {
                val path = Path().apply { route.forEachIndexed { i, (la, lo) -> at(la, lo, s).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
                drawPath(path, Teal.copy(alpha = 0.55f), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            dots.forEach { d ->
                val p = at(d[0].lat, d[0].lon, s); val r = (3f + sqrt(d.size.toFloat()) * 1.6f).coerceAtMost(14f).dp.toPx()
                val lit = if (name != null) d.any { it.name.trim() == name } else picked == null || d.any { it in picked }
                val tint = if (name != null && lit) Amber else Violet
                drawCircle(tint.copy(alpha = if (lit) 0.22f else 0.06f), r * 1.7f, p); drawCircle(tint.copy(alpha = if (lit) 0.95f else 0.18f), if (name != null && lit) maxOf(r, 6.dp.toPx()) else r, p)
            }
            if (route.size >= 2) { drawCircle(Color.White, 5.dp.toPx(), at(route[0].first, route[0].second, s)); drawCircle(Color(0xFFFF4757), 5.dp.toPx(), at(route.last().first, route.last().second, s)) }
        }
        Text("↑ N", color = Soft, fontSize = 12.sp, modifier = Modifier.align(Alignment.TopEnd).padding(14.dp))
        Text(if (zoom > 1.01f) "Double tap to see it all" else "Tap a dot, or pinch to zoom", color = Soft, fontSize = 12.sp, modifier = Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xCC0B1016)).padding(6.dp))
    }
}

private fun Offset.isSpecifiedPoint() = this != Offset.Unspecified && x.isFinite() && y.isFinite()

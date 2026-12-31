package app.ultimate.launcher

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.repeatOnLifecycle
import app.ultimate.core.alive.TextButton
import app.ultimate.core.rememberWallClock
import app.ultimate.orb.Fresh
import app.ultimate.orb.Heaven
import app.ultimate.orb.SkyMath
import app.ultimate.orb.heavenBall
import app.ultimate.shift.ShiftKeeper
import app.ultimate.weather.Air
import app.ultimate.weather.WeatherStore
import app.ultimate.weather.WeatherTalk
import java.time.ZoneId
import kotlinx.coroutines.launch

/** A small picture of the weather. */
internal fun DrawScope.airSign(a: Air, day: Boolean, phase: Float, ink: Color) {
    val w = size.minDimension; val c = center; val cloudy = a != Air.Clear
    if (a == Air.Clear || a == Air.Part) { val at = if (cloudy) c + Offset(w * 0.18f, -w * 0.16f) else c; val r = if (cloudy) w * 0.22f else w * 0.27f
        if (day) { drawCircle(Color(0xFFFFC94A), r, at); for (k in 0 until 8) { val q = k * 0.7854f; val u = Offset(kotlin.math.cos(q), kotlin.math.sin(q)); drawLine(Color(0xFFFFC94A), at + u * (r * 1.35f), at + u * (r * 1.72f), w * 0.06f, StrokeCap.Round) } }
        else heavenBall(Heaven(0f, 0f, phase), r * 2.3f, at, Offset.Zero) }
    if (cloudy) { val y = if (a.wet) c.y - w * 0.04f else c.y + w * 0.10f; drawCircle(ink, w * 0.17f, Offset(c.x - w * 0.18f, y)); drawCircle(ink, w * 0.23f, Offset(c.x + w * 0.04f, y - w * 0.09f)); drawCircle(ink, w * 0.15f, Offset(c.x + w * 0.24f, y + w * 0.02f)); drawRoundRect(ink, Offset(c.x - w * 0.34f, y), Size(w * 0.72f, w * 0.17f), CornerRadius(w * 0.085f)) }
    val blue = Color(0xFF7CC4FF)
    if (a == Air.Rain || a == Air.Drizzle) for (k in -1..1) drawLine(blue, Offset(c.x + k * w * 0.2f + w * 0.03f, c.y + w * 0.23f), Offset(c.x + k * w * 0.2f - w * 0.03f, c.y + w * (if (a == Air.Rain) 0.42f else 0.32f)), w * 0.065f, StrokeCap.Round)
    if (a == Air.Snow) for (k in -1..1) drawCircle(Color.White, w * 0.05f, Offset(c.x + k * w * 0.2f, c.y + w * (0.29f + 0.06f * (k and 1))))
    if (a == Air.Storm) drawPath(Path().apply { moveTo(c.x + w * 0.06f, c.y + w * 0.12f); lineTo(c.x - w * 0.10f, c.y + w * 0.32f); lineTo(c.x, c.y + w * 0.32f); lineTo(c.x - w * 0.05f, c.y + w * 0.48f); lineTo(c.x + w * 0.13f, c.y + w * 0.26f); lineTo(c.x + w * 0.03f, c.y + w * 0.26f); close() }, Color(0xFFFFD54A))
    if (a == Air.Fog) for (k in 0..1) drawLine(ink.copy(alpha = 0.6f), Offset(c.x - w * 0.3f, c.y + w * (0.33f + 0.12f * k)), Offset(c.x + w * 0.3f, c.y + w * (0.33f + 0.12f * k)), w * 0.05f, StrokeCap.Round)
}

/** On a short screen the question would take the place of one of your apps, so it isn't asked there. */
@Composable
internal fun roomToAsk() = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp >= 640

/** The weather in one line under the clock. Before you said yes or no it offers itself, once. */
@Composable
internal fun WeatherLine(modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val c = LocalContext.current; val look = LocalLook.current; remember(c) { WeatherStore.load(c); true }
    val on by WeatherStore.allowed.collectAsState(); val w by WeatherStore.flow.collectAsState(); val f by WeatherStore.fahrenheit.collectAsState(); if (!WeatherStore.can || on == false || SkyFixed.none) return
    val chosen by WeatherStore.chosen.collectAsState(); val here by WeatherStore.here.collectAsState()
    val wall by rememberWallClock(); val now = SkyFixed.at ?: wall; val spot = WeatherStore.spot(now); val day = SkyMath.sun(now, spot).up
    if (on == null) { if (!roomToAsk()) return; Row(modifier.clip(RoundedCornerShape(14.dp)).background(look.fg.copy(alpha = 0.08f)).clickable(onClick = onOpen).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(20.dp)) { airSign(Air.Part, true, 0.5f, Color.White) }; Spacer(Modifier.width(8.dp)); Text("Weather here?", color = look.fg, fontSize = 14.sp, fontFamily = look.face)
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable { WeatherStore.allow(c, false) }, Alignment.Center) { Icon(Icons.Rounded.Close, "No weather", Modifier.size(16.dp), tint = look.dim) } }; return }
    // The sky may be off or not shown with this style; the line has to stay right all the same.
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current; LaunchedEffect(owner) { owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) { while (SkyFixed.at == null) { WeatherStore.refresh(c); kotlinx.coroutines.delay(60_000) } } }
    val line = w?.let { WeatherTalk.line(it, now, day, f, WeatherStore.zone(), h24(), chosen?.let { t -> "in ${t.name}" } ?: here) } ?: return; val air = w?.around(now)?.air ?: return
    Row(modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onOpen).padding(vertical = 5.dp).semantics(mergeDescendants = true) { contentDescription = "Weather: $line" }, verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(22.dp)) { airSign(air, day, SkyMath.phase(now), Color(0xFFE6ECF7)) }; Spacer(Modifier.width(8.dp))
        Text(line, color = look.fg.copy(alpha = 0.92f), fontSize = 14.sp, fontFamily = look.face, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

/** The hours ahead, the days after, and where the sun and moon are; and the first time, what it needs. */
@Composable
internal fun WeatherPage(sky: Boolean, onSky: (Boolean) -> Unit, onClose: () -> Unit) = Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val on by WeatherStore.allowed.collectAsState(); val w by WeatherStore.flow.collectAsState(); val f by WeatherStore.fahrenheit.collectAsState()
    val wall by rememberWallClock(); val now = SkyFixed.at ?: wall; val chosen by WeatherStore.chosen.collectAsState(); val near by WeatherStore.here.collectAsState(); var picking by remember { mutableStateOf(false) }
    val zone = remember(chosen, w) { WeatherStore.zone() }; val h24 = h24(); var lost by remember { mutableStateOf(false) }; var asking by remember { mutableStateOf(false) }
    fun look() { if (SkyFixed.at != null) return; asking = true; scope.launch { lost = !WeatherStore.refresh(c, force = true); asking = false } }
    fun pick(t: app.ultimate.weather.Town?) { picking = false; if (on != true) WeatherStore.allow(c, true); if (t != null) Fresh.did(c, "place"); WeatherStore.choose(c, t); look() }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { look() }
    LaunchedEffect(Unit) { if (on == true) { Fresh.did(c, "weather"); if (SkyFixed.at == null) WeatherStore.refresh(c) } }
    val spot = WeatherStore.spot(now); val day = SkyMath.sun(now, spot).up; val dim = Color(0xFFB8C6E4)
    val back = Brush.verticalGradient(if (day) listOf(Color(0xFF17427F), Color(0xFF122446)) else listOf(Color(0xFF17193F), Color(0xFF0B1024)))
    if (picking) { PlacePicker(back, dim, { picking = false }) { t -> if (t == null && !ShiftKeeper.mayPlace(c)) { picking = false; if (on != true) WeatherStore.allow(c, true); WeatherStore.choose(c, null); ask.launch(Manifest.permission.ACCESS_COARSE_LOCATION) } else pick(t) }; return@Dialog }
    Column(Modifier.padding(16.dp).widthIn(max = 460.dp).fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(back).verticalScroll(rememberScrollState()).padding(22.dp), Arrangement.spacedBy(16.dp)) {
        val here = w?.around(now)
        if (on == true) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.10f)).clickable { picking = true }.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Place, null, Modifier.size(20.dp), tint = Color.White); Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) { Text(chosen?.label() ?: near?.replaceFirstChar { it.uppercase() }?.removePrefix("In ") ?: "Where you are", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (chosen != null) "The place you picked" else "Where this phone is, roughly", color = dim, fontSize = 12.sp) }
            Text("Change", color = Color(0xFF9FD0FF), fontSize = 14.sp, fontWeight = FontWeight.Medium) }
        if (on != true) {
            Text("The weather where you are", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text("It shows under your clock, and home's sky does what the real one does. For that, your place, rounded to about a kilometre, is sent to Open-Meteo, a free weather service. In the US the rain radar comes from the weather service there, which only sees which big square of the map is asked for. Nothing else goes out, and only while you look at home.", color = dim, fontSize = 14.sp, lineHeight = 20.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { app.ultimate.core.alive.Button({ WeatherStore.allow(c, true); if (ShiftKeeper.mayPlace(c)) look() else ask.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }) { Text("Show it") }; TextButton({ picking = true }) { Text("Pick a place") }; TextButton({ WeatherStore.allow(c, false); onClose() }) { Text("No thanks") } }
        } else if (here == null) {
            Text(if (asking) "Looking outside\u2026" else if (lost) "Android won't say where this phone is. Turn Location on, or pick a place above." else "No answer from the weather service yet. Are you online?", color = Color.White, fontSize = 16.sp)
            if (!asking) TextButton({ if (ShiftKeeper.mayPlace(c)) look() else ask.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }) { Text("Try again") }
        } else { val v = w!!
            Row(verticalAlignment = Alignment.CenterVertically) { Canvas(Modifier.size(72.dp)) { airSign(here.air, day, SkyMath.phase(now), Color(0xFFE6ECF7)) }; Spacer(Modifier.width(14.dp))
                Column { Text(WeatherTalk.deg(here.c, f), color = Color.White, fontSize = 46.sp, fontWeight = FontWeight.Light); Text(listOfNotNull(if (here.air == Air.Clear && day) "Sunny" else here.air.word, WeatherTalk.next(v, now, zone, h24)).joinToString(" · "), color = Color.White, fontSize = 15.sp)
                    val at by WeatherStore.checked.collectAsState(); if (at > 0) Text(if (v.now?.told == true && now < v.now.until) "You said so" else (if (v.now != null) "Radar and forecast" else "Forecast") + ((now - at) / 60_000).let { if (it < 1) ", just now" else ", $it min ago" }, color = dim, fontSize = 12.sp) } }
            Rains(v, now, dim) { WeatherStore.tell(it, now); Fresh.did(c, "rain-now") }
            RainMap(spot, dim)
            Hours(v.hours.filter { it.at > now - 30 * 60_000L }.take(12), f, zone, h24, spot, dim)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { v.days.filter { it.at + 24 * 3_600_000L > now }.take(4).forEachIndexed { i, x -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (i == 0) "Today" else java.time.Instant.ofEpochMilli(x.at + 12 * 3_600_000L).atZone(zone).format(java.time.format.DateTimeFormatter.ofPattern("EEEE")), Modifier.weight(1f), color = Color.White, fontSize = 15.sp)
                Canvas(Modifier.size(24.dp)) { airSign(x.air, true, 0.5f, Color(0xFFE6ECF7)) }; Text(WeatherTalk.deg(x.low, f), Modifier.width(48.dp), color = dim, fontSize = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.End); Text(WeatherTalk.deg(x.high, f), Modifier.width(48.dp), color = Color.White, fontSize = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.End) } } }
        }
        val (rise, set) = remember(now / 600_000) { SkyMath.day(now, spot, zone) }; val p = SkyMath.phase(now)
        Row(verticalAlignment = Alignment.CenterVertically) { Canvas(Modifier.size(34.dp)) { heavenBall(Heaven(0f, 0f, p), size.minDimension, center, Offset.Zero) }; Spacer(Modifier.width(12.dp))
            Column { Text(SkyMath.phaseName(p), color = Color.White, fontSize = 15.sp); if (rise != null && set != null) Text("Sun up ${WeatherTalk.clock(rise, zone, h24)}, down ${WeatherTalk.clock(set, zone, h24)}" + (if (Heaven.spot == null && SkyFixed.spot == null) ", roughly" else ""), color = dim, fontSize = 13.sp) } }
        Toggle("Home follows the sky", "Sun, moon and light as they are outside" + (if (WeatherStore.can) ", and the weather once it shows" else ""), sky, onSky)
        if (on == true) { Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { TextButton({ WeatherStore.units(c, !f) }) { Text(if (f) "Use °C" else "Use °F") }; TextButton({ WeatherStore.allow(c, false); onClose() }) { Text("Stop showing it") } }
            Text("Weather data by Open-Meteo.com. Rain radar by NOAA, in the US", color = dim.copy(alpha = 0.8f), fontSize = 11.sp) }
    }
}

/** Twelve hours as one line of light: how warm, what falls, and how likely. */
@Composable
private fun Hours(l: List<app.ultimate.weather.Hour>, f: Boolean, zone: ZoneId, h24: Boolean, spot: app.ultimate.orb.Spot2, dim: Color) { if (l.size < 3) return
    val lo = l.minOf { it.c }; val hi = l.maxOf { it.c }.coerceAtLeast(lo + 1)
    Column { Canvas(Modifier.fillMaxWidth().height(54.dp)) { val step = size.width / l.size; fun at(i: Int) = Offset(step * (i + 0.5f), size.height * (0.86f - 0.72f * ((l[i].c - lo) / (hi - lo)).toFloat()))
            val p = Path().apply { moveTo(at(0).x, at(0).y); for (i in 1 until l.size) { val a = at(i - 1); val b = at(i); cubicTo((a.x + b.x) / 2, a.y, (a.x + b.x) / 2, b.y, b.x, b.y) } }
            for (i in l.indices) { val k = (l[i].chance ?: 0) / 100f; if (k > 0.1f) drawRoundRect(Color(0xFF7CC4FF), Offset(step * (i + 0.2f), size.height * (1 - k)), Size(step * 0.6f, size.height * k), CornerRadius(4.dp.toPx()), alpha = 0.28f) }
            drawPath(p, Brush.horizontalGradient(listOf(Color(0xFFFFC46B), Color(0xFF8BE9FF))), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round)) }
        for (row in 0..2) Row(Modifier.fillMaxWidth()) { l.forEachIndexed { i, x -> Box(Modifier.weight(1f).height(if (row == 1) 26.dp else 18.dp), Alignment.Center) {
            if (row == 1) Canvas(Modifier.size(20.dp)) { airSign(x.air, SkyMath.sun(x.at, spot).up, SkyMath.phase(x.at), Color(0xFFE6ECF7)) } else if (i % 2 == 0) Text(if (row == 0) WeatherTalk.deg(x.c, f) else WeatherTalk.clock(x.at, zone, h24).replace(" AM", "a").replace(" PM", "p"), color = if (row == 0) Color.White else dim, fontSize = 11.sp, maxLines = 1, softWrap = false) } } } }
}

/** You can see the sky and it can't: one tap puts it right, for an hour. */
@Composable
private fun Rains(w: app.ultimate.weather.Weather, now: Long, dim: Color, onSay: (Air?) -> Unit) { val told = w.now?.takeIf { it.told && now < it.until }; val air = w.around(now)?.air ?: return; val cold = (w.around(now)?.c ?: 9.0) <= 3.0; var open by remember { mutableStateOf(false) }
    if (told != null) TextButton({ onSay(null) }) { Text("Go by the radar again") }
    else if (!open) TextButton({ open = true }) { Text("Not what you see?") }
    else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Text("What is it doing outside?", color = dim, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Dry" to Air.Cloudy, "Drizzle" to Air.Drizzle, "Rain" to Air.Rain, (if (cold) "Snow" else "Storm") to (if (cold) Air.Snow else Air.Storm)).filter { it.second != air && !(it.second == Air.Cloudy && !air.wet) }.forEach { (n, a) ->
            Text(n, Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.14f)).clickable { open = false; onSay(a) }.padding(horizontal = 14.dp, vertical = 14.dp), color = Color.White, fontSize = 14.sp) } } } }

/** The rain round you over the last hour and a half, as the radar saw it. The towns come from the list on the phone. */
@Composable
internal fun RainMap(spot: app.ultimate.orb.Spot2, dim: Color, given: Pair<app.ultimate.weather.RadarBox, List<Pair<Int, IntArray>>>? = null) { val c = LocalContext.current; val b = remember(spot) { app.ultimate.weather.RadarBox.of(spot.lat, spot.lon) } ?: return
    var film by remember(b) { mutableStateOf(given?.second ?: emptyList()) }; var towns by remember(b) { mutableStateOf(emptyList<app.ultimate.weather.Town>()) }; var at by remember(b) { androidx.compose.runtime.mutableIntStateOf(-1) }; var held by remember { mutableStateOf(false) }
    LaunchedEffect(b) { if (given == null && SkyFixed.at == null) launch { WeatherStore.film { film = it } }
        towns = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.ultimate.weather.Towns.each(c) { l -> val got = ArrayList<app.ultimate.weather.Town>(); for (t in l) { if (got.size >= 9) break; if (t.lat in b.south + 0.1..b.north - 0.1 && t.lon in b.west + 0.1..b.east - 0.45 && got.none { kotlin.math.abs(it.lat - t.lat) < 0.16 && kotlin.math.abs(it.lon - t.lon) < 0.6 }) got += t }; got } } }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(film.size, held, owner) { if (film.size > 1 && !held && given == null) owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { while (true) { for (i in film.indices) { at = i; kotlinx.coroutines.delay(if (i == film.lastIndex) 1_600 else 420) } } } }
    if (film.isEmpty()) return; val i = at.takeIf { it in film.indices } ?: film.lastIndex; val pics = remember(film) { film.map { (_, p) -> android.graphics.Bitmap.createBitmap(p, app.ultimate.weather.RadarBox.SIDE, app.ultimate.weather.RadarBox.SIDE, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap() } }
    val ink = rememberTextMeasurer(); val calm = remember(film) { film.last().second.none { (app.ultimate.weather.Radar.dbz(it) ?: -99f) >= app.ultimate.weather.Radar.LIGHT } }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.fillMaxWidth().height(240.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF0C1730)).clickable { held = !held; if (held) at = film.lastIndex }.semantics { contentDescription = if (calm) "Rain map: no rain near you" else "Rain map of the last hour and a half" }) {
            // A degree of longitude is narrower than one of latitude, so the square becomes as wide as it really is.
            val k = kotlin.math.cos(Math.toRadians(spot.lat)).toFloat(); val s = maxOf(size.width / k, size.height); val w = s * k; val me = Offset(b.x(spot.lon).toFloat() / app.ultimate.weather.RadarBox.SIDE * w, b.y(spot.lat).toFloat() / app.ultimate.weather.RadarBox.SIDE * s)
            val o = Offset((size.width / 2 - me.x).coerceIn(size.width - w, 0f), (size.height / 2 - me.y).coerceIn(size.height - s, 0f)); fun on(lat: Double, lon: Double) = Offset(o.x + ((lon - b.west) / 2 * w).toFloat(), o.y + ((b.north - lat) / 2 * s).toFloat())
            drawImage(pics[i], dstOffset = androidx.compose.ui.unit.IntOffset(o.x.toInt(), o.y.toInt()), dstSize = androidx.compose.ui.unit.IntSize(w.toInt(), s.toInt()), alpha = 0.85f)
            for (t in towns) { val p = on(t.lat, t.lon); if (p.x !in 4f..size.width - 4f || p.y !in 12f..size.height - 12f) continue; drawCircle(Color.White, 2.dp.toPx(), p, alpha = 0.8f); val l = ink.measure(t.name, androidx.compose.ui.text.TextStyle(color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, shadow = androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 6f)), maxLines = 1); if (p.x + l.size.width + 6.dp.toPx() < size.width) drawText(l, topLeft = p + Offset(5.dp.toPx(), -l.size.height / 2f)) }
            val h = o + me; drawCircle(Color.White, 8.dp.toPx(), h, style = Stroke(2.dp.toPx())); drawCircle(Color(0xFF4DA3FF), 5.dp.toPx(), h) }
        Text((if (calm && i == film.lastIndex) "No rain near you. " else "") + film[i].first.let { if (it == 0) "Radar now" else "$it minutes ago" }, color = dim, fontSize = 12.sp) } }

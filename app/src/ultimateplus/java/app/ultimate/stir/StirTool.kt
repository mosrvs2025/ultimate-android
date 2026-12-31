package app.ultimate.stir

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.MainActivity
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.orb.Buddy
import app.ultimate.orb.BuddyFace
import app.ultimate.orb.Fresh
import app.ultimate.orb.Mood
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.flow.MutableStateFlow

/** Feels someone move by the radio waves between two phones, without a camera or a microphone. An experiment, and it says so. */
class StirTool : Tool {
    override val id = "stir"
    override val title = "Motion by radio"
    override val tagline = "Two phones lie still and notice someone moving between them, without a camera. An experiment"
    override val icon = Icons.Rounded.WifiTethering
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("Feel a room move")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = StirPage(onExit)
}

@Composable
private fun StirPage(onExit: () -> Unit) { BackHandler(onBack = onExit); val c = LocalContext.current; val view = LocalView.current; val radio = remember { StirRadio(c) }; val s by radio.state.collectAsState(); var keen by remember { mutableStateOf(Stir.Keen.Middle) }; var said by remember { mutableStateOf<String?>(null) }
    val needs = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    fun may() = needs.filter { it != Manifest.permission.ACCESS_COARSE_LOCATION }.all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (may()) radio.start() else said = "It needs Nearby devices and Location, because Android counts listening for Bluetooth as location. Neither leaves your phone." }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { radio.stop() }; DisposableEffect(Unit) { onDispose { radio.stop() } }; DisposableEffect(s.on) { view.keepScreenOn = s.on; onDispose { view.keepScreenOn = false } }
    LaunchedEffect(s.phase) { if (s.phase == Stir.Phase.Moving) Fresh.did(c, "stir") }
    StirFace(s.copy(problem = s.problem ?: said), { radio.level }, keen, { keen = it; radio.set(it) }, { said = null; if (s.on) radio.stop() else if (may()) radio.start() else ask.launch(needs) }, radio::again, { c.startActivity(Intent(c, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "mesh")) }, onExit) }

private val Calm = Color(0xFF39D0C3); private val Moving = Color(0xFFFFA24B); private val Unsure = Color(0xFF8E9BFF)

@Composable
internal fun StirFace(s: StirRadio.State, level: () -> Float, keen: Stir.Keen, onKeen: (Stir.Keen) -> Unit, onTap: () -> Unit, onAgain: () -> Unit, onMesh: () -> Unit, onExit: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant; val busy = s.phase == Stir.Phase.Moving; val tint by animateColorAsState(if (!s.on || s.phase == Stir.Phase.Learning) Unsure else if (busy) Moving else Calm, label = "tint")
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { IconButton(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = ink) }; Text("Motion by radio", color = ink, style = MaterialTheme.typography.titleLarge) }
        var shown by remember { mutableFloatStateOf(0f) }; val trail = remember { ArrayDeque<Float>() }; LaunchedEffect(s.on) { trail.clear(); shown = 0f; if (s.on) while (true) { withFrameMillis { }; shown += (level() - shown) * 0.06f; trail.addLast(shown); if (trail.size > 240) trail.removeFirst() } }
        if (s.on && s.with.size > 1) StirRoom(s, Modifier.weight(1f)) else Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { Canvas(Modifier.fillMaxSize()) { val r = size.minDimension * 0.25f; val v = shown.coerceIn(0f, 2.2f)
                drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = 0.14f + 0.16f * v), Color.Transparent), radius = r * 1.9f), r * 1.9f)
                // Rings that run out from him, pushed out of shape by whatever moves.
                if (s.on) for (k in 0..3) { val p = androidx.compose.ui.graphics.Path(); for (i in 0..90) { val a = i * Math.PI.toFloat() * 2 / 90; val w = trail.getOrElse(trail.size - 1 - (k * 14 + (i % 45) / 3)) { 0f }.coerceAtMost(2f); val q = r * (1.12f + k * 0.2f) + r * 0.12f * w * kotlin.math.sin(a * (3 + k) + k * 1.7f + trail.size * 0.02f); val o = center + Offset(kotlin.math.cos(a), kotlin.math.sin(a)) * q; if (i == 0) p.moveTo(o.x, o.y) else p.lineTo(o.x, o.y) }; p.close(); drawPath(p, tint.copy(alpha = 0.55f - k * 0.12f), style = Stroke((3 - k * 0.5f).dp.toPx())) }
                if (s.on && s.phase == Stir.Phase.Learning) drawArc(Unsure, -90f, 360 * s.learned, false, center - Offset(r, r), androidx.compose.ui.geometry.Size(r * 2, r * 2), style = Stroke(5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)) }
            BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) { BuddyFace(Buddy.look(LocalContext.current), if (!s.on) Mood.Calm else if (busy) Mood.Whoa else if (s.phase == Stir.Phase.Learning) Mood.Listening else Mood.Sleepy, Modifier.size(minOf(maxWidth, maxHeight) * 0.4f)) } }
        Text(when { s.problem != null -> s.problem; !s.on -> "Feel someone move, without a camera"; s.phase == Stir.Phase.Learning -> if (s.moved) "This phone moved, so I'm starting over" else "Learning the quiet room"; busy -> "Something is moving"; else -> "All still" }, color = ink, fontSize = 21.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        Text(when { !s.on -> "Lay two of your phones a few steps apart, with Ultimate+ connected on both, and walk between them. With three or four round a room, a map shows roughly where. It's an experiment: walls, pets and curtains can fool it, and it can't feel someone who sits still."
            s.phase == Stir.Phase.Learning -> (if (s.wifi) "About two minutes" else "About a minute and a half") + ". Leave the phones alone and stay out of the way."
            s.wifi -> "Only this phone and your Wi-Fi, so it's slow: it can take half a minute. A second phone makes it much quicker."
            else -> "With ${s.with.joinToString(" and ")}, ${s.rate} readings a second" }, Modifier.padding(top = 6.dp), color = dim, fontSize = 14.sp, textAlign = TextAlign.Center)
        s.without.forEach { (who, why) -> Text(if (who.isEmpty()) why else "$who $why.", Modifier.padding(top = 4.dp), color = dim, fontSize = 13.sp, textAlign = TextAlign.Center) }
        if (s.on && s.wifi) OutlinedButton(onMesh, Modifier.padding(top = 8.dp)) { Text("Connect another phone") }
        if (s.on) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Stir.Keen.entries.forEach { k -> FilterChip(k == keen, { onKeen(k) }, { Text(k.label) }) } }
        if (s.times.isNotEmpty()) { val f = DateFormat.getTimeInstance(DateFormat.SHORT); Text("Moved at " + s.times.take(4).joinToString(", ") { f.format(Date(it.from)) }, Modifier.padding(top = 10.dp), color = ink, fontSize = 14.sp, textAlign = TextAlign.Center) }
        if (!s.on) Text("Use it in your own home, and tell the people who live there.", Modifier.padding(top = 10.dp), color = dim, fontSize = 13.sp, textAlign = TextAlign.Center)
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button(onTap, Modifier.weight(1f)) { Text(if (s.on) "Stop" else "Start") }; if (s.on) OutlinedButton(onAgain) { Text("Learn again") } } } }

/** The room from above. You drag the phones to where they lie; what moves glows between them. */
@Composable
internal fun StirRoom(s: StirRadio.State, modifier: Modifier) { val c = LocalContext.current; val ink = MaterialTheme.colorScheme.onBackground; val prefs = remember { c.getSharedPreferences("stir", android.content.Context.MODE_PRIVATE) }; val names = remember(s.with) { listOf(StirRadio.ME) + s.with }
    val first = listOf(0.12f to 0.88f, 0.88f to 0.12f, 0.12f to 0.12f, 0.88f to 0.88f, 0.5f to 0.08f); val spots = remember(names) { mutableStateMapOf<String, StirMap.Spot>().apply { names.forEachIndexed { i, n -> val p = prefs.getString("at.$n", null)?.split(',')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 2 }; val f = first[i % first.size]; put(n, StirMap.Spot((p?.get(0) ?: f.first).coerceIn(0.04f, 0.96f), (p?.get(1) ?: f.second).coerceIn(0.04f, 0.96f))) } } }
    val places = spots.toMap(); val map = remember(places) { StirMap(places) }; val look = if (s.phase == Stir.Phase.Learning) null else remember(map, s.lines) { map.look(s.lines) }; val at = look?.at
    val x by androidx.compose.animation.core.animateFloatAsState(at?.x ?: 0.5f, androidx.compose.animation.core.spring(0.8f, 40f), label = "x"); val y by androidx.compose.animation.core.animateFloatAsState(at?.y ?: 0.5f, androidx.compose.animation.core.spring(0.8f, 40f), label = "y"); val glow by androidx.compose.animation.core.animateFloatAsState(if (at != null) 1f else 0f, androidx.compose.animation.core.tween(500), label = "glow")
    Column(modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.Center, Alignment.CenterHorizontally) { BoxWithConstraints(Modifier.weight(1f, false).aspectRatio(1f)) { val w = maxWidth; val dense = androidx.compose.ui.platform.LocalDensity.current
        Canvas(Modifier.fillMaxSize()) { drawRoundRect(ink.copy(alpha = 0.06f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(28.dp.toPx())); drawRoundRect(ink.copy(alpha = 0.22f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(28.dp.toPx()), style = Stroke(1.5.dp.toPx()))
            if (look != null) { val q = size.width / map.across; for (i in look.heat.indices) { val h = look.heat[i]; if (h > 0.35f) drawCircle(Moving.copy(alpha = (h - 0.35f) * 0.16f), q * 2.2f, Offset((i % map.across + 0.5f) * q, (i / map.across + 0.5f) * q)) } }
            for (i in names.indices) for (j in i + 1 until names.size) { val a = places[names[i]] ?: continue; val b = places[names[j]] ?: continue; val v = s.lines[StirMap.key(names[i], names[j])]; val hot = (v ?: 0f).coerceIn(0f, 1.6f) / 1.6f
                drawLine(if (v == null) ink.copy(alpha = 0.12f) else androidx.compose.ui.graphics.lerp(Calm.copy(alpha = 0.45f), Moving, hot), Offset(a.x, a.y) * size.width, Offset(b.x, b.y) * size.width, (1.5f + 4f * hot).dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round) }
            if (glow > 0) drawCircle(Brush.radialGradient(listOf(Moving.copy(alpha = 0.75f * glow), Color.Transparent), Offset(x, y) * size.width, size.width * 0.2f), size.width * 0.2f, Offset(x, y) * size.width) }
        names.forEach { n -> val p = spots.getValue(n); Column(Modifier.offset(w * p.x - 44.dp, w * p.y - 15.dp).width(88.dp).pointerInput(n, w) { detectDragGestures(onDragEnd = { spots[n]?.let { prefs.edit().putString("at.$n", "${it.x},${it.y}").apply() } }) { e, d -> e.consume(); val o = spots.getValue(n); val u = with(dense) { w.toPx() }; spots[n] = StirMap.Spot((o.x + d.x / u).coerceIn(0.04f, 0.96f), (o.y + d.y / u).coerceIn(0.04f, 0.96f)) } }, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(18.dp, 30.dp).background(if (n == StirRadio.ME) Unsure else Calm, RoundedCornerShape(5.dp))); Text(n, color = ink, fontSize = 12.sp, lineHeight = 14.sp, textAlign = TextAlign.Center, maxLines = 2) } } }
        Text("Seen from above. Drag each phone to where it lies", Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp) } }

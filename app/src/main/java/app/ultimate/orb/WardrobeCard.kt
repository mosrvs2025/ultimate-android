package app.ultimate.orb

import app.ultimate.core.alive.TextButton
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shuffle
import app.ultimate.core.alive.FilterChip
import androidx.compose.material3.Icon
import app.ultimate.core.alive.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.ultimate.core.glassFill
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlin.math.hypot
import kotlin.math.abs
import app.ultimate.core.motionOn
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Add
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable

private val AHEAD = Turned()

enum class Rack(val label: String) { Sets("Outfits"), Color("Color"), Hat("Hat"), Face("Face"), Neck("Neck & back"), Manner("Personality") }

/** One thing to put on: its name, how he looks with it, and whether that is now. */
internal class Piece(val name: String, val style: Style, val on: Boolean, val mine: Boolean = false)

/** What is on a rack, and where on him a finger is. Pure. */
internal object Racks {
    fun of(r: Rack, now: Style, mine: List<Style> = emptyList()): List<Piece> = when (r) {
        Rack.Sets -> mine.mapIndexed { i, s -> s.copy(temper = now.temper).let { Piece("Mine ${i + 1}", it, it == now, true) } } + Style.SETS.map { (n, s) -> s.copy(temper = now.temper).let { Piece(n, it, it == now) } }
        Rack.Color -> Paint.entries.map { Piece(it.label, now.copy(paint = it), it == now.paint) }
        Rack.Hat -> Topper.entries.map { Piece(it.label, now.copy(top = it), it == now.top) }
        Rack.Face -> Specs.entries.map { Piece(it.label, now.copy(specs = it), it == now.specs) }
        Rack.Neck -> Neck.entries.map { Piece(it.label, now.copy(neck = it), it == now.neck) }
        Rack.Manner -> Temper.entries.map { Piece(it.label, now.copy(temper = it), it == now.temper) }
    }
    /** The next one along, [by] 1 or -1, round and round. What you put together yourself is on no rack, so the first one comes. */
    fun next(l: List<Piece>, by: Int): Piece? { if (l.isEmpty()) return null; val i = l.indexOfFirst { it.on }; return if (i < 0) l[if (by > 0) 0 else l.lastIndex] else l[Math.floorMod(i + by, l.size)] }
    /** The part of him at ([x], [y]), as shares of him from the middle; null is beside him. */
    fun part(x: Float, y: Float): Rack? = when { hypot(x, y) > 0.62f -> null; y < -0.24f -> Rack.Hat; y > 0.2f && abs(x) < 0.3f -> Rack.Neck; abs(x) > 0.34f -> Rack.Color; y <= 0.2f -> Rack.Face; else -> Rack.Color }
}

/** His dressing room. Touch the part of him you want to change, push him to the side for the next thing, tap again for his trick. */
@Composable
internal fun WardrobeCard(look: BuddyLook, first: Rack = Rack.Sets, onWorn: () -> Unit) {
    val c = LocalContext.current; val kept by Buddy.style.collectAsState(); val now = kept ?: remember { Buddy.style(c) }; val haptic = LocalHapticFeedback.current; val focus = LocalFocusManager.current; val scope = rememberCoroutineScope()
    val act = remember { Act() }; var mood by remember { mutableStateOf(Mood.Calm) }; var busy by remember { mutableIntStateOf(0) }; var mine by remember { mutableStateOf(Buddy.mine(c)) }
    fun wear(s: Style) { Buddy.setStyle(c, s); Fresh.did(c, "wardrobe"); Fresh.did(c, "stage"); haptic.performHapticFeedback(HapticFeedbackType.LongPress); mood = Mood.Happy; busy++; onWorn() }
    LaunchedEffect(busy) { if (busy > 0) { delay(2_600); mood = Mood.Calm } }
    var rack by remember { mutableStateOf(first) }; val called by Called.flow.collectAsState(); var name by remember(called) { mutableStateOf(called) }; val pieces = remember(rack, now, mine) { Racks.of(rack, now, mine) }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface) { Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box {
            Stage(look, now, mood, act, pieces, rack, onPart = { p -> if (p == rack || p == null) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); scope.launch { act.play(now) } } else { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); rack = p } }, onNext = { by -> Racks.next(pieces, by)?.let { wear(it.style) } })
            Row(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                IconButton({ mood = Mood.entries[(mood.ordinal + 1) % Mood.entries.size]; busy++ }) { Icon(Icons.Rounded.Mood, "See his next mood", tint = Color.White) }
                IconButton({ scope.launch { act.play(now) } }) { Icon(Icons.Rounded.AutoAwesome, "Do your trick", tint = Color.White) }
                IconButton({ wear(Style.shuffle(now)) }) { Icon(Icons.Rounded.Shuffle, "Surprise me with an outfit", tint = Color.White) }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Rack.entries.forEach { r -> FilterChip(r == rack, { rack = r }, { Text(r.label, maxLines = 1) }) } }
        AnimatedContent(rack, label = "rack") { r ->
            val things = remember(r, now, mine) { Racks.of(r, now, mine) }
            if (r == Rack.Manner) Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { things.forEachIndexed { i, t ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (t.on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent).clickable { wear(t.style) }.semantics { selected = t.on }.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Column { Text(t.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold); Text("“${Temper.entries[i].says}”", style = MaterialTheme.typography.bodySmall) } } } }
            else Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                // Something you put together that is on no rack yet can be kept.
                if (r == Rack.Sets && things.none { it.on } && mine.size < Buddy.MINE) Column(Modifier.width(88.dp).clip(RoundedCornerShape(20.dp)).clickable { mine = listOf(now) + mine; Buddy.setMine(c, mine); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(66.dp).padding(6.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.secondaryContainer), Alignment.Center) { Icon(Icons.Rounded.Add, null) }; Text("Keep this", style = MaterialTheme.typography.labelMedium, maxLines = 1) }
                things.forEach { t -> val edge = if (t.on) MaterialTheme.colorScheme.primary else Color.Transparent
                    Column(Modifier.width(88.dp).clip(RoundedCornerShape(20.dp)).border(2.dp, edge, RoundedCornerShape(20.dp)).clickable { wear(t.style) }.semantics(mergeDescendants = true) { selected = t.on; contentDescription = t.name }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        BuddyFace(look, Mood.Happy, Modifier.size(66.dp).padding(4.dp), turned = AHEAD, follows = false, style = t.style, dressing = false)
                        Text(t.name, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } }
            }
        }
        if (rack == Rack.Sets && mine.any { it.sameLook(now) }) TextButton({ mine = mine.filterNot { it.sameLook(now) }; Buddy.setMine(c, mine) }, Modifier.padding(horizontal = 8.dp)) { Text("Take this one off your outfits") }
        OutlinedTextField(name, { name = it.take(Called.MOST) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), label = { Text("Name") }, singleLine = true, shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { Called.set(c, name); name = Called.now; focus.clearFocus(); onWorn() }),
            trailingIcon = if (name.trim() != called) ({ TextButton({ Called.set(c, name); name = Called.now; focus.clearFocus(); onWorn() }) { Text("Save") } }) else null)
    } }
}

/** Him in the light, as big as there is room for. His clothes swing as you push him. */
@Composable
private fun Stage(look: BuddyLook, now: Style, mood: Mood, act: Act, pieces: List<Piece>, rack: Rack, onPart: (Rack?) -> Unit, onNext: (Int) -> Unit) {
    val x = remember { Animatable(0f) }; val move = remember { BuddyMove() }; val scope = rememberCoroutineScope(); val motion = motionOn(); val haptic = LocalHapticFeedback.current
    val part by rememberUpdatedState(onPart); val next by rememberUpdatedState(onNext); val name by Called.flow.collectAsState()
    val worn = pieces.firstOrNull { it.on }?.name ?: "Your own mix"
    Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xFF0B1030), Color(0xFF251A55), Color(now.paint.b).copy(alpha = 0.55f)))), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(236.dp).semantics { contentDescription = "$name, wearing $worn. Tap a part of him to change it"
                customActions = listOf(CustomAccessibilityAction("Next one") { next(1); true }, CustomAccessibilityAction("One before") { next(-1); true }) }
            .pointerInput(Unit) { detectTapGestures { p -> val d = HIM.toPx(); part(Racks.part((p.x - size.width / 2f - x.value) / d, (p.y - size.height * MIDDLE) / d)) } }
            .pointerInput(Unit) {
                val far = 56.dp.toPx(); var at = 0f; var armed = 0
                fun back() { move.vx = 0f; scope.launch { if (motion) x.animateTo(0f, spring(0.45f, 260f)) else x.snapTo(0f) } }
                detectHorizontalDragGestures(onDragStart = { at = x.value; armed = 0 }, onDragCancel = { back() }, onDragEnd = { if (armed != 0) next(armed); back() }) { ch, dx -> ch.consume(); at += dx; move.vx = (dx / density / 9f).coerceIn(-1f, 1f)
                    val on = if (at < -far) 1 else if (at > far) -1 else 0; if (on != armed) { armed = on; if (on != 0) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    // The further, the harder he holds on.
                    val to = at / (1f + abs(at) / (260 * density)); scope.launch { x.snapTo(to) } }
            }) {
            Canvas(Modifier.matchParentSize()) { val m = Offset(size.width / 2f, size.height * MIDDLE); val floor = m.y + HIM.toPx() * 0.53f
                drawPath(Path().apply { moveTo(m.x - 26.dp.toPx(), 0f); lineTo(m.x + 26.dp.toPx(), 0f); lineTo(m.x + HIM.toPx() * 0.72f, floor); lineTo(m.x - HIM.toPx() * 0.72f, floor); close() }, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.04f)), 0f, floor))
                drawOval(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.32f), Color.Transparent), Offset(m.x, floor), HIM.toPx() * 0.72f), Offset(m.x - HIM.toPx() * 0.72f, floor - 14.dp.toPx()), Size(HIM.toPx() * 1.44f, 28.dp.toPx()))
                drawOval(Color.Black.copy(alpha = 0.35f), Offset(m.x + x.value - HIM.toPx() * 0.3f, floor - 6.dp.toPx()), Size(HIM.toPx() * 0.6f, 12.dp.toPx())) }
            BuddyFace(look, mood, Modifier.align(androidx.compose.ui.BiasAlignment(0f, 2 * (236 * MIDDLE - 82) / (236 - 164) - 1)).size(HIM).graphicsLayer { translationX = x.value; rotationZ = x.value / 12.dp.toPx() }, move = move, pep = Buddy.pep.collectAsState().value, act = act)
        }
        Text(worn, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(if (rack == Rack.Manner) "Push him to the side for the next one" else "Tap his head, face, neck or side · push him for the next one", Modifier.padding(horizontal = 16.dp).padding(top = 2.dp, bottom = 12.dp), color = Color.White.copy(alpha = 0.78f), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
}
private val HIM = 164.dp
private const val MIDDLE = 0.56f

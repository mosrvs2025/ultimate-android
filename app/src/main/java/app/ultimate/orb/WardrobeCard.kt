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
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.setProgress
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable

private val AHEAD = Turned()

enum class Rack(val label: String) { Sets("Characters"), Body("Body"), Color("Color"), Skin("Pattern"), Draw("Draw on him"), Eyes("Eyes"), Mouth("Mouth"), Hat("Hat"), Face("Glasses & face"), Neck("Neck & back"), Aura("Aura"), Manner("Personality") }

/** One thing to put on: its name, how he looks with it, and whether that is now. */
internal class Piece(val name: String, val style: Style, val on: Boolean, val mine: Boolean = false)

/** What is on a rack, and where on him a finger is. Pure. */
internal object Racks {
    fun of(r: Rack, now: Style, mine: List<Style> = emptyList()): List<Piece> = when (r) {
        Rack.Sets -> mine.mapIndexed { i, s -> s.copy(temper = now.temper).let { Piece("Mine ${i + 1}", it, it == now, true) } } + Style.SETS.map { (n, s) -> s.copy(temper = now.temper).let { Piece(n, it, it == now) } }
        Rack.Color -> Paint.entries.map { Piece(it.label, now.copy(paint = it, made = now.made.copy(high = -1, low = -1)), it == now.paint && now.made.high < 0 && now.made.low < 0) }
        Rack.Body -> Shape.entries.map { Piece(it.label, now.copy(made = now.made.copy(shape = it)), it == now.made.shape) }
        Rack.Skin -> Skin.entries.map { Piece(it.label, now.copy(made = now.made.copy(skin = it)), it == now.made.skin) }
        Rack.Eyes -> Eyes.entries.map { Piece(it.label, now.copy(made = now.made.copy(eyes = it)), it == now.made.eyes) }
        Rack.Mouth -> Mouth.entries.map { Piece(it.label, now.copy(made = now.made.copy(mouth = it)), it == now.made.mouth) }
        Rack.Aura -> Aura.entries.map { Piece(it.label, now.copy(made = now.made.copy(aura = it)), it == now.made.aura) }
        Rack.Draw -> emptyList()
        Rack.Hat -> Topper.entries.map { Piece(it.label, now.copy(top = it), it == now.top) }
        Rack.Face -> Specs.entries.map { Piece(it.label, now.copy(specs = it), it == now.specs) }
        Rack.Neck -> Neck.entries.map { Piece(it.label, now.copy(neck = it), it == now.neck) }
        Rack.Manner -> Temper.entries.map { Piece(it.label, now.copy(temper = it), it == now.temper) }
    }
    /** The next one along, [by] 1 or -1, round and round. What you put together yourself is on no rack, so the first one comes. */
    fun next(l: List<Piece>, by: Int): Piece? { if (l.isEmpty()) return null; val i = l.indexOfFirst { it.on }; return if (i < 0) l[if (by > 0) 0 else l.lastIndex] else l[Math.floorMod(i + by, l.size)] }
    /** The part of him at ([x], [y]), as shares of him from the middle; null is beside him. */
    fun part(x: Float, y: Float): Rack? = when { hypot(x, y) > 0.62f -> null; y < -0.24f -> Rack.Hat; y > 0.24f && abs(x) < 0.3f -> Rack.Neck; abs(x) > 0.34f -> Rack.Body; y <= 0.06f -> Rack.Eyes; y <= 0.24f -> Rack.Mouth; else -> Rack.Body }
}

/** His dressing room. Touch the part of him you want to change, push him to the side for the next thing, tap again for his trick. */
@Composable
internal fun WardrobeCard(look: BuddyLook, first: Rack = Rack.Sets, onWorn: () -> Unit) {
    val c = LocalContext.current; val kept by Buddy.style.collectAsState(); val now = kept ?: remember { Buddy.style(c) }; val haptic = LocalHapticFeedback.current; val focus = LocalFocusManager.current; val scope = rememberCoroutineScope()
    val act = remember { Act() }; var mood by remember { mutableStateOf(Mood.Calm) }; var busy by remember { mutableIntStateOf(0) }; var mine by remember { mutableStateOf(Buddy.mine(c)) }
    fun wear(s: Style) { Buddy.setStyle(c, s); Fresh.did(c, "wardrobe"); Fresh.did(c, "stage"); haptic.performHapticFeedback(HapticFeedbackType.LongPress); mood = Mood.Happy; busy++; onWorn() }
    LaunchedEffect(busy) { if (busy > 0) { delay(2_600); mood = Mood.Calm } }
    var ink by remember { mutableIntStateOf(2) }; var nib by remember { mutableIntStateOf(1) }
    var rack by remember { mutableStateOf(first) }; val called by Called.flow.collectAsState(); var name by remember(called) { mutableStateOf(called) }; val pieces = remember(rack, now, mine) { Racks.of(rack, now, mine) }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface) { Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box {
            Stage(look, now, mood, act, pieces, rack, pen = if (rack == Rack.Draw) ({ dots -> val a = now.made.art.plus(Line(ink, nib, Art.thin(dots))); Buddy.setStyle(c, now.copy(made = now.made.copy(art = a))); Fresh.did(c, "alfie-draw") }) else null, ink = Color(Art.INKS[ink]), nib = Art.WIDTHS[nib], onPart = { p -> if (p == rack || p == null) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); scope.launch { act.play(now) } } else { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); rack = p } }, onNext = { by -> Racks.next(pieces, by)?.let { wear(it.style) } })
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
            else if (r == Rack.Draw) Pens(ink, nib, now.made.art, onInk = { ink = it }, onNib = { nib = it }) { a -> Buddy.setStyle(c, now.copy(made = now.made.copy(art = a))) }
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
        if (rack == Rack.Color) OwnColours(now) { s -> Buddy.setStyle(c, s); Fresh.did(c, "wardrobe") }
        if (rack == Rack.Sets && mine.any { it.sameLook(now) }) TextButton({ mine = mine.filterNot { it.sameLook(now) }; Buddy.setMine(c, mine) }, Modifier.padding(horizontal = 8.dp)) { Text("Take this one off your outfits") }
        OutlinedTextField(name, { name = it.take(Called.MOST) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), label = { Text("Name") }, singleLine = true, shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { Called.set(c, name); name = Called.now; focus.clearFocus(); onWorn() }),
            trailingIcon = if (name.trim() != called) ({ TextButton({ Called.set(c, name); name = Called.now; focus.clearFocus(); onWorn() }) { Text("Save") } }) else null)
    } }
}

/** Him in the light, as big as there is room for. His clothes swing as you push him. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class) @Composable
private fun Stage(look: BuddyLook, now: Style, mood: Mood, act: Act, pieces: List<Piece>, rack: Rack, pen: ((List<Offset>) -> Unit)?, ink: Color, nib: Float, onPart: (Rack?) -> Unit, onNext: (Int) -> Unit) {
    val x = remember { Animatable(0f) }; val move = remember { BuddyMove() }; val scope = rememberCoroutineScope(); val motion = motionOn(); val haptic = LocalHapticFeedback.current
    val part by rememberUpdatedState(onPart); val next by rememberUpdatedState(onNext); val name by Called.flow.collectAsState(); val draw by rememberUpdatedState(pen); val dots = remember { androidx.compose.runtime.mutableStateListOf<Offset>() }
    val worn = pieces.firstOrNull { it.on }?.name ?: "Your own mix"
    Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xFF0B1030), Color(0xFF251A55), now.low.copy(alpha = 0.55f)))), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(236.dp).semantics { contentDescription = "$name, wearing $worn. Tap a part of him to change it"
                customActions = listOf(CustomAccessibilityAction("Next one") { next(1); true }, CustomAccessibilityAction("One before") { next(-1); true }) }
            .pointerInput(pen != null) { if (pen != null) { fun at(p: Offset) = Offset((p.x - size.width / 2f) / (HIM.toPx() * 0.47f), (p.y - size.height * MIDDLE) / (HIM.toPx() * 0.47f))
                awaitEachGesture { val first = awaitFirstDown(); if (!onHim(at(first.position).x, at(first.position).y)) return@awaitEachGesture; first.consume(); dots.clear(); dots += at(first.position)
                    while (true) { val e = awaitPointerEvent(); val p = e.changes.firstOrNull { it.id == first.id } ?: break; for (h in p.historical) dots += at(h.position); dots += at(p.position); p.consume(); if (!p.pressed) break }; draw?.invoke(dots.toList()); dots.clear() } } }
            .pointerInput(pen != null) { if (pen == null) detectTapGestures { p -> val d = HIM.toPx(); part(Racks.part((p.x - size.width / 2f - x.value) / d, (p.y - size.height * MIDDLE) / d)) } }
            .pointerInput(pen != null) { if (pen != null) return@pointerInput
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
            BuddyFace(look, mood, Modifier.align(androidx.compose.ui.BiasAlignment(0f, 2 * (236 * MIDDLE - 82) / (236 - 164) - 1)).size(HIM).graphicsLayer { translationX = x.value; rotationZ = x.value / 12.dp.toPx() }, move = move, pep = Buddy.pep.collectAsState().value, act = act, turned = if (pen != null) AHEAD else Gaze.now, follows = pen == null)
            // The line you are drawing, until it is on him.
            if (pen != null) Canvas(Modifier.matchParentSize()) { val r = HIM.toPx() * 0.47f; val m = Offset(size.width / 2f, size.height * MIDDLE); if (dots.size > 0) drawPath(Path().apply { dots.forEachIndexed { i, p -> val q = m + p * r; if (i == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y) } }, ink, style = androidx.compose.ui.graphics.drawscope.Stroke(nib * r, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)) }
        }
        Text(worn, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(if (pen != null) "Draw on him with your finger" else if (rack == Rack.Manner) "Push him to the side for the next" else "Tap what you want to change, push for the next", Modifier.padding(horizontal = 16.dp).padding(top = 2.dp, bottom = 12.dp), color = Color.White.copy(alpha = 0.78f), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
}
private val HIM = 164.dp
private const val MIDDLE = 0.56f

/** Colours and widths to draw with, and taking a line back. */
@Composable private fun Pens(ink: Int, nib: Int, art: Art, onInk: (Int) -> Unit, onNib: (Int) -> Unit, onArt: (Art) -> Unit) = Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(Modifier.horizontalScroll(rememberScrollState())) { Art.INKS.forEachIndexed { i, v -> Box(Modifier.size(48.dp).clip(RoundedCornerShape(50)).clickable { onInk(i) }.semantics { selected = i == ink; contentDescription = INK_NAMES[i] }, Alignment.Center) { Box(Modifier.size(if (i == ink) 40.dp else 32.dp).clip(RoundedCornerShape(50)).background(Color(v)).border(if (i == ink) 3.dp else 1.dp, if (i == ink) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(50))) } } }
    Row(verticalAlignment = Alignment.CenterVertically) { listOf("Thin", "Medium", "Thick").forEachIndexed { i, n -> FilterChip(i == nib, { onNib(i) }, { Text(n, maxLines = 1) }, Modifier.padding(end = 6.dp)) } }
    if (art.lines.isNotEmpty()) Row { TextButton({ onArt(art.undo()) }) { Text("Undo") }; TextButton({ onArt(Art()) }) { Text("Wipe it off") } }
    if (art.size > Art.MOST - 60) Text("He's nearly full. Take a line back to add more.", style = MaterialTheme.typography.bodySmall)
}
private val INK_NAMES = listOf("White", "Midnight", "Red", "Orange", "Yellow", "Green", "Turquoise", "Blue", "Purple", "Pink", "Brown", "Gray")

/** Any colour there is: for his top, his bottom and his eyes. */
@Composable private fun OwnColours(now: Style, onStyle: (Style) -> Unit) { var part by remember { mutableIntStateOf(0) }
    val c = when (part) { 0 -> now.high; 1 -> now.low; else -> if (now.made.eye >= 0) Color(0xFF000000 or now.made.eye.toLong()) else Color.White }
    val hsv = remember(c, part) { FloatArray(3).also { android.graphics.Color.colorToHSV(android.graphics.Color.rgb((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()), it) } }; var hue by remember(part) { mutableStateOf(hsv[0]) }; var deep by remember(part) { mutableStateOf(ColourMath.along(hsv[1], hsv[2])) }
    fun put() { val (s, v) = ColourMath.at(deep); val k = android.graphics.Color.HSVToColor(floatArrayOf(hue, s, v)) and 0xFFFFFF; val m = now.made; onStyle(now.copy(made = when (part) { 0 -> m.copy(high = k, low = if (m.low < 0) ColourMath.rgb(now.low) else m.low); 1 -> m.copy(low = k, high = if (m.high < 0) ColourMath.rgb(now.high) else m.high); else -> m.copy(eye = k) })) }
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row { listOf("Top", "Bottom", "Eyes").forEachIndexed { i, n -> FilterChip(i == part, { part = i }, { Text(n, maxLines = 1) }, Modifier.padding(end = 6.dp)) } }
        Bar("Color", hue / 360f, List(13) { Color.hsv(it * 30f % 360f, 0.85f, 1f) }) { hue = (it * 359.9f); put() }
        Bar("Light to dark", deep, List(9) { val (s, v) = ColourMath.at(it / 8f); Color.hsv(hue.coerceIn(0f, 359.9f), s, v) }) { deep = it; put() }
        if (now.made.high >= 0 || now.made.low >= 0 || now.made.eye >= 0) TextButton({ onStyle(now.copy(made = now.made.copy(high = -1, low = -1, eye = -1))) }) { Text("Back to ${now.paint.label}") }
    }
}
/** One strip from white through the full colour to black. */
internal object ColourMath { fun at(t: Float): Pair<Float, Float> = if (t < 0.5f) t * 2 to 1f else 1f to 1f - (t - 0.5f) * 1.8f
    fun along(s: Float, v: Float) = if (v > 0.97f) s / 2 else 0.5f + (1f - v) / 1.8f
    fun rgb(c: Color) = ((c.red * 255).toInt() shl 16) or ((c.green * 255).toInt() shl 8) or (c.blue * 255).toInt() }
@Composable private fun Bar(name: String, at: Float, colours: List<Color>, onAt: (Float) -> Unit) { val to by rememberUpdatedState(onAt)
    Canvas(Modifier.fillMaxWidth().height(48.dp).semantics { contentDescription = name; progressBarRangeInfo = androidx.compose.ui.semantics.ProgressBarRangeInfo(at.coerceIn(0f, 1f), 0f..1f); setProgress { to(it.coerceIn(0f, 1f)); true } }
        .pointerInput(Unit) { awaitEachGesture { val d = awaitFirstDown(); d.consume(); fun x(p: Offset) = ((p.x - 14.dp.toPx()) / (size.width - 28.dp.toPx())).coerceIn(0f, 1f)
            to(x(d.position)); while (true) { val e = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break; to(x(e.position)); e.consume(); if (!e.pressed) break } } }) {
        val h = 26.dp.toPx(); val y = size.height / 2; drawRoundRect(Brush.horizontalGradient(colours), Offset(0f, y - h / 2), Size(size.width, h), androidx.compose.ui.geometry.CornerRadius(h / 2)); val x = 14.dp.toPx() + at.coerceIn(0f, 1f) * (size.width - 28.dp.toPx()); drawCircle(Color.Black.copy(alpha = 0.3f), 17.dp.toPx(), Offset(x, y + 1.dp.toPx())); drawCircle(Color.White, 16.dp.toPx(), Offset(x, y)); drawCircle(if (colours.size == 13) Color.hsv((at * 359.9f).coerceIn(0f, 359.9f), 0.85f, 1f) else colours[(at.coerceIn(0f, 1f) * (colours.size - 1)).toInt()], 12.dp.toPx(), Offset(x, y)) } }

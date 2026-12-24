package app.ultimate.launcher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.motionOn
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

// ---- Sketch: draw a letter, the apps that start with it bloom out -----------------------------------------------------------------------

/**
 * Draw a letter anywhere below the clock and the apps whose name (or a word in it) starts with it bloom out; draw another to narrow it
 * down ("S" then "P" for Spotify). The letter it read is shown big with the next likeliest beside it, so a misread is one tap to fix. A
 * straight swipe up opens search if you chose that in Gestures. Your favourites wait at the bottom while nothing is drawn.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SketchStyle(repo: LauncherRepo, apps: List<HomeApp>, dock: List<HomeApp>, settings: LauncherSettings, onSearch: () -> Unit, modifier: Modifier) {
    val th = LocalLauncherTheme.current
    val look = LocalLook.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val motion = motionOn()
    val scope = rememberCoroutineScope()
    val toys = LocalToys.current
    // A letter it could read falls apart into sparks; one it couldn't just fades.
    var sparks by remember { mutableStateOf(false) }
    val ink = remember { mutableStateListOf<Offset>() }
    val inkAlpha = remember { Animatable(0f) }
    var prefix by remember { mutableStateOf("") }
    var others by remember { mutableStateOf<List<Char>>(emptyList()) }
    var missed by remember { mutableStateOf(false) }
    val found = remember(prefix, apps) { SketchLetters.matches(apps, prefix) }
    fun clear() { prefix = ""; others = emptyList(); missed = false }

    fun finish() {
        val pts = ink.map { SketchLetters.P(it.x, it.y) }
        val up = with(density) { 120.dp.toPx() }
        // With Search chosen for a swipe up, a long, straight stroke upwards is that, not a letter.
        if (settings.swipeUp == GestureAction.Search && pts.size >= 2 && pts.first().y - pts.last().y > up && abs(pts.last().x - pts.first().x) < up * 0.35f) { onSearch(); return }
        if (pts.size < 2 || (pts.maxOf { it.y } - pts.minOf { it.y }).coerceAtLeast(pts.maxOf { it.x } - pts.minOf { it.x }) < with(density) { 24.dp.toPx() }) { missed = true; return }
        // First try the drawn letter as the next one in the name; if that leads nowhere, start again from this letter.
        val next = SketchLetters.nextLetters(apps, prefix)
        var guesses = if (prefix.isNotEmpty()) SketchLetters.guess(pts, 3, next) else emptyList()
        var base = prefix
        if (guesses.isEmpty() || guesses.first().score < 0.55f) { base = ""; guesses = SketchLetters.guess(pts, 3, SketchLetters.nextLetters(apps, "")) }
        val best = guesses.firstOrNull()
        if (best == null || best.score < 0.45f) { missed = true; haptic.performHapticFeedback(HapticFeedbackType.LongPress); return }
        missed = false
        prefix = base + best.letter
        others = guesses.drop(1).map { it.letter }
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    Box(modifier.fillMaxSize().pointerInput(apps, settings.swipeUp) {
        detectDragGestures(
            onDragStart = { p -> sparks = false; ink.clear(); ink.add(p); scope.launch { inkAlpha.snapTo(1f) } },
            onDrag = { change, _ -> ink.add(change.position); change.consume() },
            onDragEnd = { finish(); sparks = !missed && motion; scope.launch { if (motion) inkAlpha.animateTo(0f, tween(650)) else inkAlpha.snapTo(0f); ink.clear() } },
            onDragCancel = { ink.clear() },
        )
    }.semantics { contentDescription = "Draw a letter to find an app" }) {
        // The ink, glowing while you draw and fading after.
        Canvas(Modifier.fillMaxSize().alpha(inkAlpha.value)) {
            if (ink.size < 2) return@Canvas
            if (sparks) {
                val gone = 1f - inkAlpha.value; val every = (ink.size / 70).coerceAtLeast(1)
                for (i in ink.indices step every) for (k in 0..1) {
                    val a = (i * 37 + k * 180) * 0.0174f; val far = (50 + (i * 29 + k * 53) % 90).dp.toPx() * gone
                    drawCircle(if (k == 0) th.a else th.b, (3.5f - 2.5f * gone).dp.toPx(), ink[i] + Offset(kotlin.math.cos(a) * far, kotlin.math.sin(a) * far + 160.dp.toPx() * gone * gone))
                }
                return@Canvas
            }
            val path = Path().apply { moveTo(ink[0].x, ink[0].y); for (i in 1 until ink.size) lineTo(ink[i].x, ink[i].y) }
            drawPath(path, th.a.copy(alpha = 0.25f), style = Stroke(18.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(path, th.a, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        Column(Modifier.fillMaxSize()) {
            if (prefix.isEmpty()) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) { val roomy = maxHeight > 330.dp
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    if (toys != null && roomy) { ToyPaper(toys); Spacer(Modifier.height(18.dp)) } else Text("✍", fontSize = 40.sp, color = look.dim.copy(alpha = 0.6f))
                    Text(if (missed) "Didn't catch that. Try a bigger letter." else "Draw a letter anywhere", color = look.dim, fontSize = 18.sp, fontFamily = look.face, modifier = Modifier.padding(top = 8.dp))
                    Text("Then another to narrow it down", color = look.dim.copy(alpha = 0.7f), fontSize = 13.sp, fontFamily = look.face)
                } }
                if (dock.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(bottom = 18.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    dock.take(5).forEach { AppCell(repo, it, 52.dp * settings.dockIcons.scale, look.iconShape, label = settings.dockLabels) }
                }
            } else {
                // What it read, big, with the next likeliest letters to swap in and a clear button.
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(prefix.uppercase(), color = th.a, fontSize = 54.sp, fontWeight = FontWeight.Light, fontFamily = look.face, modifier = Modifier.semantics { contentDescription = "Letters drawn: $prefix" })
                    Spacer(Modifier.width(14.dp))
                    others.forEach { c ->
                        Text(c.toString(), color = look.fg, fontSize = 18.sp, fontFamily = look.face, textAlign = TextAlign.Center,
                            modifier = Modifier.padding(end = 8.dp).size(40.dp).clip(CircleShape).border(1.dp, look.dim.copy(alpha = 0.5f), CircleShape)
                                .clickable { prefix = prefix.dropLast(1) + c; others = others - c }.padding(top = 8.dp).semantics { contentDescription = "Use $c instead" })
                    }
                    Spacer(Modifier.weight(1f))
                    Text("✕", color = look.dim, fontSize = 20.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.size(44.dp).clip(CircleShape).clickable { clear() }.padding(top = 10.dp).semantics { contentDescription = "Clear" })
                }
                if (missed) Text("Didn't catch that one. Try a bigger letter.", color = th.a, fontSize = 15.sp, fontFamily = look.face, modifier = Modifier.padding(top = 12.dp))
                if (found.isEmpty()) Text("No app starts with \"${prefix.uppercase()}\"", color = look.dim, fontSize = 15.sp, fontFamily = look.face, modifier = Modifier.padding(top = 12.dp))
                FlowRow(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    found.take(20).forEachIndexed { i, a ->
                        val pop = remember(prefix, a.pkg) { Animatable(if (motion) 0f else 1f) }
                        LaunchedEffect(prefix, a.pkg) { if (motion) { kotlinx.coroutines.delay(i * 28L); pop.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) } }
                        AppCell(repo, a, (if (found.size == 1) 76.dp else 56.dp) * settings.drawerIcons.scale, look.iconShape,
                            Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = pop.value.coerceIn(0f, 1f) },
                            onOpen = { repo.launch(a.pkg); clear() })
                    }
                }
                if (found.size > 20) Text("and ${found.size - 20} more: draw the next letter", color = look.dim, fontSize = 13.sp, fontFamily = look.face, modifier = Modifier.padding(top = 10.dp))
            }
        }
    }
}

// ---- Bubbles: a honeycomb of bubbles you pan around, big in the middle ------------------------------------------------------------------

@Composable
internal fun BubblesStyle(repo: LauncherRepo, apps: List<HomeApp>, dock: List<HomeApp>, settings: LauncherSettings, modifier: Modifier) {
    val th = LocalLauncherTheme.current
    val look = LocalLook.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val order = remember(apps, dock) { BubbleMath.order(dock, apps) }
    val cells = remember(order.size) { BubbleMath.spiral(order.size) }
    val bubble = 58.dp * settings.drawerIcons.scale
    val pitchDp = bubble + 12.dp
    val pitch = with(density) { pitchDp.toPx() }
    val limit = BubbleMath.panLimit(order.size, pitch)
    val panX = remember { Animatable(0f) }
    val panY = remember { Animatable(0f) }
    val nearest = BubbleMath.nearest(order.size, pitch, panX.value, panY.value)
    LaunchedEffect(nearest) { if (nearest >= 0) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    val toys = LocalToys.current
    Box(modifier.fillMaxSize()) {
    BoxWithConstraints(Modifier.padding(top = if (toys != null) 84.dp else 0.dp).fillMaxSize().pointerInput(order.size, limit) {
        val tracker = VelocityTracker()
        detectDragGestures(
            onDragStart = { tracker.resetTracking(); scope.launch { panX.stop(); panY.stop() } },
            onDrag = { change, d ->
                tracker.addPosition(change.uptimeMillis, change.position)
                val (x, y) = BubbleMath.clampPan(panX.value + d.x, panY.value + d.y, limit)
                scope.launch { panX.snapTo(x); panY.snapTo(y) }
                change.consume()
            },
            onDragEnd = {
                val v = tracker.calculateVelocity()
                scope.launch { panX.updateBounds(-limit, limit); panX.animateDecay(v.x, exponentialDecay()) }
                scope.launch { panY.updateBounds(-limit, limit); panY.animateDecay(v.y, exponentialDecay()) }
            },
        )
    }) {
        val w = with(density) { maxWidth.toPx() }; val h = with(density) { maxHeight.toPx() - 40.dp.toPx() }
        val cx = w / 2f; val cy = h / 2f
        val radius = min(w, h) / 2f
        val half = with(density) { bubble.toPx() } / 2f
        cells.forEachIndexed { i, c ->
            val (x0, y0) = BubbleMath.position(c, pitch)
            val dx = x0 + panX.value; val dy = y0 + panY.value
            val d = hypot(dx, dy)
            val s = BubbleMath.scale(d, radius)
            if (s <= 0.02f) return@forEachIndexed
            val k = if (d > 0f) BubbleMath.pull(d, radius) / d else 1f
            val x = cx + dx * k; val y = cy + dy * k
            AppCell(repo, order[i], bubble, CircleShape,
                Modifier.offset { IntOffset((x - half).roundToInt(), (y - half).roundToInt()) }.graphicsLayer { scaleX = s; scaleY = s },
                label = false, background = (if (i % 2 == 0) th.a else th.b).copy(alpha = 0.18f))
        }
        order.getOrNull(nearest)?.let { a ->
            Text(a.label, color = look.fg, fontSize = 17.sp, fontFamily = look.face, textAlign = TextAlign.Center, maxLines = 1,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
        }
    }
    if (toys != null) ToyBubbles(toys)
    }
}

// ---- Shelves: apps sorted onto shelves for you -----------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ShelvesStyle(repo: LauncherRepo, apps: List<HomeApp>, dock: List<HomeApp>, settings: LauncherSettings, modifier: Modifier) {
    val th = LocalLauncherTheme.current
    val look = LocalLook.current
    val rows = remember(apps, dock) { ShelfMath.rows(apps, dock, System.currentTimeMillis(), { it.category }) }
    var open by remember { mutableStateOf<String?>(null) }
    val size = 50.dp * settings.drawerIcons.scale
    val toys = LocalToys.current
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (toys != null) item(key = "toys") { ToyShelf(toys) }
        items(rows, key = { it.title }) { row ->
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(row.title.uppercase(), color = th.a, fontSize = 12.sp, letterSpacing = 2.sp, fontFamily = look.face)
                    Spacer(Modifier.width(8.dp))
                    Text("${row.apps.size}", color = look.dim, fontSize = 12.sp, fontFamily = look.face)
                    if (open == row.title) { Spacer(Modifier.weight(1f)); Text("Less", color = th.a, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { open = null }.padding(horizontal = 8.dp, vertical = 4.dp)) }
                }
                Spacer(Modifier.height(8.dp))
                if (open == row.title) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.apps.forEach { AppCell(repo, it, size, look.iconShape) }
                    }
                } else {
                    val (shown, more) = ShelfMath.cut(row.apps, 12)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(shown, key = { it.pkg }) { AppCell(repo, it, size, look.iconShape) }
                        if (more > 0) item {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(size).clip(CircleShape).background(th.a.copy(alpha = 0.18f)).clickable { open = row.title }.semantics { contentDescription = "Show all ${row.apps.size} on ${row.title}" }, contentAlignment = Alignment.Center) {
                                    Text("+$more", color = th.a, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---- Pinch for styles: every home style, live, side by side --------------------------------------------------------------------------------

/**
 * Pinch the home screen and every home style appears side by side, each drawn live with your own apps, colours and clock. Tap one to wear
 * it; Undo puts the old one back. Nothing else about the look changes.
 */
@Composable
internal fun StylePicker(repo: LauncherRepo, apps: List<HomeApp>, favs: List<String>, settings: LauncherSettings, cards: CardData, onPick: (HomeStyle) -> Unit, onClose: () -> Unit) {
    val look = LocalLook.current
    val th = LocalLauncherTheme.current
    // Always dark glass with light text, whatever the look (a light look's own sheet colour would hide the words).
    val fg = androidx.compose.ui.graphics.Color.White; val dim = androidx.compose.ui.graphics.Color(0xFFB8C0CC)
    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xF20A0E14)).clickable(onClick = onClose)) {
        Column(Modifier.fillMaxSize().padding(top = 56.dp, bottom = 32.dp)) {
            Text("Home styles", color = fg, fontSize = 26.sp, fontWeight = FontWeight.Light, fontFamily = look.face, modifier = Modifier.padding(horizontal = 24.dp))
            Text("Each one is your home screen, live. Tap to wear it.", color = dim, fontSize = 14.sp, fontFamily = look.face, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
            val start = HomeStyle.entries.indexOf(settings.homeStyle).coerceAtLeast(0)
            val state = androidx.compose.foundation.lazy.rememberLazyListState(start)
            LazyRow(Modifier.fillMaxWidth().weight(1f).padding(top = 12.dp), state = state, contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                items(HomeStyle.entries, key = { it.name }) { style ->
                    val on = style == settings.homeStyle
                    // Cards land one after another outwards from the one you're wearing, rising and settling with a little bounce.
                    val appear = remember { androidx.compose.animation.core.Animatable(0f) }
                    LaunchedEffect(Unit) {
                        kotlinx.coroutines.delay(kotlin.math.abs(HomeStyle.entries.indexOf(style) - start) * 55L)
                        appear.animateTo(1f, androidx.compose.animation.core.spring(0.62f, androidx.compose.animation.core.Spring.StiffnessLow))
                    }
                    Column(Modifier.width(176.dp).graphicsLayer {
                        val v = appear.value
                        translationY = (1f - v) * 80.dp.toPx(); alpha = v.coerceIn(0f, 1f)
                        val sc = 0.86f + 0.14f * v; scaleX = sc; scaleY = sc
                    }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.clip(RoundedCornerShape(22.dp)).border(if (on) 2.dp else 1.dp, if (on) th.a else dim.copy(alpha = 0.35f), RoundedCornerShape(22.dp))) {
                            HomePreview(repo, apps, favs, settings.copy(homeStyle = style), cards, emptyList(), 176f / 360f, description = "${style.label} home style", onClick = { onPick(style) })
                        }
                        Text(style.label + if (on) "  ·  wearing" else "", color = if (on) th.a else fg, fontSize = 16.sp, fontFamily = look.face, modifier = Modifier.padding(top = 10.dp))
                        Text(style.blurb, color = dim, fontSize = 12.sp, fontFamily = look.face, textAlign = TextAlign.Center, maxLines = 3, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
            Text("Back or tap outside to close", color = dim.copy(alpha = 0.7f), fontSize = 12.sp, fontFamily = look.face, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

/** After a style is picked from the pinch: which one, with Undo, for a few seconds. */
@Composable
internal fun StyleToast(name: String, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    val th = LocalLauncherTheme.current
    val look = LocalLook.current
    Row(modifier.clip(RoundedCornerShape(50)).background(androidx.compose.ui.graphics.Color(0xF20A0E14)).border(1.dp, th.a.copy(alpha = 0.4f), RoundedCornerShape(50)).padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Now wearing $name", color = androidx.compose.ui.graphics.Color.White, fontSize = 14.sp, fontFamily = look.face)
        Spacer(Modifier.width(10.dp))
        Text("Undo", color = th.a, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onUndo).padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

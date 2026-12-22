package app.ultimate.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.motionOn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** One line of the list of every app. [first]: the letter is written beside it, being the first under that letter. */
internal data class AppLine(val letter: Char, val first: Boolean, val app: HomeApp)

internal object AppLines {
    /** Every app under its letter, in one list with no breaks, so scrolling runs from one letter into the next. */
    fun of(apps: List<HomeApp>, sort: AppSort): List<AppLine> =
        LauncherMath.letters(apps).flatMap { c -> LauncherMath.appsFor(apps, c, sort).mapIndexed { i, a -> AppLine(c, i == 0, a) } }

    /** Where each letter starts. */
    fun starts(lines: List<AppLine>): Map<Char, Int> = buildMap { lines.forEachIndexed { i, l -> if (l.first) put(l.letter, i) } }
}

/**
 * Every app, in one list. It comes up under the finger from a swipe up on home, or opens at a letter picked on the rail; either way the whole list is
 * there, so N scrolls on into M and O. Pulled down at its top it follows the finger back out.
 */
@Composable
internal fun AppsSheet(repo: LauncherRepo, apps: List<HomeApp>, favourites: List<HomeApp>, settings: LauncherSettings, drawer: DrawerControl, onSearch: () -> Unit) {
    if (drawer.pull <= 0.001f) return
    val look = LocalLook.current
    val th = LocalLauncherTheme.current
    BackHandler { drawer.hide() }
    val lines = remember(apps, settings.drawerSort) { AppLines.of(apps, settings.drawerSort) }
    val starts = remember(lines) { AppLines.starts(lines) }
    val letters = remember(starts) { starts.keys.toList() }
    // The favourites come first, when it opened at the top.
    val before = if (favourites.isEmpty()) 0 else 1
    val list = rememberLazyListState(initialFirstVisibleItemIndex = drawer.letter?.let { starts[it] }?.let { it + before } ?: 0)
    val scope = rememberCoroutineScope()
    var height by remember { mutableFloatStateOf(1f) }
    // The letter just jumped to stands out until you scroll: near the end of the list it can't always reach the top.
    var jumped by remember { mutableStateOf(drawer.letter) }
    val touched by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(touched) { if (touched) jumped = null }
    val at by remember(lines, before) { derivedStateOf { jumped ?: if (list.canScrollBackward && !list.canScrollForward) letters.lastOrNull() else lines.getOrNull((list.firstVisibleItemIndex - before).coerceAtLeast(0))?.letter } }

    // At the top of the list a pull down moves the sheet instead; pushing back up returns it first, then scrolls on.
    val pull = remember(drawer) {
        object : NestedScrollConnection {
            private var pulling = false
            private fun move(dy: Float) { if (!pulling) { pulling = true; drawer.dragStart(height) }; drawer.dragBy(dy) }
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
                if (source == NestedScrollSource.UserInput && pulling && available.y < 0f && drawer.pull < 1f) { move(available.y); Offset(0f, available.y) } else Offset.Zero
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                if (source == NestedScrollSource.UserInput && available.y > 0f) { move(available.y); Offset(0f, available.y) } else Offset.Zero
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!pulling) return Velocity.Zero
                pulling = false
                val out = drawer.pull < 0.999f
                drawer.release()
                return if (out) available else Velocity.Zero
            }
        }
    }
    LaunchedEffect(drawer.asked) { jumped = drawer.letter; drawer.letter?.let { c -> starts[c]?.let { list.scrollToItem(it + before) } } }
    val bg = if (look.light) Color(0xFFF7F2E8) else Color(0xFF0A0E14)
    Box(Modifier.fillMaxSize().onSizeChanged { height = it.height.toFloat().coerceAtLeast(1f) }
        .graphicsLayer { translationY = (1f - drawer.pull) * size.height; shape = RoundedCornerShape(topStart = 28.dp * (1f - drawer.pull).coerceIn(0f, 1f), topEnd = 28.dp * (1f - drawer.pull).coerceIn(0f, 1f)); clip = drawer.pull < 1f }
        .background(bg)
        .pointerInput(Unit) {
            detectVerticalDragGestures(onDragStart = { drawer.dragStart(size.height.toFloat()) }, onDragEnd = { drawer.release() }, onDragCancel = { drawer.release() }) { c, dy -> c.consume(); drawer.dragBy(dy) }
        }
        .statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp, bottom = 10.dp).size(40.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(look.fg.copy(alpha = 0.3f)))
            Row(Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(50.dp).clip(RoundedCornerShape(25.dp)).background(look.fg.copy(alpha = 0.09f)).clickable(onClick = onSearch).padding(horizontal = 16.dp)
                .semantics(mergeDescendants = true) { contentDescription = "Search or ask" }, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, tint = look.dim)
                Text("Search or ask", color = look.dim, fontSize = 16.sp, fontFamily = look.face, modifier = Modifier.padding(start = 12.dp))
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(Modifier.fillMaxSize().padding(end = RAIL_TOUCH).nestedScroll(pull).semantics { contentDescription = "All apps" }, state = list, contentPadding = PaddingValues(start = 10.dp, top = 8.dp, bottom = 24.dp)) {
                    if (before == 1) item("favourites") {
                        Row(Modifier.fillMaxWidth().padding(start = 10.dp, top = 8.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            favourites.take(5).forEach { a -> AppCell(repo, a, 48.dp, look.iconShape, Modifier.weight(1f), onOpen = { repo.launch(a.pkg); drawer.hide() }) }
                            repeat(5 - favourites.size.coerceAtMost(5)) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    items(lines, key = { it.app.pkg }) { l ->
                        val clear by animateFloatAsState(if (jumped == null || jumped == l.letter) 1f else 0.5f, label = "clear")
                        Row(Modifier.graphicsLayer { alpha = clear }, verticalAlignment = Alignment.CenterVertically) {
                            Text(if (l.first) l.letter.toString() else "", color = th.a, fontSize = 15.sp, fontFamily = look.face, textAlign = TextAlign.Center, modifier = Modifier.width(30.dp))
                            Box(Modifier.weight(1f)) {
                                AppRow(repo, l.app, highlighted = false, delayIndex = 0, onOpen = { repo.launch(l.app.pkg); drawer.hide() }, big = false,
                                    iconScale = settings.drawerIcons.scale, showIcon = settings.drawerShowIcons, arrive = false)
                            }
                        }
                    }
                }
                LetterStrip(letters, at, settings.railTicks, Modifier.align(Alignment.CenterEnd)) { c -> jumped = c; starts[c]?.let { i -> scope.launch { list.scrollToItem(i + before) } } }
            }
        }
    }
}

/** The letter rail beside the whole list: it shows where you are, and a tap or a slide jumps, with the list following under your thumb. */
@Composable
private fun LetterStrip(letters: List<Char>, at: Char?, ticks: Boolean, modifier: Modifier, onLetter: (Char) -> Unit) {
    val motion = motionOn()
    val haptic = LocalHapticFeedback.current
    var down by remember { mutableStateOf(false) }
    var y by remember { mutableFloatStateOf(0f) }
    var height by remember { mutableFloatStateOf(1f) }
    var held by remember { mutableStateOf<Int?>(null) }
    val inset = with(LocalDensity.current) { 22.dp.toPx() }
    val lettersNow by rememberUpdatedState(letters); val go by rememberUpdatedState(onLetter)
    val wave by animateFloatAsState(if (down) 1f else 0f, if (motion) spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow) else spring(1f, 10_000f), label = "wave")
    val follow by animateFloatAsState(y, if (motion) spring(0.45f, Spring.StiffnessMediumLow) else spring(1f, 10_000f), label = "follow")
    val pop = remember { Animatable(1f) }
    LaunchedEffect(held) { if (held != null) { if (ticks) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); if (motion) { pop.snapTo(0.6f); pop.animateTo(1f, spring(Spring.DampingRatioHighBouncy, Spring.StiffnessMedium)) } } }
    Box(modifier.fillMaxHeight().width(110.dp).onSizeChanged { height = it.height.toFloat() }) {
        RailVisual(letters, follow, wave, pop.value, if (down) held?.let(letters::getOrNull) else at, down)
        Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(RAIL_TOUCH).semantics { contentDescription = "Letters: slide to jump" }.pointerInput(Unit) {
            fun pick(to: Float) {
                y = to
                val n = lettersNow.size
                val i = LauncherMath.indexSticky(LauncherMath.position(to, inset, (height - 2 * inset).coerceAtLeast(1f), n), held, n)
                if (i != held) { held = i; lettersNow.getOrNull(i)?.let { go(it) } }
            }
            awaitEachGesture {
                val first = awaitFirstDown(); first.consume()
                down = true; pick(first.position.y)
                while (true) { val c = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break; if (!c.pressed) break; pick(c.position.y); c.consume() }
                down = false; held = null
            }
        })
    }
}

/** Something pulled down out of the way: it follows the finger, then goes ([onAway]) if it was pulled far or fast enough, or springs back. */
internal class PullAway(private val scope: CoroutineScope, private val onAway: () -> Unit) {
    var y by mutableFloatStateOf(0f)
        private set
    private var back: Job? = null
    private var gone = false
    fun by(dy: Float) { back?.cancel(); y = (y + dy).coerceAtLeast(0f) }
    fun release(velocity: Float, far: Float) {
        if (gone || y <= 0f) return
        if (y > far || velocity > 1_200f) { gone = true; onAway() }
        else { back?.cancel(); back = scope.launch { androidx.compose.animation.core.animate(y, 0f, animationSpec = spring(0.8f, Spring.StiffnessMediumLow)) { v, _ -> y = v } } }
    }
    var far = 1f

    /** For a list inside it: what is left of a pull once the list has reached its end moves the whole thing. */
    val scroll = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.y >= 0f || y <= 0f) return Offset.Zero
            val used = available.y.coerceAtLeast(-y); by(used); return Offset(0f, used)
        }
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            if (source == NestedScrollSource.UserInput && available.y > 0f) { by(available.y); Offset(0f, available.y) } else Offset.Zero
        override suspend fun onPreFling(available: Velocity): Velocity { if (y <= 0f) return Velocity.Zero; release(available.y, far); return available }
    }
}

internal fun Modifier.pullAway(p: PullAway) = pointerInput(p) {
    p.far = 110.dp.toPx()
    val speed = VelocityTracker()
    detectVerticalDragGestures(onDragStart = { speed.resetTracking() }, onDragEnd = { p.release(speed.calculateVelocity().y, p.far) }, onDragCancel = { p.release(0f, p.far) }) { c, dy ->
        // Measured by the pull itself: what the finger is over moves with it.
        p.by(dy); c.consume(); speed.addPosition(c.uptimeMillis, Offset(0f, p.y))
    }
}

/** A column that shows only the rows that fit whole, so the last one is never cut in half by the dock. */
@Composable
internal fun WholeRows(gap: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) = Layout(content, modifier) { kids, c ->
    val space = gap.roundToPx()
    val all = kids.map { it.measure(c.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity)) }
    val fit = LauncherMath.whole(all.map { it.height }, space, if (c.hasBoundedHeight) c.maxHeight else Int.MAX_VALUE)
    val shown = all.take(fit)
    layout((shown.maxOfOrNull { it.width } ?: 0).coerceIn(c.minWidth, c.maxWidth), (shown.sumOf { it.height } + space * (fit - 1).coerceAtLeast(0)).coerceIn(c.minHeight, c.maxHeight)) {
        var y = 0
        shown.forEach { it.place(0, y); y += it.height + space }
    }
}

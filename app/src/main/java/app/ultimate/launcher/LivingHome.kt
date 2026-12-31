package app.ultimate.launcher

import app.ultimate.orb.keepClear
import app.ultimate.player.openFrom
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import app.ultimate.core.alive.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.ultimate.core.motionOn
import app.ultimate.inbox.NotificationCatcher
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * The dock along the bottom of home: your own apps (in the order you dragged them), then the ones you open most, then a search bar
 * with the way into Ultimate. Swipe it down and it shrinks to a slim row of small icons; swipe up and it grows back, following the
 * finger. Hold an icon and drag it sideways to move it, drop a learned one among yours to keep it, or drag it up off the dock to take
 * it out. Holding without moving opens its menu. Nothing animates while it sits still, so it costs nothing when you're not touching it.
 */
@Composable
internal fun HomeDock(
    repo: LauncherRepo, pinned: List<String>, smart: List<String>, labels: Map<String, String>, glow: String?,
    onSearch: () -> Unit, onOpenUltimate: () -> Unit, onPick: (replacing: String?) -> Unit, onHeight: (Dp) -> Unit, modifier: Modifier = Modifier,
    onStart: () -> Unit = onOpenUltimate, bar: Boolean = false, onTray: () -> Unit = {},
) {
    val th = LocalLauncherTheme.current
    val look = LocalLook.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val motion = motionOn()

    // How grown the dock is: 0 slim, 1 full. Can be pulled a little past either end and springs back.
    val grow = remember(bar) { Animatable(if (repo.dockOpen() && !bar) 1f else 0f) }
    val g = grow.value.coerceIn(0f, 1f)
    val rangePx = with(density) { 90.dp.toPx() }
    var lastDy by remember { mutableFloatStateOf(0f) }
    fun settle() {
        // Pulling up only ever makes the dock bigger. Search opens from its bar.
        val open = when { lastDy < -1.5f -> true; lastDy > 1.5f -> false; else -> grow.value > 0.5f }
        repo.setDockOpen(open)
        scope.launch { grow.animateTo(if (open) 1f else 0f, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow)) }
    }

    // The row as shown. Kept here and changed at the moment of a drop, so the icons land where they're dropped in the same frame;
    // the saved order catches up a moment later and is the same.
    var order by remember(pinned, smart) { mutableStateOf(pinned.filter { it in labels } to smart.filter { it in labels }) }
    val (mine, learned) = order
    val row = mine + learned

    // The drag: which icon, how far it has moved, and the slot it's over.
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var landing by remember { mutableStateOf<String?>(null) }
    var landFrom by remember { mutableStateOf(Offset.Zero) }
    var landT by remember { mutableFloatStateOf(1f) }
    val iconDp = 38f + 8f * g
    val slotDp = 60f
    val gapDp = 6f
    val slotPx = with(density) { (slotDp + gapDp).dp.toPx() }
    val removePx = with(density) { 64.dp.toPx() }
    val from = dragging?.let { row.indexOf(it) } ?: -1
    val removing = dragging != null && dragY < -removePx
    val over = if (from < 0 || removing) from else DockOrder.target(from, dragX, slotPx, row.size)

    val scroll = rememberScrollState()
    var viewport by remember { mutableIntStateOf(1) }
    // The magnifier: where the finger is along the row, and how far it has swelled.
    var fingerX by remember { mutableFloatStateOf(0f) }
    val held = remember { Animatable(0f) }
    val shape = RoundedCornerShape((24f + 6f * g).dp)

    Column(modifier.fillMaxWidth()
        .onSizeChanged { onHeight(with(density) { it.height.toDp() }) }
        .graphicsLayer {
            // Pulled past an end: the dock stretches a touch, like something elastic.
            val over0 = grow.value - g
            scaleY = 1f + 0.12f * kotlin.math.abs(over0); transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
        }
        // No clip: a lifted icon can be carried up out of the dock to take it out.
        .background(Brush.verticalGradient(listOf(look.fg.copy(alpha = 0.085f), look.fg.copy(alpha = 0.045f))), shape)
        .border(1.dp, Brush.horizontalGradient(listOf(th.a.copy(alpha = 0.32f), th.b.copy(alpha = 0.20f))), shape).pane(0, (24f + 6f * g).dp).sheen(LocalTilt.current, (24f + 6f * g).dp)
        .pointerInput(bar) {
            // A taskbar stays one size.
            if (!bar) detectVerticalDragGestures(onDragStart = { lastDy = 0f }, onDragEnd = { settle() }, onDragCancel = { settle() }) { c, dy ->
                c.consume(); lastDy = dy
                scope.launch { grow.snapTo((grow.value - dy / rangePx).coerceIn(-0.15f, 1.15f)) }
            }
        }
        .semantics { contentDescription = if (bar) "Taskbar" else "Dock. Swipe down to shrink, up to grow." }
        .padding(vertical = (4f + 6f * g).dp)) {
        Row(Modifier.fillMaxWidth().height((iconDp + 22f + 22f * g).dp), verticalAlignment = Alignment.CenterVertically) {
            // Slim: the way into Ultimate sits at the start of the row (it's in the search bar when the dock is grown).
            if (g < 0.99f) Box(Modifier.width((46f * (1f - g)).dp).alpha(1f - g), contentAlignment = Alignment.Center) { UltimateOrb(onStart, onOpenUltimate, if (bar) 34.dp else 30.dp) }
            Box(Modifier.weight(1f).fillMaxHeight().onSizeChanged { viewport = it.width }
                // Only watches: taps, holds, scrolling and dragging go on as they are.
                .pointerInput(motion) {
                    if (motion) awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        fingerX = down.position.x
                        scope.launch { held.animateTo(1f, spring(0.7f, Spring.StiffnessMediumLow)) }
                        while (true) {
                            val c = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                            if (!c.pressed) break
                            fingerX = c.position.x
                        }
                        scope.launch { held.animateTo(0f, spring(0.6f, Spring.StiffnessLow)) }
                    }
                }.fadeEdges(dragging == null), contentAlignment = Alignment.CenterStart) {
                if (row.isEmpty()) Text("Tap + to add apps, or hold one anywhere and pick Move to dock", color = look.dim, fontSize = 12.sp, maxLines = 2,
                    fontFamily = look.face, modifier = Modifier.padding(start = 76.dp, end = 16.dp))
                Row(Modifier.horizontalScroll(scroll, enabled = dragging == null)
                    .drawBehind {
                        // A hairline between your apps and the learned ones.
                        if (mine.isNotEmpty() && learned.isNotEmpty()) {
                            val x = 10.dp.toPx() + mine.size * slotPx - gapDp.dp.toPx() / 2
                            drawLine(look.fg.copy(alpha = 0.18f), Offset(x, size.height * 0.28f), Offset(x, size.height * 0.62f), 1.dp.toPx())
                        }
                    }
                    .padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(gapDp.dp), verticalAlignment = Alignment.CenterVertically) {
                    row.forEachIndexed { i, pkg ->
                        key(pkg) {
                            val isMine = i < mine.size
                            // Make room: the icons between where the dragged one was and where it is now step aside.
                            val shift = when {
                                from < 0 || i == from || removing -> 0f
                                from < over && i in (from + 1)..over -> -slotPx
                                from > over && i in over until from -> slotPx
                                else -> 0f
                            }
                            val shiftA = remember { Animatable(0f) }
                            LaunchedEffect(shift, dragging) { if (dragging == null) shiftA.snapTo(0f) else shiftA.animateTo(shift, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) }
                            val enter = remember { Animatable(if (motion) 0f else 1f) }
                            LaunchedEffect(Unit) { if (motion) { delay(40L * i.coerceAtMost(8)); enter.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow)) } }
                            Box(Modifier.zIndex(if (pkg == dragging) 2f else 0f).graphicsLayer {
                                val lifted = pkg == dragging
                                // The magnifier, like the old Mac dock: the icon under the finger is biggest, its neighbours swell with it, and icons shrink and
                                // fade as they leave at an end. Off while an icon is being moved.
                                val centre = 10.dp.toPx() + i * slotPx + slotDp.dp.toPx() / 2 - scroll.value
                                val lens = motion && dragging == null
                                val edge = if (!lens) 1f else DockLens.edge((centre - slotPx * 0.3f) / slotPx, (viewport - centre - slotPx * 0.3f) / slotPx, scroll.value / slotPx, (scroll.maxValue.coerceAtMost(100_000) - scroll.value) / slotPx)
                                val places = (centre - fingerX) / slotPx
                                val swell = if (lens) held.value else 0f
                                val s = (if (lifted) 1.18f else DockLens.scale(edge, places, swell)) * (0.5f + 0.5f * enter.value)
                                scaleX = s; scaleY = s; alpha = enter.value.coerceIn(0f, 1f) * (if (lifted && removing) 0.55f else 1f) * (0.35f + 0.65f * ((edge - DockLens.SMALL) / (1f - DockLens.SMALL)).coerceIn(0f, 1f))
                                when {
                                    lifted -> { translationX = dragX; translationY = dragY.coerceAtMost(12.dp.toPx()) }
                                    pkg == landing -> { translationX = landFrom.x * (1f - landT); translationY = landFrom.y * (1f - landT) }
                                    else -> translationX = if (dragging == null) 0f else shiftA.value
                                }
                            }) {
                                DockSlot(repo, pkg, labels[pkg] ?: pkg, isMine, pkg == glow, iconDp.dp, g, removing && pkg == dragging,
                                    onLift = { dragging = pkg; dragX = 0f; dragY = 0f; landing = null; haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                                    onMove = { dx, dy -> dragX += dx; dragY += dy },
                                    onDrop = { moved ->
                                        val f = row.indexOf(pkg)
                                        if (!moved || f < 0) { dragging = null; return@DockSlot false }
                                        if (dragY < -removePx) {
                                            // Dragged up off the dock: out it goes.
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            order = (mine - pkg) to (learned - pkg)
                                            dragging = null
                                            if (isMine) repo.unpinFromDock(pkg) else repo.hideFromDock(pkg)
                                        } else {
                                            val t = DockOrder.target(f, dragX, slotPx, row.size)
                                            val newMine = DockOrder.drop(mine, learned, f, t)
                                            val lowest = with(density) { 12.dp.toPx() }
                                            landFrom = Offset(dragX - (t - f) * slotPx, dragY.coerceAtMost(lowest))
                                            landing = pkg; landT = 0f
                                            if (newMine != mine) {
                                                val rest = (row - newMine.toSet())
                                                order = newMine to rest
                                                repo.setDockPinned(newMine)
                                            } else landFrom = Offset(dragX, dragY.coerceAtMost(lowest))
                                            dragging = null
                                            scope.launch { androidx.compose.animation.core.animate(0f, 1f, animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)) { v, _ -> landT = v } }
                                        }
                                        true
                                    },
                                    onPick = { onPick(pkg) })
                            }
                        }
                    }
                    // Add an app of your choice.
                    Column(Modifier.width(slotDp.dp).clip(RoundedCornerShape(16.dp)).clickable { onPick(null) }.semantics { contentDescription = "Add an app to the dock" },
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(iconDp.dp).clip(CircleShape).border(1.dp, look.fg.copy(alpha = 0.25f), CircleShape), contentAlignment = Alignment.Center) {
                            androidx.compose.material3.Icon(Icons.Rounded.Add, null, tint = look.fg.copy(alpha = 0.7f), modifier = Modifier.size((18f + 4f * g).dp))
                        }
                        if (g > 0.02f) Text("Add", color = look.fg.copy(alpha = 0.6f * g), fontSize = 10.sp, fontFamily = look.face, lineHeight = 12.sp, modifier = Modifier.padding(top = (3f * g).dp).height((14f * g).dp))
                    }
                }
                // While dragging up far enough, say what letting go will do.
                if (removing) Text(if (dragging in mine) "Let go to unpin" else "Let go to remove", color = look.fg, fontSize = 12.sp, fontFamily = look.face,
                    modifier = Modifier.align(Alignment.TopCenter).clip(RoundedCornerShape(50)).background(look.fg.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 3.dp))
            }
            // A taskbar ends in the time and battery (search is in Start). Slim: search is one tap at the end.
            if (bar) TaskTray(onTray)
            else if (g < 0.99f) Box(Modifier.width((46f * (1f - g)).dp).alpha(1f - g), contentAlignment = Alignment.Center) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(look.fg.copy(alpha = 0.08f)).clickable(onClick = onSearch).semantics { contentDescription = "Search" }, contentAlignment = Alignment.Center) {
                    androidx.compose.material3.Icon(Icons.Rounded.Search, null, tint = look.fg.copy(alpha = 0.8f), modifier = Modifier.size(20.dp))
                }
            }
        }
        // Grown: the search bar, with the way into Ultimate at its start.
        if (g > 0.01f) Row(Modifier.padding(horizontal = 10.dp).padding(top = (2f * g).dp).fillMaxWidth().height((46f * g).dp).alpha(g)
            .clip(RoundedCornerShape(23.dp)).background(look.fg.copy(alpha = 0.07f)).clickable(onClick = onSearch)
            .semantics { contentDescription = "Search or ask" }.padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            UltimateOrb(onStart, onOpenUltimate, 32.dp)
            Spacer(Modifier.width(12.dp))
            androidx.compose.material3.Icon(Icons.Rounded.Search, null, tint = look.fg.copy(alpha = 0.55f), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Search or ask", color = look.fg.copy(alpha = 0.55f), fontSize = 15.sp, fontFamily = look.face, maxLines = 1, modifier = Modifier.weight(1f))
            val here = androidx.compose.ui.platform.LocalContext.current
            if (remember { app.ultimate.voice.VoiceActivity.here(here) }) Box(Modifier.size(46.dp).clip(CircleShape).clickable { app.ultimate.voice.VoiceActivity.open(here) }.semantics { contentDescription = "Talk to Ultimate" }, contentAlignment = Alignment.Center) {
                androidx.compose.material3.Icon(Icons.Rounded.Mic, null, tint = look.fg.copy(alpha = 0.8f), modifier = Modifier.size(22.dp))
            }
        }
    }
}

/** Start: a small orb in the accent colours. Tap for the Start menu, hold for Ultimate itself. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UltimateOrb(onStart: () -> Unit, onUltimate: () -> Unit, size: Dp) {
    Box(Modifier.size(size).clip(CircleShape).combinedClickable(onClickLabel = "Open the Start menu", onLongClickLabel = "Open Ultimate", onLongClick = onUltimate, onClick = onStart)
        .semantics { contentDescription = "Start" }, contentAlignment = Alignment.Center) { OrbDot(size) }
}

@Composable
internal fun OrbDot(size: Dp) {
    val th = LocalLauncherTheme.current
    Box(Modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(th.a, th.b))), contentAlignment = Alignment.Center) {
        Box(Modifier.size(size * 0.36f).clip(CircleShape).background(Color.White.copy(alpha = 0.85f)))
    }
}

/** Icons fade out at the dock's ends instead of being cut off by its edge. */
private fun Modifier.fadeEdges(on: Boolean): Modifier = if (!on) this else graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val f = (18.dp.toPx() / size.width).coerceIn(0f, 0.2f)
        drawRect(Brush.horizontalGradient(0f to Color.Transparent, f to Color.Black, 1f - f to Color.Black, 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
    }

/**
 * One icon in the dock. Tap opens it. Hold: it lifts, and [onMove] follows the finger until it's let go ([onDrop], told whether it
 * moved; it returns whether the drop was used). Held and let go in place opens the menu.
 */
@Composable
private fun DockSlot(
    repo: LauncherRepo, pkg: String, label: String, mine: Boolean, glowing: Boolean, iconSize: Dp, g: Float, doomed: Boolean,
    onLift: () -> Unit, onMove: (Float, Float) -> Unit, onDrop: (moved: Boolean) -> Boolean, onPick: () -> Unit,
) {
    val th = LocalLauncherTheme.current; val leaving = LocalLeaving.current
    androidx.compose.runtime.DisposableEffect(pkg, leaving) { onDispose { leaving?.icons?.remove(pkg) } }
    val look = LocalLook.current
    var icon by remember(pkg) { mutableStateOf(repo.icon(pkg)) }
    LaunchedEffect(pkg) { if (icon == null) icon = repo.loadIcon(pkg) }
    val inPx = androidx.compose.ui.platform.LocalDensity.current
    // It landed here: the place gives a bit.
    val bounce = remember { Animatable(1f) }; val landings = leaving?.caught?.takeIf { it.first == pkg }?.second ?: 0; val atFirst = remember { landings }
    LaunchedEffect(landings) { if (landings != 0 && landings != atFirst) { bounce.snapTo(0.78f); bounce.animateTo(1f, spring(0.38f, 420f)) } }
    var menu by remember { mutableStateOf(false) }
    var down by remember { mutableStateOf(false) }
    val press = remember { Animatable(1f) }
    LaunchedEffect(down) { press.animateTo(if (down) 0.94f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)) }
    val lift by rememberUpdatedState(onLift); val move by rememberUpdatedState(onMove); val drop by rememberUpdatedState(onDrop)
    Box {
        Column(Modifier.width(60.dp).graphicsLayer { scaleX = press.value; scaleY = press.value }
            .pointerInput(pkg) {
                awaitEachGesture {
                    val first = awaitFirstDown(requireUnconsumed = false)
                    down = true
                    var cancelled = false
                    val done = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        val up = waitForUpOrCancellation()
                        if (up == null) cancelled = true else up.consume()
                        true
                    }
                    if (done == true) { down = false; if (!cancelled) repo.launch(pkg); return@awaitEachGesture }
                    // Held: lift it and follow the finger.
                    down = false
                    lift()
                    var travelled = 0f
                    while (true) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull { it.id == first.id } ?: break
                        if (!c.pressed) { c.consume(); break }
                        val d = c.positionChange()
                        travelled += kotlin.math.abs(d.x) + kotlin.math.abs(d.y)
                        move(d.x, d.y)
                        c.consume()
                    }
                    val moved = travelled > viewConfiguration.touchSlop
                    drop(moved)
                    if (!moved) menu = true
                }
            }
            .semantics { contentDescription = label + (if (glowing) ", usual for now" else "") + (if (mine) ", in your dock" else "") }
            .padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(iconSize + 8.dp).onGloballyPositioned {
                // Only a place that can be seen is one to land in: the rest of the row is out of sight past the side.
                val seen = it.boundsInRoot(); if (seen.width >= it.size.width * 0.7f && seen.height >= it.size.height * 0.7f) leaving?.icons?.set(pkg, seen.deflate(with(inPx) { 4.dp.toPx() })) else leaving?.icons?.remove(pkg)
            }.graphicsLayer { alpha = if (leaving?.flying == pkg && leaving.icons[pkg] != null) 0f else 1f; scaleX = bounce.value; scaleY = bounce.value }, contentAlignment = Alignment.Center) {
                // The app for this hour: a still ring in the accent colours (no endless animation, so no battery spent on it).
                if (glowing) Box(Modifier.size(iconSize + 8.dp).clip(CircleShape).border(2.dp, Brush.sweepGradient(listOf(th.a, th.b, th.a)), CircleShape)
                    .background(Brush.radialGradient(listOf(th.a.copy(alpha = 0.28f), th.a.copy(alpha = 0f)))))
                if (doomed) Box(Modifier.size(iconSize + 8.dp).clip(CircleShape).background(Color(0x55FF5A5A)))
                AppIcon(icon, iconSize, look.iconShape, label, th)
            }
            if (g > 0.02f) Text(label, color = look.fg.copy(alpha = 0.82f * g), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, fontFamily = look.face, lineHeight = 12.sp, modifier = Modifier.padding(top = (3f * g).dp).height((14f * g).dp))
        }
        DropdownMenu(menu, { menu = false }) {
            if (mine) DropdownMenuItem({ Text("Unpin from the dock") }, { repo.unpinFromDock(pkg); menu = false })
            else DropdownMenuItem({ Text("Keep in the dock") }, { repo.pinToDock(pkg, repo.dockPinned.value.size); menu = false })
            DropdownMenuItem({ Text("Replace with…") }, { menu = false; onPick() })
            if (!mine) DropdownMenuItem({ Text("Don't show in the dock") }, { repo.hideFromDock(pkg); menu = false })
            DropdownMenuItem({ Text("App info") }, { repo.appInfo(pkg); menu = false })
        }
    }
}

/**
 * Choose an app for the dock: every app, with a filter box. With [replacing] set, the choice takes that app's place.
 */
@Composable
internal fun DockPicker(repo: LauncherRepo, apps: List<HomeApp>, replacing: String?, onClose: () -> Unit) {
    val look = LocalLook.current
    val pinned by repo.dockPinned.collectAsState()
    var q by remember { mutableStateOf("") }
    val shown = remember(q, apps, pinned) { (if (q.isBlank()) apps.sortedBy { it.label.lowercase() } else LauncherMath.search(apps, q)).filter { it.pkg !in pinned } }
    androidx.activity.compose.BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().background(look.sheet).statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (replacing != null) "Replace with…" else "Add to the dock", color = look.fg, fontSize = 22.sp, fontFamily = look.face, modifier = Modifier.weight(1f))
            Text("Done", color = LocalLauncherTheme.current.a, fontSize = 16.sp, modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClose).padding(horizontal = 14.dp, vertical = 8.dp))
        }
        androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(shown, key = { it.pkg }) { a ->
                AppRow(repo, a, highlighted = false, delayIndex = 0, onOpen = {
                    val list = repo.dockPinned.value
                    val at = replacing?.let { r -> list.indexOf(r) }?.takeIf { it >= 0 }
                    if (at != null) repo.setDockPinned(list.toMutableList().apply { set(at, a.pkg) })
                    else { if (replacing != null) repo.hideFromDock(replacing); repo.pinToDock(a.pkg) }
                    onClose()
                }, big = false, iconScale = 1f)
            }
        }
        app.ultimate.core.LiquidInput(q, { q = it }, "Find an app", { shown.firstOrNull()?.let { a -> if (replacing == null) repo.pinToDock(a.pkg); onClose() } },
            Modifier.padding(vertical = 12.dp), sendLabel = "Add")
    }
}

internal val DOCK_HEIGHT = 84.dp


/**
 * The live line under the date (see [LiveLine]): what's playing, with a tap to pause or play and a hold to open the player; else
 * charging and when it'll be full; else tonight's alarm. It listens only while the home screen is on screen, and only to events
 * Android sends anyway (music changes, battery changes), so it never polls.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LiveLineView(repo: LauncherRepo, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val look = LocalLook.current
    val th = LocalLauncherTheme.current
    val owner = LocalLifecycleOwner.current
    var playing by remember { mutableStateOf(repo.playingFixed) }
    val homeRoom = LocalHomeRoom.current
    androidx.compose.runtime.LaunchedEffect(playing?.playing) { homeRoom?.music = playing?.playing == true }
    androidx.compose.runtime.DisposableEffect(homeRoom) { onDispose { homeRoom?.music = false } }
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var art by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var charging by remember { mutableStateOf<LiveLine.Charging?>(null) }
    var alarm by remember { mutableStateOf<Long?>(null) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val app = context.applicationContext
            // Music: only with notification access (already given for Inbox); never asked for here.
            val msm = app.getSystemService(MediaSessionManager::class.java)
            val component = ComponentName(app, NotificationCatcher::class.java)
            var watched: MediaController? = null
            val callback = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) { playing = watched?.let { read(it) } }
                override fun onMetadataChanged(metadata: android.media.MediaMetadata?) { playing = watched?.let { read(it) }; art = artOf(metadata) }
                override fun onSessionDestroyed() { playing = null; controller = null; art = null }
            }
            fun pick(list: List<MediaController>?) {
                watched?.unregisterCallback(callback)
                val c = list.orEmpty().firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list.orEmpty().firstOrNull { it.metadata != null }
                watched = c; controller = c
                c?.registerCallback(callback, android.os.Handler(android.os.Looper.getMainLooper()))
                playing = c?.let { read(it) } ?: repo.playingFixed
                art = artOf(c?.metadata)
            }
            val sessions = MediaSessionManager.OnActiveSessionsChangedListener { pick(it) }
            val music = runCatching { msm.addOnActiveSessionsChangedListener(sessions, component); pick(msm.getActiveSessions(component)); true }.getOrDefault(false)
            // Battery: the sticky broadcast Android sends on every change; read right away and then on each one.
            val bm = app.getSystemService(BatteryManager::class.java)
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, i: Intent?) {
                    val plugged = (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
                    val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                    val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.takeIf { it > 0 } ?: 100
                    charging = if (!plugged || level < 0) null else {
                        val left = runCatching { bm.computeChargeTimeRemaining() }.getOrDefault(-1L)
                        LiveLine.Charging(level * 100 / scale, if (left > 0) System.currentTimeMillis() + left else null)
                    }
                    now = System.currentTimeMillis()
                }
            }
            runCatching { androidx.core.content.ContextCompat.registerReceiver(app, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED) }
            try {
                while (true) {
                    // The alarm and the clock for "in 7 h": once a minute while home is showing.
                    alarm = runCatching { app.getSystemService(android.app.AlarmManager::class.java).nextAlarmClock?.triggerTime }.getOrNull()
                    now = System.currentTimeMillis()
                    delay(60_000)
                }
            } finally {
                runCatching { app.unregisterReceiver(receiver) }
                if (music) runCatching { msm.removeOnActiveSessionsChangedListener(sessions) }
                watched?.unregisterCallback(callback)
            }
        }
    }

    val fmt = remember { android.text.format.DateFormat.getTimeFormat(context) }
    val hour = java.util.Calendar.getInstance().apply { timeInMillis = now }.get(java.util.Calendar.HOUR_OF_DAY)
    val line = LiveLine.pick(playing, charging, alarm, now, hour) { fmt.format(java.util.Date(it)) } ?: return
    val haptic = LocalHapticFeedback.current
    val p = playing
    if (line is LiveLine.Music && p != null) { MusicCard(repo, controller, p, art, modifier); return }
    val enter = remember(line::class) { Animatable(0f) }
    LaunchedEffect(line::class) { enter.animateTo(1f, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow)) }
    val tint = when (line) { is LiveLine.Music -> th.a; is LiveLine.Power -> look.ok; is LiveLine.Alarm -> th.b }
    Text(line.text, color = look.fg.copy(alpha = 0.86f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face,
        modifier = modifier.alpha(enter.value.coerceIn(0f, 1f)).graphicsLayer { translationY = (1f - enter.value) * 12f }
            .clip(RoundedCornerShape(50))
            .background(Brush.horizontalGradient(listOf(tint.copy(alpha = 0.16f), tint.copy(alpha = 0.04f))))
            .combinedClickable(
                onClick = {
                    val c = controller
                    if (line is LiveLine.Music && c != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (line.playing) c.transportControls.pause() else c.transportControls.play()
                    }
                },
                onLongClick = { if (line is LiveLine.Music) repo.launch(line.pkg) })
            .padding(horizontal = 12.dp, vertical = 6.dp))
}

private fun read(c: MediaController): LiveLine.Playing? {
    val m = c.metadata ?: return null
    val title = m.getString(android.media.MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() } ?: return null
    val artist = m.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST) ?: m.getString(android.media.MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
    return LiveLine.Playing(title, artist, c.playbackState?.state == PlaybackState.STATE_PLAYING, c.packageName)
}

private fun artOf(m: android.media.MediaMetadata?): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
    val b = m?.getBitmap(android.media.MediaMetadata.METADATA_KEY_ART) ?: m?.getBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART)
        ?: m?.getBitmap(android.media.MediaMetadata.METADATA_KEY_DISPLAY_ICON) ?: return null
    // Kept small: it's drawn at about 80 dp, and a full-size cover would sit in memory for nothing.
    val side = 360
    (if (b.width > side || b.height > side) android.graphics.Bitmap.createScaledBitmap(b, side, side * b.height / b.width.coerceAtLeast(1), true) else b).asImageBitmap()
}.getOrNull()

/**
 * What's playing, as a card: the cover, the title, who it's by, how far through it is, and the controls. Swipe it sideways for the next
 * or previous song; tap it to open the player. Its colour comes from the cover. The progress bar moves once a second, and only while
 * the song plays and home is on screen.
 */
@Composable
internal fun MusicCard(repo: LauncherRepo, c: MediaController?, p: LiveLine.Playing, art: androidx.compose.ui.graphics.ImageBitmap?, modifier: Modifier) {
    val look = LocalLook.current
    val th = LocalLauncherTheme.current
    val context = LocalContext.current
    val motion = motionOn()
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val owner = LocalLifecycleOwner.current
    val started by owner.lifecycle.currentStateFlow.collectAsState()
    // The cover's colour: the whole picture squeezed to one pixel (cheap, and done once per cover).
    val tint = remember(art) {
        art?.let { a -> runCatching { Color(android.graphics.Bitmap.createScaledBitmap(a.asAndroidBitmap(), 1, 1, true).getPixel(0, 0)) }.getOrNull() }
            ?.let { lift(it) } ?: th.a
    }
    var tick by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(p.playing, started.isAtLeast(Lifecycle.State.STARTED)) {
        while (p.playing && started.isAtLeast(Lifecycle.State.STARTED)) { tick = android.os.SystemClock.elapsedRealtime(); delay(1_000) }
    }
    val st = c?.playbackState
    val duration = c?.metadata?.getLong(android.media.MediaMetadata.METADATA_KEY_DURATION) ?: 0L
    val pos = TrackTime.position(st?.position ?: 0L, st?.lastPositionUpdateTime ?: 0L, st?.playbackSpeed ?: 1f, p.playing, tick, duration)
    val frac by androidx.compose.animation.core.animateFloatAsState(TrackTime.fraction(pos, duration), androidx.compose.animation.core.tween(900), label = "track")
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow)) }
    // Swiping sideways: follows the finger, then skips once far enough and springs back.
    val swipe = remember { Animatable(0f) }
    val skipPx = with(density) { 72.dp.toPx() }
    val shape = RoundedCornerShape(22.dp)
    Box(modifier.widthIn(max = 460.dp).fillMaxWidth().keepClear().alpha(enter.value.coerceIn(0f, 1f)).graphicsLayer { translationY = (1f - enter.value) * 16f }
        .background(Brush.horizontalGradient(listOf(tint.copy(alpha = 0.30f), tint.copy(alpha = 0.10f), look.fg.copy(alpha = 0.04f))), shape)
        .border(1.dp, Brush.horizontalGradient(listOf(tint.copy(alpha = 0.45f), tint.copy(alpha = 0.12f))), shape)
        .clip(shape).sheen(LocalTilt.current, 22.dp)
        .pointerInput(c) {
            detectHorizontalDragGestures(
                onDragEnd = {
                    val v = swipe.value
                    if (v < -skipPx) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); c?.transportControls?.skipToNext() }
                    else if (v > skipPx) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); c?.transportControls?.skipToPrevious() }
                    scope.launch { swipe.animateTo(0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) }
                },
                onDragCancel = { scope.launch { swipe.animateTo(0f) } },
            ) { ch, dx -> ch.consume(); scope.launch { swipe.snapTo((swipe.value + dx * 0.7f).coerceIn(-skipPx * 1.6f, skipPx * 1.6f)) } }
        }
        .clickable { if (runCatching { c?.sessionActivity?.openFrom(context) }.getOrNull() != true) repo.launch(p.pkg) }
        .semantics { contentDescription = "Playing ${p.title}" + (p.artist?.let { " by $it" } ?: "") + ". Swipe for next or previous; tap to open the player." }) {
        // What letting go will do, revealed behind the card as it slides.
        val reveal = (kotlin.math.abs(swipe.value) / skipPx).coerceIn(0f, 1f)
        if (reveal > 0.05f) androidx.compose.material3.Icon(if (swipe.value < 0) Icons.Rounded.SkipNext else Icons.Rounded.SkipPrevious, null,
            tint = look.fg.copy(alpha = reveal), modifier = Modifier.align(if (swipe.value < 0) Alignment.CenterEnd else Alignment.CenterStart).padding(horizontal = 18.dp).size(26.dp))
        val from = remember(p.pkg) { runCatching { context.packageManager.let { it.getApplicationLabel(it.getApplicationInfo(p.pkg, 0)).toString() } }.getOrNull() }
        val slide = Modifier.graphicsLayer { translationX = swipe.value; alpha = 1f - 0.5f * reveal }
        val toggle = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); if (p.playing) c?.transportControls?.pause() else c?.transportControls?.play(); Unit }
        // A video's picture is wide, a record's cover is square: each is shown whole.
        // Short of room it is one line too, with an arrow to open it out again.
        val room = LocalHomeRoom.current
        val small = p.playing && room?.musicSmall == true
        val full = p.playing && !small
        val wide = art != null && art.width > art.height * 1.25f
        // Playing, it opens out: the whole title, who made it, how far along (drag it), and the keys. Paused, it folds to one line.
        Column(slide.animateContentSize(if (motion) spring(0.8f, Spring.StiffnessMediumLow) else androidx.compose.animation.core.snap()).padding(if (full) 12.dp else if (small) 8.dp else 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val tall = if (full) 72.dp else if (small) 40.dp else 48.dp
                Box(Modifier.size(if (wide) tall * 1.55f else tall, tall).clip(RoundedCornerShape(14.dp)).background(tint.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                    if (art != null) androidx.compose.foundation.Image(art, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else androidx.compose.material3.Icon(Icons.Rounded.MusicNote, null, tint = look.fg.copy(alpha = 0.8f))
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    if (full && from != null) Text(from, color = tint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                    Text(p.title, color = look.fg, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, maxLines = if (full) 2 else 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                    val by = listOfNotNull(if (!p.playing) "Paused" else null, p.artist?.takeIf { it.isNotBlank() }).joinToString(" · ")
                    if (by.isNotEmpty()) Text(by, color = look.fg.copy(alpha = 0.65f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                }
                if (!full) PlayKey(p.playing, 42.dp, toggle)
                if (small) MediaKey(Icons.Rounded.KeyboardArrowDown, "Show all of the player", 48.dp) { room?.musicOpen = true }
            }
            if (full) {
                if (duration > 0) SeekBar(frac, duration, tint, canSeek = ((st?.actions ?: 0L) and PlaybackState.ACTION_SEEK_TO) != 0L, Modifier.padding(top = 6.dp)) { c?.transportControls?.seekTo(it); tick = android.os.SystemClock.elapsedRealtime() }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (duration > 0) TrackTime.label(pos) else "", color = look.fg.copy(alpha = 0.6f), fontSize = 12.sp, fontFamily = look.face, modifier = Modifier.weight(1f))
                    MediaKey(Icons.Rounded.SkipPrevious, "Previous", 44.dp) { c?.transportControls?.skipToPrevious() }
                    PlayKey(true, 48.dp, toggle)
                    MediaKey(Icons.Rounded.SkipNext, "Next", 44.dp) { c?.transportControls?.skipToNext() }
                    Text(if (duration > 0) TrackTime.label(duration) else "", color = look.fg.copy(alpha = 0.6f), fontSize = 12.sp, textAlign = TextAlign.End, fontFamily = look.face, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PlayKey(playing: Boolean, size: Dp, onClick: () -> Unit) {
    val look = LocalLook.current
    Box(Modifier.padding(horizontal = 6.dp).size(size).clip(CircleShape).background(look.fg.copy(alpha = 0.92f)).clickable(onClick = onClick)
        .semantics { contentDescription = if (playing) "Pause" else "Play" }, contentAlignment = Alignment.Center) {
        androidx.compose.material3.Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = if (look.light) Color.White else Color(0xFF0A0E14), modifier = Modifier.size(size * 0.56f))
    }
}

/** How far through it is. Drag or tap to go somewhere else in it, when the player allows that; the time you would land on shows while you drag. */
@Composable
private fun SeekBar(at: Float, duration: Long, tint: Color, canSeek: Boolean, modifier: Modifier, onSeek: (Long) -> Unit) {
    val look = LocalLook.current
    var going by remember { mutableStateOf<Float?>(null) }
    val seek by rememberUpdatedState(onSeek)
    val f = going ?: at
    Box(modifier.fillMaxWidth().height(24.dp).then(if (!canSeek) Modifier else Modifier.pointerInput(duration) {
        awaitEachGesture {
            val down = awaitFirstDown(); down.consume()
            going = (down.position.x / size.width).coerceIn(0f, 1f)
            while (true) {
                val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                c.consume()
                if (!c.pressed) { going?.let { seek((it * duration).toLong()) }; break }
                going = (c.position.x / size.width).coerceIn(0f, 1f)
            }
            going = null
        }
    }).semantics { contentDescription = "${TrackTime.label((f * duration).toLong())} of ${TrackTime.label(duration)}" }.drawBehind {
        val h = (if (going != null) 7.dp else 4.dp).toPx(); val y = size.height / 2 - h / 2; val r = androidx.compose.ui.geometry.CornerRadius(h / 2)
        drawRoundRect(look.fg.copy(alpha = 0.16f), Offset(0f, y), androidx.compose.ui.geometry.Size(size.width, h), r)
        drawRoundRect(tint, Offset(0f, y), androidx.compose.ui.geometry.Size(size.width * f, h), r)
        if (canSeek) drawCircle(look.fg, (if (going != null) 8.dp else 5.dp).toPx(), Offset((size.width * f).coerceIn(5.dp.toPx(), size.width - 5.dp.toPx()), size.height / 2))
    }) {
        going?.let { g -> Text(TrackTime.label((g * duration).toLong()), color = look.fg, fontSize = 12.sp, fontFamily = look.face, modifier = Modifier.align(androidx.compose.ui.BiasAlignment(g * 2 - 1, -4f))) }
    }
}

@Composable
private fun MediaKey(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, size: Dp, onClick: () -> Unit) {
    val look = LocalLook.current
    Box(Modifier.size(size).clip(CircleShape).clickable(onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        androidx.compose.material3.Icon(icon, null, tint = look.fg.copy(alpha = 0.85f), modifier = Modifier.size(22.dp))
    }
}

/** A cover's average colour is often muddy; this keeps its hue but makes it bright enough to read as an accent on a dark home. */
private fun lift(c: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(android.graphics.Color.argb(255, (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()), hsv)
    hsv[1] = hsv[1].coerceIn(0.35f, 0.85f); hsv[2] = hsv[2].coerceIn(0.75f, 1f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

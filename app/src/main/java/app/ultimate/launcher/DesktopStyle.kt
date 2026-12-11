package app.ultimate.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The A–Z drawer that pulls up over Desktop: [pull] is how far it is open, 0..1, following the finger while dragged and springing open
 * or shut when let go. Shared by the home screen (which draws the drawer over everything) and the style (whose handle and dock pull it).
 */
@Stable
class DrawerControl(private val scope: CoroutineScope?) {
    private val anim = Animatable(0f)
    val pull: Float get() = anim.value
    val open: Boolean get() = anim.targetValue > 0.5f
    private val tracker = VelocityTracker()
    private var heightPx = 1f
    private var at = 0L
    private var y = 0f

    fun dragStart(height: Float) { heightPx = height.coerceAtLeast(1f); tracker.resetTracking(); y = 0f }
    fun dragBy(dy: Float) {
        y += dy; at += 16
        tracker.addPosition(at, androidx.compose.ui.geometry.Offset(0f, y))
        val v = (anim.value - dy / heightPx).coerceIn(0f, 1f)
        scope?.launch { anim.snapTo(v) }
    }
    fun release() {
        val v = runCatching { tracker.calculateVelocity().y }.getOrDefault(0f)
        if (DesktopMath.drawerOpens(anim.value, v)) show() else hide()
    }
    fun show() { scope?.launch { anim.animateTo(1f, spring(0.86f, Spring.StiffnessMediumLow)) } }
    fun hide() { scope?.launch { anim.animateTo(0f, spring(1f, Spring.StiffnessMedium)) } }
}

internal val LocalDrawer = compositionLocalOf { DrawerControl(null) }

/**
 * Desktop: the home screen most phones ship with, done Ultimate's way. A Today page first (widgets and Ultimate's cards, such as
 * your other devices), then a dense grid of icons over the wallpaper on pages you swipe between, a dock of favourites, and an A–Z drawer that pulls up from anywhere.
 */
@Composable
internal fun DesktopStyle(repo: LauncherRepo, apps: List<HomeApp>, dock: List<HomeApp>, settings: LauncherSettings, modifier: Modifier) {
    val look = LocalLook.current
    val th = LocalLauncherTheme.current
    val preview = LocalHomePreview.current
    val drawer = LocalDrawer.current
    val context = LocalContext.current
    val widgets = remember { HomeWidgets.get(context) }
    var picking by remember { mutableStateOf(false) }
    val add = rememberWidgetAdder(widgets)
    if (!preview) {
        // Widgets only update while their host listens: from when the home screen shows until it is left.
        androidx.lifecycle.compose.LifecycleStartEffect(widgets) {
            runCatching { widgets.host.startListening() }
            onStopOrDispose { runCatching { widgets.host.stopListening() } }
        }
    }
    val density = LocalDensity.current
    val boardNow by widgets.board.collectAsState()
    LaunchedEffect(Unit) { if (!preview) widgets.seedBoard(settings.cards, HomeCards.meshHere) }
    val board = boardNow ?: if (preview) HomeBoard.initial(emptyList(), settings.cards, HomeCards.meshHere) else emptyList()
    BoxWithConstraints(modifier) {
        val dockH = 76.dp; val handleH = 26.dp; val dotsH = 16.dp
        val cols = DesktopMath.cols(maxWidth.value)
        val cell = maxWidth / cols
        Column(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val rows = DesktopMath.rows(maxHeight.value - dotsH.value, 66f)
                val perPage = cols * rows
                val appPages = StyleMath.pages(apps.size, perPage)
                // Page 0 is Today (widgets and cards); the apps follow. Opens on Today once something is on it (small previews show the apps).
                val count = appPages + 1
                val pager = rememberPagerState(initialPage = if (board.isEmpty() || preview) 1.coerceAtMost(count - 1) else 0, pageCount = { count })
                Column(Modifier.fillMaxSize()) {
                    HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f), beyondViewportPageCount = 0) { at ->
                        if (at == 0) TodayPage(widgets, board, onAddWidget = { if (!preview) picking = true }, Modifier.fillMaxSize()) else {
                        val page = at - 1
                        // Icons pop in one after another when a page first shows, from the top left like ink spreading.
                        val pageOffset = (pager.currentPage - at) + pager.currentPageOffsetFraction
                        Column(Modifier.fillMaxSize().graphicsLayer {
                            val f = kotlin.math.abs(pageOffset).coerceIn(0f, 1f)
                            val s = 1f - 0.08f * f
                            scaleX = s; scaleY = s; alpha = 1f - 0.5f * f
                            rotationY = pageOffset * -12f
                            cameraDistance = 12f * density.density
                        }) {
                            StyleMath.pageSlice(apps, page, perPage).chunked(cols).forEachIndexed { r, row ->
                                Row(Modifier.fillMaxWidth().height(66.dp), verticalAlignment = Alignment.CenterVertically) {
                                    row.forEachIndexed { c, a ->
                                        val pop = remember { Animatable(if (preview) 1f else 0f) }
                                        LaunchedEffect(Unit) { if (pop.value < 1f) { delay(((r + c) * 18L).coerceAtMost(400)); pop.animateTo(1f, spring(0.55f, Spring.StiffnessMediumLow)) } }
                                        Box(Modifier.width(cell).graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = pop.value.coerceIn(0f, 1f) }, contentAlignment = Alignment.Center) {
                                            AppCell(repo, a, 42.dp * settings.drawerIcons.scale, look.iconShape, label = false)
                                        }
                                    }
                                }
                            }
                        }
                    } }
                    Row(Modifier.fillMaxWidth().height(dotsH), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        repeat(count) { i ->
                            val on = i == pager.currentPage
                            // Today's dot is a ring, so you can tell it from the app pages.
                            if (i == 0) Box(Modifier.padding(horizontal = 3.dp).size(if (on) 9.dp else 7.dp).clip(CircleShape).border(1.5.dp, if (on) th.a else look.fg.copy(alpha = 0.45f), CircleShape))
                            else Box(Modifier.padding(horizontal = 3.dp).height(6.dp).width(if (on) 16.dp else 6.dp).clip(CircleShape).background(if (on) th.a else look.fg.copy(alpha = 0.35f)))
                        }
                    }
                }
            }
            // The handle and the dock: pull up (or tap the handle) for every app, A to Z.
            Column(Modifier.fillMaxWidth().pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { drawer.dragStart(size.height * 6f) }, onDragEnd = { drawer.release() }, onDragCancel = { drawer.release() },
                ) { change, dy -> change.consume(); drawer.dragBy(dy) }
            }) {
                Box(Modifier.fillMaxWidth().height(handleH).clickable(onClickLabel = "All apps") { drawer.show() }.semantics { contentDescription = "All apps: pull up" }, contentAlignment = Alignment.Center) {
                    Box(Modifier.width(36.dp).height(5.dp).clip(CircleShape).background(look.fg.copy(alpha = 0.85f)))
                }
                Row(Modifier.fillMaxWidth().height(dockH).clip(RoundedCornerShape(26.dp)).background(look.fg.copy(alpha = 0.07f)), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    dock.take(5).forEach { a -> AppCell(repo, a, 48.dp * settings.dockIcons.scale, look.iconShape, label = false) }
                    if (dock.isEmpty()) Text("Hold any app to put it in the dock.", color = look.dim, fontSize = 13.sp, fontFamily = look.face)
                }
            }
        }
    }
    if (picking) {
        BackHandler { picking = false }
        androidx.compose.ui.window.Dialog({ picking = false }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            WidgetPicker(widgets, onPick = { picking = false; add(it) }, onClose = { picking = false })
        }
    }
}

/** Every app A to Z, like the phone's own drawer: search at the top, what you opened lately, sections by letter and an index to jump. */
@Composable
internal fun AppDrawer(repo: LauncherRepo, apps: List<HomeApp>, settings: LauncherSettings, drawer: DrawerControl) {
    val look = LocalLook.current
    val th = LocalLauncherTheme.current
    val heightPx = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val p = drawer.pull
    if (p <= 0.001f) return
    BackHandler { drawer.hide() }
    var q by remember { mutableStateOf("") }
    LaunchedEffect(drawer.open) { if (!drawer.open) q = "" }
    val recentIds by repo.recent.collectAsState()
    val recent = remember(recentIds, apps) { recentIds.mapNotNull { id -> apps.firstOrNull { it.pkg == id } }.take(4) }
    val sections = remember(apps, q) { DesktopMath.sections(if (q.isBlank()) apps else LauncherMath.search(apps, q)) }
    val bg = if (look.light) Color(0xF5F7F2E8) else Color(0xF20A0E14)
    Box(Modifier.fillMaxSize().graphicsLayer { translationY = (1f - p) * heightPx * 0.6f; alpha = (p * 1.6f).coerceAtMost(1f) }.background(bg)
        .pointerInput(Unit) {
            // Pulling down on the drawer's top closes it, following the finger.
            detectVerticalDragGestures(onDragStart = { drawer.dragStart(heightPx) }, onDragEnd = { drawer.release() }, onDragCancel = { drawer.release() }) { c, dy -> c.consume(); drawer.dragBy(dy) }
        }
        .statusBarsPadding().navigationBarsPadding()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val cols = (maxWidth.value / 92f).toInt().coerceIn(4, 8)
            val list = rememberLazyListState()
            // Each section broken into rows of [cols], remembering where each letter starts for the index.
            val rows = remember(sections, cols) { sections.flatMap { (c, l) -> l.chunked(cols).mapIndexed { i, r -> (if (i == 0) c else null) to r } } }
            val starts = remember(rows) { buildMap { rows.forEachIndexed { i, (c, _) -> if (c != null) put(c, i) } } }
            val head = if (recent.isNotEmpty() && q.isBlank()) 2 else 1
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(16.dp).height(52.dp).clip(RoundedCornerShape(26.dp)).background(look.fg.copy(alpha = 0.1f)).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, tint = look.dim)
                    Box(Modifier.weight(1f).padding(start = 12.dp)) {
                        if (q.isEmpty()) Text("Search", color = look.dim, fontSize = 17.sp, fontFamily = look.face)
                        BasicTextField(q, { q = it }, singleLine = true, textStyle = TextStyle(color = look.fg, fontSize = 17.sp, fontFamily = look.face), cursorBrush = SolidColor(th.a), modifier = Modifier.fillMaxWidth())
                    }
                }
                Row(Modifier.weight(1f)) {
                    LazyColumn(Modifier.weight(1f).fillMaxHeight(), state = list) {
                        if (head == 2) {
                            item("recent") {
                                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.History, "Recently opened", tint = look.dim, modifier = Modifier.size(18.dp)) }
                                    recent.forEach { a -> AppCell(repo, a, 52.dp, look.iconShape, Modifier.weight(1f), onOpen = { repo.launch(a.pkg); drawer.hide() }) }
                                    repeat(cols - recent.size) { Spacer(Modifier.weight(1f)) }
                                }
                                Box(Modifier.fillMaxWidth().padding(start = 32.dp, top = 4.dp, bottom = 8.dp).height(1.dp).background(look.fg.copy(alpha = 0.15f)))
                            }
                        }
                        item("pad") { Spacer(Modifier.height(4.dp)) }
                        items(rows.size, key = { i -> "r$i" }) { i ->
                            val (letter, row) = rows[i]
                            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
                                Box(Modifier.width(32.dp).padding(top = 14.dp), contentAlignment = Alignment.Center) { if (letter != null) Text(letter.toString(), color = look.fg, fontSize = 18.sp, fontFamily = look.face) }
                                row.forEach { a -> AppCell(repo, a, 52.dp, look.iconShape, Modifier.weight(1f), onOpen = { repo.launch(a.pkg); drawer.hide() }) }
                                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                        if (rows.isEmpty()) item("none") { Text("No apps match.", color = look.dim, fontFamily = look.face, modifier = Modifier.padding(24.dp)) }
                    }
                    // The index: tap or slide along it to jump to a letter.
                    val letters = remember(starts) { starts.keys.toList() }
                    var touched by remember { mutableStateOf<Char?>(null) }
                    LaunchedEffect(touched) { touched?.let { c -> starts[c]?.let { list.scrollToItem(it + head) } } }
                    Column(Modifier.width(28.dp).fillMaxHeight().padding(vertical = 8.dp).pointerInput(letters) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            touched = DesktopMath.letterAt(down.position.y, size.height.toFloat(), letters); down.consume()
                            while (true) {
                                val e = awaitPointerEvent(); val c = e.changes.firstOrNull() ?: break
                                if (!c.pressed) break
                                touched = DesktopMath.letterAt(c.position.y, size.height.toFloat(), letters); c.consume()
                            }
                            touched = null
                        }
                    }.semantics { contentDescription = "Letter index: slide to jump" }, verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally) {
                        letters.forEach { c -> Text(c.toString(), color = if (c == touched) th.a else look.dim, fontSize = if (c == touched) 15.sp else 12.sp, fontFamily = look.face) }
                    }
                }
            }
        }
    }
}

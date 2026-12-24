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
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.ui.layout.onSizeChanged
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
import androidx.compose.ui.focus.focusRequester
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
    private var from = 0f
    /** The letter the list of apps opens at, and how many times one has been asked for. */
    var letter by mutableStateOf<Char?>(null)
        private set
    var asked by mutableStateOf(0)
        private set

    /** Opens the list of every app at [c], or at its top. */
    fun openAt(c: Char?) { letter = c; asked++; show() }

    private var y = 0f

    fun dragStart(height: Float) { from = anim.value; if (from <= 0.001f) letter = null; heightPx = height.coerceAtLeast(1f); tracker.resetTracking(); y = 0f }
    fun dragBy(dy: Float) {
        y += dy; at += 16
        tracker.addPosition(at, androidx.compose.ui.geometry.Offset(0f, y))
        val v = (anim.value - dy / heightPx).coerceIn(0f, 1f)
        scope?.launch { anim.snapTo(v) }
    }
    fun release() {
        val v = runCatching { tracker.calculateVelocity().y }.getOrDefault(0f)
        if (DesktopMath.drawerOpens(anim.value, v, from)) show() else hide()
    }
    /** What the drawer's search box holds; cleared each time the drawer shuts. */
    var query by mutableStateOf("")
    /** Goes up each time the keyboard should come up with the drawer (a search bar on a page was tapped). */
    var focusAsk by mutableStateOf(0)
        private set

    /** Opens the drawer searching for [text] (from a page's search bar, or what was said into its mic). */
    fun search(text: String, keyboard: Boolean) { query = text; if (keyboard) focusAsk++; show() }

    fun show() { scope?.launch { anim.animateTo(1f, spring(0.86f, Spring.StiffnessMediumLow)) } }
    fun hide() { scope?.launch { anim.animateTo(0f, spring(1f, Spring.StiffnessMedium)) } }
}

internal val LocalDrawer = compositionLocalOf { DrawerControl(null) }

/**
 * The Desktop overview, as on most phone launchers: press and hold an empty part of home, or pinch, and the pages shrink into cards you
 * swipe between, each with a home button and a bin, a plus page at the end, and Add widgets, Wallpaper, Home styles and Settings where
 * the dock was. [homeTick] goes up each time Home is pressed while home, which takes Desktop back to its home page.
 */
@Stable
class DeskOverview {
    var open by mutableStateOf(false)
    var homeTick by mutableStateOf(0)
}

internal val LocalDeskOverview = compositionLocalOf { DeskOverview() }

/** What the overview's buttons do, given by the home screen that owns the wallpaper, the styles and the settings. */
internal class HomeActions(val wallpaper: () -> Unit = {}, val styles: () -> Unit = {}, val settings: () -> Unit = {}, val longPress: () -> Unit = {})

internal val LocalHomeActions = compositionLocalOf { HomeActions() }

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
    val toys = LocalToys.current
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
    val deskNow by widgets.desk.collectAsState()
    val desk = if (preview) Desk() else deskNow
    val ov = LocalDeskOverview.current
    val overview = ov.open && !preview
    val actions = LocalHomeActions.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var addingTo by remember { mutableStateOf<Int?>(null) }
    var removing by remember { mutableStateOf<Int?>(null) }
    // Which page the overview's "Add widgets" adds to: the one you are on (making a new page first when you are on the plus).
    val addHere = remember { mutableStateOf<() -> Int>({ 0 }) }
    val shown by androidx.compose.animation.core.animateFloatAsState(if (overview) 1f else 0f, spring(0.8f, Spring.StiffnessMediumLow), label = "overview")
    if (overview) BackHandler { ov.open = false }
    val longPressNow by androidx.compose.runtime.rememberUpdatedState(actions.longPress)
    // Press and hold on the bare part of a page does what press-and-hold on home is set to (the overview, unless you changed it).
    val holdHere = if (preview) Modifier else Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { longPressNow() }) }
    BoxWithConstraints(modifier) {
        val dockH = 76.dp; val handleH = 26.dp; val dotsH = 16.dp
        val cols = DesktopMath.cols(maxWidth.value)
        val cell = maxWidth / cols
        Column(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val rowDp = 66f
                val rows = DesktopMath.rows(maxHeight.value - dotsH.value, rowDp)
                val pageW = constraints.maxWidth.toFloat()
                // How tall each page's widgets and cards really are, once drawn (a guess from their sizes until then). Kept as it was
                // while the overview is open, so the apps never hop between pages under your finger.
                val measured = remember { androidx.compose.runtime.mutableStateMapOf<Int, Float>() }
                LaunchedEffect(desk.pages.size) { measured.clear() }
                val boardRows = (1..desk.pages.size).map { p ->
                    val b = DeskPages.boardOf(desk, p)
                    if (b.isEmpty()) 0 else DeskPages.rowsFor(measured[p] ?: DeskPages.guessHeight(b))
                }
                val slices = DeskPages.flow(apps.size, cols, rows, boardRows, desk.pages.size)
                val appPages = slices.size
                // Page 0 is Today (widgets and cards); the apps follow, with whatever you put on top of each. The overview adds a last
                // page that makes a new one.
                val count = appPages + 1 + (if (overview) 1 else 0)
                val homeAt = DeskPages.homePage(desk, board.isEmpty(), appPages + 1)
                val pager = rememberPagerState(initialPage = if (preview) 1.coerceAtMost(appPages) else homeAt, pageCount = { count })
                val homeNow by androidx.compose.runtime.rememberUpdatedState(homeAt)
                // Pressing Home while home goes back to the home page, like every launcher.
                LaunchedEffect(ov.homeTick) { if (ov.homeTick > 0 && !preview) pager.animateScrollToPage(homeNow) }
                Column(Modifier.fillMaxSize()) {
                    HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f), beyondViewportPageCount = 1) { at ->
                        val pageOffset = (pager.currentPage - at) + pager.currentPageOffsetFraction
                        val turn = LocalEffects.current.pages.takeIf { it != PageTurn.Slide && shown < 0.01f }
                        Box(Modifier.fillMaxSize()) {
                            // In the overview every page is shown small, as a card, with its neighbours peeking in from the sides.
                            Box(Modifier.fillMaxSize().then(if (turn != null) Modifier.pageTurn(turn) { at - pager.currentPage - pager.currentPageOffsetFraction } else Modifier).graphicsLayer {
                                if (turn != null) return@graphicsLayer
                                val f = kotlin.math.abs(pageOffset).coerceIn(0f, 1f)
                                val s = (1f - 0.08f * f * (1f - shown)) * (1f - 0.2f * shown)
                                scaleX = s; scaleY = s; alpha = 1f - 0.5f * f * (1f - shown)
                                rotationY = pageOffset * -12f * (1f - shown)
                                translationX = pageOffset * pageW * 0.17f * shown
                                cameraDistance = 12f * density.density
                            }.then(if (shown > 0.01f) Modifier.clip(RoundedCornerShape(28.dp)).background(look.fg.copy(alpha = 0.07f * shown))
                                .border(1.5.dp, (if (at == pager.currentPage) th.a else look.fg).copy(alpha = 0.5f * shown), RoundedCornerShape(28.dp)) else Modifier)) {
                                if (!overview) Box(Modifier.fillMaxSize().then(holdHere))
                                when {
                                    at == 0 -> TodayPage(widgets, board, onAddWidget = { if (!preview) picking = true }, Modifier.fillMaxSize().then(if (overview) Modifier else holdHere).padding(horizontal = (10 * shown).dp, vertical = (10 * shown).dp), overview = overview)
                                    at > appPages -> AddPageCard { val n = widgets.addPage(appPages); scope.launch { delay(60); pager.animateScrollToPage(n) } }
                                    else -> AppPage(repo, apps, slices[at - 1], DeskPages.boardOf(desk, at), at, widgets, cols, cell, settings, look.iconShape, overview,
                                        onBoardHeight = { h -> if (!overview && kotlin.math.abs((measured[at] ?: -1f) - h) > 1f) measured[at] = h },
                                        onPick = { ov.open = false; scope.launch { pager.animateScrollToPage(at) } })
                                }
                            }
                            if (overview && at <= appPages) PageBar(
                                home = at == homeAt, canRemove = at >= 1 && (DeskPages.boardOf(desk, at).isNotEmpty() || slices[at - 1].isEmpty()),
                                onHome = { widgets.setHome(at) }, onRemove = { if (DeskPages.boardOf(desk, at).isEmpty()) widgets.removePage(at) else removing = at },
                                modifier = Modifier.align(Alignment.TopCenter).graphicsLayer { translationX = pageOffset * pageW * 0.17f; alpha = shown },
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth().height(dotsH), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        repeat(count) { i ->
                            val on = i == pager.currentPage
                            when {
                                // Today's dot is a ring, so you can tell it from the app pages; the overview's last one is a plus.
                                i == 0 -> Box(Modifier.padding(horizontal = 3.dp).size(if (on) 9.dp else 7.dp).clip(CircleShape).border(1.5.dp, if (on) th.a else look.fg.copy(alpha = 0.45f), CircleShape))
                                i > appPages -> Icon(Icons.Rounded.Add, null, tint = if (on) th.a else look.fg.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = 2.dp).size(12.dp))
                                else -> Box(Modifier.padding(horizontal = 3.dp).height(6.dp).width(if (on) 16.dp else 6.dp).clip(CircleShape).background(if (on) th.a else look.fg.copy(alpha = 0.35f)))
                            }
                        }
                    }
                }
                LaunchedEffect(overview) { if (!overview) { addingTo = null } }
                if (overview) androidx.compose.runtime.SideEffect { addHere.value = { if (pager.currentPage > appPages) widgets.addPage(appPages).also { n -> scope.launch { pager.scrollToPage(n) } } else pager.currentPage } }
            }
            if (shown > 0.5f) {
                // The overview's actions, where the dock was.
                OverviewActions(Modifier.fillMaxWidth().height(handleH + dockH),
                    onAdd = { addingTo = addHere.value() }, onWallpaper = actions.wallpaper, onStyles = actions.styles, onSettings = actions.settings, onDone = { ov.open = false })
            } else Column(Modifier.fillMaxWidth().pointerInput(Unit) {
                // The handle and the dock: pull up (or tap the handle) for every app, A to Z.
                detectVerticalDragGestures(
                    onDragStart = { drawer.dragStart(size.height * 6f) }, onDragEnd = { drawer.release() }, onDragCancel = { drawer.release() },
                ) { change, dy -> change.consume(); drawer.dragBy(dy) }
            }) {
                Box(Modifier.fillMaxWidth().height(handleH).clickable(onClickLabel = "All apps") { drawer.show() }.semantics { contentDescription = "All apps: pull up" }, contentAlignment = Alignment.Center) {
                    Box(Modifier.width(36.dp).height(5.dp).clip(CircleShape).background(look.fg.copy(alpha = 0.85f)))
                }
                if (toys != null) ToyFlaps(toys, Modifier.padding(bottom = 8.dp))
                Row(Modifier.fillMaxWidth().height(dockH).clip(RoundedCornerShape(26.dp)).background(look.fg.copy(alpha = 0.07f)), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    dock.take(5).forEach { a -> AppCell(repo, a, 48.dp * settings.dockIcons.scale, look.iconShape, label = false) }
                    if (dock.isEmpty()) Text("Hold any app to put it in the dock.", color = look.dim, fontSize = 13.sp, fontFamily = look.face)
                }
            }
        }
    }
    addingTo?.let { p ->
        val b = if (p == 0) board else DeskPages.boardOf(desk, p)
        AddChooser(if (p == 0) "Add to Today" else "Add to page $p", HomeBoard.addableCards(b, HomeCards.meshHere), HomeBoard.canAddSearch(b),
            onCard = { widgets.addCard(it, p); addingTo = null }, onSearch = { widgets.addSearch(p); addingTo = null },
            onWidget = { widgets.addTo = p; addingTo = null; picking = true }, onClose = { addingTo = null })
    }
    removing?.let { p ->
        androidx.compose.material3.AlertDialog({ removing = null },
            confirmButton = { androidx.compose.material3.TextButton({ widgets.removePage(p); removing = null }) { Text("Remove page") } },
            dismissButton = { androidx.compose.material3.TextButton({ removing = null }) { Text("Keep it") } },
            title = { Text("Remove page $p?") },
            text = { Text("Its widgets, cards and search bar come off. Its apps stay: they move on to the other pages.") })
    }
    if (picking) {
        BackHandler { picking = false }
        androidx.compose.ui.window.Dialog({ picking = false }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            WidgetPicker(widgets, onPick = { picking = false; add(it) }, onClose = { picking = false })
        }
    }
}

/** One page of apps: what you put on top of it (widgets, cards, a search bar), then its share of the icons in the room left. */
@Composable
private fun AppPage(
    repo: LauncherRepo, apps: List<HomeApp>, slice: IntRange, board: List<BoardItem>, page: Int, widgets: HomeWidgets, cols: Int, cell: androidx.compose.ui.unit.Dp,
    settings: LauncherSettings, shape: androidx.compose.ui.graphics.Shape, overview: Boolean, onBoardHeight: (Float) -> Unit, onPick: () -> Unit,
) {
    val preview = LocalHomePreview.current
    val density = LocalDensity.current
    Column(Modifier.fillMaxSize()) {
        if (board.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp).onSizeChanged { onBoardHeight(it.height / density.density) }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                board.forEachIndexed { i, item -> androidx.compose.runtime.key(item.key) { BoardItemView(item, widgets, page, overview, i == 0, i == board.lastIndex) } }
            }
            Spacer(Modifier.height(10.dp))
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.fillMaxSize()) {
                apps.subList(slice.first.coerceAtMost(apps.size), (slice.last + 1).coerceIn(0, apps.size)).chunked(cols).forEachIndexed { r, row ->
                    Row(Modifier.fillMaxWidth().height(66.dp), verticalAlignment = Alignment.CenterVertically) {
                        row.forEachIndexed { c, a ->
                            // Icons pop in one after another when a page first shows, from the top left like ink spreading.
                            val pop = remember { Animatable(if (preview) 1f else 0f) }
                            LaunchedEffect(Unit) { if (pop.value < 1f) { delay(((r + c) * 18L).coerceAtMost(400)); pop.animateTo(1f, spring(0.55f, Spring.StiffnessMediumLow)) } }
                            Box(Modifier.width(cell).graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = pop.value.coerceIn(0f, 1f) }, contentAlignment = Alignment.Center) {
                                AppCell(repo, a, 42.dp * settings.drawerIcons.scale, shape, label = false)
                            }
                        }
                    }
                }
            }
            // In the overview the icons are a picture of the page: a tap there picks the page and closes the overview.
            if (overview) Box(Modifier.fillMaxSize().clickable(onClickLabel = "Go to page $page", onClick = onPick))
        }
    }
}

/** Above each page in the overview: make it the page Home opens, or remove it. */
@Composable
private fun PageBar(home: Boolean, canRemove: Boolean, onHome: () -> Unit, onRemove: () -> Unit, modifier: Modifier) {
    val th = LocalLauncherTheme.current
    Row(modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0x99101620)).clickable(onClickLabel = if (home) "This is the home page" else "Make this the home page", onClick = onHome)
            .semantics { contentDescription = if (home) "Home page" else "Make this the home page" }, contentAlignment = Alignment.Center) {
            Icon(if (home) Icons.Rounded.Home else Icons.Outlined.Home, null, tint = if (home) th.a else Color.White, modifier = Modifier.size(22.dp))
        }
        if (canRemove) Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0x99101620)).clickable(onClickLabel = "Remove this page", onClick = onRemove)
            .semantics { contentDescription = "Remove this page" }, contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.DeleteOutline, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
    }
}

/** The overview's last page: tap to make a new, empty page. */
@Composable
private fun AddPageCard(onAdd: () -> Unit) {
    val look = LocalLook.current
    Box(Modifier.fillMaxSize().clickable(onClickLabel = "Add a page", onClick = onAdd), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(72.dp).clip(CircleShape).background(look.fg.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Add, null, tint = look.fg, modifier = Modifier.size(36.dp))
            }
            Text("Add a page", color = look.fg, fontSize = 16.sp, fontFamily = look.face, modifier = Modifier.padding(top = 12.dp))
            Text("Put widgets, cards or a search bar on it", color = look.dim, fontSize = 13.sp, fontFamily = look.face, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** Where the dock was, while the overview is open: add to this page, the wallpaper, the home styles, the settings, and Done. */
@Composable
private fun OverviewActions(modifier: Modifier, onAdd: () -> Unit, onWallpaper: () -> Unit, onStyles: () -> Unit, onSettings: () -> Unit, onDone: () -> Unit) {
    Row(modifier.clip(RoundedCornerShape(26.dp)).background(Color(0xE6101620)), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        OverviewAction(Icons.Rounded.Widgets, "Add widgets", onAdd)
        OverviewAction(Icons.Rounded.Image, "Wallpaper", onWallpaper)
        OverviewAction(Icons.Rounded.Dashboard, "Home styles", onStyles)
        OverviewAction(Icons.Rounded.Tune, "Settings", onSettings)
        OverviewAction(Icons.Rounded.Check, "Done", onDone)
    }
}

@Composable
private fun OverviewAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp))
        Text(label, color = Color.White, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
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
    val q = drawer.query
    LaunchedEffect(drawer.open) { if (!drawer.open) drawer.query = "" }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(drawer.focusAsk) { if (drawer.focusAsk > 0) { delay(120); runCatching { focus.requestFocus(); keyboard?.show() } } }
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
                        BasicTextField(q, { drawer.query = it }, singleLine = true, textStyle = TextStyle(color = look.fg, fontSize = 17.sp, fontFamily = look.face), cursorBrush = SolidColor(th.a), modifier = Modifier.fillMaxWidth().focusRequester(focus))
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

package app.ultimate.launcher

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** A pointy-top hexagon, for the Hive. */
internal val HexShape: Shape = GenericShape { size, _ ->
    val w = size.width; val h = size.height
    moveTo(w / 2f, 0f); lineTo(w, h * 0.25f); lineTo(w, h * 0.75f); lineTo(w / 2f, h); lineTo(0f, h * 0.75f); lineTo(0f, h * 0.25f); close()
}

/** Dark text on a light colour, light text on a dark one. */
internal fun inkOn(c: Color): Color = if (c.luminance() > 0.5f) Color(0xFF10141A) else Color.White

/**
 * One app as a cell of the home styles: its icon (in [shape], or its first letter in a coloured disc until it loads), optionally its name under it.
 * A tap opens it; holding gives the menu (favourite, app info). The Lists style has the richer row with carrying an app to another device.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AppCell(repo: LauncherRepo, a: HomeApp, size: Dp, shape: Shape, modifier: Modifier = Modifier, label: Boolean = true, background: Color? = null, onOpen: () -> Unit = { repo.launch(a.pkg) }) {
    val th = LocalLauncherTheme.current
    val look = LocalLook.current
    var icon by remember(a.pkg) { mutableStateOf(repo.icon(a.pkg)) }
    LaunchedEffect(a.pkg) { if (icon == null) icon = repo.loadIcon(a.pkg) }
    var menu by remember { mutableStateOf(false) }
    val favs by repo.favourites.collectAsState()
    Column(modifier.combinedClickable(onClick = onOpen, onLongClick = { menu = true }).semantics { contentDescription = a.label }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(size).let { if (background != null) it.clip(shape).background(background) else it }, contentAlignment = Alignment.Center) {
            AppIcon(icon, if (background != null) size * 0.66f else size, shape, a.label, th)
        }
        if (label) Text(a.label, color = look.fg, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, fontFamily = look.face, modifier = Modifier.padding(top = 4.dp).width(size + 14.dp))
        DropdownMenu(menu, { menu = false }) {
            AppWeek(a.pkg) { repo.hints.finish(HomeHint.Week) }
            DropdownMenuItem({ Text(if (a.pkg in favs) "Remove from favourites" else "Add to favourites") }, { repo.toggleFavourite(a.pkg); menu = false })
            DropdownMenuItem({ Text("App info") }, { repo.appInfo(a.pkg); menu = false })
        }
    }
}

/** The whole home screen below the clock, for every style but the original. [dock] is the favourites to show; [onSearch] opens the search panel. */
@Composable
internal fun HomeStyleBlock(style: HomeStyle, repo: LauncherRepo, apps: List<HomeApp>, dock: List<HomeApp>, settings: LauncherSettings, onSearch: () -> Unit, modifier: Modifier = Modifier) {
    val sorted = remember(apps, settings.drawerSort) { LauncherMath.sorted(apps, settings.drawerSort) }
    when (style) {
        HomeStyle.Lists -> Unit
        HomeStyle.Pages -> PagesStyle(repo, sorted, dock, settings, modifier)
        HomeStyle.Hive -> HiveStyle(repo, sorted, settings, modifier)
        HomeStyle.Dial -> DialStyle(repo, sorted, settings, modifier)
        HomeStyle.Tiles -> TilesStyle(repo, dock, settings, onSearch, modifier)
        HomeStyle.Prompt -> PromptStyle(repo, apps, dock, modifier)
        HomeStyle.Sketch -> SketchStyle(repo, apps, dock, settings, onSearch, modifier)
        HomeStyle.Bubbles -> BubblesStyle(repo, sorted, dock, settings, modifier)
        HomeStyle.Shelves -> ShelvesStyle(repo, apps, dock, settings, modifier)
        HomeStyle.Desktop -> DesktopStyle(repo, sorted, dock, settings, modifier)
    }
}

// ---- Pages: every app in a grid, pages to swipe between, a dock of favourites at the bottom -------------------------------------------

@Composable
private fun PagesStyle(repo: LauncherRepo, apps: List<HomeApp>, dock: List<HomeApp>, settings: LauncherSettings, modifier: Modifier) {
    val th = LocalLauncherTheme.current
    val look = LocalLook.current
    val toys = LocalToys.current
    BoxWithConstraints(modifier) {
        val dockH = 84.dp; val dotsH = 22.dp
        // The cube needs its room and still two rows of apps under it.
        val cubeH = if (toys != null && maxHeight > 450.dp) 158.dp else 0.dp
        val cellW = 76.dp; val cellH = 92.dp
        val (cols, rows) = StyleMath.gridFit(maxWidth.value, (maxHeight - dockH - dotsH - cubeH).value, cellW.value, cellH.value)
        val perPage = cols * rows
        val count = StyleMath.pages(apps.size, perPage)
        val pager = rememberPagerState(pageCount = { count })
        Column(Modifier.fillMaxSize()) {
            if (toys != null && cubeH > 0.dp) ToyCube(toys, Modifier.padding(bottom = 12.dp))
            HorizontalPager(pager, Modifier.weight(1f)) { page ->
                Column(Modifier.fillMaxSize().pageTurn(LocalEffects.current.pages) { page - pager.currentPage - pager.currentPageOffsetFraction }, verticalArrangement = Arrangement.Top) {
                    StyleMath.pageSlice(apps, page, perPage).chunked(cols).forEach { row ->
                        Row(Modifier.fillMaxWidth().height(cellH), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Top) {
                            row.forEach { a -> AppCell(repo, a, 52.dp * settings.drawerIcons.scale, look.iconShape, Modifier.width(cellW).padding(top = 6.dp)) }
                            repeat(cols - row.size) { Spacer(Modifier.width(cellW)) }
                        }
                    }
                }
            }
            if (count > 1) Row(Modifier.fillMaxWidth().height(dotsH), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                repeat(count) { i -> Box(Modifier.padding(horizontal = 3.dp).size(if (i == pager.currentPage) 8.dp else 6.dp).clip(CircleShape).background(if (i == pager.currentPage) th.a else look.fg.copy(alpha = 0.3f))) }
            }
            Row(Modifier.fillMaxWidth().height(dockH).clip(RoundedCornerShape(28.dp)).background(look.fg.copy(alpha = 0.08f)).padding(horizontal = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                dock.take(cols).forEach { a -> AppCell(repo, a, 52.dp * settings.dockIcons.scale, look.iconShape, label = false) }
                if (dock.isEmpty()) Text("Hold any app to put it in the dock.", color = look.dim, fontSize = 13.sp, fontFamily = look.face)
            }
        }
    }
}

// ---- Hive: hexagons packed like a honeycomb, scrolling down -------------------------------------------------------------------------

@Composable
private fun HiveStyle(repo: LauncherRepo, apps: List<HomeApp>, settings: LauncherSettings, modifier: Modifier) {
    val th = LocalLauncherTheme.current
    val look = LocalLook.current
    val hexW = 64.dp; val hexH = 74.dp; val gap = 3.dp
    val pitchX = hexW + gap
    val pitchY = hexH * 0.75f + gap
    val toys = LocalToys.current
    BoxWithConstraints(modifier) {
        val cols = StyleMath.hiveCols(maxWidth.value, pitchX.value)
        val rows = StyleMath.hiveRows(apps, cols)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
            if (toys != null) item { ToyHoney(toys, this@BoxWithConstraints.maxWidth, Modifier.padding(bottom = 10.dp)) }
            itemsIndexed(rows) { r, row ->
                // Every other row is pushed half a cell across, and each row's box is only three quarters of a hexagon tall so the next one tucks in.
                Row(Modifier.fillMaxWidth().height(pitchY).wrapContentHeight(Alignment.Top, unbounded = true).padding(start = if (r % 2 == 1) pitchX / 2 else 0.dp)) {
                    row.forEachIndexed { i, a ->
                        val tint = if ((r + i) % 2 == 0) th.a else th.b
                        // An app with something waiting has honey in it.
                        val full = toys?.waiting(a.pkg) != null
                        AppCell(repo, a, hexW, HexShape, Modifier.padding(end = gap).height(hexH).semantics { if (full) stateDescription = "Something waiting" }, label = false, background = if (full) Color(0xFFFFB627).copy(alpha = 0.85f) else tint.copy(alpha = 0.30f))
                    }
                }
            }
        }
    }
}

// ---- Dial: a ring of apps round the corner the thumb rests in --------------------------------------------------------------------------

@Composable
private fun DialStyle(repo: LauncherRepo, apps: List<HomeApp>, settings: LauncherSettings, modifier: Modifier) {
    val th = LocalLauncherTheme.current
    val look = LocalLook.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxSize()) {
        val w = with(density) { maxWidth.toPx() }; val h = with(density) { maxHeight.toPx() }
        // The ring's centre is half an icon in from the corner, so the icons at either end of the arc are whole, not cut by the screen's edge.
        val half = with(density) { 28.dp.toPx() }
        val centre = Offset(w - half, h - half)
        val radius = min(w, h) * 0.86f
        val ring = remember { androidx.compose.animation.core.Animatable(0f) }; val offset = ring.value
        val scope = androidx.compose.runtime.rememberCoroutineScope(); val motion = app.ultimate.core.motionOn()
        var last by remember { mutableFloatStateOf(0f) }
        val selected = StyleMath.dialSelected(offset, apps.size)
        val knob = if (LocalToys.current != null) rememberVolume() else null
        val inner = radius * 0.62f; val knobR = radius * 0.50f
        var turning by remember { mutableStateOf(false) }
        val notch = ((knob?.now ?: 0f) * 24).roundToInt()
        LaunchedEffect(notch) { if (turning) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        LaunchedEffect(selected) { if (selected >= 0) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        Box(Modifier.fillMaxSize().pointerInput(apps.size, knob) {
            // How fast it is being turned, in degrees a second, evened out over a few touches.
            var speed = 0f; var at = 0L
            fun let() { if (!turning && motion) scope.launch { ring.animateTo(StyleMath.dialRest(ring.value, speed, apps.size), androidx.compose.animation.core.spring(0.82f, 110f)) }; turning = false }
            detectDragGestures(
                onDragStart = { p -> speed = 0f; at = 0L; last = StyleMath.angleOf(p.x, p.y, centre.x, centre.y); turning = knob != null && kotlin.math.hypot(p.x - centre.x, p.y - centre.y) < inner },
                onDragEnd = { let() }, onDragCancel = { speed = 0f; let() },
                onDrag = { change, _ ->
                    val a = StyleMath.angleOf(change.position.x, change.position.y, centre.x, centre.y)
                    if (turning) knob?.set(ToyMath.turned(knob.now, StyleMath.turn(last, a))) else {
                        val by = -StyleMath.turn(last, a); val t = change.uptimeMillis
                        if (at > 0 && t > at) speed += (by * 1000f / (t - at) - speed) * 0.35f; at = t
                        scope.launch { ring.snapTo(StyleMath.dialClamp(ring.value + by, apps.size)) }
                    }
                    last = a; change.consume()
                },
            )
        }) {
            // The ring, faint, so you can see what you are spinning.
            Canvas(Modifier.fillMaxSize()) { drawArc(look.fg.copy(alpha = 0.12f), 180f, 90f, false, Offset(centre.x - radius, centre.y - radius), Size(radius * 2, radius * 2), style = Stroke(1.5.dp.toPx())) }
            if (knob != null) VolumeRing(knob, centre, knobR, turning)
            val iconPx = with(density) { 48.dp.toPx() }
            apps.indices.filter { StyleMath.dialFade(StyleMath.dialAngle(it, offset)) > 0f }.forEach { i ->
                val ang = Math.toRadians(StyleMath.dialAngle(i, offset).toDouble())
                val x = centre.x + radius * cos(ang).toFloat(); val y = centre.y + radius * sin(ang).toFloat()
                val shows = StyleMath.dialFade(StyleMath.dialAngle(i, offset)); val swell = StyleMath.dialSwell(StyleMath.dialAngle(i, offset))
                AppCell(repo, apps[i], 48.dp * settings.drawerIcons.scale, look.iconShape, Modifier.offset { IntOffset((x - iconPx / 2f).roundToInt(), (y - iconPx / 2f).roundToInt()) }.graphicsLayer { scaleX = swell; scaleY = swell; alpha = shows }, label = false)
            }
            // The name of the app in the middle of the arc, in the corner under it.
            if (turning && knob != null) Column(Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 6.dp), horizontalAlignment = Alignment.End) {
                Text("${(knob.now * 100).roundToInt()}%", color = look.fg, fontSize = 24.sp, fontWeight = FontWeight.Light, maxLines = 1, fontFamily = look.face)
                Text("Volume", color = th.a, fontSize = 12.sp, fontFamily = look.face)
            } else apps.getOrNull(selected)?.let { a ->
                Column(Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 6.dp), horizontalAlignment = Alignment.End) {
                    Text(a.label, color = look.fg, fontSize = 24.sp, fontWeight = FontWeight.Light, maxLines = 1, fontFamily = look.face)
                    Text("${selected + 1} of ${apps.size}", color = th.a, fontSize = 12.sp, fontFamily = look.face)
                }
            }
        }
    }
}

// ---- Tiles: a wall of coloured tiles -------------------------------------------------------------------------------------------------------

@Composable
private fun TilesStyle(repo: LauncherRepo, dock: List<HomeApp>, settings: LauncherSettings, onSearch: () -> Unit, modifier: Modifier) {
    val th = LocalLauncherTheme.current
    val look = LocalLook.current
    val plan = remember(dock.size) { StyleMath.tilePlan(dock.size) }
    val toys = LocalToys.current
    LazyVerticalGrid(GridCells.Fixed(2), modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (toys != null) {
            item { LiveTile(toys, listOf(ToyKind.Next, ToyKind.Note, ToyKind.Music), 0, th.b.copy(alpha = 0.85f), Modifier.fillMaxWidth().height(110.dp)) }
            item { LiveTile(toys, listOf(ToyKind.Battery, ToyKind.Steps, ToyKind.Torch), 3, th.a.copy(alpha = 0.85f), Modifier.fillMaxWidth().height(110.dp)) }
        }
        itemsIndexed(dock, span = { i, _ -> GridItemSpan(plan[i].span) }) { i, a ->
            val kind = plan[i]
            val colour = (if (i % 2 == 0) th.a else th.b).copy(alpha = if (kind == StyleMath.Tile.Large) 0.85f else 0.65f)
            val ink = inkOn(colour)
            val shape = RoundedCornerShape(14.dp)
            val news = toys?.waiting(a.pkg); val more = toys?.facts?.waiting?.count { it.pkg == a.pkg } ?: 0
            FlipBox(if (news != null) 2 else 1, i + 1, Modifier.fillMaxWidth().height(kind.tallDp.dp)) { back -> Box(Modifier.fillMaxWidth().height(kind.tallDp.dp).clip(shape).background(Brush.linearGradient(listOf(colour, colour.copy(alpha = colour.alpha * 0.7f)))).clickable { repo.launch(a.pkg) }.semantics { contentDescription = a.label }) {
                if (back == 1 && news != null) { NewsSide(news, more, ink, kind == StyleMath.Tile.Large); return@Box }
                TileIcon(repo, a, if (kind == StyleMath.Tile.Large) 56.dp else 36.dp, Modifier.align(Alignment.TopStart).padding(10.dp))
                Text(a.label, color = ink, fontSize = if (kind == StyleMath.Tile.Large) 20.sp else 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face, modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 8.dp, bottom = 8.dp))
            } }
        }
        item(span = { GridItemSpan(2) }) {
            Box(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(14.dp)).border(1.dp, th.a.copy(alpha = 0.5f), RoundedCornerShape(14.dp)).clickable { onSearch() }, contentAlignment = Alignment.Center) {
                Text("All apps", color = th.a, fontSize = 18.sp, fontFamily = look.face)
            }
        }
        if (dock.isEmpty()) item(span = { GridItemSpan(2) }) { Text("Hold any app to make it a tile.", color = look.dim, fontSize = 14.sp, fontFamily = look.face) }
    }
}

@Composable
private fun TileIcon(repo: LauncherRepo, a: HomeApp, size: Dp, modifier: Modifier) {
    val th = LocalLauncherTheme.current
    var icon by remember(a.pkg) { mutableStateOf(repo.icon(a.pkg)) }
    LaunchedEffect(a.pkg) { if (icon == null) icon = repo.loadIcon(a.pkg) }
    Box(modifier) { AppIcon(icon, size, LocalLook.current.iconShape, a.label, th) }
}

// ---- Prompt: a command line --------------------------------------------------------------------------------------------------------------

@Composable
private fun PromptStyle(repo: LauncherRepo, apps: List<HomeApp>, dock: List<HomeApp>, modifier: Modifier) {
    val th = LocalLauncherTheme.current
    val look = LocalLook.current
    var q by remember { mutableStateOf("") }
    val listed = remember(q, apps, dock) { StyleMath.promptList(apps, dock, q) }
    val toys = LocalToys.current; val context = androidx.compose.ui.platform.LocalContext.current; val volume = if (toys != null) rememberVolume() else null
    // A whole command wins over an app; what it did is printed, as a command line does.
    val job = remember(q, toys != null) { if (toys != null) PromptJobs.read(q) else null }
    var said by remember { mutableStateOf<List<String>>(emptyList()) }
    fun run(j: PromptJob) {
        val f = toys?.facts ?: return; val typed = q.trim()
        said = listOf("$ $typed") + when (j) {
            is PromptJob.Torch -> toys.of(ToyKind.Torch).let { t -> val on = j.on ?: (t?.lit != true); if (t == null) listOf("there is no torch free right now") else { if (t.lit != on) toys.touch(t); listOf("torch " + if (on) "on" else "off") } }
            is PromptJob.Note -> listOf(if (HomeNotes.get(context).add(j.text) != null) "kept: ${j.text}" else "that note could not be kept")
            is PromptJob.Timer -> listOf(if (PromptJobs.startTimer(context, j.minutes)) "timer sent to your clock: ${j.minutes} min" else "no clock app took the timer")
            is PromptJob.Volume -> listOf(if (volume?.set(j.pct / 100f) == true) "volume " + PromptJobs.bar(j.pct / 100f) + " ${j.pct}%" else "this phone's volume is fixed")
            is PromptJob.Music -> when { f.song == null -> listOf("nothing is playing"); j.play == null -> { toys.transport(Transport.Next); listOf("skipped") }; j.play == f.playing -> listOf(if (f.playing) "already playing" else "already paused"); else -> { toys.transport(Transport.Toggle); listOf(if (j.play) "playing ${f.song}" else "paused") } }
            PromptJob.Help -> PromptJobs.help
        }
        q = ""
    }
    fun enter() { if (job != null) run(job) else StyleMath.promptEnter(apps, dock, q)?.let { repo.launch(it.pkg); q = ""; said = emptyList() } }
    Column(modifier.fillMaxSize().imePadding()) {
        if (toys != null) PromptStatus(toys)
        // The output sits at the bottom, nearest the line you type on, where the thumb is.
        Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Bottom) {
            if (q.isBlank()) said.forEachIndexed { i, l -> Text(l, color = if (i == 0) th.a else look.fg, fontSize = 14.sp, fontFamily = look.face, modifier = Modifier.padding(bottom = if (i == said.lastIndex) 14.dp else 2.dp)) }
            if (job != null) Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(8.dp)).background(th.a.copy(alpha = 0.18f)).clickable { run(job) }.padding(horizontal = 10.dp, vertical = 10.dp)) { Text("↵ " + job.says, color = look.fg, fontSize = 16.sp, fontFamily = look.face) }
            if (job == null || listed.isNotEmpty()) Text(if (q.isBlank()) "$ ls favourites" else "$ grep \"${q.trim()}\"", color = th.a, fontSize = 13.sp, fontFamily = look.face, modifier = Modifier.padding(bottom = 6.dp))
            listed.forEachIndexed { i, a ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { repo.launch(a.pkg); q = "" }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("[${i + 1}]", color = th.a, fontSize = 15.sp, fontFamily = look.face)
                    Spacer(Modifier.width(12.dp))
                    Text(a.label, color = look.fg, fontSize = 18.sp, maxLines = 1, fontFamily = look.face)
                }
            }
            if (listed.isEmpty() && job == null) Text(if (q.isBlank()) "no favourites yet: hold an app to add one" else "no match", color = look.dim, fontSize = 14.sp, fontFamily = look.face)
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("> ", color = th.a, fontSize = 20.sp, fontFamily = look.face)
            BasicTextField(
                q, { q = it }, Modifier.weight(1f), singleLine = true,
                textStyle = TextStyle(color = look.fg, fontSize = 20.sp, fontFamily = look.face), cursorBrush = SolidColor(th.a),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { enter() }),
                decorationBox = { inner -> Box { if (q.isEmpty()) Text(if (toys != null) "an app, or help" else "type to find an app", color = look.dim, fontSize = 20.sp, fontFamily = look.face); inner() } },
            )
        }
    }
}

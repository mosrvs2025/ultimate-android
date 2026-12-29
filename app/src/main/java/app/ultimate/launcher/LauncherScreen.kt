package app.ultimate.launcher

import kotlinx.coroutines.launch
import androidx.compose.ui.layout.onSizeChanged
import app.ultimate.mesh.DeviceFling
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import app.ultimate.core.alive.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.aliveTouch
import app.ultimate.core.Liquid
import app.ultimate.core.LiquidInput
import app.ultimate.core.gooey
import app.ultimate.core.motionOn
import app.ultimate.core.rememberHudFrameClock
import app.ultimate.core.rememberLightTick
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Ultimate's home screen: the time, a short list of favourites, and a liquid letter rail down the right edge. Put a thumb on the
 * rail and slide: the letters bulge out around it in a wave that wobbles and settles like jelly, the letter under the thumb pops
 * into a bubble that melts out of the rail, and that letter's apps spring in beside it. Slide onto one and let go to open it, or
 * let go on the rail and tap. Search is in the dock. Nothing else on the screen: no grid, no pages.
 */
@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
fun LauncherHome(repo: LauncherRepo, homePresses: Int, onOpenUltimate: () -> Unit, autoLoad: Boolean = true, hasDrive: Boolean = false, onOpenTool: (tool: String, source: String?) -> Unit = { _, _ -> onOpenUltimate() }, onPerson: ((String) -> Unit)? = null) {
    val allApps by repo.apps.collectAsState()
    // What is drawn is the owner's look with any living-look rule's look on top; the settings sheet edits the owner's own (repo.settings).
    val living by repo.living.collectAsState()
    val ownSettings by repo.settings.collectAsState()
    // What the settings pages are previewing but have not applied yet. It lives here, not in the sheet, so it survives moving between pages
    // and peeking: Peek draws the real home screen with the draft, and tapping anywhere brings the settings back.
    var draft by remember { mutableStateOf<LauncherSettings?>(null) }
    var peeking by remember { mutableStateOf(false) }
    var confirmClose by remember { mutableStateOf(false) }
    val settings = if (peeking) draft?.let { LookStudio.commit(it, ownSettings) } ?: living.settings else living.settings
    val favs by repo.favourites.collectAsState()
    // The rules look at the clock, a focus session and the step goal: check again every half minute and whenever you come home.
    LaunchedEffect(homePresses, settings.rules.size) { while (true) { repo.refreshSignals(); delay(30_000) } }
    // Cards that show something from Ultimate (activity, heart, shared cameras): only the ones switched on are read, about every minute.
    val cardData by repo.cards.collectAsState()
    // The cards on Desktop's Today page are read as well as the ones switched on for the home screen.
    val homeWidgets = androidx.compose.ui.platform.LocalContext.current.let { c -> remember { HomeWidgets.get(c) } }
    val todayBoard by homeWidgets.board.collectAsState()
    val deskNow by homeWidgets.desk.collectAsState()
    // What home looks up again and again, it looks up only while you see home.
    val homeSeen = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(homePresses, settings.cards, settings.homeStyle, todayBoard?.let { HomeBoard.cards(it) }, DeskPages.cards(deskNow)) { homeSeen.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { while (true) { repo.refreshCards(); delay(60_000) } } }
    // Apps the owner hid stay out of the rail, the lists and search.
    val apps = remember(allApps, settings.hidden) { LauncherMath.visible(allApps, settings.hidden) }
    var settingsOpen by remember { mutableStateOf(false) }
    var settingsPage by remember { mutableStateOf<SettingsPage?>(null) }
    var editing by remember { mutableStateOf(false) }
    val place = remember { ArrangeState() }
    // Desktop's overview (its pages small, with Add widgets, Wallpaper, Home styles and Settings), in place of the edit panel there.
    val deskOverview = remember { DeskOverview() }
    LaunchedEffect(Unit) { if (autoLoad) repo.load() }
    val letters = remember(apps) { LauncherMath.letters(apps) }
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val motion = motionOn()
    val look = settings.tokens()
    androidx.compose.runtime.SideEffect { WallpaperInk.backdropLight(look.light) }
    // A light look needs dark status and navigation bar icons, or they vanish into the page.
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.SideEffect {
        view.context.findActivity()?.window?.let { w ->
            androidx.core.view.WindowCompat.getInsetsController(w, view).apply { isAppearanceLightStatusBars = look.light; isAppearanceLightNavigationBars = look.light }
        }
    }

    var searching by remember { mutableStateOf(false) }
    // Choosing an app for the dock (replacing [pickFor], when set).
    var picking by remember { mutableStateOf(false) }
    var pickFor by remember { mutableStateOf<String?>(null) }
    // Pinch the home screen: every home style side by side, live; and, after picking one, which it was with Undo.
    var styles by remember { mutableStateOf(false) }
    var undoStyle by remember { mutableStateOf<Pair<HomeStyle, HomeStyle>?>(null) }
    // Spread two fingers: every space you have. After stepping into one, its name and the way back.
    var spacesOpen by remember { mutableStateOf(false) }; val spaceBook by repo.spaces.book.collectAsState()
    var spaceSaid by remember { mutableStateOf<Pair<String, String>?>(null) }
    fun stepInto(id: String) { val was = spaceBook.now; spacesOpen = false; draft = null; if (repo.goSpace(id)) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); spaceSaid = repo.spaces.book.value.current!!.name to was } }
    BackHandler(enabled = spacesOpen) { spacesOpen = false }
    // A space may come by itself, but never under your hands.
    val busy by androidx.compose.runtime.rememberUpdatedState(spacesOpen || settingsOpen || editing || searching || place.on || styles)
    LaunchedEffect(homePresses) { homeSeen.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { while (true) { delay(600); if (!busy) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { repo.lookSpaces() }; delay(20_000) } } }
    val spacesAsked by HomeSpaces.asked.collectAsState(); LaunchedEffect(spacesAsked) { if (spacesAsked) { HomeSpaces.asked.value = false; searching = false; settingsOpen = false; spacesOpen = true } }
    val spaceCame by repo.spaceCame.collectAsState(); LaunchedEffect(spaceCame) { spaceCame?.let { n -> repo.spaceCame.value = null; draft = null; val b = repo.spaces.book.value; spaceSaid = n to (b.from ?: "") } }
    // How far a pinch has got (0..1): home shrinks with the fingers, then springs into the styles or back if let go early.
    var livePinch by remember { mutableFloatStateOf(0f) }
    val pinchShown by animateFloatAsState(if (styles) 1f else livePinch, if (motion) spring(0.72f, Spring.StiffnessMediumLow) else spring(1f, 10_000f), label = "pinch")
    // Desktop's A–Z drawer, pulled up from anywhere on home.
    val drawerScope = androidx.compose.runtime.rememberCoroutineScope()
    val drawer = remember { DrawerControl(drawerScope) }
    // Pressing Home while already home closes whatever is open, like every launcher.
    LaunchedEffect(homePresses) { picking = false; deskOverview.open = false; deskOverview.homeTick = homePresses; searching = false; settingsOpen = false; editing = false; place.picked = null; peeking = false; draft = null; styles = false; spacesOpen = false; drawer.hide() }
    // The showy effects, as chosen in settings; none with animations off.
    val fxNow = if (motionOn()) settings.effects.now else Effects.Calm
    val fxScope = androidx.compose.runtime.rememberCoroutineScope()
    val leaving = remember { Leaving(fxScope) }
    // More on home than fits: things fold, one after another, until the favourites fit above the dock.
    val homeRoom = remember { HomeRoom() }
    val water = remember { Water() }
    var gearBox by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var dialBox by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    // Leaving settings with choices still waiting asks what to do with them instead of losing them.
    fun leave(open: Boolean, page: SettingsPage?) {
        if (!open && LookStudio.pending(draft, ownSettings)) { confirmClose = true; return }
        if (open) { settingsOpen = true; settingsPage = page }
        else leaving.leave("settings", fxNow.goodbye, gearBox) { settingsOpen = false; settingsPage = page; draft = null }
    }
    // One Back handler for all of settings: a page goes back to the list, and the list closes settings.
    BackHandler(enabled = settingsOpen && !peeking) { val next = SettingsBack.next(SettingsBack.State(settingsOpen, settingsPage)); leave(next.open, next.page) }
    BackHandler(enabled = peeking) { peeking = false }
    BackHandler(enabled = styles) { styles = false }
    BackHandler(enabled = !settingsOpen && searching) { searching = false }
    // The clock opened into the month, and the notes you write from the dial.
    var clockOpen by remember { mutableStateOf(false) }; var weatherOpen by remember { mutableStateOf(false) }
    var notesOpen by remember { mutableStateOf(false) }
    var noteFirst by remember { mutableStateOf<Long?>(null) }
    fun closeMonth() {
        val box = place.boxes[HomePart.Clock]
        leaving.leave("month", fxNow.goodbye, box?.let { androidx.compose.ui.geometry.Rect(it.left, it.top, it.left + it.width * 0.5f, it.top + minOf(it.height, 200f)) }) { clockOpen = false }
    }
    BackHandler(enabled = clockOpen && !settingsOpen && !searching) { closeMonth() }
    // Slid sideways, the clock takes home through the day and back.
    val dayScope = androidx.compose.runtime.rememberCoroutineScope()
    val travel = remember { DayTravel(dayScope, { repo.dayFixed?.now ?: System.currentTimeMillis() }, { m, now -> repo.dayFixed?.let { f -> DayRide.marks(f, DayDig.span(now, f.zone, DayDig.PAST).first..now).filter { it.kind == m.kind } } ?: traceDay(view.context, repo.apps.value.associate { it.pkg to it.label }, m, now) }) { now, span -> repo.dayFixed ?: readDay(view.context, repo.apps.value.associate { it.pkg to it.label }, now, span) } }
    travel.motion = motion
    val hintMemory by repo.hints.memory.collectAsState()
    BackHandler(enabled = travel.on && !settingsOpen && !searching) { travel.goHome() }
    LaunchedEffect(homePresses) { travel.stop() }
    // Pressing Home puts them away; a note picked in search opens after that, because opening it brings home back too.
    val noteAsked by HomeNotes.open.collectAsState()
    var clockAsking by remember { mutableStateOf(false) }
    val noteUntil = remember { LongArray(1) }
    LaunchedEffect(homePresses) {
        if (clockAsking) clockAsking = false else clockOpen = false
        if (HomeNotes.open.value == null && android.os.SystemClock.elapsedRealtime() > noteUntil[0]) notesOpen = false
    }
    // Coming home counts as pressing Home, sometimes twice, so a note just asked for stays through that.
    LaunchedEffect(noteAsked) { noteAsked?.let { noteUntil[0] = android.os.SystemClock.elapsedRealtime() + 1_500; noteFirst = it; searching = false; settingsOpen = false; notesOpen = true; HomeNotes.open.value = null } }
    fun openSettings(page: SettingsPage? = null) { editing = false; place.picked = null; deskOverview.open = false; settingsPage = page; settingsOpen = true }
    // What a swipe, double tap or hold on an empty part of the screen does is the owner's choice (settings, Gestures).
    var shadeUp by remember { mutableStateOf(false) }
    var starting by remember { mutableStateOf(false) }
    var peopleOpen by remember { mutableStateOf(false) }
    val shade = remember(motion) { ShadePull(dayScope, motion) { shadeUp = false } }
    fun pullShade() { drawer.hide(); searching = false; shadeUp = true }
    LaunchedEffect(homePresses) { starting = false; peopleOpen = false; if (shadeUp) shade.close() }
    val settingsNow by androidx.compose.runtime.rememberUpdatedState(settings)
    fun perform(g: GestureAction) { if (!place.on) when (g) {
        GestureAction.None -> Unit
        GestureAction.Apps -> { searching = false; drawer.openAt(null) }
        GestureAction.Search -> { drawer.hide(); searching = true }
        GestureAction.Shade -> { pullShade(); shade.open() }
        GestureAction.Notifications -> repo.pullShade(false)
        GestureAction.QuickSettings -> repo.pullShade(true)
        GestureAction.Ultimate -> onOpenUltimate()
        GestureAction.SystemSettings -> repo.openSystemSettings()
        GestureAction.EditPanel -> { if (settings.homeStyle == HomeStyle.Desktop) { drawer.hide(); deskOverview.open = true } else editing = true }
        GestureAction.Styles -> { searching = false; styles = true }
        GestureAction.Spaces -> { searching = false; drawer.hide(); spacesOpen = true }
        GestureAction.Terminal -> if (!app.ultimate.edge.EdgeGestureService.terminal()) onOpenTool("terminal", null)
        GestureAction.NextSpace -> SpaceMath.after(repo.spaces.book.value)?.let { s -> stepInto(s.id) } ?: run { spacesOpen = true }
    } }
    val performNow by androidx.compose.runtime.rememberUpdatedState<(GestureAction) -> Unit>(::perform)

    // The rail's drag: where the finger is (in the rail's own coordinates) and whether it is down.
    var dragging by remember { mutableStateOf(false) }
    var fingerY by remember { mutableFloatStateOf(0f) }
    var fingerX by remember { mutableFloatStateOf(0f) }
    var railTop by remember { mutableFloatStateOf(0f) }
    var railHeight by remember { mutableFloatStateOf(1f) }
    var railLeft by remember { mutableFloatStateOf(0f) }
    // The panel of apps for the current letter, measured so the finger can slide onto a row.
    var panelTop by remember { mutableFloatStateOf(0f) }
    var hovered by remember { mutableStateOf<String?>(null) }
    // How many rows of the letter's list are on screen (a long list is cut to fit and scrolls), so only those can be slid onto.
    var panelRows by remember { mutableIntStateOf(Int.MAX_VALUE) }

    // Springs: the wave swells in and out with a bounce, and its centre follows the finger a moment behind, so a quick slide
    // overshoots and wobbles back like jelly. With animations off it simply snaps.
    val wave by animateFloatAsState(if (dragging) 1f else 0f, if (motion) spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow) else spring(1f, 10_000f), label = "wave")
    val follow by animateFloatAsState(fingerY, if (motion) spring(0.45f, Spring.StiffnessMediumLow) else spring(1f, 10_000f), label = "follow")
    val inset = with(density) { 22.dp.toPx() }
    val usable = (railHeight - 2 * inset).coerceAtLeast(1f)
    // The letter stays put until the finger is clearly on the next one, so a wobbly slide doesn't flicker between two.
    var held by remember { mutableStateOf<Int?>(null) }
    val rawPos = LauncherMath.position(fingerY, inset, usable, letters.size)
    val index = if (dragging) LauncherMath.indexSticky(rawPos, held, letters.size) else LauncherMath.index(rawPos, letters.size)
    androidx.compose.runtime.SideEffect { held = if (dragging) index else null }
    val indexNow by androidx.compose.runtime.rememberUpdatedState(index)
    val current: Char? = if (dragging) letters.getOrNull(index) else null
    LaunchedEffect(index, dragging) { if (dragging && settings.railTicks) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    val pop = remember { Animatable(1f) }
    LaunchedEffect(current) { if (current != null && motion) { pop.snapTo(0.6f); pop.animateTo(1f, spring(Spring.DampingRatioHighBouncy, Spring.StiffnessMedium)) } }

    val shown = current?.let { LauncherMath.appsFor(apps, it, settings.drawerSort) }.orEmpty()
    // The rail's touch handler runs for the whole drag, so it reads the newest values through these instead of restarting
    // (a restart in the middle of a drag would drop the finger).
    val lettersNow by androidx.compose.runtime.rememberUpdatedState(letters)
    val appsNow by androidx.compose.runtime.rememberUpdatedState(apps)
    val rowPx = with(density) { 56.dp.toPx() }

    val flingDrag = remember { FlingDrag() }
    val rootView = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(rootView) { onDispose { repo.touched.forget() } }
    val stretchScope = androidx.compose.runtime.rememberCoroutineScope()
    val stretch = remember { Stretch(stretchScope) }
    // Where the header (clock and live line) ends and the dock begins, so the letter rail sits between them instead of under either.
    var rootH by remember { mutableFloatStateOf(0f) }
    var headerBottom by remember { mutableFloatStateOf(0f) }
    var dockTop by remember { mutableFloatStateOf(0f) }
    val fingerDownY = remember { FloatArray(1) }
    var dockH by remember { mutableStateOf(DOCK_HEIGHT) }

    val pulseBackdrop = settings.backdrop == Backdrop.Pulse
    val galaxy = remember(settings.backdrop) { if (settings.backdrop == Backdrop.Galaxy) app.ultimate.core.AliveField() else null }
    val ambientMs by rememberHudFrameClock(active = pulseBackdrop, motion = motion)
    val lightTick = rememberLightTick()
    val tilt = rememberTilt(settings.tilt && motion && autoLoad)
    val dockGlideScope = androidx.compose.runtime.rememberCoroutineScope()
    val dockGlide = remember { Glide(dockGlideScope) }; val dialGlide = remember { Glide(dockGlideScope) }
    val unfolding = { place.unfold.moving(android.os.SystemClock.uptimeMillis()) }
    // Each style's own toy (Lists has its dial). Read only while one is on screen, or its picture in the style picker.
    val toys = if (settings.toys && (styles || settings.homeStyle != HomeStyle.Lists)) rememberToys(repo, homePresses, openTool = onOpenTool, open = { f -> when (f) {
        SideFace.Note -> { noteFirst = null; notesOpen = true }
        SideFace.Next -> clockOpen = true
        SideFace.Battery -> onOpenTool("tune", null)
        else -> Unit
    } }) else null
    androidx.compose.runtime.CompositionLocalProvider(LocalGalaxy provides galaxy, LocalToys provides toys, LocalHomeRoom provides (if (settings.homeStyle == HomeStyle.Lists) homeRoom else null), LocalEffects provides fxNow, LocalLeaving provides leaving, LocalTilt provides tilt, LocalFlingDrag provides flingDrag, LocalLauncherTheme provides settings.accent, LocalLook provides look, LocalDrawer provides drawer) {
    val still by androidx.compose.runtime.rememberUpdatedState(fxNow.water && !settingsOpen && !searching && !styles && !notesOpen && !place.on)
    // Coming home lands softly in it.
    val firstPress = remember { homePresses }
    LaunchedEffect(homePresses) { if (homePresses != firstPress && still && rootH > 0f) water.drop(Offset(view.width / 2f, rootH), 0.55f) }
    // The helper has weight here: where it hits a wall, or drips on the floor, the water moves.
    LaunchedEffect(Unit) { app.ultimate.orb.Buddy.bumps.collect { b -> if (still && view.hasWindowFocus()) water.drop(Offset(b.x, b.y), b.strength) } }
    // An app you leave goes away like everything else: Android moves its window, this plays its card into its icon.
    val showLeaving by androidx.compose.runtime.rememberUpdatedState(fxNow.apps && fxNow.goodbye != Goodbye.Fade && (autoLoad || AppLeaving.forTests != null))
    androidx.compose.runtime.SideEffect { AppLeaving.wanted = showLeaving }
    LaunchedEffect(homePresses) {
        if (homePresses == firstPress || !showLeaving) return@LaunchedEffect
        val w = view.width.toFloat(); val h = view.height.toFloat(); if (w < 2 || h < 2) return@LaunchedEffect
        val floor = androidx.compose.ui.geometry.Rect(w / 2 - 40, h - 8, w / 2 + 40, h)
        AppLeaving.screen(w, h)?.let { real ->
            val into = AppLeaving.last(view.context)?.let { leaving.icons[it] } ?: floor
            AppLeaving.used(); leaving.away(real, androidx.compose.ui.geometry.Rect(0f, 0f, w, h), into, fxNow.goodbye); return@LaunchedEffect
        }
        val pkg = AppLeaving.last(view.context) ?: return@LaunchedEffect
        val into = leaving.icons[pkg] ?: floor; val how = leaving.pick(fxNow.goodbye)
        // Only the effect, over home as it is: fire sweeps up the screen, or the app's icon breaks or pours back into its place.
        if (how == Goodbye.Burn) { leaving.away(AppLeaving.nothing, androidx.compose.ui.geometry.Rect(0f, 0f, w, h), into, how); return@LaunchedEffect }
        val side = minOf(w * 0.42f, h * 0.24f); val box = androidx.compose.ui.geometry.Rect(Offset((w - side) / 2, (h - side) / 2), androidx.compose.ui.geometry.Size(side, side))
        val pic = AppLeaving.icon(view.context, pkg) ?: return@LaunchedEffect
        // Poured, an icon only smears. It goes home whole, and lands.
        if (how == Goodbye.Lamp) { val s = side * 0.68f; leaving.home(pkg, pic, androidx.compose.ui.geometry.Rect(Offset((w - s) / 2, (h - s) / 2), androidx.compose.ui.geometry.Size(s, s)), floor.translate(0f, s)) { if (still) water.drop(it, 0.5f) }; return@LaunchedEffect }
        leaving.away(pic, box, into, how)
    }
    val dark = repo.darkFixed ?: rememberDark(fxNow.night && !settingsOpen); val nightTouch = remember { NightTouch() }
    Box(Modifier.fillMaxSize().water(water.takeIf { fxNow.water }).background(Brush.verticalGradient(settings.backdrop.colors))
        .then(if (galaxy != null) Modifier.aliveTouch(galaxy, rings = !fxNow.water) else Modifier)
        .nightTouch(nightTouch, dark)
        .splash(water) { still && drawer.pull < 0.05f }
        .onSizeChanged { rootH = it.height.toFloat(); if (motion) place.unfold.sized(it.width, android.os.SystemClock.uptimeMillis()) }
        .then(if (motion) Modifier.rememberTouch(repo.touched, rootView) else Modifier)
        .drawBehind {
            if (!pulseBackdrop) return@drawBehind
            // Very slow ambient HUD glow (~24 s cycle, static calm glow under reduced motion), kept subtle so near-black contrast never drops.
            val phase = if (motion) (ambientMs / 24_000.0) * 2.0 * PI else 0.65
            val cx = size.width * (0.72f + 0.14f * cos(phase).toFloat())
            val cy = size.height * (0.20f + 0.10f * sin(phase).toFloat())
            drawCircle(
                Brush.radialGradient(
                    colors = listOf(look.glow.copy(alpha = 0.22f), look.glow.copy(alpha = 0.06f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = size.maxDimension * 0.62f,
                ),
                radius = size.maxDimension * 0.62f,
                center = Offset(cx, cy),
            )
            // Subtle architectural top/bottom HUD hairlines.
            val hairline = 1.dp.toPx()
            drawLine(look.grid.copy(alpha = 0.55f), Offset(28.dp.toPx(), size.height * 0.96f), Offset(size.width - 28.dp.toPx(), size.height * 0.96f), hairline)
        }
        // Two fingers pinched together anywhere on home show every style (watched before the styles' own drags, which still get one finger).
        .pointerInput(Unit) {
            awaitEachGesture {
                // Where the finger really came down: a drag only reports itself after it has moved, a long way on a quick flick.
                fingerDownY[0] = awaitFirstDown(requireUnconsumed = false).position.y
                var zoom = 1f
                do {
                    val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    if (event.changes.count { it.pressed } >= 2) {
                        zoom *= event.calculateZoom()
                        livePinch = PinchMath.progress(zoom)
                        if (PinchMath.opens(zoom)) { event.changes.forEach { it.consume() }; haptic.performHapticFeedback(HapticFeedbackType.LongPress); performNow(if (settingsNow.homeStyle == HomeStyle.Desktop) GestureAction.EditPanel else GestureAction.Styles); break }
                        if (PinchMath.spreads(zoom) && !place.on) { event.changes.forEach { it.consume() }; haptic.performHapticFeedback(HapticFeedbackType.LongPress); performNow(GestureAction.Spaces); break }
                    }
                } while (event.changes.any { it.pressed })
                livePinch = 0f
            }
        }
        // What a swipe does is chosen in Gestures. Up pulls every app up under the finger, unless you chose something else; the others wait for a real swipe,
        // not the first few pixels of a scroll.
        .pointerInput(Unit) {
            var total = 0f
            // The sheet of apps is coming up under the finger.
            var pulling = false
            // Ultimate's shade is coming down under it.
            var shading = false; val speed = androidx.compose.ui.input.pointer.util.VelocityTracker(); var went = 0f
            // A swipe that starts on or just above the dock was meant for the dock, so it never opens search.
            var forDock = false
            fun end() { if (pulling) drawer.release(); if (shading) shade.release(speed.calculateVelocity().y); stretch.release(); total = 0f; pulling = false; shading = false }
            detectVerticalDragGestures(onDragStart = { total = 0f; pulling = false; shading = false; speed.resetTracking(); went = 0f; stretch.start(); forDock = settingsNow.smartDock && settingsNow.homeStyle == HomeStyle.Lists && dockTop > 0f && fingerDownY[0] > dockTop - 28.dp.toPx() }, onDragEnd = ::end, onDragCancel = ::end) { c, dy ->
                went += dy; speed.addPosition(c.uptimeMillis, Offset(0f, went))
                if (!pulling && !shading && settingsNow.swipeDown == GestureAction.Shade && !deskOverview.open && !place.on && !forDock && dy > 0 && total == 0f && !dragging) { shading = true; pullShade(); shade.grab(size.height.toFloat()) }
                if (!pulling && !shading && (settingsNow.homeStyle == HomeStyle.Desktop || settingsNow.swipeUp == GestureAction.Apps) && !deskOverview.open && !place.on && !forDock && dy < 0 && total == 0f && !dragging) { pulling = true; drawer.dragStart(size.height.toFloat()) }
                if (shading) shade.by(dy) else if (pulling) drawer.dragBy(dy)
                else if (!dragging && !forDock) {
                    total += dy
                    if (motion) stretch.by(dy, 64.dp.toPx())
                    if (total < -72.dp.toPx()) { performNow(settingsNow.swipeUp); total = 0f }
                    else if (total > 72.dp.toPx()) { performNow(settingsNow.swipeDown); total = 0f }
                }
            }
        }
        ) {
        if (galaxy != null) GalaxyHome(galaxy, LocalLauncherTheme.current, tilt, homePresses, fxNow.drift)
        // With animations off the sky is still the real one; it only doesn't move.
        val realSky = settings.effects.sky && settings.effects.on && HomeSky.suits(settings.backdrop) && !SkyFixed.none
        if (realSky) HomeSkyLayer(galaxy, if (travel.on) ({ travel.at }) else null, homePresses, motion) { dockTop }
        // Double tap and press-and-hold on empty space: a layer behind everything, so an app row's own hold (its menu), the rail and the
        // buttons keep their touches and only the bare background reaches this.
        Box(Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures(
                onDoubleTap = { performNow(settingsNow.doubleTap) },
                onLongPress = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); performNow(settingsNow.longPress) },
            )
        })

        if (fxNow.night) NightHome(dark, nightTouch, look.fg, motion)
        val sky by animateFloatAsState(if (travel.on) 1f else 0f, androidx.compose.animation.core.tween(if (motion) 350 else 0), label = "sky")
        val zone = remember { java.time.ZoneId.systemDefault() }
        if (!realSky) Box(Modifier.fillMaxSize().daySky(travel, zone) { sky })

        // ---- left: clock, favourites, or the letter's apps
        // A look with centred favourites centres everything, with the same room either side (the rail is out of the way, or hidden).
        val centred = settings.favLayout == FavLayout.Centered
        // A home style other than the original holds every app itself, so it has no letter rail and uses the room the rail would have had.
        val styled = settings.homeStyle != HomeStyle.Lists
        // What is worth offering right now: refreshed every half minute and whenever you come home.
        var nowItems by remember { mutableStateOf<List<Now>>(emptyList()) }
        // An app that is already one tap away here doesn't need offering again.
        val onHome = favs.take(settings.favouritesShown).toSet()
        // A recording that starts or stops changes the row at once, not at the next look.
        val context = androidx.compose.ui.platform.LocalContext.current
        val senses = remember { (context.applicationContext as? app.ultimate.UltimateApp)?.senses }
        val recordingNow = senses?.sessions?.collectAsState()?.value?.any { it.id == "movement.record" } == true
        val inFront = androidx.lifecycle.compose.LocalLifecycleOwner.current
        LaunchedEffect(homePresses, apps.size, onHome, recordingNow) { inFront.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { while (true) {
            nowItems = repo.now(onHome)
            // On home he asks about a walk himself.
            app.ultimate.orb.OrbService.walk(context)
            delay(30_000)
        } } }
        // The one thing you're in the middle of, if any.
        val drive = if (hasDrive) rememberDrive { onOpenTool("drive", it) } else null
        androidx.compose.runtime.SideEffect { repo.spaces.car = drive != null && (drive.driving || drive.carName != null) }
        val floating by app.ultimate.core.PopOut.active.collectAsState()
        val offer by app.ultimate.core.PopOut.offer.collectAsState()
        val candidate = if (settings.moments) rememberMoment(repo, drive) else null
        val moment = candidate?.takeUnless {
            floating && offer?.owner == "drive" && it.kind == app.ultimate.moments.MomentKind.Driving
        }
        // The home that adapts: what it is set up for right now, if anything. Never while you're arranging it.
        val sceneNow = rememberScene(repo, settings.scenes, drive, homePresses, live = autoLoad)
        val scene = sceneNow.takeIf { !place.on }
        // The smart dock along the bottom: the apps you open that aren't already favourites on screen. Refreshed each minute and on coming home.
        val dockHidden by repo.dockHidden.collectAsState()
        val dockPinned by repo.dockPinned.collectAsState()
        var dockApps by remember { mutableStateOf<List<String>>(emptyList()) }
        val favsOnScreen = favs.take(settings.favouritesShown).toSet()
        LaunchedEffect(homePresses, apps.size, favsOnScreen, dockHidden, dockPinned, settings.smartDock) {
            if (!settings.smartDock) { dockApps = emptyList(); return@LaunchedEffect }
            while (true) { dockApps = repo.dock(favsOnScreen + dockPinned); delay(60_000) }
        }
        // The dock carries search and the way into Ultimate, so it shows even before it has learned anything.
        val dockShown = settings.smartDock && settings.homeStyle == HomeStyle.Lists
        // Home steps right back while you search, so the clock doesn't show through the results.
        val homeSeen by animateFloatAsState(if (searching) 0f else 1f, androidx.compose.animation.core.tween(160), label = "homeSeen")
        // Pulling search away brings home back as it goes.
        val away = remember(searching) { PullAway(drawerScope) { searching = false } }
        val seen = { h: Float -> maxOf(homeSeen, (away.y / (h * 0.4f)).coerceIn(0f, 1f)) }
        // The month takes the room under the clock: everything else fades out of its way and comes back when it closes.
        val rest by animateFloatAsState(if (clockOpen || travel.on) 0f else 1f, androidx.compose.animation.core.tween(if (motion) 180 else 0), label = "rest")
        val restShown by remember { androidx.compose.runtime.derivedStateOf { rest > 0.02f } }
        val sideFacts = if (settings.dial.isNotEmpty() && !styled) rememberSideFacts(repo, settings.dial, homePresses) else null
        val sideCards = remember(sideFacts, settings.dial, scene?.kind) { sideFacts?.let { SideCards.build(settings.dial, it, driving = scene?.kind == SceneKind.Car) }.orEmpty() }
        // Moving and resizing, right here. Only the original home is free to reorder; the other styles fill the screen themselves.
        val arrange = if (styled) settings.arrange.copy(order = HomePart.entries) else settings.arrange
        val keep: (HomeArrange) -> Unit = { a -> repo.update { it.copy(arrange = if (styled) a.copy(order = it.arrange.order) else a) } }
        // Covered by the list of apps, home isn't read out by a screen reader.
        val covered by remember { androidx.compose.runtime.derivedStateOf { drawer.pull > 0.99f } }
        val unseen = if (covered) Modifier.clearAndSetSemantics {} else Modifier
        Column(Modifier.fillMaxSize().then(unseen).graphicsLayer {
                // Shrinks with a pinch on the way to the styles, and sinks back while the drawer comes up over it.
                val sc = PinchMath.homeScale(pinchShown) * (1f - 0.06f * drawer.pull)
                scaleX = sc; scaleY = sc; alpha = (1f - 0.45f * pinchShown) * (1f - 0.8f * drawer.pull) * seen(size.height)
            }.statusBarsPadding().navigationBarsPadding().padding(start = if (styled) 20.dp else 28.dp, end = if (centred || styled) (if (styled) 20.dp else 28.dp) else 20.dp, top = 48.dp,
                // While moving things, the bar at the bottom needs its room too, or it covers the last part.
                bottom = maxOf(if (dockShown) dockH + 24.dp else 0.dp, if (place.on) 150.dp else 0.dp))
            .onGloballyPositioned { place.room = androidx.compose.ui.geometry.Rect(it.positionInRoot(), androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat())) },
            horizontalAlignment = if (centred) Alignment.CenterHorizontally else Alignment.Start) {
            // The clock (with its lines), the cards and the apps, in your order. A clock at the top uses the full width, and the rail starts below it;
            // everything else keeps clear of the rail.
            val headed = arrange.order.first() == HomePart.Clock && arrange.spot(HomePart.Clock).gap < 60
            val railPad = if (centred || styled) 0.dp else 76.dp
            // In the car the favourites come first: with no room for both, your cards step aside until you're out of it.
            val inCar = scene?.kind == SceneKind.Car
            val hasCards = settings.homeStyle != HomeStyle.Desktop && settings.cards.isNotEmpty() && !(inCar && !styled && homeRoom.level >= RoomMath.CARDS)
            val hasNow = settings.suggestions && nowItems.isNotEmpty() && moment == null
            if (!headed) headerBottom = 0f
            val small by repo.sceneMemory.collectAsState()
            val mayAsk = roomToAsk(); val airShown = app.ultimate.weather.WeatherStore.let { a -> val yes by a.allowed.collectAsState(); val got by a.flow.collectAsState(); a.can && !SkyFixed.none && yes != false && (if (yes == null) mayAsk else got != null) }
            LaunchedEffect(scene?.key) { homeRoom.sceneOpen = if (scene != null && scene.kind in small.small) false else null }
            LaunchedEffect(homeRoom.music) { homeRoom.musicOpen = null }
            // While the month, the day or a letter is open, or things are being moved, home stays folded as it is.
            val resting = !styled && current == null && !clockOpen && !travel.on && !place.on && restShown
            if (resting) {
                val things = listOf(scene != null && !scene.away, homeRoom.music, moment != null, homeRoom.sceneOpen == true, homeRoom.musicOpen == true).count { it }
                val key = listOf(scene?.key, scene?.away, sideCards.isNotEmpty(), moment?.key, homeRoom.music, homeRoom.sceneOpen, homeRoom.musicOpen, settings.cards, settings.favLayout, settings.dockLabels, settings.dockIcons, arrange, favs.size, dockH, rootH, airShown)
                LaunchedEffect(key) { homeRoom.shows(key, things, rootH) }
            }
            arrange.order.forEachIndexed { at, part -> androidx.compose.runtime.key(part) {
                // The first part starts at the top; the ones after it keep the distance the look has.
                when (part) {
                    HomePart.Clock -> {
                        if (at > 0) Spacer(Modifier.height(20.dp))
                        ArrangePart(part, place, arrange, centred, keep, Modifier.graphicsLayer { translationY = stretch.now }.fillMaxWidth().padding(end = if (headed) 0.dp else railPad).alpha(if (headed || current == null) 1f else 0f)
                            .onGloballyPositioned { if (headed && current == null && !dragging && !clockOpen && !travel.on) headerBottom = it.positionInRoot().y + it.size.height }, swaps = !styled, shown = settings.clockLayout != ClockLayout.Hidden) {
                            // What fills the width under the clock doesn't move it: the clock keeps the place it was dragged to.
                            val side = androidx.compose.ui.BiasAlignment.Horizontal((arrange.spot(HomePart.Clock).x ?: if (centred) 0.5f else 0f) * 2 - 1)
                            Column(horizontalAlignment = side) {
                                Column(Modifier.fitWidth().slideDay(travel, !clockOpen && !place.on && !styled, { view.width.toFloat() }, tick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }, onDug = { repo.hints.finish(HomeHint.Dig); app.ultimate.orb.Fresh.did(view.context, "dig") }, onUsed = { travel.patient = talkBack(view.context); repo.hints.finish(HomeHint.Slide) })
                                    .touchClock(clockOpen, onTap = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); if (travel.on) travel.goHome() else { if (clockOpen) closeMonth() else clockOpen = true; repo.hints.finish(HomeHint.Month) } },
                                    onEdit = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); clockOpen = false; travel.stop(); place.picked = HomePart.Clock; repo.hints.finish(HomeHint.Move) }),
                                    horizontalAlignment = if (centred) Alignment.CenterHorizontally else Alignment.Start) { ClockBlock(onOpenUltimate, settings, entry = !dockShown, ride = if (travel.on) ({ travel.at }) else null) }
                                if (!clockOpen && !travel.on) WeatherLine(Modifier.padding(top = 6.dp)) { weatherOpen = true }
                                if (!clockOpen && !travel.on) app.ultimate.capture.RecordingLine(LocalLook.current.fg, LocalLook.current.face, Modifier.padding(top = 14.dp))
                                if (settings.liveLine && settings.homeStyle != HomeStyle.Desktop && !clockOpen && !travel.on && scene?.kind != SceneKind.Buds) LiveLineView(repo, Modifier.padding(top = 14.dp))
                                androidx.compose.animation.AnimatedVisibility(travel.on,
                                    enter = if (motion) androidx.compose.animation.expandVertically(spring(0.8f, Spring.StiffnessMedium), expandFrom = Alignment.Top) + androidx.compose.animation.fadeIn() else androidx.compose.animation.EnterTransition.None,
                                    exit = if (motion) androidx.compose.animation.shrinkVertically(shrinkTowards = Alignment.Top) + androidx.compose.animation.fadeOut() else androidx.compose.animation.ExitTransition.None) {
                                    DayPanel(travel, Modifier.padding(top = 14.dp)) { m -> travel.stop(); openMark(view.context, repo, m, onOpenTool) }
                                }
                                val hint = hintMemory.next(HomeHints.today()).takeIf { (autoLoad || repo.dayFixed != null) && !styled && !clockOpen && !travel.on && !place.on && current == null && moment == null && scene == null && !searching }
                                if (hint != null) HintLine(hint, Modifier.padding(top = 12.dp)) { repo.hints.finish(hint) }
                                androidx.compose.animation.AnimatedVisibility(clockOpen,
                                    enter = if (motion) androidx.compose.animation.expandVertically(spring(0.75f, Spring.StiffnessMediumLow), expandFrom = Alignment.Top) + androidx.compose.animation.fadeIn() + androidx.compose.animation.scaleIn(spring(0.7f, Spring.StiffnessMediumLow), 0.9f, androidx.compose.ui.graphics.TransformOrigin(0f, 0f)) else androidx.compose.animation.EnterTransition.None,
                                    exit = if (motion) androidx.compose.animation.shrinkVertically(shrinkTowards = Alignment.Top) + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(if (fxNow.goodbye == Goodbye.Fade) 200 else 30)) else androidx.compose.animation.ExitTransition.None) { ClockPanel(Modifier.padding(top = 14.dp).canLeave("month"), onAsking = { clockAsking = true }) }
                            }
                        }
                        // While a letter's apps are open they need the room. Clear of the rail, so the letters keep theirs.
                        MomentSlot(repo, moment.takeIf { current == null && !clockOpen && !travel.on }, onOpenTool, Modifier.padding(top = 14.dp, end = railPad))
                        SceneSlot(repo, scene?.takeIf { !it.away && current == null && !clockOpen && !travel.on }, tight = moment != null || scene?.kind == SceneKind.Car, onMonth = { clockOpen = true }, brief = moment?.kind == app.ultimate.moments.MomentKind.Driving, modifier = Modifier.padding(top = if (scene?.kind == SceneKind.Car) 4.dp else 14.dp, end = railPad))
                    }
                    HomePart.Cards -> {
                        if (at == 1 && scene?.kind != SceneKind.Car) Spacer(Modifier.height(if (hasCards) 24.dp else 36.dp))
                        // Desktop keeps its cards on its Today page, with your widgets.
                        ArrangePart(part, place, arrange, centred, keep, Modifier.graphicsLayer { translationY = stretch.now * 0.8f; alpha = rest }.fillMaxWidth().padding(end = railPad), swaps = !styled, shown = current == null && restShown && (hasCards || hasNow)) {
                            if (current == null && restShown && (hasCards || hasNow)) Column {
                                if (hasCards) HomeCardsBlock(settings.cards, cardData, cardData.at, onOpenTool)
                                if (hasNow && (styled || homeRoom.level < RoomMath.CARDS)) { NowRow(repo, nowItems); Spacer(Modifier.height(20.dp)) }
                            }
                        }
                    }
                    HomePart.Apps -> {
                        if (inCar && !styled) Spacer(Modifier.height(8.dp)) else if (at == 1) Spacer(Modifier.height(24.dp))
                        val favAlpha = if (current != null) 0f else 1f
                        val dock = favs.mapNotNull { pkg -> apps.firstOrNull { it.pkg == pkg } }.take(settings.favouritesShown)
                        // Last, the apps take all the room that is left; with something under them, only what they need.
                        val room = Modifier.fillMaxWidth().weight(1f, fill = at == arrange.order.lastIndex)
                        if (!restShown) Box(room)
                        else if (styled) Box(room.graphicsLayer { alpha = rest }) { androidx.compose.runtime.CompositionLocalProvider(LocalOpenTool provides onOpenTool, LocalCardData provides cardData, LocalDeskOverview provides deskOverview,
                            LocalHomeActions provides HomeActions(
                                wallpaper = { deskOverview.open = false; repo.changeWallpaper() },
                                styles = { deskOverview.open = false; searching = false; styles = true },
                                settings = { openSettings() },
                                longPress = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); performNow(settingsNow.longPress) })) {
                            HomeStyleBlock(settings.homeStyle, repo, apps, dock, settings, onSearch = { searching = true }, Modifier.fillMaxSize())
                        } }
                        else androidx.compose.foundation.layout.BoxWithConstraints(room.graphicsLayer { translationY = stretch.now * 0.6f; alpha = rest }) {
                            // The dial stands beside the favourites, a little closer to the letters than they do. With no room for both, there is no dial.
                            val rowed = settings.favLayout == FavLayout.List && settings.dockLabels || settings.favLayout == FavLayout.Numbered
                            val spotScale = arrange.spot(part).scale
                            val row = 62f * settings.dockIcons.scale.coerceAtLeast(1f) * spotScale; val icon = 60f * settings.dockIcons.scale * spotScale
                            val icons = homeRoom.level >= RoomMath.ICONS
                            // The gap you left above them is the first thing to give way. While moving things it is what you set.
                            val gapSet = arrange.spot(part).gap.toFloat()
                            val gap = if (place.on) gapSet else RoomMath.gap(gapSet, maxHeight.value, if (rowed && !icons) row * dock.size * (scene?.grow ?: 1f) else if (inCar) maxHeight.value else icon)
                            val free = maxHeight.value - gap
                            val fit = if ((icons || inCar && settings.favLayout == FavLayout.List && !settings.dockLabels) && dock.isNotEmpty() && !place.on)
                                RoomMath.icons(dock.size, maxWidth.value - railPad.value, free, if (inCar) 64f else maxOf(44f, 30f * settings.dockIcons.scale * spotScale)) else null
                            val bigger by animateFloatAsState(if (rowed && !icons) HomeScenes.grow(scene?.grow ?: 1f, dock.size, row, free) else 1f,
                                if (motion) spring(0.8f, Spring.StiffnessMediumLow) else spring(1f, 10_000f), label = "bigger")
                            val dialWide = if (sideCards.isEmpty() || centred || fit != null || maxHeight.value < RoomMath.DIAL) null else SideRoom.width(maxWidth.value, bigger)?.dp
                            val need = RoomMath.need(dock.size, rowed, row, icon, homeRoom.level, inCar)
                            val names = RoomMath.need(dock.size, rowed, row, icon, RoomMath.CARDS, inCar)
                            LaunchedEffect(maxHeight, need, names, homeRoom.level, resting) { if (resting) { delay(90); homeRoom.settled(maxHeight.value, need, names, side = sideCards.isNotEmpty() && !centred && !inCar && SideRoom.width(maxWidth.value) != null) } }
                            // Never half under the dock: without room for one, none is drawn. The dock and search still have them.
                            val seenAtAll = place.on || maxHeight.value >= minOf(if (rowed && !icons) row else icon, need) * 0.85f
                            ArrangePart(part, place, if (gap == gapSet) arrange else arrange.with(part, arrange.spot(part).copy(gap = gap.roundToInt())), centred, keep, Modifier.fillMaxWidth().padding(end = if (dialWide != null) DIAL_RAIL + dialWide + 6.dp else railPad), shown = dock.isNotEmpty() && seenAtAll) {
                                val d = LocalDensity.current
                                androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides androidx.compose.ui.unit.Density(d.density * bigger, d.fontScale)) {
                                    if (seenAtAll) FavouritesBlock(repo, dock, favs.isEmpty() && apps.isNotEmpty(), if (icons) settings.copy(favLayout = FavLayout.List, dockLabels = false) else settings, Modifier.alpha(favAlpha), fit?.let { it.first / spotScale to it.second })
                                }
                            }
                            if (dialWide != null && current == null && !place.on) SideDial(sideCards, repo.dialAt, lead = scene?.dial, onRest = { repo.dialAt = it }, onChoose = { openSettings(SettingsPage.Home) },
                                onOpen = { c -> if (!runSide(view.context, c)) when (c.face) {
                                    SideFace.Note -> { noteFirst = null; notesOpen = true }
                                    SideFace.Next -> clockOpen = true
                                    SideFace.Battery -> onOpenTool("tune", null)
                                    SideFace.Record -> runCatching { view.context.startActivity(app.ultimate.capture.Record.ask(view.context)) }.onFailure { onOpenTool("recorder", null) }
                                    SideFace.Drive -> onOpenTool("drive", null)
                                    else -> Unit
                                } }, modifier = Modifier.align(Alignment.TopEnd).onGloballyPositioned { dialBox = androidx.compose.ui.geometry.Rect(it.positionInRoot(), androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat())) }.then(if (motion) Modifier.glide(dialGlide, unfolding) else Modifier).padding(end = DIAL_RAIL).width(dialWide).height(minOf(maxHeight, 276.dp)))
                        }
                    }
                }
            } }
        }

        // ---- the letter's apps, springing in level with the finger
        if (current != null && shown.isNotEmpty()) {
            val topMin = maxOf(with(density) { 196.dp.toPx() }, headerBottom + with(density) { 8.dp.toPx() })   // below the header, so a long list never covers it
            // A letter with more apps than fit is cut to the room there is and scrolls (a swipe up or down on it), instead of running off the screen.
            val availH = (railTop + railHeight - topMin).coerceAtLeast(rowPx)
            val panelH = kotlin.math.min(rowPx * shown.size, availH)
            val wanted = railTop + (if (dragging) fingerY else railHeight / 2) - panelH / 2
            val top = wanted.coerceIn(topMin, (railTop + railHeight - panelH).coerceAtLeast(topMin))
            val scroll = remember(current) { androidx.compose.foundation.ScrollState(0) }
            Column(Modifier.offset { IntOffset(with(density) { 28.dp.roundToPx() }, top.roundToInt()) }.width(260.dp).height(with(density) { panelH.toDp() })
                .verticalScroll(scroll)
                .onGloballyPositioned { panelTop = it.positionInRoot().y; panelRows = (it.size.height / rowPx).toInt().coerceAtLeast(1) }) {
                shown.forEachIndexed { i, a ->
                    AppRow(repo, a, highlighted = hovered == a.pkg, delayIndex = i, onOpen = { repo.launch(a.pkg) }, big = false, iconScale = settings.drawerIcons.scale, showIcon = settings.drawerShowIcons)
                }
            }
        }

        // ---- the liquid letter rail
        // Between the header and the dock (or the middle three quarters, as before, when they leave more room). Settled while a letter
        // is open, so the rail never moves under the finger.
        val edge = rootH * 0.13f
        val gapPx = with(density) { 8.dp.toPx() }
        val railTopPx = if (headerBottom > 0f) maxOf(edge, headerBottom + gapPx) else edge
        val railBottomPx = if (dockShown && dockTop > 0f) maxOf(edge, rootH - dockTop + gapPx) else edge
        if (settings.homeStyle == HomeStyle.Lists && restShown) Box(Modifier.fillMaxSize().then(unseen).graphicsLayer { alpha = seen(size.height) * rest }.padding(top = with(density) { railTopPx.toDp() }, bottom = with(density) { railBottomPx.toDp() })) {
        Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(110.dp)
            .onGloballyPositioned { val p = it.positionInRoot(); railTop = p.y; railLeft = p.x; railHeight = it.size.height.toFloat() }) {
            RailVisual(letters, follow, wave, pop.value, current, dragging)
        }
        // Only a finger that comes down on the letters starts a slide. The wave needs more room than that to swell into, but a touch there
        // used to count as already having slid onto the apps, so a tap well inside the screen opened whichever app came up under it.
        if (!place.on) Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(RAIL_TOUCH)
            .semantics { contentDescription = "Letter rail: slide to find an app" }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    dragging = true; searching = false
                    fingerY = down.position.y; fingerX = down.position.x
                    var id = down.id
                    while (true) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull { it.id == id } ?: break
                        if (!c.pressed) break
                        fingerY = c.position.y; fingerX = c.position.x
                        c.consume()
                        // Slid left onto the apps: the row under the finger is the one that opens on release.
                        hovered = if (fingerX < size.width - RAIL_SLIDE.toPx()) {
                            val l = lettersNow.getOrNull(indexNow)
                            val list = l?.let { LauncherMath.appsFor(appsNow, it, settingsNow.drawerSort) }.orEmpty()
                            val row = ((railTop + fingerY - panelTop) / rowPx).toInt()
                            if (row in 0 until panelRows) list.getOrNull(row)?.pkg else null
                        } else null
                    }
                    val open = hovered
                    // The last move may not have recomposed yet.
                    val releaseLetters = lettersNow
                    val releaseUsable = (railHeight - 2 * inset).coerceAtLeast(1f)
                    val releasePos = LauncherMath.position(fingerY, inset, releaseUsable, releaseLetters.size)
                    val letter = releaseLetters.getOrNull(LauncherMath.indexSticky(releasePos, held, releaseLetters.size))
                    dragging = false; hovered = null
                    if (open != null) repo.launch(open) else drawer.openAt(letter)
                }
            })
        }

        if (place.on && !settingsOpen) ArrangeBar(place, arrange, onStyle = { openSettings(when (it) { HomePart.Clock -> SettingsPage.Colours; HomePart.Cards -> SettingsPage.Home; HomePart.Apps -> SettingsPage.Dock }) },
            onReset = { keep(HomeArrange()) }, onDone = { place.picked = null }, Modifier.align(Alignment.BottomCenter))

        // ---- the smart dock, on the empty bottom of the screen
        // It steps aside while a letter's apps are open (its room stays reserved, so nothing jumps).
        androidx.compose.animation.AnimatedVisibility(dockShown && current == null && !searching && !settingsOpen && !styles && !picking && !place.on,
            modifier = Modifier.align(Alignment.BottomCenter).then(unseen).navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                .onGloballyPositioned { if (current == null && !dragging) dockTop = it.positionInRoot().y }.then(if (motion) Modifier.glide(dockGlide, unfolding) else Modifier),
            enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 2 },
            exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { it / 2 }) {
            val labels = remember(apps) { apps.associate { it.pkg to it.label } }
            val lead = scene?.dockFirst.orEmpty()
            HomeDock(repo, dockPinned, HomeScenes.dock(lead, dockApps, dockPinned, dockHidden), labels, glow = lead.firstOrNull { it in labels } ?: nowItems.firstNotNullOfOrNull { (it as? Now.App)?.pkg?.takeIf { p -> p in dockApps || p in dockPinned } },
                onSearch = { drawer.hide(); searching = true }, onOpenUltimate = onOpenUltimate,
                onPick = { pickFor = it; picking = true }, onHeight = { dockH = it },
                onStart = { drawer.hide(); starting = true; app.ultimate.orb.Fresh.did(view.context, "start") }, bar = settings.taskbar, onTray = { pullShade(); shade.open() })
        }

        // ---- winding down: a warm dark veil over home. Touches go through it.
        val calm by animateFloatAsState(scene?.dim ?: 0f, if (motion) androidx.compose.animation.core.tween(1_400) else androidx.compose.animation.core.snap(), label = "calm")
        if (calm > 0.01f) Box(Modifier.fillMaxSize().drawBehind { drawRect(Color(0xFF120700), alpha = 0.28f * calm) })

        // ---- Desktop's A–Z drawer
        if (settings.homeStyle == HomeStyle.Desktop && !settingsOpen) AppDrawer(repo, apps, settings, drawer)
        // ---- everywhere else, every app in one list: swiped up, or opened at a letter
        else if (!settingsOpen) AppsSheet(repo, apps, favs.mapNotNull { pkg -> apps.firstOrNull { it.pkg == pkg } }, settings, drawer, onSearch = { drawer.hide(); searching = true })

        // ---- flinging an app to another device
        FlingLayer(repo, flingDrag)

        // ---- settings: a small gear in the top right
        if (!searching && !settingsOpen && !place.on && !deskOverview.open && drawer.pull < 0.05f) Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 6.dp, end = 8.dp).size(48.dp).clip(CircleShape)
            .onGloballyPositioned { gearBox = androidx.compose.ui.geometry.Rect(it.positionInRoot(), androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat())) }
            .clickable { openSettings() }.semantics { contentDescription = "Launcher settings" }, contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(Icons.Rounded.Settings, null, tint = look.fg.copy(alpha = 0.6f), modifier = Modifier.size(24.dp))
        }
        // Without the dock there is no search bar on home, and a swipe up doesn't search unless you chose that: search always has a button.
        if (!dockShown && !searching && !settingsOpen && !place.on && !deskOverview.open && drawer.pull < 0.05f) Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 6.dp, end = 56.dp).size(48.dp).clip(CircleShape)
            .clickable { drawer.hide(); searching = true }.semantics { contentDescription = "Search" }, contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(Icons.Rounded.Search, null, tint = look.fg.copy(alpha = 0.6f), modifier = Modifier.size(24.dp))
        }

        PlugRipple(Modifier.fillMaxSize())
        if (notesOpen) androidx.compose.runtime.key(noteFirst) { Box(Modifier.canLeave("notes")) { NotesPanel(HomeNotes.get(view.context), noteFirst) { leaving.leave("notes", fxNow.goodbye, dialBox) { notesOpen = false; noteFirst = null } } } }

        // ---- search
        if (searching) SearchSheet(repo, apps, settings, away, onClose = { searching = false }, hidden = settings.hidden.toSet())
        if (picking) DockPicker(repo, apps, pickFor, onClose = { picking = false; pickFor = null })
        if (editing && !settingsOpen) EditHomePanel(settings.accent, onWallpaper = { editing = false; repo.changeWallpaper() }, onColours = { openSettings(SettingsPage.Colours) },
            onSettings = { openSettings() }, onArrange = { editing = false; place.picked = if (settings.clockLayout == ClockLayout.Hidden) HomePart.Apps else HomePart.Clock }, onPast = { openSettings(SettingsPage.Past) }, onSpaces = { editing = false; spacesOpen = true }, onClose = { editing = false })
        if (settingsOpen && !peeking) Box(Modifier.canLeave("settings")) { LauncherSettingsSheet(repo, allApps, ownSettings, settingsPage, onPage = { settingsPage = it }, onClose = { leave(false, null) },
            draft = draft, onDraft = { draft = it }, onPeek = { peeking = true }) }
        if (peeking) PeekBar(LookStudio.name(settings), settings.ink, onApply = { lightTick(); draft?.let { d -> repo.update { LookStudio.commit(d, it) } }; draft = null; peeking = false }, onKeepEditing = { peeking = false })
        // The styles zoom in as home shrinks away (the pinch carried on), and zoom past you into the one picked.
        androidx.compose.animation.AnimatedVisibility(styles && !settingsOpen,
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) + androidx.compose.animation.scaleIn(spring(0.8f, Spring.StiffnessMediumLow), initialScale = 1.18f),
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(220)) + androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(260), targetScale = 1.12f)) {
            StylePicker(repo, apps, favs, settings, cardData,
                onPick = { s -> val before = ownSettings.homeStyle; lightTick(); repo.update { it.copy(homeStyle = s) }; styles = false; undoStyle = if (s != before) before to s else null },
                onClose = { styles = false })
        }
        undoStyle?.let { (before, now) ->
            LaunchedEffect(undoStyle) { delay(5_000); undoStyle = null }
            StyleToast(now.label, onUndo = { repo.update { it.copy(homeStyle = before) }; undoStyle = null }, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 124.dp))
        }
        // The spaces come towards you as you spread, and the one you pick grows past you.
        androidx.compose.animation.AnimatedVisibility(spacesOpen && !settingsOpen,
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) + androidx.compose.animation.scaleIn(spring(0.8f, Spring.StiffnessMediumLow), initialScale = 1.3f),
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(260)) + androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(300), targetScale = 1.45f)) {
            val h24 = when (settings.clock) { ClockStyle.H24 -> true; ClockStyle.H12 -> false; else -> android.text.format.DateFormat.is24HourFormat(view.context) }
            val places = remember { if (People.guest(view.context)) emptyList() else (view.context.applicationContext as? app.ultimate.UltimateApp)?.identitiesManager?.state?.value?.takeIf { it.config.enabled }?.places.orEmpty().map { it.id to it.label } }
            SpacesView(repo, allApps, favs, ownSettings, cardData, spaceBook, places, { m -> java.time.LocalTime.of(m / 60, m % 60).format(java.time.format.DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm a")) }, motion,
                SpaceActs(go = { stepInto(it) }, add = { n -> repo.addSpace(n)?.let { stepInto(it) } }, rename = { id, n -> repo.spaces.keep(spaceBook.copy(all = spaceBook.all.map { if (it.id == id) it.copy(name = n) else it })) },
                    comes = { id, c -> repo.spaces.keep(spaceBook.copy(all = spaceBook.all.map { if (it.id == id) it.copy(comes = c) else it })) }, remove = { repo.removeSpace(it) }, close = { spacesOpen = false }))
        }
        spaceSaid?.let { (name, was) ->
            LaunchedEffect(spaceSaid) { delay(6_000); spaceSaid = null }
            if (!spacesOpen) SpaceToast(name, settings.ink, onBack = if (was.isEmpty()) null else ({ spaceSaid = null; repo.goSpace(was); Unit }), Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 124.dp))
        }
        // Once, after this update: how to find the new styles.
        val hints = remember { view.context.getSharedPreferences("launcher_hints", android.content.Context.MODE_PRIVATE) }
        var pinchHint by remember { mutableStateOf(autoLoad && !hints.getBoolean("pinch_styles", false)) }
        if (pinchHint && !styles && !settingsOpen && !searching && undoStyle == null) {
            LaunchedEffect(Unit) { hints.edit().putBoolean("pinch_styles", true).apply(); delay(9_000); pinchHint = false }
            Text("New: pinch the home screen to try styles", color = Color.White, fontSize = 14.sp,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp).clip(RoundedCornerShape(50)).background(Color(0xF20A0E14))
                    .clickable { pinchHint = false; styles = true }.padding(horizontal = 18.dp, vertical = 10.dp))
        }
        LeavingLayer(leaving, Modifier.fillMaxSize())
        if (starting && dockShown) {
            val lately by repo.recent.collectAsState()
            val canLock by app.ultimate.edge.EdgeGestureService.isRunning.collectAsState()
            StartMenu(repo, apps, dockPinned, favs, lately, motion, StartActions(search = { searching = true }, ultimate = onOpenUltimate, apps = { drawer.openAt(null) }, look = { openSettings(SettingsPage.Colours) },
                settings = { openSettings() }, lock = if (canLock && android.os.Build.VERSION.SDK_INT >= 28) ({ app.ultimate.edge.EdgeGestureService.lock(); Unit }) else null, people = if (onPerson != null) ({ peopleOpen = true }) else null), onClosed = { starting = false })
        }
        val peopleAsked by PeopleAsk.open.collectAsState()
        LaunchedEffect(peopleAsked) { if (peopleAsked) { PeopleAsk.open.value = false; settingsOpen = false; peopleOpen = onPerson != null } }
        if (peopleOpen && onPerson != null) PeopleSheet(remember { People.get(view.context) }, repo, allApps, onGo = onPerson, onClose = { peopleOpen = false })
        BackHandler(enabled = shadeUp) { shade.close() }
        if (shadeUp) UltimateShade(repo, shade, remember { ShadeHost(tool = { onOpenTool(it, null) }, android = { repo.pullShade(true) }, record = { runCatching { view.context.startActivity(app.ultimate.capture.Record.ask(view.context)) } }) })
        if (weatherOpen) WeatherPage(settings.effects.sky, { on -> repo.update { it.copy(effects = it.effects.copy(sky = on)) } }) { weatherOpen = false }
        if (confirmClose) PendingCloseDialog(
            onApply = { draft?.let { d -> repo.update { LookStudio.commit(d, it) } }; draft = null; confirmClose = false; settingsOpen = false; settingsPage = null },
            onDiscard = { draft = null; confirmClose = false; settingsOpen = false; settingsPage = null },
            onDismiss = { confirmClose = false },
        )
    }
    }
}

/** Holding a suggestion turns it into the question, in the same place. */
private enum class NotNow { Offered, Asking, Said, Gone }

/** The "Now" offers as liquid pods: each says what and why, springs in, and is one tap away. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun NowRow(repo: LauncherRepo, items: List<Now>, onDone: () -> Unit = {}) {
    val th = LocalLauncherTheme.current
    val look = LocalLook.current
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.forEachIndexed { i, n ->
            var no by remember(n) { mutableStateOf(NotNow.Offered) }
            LaunchedEffect(no) { if (no == NotNow.Asking) { delay(5_000); no = NotNow.Offered } else if (no == NotNow.Said) { delay(4_000); no = NotNow.Gone } }
            if (no == NotNow.Gone) return@forEachIndexed
            val motion = motionOn()
            val enter = remember(n) { Animatable(if (motion) 0f else 1f) }
            LaunchedEffect(n) { if (motion) { delay(70L * i); enter.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow)) } }
            var icon by remember(n) { mutableStateOf((n as? Now.App)?.let { repo.icon(it.pkg) }) }
            LaunchedEffect(n) { if (n is Now.App && icon == null) icon = repo.loadIcon(n.pkg) }
            // A tap is answered on the card itself, before the thing it started has got going.
            var going by remember(n) { mutableStateOf(false) }
            LaunchedEffect(going) { if (going) { delay(5_000); going = false } }
            Row(Modifier.scale(0.6f + 0.4f * enter.value).alpha(enter.value.coerceIn(0f, 1f)).clip(RoundedCornerShape(22.dp))
                .background(Brush.linearGradient(listOf(th.a.copy(alpha = 0.22f), th.b.copy(alpha = 0.18f))))
                .androidxBorder(th.a, th.b)
                .combinedClickable(onLongClickLabel = "Not now", onLongClick = if (n is Now.App && n.learned && no == NotNow.Offered) ({ no = NotNow.Asking }) else null, onClick = {
                    if (n is Now.App && no == NotNow.Asking) { repo.notNow(n.pkg); no = NotNow.Said; return@combinedClickable }
                    if (n is Now.App && no == NotNow.Said) { repo.notNow(n.pkg, undo = true); no = NotNow.Offered; return@combinedClickable }
                    when (n) { is Now.App -> repo.launch(n.pkg); is Now.Action -> { going = n.id == "movement.record"; repo.act(n.id) } }; onDone() })
                .padding(start = 8.dp, end = 14.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(Brush.linearGradient(listOf(th.a, th.b))), contentAlignment = Alignment.Center) {
                    val ic = icon
                    if (ic != null) Image(ic, null, Modifier.fillMaxSize()) else Text(if (n is Now.Action) "●" else n.label.take(1), color = Color(0xFF0B0F14), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(when (no) { NotNow.Asking -> "Not now"; NotNow.Said -> "Okay, not now"; else -> n.label }, color = look.fg, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, fontFamily = look.face)
                    Text(if (going) "starting…" else when (no) { NotNow.Asking -> "tap to stop offering ${n.label} at this time"; NotNow.Said -> "tap to undo"; else -> n.because }, color = look.dim, fontSize = 11.sp, maxLines = 1, fontFamily = look.face)
                }
            }
        }
    }
}

private fun Modifier.androidxBorder(a: Color, b: Color): Modifier = this.then(Modifier.border(1.dp, Brush.linearGradient(listOf(a.copy(alpha = 0.6f), b.copy(alpha = 0.4f))), RoundedCornerShape(22.dp)))

/**
 * The rail itself, drawing only: the letters, the wave they make around the finger, and the liquid drop that melts out of the
 * spine with the current letter in it. [follow] is where the finger is (lagging on a spring), [wave] how strongly the rail is
 * swollen (0 to 1, springing), [pop] the bubble's bounce. Shared by the home screen and the edge rail over other apps.
 */
@Composable
internal fun RailVisual(letters: List<Char>, follow: Float, wave: Float, pop: Float, current: Char?, dragging: Boolean, modifier: Modifier = Modifier.fillMaxSize()) {
    val th = LocalLauncherTheme.current
    val look = LocalLook.current
    val style = look.rail
    val measurer = rememberTextMeasurer()
    Box(modifier) {
        // The liquid: a spine, a drop under the finger, and two beads joining them, melted together by the gooey effect.
        if (style == RailStyle.Liquid) Canvas(Modifier.fillMaxSize().gooey(14f)) {
            val spineX = size.width - 18.dp.toPx()
            if (wave > 0.02f) {
                val y = follow.coerceIn(0f, size.height)
                val reach = 64.dp.toPx() * wave
                val brush = Brush.verticalGradient(listOf(th.a, th.b), y - 120.dp.toPx(), y + 120.dp.toPx())
                drawLine(brush, Offset(spineX, (y - 140.dp.toPx() * wave).coerceAtLeast(0f)), Offset(spineX, (y + 140.dp.toPx() * wave).coerceAtMost(size.height)), 6.dp.toPx() * wave)
                drawCircle(brush, 10.dp.toPx() * wave, Offset(spineX - reach * 0.35f, y))
                drawCircle(brush, 14.dp.toPx() * wave, Offset(spineX - reach * 0.68f, y))
                drawCircle(brush, 24.dp.toPx() * wave * pop, Offset(spineX - reach, y))
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val n = letters.size
            if (n == 0) return@Canvas
            val spineX = size.width - 18.dp.toPx()
            val inset = 22.dp.toPx(); val usable = (size.height - 2 * inset).coerceAtLeast(1f)
            val pos = LauncherMath.position(follow, inset, usable, n)
            if (style == RailStyle.Slim) {
                // Quiet slim lit edge: a thin luminous hairline along the edge, brightened softly where the thumb rests.
                val edgeX = size.width - 10.dp.toPx()
                val focusY = if (dragging) follow.coerceIn(inset, size.height - inset) else size.height * 0.48f
                val span = if (dragging) 92.dp.toPx() else 64.dp.toPx()
                drawLine(look.grid, Offset(edgeX, inset), Offset(edgeX, size.height - inset), 1.dp.toPx(), cap = StrokeCap.Round)
                drawLine(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, look.glow, look.pulse, look.glow, Color.Transparent),
                        startY = focusY - span,
                        endY = focusY + span,
                    ),
                    Offset(edgeX, (focusY - span).coerceAtLeast(inset)),
                    Offset(edgeX, (focusY + span).coerceAtMost(size.height - inset)),
                    if (dragging) 2.5.dp.toPx() else 1.8.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            // The letter the list beside it has reached, when nothing is touching the rail.
            fun here(ch: Char) = current == ch && !dragging
            for ((i, ch) in letters.withIndex()) {
                val y = inset + if (n == 1) 0f else usable * i / (n - 1)
                val selected = current == ch && dragging
                if (style == RailStyle.Slim) {
                    val letterX = size.width - 24.dp.toPx()
                    if (selected) {
                        val badgeW = 36.dp.toPx(); val badgeH = 36.dp.toPx()
                        val bx = size.width - 68.dp.toPx()
                        val by = follow.coerceIn(inset, size.height - inset)
                        val topLeft = Offset(bx - badgeW / 2f, by - badgeH / 2f)
                        drawRoundRect(look.sheet, topLeft, Size(badgeW, badgeH), CornerRadius(10.dp.toPx()))
                        drawRoundRect(look.glow, topLeft, Size(badgeW, badgeH), CornerRadius(10.dp.toPx()), style = Stroke(3.dp.toPx()))
                        drawRoundRect(look.pulse, topLeft, Size(badgeW, badgeH), CornerRadius(10.dp.toPx()), style = Stroke(1.dp.toPx()))
                        val big = measurer.measure(ch.toString(), TextStyle(color = look.pulse, fontSize = 18.sp, fontWeight = FontWeight.Medium, fontFamily = look.face))
                        drawText(big, topLeft = Offset(bx - big.size.width / 2f, by - big.size.height / 2f))
                    } else {
                        val near = if (dragging) LauncherMath.bulge(i, pos) else 0f
                        val c = if (here(ch)) look.pulse else if (near > 0.3f) look.pulse.copy(alpha = 0.55f + 0.45f * near) else look.dim.copy(alpha = 0.72f)
                        val t = TextStyle(color = c, fontSize = (10f + 3f * near).sp, fontWeight = if (near > 0.5f || here(ch)) FontWeight.SemiBold else FontWeight.Normal, fontFamily = look.face)
                        val layout = measurer.measure(ch.toString(), t)
                        drawText(layout, topLeft = Offset(letterX - layout.size.width / 2f - near * 8.dp.toPx(), y - layout.size.height / 2f))
                    }
                    continue
                }
                if (style != RailStyle.Liquid) {
                    // Plain letters stand still in a column; the one under the thumb grows and takes the accent colour. The hidden rail shows
                    // nothing until touched, and then only the letter under the thumb, floating beside it.
                    if (style == RailStyle.Hidden) {
                        if (selected) {
                            val big = measurer.measure(ch.toString(), TextStyle(color = th.a, fontSize = 40.sp, fontWeight = FontWeight.Light, fontFamily = look.face))
                            drawText(big, topLeft = Offset(spineX - 40.dp.toPx() - big.size.width / 2f, follow - big.size.height / 2f))
                        }
                    } else {
                        val t = TextStyle(color = if (selected || here(ch)) th.a else look.fg.copy(alpha = 0.5f), fontSize = if (selected) 22.sp else if (here(ch)) 14.sp else 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontFamily = look.face)
                        val layout = measurer.measure(ch.toString(), t)
                        drawText(layout, topLeft = Offset(spineX - layout.size.width / 2f - if (selected) 6.dp.toPx() else 0f, y - layout.size.height / 2f))
                    }
                    continue
                }
                val b = LauncherMath.bulge(i, pos) * wave
                val x = spineX - b * 44.dp.toPx()
                val style = TextStyle(color = if (selected) Color(0xFF0B0F14) else if (here(ch)) th.a else look.fg.copy(alpha = 0.45f + 0.55f * b), fontSize = (11f + 9f * b + if (here(ch)) 3f else 0f).sp, fontWeight = if (selected || here(ch) || b > 0.6f) FontWeight.Bold else FontWeight.Medium)
                if (selected) {
                    // The bubble: the letter the finger is on, inside the drop that melted out of the rail.
                    val bx = spineX - 64.dp.toPx() * wave
                    val big = measurer.measure(ch.toString(), style.copy(fontSize = 22.sp, color = Color(0xFF0B0F14)))
                    drawText(big, topLeft = Offset(bx - big.size.width / 2f, follow - big.size.height / 2f))
                } else {
                    val layout = measurer.measure(ch.toString(), style)
                    drawText(layout, topLeft = Offset(x - layout.size.width / 2f, y - layout.size.height / 2f))
                }
            }
        }
    }
}

/** The ways an app can be drawn in a list: the usual row, or one of the look's favourite layouts. */
internal enum class RowVariant { Plain, Numbered, Tile, Pill, Centered }

private val DesaturatedIconFilter: ColorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.22f) })

/** An app's icon cut to the look's shape (and desaturated + 1px accent ring when [LookTokens.iconRing] is on), or its first letter until loaded. */
@Composable
internal fun AppIcon(icon: androidx.compose.ui.graphics.ImageBitmap?, size: androidx.compose.ui.unit.Dp, shape: androidx.compose.ui.graphics.Shape, label: String, th: Palette) {
    val look = LocalLook.current
    val resolvedShape = if (shape == androidx.compose.ui.graphics.RectangleShape) CircleShape else shape
    val ringModifier = if (look.iconRing) Modifier.border(1.dp, look.pulse.copy(alpha = 0.72f), resolvedShape) else Modifier
    Box(Modifier.size(size).clip(shape).then(ringModifier), contentAlignment = Alignment.Center) {
        if (icon != null) Image(icon, null, Modifier.fillMaxSize(), colorFilter = if (look.desaturatedIcons) DesaturatedIconFilter else null)
        else Box(
            Modifier.fillMaxSize().clip(resolvedShape).background(
                if (look.desaturatedIcons) Brush.linearGradient(listOf(look.grid.copy(alpha = 0.85f), look.sheet))
                else Brush.linearGradient(listOf(th.a.copy(alpha = 0.5f), th.b.copy(alpha = 0.4f))),
            ),
            contentAlignment = Alignment.Center,
        ) { Text(label.take(1), color = if (look.desaturatedIcons) look.pulse else look.fg, fontSize = 15.sp, fontFamily = look.face) }
    }
}

private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** The favourites, laid out the way the look asks for: a list, a numbered list, tiles, pills, or centred. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun FavouritesBlock(repo: LauncherRepo, dock: List<HomeApp>, showHint: Boolean, settings: LauncherSettings, modifier: Modifier,
    /** For icons without names: how big in dp, and how many in a row. Null draws them at the size you set. */
    icons: Pair<Float, Int>? = null) {
    val look = LocalLook.current
    val scale = settings.dockIcons.scale
    @Composable fun hint() { if (showHint) Text("Long-press any app to make it a favourite.", color = look.dim, fontSize = 14.sp, fontFamily = look.face) }
    when (settings.favLayout) {
        FavLayout.List -> if (settings.dockLabels) WholeRows(4.dp, modifier) {
            dock.forEachIndexed { i, a -> AppRow(repo, a, highlighted = false, delayIndex = i, onOpen = { repo.launch(a.pkg) }, big = true, iconScale = scale) }
            hint()
        } else androidx.compose.foundation.layout.FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = icons?.second ?: Int.MAX_VALUE) {
            // Icons only: a wrapping row, each icon still opens on tap and gives the menu on hold.
            dock.forEachIndexed { i, a -> AppRow(repo, a, highlighted = false, delayIndex = i, onOpen = { repo.launch(a.pkg) }, big = true, iconScale = icons?.let { it.first / 30f } ?: scale, compact = true, snug = icons != null) }
            hint()
        }
        FavLayout.Numbered -> WholeRows(2.dp, modifier) {
            dock.forEachIndexed { i, a -> AppRow(repo, a, highlighted = false, delayIndex = i, onOpen = { repo.launch(a.pkg) }, big = true, iconScale = scale, variant = RowVariant.Numbered, number = i + 1) }
            hint()
        }
        FavLayout.Grid -> androidx.compose.foundation.layout.FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            dock.forEachIndexed { i, a -> AppRow(repo, a, highlighted = false, delayIndex = i, onOpen = { repo.launch(a.pkg) }, big = true, iconScale = scale, variant = RowVariant.Tile) }
            hint()
        }
        FavLayout.Pills -> androidx.compose.foundation.layout.FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            dock.forEachIndexed { i, a -> AppRow(repo, a, highlighted = false, delayIndex = i, onOpen = { repo.launch(a.pkg) }, big = true, iconScale = scale, variant = RowVariant.Pill) }
            hint()
        }
        FavLayout.Centered -> Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            dock.forEachIndexed { i, a -> AppRow(repo, a, highlighted = false, delayIndex = i, onOpen = { repo.launch(a.pkg) }, big = true, iconScale = scale, variant = RowVariant.Centered) }
            hint()
        }
    }
}

/** How wide the strip of letters is to touch, and how far left of the screen's edge the finger must slide to be on the apps. */
internal val RAIL_TOUCH = 48.dp
/** How far the dial beside the favourites keeps from the letters' side. */
private val DIAL_RAIL = 52.dp

/** Whether the dial fits beside the favourites, and how wide it is, from the room both share. Pure. */
internal object SideRoom {
    private const val RAIL = 58f
    private const val NAMES = 148f
    /** The room the names really have on a cover screen, beside the widest dial there. */
    private const val SHOWN = 162f
    /** [bigger]: how much the names have grown. They keep their room and the dial gives way, down to its narrowest. */
    fun width(room: Float, bigger: Float = 1f): Float? = (room - RAIL - NAMES).takeIf { it >= 84f }?.coerceAtMost(if (room > 520f) 190f else 116f)
        ?.let { if (bigger <= 1f) it else minOf(it, (room - RAIL - SHOWN * bigger).coerceAtLeast(84f)) }
}
private val RAIL_SLIDE = 94.dp

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun AppRow(
    repo: LauncherRepo, a: HomeApp, highlighted: Boolean, delayIndex: Int, onOpen: () -> Unit, big: Boolean,
    /** Multiplies the icon's usual size (see [IconSize]). */
    iconScale: Float = 1f,
    showIcon: Boolean = true,
    /** Just the icon, no name, as wide as the icon: for a row of favourites. */
    compact: Boolean = false,
    /** Only as tall as the icon needs, for icons sized to the room there is. */
    snug: Boolean = false,
    /** How the row is drawn: the usual row, or one of the look's favourite layouts. [number] is the place in a numbered list. */
    variant: RowVariant = RowVariant.Plain,
    number: Int = 0,
    /** Spring in from the side when it first appears; not in a long list being scrolled. */
    arrive: Boolean = true,
) {
    val th = LocalLauncherTheme.current
    val look = LocalLook.current
    var icon by remember(a.pkg) { mutableStateOf(repo.icon(a.pkg)) }
    LaunchedEffect(a.pkg) { if (icon == null) icon = repo.loadIcon(a.pkg) }
    val motion = motionOn()
    // Each row springs in from the right a beat after the one above, overshoots a little, and settles.
    val enter = remember(a.pkg) { Animatable(if (motion && arrive) 0f else 1f) }
    LaunchedEffect(a.pkg) { if (motion && arrive) { delay(28L * delayIndex); enter.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow)) } }
    val lift by animateFloatAsState(if (highlighted) 1.12f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "lift")
    var menu by remember { mutableStateOf(false) }
    val favs by repo.favourites.collectAsState()
    val fling = LocalFlingDrag.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val openNow by androidx.compose.runtime.rememberUpdatedState(onOpen)
    // Tap opens. Holding opens the menu (favourite, app info, send to a device) straight away. If the finger then pulls away without
    // letting go, the menu gives way and the app is carried to another device instead; letting go in place leaves the menu open.
    val gesture = if (fling == null) Modifier.combinedClickable(onClick = onOpen, onLongClick = { menu = true })
        else Modifier.onGloballyPositioned { origin = it.positionInRoot() }.pointerInput(a.pkg) {
            awaitEachGesture {
                val down = awaitFirstDown()
                var timedOut = true
                val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation().also { timedOut = false } }
                if (!timedOut) { if (up != null) { up.consume(); openNow() }; return@awaitEachGesture }
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                down.consume()
                menu = true
                var moved = 0f; var carrying = false
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed) { c.consume(); break }
                    val d = c.position - c.previousPosition
                    moved += d.getDistance()
                    // Pulled well away from where it was held: carry it, if there is somewhere to carry it to (else the menu stays).
                    if (!carrying && moved > viewConfiguration.touchSlop * 3 && fling.start(a, origin + c.position)) { carrying = true; menu = false }
                    if (carrying) { fling.pos += d; c.consume() }
                }
                if (!carrying) return@awaitEachGesture
                val hit = fling.release() ?: return@awaitEachGesture
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                scope.launch { val err = DeviceFling.provider?.app(hit.second.id, hit.first.pkg, hit.first.label)
                    fling.toast = if (err == null) "Sent ${hit.first.label} to ${hit.second.name}" else "Couldn't send to ${hit.second.name}: $err" }
            }
        }
    val common = Modifier.offset { IntOffset(((1f - enter.value) * 120).roundToInt(), 0) }.alpha(enter.value.coerceIn(0f, 1f)).scale(lift).squish()
    val highlight = if (highlighted) Brush.horizontalGradient(listOf(th.a.copy(alpha = 0.35f), th.b.copy(alpha = 0.18f))) else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
    Box {
        when (variant) {
            RowVariant.Plain -> Row((if (compact) Modifier else Modifier.fillMaxWidth()).height(if (snug) maxOf(30.dp * iconScale + 12.dp, 48.dp) else (if (big) 52.dp else 56.dp) * iconScale.coerceAtLeast(1f))
                .then(common).clip(RoundedCornerShape(16.dp)).background(highlight)
                .then(gesture).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (showIcon || compact) {
                    val iconDp = (if (big) 30.dp else 34.dp) * iconScale
                    if (look.iconRing || look.desaturatedIcons || compact) {
                        Box(Modifier.semantics { if (compact) contentDescription = a.label }) {
                            AppIcon(icon, iconDp, look.iconShape, a.label, th)
                        }
                    } else {
                        Box(Modifier.size(iconDp).clip(look.iconShape), contentAlignment = Alignment.Center) {
                            val ic = icon
                            if (ic != null) Image(ic, null, Modifier.fillMaxSize())
                        }
                    }
                }
                if (!compact) {
                    if (showIcon) Spacer(Modifier.width(14.dp))
                    Text(a.label, color = look.fg, fontSize = if (big) 20.sp else 17.sp, fontWeight = if (big) FontWeight.Light else FontWeight.Normal, maxLines = 1, fontFamily = look.face)
                }
            }
            // A numbered list, like a menu in a terminal: no icon, the number in the accent colour.
            RowVariant.Numbered -> Row(Modifier.fillMaxWidth().height(40.dp).then(common).clip(RoundedCornerShape(10.dp)).background(highlight).then(gesture).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("[$number]", color = th.a, fontSize = 15.sp, fontFamily = look.face)
                Spacer(Modifier.width(12.dp))
                Text(a.label, color = look.fg, fontSize = if (big) 18.sp else 16.sp, maxLines = 1, fontFamily = look.face)
            }
            // A tile: the icon over its name, several to a row.
            RowVariant.Tile -> Column(Modifier.width(68.dp).then(common).clip(RoundedCornerShape(16.dp)).background(highlight).then(gesture).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AppIcon(icon, 52.dp * iconScale, look.iconShape, a.label, th)
                Spacer(Modifier.height(4.dp))
                Text(a.label, color = look.fg, fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontFamily = look.face)
            }
            // A soft pill with the accent colours.
            RowVariant.Pill -> Row(Modifier.then(common).clip(RoundedCornerShape(26.dp))
                .background(Brush.horizontalGradient(listOf(th.a.copy(alpha = if (highlighted) 0.45f else 0.22f), th.b.copy(alpha = 0.14f))))
                .border(1.dp, th.a.copy(alpha = 0.35f), RoundedCornerShape(26.dp)).then(gesture).padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(icon, 30.dp * iconScale, look.iconShape, a.label, th)
                Spacer(Modifier.width(10.dp))
                Text(a.label, color = look.fg, fontSize = 16.sp, maxLines = 1, fontFamily = look.face)
            }
            // In the middle of the screen, large and light.
            RowVariant.Centered -> Row(Modifier.fillMaxWidth().height(52.dp).then(common).clip(RoundedCornerShape(16.dp)).background(highlight).then(gesture), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                AppIcon(icon, 30.dp * iconScale, look.iconShape, a.label, th)
                Spacer(Modifier.width(14.dp))
                Text(a.label, color = look.fg, fontSize = 22.sp, fontWeight = FontWeight.Light, maxLines = 1, fontFamily = look.face)
            }
        }
        DropdownMenu(menu, { menu = false }) {
            AppWeek(a.pkg) { repo.hints.finish(HomeHint.Week) }
            val dockOn by repo.settings.collectAsState()
            val inDock by repo.dockPinned.collectAsState()
            DropdownMenuItem({ Text(if (a.pkg in favs) "Remove from favourites" else "Add to favourites") }, { repo.toggleFavourite(a.pkg); menu = false })
            if (dockOn.smartDock && a.pkg !in inDock) DropdownMenuItem({ Text("Move to dock") }, { repo.moveToDock(a.pkg); menu = false })
            DropdownMenuItem({ Text("App info") }, { repo.appInfo(a.pkg); menu = false })
            // The same as dragging it onto a drop, for when a drag is awkward.
            if (fling != null) DeviceFling.targets().forEach { t ->
                DropdownMenuItem({ Text("Send to ${t.name}") }, { menu = false
                    scope.launch { val err = DeviceFling.provider?.app(t.id, a.pkg, a.label); fling.toast = if (err == null) "Sent ${a.label} to ${t.name}" else "Couldn't send to ${t.name}: $err" } })
            }
        }
    }
}

@Composable
private fun SearchSheet(repo: LauncherRepo, apps: List<HomeApp>, settings: LauncherSettings, away: PullAway, onClose: () -> Unit, hidden: Set<String> = emptySet()) {
    var q by remember { mutableStateOf("") }
    val results = remember(q, apps, settings.drawerSort, settings.searchShowsAll) {
        if (q.isBlank()) (if (settings.searchShowsAll) LauncherMath.sorted(apps, settings.drawerSort) else emptyList()) else LauncherMath.search(apps, q)
    }
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow)) }
    // The panel is dark whatever the look, so a light look draws its text light here, and its dark accent as a warm amber.
    val look = LocalLook.current
    val accent = if (look.light) Accent.Amber else LocalLauncherTheme.current
    androidx.compose.runtime.CompositionLocalProvider(LocalLook provides look.onSheet(), LocalLauncherTheme provides accent) {
    // Pulled down from its handle, its box or the end of its list, search follows the finger away.
    Column(Modifier.fillMaxSize().graphicsLayer { translationY = away.y; shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp); clip = away.y > 0f }.drawBehind { drawRect(if (away.y > 0f) look.sheet.copy(alpha = 1f) else look.sheet) }.pullAway(away).statusBarsPadding().navigationBarsPadding().imePadding()
        .offset { IntOffset(0, ((1f - enter.value) * 400).roundToInt()) }.padding(horizontal = 20.dp)) {
        Box(Modifier.fillMaxWidth().height(28.dp).semantics { contentDescription = "Pull down to close" }, contentAlignment = Alignment.Center) { Box(Modifier.size(40.dp, 4.dp).clip(CircleShape).background(look.fg.copy(alpha = 0.3f))) }
        // Results above, the box at the bottom where the thumb already is; the closest match sits right above the box.
        val ask = rememberAsk(q, apps, hidden)
        val context = LocalContext.current
        val quick = ask?.quick.takeIf { q.isNotBlank() }; val answer = ask?.answer.takeIf { q.isNotBlank() }; val asked = ask?.query.takeIf { q.isNotBlank() }
        // A control typed in full comes before apps; only the start of its name ("sou") comes after them.
        val quickFirst = quick != null && (quick !is app.ultimate.ask.Quick.Controls || quick.exact || quick.value != null || results.isEmpty())
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        // An answer that arrives after the apps goes in nearest the box, so stay there to show it.
        LaunchedEffect(answer, quick != null, q) { list.scrollToItem(0) }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().nestedScroll(away.scroll), state = list, reverseLayout = true) {
            @Composable fun Web() = Text("Search ${settings.searchEngine.label} for \"${q.trim()}\"", color = LocalLauncherTheme.current.a, fontSize = 16.sp, maxLines = 1,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { if (repo.webSearch(q, settings.searchEngine)) onClose() }.padding(horizontal = 6.dp, vertical = 14.dp))
            val web = settings.searchWeb && q.isNotBlank()
            if (ask != null && q.isBlank()) item(key = "before") { BeforeYouType(ask) { q = it } }
            if (quick != null && quickFirst) item(key = "quick") { QuickPanel(quick) }
            if (answer != null && asked != null) item(key = "answer") { AnswerPanel(ask!!, asked, answer) }
            // With reverseLayout the first item sits at the bottom, nearest the box: a web search for what is typed goes there when asked for, unless the phone has the answer.
            if (web && answer == null && !quickFirst) item(key = "web") { Web() }
            items(results, key = { it.pkg }) { a -> AppRow(repo, a, highlighted = a == results.firstOrNull() && q.isNotBlank(), delayIndex = 0, onOpen = { repo.launch(a.pkg); onClose() }, big = false, iconScale = settings.drawerIcons.scale, showIcon = settings.drawerShowIcons) }
            if (quick != null && !quickFirst) item(key = "quick") { QuickPanel(quick) }
            if (ask != null && answer == null && quick == null && asked != null && asked.text == q.trim() && results.isEmpty() && asked.text.contains(' ')) {
                // Half sure: offer the likely kinds instead of guessing. Not about the phone: an AI app you already have.
                if (asked.maybe.isNotEmpty()) item(key = "meant") { MeantChips(ask, asked.copy(next = asked.maybe), "Is this about") }
                if (asked.kind == app.ultimate.ask.AskKind.Other && asked.text.count { it == ' ' } >= 2) item(key = "elsewhere") { AskElsewhere(asked.text) }
            }
            if (ask != null && q.isNotBlank()) phoneHits(ask, onClose)
            if (web && (answer != null || quickFirst)) item(key = "web") { Web() }
        }
        // Enter opens the best match; with nothing to open it searches the web, if that is switched on, so a miss isn't a dead end.
        // The keyboard comes up straight away: opening search means you're about to type.
        val focus = remember { androidx.compose.ui.focus.FocusRequester() }
        LaunchedEffect(Unit) { delay(120); runCatching { focus.requestFocus() } }
        val keys = androidx.compose.ui.platform.LocalFocusManager.current
        val listen = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
            r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { q = it }
        }
        Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            LiquidInput(q, { q = it }, "Search or ask", {
                val first = results.firstOrNull()
                if (quick != null && quickFirst && runQuick(context, quick)) keys.clearFocus()
                else if (answer != null) keys.clearFocus()
                else if (first != null) { repo.launch(first.pkg); onClose() }
                // Still looking on the phone: wait for that, rather than send a question about you to a web search.
                else if (ask != null && q.trim().length >= 2 && ask.query?.text != q.trim()) keys.clearFocus()
                else if (settings.searchWeb && q.isNotBlank() && repo.webSearch(q, settings.searchEngine)) onClose()
            }, Modifier.weight(1f), sendLabel = if (quickFirst || answer != null) "Done" else if (results.isEmpty() && settings.searchWeb && q.isNotBlank()) "Search" else "Open", focusRequester = focus)
            if (q.isBlank()) Box(Modifier.padding(start = 8.dp).size(52.dp).clip(CircleShape).background(look.fg.copy(alpha = 0.10f)).clickable(onClickLabel = "Speak", role = androidx.compose.ui.semantics.Role.Button) {
                runCatching { listen.launch(android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE, true)) }
                    .onFailure { android.widget.Toast.makeText(context, "No voice typing on this phone", android.widget.Toast.LENGTH_SHORT).show() }
            }, contentAlignment = Alignment.Center) { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Mic, "Speak", tint = look.fg) }
        }
    }
    }
}

/**
 * While peeking, the real home screen is drawn with the choices from settings, and a bar at the bottom offers Apply or going back to
 * editing. Everything else is covered so a stray touch cannot open an app: a tap anywhere goes back to the settings.
 */
@Composable
internal fun PeekBar(name: String, accent: Color, onApply: () -> Unit, onKeepEditing: () -> Unit) {
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onKeepEditing() } }) {
        Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp).clip(RoundedCornerShape(26.dp)).background(Color(0xE6101620)).padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            androidx.compose.material3.Text("Peeking: $name", color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f, fill = false))
            androidx.compose.material3.Text("Keep editing", color = Color.White, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x22FFFFFF)).clickable(onClick = onKeepEditing).padding(horizontal = 14.dp, vertical = 8.dp))
            androidx.compose.material3.Text("Apply", color = Color(0xFF0A0E14), fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(accent).clickable(onClick = onApply).padding(horizontal = 16.dp, vertical = 8.dp))
        }
    }
}


/** Whether a screen reader is exploring by touch, which needs more time than an eye does. */
private fun talkBack(c: android.content.Context) = c.getSystemService(android.view.accessibility.AccessibilityManager::class.java)?.isTouchExplorationEnabled == true

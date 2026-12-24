package app.ultimate.home

import app.ultimate.core.AliveSky
import app.ultimate.core.alive.TopAppBar
import app.ultimate.core.PopOut
import androidx.compose.runtime.collectAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.EaseOutBack
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import app.ultimate.core.alive.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.UltimateApp
import app.ultimate.core.LocalShellNav
import app.ultimate.core.ShellNav
import app.ultimate.core.RouteMotion
import app.ultimate.core.motionOn
import app.ultimate.core.ToolLaunch
import kotlinx.coroutines.flow.combine
import androidx.compose.animation.core.animateFloat
import app.ultimate.core.GooeyNavBar
import app.ultimate.core.LocalAlive
import app.ultimate.core.liquidOpen
import app.ultimate.core.GooeyNavItem

@Composable
fun UltimateRoot(app: UltimateApp) {
    val shell = app.shell
    val route by shell.route.collectAsStateWithLifecycle()
    val incoming by shell.incoming.collectAsStateWithLifecycle()
    val context = LocalContext.current
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { app.insights.pause() }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_START) { app.insights.resume() }
    val standalone = app.tools.size == 1
    val nav = remember { ShellNav(standalone, openLibrary = shell::showLibraryForCurrentTool, openActivity = shell::showActivity, openAbout = shell::showAbout, tools = app.tools, send = { t, uris -> shell.open(t, ToolLaunch(uris)) }) }

    CompositionLocalProvider(LocalShellNav provides nav) {
        if (standalone) StandaloneRoot(app, route, onExitApp = { (context as? Activity)?.finish() }) else SuiteRoot(app, route)
    }

    incoming?.let { pending -> HandSheet(app, pending) }
    val showAbout by shell.about.collectAsStateWithLifecycle()
    val settingsStart by shell.settingsStart.collectAsStateWithLifecycle()
    if (showAbout) AppSettings(app, settingsStart, onClose = shell::hideAbout)
    // It waits until you're out of a tool: nobody wants to read about an update over the dash cam.
    if (standalone || route !is Route.InTool) WhatsNewOnUpdate(app)

}

/** The full app: Home, Library and Activity tabs, with tools opening full screen. */
@Composable
private fun SuiteRoot(app: UltimateApp, route: Route) {
    val shell = app.shell
    val active by remember { combine(app.work.sources.map { it.work }) { s -> s.any { it.active } } }.collectAsStateWithLifecycle(false)
    val motion = motionOn()
    val field = LocalAlive.current
    // The room takes on the light of the tool you open.
    androidx.compose.runtime.LaunchedEffect(field, (route as? Route.InTool)?.tool?.id) { field?.mood((route as? Route.InTool)?.tool?.id, motion) }
    val barTools by app.bottomTabs.tabs.collectAsStateWithLifecycle()
    // A tool zooms up out of Home and settles back into it; the tabs slide towards the side they sit on.
    AnimatedContent(
        route, label = "route",
        // Home and the tools on the bottom bar are one container (the bar stays put and only the content moves); other tools zoom up.
        contentKey = { r -> if (r is Route.InTool && r.tool.id !in barTools) "tool:${r.tool.id}" else "tabs" },
        transitionSpec = {
            val intoTool = targetState is Route.InTool && (targetState as Route.InTool).tool.id !in barTools
            val toolRoute = (if (intoTool) targetState else initialState) as? Route.InTool
            val origin = toolRoute?.origin ?: EntryOrigin.OTHER
            val ms = RouteMotion.duration(motion, !intoTool && app.shell.lastVisitMs < 8_000L)
            val spec = tween<androidx.compose.ui.unit.IntOffset>(ms, easing = EaseOutCubic)
            val entering = when (origin) {
                EntryOrigin.ORB_LEFT -> slideInHorizontally(spec) { -it / 3 }
                EntryOrigin.ORB_RIGHT -> slideInHorizontally(spec) { it / 3 }
                else -> slideInVertically(spec) { it / 5 }
            }
            val leaving = when (origin) {
                EntryOrigin.ORB_LEFT -> slideOutHorizontally(spec) { -it / 3 }
                EntryOrigin.ORB_RIGHT -> slideOutHorizontally(spec) { it / 3 }
                else -> slideOutVertically(spec) { it / 5 }
            }
            // In the Alive look a tool opens like a drop from the spot you touched, over Home, and closes back into it (see liquidOpen below).
            if (field != null && motion) {
                if (intoTool) (androidx.compose.animation.EnterTransition.None togetherWith scaleOut(tween(420), targetScale = 0.94f)).apply { targetContentZIndex = 1f }
                else (scaleIn(tween(300), initialScale = 0.94f) togetherWith androidx.compose.animation.ExitTransition.None).apply { targetContentZIndex = 0f }
            } else if (intoTool) (entering + fadeIn(tween(ms))) togetherWith (scaleOut(tween(ms), targetScale = 0.97f) + fadeOut(tween(ms)))
            else (scaleIn(tween(ms), initialScale = 0.97f) + fadeIn(tween(ms))) togetherWith (leaving + fadeOut(tween(ms)))
        },
    ) { shown ->
        when (shown) {
            // A tool on the bottom bar opens as a tab: the bar stays, so moving between Home and it is one tap either way.
            is Route.InTool -> if (shown.tool.id in barTools) Tabs(app, route, active) else {
              val open by transition.animateFloat({ if (targetState == androidx.compose.animation.EnterExitState.Visible) tween(480, easing = EaseOutCubic) else tween(300, easing = EaseOutCubic) }, label = "open") { if (it == androidx.compose.animation.EnterExitState.Visible) 1f else 0f }
              val from = remember { field?.began ?: androidx.compose.ui.geometry.Offset.Unspecified }
              androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().then(if (field != null && motion) androidx.compose.ui.Modifier.liquidOpen(from) { open } else androidx.compose.ui.Modifier)) {
                // Back from any tool returns to where you came from (Home, Library or Activity). Tools with their own
                // steps (an editor, a sub-screen) register their own Back after this one, so theirs comes first.
                val exit = toolExit(shell, shown)
                BackHandler(onBack = exit)
                // Each tool keeps its own state while the user hops between them.
                androidx.compose.runtime.key(shown.tool.id) { shown.tool.Screen(onExit = exit, launch = shown.launch) }
                ToolSwitcher(app, shown.tool)
              }
            }
            else -> Tabs(app, if (route is Route.InTool) shown else route, active)
        }
    }
}

@Composable
private fun toolExit(shell: Shell, route: Route.InTool): () -> Unit {
    val activity = LocalContext.current as? Activity
    return {
        if (route.origin == EntryOrigin.EXTERNAL) activity?.moveTaskToBack(true)
        shell.exitTool()
    }
}

private fun tabIndex(r: Route, tabs: List<String>) = when (r) { is Route.InTool -> tabs.indexOf(r.tool.id).let { if (it < 0) 0 else it + 1 }; else -> 0 }

@Composable
private fun Tabs(app: UltimateApp, route: Route, active: Boolean) {
    val shell = app.shell
    val tabIds by app.bottomTabs.tabs.collectAsStateWithLifecycle()
    val tabTools = tabIds.mapNotNull { id -> app.tools.firstOrNull { it.id == id } }
    val motion = motionOn()
    val back = if (route is Route.InTool && route.isChakra) toolExit(shell, route) else shell::showHome
    BackHandler(enabled = route != Route.Home, onBack = back)
    Scaffold(
        bottomBar = {
            // Not in the floating window (the dash cam popped out): only the tool's own picture shows there.
            if (PopOut.active.collectAsState().value) return@Scaffold
            // The highlight is a drop of liquid that stretches across to the tab you pick and lands with a squish. Home, then the owner's
            // two tools (You and Devices unless they chose others in Settings, Bottom bar); Library and Activity open from Home.
            GooeyNavBar(
                listOf(GooeyNavItem("Home", Icons.Rounded.Home, badge = active)) + tabTools.map { GooeyNavItem(tabLabel(it), it.icon) },
                tabIndex(route, tabIds),
                onSelect = { i -> if (i == 0) shell.showHome() else tabTools.getOrNull(i - 1)?.let { shell.open(it) } },
            )
        },
    ) { pad ->
        // Two fingers sideways move between Home and the bar's tools: the page follows the fingers, the next one is waiting beside it,
        // and on letting go the new screen carries on from exactly where the old one was released.
        val swipe = remember { TabSwipeState() }
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val here = tabIndex(route, tabIds)
        val count = tabTools.size + 1
        val corner = with(LocalDensity.current) { 28.dp.toPx() }
        androidx.compose.runtime.LaunchedEffect(route) { if (swipe.handoff != null) { kotlinx.coroutines.delay(520); swipe.reset() } }
        androidx.compose.foundation.layout.Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .twoFingerTabs(swipe, here, count, scope) { to -> if (to == 0) shell.showHome() else tabTools.getOrNull(to - 1)?.let { shell.open(it) } },
        ) {
            TabPeek(swipe, listOf("Home" to Icons.Rounded.Home) + tabTools.map { tabLabel(it) to it.icon }, Modifier.fillMaxSize().padding(bottom = pad.calculateBottomPadding()))
            AnimatedContent(
                route, label = "tab",
                transitionSpec = {
                    if (!motion) return@AnimatedContent androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                    val dir = if (tabIndex(targetState, tabIds) > tabIndex(initialState, tabIds)) 1 else -1
                    val handed = swipe.handoff
                    if (handed != null) {
                        // Continue the swipe: the new page starts touching the edge of the one let go and both glide on together.
                        val glide = spring<androidx.compose.ui.unit.IntOffset>(0.88f, 420f)
                        (slideInHorizontally(glide) { full -> full * dir + handed.toInt() } + fadeIn(tween(120))) togetherWith
                            (slideOutHorizontally(glide) { full -> -full * dir } + fadeOut(tween(380)))
                    } else {
                        // A tap on the bar: the new page slides in with a soft spring while the old one sinks back.
                        val soft = spring<androidx.compose.ui.unit.IntOffset>(0.82f, 380f)
                        (slideInHorizontally(soft) { it / 3 * dir } + fadeIn(tween(RouteMotion.QUICK_MS)) + scaleIn(spring(0.82f, 380f), initialScale = 0.96f)) togetherWith
                            (slideOutHorizontally(tween(260, easing = EaseOutCubic)) { -it / 4 * dir } + fadeOut(tween(200)) + scaleOut(tween(260), targetScale = 0.94f))
                    }
                },
            ) { r ->
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().swipedPage(swipe, tabIndex(r, tabIds), corner).background(MaterialTheme.colorScheme.background)) {
                    AliveSky(Modifier.matchParentSize())
                    when (r) {
                        Route.Library -> LibraryScreen(app, pad)
                        Route.Activity -> ActivityScreen(app, pad)
                        // The tool's own screen, kept clear of the bar; Back from it goes Home.
                        is Route.InTool -> androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().padding(bottom = pad.calculateBottomPadding()).consumeWindowInsets(androidx.compose.foundation.layout.PaddingValues(bottom = pad.calculateBottomPadding()))) {
                            androidx.compose.runtime.key(r.tool.id) { r.tool.Screen(onExit = back, launch = r.launch) }
                        }
                        else -> HomeScreen(app, pad)
                    }
                }
            }
        }
        TwoFingerHint(app)
    }
}

/** Once, the first time the tabs show: a short note that two fingers move between them. */
@Composable
private fun TwoFingerHint(app: UltimateApp) {
    val prefs = remember { app.getSharedPreferences("shell", android.content.Context.MODE_PRIVATE) }
    var show by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(!prefs.getBoolean("hint_two_finger", false)) }
    androidx.compose.runtime.LaunchedEffect(show) { if (show) { prefs.edit().putBoolean("hint_two_finger", true).apply(); kotlinx.coroutines.delay(5_000); show = false } }
    androidx.compose.animation.AnimatedVisibility(show, Modifier.fillMaxSize().padding(bottom = 96.dp), enter = fadeIn() + slideInVertically { it / 4 }, exit = fadeOut()) {
        androidx.compose.foundation.layout.Box(contentAlignment = androidx.compose.ui.Alignment.BottomCenter) {
            Text("Tip: swipe sideways with two fingers to move between Home and the tabs", Modifier.padding(horizontal = 24.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.inverseSurface).clickable { show = false }
                .padding(horizontal = 16.dp, vertical = 10.dp), color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** A build with one tool: the tool is the home screen; Library and Activity open from its top bar. */
@Composable
private fun StandaloneRoot(app: UltimateApp, route: Route, onExitApp: () -> Unit) {
    val shell = app.shell
    val tool = app.tools.single()
    when (route) {
        Route.Library, Route.Activity -> {
            BackHandler(onBack = shell::showHome)
            Scaffold(topBar = { PageBar(if (route == Route.Library) "Library" else "Activity", shell::showHome) }) { pad ->
                // Standalone bars already give a back arrow, so the screens drop their own top padding duplication.
                val inner = PaddingValues(top = pad.calculateTopPadding())
                if (route == Route.Library) LibraryScreen(app, inner) else ActivityScreen(app, inner)
            }
        }
        is Route.InTool -> tool.Screen(onExit = shell::exitTool, launch = route.launch)
        else -> tool.Screen(onExit = onExitApp, launch = remember { ToolLaunch() })
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun PageBar(title: String, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = {
            androidx.compose.material3.IconButton(onBack) {
                Icon(androidx.compose.material.icons.Icons.AutoMirrored.Rounded.ArrowBack, "Back")
            }
        },
    )
}

/** A short name for the bottom bar: "Octopus Mesh" is "Devices" there, others their first word if long. */
internal fun tabLabel(t: app.ultimate.core.Tool): String = when (t.id) { "mesh" -> "Devices"; else -> t.title.let { if (it.length > 10) it.substringBefore(' ') else it } }

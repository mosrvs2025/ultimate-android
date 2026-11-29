package app.ultimate.home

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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.UltimateApp
import app.ultimate.core.LocalShellNav
import app.ultimate.core.ShellNav
import app.ultimate.core.ToolLaunch
import app.ultimate.launcher.UnifiedSettingsHost
import kotlinx.coroutines.flow.combine
import app.ultimate.core.GooeyNavBar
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

    val stateHolder = rememberSaveableStateHolder()
    val showAbout by shell.about.collectAsStateWithLifecycle()
    if (showAbout) {
        UnifiedSettingsHost(app = app, onClose = shell::hideAbout)
    } else {
        stateHolder.SaveableStateProvider("root") {
            CompositionLocalProvider(LocalShellNav provides nav) {
                if (standalone) StandaloneRoot(app, route, onExitApp = { (context as? Activity)?.finish() }) else SuiteRoot(app, route)
            }
        }
    }

    incoming?.let { pending -> HandSheet(app, pending) }
    WhatsNewOnUpdate(app)

}

/** The full app: Home, Library and Activity tabs, with tools opening full screen. */
@Composable
private fun SuiteRoot(app: UltimateApp, route: Route) {
    val shell = app.shell
    val active by remember { combine(app.work.sources.map { it.work }) { s -> s.any { it.active } } }.collectAsStateWithLifecycle(false)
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
            val ms = if (!intoTool && app.shell.lastVisitMs < 8_000L) 220 else 320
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
            if (intoTool) (entering + fadeIn(tween(ms))) togetherWith (scaleOut(tween(ms), targetScale = 0.97f) + fadeOut(tween(ms)))
            else (scaleIn(tween(ms), initialScale = 0.97f) + fadeIn(tween(ms))) togetherWith (leaving + fadeOut(tween(ms)))
        },
    ) { shown ->
        when (shown) {
            // A tool on the bottom bar opens as a tab: the bar stays, so moving between Home and it is one tap either way.
            is Route.InTool -> if (shown.tool.id in barTools) Tabs(app, route, active) else androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                // Back from any tool returns to where you came from (Home, Library or Activity). Tools with their own
                // steps (an editor, a sub-screen) register their own Back after this one, so theirs comes first.
                BackHandler(onBack = shell::exitTool)
                // Each tool keeps its own state while the user hops between them.
                androidx.compose.runtime.key(shown.tool.id) { shown.tool.Screen(onExit = shell::exitTool, launch = shown.launch) }
                ToolSwitcher(app, shown.tool)
            }
            else -> Tabs(app, if (route is Route.InTool) shown else route, active)
        }
    }
}

private fun tabIndex(r: Route, tabs: List<String>) = when (r) { is Route.InTool -> tabs.indexOf(r.tool.id).let { if (it < 0) 0 else it + 1 }; else -> 0 }

@Composable
private fun Tabs(app: UltimateApp, route: Route, active: Boolean) {
    val shell = app.shell
    val tabIds by app.bottomTabs.tabs.collectAsStateWithLifecycle()
    val tabTools = tabIds.mapNotNull { id -> app.tools.firstOrNull { it.id == id } }
    BackHandler(enabled = route != Route.Home, onBack = shell::showHome)
    Scaffold(
        bottomBar = {
            // The highlight is a drop of liquid that stretches across to the tab you pick and lands with a squish. Home, then the owner's
            // two tools (Devices and Recorder unless they chose others in Settings, Bottom bar); Library and Activity open from Home.
            GooeyNavBar(
                listOf(GooeyNavItem("Home", Icons.Rounded.Home, badge = active)) + tabTools.map { GooeyNavItem(tabLabel(it), it.icon) },
                tabIndex(route, tabIds),
                onSelect = { i -> if (i == 0) shell.showHome() else tabTools.getOrNull(i - 1)?.let { shell.open(it) } },
            )
        },
    ) { pad ->
        AnimatedContent(
            route, label = "tab",
            transitionSpec = {
                val dir = if (tabIndex(targetState, tabIds) > tabIndex(initialState, tabIds)) 1 else -1
                (slideInHorizontally(tween(320, easing = EaseOutCubic)) { it / 5 * dir } + fadeIn(tween(260))) togetherWith
                    (slideOutHorizontally(tween(260)) { -it / 5 * dir } + fadeOut(tween(180)))
            },
        ) { r ->
            when (r) {
                Route.Library -> LibraryScreen(app, pad)
                Route.Activity -> ActivityScreen(app, pad)
                // The tool's own screen, kept clear of the bar; Back from it goes Home.
                is Route.InTool -> androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().padding(bottom = pad.calculateBottomPadding()).consumeWindowInsets(pad)) {
                    androidx.compose.runtime.key(r.tool.id) { r.tool.Screen(onExit = shell::showHome, launch = r.launch) }
                }
                else -> HomeScreen(app, pad)
            }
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
            androidx.compose.material3.Scaffold(topBar = { PageBar(if (route == Route.Library) "Library" else "Activity", shell::showHome) }) { pad ->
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
    androidx.compose.material3.TopAppBar(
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

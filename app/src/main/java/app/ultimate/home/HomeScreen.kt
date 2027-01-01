package app.ultimate.home

import app.ultimate.core.alive.FilledTonalButton
import app.ultimate.core.alive.IconButton
import app.ultimate.core.together
import app.ultimate.context.HabitWords
import app.ultimate.identities.HereTalk
import app.ultimate.identities.IdentityManager
import app.ultimate.core.LocalAlive
import app.ultimate.core.glassFill
import app.ultimate.context.Motion
import app.ultimate.context.MotionSampler
import app.ultimate.context.UiMorph
import androidx.compose.foundation.layout.fillMaxHeight
import app.ultimate.R
import app.ultimate.health.ActivityHomeCard
import app.ultimate.health.ActivityLoaded
import app.ultimate.health.BodyPulse
import app.ultimate.health.rememberActivityFeed
import app.ultimate.BuildConfig
import app.ultimate.orb.LivingSky
import app.ultimate.insights.InsightsSheet
import app.ultimate.core.appear
import app.ultimate.core.pressScale
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VideoLibrary
import app.ultimate.core.alive.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import app.ultimate.core.WorkSnapshot
import app.ultimate.core.WorkSource
import kotlinx.coroutines.flow.map
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.runtime.key
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import app.ultimate.core.alive.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import app.ultimate.core.alive.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.UltimateApp
import app.ultimate.search.PaletteResults
import app.ultimate.ai.AiCall
import app.ultimate.ai.PhoneCommands
import app.ultimate.ai.AiTools
import app.ultimate.ai.AiActions
import app.ultimate.ai.LocalAi
import app.ultimate.echo.EchoTool
import app.ultimate.echo.SonarState
import app.ultimate.echo.EchoState
import app.ultimate.core.LibraryRow
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.formatBytes
import kotlinx.coroutines.flow.combine
import app.ultimate.core.GooeyProgress
import app.ultimate.core.motionOn
import app.ultimate.core.AliveColors
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.runtime.collectAsState

@Composable
fun HomeScreen(app: UltimateApp, pad: PaddingValues) {
    val shell = app.shell
    val libraries = remember { combine(app.tools.map { it.library }) { it.toList().together() } }
    val all by libraries.collectAsStateWithLifecycle(emptyList())
    val saved = all.sumOf { it.savedBytes }
    val running by remember {
        combine(app.work.sources.map { src -> src.work.map { src to it } }) { it.toList().filter { (_, w) -> w.active } }
    }.collectAsStateWithLifecycle(emptyList())
    val recent = all.sortedByDescending { it.createdAt }.take(3)
    val seen = remember { mutableSetOf<Any>() }
    var showInsights by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    if (showInsights) InsightsSheet(app) { showInsights = false }
    var showSavings by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    if (showSavings) SavingsSheet(app.tools, all, onOpen = { t, i -> showSavings = false; openItem(app, t, i) }) { showSavings = false }

    val runningIds = running.map { it.first.workId }.toSet()
    // Recomputed only when something starts or stops running or a tool is opened, so tiles don't jump while you tap.
    // Pinned tools come first; the rest from the shared local memory (recency, time of day, running jobs) that the orb uses too.
    val pins by HomePins.ids(app).collectAsState()
    val revision by app.insights.revision.collectAsStateWithLifecycle()
    // With habit learning on (Settings, App and AI), the one tool the model is sure you want now goes first; otherwise nothing changes.
    val learning by app.habits.enabled.collectAsStateWithLifecycle()
    var turnedDown by remember { mutableStateOf(0) }
    val suggestion = remember(revision, learning, turnedDown) { if (learning) app.habits.suggest(app.tools.map { it.id }.filter { it != "orb" }) else null }
    val favorites = remember(runningIds, pins, revision, suggestion) {
        val ids = app.tools.map { it.id }.filter { it != "orb" }
        val base = HomeLayout.withSuggestion(HomeLayout.constellation(ids, app.insights.recentOpens(), runningIds, System.currentTimeMillis()), emptyList(), suggestion?.tool, ids)
        HomeLayout.withPins(pins, base, ids, count = 6)
            .mapNotNull { id -> app.tools.firstOrNull { it.id == id } }
    }
    // How the phone is being carried decides how big the tiles are; sampled for a moment each time Home appears.
    var motion by remember { mutableStateOf(Motion.Still) }
    androidx.compose.runtime.LaunchedEffect(Unit) { motion = MotionSampler.sample(app); app.habits.felt(motion) }
    val morph = UiMorph.forMotion(motion)
    val tileMin by androidx.compose.animation.core.animateDpAsState(morph.tileMinDp.dp, label = "tile-min")
    val pending = remember(revision) { app.insights.pendingTools() }
    // New tools you haven't opened yet: a card near the top and a badge on their tiles, until you try them or hide it.
    var unread by remember(revision) { mutableStateOf(NewsSeen.waiting(app)) }
    var fresh by remember(revision) { mutableStateOf(NewFeatures.pending(app, BuildConfig.VERSION_NAME)) }
    val freshIds = fresh.map { it.id }.toSet()
    val prefs = remember { app.getSharedPreferences("home", android.content.Context.MODE_PRIVATE) }
    var folded by remember { mutableStateOf(prefs.getStringSet("expanded", emptySet()).orEmpty()) }

    // Four columns: favorites take two each, every other tool one, and headers, search and results the full row.
    // Tablets get more columns, so tools sit four or more to a row instead of stretching.
    val cols = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.let { if (it >= 1000) 10 else if (it >= 840) 8 else if (it >= 600) 6 else 4 }
    // Today's rings, kept fresh while Home is up. The card appears only once there is real data to show.
    val activity = rememberActivityFeed().data
    val (facts, tick) = rememberFacts(app)
    // While you search, the results have the screen to themselves.
    var typing by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val link by app.sendServer.state.collectAsStateWithLifecycle()
    val hasSend = app.tools.any { it.id == "send" }
    var shut by remember { mutableStateOf(prefs.getStringSet("shut", emptySet()).orEmpty()) }
    fun fold(name: String) { shut = if (name in shut) shut - name else shut + name; prefs.edit().putStringSet("shut", shut).apply(); app.insights.count("home.fold.$name") }
    val alive = LocalAlive.current != null
    val globeTools = remember { app.tools }
    val senseTools = remember { app.tools.filter { it.id == "blueprint" } }
    LazyVerticalGrid(
        GridCells.Fixed(cols), Modifier.padding(pad), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(androidx.compose.ui.res.stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(Nudges.greeting(System.currentTimeMillis()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Hero(saved, all.size) { app.insights.count("home.savings"); app.tools.firstOrNull { it.id == "storage" }?.let { app.shell.open(it) } ?: run { showSavings = true } }
                IconButton({ app.insights.count("home.about"); shell.showAbout() }) { Icon(Icons.Rounded.Settings, "About and settings") }
            }
        }
        item(key = "ask", span = { GridItemSpan(maxLineSpan) }) { AskBar(app) { typing = it } }
        if (typing) return@LazyVerticalGrid
        // First, whatever is going on right now: a drive to go back to, a computer connected, anything sensing or working.
        item(key = "drive-now", span = { GridItemSpan(maxLineSpan) }) { DriveNowCard(app, tick) }
        if (hasSend && link.running) item(key = "computer-on", span = { GridItemSpan(maxLineSpan) }) { ComputerCard(app) }
        item(key = "live-senses", span = { GridItemSpan(maxLineSpan) }) { LiveSenses(app) }
        if (running.isNotEmpty()) items(running, key = { "run-${it.first.workId}" }, span = { GridItemSpan(maxLineSpan) }) { (source, snap) ->
            RunningBanner(source, snap, app.tools.firstOrNull { it.id == source.workId }, onView = { app.tools.firstOrNull { it.id == source.workId }?.let(shell::open) })
        }
        if (BuildConfig.HAS_ORB && app.tools.size > 12) item(key = "living-sky", span = { GridItemSpan(maxLineSpan) }) { LivingSky(app) }
        if (alive && app.tools.size > 12) {
            item(key = "globe-header", span = { GridItemSpan(maxLineSpan) }) { FoldHeader("All ${globeTools.size} tools", "Spin the globe", "Globe" in shut) { fold("Globe") } }
            if ("Globe" !in shut) item(key = "globe", span = { GridItemSpan(maxLineSpan) }) { ToolGlobe(globeTools, onOpen = { app.insights.count("home.globe"); shell.open(it) }) }
        }
        // Your tools: pins first, then what you open around this time and what is running. Compact tiles, two to a row.
        item(key = "favorites-header", span = { GridItemSpan(maxLineSpan) }) {
            Text("Your tools", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        if (suggestion != null || morph.note != null) item(key = "why-now", span = { GridItemSpan(maxLineSpan) }) {
            val t = suggestion?.let { s -> app.tools.firstOrNull { it.id == s.tool } }
            // A suggestion is an offer, never an action: it looks tappable, says why, and can be turned down in one tap (which it remembers).
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (t != null) Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).glassFill(MaterialTheme.colorScheme.secondaryContainer).clickable { shell.open(t) }.padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(t.icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer); Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Suggested now: ${t.title}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        suggestion?.because?.mapNotNull { r -> HabitWords.say(r) { id -> app.tools.firstOrNull { it.id == id }?.title } }?.takeIf { it.isNotEmpty() }?.let { Text("You often open it " + it.first(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)) }
                    }
                    TextButton({ app.habits.veto(t.id); app.insights.count("home.suggest.no"); turnedDown++ }) { Text("Not now") }
                }
                morph.note?.let { Text(it, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        itemsIndexed(favorites, key = { _, t -> "fav-${t.id}" }, span = { _, _ -> GridItemSpan(2) }) { i, tool ->
            ToolTile(
                Modifier.animateItem().appear("fav-${tool.id}", seen, i).heightIn(min = tileMin), tool, wide = false,
                active = tool.id in runningIds, stop = app.work.sources.firstOrNull { it.workId == tool.id }?.takeIf { src -> running.any { it.first === src } },
                onLibrary = { shell.showLibraryOf(tool.id) }, onClick = { shell.open(tool) },
            )
        }
        if (pending.isNotEmpty()) item(key = "unfinished", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Text("Needs another look", style = MaterialTheme.typography.titleSmall)
                pending.mapNotNull { id -> app.tools.firstOrNull { it.id == id } }.forEach { tool ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton({ shell.open(tool) }, Modifier.weight(1f)) { Text("${tool.title} · unfinished job") }
                        TextButton({ app.insights.clearPending(tool.id) }) { Text("Clear") }
                    }
                }
            }
        }
        // Your day, then what is worth a look. Each folds to one line and stays the way you leave it.
        item(key = "today-header", span = { GridItemSpan(maxLineSpan) }) {
            val steps = activity?.day?.steps?.takeIf { it > 0 }?.let { "%,d steps".format(it) }
            FoldHeader("Today", listOfNotNull(steps, facts?.battery?.let { "$it% battery" }).joinToString(" · "), "Today" in shut) { fold("Today") }
        }
        if ("Today" !in shut) {
            item(key = "body-pulse", span = { GridItemSpan(maxLineSpan) }) { BodyPulse(app) }
            if (activity?.status == ActivityLoaded.Status.Ready && activity.day != null) item(key = "activity-card", span = { GridItemSpan(maxLineSpan) }) {
                ActivityHomeCard(activity) { app.insights.count("home.activity"); app.tools.firstOrNull { it.id == "timeline" }?.let { app.shell.open(it, ToolLaunch(source = "activity")) } }
            }
            item(key = "glances", span = { GridItemSpan(maxLineSpan) }) { TodayGlances(app, facts) }
        }
        val offerLink = hasSend && !link.running
        if (fresh.isNotEmpty() || unread || offerLink || hasForYou(app, facts)) {
            item(key = "for-you-header", span = { GridItemSpan(maxLineSpan) }) { FoldHeader("Worth a look", facts?.finding.orEmpty(), "Worth a look" in shut) { fold("Worth a look") } }
            if ("Worth a look" !in shut) {
                if (fresh.isNotEmpty() || unread) item(key = "new-for-you", span = { GridItemSpan(maxLineSpan) }) {
                    NewForYou(fresh, onTry = { shell.open(it) }, onAll = { unread = false; shell.showAbout() }, onHide = { NewFeatures.hide(app, fresh.map { it.id }); NewsSeen.saw(app); fresh = emptyList(); unread = false })
                }
                item(key = "for-you", span = { GridItemSpan(maxLineSpan) }) { ForYou(app, facts) }
                if (offerLink) item(key = "computer", span = { GridItemSpan(maxLineSpan) }) { ComputerCard(app) }
            }
        }
        item(key = "all-tools", span = { GridItemSpan(maxLineSpan) }) {
            Text("Every tool", Modifier.padding(start = 4.dp, top = 10.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        // Every tool, small and in fixed places, in families you can fold away; the fold is remembered.
        var order = 0
        toolSections(app.tools).forEach { (section, tools) ->
            val headerAt = order
            val isFolded = section !in folded
            item(key = "section-$section", span = { GridItemSpan(maxLineSpan) }) {
                SectionHeader(section, tools.size, isFolded, Modifier.animateItem().appear("section-$section", seen, headerAt)) {
                    folded = if (isFolded) folded + section else folded - section
                    prefs.edit().putStringSet("expanded", folded).apply()
                    app.insights.count("home.fold.$section")
                }
            }
            if (!isFolded && section == "Senses") {
                app.tools.firstOrNull { it.id == "echo" }?.let { echo -> item(key = "senses", span = { GridItemSpan(maxLineSpan) }) { SensesCard(app, echo as app.ultimate.echo.EchoTool) } }
                senseTools.forEach { t -> item(key = "blueprint-card", span = { GridItemSpan(maxLineSpan) }) { BlueprintCard { app.insights.count("home.card.blueprint"); shell.open(t) } } }
            }
            val base = ++order
            order += tools.size
            if (!isFolded) itemsIndexed(tools, key = { _, t -> t.id }, span = { _, _ -> GridItemSpan(1) }) { i, tool ->
                CompactTile(Modifier.animateItem().appear(tool.id, seen, base + i), tool, active = tool.id in runningIds, isNew = tool.id in freshIds, onLibrary = { shell.showLibraryOf(tool.id) }, onClick = { shell.open(tool) })
            }
        }
        if (recent.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Recent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 4.dp))
                    TextButton({ shell.showLibrary() }) { Text("See all") }
                }
            }
            itemsIndexed(recent, key = { _, it -> it.id }, span = { _, _ -> GridItemSpan(maxLineSpan) }) { i, item ->
                val tool = app.tools.first { it.id == item.toolId }
                Box(Modifier.animateItem().appear(item.id, seen, app.tools.size + i)) { LibraryRow(item, tool, onClick = { openItem(app, tool, item) }) }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.appear("shape", seen, app.tools.size + 4)) { ShapeCard { showInsights = true } } }
    }
}

/** Anything still working in the background, with the one-tap way to end it, so nothing is left running by accident. */
@Composable
private fun RunningBanner(source: WorkSource, snap: WorkSnapshot, tool: Tool?, onView: () -> Unit) {
    val pulse = if (motionOn()) rememberInfiniteTransition(label = "run").animateFloat(
        0.35f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "dot",
    ).value else 1f
    Row(
        Modifier.fillMaxWidth().pressScale(0.97f).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.tertiaryContainer).clickable(onClick = onView).padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error.copy(alpha = pulse)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("${tool?.title ?: source.workTitle} is running", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onTertiaryContainer)
            Text(
                snap.title + (snap.percent?.let { " · $it%" } ?: ""), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onTertiaryContainer,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            // The work itself, as liquid: it flows forward as the percent climbs, or drops run along it when the length is unknown.
            val bar = Modifier.fillMaxWidth().padding(top = 6.dp).height(5.dp)
            val ink = MaterialTheme.colorScheme.onTertiaryContainer
            snap.percent?.let { pc -> GooeyProgress({ pc / 100f }, bar, color = ink, trackColor = ink.copy(alpha = 0.15f)) } ?: GooeyProgress(bar, color = ink, trackColor = ink.copy(alpha = 0.15f))
        }
        TextButton(source::cancelWork) { Text(source.cancelLabel) }
    }
}

/** A part of Home that folds away. Folded, it still says the gist in one line. */
@Composable
private fun FoldHeader(name: String, gist: String, folded: Boolean, onToggle: () -> Unit) {
    val turn by androidx.compose.animation.core.animateFloatAsState(if (folded) -90f else 0f, label = "fold")
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = if (folded) "Show $name" else "Fold $name", onClick = onToggle).padding(start = 4.dp, top = 10.dp, bottom = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(if (folded) gist else "", Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.Rounded.ExpandMore, if (folded) "Folded" else "Open", Modifier.size(22.dp).graphicsLayer { rotationZ = turn }, tint = MaterialTheme.colorScheme.outline)
    }
}

/** A family's name with how many tools it holds; tap to fold it away or open it again. */
@Composable
private fun SectionHeader(name: String, count: Int, folded: Boolean, modifier: Modifier, onToggle: () -> Unit) {
    val turn by androidx.compose.animation.core.animateFloatAsState(if (folded) -90f else 0f, label = "fold")
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = if (folded) "Show $name" else "Fold $name", onClick = onToggle).padding(start = 4.dp, top = 8.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        Text("  $count", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.weight(1f))
        Icon(Icons.Rounded.ExpandMore, if (folded) "Folded" else "Open", Modifier.size(20.dp).graphicsLayer { rotationZ = turn }, tint = MaterialTheme.colorScheme.outline)
    }
}

/** Icon and name only: the whole app fits in a glance, and each tool stays in the same place. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactTile(modifier: Modifier, tool: Tool, active: Boolean, isNew: Boolean = false, onLibrary: () -> Unit, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val container by androidx.compose.animation.animateColorAsState(if (active) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerLow, label = "compact")
    Box(modifier) {
        Column(
            Modifier.fillMaxWidth().pressScale(0.93f).clip(RoundedCornerShape(18.dp)).background(container)
                .combinedClickable(onClick = onClick, onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true })
                .padding(vertical = 10.dp, horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).toolLight(tool), contentAlignment = Alignment.Center) {
                Icon(tool.icon, null, Modifier.size(22.dp), tint = toolInk())
            }
            Text(tool.title, Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp), style = MaterialTheme.typography.labelSmall, maxLines = 2, minLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = TextOverflow.Ellipsis)
        }
        if (isNew) NewBadge(Modifier.align(Alignment.TopEnd).padding(4.dp))
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text("Open ${tool.title}") }, { menu = false; onClick() }, leadingIcon = { Icon(tool.icon, null) })
            DropdownMenuItem({ Text("Its results in Library") }, { menu = false; onLibrary() }, leadingIcon = { Icon(Icons.Rounded.VideoLibrary, null) })
            PinItem(tool) { menu = false }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ToolTile(modifier: Modifier = Modifier, tool: Tool, wide: Boolean, active: Boolean, stop: WorkSource?, onLibrary: () -> Unit, onClick: () -> Unit) {
    val headline by tool.headline.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val container by androidx.compose.animation.animateColorAsState(if (active) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerLow, label = "tile")
    Box(modifier) {
        Card(
            colors = CardDefaults.cardColors(containerColor = container),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth().fillMaxHeight().pressScale().clip(RoundedCornerShape(24.dp)).combinedClickable(
                onClick = onClick,
                onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
            ),
        ) {
            val icon = @Composable {
                Box(
                    Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).toolLight(tool),
                    contentAlignment = Alignment.Center,
                ) { Icon(tool.icon, null, Modifier.size(22.dp), tint = toolInk()) }
            }
            val text = @Composable { mod: Modifier ->
                Column(mod) {
                    Text(tool.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(headline, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (wide) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    icon(); Spacer(Modifier.width(12.dp)); text(Modifier.weight(1f))
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
                }
            } else {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp).heightIn(min = 74.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    icon(); Spacer(Modifier.height(6.dp)); text(Modifier)
                }
            }
        }
        // Long-press for shortcuts, so common jumps are one gesture instead of a trip through screens.
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text("Open ${tool.title}") }, { menu = false; onClick() }, leadingIcon = { Icon(tool.icon, null) })
            DropdownMenuItem({ Text("Its results in Library") }, { menu = false; onLibrary() }, leadingIcon = { Icon(Icons.Rounded.VideoLibrary, null) })
            stop?.let { DropdownMenuItem({ Text(it.cancelLabel) }, { menu = false; it.cancelWork() }, leadingIcon = { Icon(Icons.Rounded.Stop, null) }) }
            PinItem(tool) { menu = false }
        }
    }
}

/** Behind a tool's icon: its own two lights in the Alive look, the phone's colour otherwise. */
@Composable
private fun Modifier.toolLight(tool: Tool): Modifier = if (LocalAlive.current == null) background(MaterialTheme.colorScheme.primaryContainer)
    else AliveColors.of(tool.id).let { (a, b) -> background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(a, b))) }
@Composable
private fun toolInk() = if (LocalAlive.current == null) MaterialTheme.colorScheme.onPrimaryContainer else androidx.compose.ui.graphics.Color.White

private var lastSaved: Float? = null

/** Space saved so far, as a small counting-up chip beside the title. */
@Composable
private fun Hero(saved: Long, count: Int, onClick: () -> Unit) {
    // It counts up when more is saved, from the last total shown. It used to start over from nothing each time Home came back, so for a
    // moment it said "0 B saved".
    val shown = remember { Animatable(lastSaved ?: saved.toFloat()) }
    LaunchedEffect(saved) { lastSaved = saved.toFloat(); shown.animateTo(saved.toFloat(), tween(1400, easing = FastOutSlowInEasing)); shown.snapTo(saved.toFloat()) }
    Column(
        Modifier.pressScale().clip(RoundedCornerShape(16.dp)).glassFill(MaterialTheme.colorScheme.primaryContainer).clickable(onClickLabel = "See where your space went", onClick = onClick).padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.End,
    ) {
        Text(formatBytes(shown.value.toLong()), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
        Text(
            if (count == 0) "space saved" else "saved · $count made",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

internal fun openItem(app: UltimateApp, tool: app.ultimate.core.Tool, item: app.ultimate.core.LibraryItem) {
    if (tool.opensOwnScreen(item)) app.shell.open(tool, ToolLaunch(openItemId = item.id)) else app.shell.showLibrary()
}

/** The way back to whoever builds Ultimate: a report of what is used and what is missing. */
@Composable
private fun ShapeCard(onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).pressScale(0.97f).clip(RoundedCornerShape(20.dp)).glassFill(MaterialTheme.colorScheme.secondaryContainer).clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(androidx.compose.material.icons.Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Help shape Ultimate", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Text("Export a usage report to plan the next tools", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

/** Home's families of tools, in a fixed order; a tool not named here joins "More". */
internal fun toolSections(tools: List<app.ultimate.core.Tool>): List<Pair<String, List<app.ultimate.core.Tool>>> {
    val families = linkedMapOf(
        "Create" to listOf("board", "capture", "paper", "retouch", "cutout", "gif", "studio", "squeeze", "audio", "karaoke", "tuner", "recorder", "photos", "photofix", "prompter"),
        "Health" to listOf("health"),
        "Phone" to listOf("launcher", "friends", "hid", "files", "qr", "storage", "models", "cleanup", "declutter", "inbox", "clips", "checkup", "tune", "pluck", "footprint", "backup"),
        // Spatial sensing: sonar, camera hand tracking and the sensors they build on, together in one place.
        "Senses" to listOf("gesture-studio", "walkie", "morse", "stir", "inner-light", "blades", "glass", "lanefall", "skate", "air-strings", "cymatics", "echo", "whisper", "air", "playground", "hologram", "spatial", "identities", "roomscan", "roomeyes", "spheres", "worldscan", "movement", "watch", "echo-teach", "echo-camera", "ruler", "sensors", "sound-meter"),
        "Network" to listOf("hosts", "ssh", "traffic", "network", "lan", "send", "mesh"),
        "Smart" to listOf("journal", "episode", "keeps", "timeline", "focus", "rules", "recipes", "orb", "glow", "keys", "screentime", "terminal"),
    )
    val placed = families.values.flatten().toSet()
    return (families.map { (name, ids) -> name to ids.mapNotNull { id -> tools.firstOrNull { it.id == id } } } + ("More" to tools.filter { it.id !in placed }))
        .filter { it.second.isNotEmpty() }
}

/**
 * "What do you want to do?" Typed words become ranked actions as you type, and "Open a file" hands anything to the
 * same sheet that sharing into the app uses.
 */
@Composable
private fun AskBar(app: UltimateApp, onTyping: (Boolean) -> Unit) {
    var query by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    val ids = remember { app.tools.map { it.id }.toSet() }
    LaunchedEffect(query.isBlank()) { onTyping(query.isNotBlank()) }
    val results = remember(query) { Commands.available(Commands.search(query), ids, false) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) { app.insights.count("home.openfile"); app.shell.offerShared(uris, app.contentResolver.getType(uris[0])) }
    }
    // Speaking fills the bar; a confident spoken command then runs by itself (you said it, so no extra tap).
    var spoken by remember { mutableStateOf(false) }
    var lastRun by remember { mutableStateOf<Pair<AiCall, Long>?>(null) }
    val listen = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { query = it; spoken = true }
    }
    Column(Modifier.padding(top = 4.dp)) {
        androidx.compose.material3.OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth(),
            placeholder = { Text("Search apps, people, messages, files…") }, singleLine = true, shape = RoundedCornerShape(28.dp),
            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary) },
            trailingIcon = {
                if (query.isEmpty()) Row {
                    IconButton({ listen.launch(voiceIntent()) }) { Icon(androidx.compose.material.icons.Icons.Rounded.Mic, "Speak") }
                    IconButton({ picker.launch(arrayOf("video/*", "image/*", "audio/*")) }) { Icon(Icons.Rounded.AttachFile, "Open a file") }
                }
                else IconButton({ query = ""; spoken = false }) { Icon(Icons.Rounded.Close, "Clear") }
            },
        )
        AiSuggestion(app, query, spoken, onRan = { c -> lastRun = c to System.currentTimeMillis() }) { query = ""; spoken = false }
        lastRun?.let { (c, at) -> FollowUp(app, c, at, onGone = { lastRun = null }) }
        if (query.isEmpty()) KeptControls(app)
        // The command palette: apps, people, messages, files, settings, records and Ultimate's own tools, in one list.
        // A search the palette truly found nothing for, left for a moment, names a missing tool. (This used to be judged from the older command list alone, which ignored the palette's apps,
        // files and settings, so searches that worked were reported as "found nothing".) A phone control or a rule sentence is answered by the suggestion row, so it is not a miss.
        PaletteResults(app, query, onNothing = { q -> if (PhoneCommands.parse(q) == null && !AiTools.isRule(q)) app.insights.unmatched(q) }) { app.insights.count("home.palette"); query = "" }
    }
}

/** "Pin to the top" or "Unpin", for a tool's long-press menu. */
@Composable
private fun PinItem(tool: Tool, done: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val pins by HomePins.ids(context).collectAsState()
    val on = tool.id in pins
    DropdownMenuItem({ Text(if (on) "Unpin from the top" else "Pin to the top") }, { done(); HomePins.toggle(context, tool.id) },
        leadingIcon = { Icon(if (on) Icons.Rounded.PushPin else Icons.Outlined.PushPin, null) })
}



/**
 * What is using the phone's senses right now (Echo listening, a remote session open), each with its own Stop. Nothing
 * sensitive runs without showing up here and in the notification shade.
 */
@Composable
private fun LiveSenses(app: UltimateApp) {
    val sessions by app.senses.sessions.collectAsStateWithLifecycle()
    if (sessions.isEmpty()) return
    Card(
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
    ) {
        androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
            Text("Live now", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onTertiaryContainer)
            sessions.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val place = s.id == IdentityManager.SESSION_ID
                    val tool = app.tools.firstOrNull { it.id == s.module || place && it.id == "identities" }
                    androidx.compose.foundation.layout.Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(enabled = tool != null) { tool?.let { app.shell.open(it) } }.padding(vertical = 6.dp)) {
                        if (place) { val at by app.identitiesManager.state.collectAsStateWithLifecycle(); Text(HereTalk.short(at.decision), color = MaterialTheme.colorScheme.onTertiaryContainer) }
                        else Text(s.label, color = MaterialTheme.colorScheme.onTertiaryContainer)
                    }
                    TextButton({ app.senses.stop(s.id) }) { Text(if (place) "Turn off" else "Stop") }
                }
            }
            if (sessions.size > 1) TextButton({ app.senses.stopAll() }) { Text("Stop everything") }
        }
    }
}


/**
 * The phone's senses, up top where they can't get lost among the tools: Echo's live state at a glance (what it is
 * measuring right now), and one tap to open it.
 */
@Composable
private fun SensesCard(app: UltimateApp, echo: EchoTool) {
    val sonar by echo.sonar.state.collectAsStateWithLifecycle()
    val motion by echo.engine.state.collectAsStateWithLifecycle()
    val line = when (val s = sonar) {
        is SonarState.Running -> s.frame.fix.rangeM.takeIf { !it.isNaN() }?.let { "Measuring · something %.0f cm away".format(it * 100) } ?: "Measuring · nothing moving"
        SonarState.Warming -> "Learning the room…"
        else -> if (motion is EchoState.Sensing) "Sensing motion" else "Feel distance and movement with sound you can't hear"
    }
    val live = sonar is SonarState.Running || motion is EchoState.Sensing
    val glow = if (live && motionOn()) androidx.compose.animation.core.rememberInfiniteTransition(label = "senses").animateFloat(0f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1600)), label = "g").value else 0f
    Row(
        Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(androidx.compose.ui.graphics.Color(0xFF14213D), androidx.compose.ui.graphics.Color(0xFF1F4E79))))
            .clickable { app.insights.count("home.senses"); app.shell.open(echo) }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.padding(end = 14.dp).size(44.dp), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Canvas(Modifier.size(44.dp)) {
            val o = androidx.compose.ui.geometry.Offset(size.width / 2, size.height / 2)
            for (i in 0 until 3) {
                val p = ((i / 3f) + glow) % 1f
                drawCircle(androidx.compose.ui.graphics.Color(0xFF7FD3FF).copy(alpha = if (live) 1f - p else 0.25f), size.minDimension / 2 * (if (live) p else (i + 1) / 3f), o, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
            }
            }
            Icon(echo.icon, null, Modifier.size(32.dp), tint = androidx.compose.ui.graphics.Color(0xFF7FD3FF))
        }
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            Text("Senses · Echo", color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(line, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
        }
    }
}


/**
 * Local AI's answer to what was typed: a proposal to confirm, never an action taken by itself. "When…" requests are
 * rules, handed to the rule maker; the rest go to Needle after a short pause in typing, and only a confident answer shows.
 */
@Composable
private fun AiSuggestion(app: UltimateApp, query: String, spoken: Boolean, onRan: (AiCall) -> Unit, onDone: () -> Unit) {
    val ai = app.localAi
    val state by (ai?.state ?: kotlinx.coroutines.flow.MutableStateFlow(LocalAi.State.Unsupported)).collectAsStateWithLifecycle()
    var calls by remember { mutableStateOf<List<AiCall>>(emptyList()) }
    val q = query.trim()
    val context = androidx.compose.ui.platform.LocalContext.current
    fun run(c: AiCall) { android.widget.Toast.makeText(context, AiActions.run(app, c), android.widget.Toast.LENGTH_SHORT).show(); onRan(c); onDone() }
    LaunchedEffect(q, state) {
        calls = emptyList()
        if (q.length < 4 || AiTools.isRule(q)) return@LaunchedEffect
        // Plain phone controls (brightness, volume, flashlight) are read directly: instant, and never mixed up.
        PhoneCommands.parse(q)?.let { calls = listOf(it); if (spoken) run(it); return@LaunchedEffect }
        if (state != LocalAi.State.Ready) return@LaunchedEffect
        if (!spoken) kotlinx.coroutines.delay(600)
        calls = (ai ?: return@LaunchedEffect).propose(q).filter { PhoneCommands.plausible(it, q) }
        calls.firstOrNull()?.takeIf { spoken && it.confidence >= 0.8 }?.let { run(it) }

    }
    if (q.length >= 4 && AiTools.isRule(q) && app.tools.any { it.id == "rules" }) {
        SuggestionRow("Make this a rule", q) { app.tools.firstOrNull { it.id == "rules" }?.let { app.shell.open(it, ToolLaunch(query = q)) }; onDone() }
    }
    calls.firstOrNull()?.let { c ->
        SuggestionRow(AiTools.describe(c), if (c.confidence >= 1.0) "Phone control · tap to do it" else "Local AI · %.0f%% sure · tap to do it".format(c.confidence * 100)) { run(c) }
    }
}

/**
 * Right after a command ran: what happened, a button that undoes or flips it, and "Keep" to leave it on Home as a
 * control. It fades away by itself after a few seconds if you do neither.
 */
@Composable
private fun FollowUp(app: UltimateApp, c: AiCall, at: Long, onGone: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val next = remember(at) { AiActions.followUp(c) }
    LaunchedEffect(at) { kotlinx.coroutines.delay(8_000); onGone() }
    androidx.compose.animation.AnimatedVisibility(true, enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically()) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp)).glassFill(MaterialTheme.colorScheme.secondaryContainer).padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Done: " + AiTools.describe(c).replaceFirstChar { it.lowercase() }, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2)
            next?.let { (label, call) ->
                FilledTonalButton({ android.widget.Toast.makeText(context, AiActions.run(app, call), android.widget.Toast.LENGTH_SHORT).show(); onGone() }) { Text(label) }
            }
            TextButton({ KeptControlsStore.add(context, c); onGone() }) { Text("Keep") }
        }
    }
}

/** Controls you kept from commands, one tap each, under the search bar. Long-press one to remove it. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun KeptControls(app: UltimateApp) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val kept by KeptControlsStore.flow(context).collectAsStateWithLifecycle()
    var tick by remember { mutableStateOf(0) }
    if (kept.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        kept.forEach { c ->
            key(tick) {
                Text(AiActions.controlLabel(c), Modifier.clip(RoundedCornerShape(14.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .combinedClickable(onLongClick = { KeptControlsStore.remove(context, c) }) {
                        android.widget.Toast.makeText(context, AiActions.run(app, AiActions.controlCall(c)), android.widget.Toast.LENGTH_SHORT).show(); tick++
                    }.padding(horizontal = 14.dp, vertical = 9.dp), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** The speech prompt: on-device recognition preferred, so what you say stays on the phone where the phone can. */
private fun voiceIntent() = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    .putExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
    .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Say what you want to do")

/** Kept controls, saved as the commands themselves. */
internal object KeptControlsStore {
    private var state: kotlinx.coroutines.flow.MutableStateFlow<List<AiCall>>? = null
    private fun prefs(c: android.content.Context) = c.getSharedPreferences("kept_controls", android.content.Context.MODE_PRIVATE)
    fun flow(c: android.content.Context) = state ?: kotlinx.coroutines.flow.MutableStateFlow(load(c)).also { state = it }
    private fun load(c: android.content.Context): List<AiCall> = runCatching {
        val a = org.json.JSONArray(prefs(c).getString("list", "[]"))
        (0 until a.length()).map { i -> val o = a.getJSONObject(i); val args = o.getJSONObject("args"); AiCall(o.getString("name"), args.keys().asSequence().associateWith { args.opt(it) }, 1.0) }
    }.getOrDefault(emptyList())
    private fun save(c: android.content.Context, list: List<AiCall>) {
        flow(c).value = list
        prefs(c).edit().putString("list", org.json.JSONArray().apply { list.forEach { put(org.json.JSONObject().put("name", it.name).put("args", org.json.JSONObject(it.args))) } }.toString()).apply()
    }
    /** One per kind for toggles (a flashlight button), one per exact command otherwise. */
    fun add(c: android.content.Context, call: AiCall) {
        val list = flow(c).value.filterNot { it.name == call.name && (call.name == "flashlight" || it.args == call.args) }
        save(c, list + call)
    }
    fun remove(c: android.content.Context, call: AiCall) = save(c, flow(c).value - call)
}

@Composable
private fun SuggestionRow(title: String, detail: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp)).glassFill(MaterialTheme.colorScheme.primaryContainer).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

/** A small "New" pill for tools added or changed in the latest versions that you haven't opened yet. */
@Composable
internal fun NewBadge(modifier: Modifier = Modifier) {
    Text("New", modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.tertiary).padding(horizontal = 6.dp, vertical = 1.dp),
        color = MaterialTheme.colorScheme.onTertiary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
}

/** "New for you": each new tool with what it does and one button to try it. Gone once tried, or when hidden. */
@Composable
private fun NewForYou(tools: List<Tool>, onTry: (Tool) -> Unit, onAll: () -> Unit, onHide: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("New for you", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                TextButton(onHide) { Text("Hide") }
            }
            tools.forEach { tool ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(MaterialTheme.colorScheme.tertiary), contentAlignment = Alignment.Center) {
                        Icon(tool.icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onTertiary)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(tool.title, fontWeight = FontWeight.SemiBold)
                        Text(tool.tagline, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    FilledTonalButton({ onTry(tool) }) { Text("Try") }
                }
            }
            TextButton(onAll) { Text("Everything new in ${BuildConfig.VERSION_NAME}") }
        }
    }
}

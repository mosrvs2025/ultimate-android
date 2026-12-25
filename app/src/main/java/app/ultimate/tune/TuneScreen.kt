package app.ultimate.tune

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.DisplaySettings
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import app.ultimate.core.alive.houseBackdrop
import app.ultimate.core.alive.houseContainer
import app.ultimate.core.alive.houseLook
import app.ultimate.core.alive.Scaffold
import androidx.compose.material3.Text
import app.ultimate.core.alive.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.core.HudMotion
import app.ultimate.core.LocalShellNav
import app.ultimate.core.PulseTempo
import app.ultimate.core.ShellActions
import app.ultimate.core.ToolBackButton
import app.ultimate.core.motionOn
import app.ultimate.core.relativeTime
import app.ultimate.core.rememberHudFrameClock
import app.ultimate.core.rememberLightTick
import app.ultimate.launcher.Backdrop
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens
import java.util.Locale
import kotlin.math.roundToInt

enum class TuneTab(val label: String) {
    Overview("Overview"),
    Apps("Apps"),
    DisplayHeat("Heat & Display"),
    Storage("Storage"),
}

@Composable
fun TuneScreen(manager: TuneManager, onExit: () -> Unit) {
    BackHandler(onBack = onExit)
    val state by manager.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(TuneTab.Overview) }

    LaunchedEffect(Unit) {
        if (state.report == null) manager.refresh()
    }

    // Re-measure when returning from Android Settings (e.g. Usage Access, Display, App Battery).
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        var sawPause = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) sawPause = true
            if (event == Lifecycle.Event.ON_RESUME && sawPause) {
                sawPause = false
                manager.refresh()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // Pulse is the default HUD surface for Tune when no outer look overrides LocalLook.
    val nav = LocalShellNav.current
    val declutterTool = nav?.tools?.firstOrNull { it.id == "declutter" }
    val look = houseLook()
    CompositionLocalProvider(LocalLook provides look) {
        TuneHudContent(
            state = state,
            selectedTab = tab,
            onSelectTab = { tab = it },
            onRefresh = { manager.refresh("Re-measured current phone state.") },
            onSaveBaseline = { manager.saveBaseline() },
            onClearBaseline = { manager.clearBaseline() },
            onOpenTarget = { manager.openTarget(it) },
            onRunOwnAction = { manager.runOwnAction(it) },
            onClearUltimateCache = { manager.clearUltimateCache() },
            onDismissBanner = { manager.dismissBanner() },
            onExit = onExit,
            onMarkReviewed = { manager.markReviewed(it) },
            onDismissFix = { manager.dismissFix(it) },
            onRestoreFixes = { manager.restoreDismissedFixes() },
            onOpenDeclutter = declutterTool?.let { t -> { nav.send(t, emptyList()) } },
        )
    }
}

/**
 * Pure stateless Pulse-styled HUD surface for Tune.
 * Reads [LocalLook] tokens only — zero hardcoded one-off colours — so Paper, Terminal, and other looks stay coherent.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TuneHudContent(
    state: TuneUiState,
    selectedTab: TuneTab,
    onSelectTab: (TuneTab) -> Unit,
    onRefresh: () -> Unit,
    onSaveBaseline: () -> Unit,
    onClearBaseline: () -> Unit,
    onOpenTarget: (TuneTarget) -> Unit,
    onRunOwnAction: (OwnAction) -> Unit,
    onClearUltimateCache: () -> Unit,
    onDismissBanner: () -> Unit,
    onExit: () -> Unit,
    showShellActions: Boolean = true,
    onMarkReviewed: (String) -> Unit = {},
    onDismissFix: (String) -> Unit = {},
    onRestoreFixes: () -> Unit = {},
    onOpenDeclutter: (() -> Unit)? = null,
) {
    val look = LocalLook.current
    val motion = motionOn()
    val lightTick = rememberLightTick()
    val frameMs by rememberHudFrameClock(active = state.report != null, motion = motion)
    val bgColors = if (look.light) Backdrop.Paper.colors else Backdrop.Pulse.colors

    Scaffold(
        containerColor = houseContainer(),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = look.fg,
                    navigationIconContentColor = look.fg,
                    actionIconContentColor = look.fg,
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Tune", color = look.fg, fontFamily = look.face, fontWeight = FontWeight.Medium)
                        HudTag("UNROOTED COACH", look.pulse)
                    }
                },
                navigationIcon = { ToolBackButton(onExit) },
                actions = {
                    IconButton(onClick = { lightTick(); onRefresh() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Re-measure")
                    }
                    if (showShellActions) ShellActions()
                },
            )
        },
        modifier = Modifier.houseBackdrop(look),
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            // Section tabs — sized so all 4 tabs stay visible without clipping on a 352 dp screen.
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TuneTab.entries.forEach { tab ->
                    val selected = tab == selectedTab
                    val pillShape = RoundedCornerShape(50)
                    val bg = if (selected) look.pulse.copy(alpha = if (look.light) 0.16f else 0.22f) else cardSurface(look)
                    val border = if (selected) look.pulse else look.grid
                    Box(
                        Modifier
                            .clip(pillShape)
                            .background(bg)
                            .border(1.dp, border, pillShape)
                            .clickable { lightTick(); onSelectTab(tab) }
                            .padding(horizontal = 11.dp, vertical = 7.dp),
                    ) {
                        Text(
                            tab.label,
                            color = if (selected) look.fg else look.dim,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            fontFamily = look.face,
                        )
                    }
                }
            }

            state.bannerMessage?.let { msg ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(look.pulse.copy(alpha = if (look.light) 0.12f else 0.16f))
                        .border(1.dp, look.pulse.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(msg, Modifier.weight(1f), color = look.fg, fontSize = 12.sp, fontFamily = look.face)
                    IconButton(onClick = onDismissBanner, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss message", tint = look.dim, modifier = Modifier.size(16.dp))
                    }
                }
            }

            val report = state.report
            if (report == null) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Tune, null, tint = look.pulse, modifier = Modifier.size(40.dp))
                        Text(
                            if (state.loading) "Reading phone state…" else "Ready to measure",
                            color = look.fg,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = look.face,
                        )
                        Text(
                            "Reads battery, thermal, display, storage and usage stats locally. Nothing leaves the phone.",
                            color = look.dim,
                            fontSize = 13.sp,
                            fontFamily = look.face,
                        )
                    }
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (selectedTab) {
                        TuneTab.Overview -> {
                            item("hero") {
                                ScoreHeroHud(
                                    report = report,
                                    frameMs = frameMs,
                                    motion = motion,
                                )
                            }
                            item("battery-24h") {
                                BatteryTimelineCard(
                                    insights = state.battery,
                                    onOpenBatteryUsage = { lightTick(); onOpenTarget(TuneTarget.BatteryUsage) },
                                )
                            }
                            item("screen-off") {
                                ScreenOffCard(
                                    insights = state.battery,
                                    screenAccess = state.screenAccess,
                                    onOpenUsageAccess = { lightTick(); onOpenTarget(TuneTarget.UsageAccess) },
                                )
                            }
                            if (state.battery?.habits != null) item("charging-habits") { ChargingHabitsCard(state.battery) }
                            val shownFixes = state.fixNow.filterNot { it.dismissed }
                            val hiddenFixes = state.fixNow.size - shownFixes.size
                            if (state.fixNow.isNotEmpty()) {
                                item("fix-now-header") {
                                    SectionHeader(
                                        title = "FIX NOW",
                                        trailing = "${shownFixes.count { it.state == app.ultimate.battery.FixState.Verified }}/${shownFixes.size} verified",
                                    )
                                }
                                items(shownFixes, key = { "fix-" + it.id }) { fix ->
                                    FixNowCard(
                                        item = fix,
                                        onOpen = { lightTick(); onOpenTarget(fix.target) },
                                        onMarkReviewed = { lightTick(); onMarkReviewed(fix.id) },
                                        onDismiss = { lightTick(); onDismissFix(fix.id) },
                                    )
                                }
                                if (hiddenFixes > 0) item("fix-now-hidden") {
                                    HudSecondaryButton("Show $hiddenFixes dismissed") { lightTick(); onRestoreFixes() }
                                }
                            }
                            if (onOpenDeclutter != null) {
                                item("fix-now-declutter") {
                                    HudCard(borderColor = look.pulse.copy(alpha = 0.35f)) {
                                        Text("DECLUTTER APPS", color = look.dim, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
                                        Spacer(Modifier.height(4.dp))
                                        Text("Review unused apps and ones Ultimate already does", color = look.fg, fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
                                        Text("One-tap review deck with APK backup and Android's uninstall confirmation.", color = look.dim, fontSize = 12.sp, fontFamily = look.face)
                                        Spacer(Modifier.height(8.dp))
                                        HudActionButton("Open Declutter", Icons.Rounded.CleaningServices) { lightTick(); onOpenDeclutter() }
                                    }
                                }
                            }
                            item("before-after") {
                                BeforeAfterCard(
                                    baseline = state.baseline,
                                    comparison = state.comparison,
                                    onSaveBaseline = { lightTick(); onSaveBaseline() },
                                    onClearBaseline = { lightTick(); onClearBaseline() },
                                    onRemeasure = { lightTick(); onRefresh() },
                                )
                            }
                            item("suggestions-header") {
                                SectionHeader(
                                    title = "COACHING SUGGESTIONS",
                                    trailing = "${report.suggestions.size} item${if (report.suggestions.size == 1) "" else "s"}",
                                )
                            }
                            if (report.suggestions.isEmpty()) {
                                item("all-good") {
                                    HudCard {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Icon(Icons.Rounded.CheckCircle, null, tint = look.ok, modifier = Modifier.size(22.dp))
                                            Column {
                                                Text("Nothing urgent to tweak", color = look.fg, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
                                                Text(
                                                    "Measured inputs look calm. Re-measure after a few hours off the charger to track real drain.",
                                                    color = look.dim,
                                                    fontSize = 12.sp,
                                                    fontFamily = look.face,
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                items(report.suggestions, key = { it.id }) { suggestion ->
                                    SuggestionHudCard(
                                        suggestion = suggestion,
                                        onAction = {
                                            lightTick()
                                            suggestion.target?.let(onOpenTarget)
                                            suggestion.ownAction?.let(onRunOwnAction)
                                        },
                                    )
                                }
                            }
                            item("breakdown") { ScoreBreakdownCard(report.score) }
                            item("own-footprint") {
                                OwnFootprintCard(
                                    report = report,
                                    onStopSession = { id -> lightTick(); onRunOwnAction(OwnAction.StopUltimateSession(id)) },
                                    onOpenBatteryList = { lightTick(); onOpenTarget(TuneTarget.BatteryOptimizationList) },
                                )
                            }
                            item("honesty-footer") { HonestyFooterCard() }
                        }

                        TuneTab.Apps -> {
                            item("apps-intro") {
                                AppsHeaderCard(
                                    report = report,
                                    onOpenUsageAccess = { lightTick(); onOpenTarget(TuneTarget.UsageAccess) },
                                    onOpenBatteryUsage = { lightTick(); onOpenTarget(TuneTarget.BatteryUsage) },
                                    onOpenBatteryOpt = { lightTick(); onOpenTarget(TuneTarget.BatteryOptimizationList) },
                                )
                            }
                            if (report.input.usageAccess) {
                                if (report.rankedApps.isEmpty()) {
                                    item("apps-empty") {
                                        HudCard {
                                            Text("No background-heavy third-party apps seen in the last 24 hours.", color = look.fg, fontFamily = look.face, fontWeight = FontWeight.Medium)
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                "Android only reports foreground/service time once apps run after Usage Access is enabled.",
                                                color = look.dim,
                                                fontSize = 12.sp,
                                                fontFamily = look.face,
                                            )
                                        }
                                    }
                                } else {
                                    items(report.rankedApps, key = { it.packageName }) { app ->
                                        AppDrainCard(
                                            app = app,
                                            onOpenAppSettings = { lightTick(); onOpenTarget(app.target) },
                                        )
                                    }
                                }
                            }
                        }

                        TuneTab.DisplayHeat -> {
                            item("thermal-card") {
                                ThermalChargingCard(
                                    report = report,
                                    onOpenBatteryUsage = { lightTick(); onOpenTarget(TuneTarget.BatteryUsage) },
                                    onOpenBatterySaver = { lightTick(); onOpenTarget(TuneTarget.BatterySaver) },
                                )
                            }
                            item("display-card") {
                                DisplayCoachingCard(
                                    display = report.input.display,
                                    onOpenDisplay = { lightTick(); onOpenTarget(TuneTarget.DisplaySettings) },
                                    onOpenDeveloper = { lightTick(); onOpenTarget(TuneTarget.DeveloperOptions) },
                                )
                            }
                            item("radios-card") {
                                RadiosCard(
                                    radios = report.input.radios,
                                    onOpenWireless = { lightTick(); onOpenTarget(TuneTarget.WirelessSettings) },
                                    onOpenLocation = { lightTick(); onOpenTarget(TuneTarget.LocationSettings) },
                                    onOpenAdaptive = { lightTick(); onOpenTarget(TuneTarget.AdaptiveBattery) },
                                )
                            }
                        }

                        TuneTab.Storage -> {
                            item("storage-overview") {
                                StorageSummaryCard(
                                    storage = report.input.storage,
                                    onClearOwnCache = { lightTick(); onClearUltimateCache() },
                                    onOpenStorageManager = { lightTick(); onOpenTarget(TuneTarget.StorageManager) },
                                )
                            }
                            if (onOpenDeclutter != null) {
                                item("storage-declutter") {
                                    HudCard(borderColor = look.pulse.copy(alpha = 0.35f)) {
                                        Text("DECLUTTER APPS", color = look.dim, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
                                        Spacer(Modifier.height(4.dp))
                                        Text("Free space from unused or replaced apps", color = look.fg, fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
                                        Spacer(Modifier.height(8.dp))
                                        HudActionButton("Open Declutter", Icons.Rounded.CleaningServices) { lightTick(); onOpenDeclutter() }
                                    }
                                }
                            }
                            item("cache-header") {
                                SectionHeader(
                                    title = "APP CACHES & STORAGE",
                                    trailing = report.input.storage.appCaches?.let { "${it.size} apps" } ?: "Usage access off",
                                )
                            }
                            val caches = report.input.storage.appCaches
                            if (caches == null) {
                                item("cache-no-usage") {
                                    HudCard {
                                        Text("Usage access is needed to read other apps' cache sizes", color = look.fg, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            "Android's StorageStatsManager requires Usage Access before revealing per-app cache bytes. Ultimate's own cache above is always measured directly.",
                                            color = look.dim,
                                            fontSize = 12.sp,
                                            fontFamily = look.face,
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        ProvenanceBadge(Provenance.SystemSetting)
                                        Spacer(Modifier.height(8.dp))
                                        HudActionButton("Allow usage access", Icons.AutoMirrored.Rounded.OpenInNew) {
                                            lightTick(); onOpenTarget(TuneTarget.UsageAccess)
                                        }
                                    }
                                }
                            } else if (caches.isEmpty()) {
                                item("cache-empty") {
                                    HudCard {
                                        Text("No large third-party app caches found.", color = look.fg, fontFamily = look.face)
                                    }
                                }
                            } else {
                                items(caches.take(12), key = { it.packageName }) { entry ->
                                    AppCacheCard(
                                        entry = entry,
                                        onOpenAppInfo = { lightTick(); onOpenTarget(TuneTarget.AppDetails(entry.packageName)) },
                                    )
                                }
                            }
                        }
                    }
                    item("bottom-spacer") { Spacer(Modifier.height(12.dp)) }
                }
            }
        }
    }
}

@Composable
private fun ScoreHeroHud(
    report: TuneReport,
    frameMs: Long,
    motion: Boolean,
) {
    val look = LocalLook.current
    val score = report.score
    val animatedScore by animateFloatAsState(
        targetValue = score.total.toFloat(),
        animationSpec = HudMotion.discreteSpring(motion),
        label = "tuneScore",
    )
    val pulseLevel = PulseTempo.level(frameMs, PulseTempo.DEFAULT_CPM, reducedMotion = !motion)
    val accent = when {
        score.total >= 80 -> look.ok
        score.total >= 55 -> look.pulse
        else -> look.hazard
    }
    val drainLabel = report.drainEstimate?.let {
        "${TuneEngine.formatDecimal(it.pctPerHour)}%/hr · ${TuneEngine.formatDuration(it.windowMinutes * 60_000L)}"
    } ?: "Drain rate unavailable: needs 30+ min and a 2% drop off the charger"

    val talkBack = "Battery settings score ${score.total} out of 100. ${score.verdict}. Based on ${score.measuredCount} of ${score.totalFactors} measurable inputs. $drainLabel."

    HudCard(
        borderColor = accent.copy(alpha = 0.42f),
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = talkBack },
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(116.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 10.dp.toPx()
                    val inset = stroke / 2f + 4.dp.toPx()
                    val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                    val tl = Offset(inset, inset)
                    // Subtle outer pulse glow ring
                    drawArc(
                        color = accent.copy(alpha = 0.12f + 0.14f * pulseLevel),
                        startAngle = 135f,
                        sweepAngle = 270f,
                        useCenter = false,
                        topLeft = tl,
                        size = arcSize,
                        style = Stroke(stroke + 6.dp.toPx(), cap = StrokeCap.Round),
                    )
                    // Track
                    drawArc(
                        color = look.grid,
                        startAngle = 135f,
                        sweepAngle = 270f,
                        useCenter = false,
                        topLeft = tl,
                        size = arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                    // Value arc
                    drawArc(
                        color = accent,
                        startAngle = 135f,
                        sweepAngle = 270f * (animatedScore / 100f).coerceIn(0f, 1f),
                        useCenter = false,
                        topLeft = tl,
                        size = arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "${animatedScore.roundToInt()}",
                        color = look.fg,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Light,
                        fontFamily = look.face,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    Text(
                        "/ 100",
                        color = look.dim,
                        fontSize = 11.sp,
                        fontFamily = look.face,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("BATTERY SETTINGS SCORE", color = look.dim, fontSize = 10.sp, letterSpacing = 1.4.sp, fontFamily = look.face)
                Text(score.verdict, color = look.fg, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
                Text(
                    drainLabel,
                    color = if (report.drainEstimate != null) look.pulse else look.dim,
                    fontSize = 12.sp,
                    fontFamily = look.face,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
                Text(
                    "Measured ${score.measuredCount}/${score.totalFactors} inputs · ${report.input.thermal.batteryPercent?.let { "$it% battery" } ?: "Battery % unknown"}",
                    color = look.dim,
                    fontSize = 11.sp,
                    fontFamily = look.face,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
        }
    }
}

@Composable
internal fun BeforeAfterCard(
    baseline: TuneSnapshot?,
    comparison: TuneComparison?,
    onSaveBaseline: () -> Unit,
    onClearBaseline: () -> Unit,
    onRemeasure: () -> Unit,
    initiallyExpanded: Boolean = false,
) {
    val look = LocalLook.current
    var showAllChanges by rememberSaveable(initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    HudCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.AutoMirrored.Rounded.CompareArrows, null, tint = look.pulse, modifier = Modifier.size(18.dp))
                Text("BEFORE VS AFTER", color = look.dim, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
            }
            if (baseline != null) {
                Text(
                    "Baseline ${relativeTime(baseline.atMs)}",
                    color = look.dim,
                    fontSize = 11.sp,
                    fontFamily = look.face,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        if (baseline == null || comparison == null) {
            Text(
                "Record a baseline snapshot before changing settings to see real before/after differences.",
                color = look.fg,
                fontSize = 13.sp,
                fontFamily = look.face,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Tune also saves a baseline automatically the first time you tap any suggestion.",
                color = look.dim,
                fontSize = 12.sp,
                fontFamily = look.face,
            )
            Spacer(Modifier.height(10.dp))
            HudActionButton("Save before snapshot", Icons.Rounded.BookmarkAdd, onClick = onSaveBaseline)
        } else {
            val deltaColor = when {
                comparison.scoreDelta > 0 -> look.ok
                comparison.scoreDelta < 0 -> look.hazard
                else -> look.dim
            }
            val deltaSign = if (comparison.scoreDelta > 0) "+" else ""
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MetricPill("BEFORE", "${comparison.before.score}", look.dim)
                    Text("→", color = look.dim, fontSize = 16.sp, fontFamily = look.face)
                    MetricPill("NOW", "${comparison.after.score}", look.fg)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (comparison.scoreDelta != 0) {
                        Icon(
                            if (comparison.scoreDelta > 0) Icons.AutoMirrored.Rounded.TrendingUp else Icons.AutoMirrored.Rounded.TrendingDown,
                            null,
                            tint = deltaColor,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Text(
                        "$deltaSign${comparison.scoreDelta} pts",
                        color = deltaColor,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = look.face,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(comparison.summary, color = look.dim, fontSize = 12.sp, fontFamily = look.face)
            if (comparison.changes.isNotEmpty()) {
                val visible = if (showAllChanges) comparison.changes else comparison.changes.take(3)
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    visible.forEach { ch ->
                        val c = when (ch.improved) {
                            true -> look.ok
                            false -> look.hazard
                            null -> look.dim
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(ch.label, color = look.dim, fontSize = 12.sp, fontFamily = look.face, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${ch.before} → ${ch.after}",
                                color = c,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = look.face,
                                textAlign = TextAlign.End,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                        }
                    }
                }
                if (comparison.changes.size > 3) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (showAllChanges) "Show fewer changes" else "Show all ${comparison.changes.size} changes",
                        color = look.pulse,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = look.face,
                        modifier = Modifier.clickable { showAllChanges = !showAllChanges }.padding(vertical = 2.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudActionButton("Re-measure", Icons.Rounded.Refresh, onClick = onRemeasure)
                HudSecondaryButton("Reset baseline", onClick = onClearBaseline)
            }
        }
    }
}

@Composable
private fun SuggestionHudCard(
    suggestion: TuneSuggestion,
    onAction: () -> Unit,
) {
    val look = LocalLook.current
    val priorityAccent = when (suggestion.priority) {
        TunePriority.High -> look.hazard
        TunePriority.Medium -> look.pulse
        TunePriority.Low -> look.dim
    }
    HudCard(borderColor = if (suggestion.priority == TunePriority.High) look.hazard.copy(alpha = 0.4f) else look.grid) {
        Text(
            suggestion.category.label.uppercase(Locale.US),
            color = priorityAccent,
            fontSize = 10.sp,
            letterSpacing = 1.2.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = look.face,
        )
        Spacer(Modifier.height(5.dp))
        ProvenanceBadge(suggestion.provenance)
        Spacer(Modifier.height(7.dp))
        Text(suggestion.title, color = look.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
        Spacer(Modifier.height(3.dp))
        Text(suggestion.detail, color = look.dim, fontSize = 13.sp, fontFamily = look.face)
        Spacer(Modifier.height(6.dp))
        Text(
            "Evidence: ${suggestion.evidence}",
            color = look.fg.copy(alpha = 0.78f),
            fontSize = 11.sp,
            fontFamily = look.face,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
        val label = suggestion.actionLabel
        if (label != null && (suggestion.target != null || suggestion.ownAction != null)) {
            Spacer(Modifier.height(10.dp))
            val icon = if (suggestion.ownAction != null) Icons.Rounded.CleaningServices else Icons.AutoMirrored.Rounded.OpenInNew
            HudActionButton(label, icon, onClick = onAction)
        }
    }
}

@Composable
internal fun ScoreBreakdownCard(score: TuneScore) {
    val look = LocalLook.current
    HudCard {
        Text("SCORE BREAKDOWN", color = look.dim, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            score.breakdown.forEach { f ->
                val badgeColor = when {
                    !f.measured -> look.dim
                    f.deduction == 0 -> look.ok
                    f.deduction >= f.maxDeduction / 2 -> look.hazard
                    else -> look.pulse
                }
                val rightText = when {
                    !f.measured -> "N/A"
                    f.deduction == 0 -> "OK"
                    else -> "-${f.deduction}"
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(f.label, color = look.fg, fontSize = 13.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
                        Text(
                            rightText,
                            color = badgeColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = look.face,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                    Text(f.summary, color = look.dim, fontSize = 11.sp, fontFamily = look.face)
                }
            }
        }
    }
}

@Composable
private fun OwnFootprintCard(
    report: TuneReport,
    onStopSession: (String) -> Unit,
    onOpenBatteryList: () -> Unit,
) {
    val look = LocalLook.current
    val sessions = report.input.radios.activeUltimateSessions
    val bucket = report.input.selfStandbyBucket
    HudCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Sensors, null, tint = look.pulse, modifier = Modifier.size(18.dp))
            Text("ULTIMATE'S OWN FOOTPRINT", color = look.dim, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
        }
        Spacer(Modifier.height(6.dp))
        ProvenanceBadge(Provenance.OwnAppAction)
        Spacer(Modifier.height(8.dp))
        FactRow(
            "Ultimate standby bucket",
            bucket?.label ?: "Not reported",
        )
        FactRow(
            "Ultimate own cache",
            TuneEngine.formatSize(report.input.storage.ultimateCacheBytes),
        )
        FactRow(
            "Active live sensor sessions",
            if (sessions.isEmpty()) "None running" else "${sessions.size} active",
        )
        report.input.radios.identitiesBudget?.let { idBudget ->
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(look.grid))
            Spacer(Modifier.height(6.dp))
            FactRow("Identities engine", idBudget.modeLabel)
            FactRow("Identities measured cost", idBudget.summaryLine)
            Text(
                idBudget.capsSummary,
                color = look.dim,
                fontSize = 11.sp,
                fontFamily = look.face,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (sessions.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                sessions.forEach { s ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(look.hazard.copy(alpha = if (look.light) 0.08f else 0.14f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(s.module, color = look.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
                            Text(s.label, color = look.dim, fontSize = 11.sp, fontFamily = look.face)
                        }
                        HudSecondaryButton("Stop", onClick = { onStopSession(s.id) })
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Android only lets an unrooted app call getAppStandbyBucket() for itself, never for other apps.",
            color = look.dim,
            fontSize = 11.sp,
            fontFamily = look.face,
        )
        Spacer(Modifier.height(8.dp))
        HudSecondaryButton("Battery optimisation list", onClick = onOpenBatteryList)
    }
}

@Composable
private fun AppsHeaderCard(
    report: TuneReport,
    onOpenUsageAccess: () -> Unit,
    onOpenBatteryUsage: () -> Unit,
    onOpenBatteryOpt: () -> Unit,
) {
    val look = LocalLook.current
    HudCard {
        Text("USAGE ESTIMATES (24 H)", color = look.dim, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
        Spacer(Modifier.height(6.dp))
        if (!report.input.usageAccess) {
            Text("Usage access is off", color = look.fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
            Spacer(Modifier.height(4.dp))
            Text(
                "Turn on Usage Access in Android Settings so Tune can rank background service time, service wakeups and screen time. No fake numbers are shown while access is off.",
                color = look.dim,
                fontSize = 13.sp,
                fontFamily = look.face,
            )
            Spacer(Modifier.height(10.dp))
            ProvenanceBadge(Provenance.SystemSetting)
            Spacer(Modifier.height(8.dp))
            HudActionButton("Allow usage access", Icons.AutoMirrored.Rounded.OpenInNew, onClick = onOpenUsageAccess)
        } else {
            Text(
                "${report.rankedApps.size} active third-party app${if (report.rankedApps.size == 1) "" else "s"} ranked",
                color = look.fg,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = look.face,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Estimates, not measurements: an index scored from UsageStatsManager foreground time, foreground-service runtime, open count and service wakeups. Android does not give third-party apps per-app mAh or other apps' standby buckets — open Android's Battery usage screen for its own figures.",
                color = look.dim,
                fontSize = 12.sp,
                fontFamily = look.face,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudActionButton("Android battery usage", Icons.AutoMirrored.Rounded.OpenInNew, onClick = onOpenBatteryUsage)
                HudSecondaryButton("Battery list", onClick = onOpenBatteryOpt)
            }
        }
    }
}

@Composable
private fun AppDrainCard(
    app: AppDrainRank,
    onOpenAppSettings: () -> Unit,
) {
    val look = LocalLook.current
    val accent = when {
        app.score >= 55 -> look.hazard
        app.score >= TuneEngine.HEAVY_BG_APP_SCORE -> look.pulse
        else -> look.ok
    }
    HudCard(borderColor = if (app.score >= 55) look.hazard.copy(alpha = 0.42f) else look.grid) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(app.label, color = look.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(app.packageName, color = look.dim, fontSize = 11.sp, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "${app.score}/100",
                    color = accent,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = look.face,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
                Text("usage index", color = look.dim, fontSize = 10.sp, fontFamily = look.face)
            }
        }
        Spacer(Modifier.height(8.dp))
        // Transparent score bar
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(look.grid)) {
            Box(
                Modifier
                    .fillMaxWidth((app.score / 100f).coerceIn(0.03f, 1f))
                    .height(4.dp)
                    .background(accent),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(app.evidence, color = look.fg.copy(alpha = 0.88f), fontSize = 12.sp, fontFamily = look.face)
        Spacer(Modifier.height(8.dp))
        ProvenanceBadge(Provenance.SystemSetting)
        Spacer(Modifier.height(6.dp))
        Text(
            RESTRICT_WARNING,
            color = look.hazard,
            fontSize = 11.sp,
            fontFamily = look.face,
        )
        Spacer(Modifier.height(8.dp))
        HudActionButton("App battery settings", Icons.AutoMirrored.Rounded.OpenInNew, onClick = onOpenAppSettings)
    }
}

@Composable
private fun ThermalChargingCard(
    report: TuneReport,
    onOpenBatteryUsage: () -> Unit,
    onOpenBatterySaver: () -> Unit,
) {
    val look = LocalLook.current
    val th = report.input.thermal
    val isHot = (th.thermalStatus?.severity ?: 0) >= ThermalLevel.Moderate.severity || (th.batteryTempC ?: 0f) >= 40f
    val accent = when {
        isHot -> look.hazard
        th.charging == true -> look.pulse
        else -> look.ok
    }
    HudCard(borderColor = if (isHot) look.hazard.copy(alpha = 0.45f) else look.grid) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.DeviceThermostat, null, tint = accent, modifier = Modifier.size(18.dp))
                Text("THERMAL & CHARGING", color = look.dim, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
            }
            ProvenanceBadge(Provenance.Suggestion)
        }
        Spacer(Modifier.height(6.dp))
        Text(report.thermalHeadline, color = look.fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
        Spacer(Modifier.height(3.dp))
        Text(report.thermalDetail, color = look.dim, fontSize = 13.sp, fontFamily = look.face)
        Spacer(Modifier.height(10.dp))
        FactRow("Battery temperature", th.batteryTempC?.let { "${TuneEngine.formatDecimal(it)} °C" } ?: "Not reported")
        FactRow("Thermal status", th.thermalStatus?.label ?: "Not reported")
        FactRow(
            "Thermal headroom",
            th.thermalHeadroom?.let { "${(it * 100f).roundToInt()}% of throttle limit" } ?: "Not reported",
        )
        FactRow(
            "Charge state",
            listOfNotNull(
                th.batteryPercent?.let { "$it%" },
                th.plugged?.label,
                th.estimatedWatts?.let { "~${TuneEngine.formatDecimal(it)} W" },
            ).joinToString(" · ").ifBlank { "Not reported" },
        )
        FactRow("Battery health", th.batteryHealth ?: "Not reported")
        FactRow("Cycle count", th.batteryCycles?.let { "$it cycles" } ?: "Not reported")
        FactRow("Battery Saver", when (th.powerSaveMode) { true -> "On"; false -> "Off"; null -> "Not reported" })
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudActionButton("Battery saver", Icons.Rounded.BatteryChargingFull, onClick = onOpenBatterySaver)
            HudSecondaryButton("Battery usage", onClick = onOpenBatteryUsage)
        }
    }
}

@Composable
private fun DisplayCoachingCard(
    display: DisplayFacts,
    onOpenDisplay: () -> Unit,
    onOpenDeveloper: () -> Unit,
) {
    val look = LocalLook.current
    HudCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.DisplaySettings, null, tint = look.pulse, modifier = Modifier.size(18.dp))
            Text("DISPLAY & ANIMATION", color = look.dim, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
        }
        Spacer(Modifier.height(6.dp))
        ProvenanceBadge(Provenance.SystemSetting)
        Spacer(Modifier.height(8.dp))
        FactRow(
            "Refresh rate",
            display.refreshRateHz?.let { hz ->
                val modes = display.supportedRefreshRatesHz.map { "${it.roundToInt()} Hz" }.distinct()
                if (modes.size > 1) "${hz.roundToInt()} Hz (${modes.joinToString(", ")})" else "${hz.roundToInt()} Hz"
            } ?: "Not reported",
        )
        FactRow("Screen timeout", display.screenTimeoutMs?.let { TuneEngine.formatDuration(it) } ?: "Not reported")
        FactRow(
            "Brightness",
            display.brightnessPercent?.let { pct ->
                val mode = when (display.adaptiveBrightness) {
                    true -> "Adaptive on"
                    false -> "Manual"
                    null -> "Mode unknown"
                }
                "$pct% · $mode"
            } ?: "Not reported",
        )
        FactRow("Animator scales", TuneEngine.animatorSummary(display))
        FactRow(
            "Developer options",
            when (display.developerOptionsEnabled) {
                true -> "Enabled"
                false -> "Off"
                null -> "Not reported"
            },
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Tune never writes global animation scales. Tap Developer options to review or adjust Window, Transition and Animator scales yourself.",
            color = look.dim,
            fontSize = 11.sp,
            fontFamily = look.face,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudActionButton("Display settings", Icons.AutoMirrored.Rounded.OpenInNew, onClick = onOpenDisplay)
            HudSecondaryButton("Developer options", onClick = onOpenDeveloper)
        }
    }
}

@Composable
private fun RadiosCard(
    radios: RadioAndFootprint,
    onOpenWireless: () -> Unit,
    onOpenLocation: () -> Unit,
    onOpenAdaptive: () -> Unit,
) {
    val look = LocalLook.current
    fun stateText(v: Boolean?) = when (v) { true -> "On"; false -> "Off"; null -> "Not reported" }
    HudCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("RADIOS", color = look.dim, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
            ProvenanceBadge(Provenance.SystemSetting)
        }
        Spacer(Modifier.height(8.dp))
        FactRow("Wi-Fi", stateText(radios.wifiOn))
        FactRow("Bluetooth", stateText(radios.bluetoothOn))
        FactRow("Location", stateText(radios.locationOn))
        FactRow("Airplane mode", stateText(radios.airplaneModeOn))
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudSecondaryButton("Network", onClick = onOpenWireless)
            HudSecondaryButton("Location", onClick = onOpenLocation)
            HudSecondaryButton("Adaptive battery", onClick = onOpenAdaptive)
        }
    }
}

@Composable
private fun StorageSummaryCard(
    storage: StorageFacts,
    onClearOwnCache: () -> Unit,
    onOpenStorageManager: () -> Unit,
) {
    val look = LocalLook.current
    val freePct = storage.freePercent
    val usedFraction = if (storage.totalBytes > 0L) {
        ((storage.totalBytes - storage.freeBytes).toFloat() / storage.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val barColor = if (freePct != null && freePct < 15) look.hazard else look.pulse

    HudCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Storage, null, tint = barColor, modifier = Modifier.size(18.dp))
                Text("STORAGE & ULTIMATE CACHE", color = look.dim, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
            }
            if (freePct != null) {
                Text(
                    "$freePct% free",
                    color = barColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = look.face,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        if (storage.totalBytes > 0L) {
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(look.grid)) {
                Box(Modifier.fillMaxWidth(usedFraction).height(6.dp).background(barColor))
            }
            Spacer(Modifier.height(6.dp))
            FactRow("Internal storage", "${TuneEngine.formatSize(storage.freeBytes)} free of ${TuneEngine.formatSize(storage.totalBytes)}")
        } else {
            FactRow("Internal storage", "Not reported")
        }
        FactRow("Ultimate cache", TuneEngine.formatSize(storage.ultimateCacheBytes))
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            ProvenanceBadge(Provenance.OwnAppAction)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudActionButton("Clear Ultimate cache", Icons.Rounded.CleaningServices, onClick = onClearOwnCache)
            HudSecondaryButton("Android storage", onClick = onOpenStorageManager)
        }
    }
}

@Composable
private fun AppCacheCard(
    entry: AppCacheEntry,
    onOpenAppInfo: () -> Unit,
) {
    val look = LocalLook.current
    val large = entry.cacheBytes >= TuneEngine.LARGE_APP_CACHE_BYTES
    HudCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(entry.label, color = look.fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "Cache ${TuneEngine.formatSize(entry.cacheBytes)} · Data ${TuneEngine.formatSize(entry.dataBytes)} · Total ${TuneEngine.formatSize(entry.totalBytes)}",
                    color = look.dim,
                    fontSize = 11.sp,
                    fontFamily = look.face,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
            Spacer(Modifier.width(8.dp))
            HudTag(TuneEngine.formatSize(entry.cacheBytes), if (large) look.pulse else look.dim)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            ProvenanceBadge(Provenance.SystemSetting)
            HudSecondaryButton("App info", onClick = onOpenAppInfo)
        }
    }
}

@Composable
private fun HonestyFooterCard() {
    val look = LocalLook.current
    HudCard {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Info, null, tint = look.dim, modifier = Modifier.size(16.dp).padding(top = 2.dp))
            Text(
                "Unrooted coach: Tune never changes CPU governors, never kills or disables apps silently, never uses accessibility tricks to tap Settings, and never fabricates missing battery numbers. Every system change happens in Android Settings when you confirm it.",
                color = look.dim,
                fontSize = 11.sp,
                fontFamily = look.face,
            )
        }
    }
}

@Composable
internal fun cardSurface(look: LookTokens): Color =
    if (look.light) look.fg.copy(alpha = 0.04f) else look.sheet.copy(alpha = 0.86f)

@Composable
internal fun HudCard(
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
    content: @Composable () -> Unit,
) {
    val look = LocalLook.current
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(cardSurface(look))
            .border(BorderStroke(1.dp, borderColor ?: look.grid), shape)
            .padding(14.dp),
    ) {
        content()
    }
}

@Composable
internal fun SectionHeader(title: String, trailing: String) {
    val look = LocalLook.current
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = look.dim, fontSize = 11.sp, letterSpacing = 1.4.sp, fontFamily = look.face)
        Text(trailing, color = look.dim, fontSize = 11.sp, fontFamily = look.face, style = TextStyle(fontFeatureSettings = "tnum"))
    }
}

@Composable
internal fun ProvenanceBadge(provenance: Provenance) {
    val look = LocalLook.current
    val accent = when (provenance) {
        Provenance.Suggestion -> look.dim
        Provenance.SystemSetting -> look.pulse
        Provenance.OwnAppAction -> look.ok
    }
    HudTag(provenance.badge, accent)
}

@Composable
internal fun HudTag(label: String, accent: Color) {
    val look = LocalLook.current
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .clip(shape)
            .background(accent.copy(alpha = if (look.light) 0.12f else 0.16f))
            .border(1.dp, accent.copy(alpha = 0.35f), shape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.size(5.dp).clip(CircleShape).background(accent))
        Text(
            label,
            color = if (look.light) look.fg else accent,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = look.face,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MetricPill(label: String, value: String, valueColor: Color) {
    val look = LocalLook.current
    Column {
        Text(label, color = look.dim, fontSize = 10.sp, letterSpacing = 1.sp, fontFamily = look.face)
        Text(
            value,
            color = valueColor,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = look.face,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
    }
}

@Composable
internal fun FactRow(label: String, value: String) {
    val look = LocalLook.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(label, color = look.dim, fontSize = 12.sp, fontFamily = look.face, modifier = Modifier.weight(0.95f))
        Spacer(Modifier.width(10.dp))
        Text(
            value,
            color = look.fg,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = look.face,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.25f),
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
    }
}

@Composable
internal fun HudActionButton(label: String, icon: ImageVector, onClick: () -> Unit) {
    val look = LocalLook.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .clip(shape)
            .background(look.pulse.copy(alpha = if (look.light) 0.16f else 0.22f))
            .border(1.dp, look.pulse.copy(alpha = 0.65f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, tint = if (look.light) look.fg else look.pulse, modifier = Modifier.size(15.dp))
        Text(
            label,
            color = look.fg,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = look.face,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun HudSecondaryButton(label: String, onClick: () -> Unit) {
    val look = LocalLook.current
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .clip(shape)
            .background(cardSurface(look))
            .border(1.dp, look.grid, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            label,
            color = look.fg,
            fontSize = 12.sp,
            fontFamily = look.face,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

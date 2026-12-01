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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bedtime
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
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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
import java.util.TimeZone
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
    val look = LocalLook.current.let { if (it == LookTokens.Default) LookTokens.Pulse else it }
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
            onSelectTimelineRange = { manager.selectTimelineRange(it) },
            onActOnFixNow = { manager.actOnFixNow(it) },
            onMarkFixReviewed = { manager.markFixReviewed(it) },
            onDismissFix = { manager.dismissFix(it) },
            onResetDismissedFixes = { manager.resetDismissedFixes() },
            onExit = onExit,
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
    onSelectTimelineRange: (TimelineRange) -> Unit = {},
    onActOnFixNow: (FixNowItem) -> Unit = {},
    onMarkFixReviewed: (String) -> Unit = {},
    onDismissFix: (String) -> Unit = {},
    onResetDismissedFixes: () -> Unit = {},
    showShellActions: Boolean = true,
) {
    val look = LocalLook.current
    val motion = motionOn()
    val lightTick = rememberLightTick()
    val frameMs by rememberHudFrameClock(active = state.report != null, motion = motion)
    val bgColors = if (look.light) Backdrop.Paper.colors else Backdrop.Pulse.colors

    Scaffold(
        containerColor = Color.Transparent,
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
        modifier = Modifier.background(Brush.verticalGradient(bgColors)),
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
                            item("timeline") {
                                val timeline = if (state.timelineRange == TimelineRange.Last7d) {
                                    report.timeline7d
                                } else {
                                    report.timeline24h
                                }
                                BatteryTimelineCard(
                                    timeline = timeline,
                                    selectedRange = state.timelineRange,
                                    timeZone = TimeZone.getTimeZone(report.input.timeZoneId),
                                    onSelectRange = { lightTick(); onSelectTimelineRange(it) },
                                    onOpenBatteryUsage = { lightTick(); onOpenTarget(TuneTarget.BatteryUsage) },
                                )
                            }
                            item("drain-breakdown") {
                                DrainBreakdownCard(
                                    breakdown = report.drainBreakdown,
                                    usageAccess = report.input.usageAccess,
                                    onOpenUsageAccess = { lightTick(); onOpenTarget(TuneTarget.UsageAccess) },
                                )
                            }
                            item("fix-now-header") {
                                val suggestedCount = report.fixNow.count { it.status == FixStatus.Suggested }
                                val verifiedCount = report.fixNow.count { it.status == FixStatus.Verified }
                                val trailing = buildList {
                                    if (suggestedCount > 0) add("$suggestedCount to review")
                                    if (verifiedCount > 0) add("$verifiedCount verified")
                                }.joinToString(" · ").ifEmpty { "${report.fixNow.size} items" }
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("FIX NOW", color = look.dim, fontSize = 11.sp, letterSpacing = 1.4.sp, fontFamily = look.face)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(trailing, color = look.dim, fontSize = 11.sp, fontFamily = look.face, style = TextStyle(fontFeatureSettings = "tnum"))
                                        if (state.hasDismissedFixes) {
                                            Text(
                                                "Restore",
                                                color = look.pulse,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium,
                                                fontFamily = look.face,
                                                modifier = Modifier.clickable { lightTick(); onResetDismissedFixes() },
                                            )
                                        }
                                    }
                                }
                            }
                            if (report.fixNow.isEmpty()) {
                                item("fix-now-empty") {
                                    HudCard {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Icon(Icons.Rounded.CheckCircle, null, tint = look.ok, modifier = Modifier.size(22.dp))
                                            Column {
                                                Text("Nothing urgent in Fix Now", color = look.fg, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
                                                Text(
                                                    "Measured settings look calm. Re-measure after more unplugged history to verify endurance.",
                                                    color = look.dim,
                                                    fontSize = 12.sp,
                                                    fontFamily = look.face,
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                items(report.fixNow, key = { "fix-${it.id}" }) { item ->
                                    FixNowItemCard(
                                        item = item,
                                        onAct = { lightTick(); onActOnFixNow(item) },
                                        onMarkReviewed = { lightTick(); onMarkFixReviewed(item.id) },
                                        onDismiss = { lightTick(); onDismissFix(item.id) },
                                    )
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
                            item("breakdown") { ScoreBreakdownCard(report.score) }
                            item("charging-habits") {
                                ChargingHabitsCard(
                                    habits = report.chargingHabits,
                                    onOpenProtection = { lightTick(); onOpenTarget(TuneTarget.BatteryProtection) },
                                    onMarkReviewed = { lightTick(); onMarkFixReviewed(TuneFixNow.ID_BATTERY_PROTECTION) },
                                )
                            }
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
                            item("display-habits-card") {
                                ChargingHabitsCard(
                                    habits = report.chargingHabits,
                                    onOpenProtection = { lightTick(); onOpenTarget(TuneTarget.BatteryProtection) },
                                    onMarkReviewed = { lightTick(); onMarkFixReviewed(TuneFixNow.ID_BATTERY_PROTECTION) },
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
    val drainLabel = report.drainEstimate?.let { d ->
        val dur = TuneEngine.formatDuration(d.windowMinutes * 60_000L)
        if (d.resolutionLimited) "Observed endurance: 0.0%/hr ($dur, resolution-limited)"
        else "Observed endurance: ${TuneEngine.formatDecimal(d.pctPerHour)}%/hr · $dur"
    } ?: "Observed endurance: collecting unplugged history"

    val conditionLabel = listOfNotNull(
        report.input.thermal.batteryHealth?.let { "Condition: $it" },
        report.input.thermal.batteryCycles?.let { "$it cycles" },
    ).joinToString(" · ").ifEmpty { "Condition: Unavailable" }

    val talkBack = "Battery Settings Score ${score.total} out of 100. ${score.verdict}. Based on ${score.measuredCount} of ${score.totalFactors} measurable inputs. $drainLabel. $conditionLabel."

    HudCard(
        borderColor = accent.copy(alpha = 0.42f),
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = talkBack },
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 9.dp.toPx()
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
                        style = Stroke(stroke + 5.dp.toPx(), cap = StrokeCap.Round),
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
                        fontSize = 30.sp,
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
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("BATTERY SETTINGS SCORE", color = look.dim, fontSize = 10.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
                Text(score.verdict, color = look.fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
                Text(
                    drainLabel,
                    color = if (report.drainEstimate != null) look.pulse else look.dim,
                    fontSize = 11.sp,
                    fontFamily = look.face,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
                Text(
                    "$conditionLabel · ${report.input.thermal.batteryPercent?.let { "$it%" } ?: "Unavailable"}",
                    color = look.dim,
                    fontSize = 11.sp,
                    fontFamily = look.face,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BatteryTimelineCard(
    timeline: BatteryTimeline,
    selectedRange: TimelineRange,
    timeZone: TimeZone = TimeZone.getDefault(),
    onSelectRange: (TimelineRange) -> Unit,
    onOpenBatteryUsage: () -> Unit,
) {
    val look = LocalLook.current
    val coveragePct = (timeline.observedCoverageFraction * 100f).roundToInt().coerceIn(0, 100)
    HudCard {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ShowChart, null, tint = look.pulse, modifier = Modifier.size(16.dp))
                Text(
                    "BATTERY TIMELINE (${selectedRange.label.uppercase(Locale.US)})",
                    color = look.dim,
                    fontSize = 11.sp,
                    letterSpacing = 1.2.sp,
                    fontFamily = look.face,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TimelineRange.entries.forEach { r ->
                    val active = r == selectedRange
                    val pillShape = RoundedCornerShape(50)
                    Box(
                        Modifier
                            .clip(pillShape)
                            .background(if (active) look.pulse.copy(alpha = if (look.light) 0.16f else 0.22f) else cardSurface(look))
                            .border(1.dp, if (active) look.pulse else look.grid, pillShape)
                            .clickable { onSelectRange(r) }
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            r.label,
                            color = if (active) look.fg else look.dim,
                            fontSize = 10.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            fontFamily = look.face,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        ProvenanceBadge(Provenance.OwnAppAction)
        Spacer(Modifier.height(8.dp))

        if (!timeline.hasChartableHistory) {
            Text(
                "Tune needs some charge or discharge history",
                color = look.fg,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = look.face,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Come back after a real session — no points are invented. Samples record opportunistically on launcher resume (≤1/5 min), charger plug/unplug, or Tune refresh, with no always-on service.",
                color = look.dim,
                fontSize = 12.sp,
                fontFamily = look.face,
            )
            Spacer(Modifier.height(10.dp))
            HudSecondaryButton("Android battery usage", onClick = onOpenBatteryUsage)
        } else {
            // Static Canvas chart (reduced-motion safe: zero looping timeline animation).
            val startLabel = TuneTimeline.formatAxisLabel(timeline.windowStartMs, selectedRange, timeZone)
            val midLabel = TuneTimeline.formatAxisLabel(
                timeline.windowStartMs + (timeline.windowEndMs - timeline.windowStartMs) / 2L,
                selectedRange,
                timeZone,
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier.height(112.dp).width(30.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End,
                ) {
                    Text("100%", color = look.dim, fontSize = 9.sp, fontFamily = look.face, style = TextStyle(fontFeatureSettings = "tnum"))
                    Text("50%", color = look.dim, fontSize = 9.sp, fontFamily = look.face, style = TextStyle(fontFeatureSettings = "tnum"))
                    Text("0%", color = look.dim, fontSize = 9.sp, fontFamily = look.face, style = TextStyle(fontFeatureSettings = "tnum"))
                }
                Spacer(Modifier.width(6.dp))
                Canvas(
                    Modifier
                        .weight(1f)
                        .height(112.dp)
                        .semantics {
                            contentDescription = "Battery timeline over ${selectedRange.label} with ${timeline.sampleCount} recorded samples, ${timeline.chargingBands.size} charging periods, and ${timeline.gaps.size} unmeasured gaps."
                        },
                ) {
                    val padY = 6.dp.toPx()
                    val plotH = (size.height - padY * 2f).coerceAtLeast(1f)
                    val plotW = size.width.coerceAtLeast(1f)
                    fun yOf(pct: Int): Float = padY + plotH * (1f - (pct.coerceIn(0, 100) / 100f))

                    // Horizontal 0%, 50%, 100% grid hairlines.
                    listOf(0, 50, 100).forEach { pct ->
                        val y = yOf(pct)
                        drawLine(look.grid, Offset(0f, y), Offset(plotW, y), strokeWidth = 1.dp.toPx())
                    }

                    // Honest unmeasured gaps (Doze, killed process, reboot): visible tinted band, never interpolated.
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                    timeline.gaps.forEach { gap ->
                        val x0 = gap.startX * plotW
                        val x1 = gap.endX * plotW
                        val w = (x1 - x0).coerceAtLeast(2f)
                        drawRect(
                            color = look.dim.copy(alpha = if (look.light) 0.08f else 0.11f),
                            topLeft = Offset(x0, padY),
                            size = Size(w, plotH),
                        )
                        if (gap.reason == GapReason.Reboot) {
                            drawLine(
                                color = look.hazard.copy(alpha = 0.65f),
                                start = Offset(x0, padY),
                                end = Offset(x0, padY + plotH),
                                strokeWidth = 1.2.dp.toPx(),
                                pathEffect = dashEffect,
                            )
                        }
                    }

                    // Charging bands.
                    timeline.chargingBands.forEach { band ->
                        val x0 = band.startX * plotW
                        val x1 = band.endX * plotW
                        val w = (x1 - x0).coerceAtLeast(3f)
                        drawRect(
                            color = look.ok.copy(alpha = if (look.light) 0.16f else 0.18f),
                            topLeft = Offset(x0, padY),
                            size = Size(w, plotH),
                        )
                        drawLine(
                            color = look.ok.copy(alpha = 0.85f),
                            start = Offset(x0, padY),
                            end = Offset(x0 + w, padY),
                            strokeWidth = 2.dp.toPx(),
                        )
                    }

                    // Observed battery curve segments (strictly discontinuous across gaps & reboots).
                    val lineStroke = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    timeline.segments.forEach { seg ->
                        val color = if (seg.charging) look.ok else look.pulse
                        if (seg.points.size >= 2) {
                            val path = Path().apply {
                                seg.points.forEachIndexed { idx, pt ->
                                    val x = pt.xFraction * plotW
                                    val y = yOf(pt.levelPercent)
                                    if (idx == 0) moveTo(x, y) else lineTo(x, y)
                                }
                            }
                            drawPath(path, color = color, style = lineStroke)
                        }
                        seg.points.forEach { pt ->
                            val x = pt.xFraction * plotW
                            val y = yOf(pt.levelPercent)
                            val r = if (seg.points.size == 1) 3.2.dp.toPx() else 2.2.dp.toPx()
                            drawCircle(color = color, radius = r, center = Offset(x, y))
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                Modifier.fillMaxWidth().padding(start = 36.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(startLabel, color = look.dim, fontSize = 10.sp, fontFamily = look.face, style = TextStyle(fontFeatureSettings = "tnum"))
                Text(midLabel, color = look.dim, fontSize = 10.sp, fontFamily = look.face, style = TextStyle(fontFeatureSettings = "tnum"))
                Text("Now", color = look.dim, fontSize = 10.sp, fontFamily = look.face, style = TextStyle(fontFeatureSettings = "tnum"))
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TimelineLegendDot(look.pulse, "Discharging")
                TimelineLegendDot(look.ok, "Charging")
                TimelineLegendDot(look.dim.copy(alpha = 0.5f), "Gap (no data)")
            }
            Spacer(Modifier.height(6.dp))
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "${timeline.sampleCount} samples · $coveragePct% coverage",
                    color = look.dim,
                    fontSize = 11.sp,
                    fontFamily = look.face,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
                HudSecondaryButton("Android battery usage", onClick = onOpenBatteryUsage)
            }
        }
    }
}

@Composable
private fun TimelineLegendDot(color: Color, label: String) {
    val look = LocalLook.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Text(label, color = look.dim, fontSize = 10.sp, fontFamily = look.face)
    }
}

@Composable
internal fun DrainBreakdownCard(
    breakdown: DrainBreakdown,
    usageAccess: Boolean,
    onOpenUsageAccess: () -> Unit,
) {
    val look = LocalLook.current
    val coverageAccent = when (breakdown.coverage) {
        DataCoverage.Good -> look.ok
        DataCoverage.Partial -> look.pulse
        DataCoverage.Insufficient -> look.dim
    }
    fun formatEst(est: DrainEstimate?): String = when {
        est == null -> "Unavailable"
        est.resolutionLimited -> "0.0%/hr (${TuneEngine.formatDuration(est.windowMinutes * 60_000L)}, <1% drop)"
        else -> "${TuneEngine.formatDecimal(est.pctPerHour)}%/hr (${TuneEngine.formatDuration(est.windowMinutes * 60_000L)})"
    }
    val overnightText = when (val ov = breakdown.overnight) {
        is OvernightResult.Measured -> {
            val dur = TuneEngine.formatDuration(ov.durationMs)
            if (ov.resolutionLimited) {
                "Lost ${ov.dropPct}% over $dur (resolution-limited)"
            } else {
                "Lost ${ov.dropPct}% (${ov.startPct}%→${ov.endPct}% · ${TuneEngine.formatDecimal(ov.pctPerHour)}%/hr)"
            }
        }
        is OvernightResult.ChargedOvernight -> "Plugged in overnight"
        is OvernightResult.Unavailable -> "Unavailable"
    }

    HudCard {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Bedtime, null, tint = look.pulse, modifier = Modifier.size(16.dp))
                Text("USE · IDLE · OVERNIGHT", color = look.dim, fontSize = 11.sp, letterSpacing = 1.2.sp, fontFamily = look.face)
            }
            HudTag(breakdown.coverage.label, coverageAccent)
        }
        Spacer(Modifier.height(6.dp))
        ProvenanceBadge(if (usageAccess) Provenance.OwnAppAction else Provenance.SystemSetting)
        Spacer(Modifier.height(8.dp))
        FactRow("Screen-on drain", formatEst(breakdown.screenOn))
        FactRow("Screen-off (idle)", formatEst(breakdown.screenOff))
        FactRow("Overnight loss", overnightText)
        if (breakdown.overnight is OvernightResult.Unavailable) {
            Spacer(Modifier.height(4.dp))
            Text(breakdown.overnight.reason, color = look.dim, fontSize = 11.sp, fontFamily = look.face)
        }
        Spacer(Modifier.height(4.dp))
        Text(breakdown.note, color = look.dim, fontSize = 11.sp, fontFamily = look.face)
        if (!usageAccess) {
            Spacer(Modifier.height(8.dp))
            HudActionButton("Allow usage access", Icons.AutoMirrored.Rounded.OpenInNew, onClick = onOpenUsageAccess)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FixNowItemCard(
    item: FixNowItem,
    onAct: () -> Unit,
    onMarkReviewed: () -> Unit,
    onDismiss: () -> Unit,
) {
    val look = LocalLook.current
    val statusAccent = when (item.status) {
        FixStatus.Verified -> look.ok
        FixStatus.Reviewed -> look.dim
        FixStatus.Suggested -> if (item.priority == TunePriority.High) look.hazard else look.pulse
    }
    HudCard(
        borderColor = when (item.status) {
            FixStatus.Verified -> look.ok.copy(alpha = 0.45f)
            FixStatus.Suggested -> if (item.priority == TunePriority.High) look.hazard.copy(alpha = 0.4f) else look.grid
            FixStatus.Reviewed -> look.grid
        },
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            FlowRow(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                HudTag(item.status.badge, statusAccent)
                ProvenanceBadge(item.provenance)
            }
            Spacer(Modifier.width(6.dp))
            IconButton(onClick = onDismiss, modifier = Modifier.size(26.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Dismiss ${item.title}", tint = look.dim, modifier = Modifier.size(15.dp))
            }
        }
        Spacer(Modifier.height(7.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (item.status == FixStatus.Verified) {
                Icon(Icons.Rounded.Verified, null, tint = look.ok, modifier = Modifier.size(16.dp))
            }
            Text(item.title, color = look.fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
        }
        Spacer(Modifier.height(3.dp))
        Text(item.detail, color = look.dim, fontSize = 12.sp, fontFamily = look.face)
        Spacer(Modifier.height(5.dp))
        Text(
            "Evidence: ${item.evidence}",
            color = look.fg.copy(alpha = 0.78f),
            fontSize = 11.sp,
            fontFamily = look.face,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
        item.tradeOffNote?.let { note ->
            Spacer(Modifier.height(4.dp))
            Text(note, color = look.dim, fontSize = 11.sp, fontFamily = look.face)
        }
        val label = item.actionLabel
        if ((label != null && (item.target != null || item.ownAction != null)) || item.canMarkReviewed) {
            Spacer(Modifier.height(9.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (label != null && (item.target != null || item.ownAction != null)) {
                    val icon = if (item.ownAction != null) Icons.Rounded.CleaningServices else Icons.AutoMirrored.Rounded.OpenInNew
                    HudActionButton(label, icon, onClick = onAct)
                }
                if (item.canMarkReviewed) {
                    HudSecondaryButton("Mark reviewed", onClick = onMarkReviewed)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChargingHabitsCard(
    habits: ChargingHabitsSummary,
    onOpenProtection: () -> Unit,
    onMarkReviewed: () -> Unit,
) {
    val look = LocalLook.current
    HudCard {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.BatteryChargingFull, null, tint = look.ok, modifier = Modifier.size(16.dp))
                Text("CHARGING HABITS · LIFETIME HEALTH (7 D)", color = look.dim, fontSize = 10.sp, letterSpacing = 1.1.sp, fontFamily = look.face)
            }
        }
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ProvenanceBadge(Provenance.SystemSetting)
            if (habits.batteryProtectionReviewed) {
                HudTag(FixStatus.Reviewed.badge, look.dim)
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(habits.headline, color = look.fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
        Spacer(Modifier.height(3.dp))
        Text(habits.detail, color = look.dim, fontSize = 12.sp, fontFamily = look.face)
        if (habits.sessionCount7d > 0) {
            Spacer(Modifier.height(6.dp))
            FactRow("Sessions observed (7 d)", "${habits.sessionCount7d}")
            FactRow("Overnight ~100%", "${habits.overnightFullCount7d}")
            FactRow("Long sits near full", "${habits.longSitAtFullCount7d}")
            FactRow("Avg plug-in level", habits.averagePlugInPct?.let { "$it%" } ?: "Unavailable")
        }
        Spacer(Modifier.height(6.dp))
        Text(habits.longevityNote, color = look.fg.copy(alpha = 0.82f), fontSize = 11.sp, fontFamily = look.face)
        Spacer(Modifier.height(9.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            HudActionButton("Battery settings", Icons.AutoMirrored.Rounded.OpenInNew, onClick = onOpenProtection)
            if (!habits.batteryProtectionReviewed) {
                HudSecondaryButton("Mark reviewed", onClick = onMarkReviewed)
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
internal fun ScoreBreakdownCard(score: TuneScore) {
    val look = LocalLook.current
    HudCard {
        Text("SETTINGS SCORE BREAKDOWN", color = look.dim, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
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
            bucket?.label ?: "Unavailable",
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
        Text("MOST-USED APPS — REVIEW BATTERY USAGE (24 H)", color = look.dim, fontSize = 10.sp, letterSpacing = 1.2.sp, fontFamily = look.face)
        Spacer(Modifier.height(6.dp))
        if (!report.input.usageAccess) {
            Text("Usage access is off", color = look.fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
            Spacer(Modifier.height(4.dp))
            Text(
                "Turn on Usage Access in Android Settings so Tune can show usage estimates from background service time, wakeups and screen time. No fake numbers are shown while access is off.",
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
                "${report.rankedApps.size} active third-party app${if (report.rankedApps.size == 1) "" else "s"} — usage estimates",
                color = look.fg,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = look.face,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "0–100 usage estimates from UsageStatsManager screen time, background services and wakeups — not per-app mAh. Open Android's Battery usage screen for exact power use. Warning: restricting background apps can delay messaging, alarms, wearables, or VPNs.",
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
                Text("usage estimate", color = look.dim, fontSize = 10.sp, fontFamily = look.face)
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
        Spacer(Modifier.height(8.dp))
        HudActionButton("Review background battery", Icons.AutoMirrored.Rounded.OpenInNew, onClick = onOpenAppSettings)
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
        FactRow("Battery temperature", th.batteryTempC?.let { "${TuneEngine.formatDecimal(it)} °C" } ?: "Unavailable")
        FactRow("Thermal status", th.thermalStatus?.label ?: "Unavailable")
        FactRow(
            "Thermal headroom",
            th.thermalHeadroom?.let { "${(it * 100f).roundToInt()}% of throttle limit" } ?: "Unavailable",
        )
        FactRow(
            "Charge state",
            listOfNotNull(
                th.batteryPercent?.let { "$it%" },
                th.plugged?.label,
            ).joinToString(" · ").ifBlank { "Unavailable" },
        )
        FactRow(
            "Live power (instantaneous)",
            th.estimatedWatts?.let { "~${TuneEngine.formatDecimal(it)} W live reading" } ?: "Unavailable",
        )
        FactRow(
            "Charge counter",
            th.chargeCounterUah?.let { "${it / 1_000L} mAh" } ?: "Unavailable",
        )
        FactRow(
            "Battery condition (Android)",
            th.batteryHealth?.let { "$it (not retained capacity)" } ?: "Unavailable",
        )
        FactRow("Cycle count", th.batteryCycles?.let { "$it cycles" } ?: "Unavailable")
        FactRow("Battery Saver", when (th.powerSaveMode) { true -> "On"; false -> "Off"; null -> "Unavailable" })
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
            } ?: "Unavailable",
        )
        FactRow("Screen timeout", display.screenTimeoutMs?.let { TuneEngine.formatDuration(it) } ?: "Unavailable")
        FactRow(
            "Brightness",
            display.brightnessPercent?.let { pct ->
                val mode = when (display.adaptiveBrightness) {
                    true -> "Adaptive on"
                    false -> "Manual"
                    null -> "Mode unknown"
                }
                "$pct% · $mode"
            } ?: "Unavailable",
        )
        FactRow("Animator scales", TuneEngine.animatorSummary(display))
        FactRow(
            "Developer options",
            when (display.developerOptionsEnabled) {
                true -> "Enabled"
                false -> "Off"
                null -> "Unavailable"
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
    fun stateText(v: Boolean?) = when (v) { true -> "On"; false -> "Off"; null -> "Unavailable" }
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
            FactRow("Internal storage", "Unavailable")
        }
        FactRow("Ultimate cache", TuneEngine.formatSize(storage.ultimateCacheBytes))
        Spacer(Modifier.height(4.dp))
        Text(
            "Clearing cache frees storage space — it is not a battery win.",
            color = look.dim,
            fontSize = 11.sp,
            fontFamily = look.face,
        )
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
                "Unrooted coach: Tune never changes CPU governors, never kills or disables apps silently, never reads or writes OEM charge-protection keys, never uses accessibility tricks to tap Settings, and never fabricates missing battery numbers or curves. Gaps in history stay visible.",
                color = look.dim,
                fontSize = 11.sp,
                fontFamily = look.face,
            )
        }
    }
}

@Composable
private fun cardSurface(look: LookTokens): Color =
    if (look.light) look.fg.copy(alpha = 0.04f) else look.sheet.copy(alpha = 0.86f)

@Composable
private fun HudCard(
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
private fun SectionHeader(title: String, trailing: String) {
    val look = LocalLook.current
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = look.dim, fontSize = 11.sp, letterSpacing = 1.4.sp, fontFamily = look.face)
        Text(trailing, color = look.dim, fontSize = 11.sp, fontFamily = look.face, style = TextStyle(fontFeatureSettings = "tnum"))
    }
}

@Composable
private fun ProvenanceBadge(provenance: Provenance) {
    val look = LocalLook.current
    val accent = when (provenance) {
        Provenance.Suggestion -> look.dim
        Provenance.SystemSetting -> look.pulse
        Provenance.OwnAppAction -> look.ok
    }
    HudTag(provenance.badge, accent)
}

@Composable
private fun HudTag(label: String, accent: Color) {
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
private fun FactRow(label: String, value: String) {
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
private fun HudActionButton(label: String, icon: ImageVector, onClick: () -> Unit) {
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
private fun HudSecondaryButton(label: String, onClick: () -> Unit) {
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

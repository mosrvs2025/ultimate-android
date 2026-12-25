package app.ultimate.identities

import app.ultimate.core.orSay
import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import app.ultimate.UltimateApp
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import app.ultimate.core.alive.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import app.ultimate.core.alive.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.core.HudMotion
import app.ultimate.core.PulseTempo
import app.ultimate.core.ShellActions
import app.ultimate.core.ToolBackButton
import app.ultimate.core.motionOn
import app.ultimate.core.rememberHudFrameClock
import app.ultimate.core.rememberLightTick
import app.ultimate.launcher.Backdrop
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens
import java.util.Locale
import kotlin.math.roundToInt

enum class IdentitiesTab(val label: String) {
    Overview("Now"),
    Scan("Scan"),
    Places("My places"),
    Signals("How it knows"),
    Privacy("Privacy"),
}

@Composable
fun IdentitiesScreen(manager: IdentityManager, onExit: () -> Unit) {
    BackHandler(onBack = onExit)
    val state by manager.state.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    var tab by rememberSaveable { mutableStateOf(IdentitiesTab.Overview) }
    var showOptInRationale by rememberSaveable { mutableStateOf(false) }

    val requestOptionalPerms = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        manager.setEnabled(true)
        manager.refreshNow()
    }
    val requestMicPerm = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        manager.setMicBandsEnabled(granted)
        if (granted) manager.refreshNow()
    }
    val requestCoarseLocPerm = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        manager.setCoarseGpsEnabled(granted)
        if (granted) manager.refreshNow()
    }

    val scan by manager.scan.collectAsStateWithLifecycle()
    var asked by rememberSaveable { mutableStateOf(false) }
    val scanPerms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { asked = true; manager.scanNow() }
    val startScan = { val need = manager.scanner.needed(); if (need.isEmpty() || asked) manager.scanNow() else scanPerms.launch(need.toTypedArray()) }
    androidx.compose.runtime.DisposableEffect(tab) { onDispose { if (tab == IdentitiesTab.Scan) manager.stopScan() } }
    val context = LocalContext.current; val app = remember { context.applicationContext as? UltimateApp }
    val rules = app?.rules?.rules?.collectAsStateWithLifecycle()?.value.orEmpty(); val here = state.decision.identity
    // Pulse is the default HUD surface for Identities when no outer look overrides LocalLook.
    val look = LocalLook.current.let { if (it == LookTokens.Default) LookTokens.Pulse else it }
    CompositionLocalProvider(LocalLook provides look) {
        IdentitiesHudContent(
            state = state,
            selectedTab = tab,
            showOptInRationale = showOptInRationale,
            onSelectTab = { tab = it },
            onToggleEnabled = { wantOn ->
                if (wantOn) {
                    showOptInRationale = true
                } else {
                    showOptInRationale = false
                    manager.setEnabled(false)
                }
            },
            onConfirmEnableWithPermissions = {
                showOptInRationale = false
                val perms = manager.optionalRuntimePermissions()
                if (perms.isNotEmpty()) {
                    requestOptionalPerms.launch(perms.toTypedArray())
                } else {
                    manager.setEnabled(true)
                }
            },
            onConfirmEnableBasicOnly = {
                showOptInRationale = false
                manager.setEnabled(true)
            },
            onCancelRationale = { showOptInRationale = false },
            onRequestOptionalPermissions = {
                val perms = manager.optionalRuntimePermissions()
                if (perms.isNotEmpty()) requestOptionalPerms.launch(perms.toTypedArray())
            },
            onToggleMicBands = { wantOn ->
                if (wantOn) requestMicPerm.launch(Manifest.permission.RECORD_AUDIO)
                else manager.setMicBandsEnabled(false)
            },
            onToggleCoarseGps = { wantOn ->
                if (wantOn) requestCoarseLocPerm.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                else manager.setCoarseGpsEnabled(false)
            },
            onRefresh = { manager.refreshNow() },
            onConfirmCurrent = { manager.confirmCurrent() },
            onCorrectCurrent = { kind, label -> manager.correctCurrent(kind, label) },
            onConfirmPlace = { manager.confirmPlace(it) },
            onRenamePlace = { id, newName -> manager.renamePlace(id, newName) },
            onForgetPlace = { manager.forgetPlace(it) },
            onExport = {
                val json = manager.exportData()
                clipboard.setText(AnnotatedString(json))
            },
            onClearExportPreview = { manager.clearExportPreview() },
            onDeleteAll = { manager.deleteAllData() },
            onDismissBanner = { manager.dismissBanner() },
            onExit = onExit,
            hereDoes = HereDo.entries.filter { d -> rules.any { it.id == d.id(here) && it.enabled } }.toSet(),
            onHereDo = { d, on ->
                app?.rules?.let { engine -> if (!on) engine.delete(d.id(here)) else if (rules.any { it.id == d.id(here) }) engine.update(d.rule(here)) else engine.add(d.rule(here)) }
                if (on && d.quiet && !context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted) runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }.orSay(context)
            },
            scan = scan,
            scanActions = ScanActions(startScan, manager::saveBlueprint, manager::forgetBlueprint, manager::keepBlueprintFresh,
                if (remember(scan.scanning) { manager.scanner.needed().isEmpty() }) null else { { runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))) }.orSay(context) } }),
            onMoreRules = { app?.let { a -> a.tools.firstOrNull { it.id == "rules" }?.let { a.shell.open(it) } } },
        )
    }
}

/**
 * Pure stateless Pulse-styled HUD surface for Identities (debug / confidence panel).
 * Reads [LocalLook] tokens exclusively — zero hardcoded colours — and uses the shared
 * ~30 fps [rememberHudFrameClock] (frozen under reduced motion or backgrounding).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IdentitiesHudContent(
    state: IdentitiesUiState,
    selectedTab: IdentitiesTab,
    showOptInRationale: Boolean,
    onSelectTab: (IdentitiesTab) -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onConfirmEnableWithPermissions: () -> Unit,
    onConfirmEnableBasicOnly: () -> Unit,
    onCancelRationale: () -> Unit,
    onRequestOptionalPermissions: () -> Unit,
    onToggleMicBands: (Boolean) -> Unit,
    onToggleCoarseGps: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onConfirmCurrent: () -> Unit,
    onCorrectCurrent: (IdentityKind, String) -> Unit,
    onConfirmPlace: (String) -> Unit,
    onRenamePlace: (String, String) -> Unit,
    onForgetPlace: (String) -> Unit,
    onExport: () -> Unit,
    onClearExportPreview: () -> Unit,
    onDeleteAll: () -> Unit,
    onDismissBanner: () -> Unit,
    onExit: () -> Unit,
    showShellActions: Boolean = true,
    initiallyShowCorrection: Boolean = false,
    hereDoes: Set<HereDo> = emptySet(),
    onHereDo: (HereDo, Boolean) -> Unit = { _, _ -> },
    onMoreRules: () -> Unit = {},
    scan: ScanState = ScanState(),
    scanActions: ScanActions = ScanActions(),
) {
    // Places with a name come first. Ones it only noticed on its own can pile up (a week of errands), so just the few seen most are shown until asked.
    var allPlaces by rememberSaveable { mutableStateOf(false) }
    val sorted = state.places.sortedWith(compareByDescending<LearnedPlace> { it.confirmed || it.id == state.decision.identity.placeId }.thenByDescending { it.sampleCount })
    val shownPlaces = if (allPlaces) sorted else { val named = sorted.filter { it.confirmed || it.id == state.decision.identity.placeId }; named + (sorted - named.toSet()).take(3) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var only by rememberSaveable { mutableStateOf<RadioKind?>(null) }
    val look = LocalLook.current
    val motion = motionOn()
    val lightTick = rememberLightTick()
    val frameMs by rememberHudFrameClock(active = state.config.enabled, motion = motion)
    val bgColors = if (look.light) Backdrop.Paper.colors else Backdrop.Pulse.colors
    var showCorrectionPanel by rememberSaveable(initiallyShowCorrection) { mutableStateOf(initiallyShowCorrection) }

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
                        Text("Places", color = look.fg, fontFamily = look.face, fontWeight = FontWeight.Medium)
                        HudTag(
                            label = if (state.config.enabled) "ON" else "OFF",
                            color = if (state.config.enabled) look.pulse else look.dim,
                        )
                        if (state.micSamplingActive) {
                            HudTag(label = "MIC", color = look.hazard)
                        }
                    }
                },
                navigationIcon = { ToolBackButton(onExit) },
                actions = {
                    if (state.config.enabled) {
                        IconButton(onClick = { lightTick(); onRefresh() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Sense now")
                        }
                    }
                    if (showShellActions) ShellActions()
                },
            )
        },
        modifier = Modifier.background(Brush.verticalGradient(bgColors)),
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IdentitiesTab.entries.forEach { tab ->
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

            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (selectedTab) {
                    IdentitiesTab.Overview -> {
                        item("opt-in-toggle") {
                            OptInToggleCard(
                                enabled = state.config.enabled,
                                modeLabel = state.powerBudget.modeLabel,
                                onToggle = { lightTick(); onToggleEnabled(it) },
                            )
                        }
                        if (showOptInRationale) {
                            item("rationale") {
                                PermissionRationaleCard(
                                    onEnableWithPerms = { lightTick(); onConfirmEnableWithPermissions() },
                                    onEnableBasicOnly = { lightTick(); onConfirmEnableBasicOnly() },
                                    onCancel = onCancelRationale,
                                )
                            }
                        }
                        if (state.config.enabled) {
                            item("here") {
                                HereCard(state.decision, onRight = { lightTick(); onConfirmCurrent() }, onPlace = { lightTick(); onCorrectCurrent(it, it.defaultLabel) },
                                    onOther = { lightTick(); showCorrectionPanel = true; onSelectTab(IdentitiesTab.Places) })
                            }
                            if (state.decision.identity.kind != IdentityKind.Unknown) item("here-does") { HereDoCard(state.decision.identity, hereDoes, { d, on -> lightTick(); onHereDo(d, on) }, onMoreRules) }
                        }
                    }

                    IdentitiesTab.Scan -> scanPage(scan, scanActions, motion, chosen, only, { lightTick(); chosen = it }, { lightTick(); only = it })

                    IdentitiesTab.Places -> {
                        item("correction-card") {
                            CorrectionCard(
                                currentDecision = state.decision,
                                expanded = showCorrectionPanel,
                                onToggleExpand = { lightTick(); showCorrectionPanel = !showCorrectionPanel },
                                onSubmitCorrection = { kind, label ->
                                    lightTick()
                                    onCorrectCurrent(kind, label)
                                    showCorrectionPanel = false
                                },
                            )
                        }
                        item("places-header") {
                            SectionHeader(
                                title = "MY PLACES",
                                trailing = "${state.places.size} saved",
                            )
                        }
                        if (state.places.isEmpty()) {
                            item("places-empty") {
                                HudCard {
                                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(Icons.Rounded.Place, null, tint = look.dim, modifier = Modifier.size(20.dp))
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text("No places yet", color = look.fg, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
                                            Text(
                                                "Tell it where you are above. It remembers networks as codes that can't be read back.",
                                                color = look.dim,
                                                fontSize = 12.sp,
                                                fontFamily = look.face,
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            items(shownPlaces, key = { it.id }) { place ->
                                LearnedPlaceCard(
                                    place = place,
                                    isCurrent = state.decision.identity.placeId == place.id,
                                    onConfirm = { lightTick(); onConfirmPlace(place.id) },
                                    onRename = { newName -> lightTick(); onRenamePlace(place.id, newName) },
                                    onForget = { lightTick(); onForgetPlace(place.id) },
                                )
                            }
                            val more = sorted.size - shownPlaces.size
                            if (more > 0) item("more-places") { HudSecondaryButton("Show $more more it noticed in passing", onClick = { lightTick(); allPlaces = true }) }
                        }
                    }

                    IdentitiesTab.Signals -> {
                        item("hero") {
                            IdentityHeroCard(
                                enabled = state.config.enabled,
                                decision = state.decision,
                                frameMs = frameMs,
                                motion = motion,
                                onConfirm = { lightTick(); onConfirmCurrent() },
                                onOpenCorrection = {
                                    lightTick()
                                    showCorrectionPanel = true
                                    onSelectTab(IdentitiesTab.Places)
                                },
                            )
                        }
                        item("evidence") {
                            EvidenceDetailCard(decision = state.decision)
                        }
                        item("see-around") {
                            HudCard(borderColor = look.pulse.copy(alpha = 0.45f)) {
                                Text("See everything around you", color = look.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
                                Text("Every Wi-Fi network, cell tower and Bluetooth device this phone can hear, live. Save it as the place's blueprint.", Modifier.padding(vertical = 6.dp), color = look.dim, fontSize = 12.sp, fontFamily = look.face)
                                HudActionButton("Open the scan", Icons.Rounded.Radar, onClick = { lightTick(); onSelectTab(IdentitiesTab.Scan) })
                            }
                        }
                        item("signals-header") {
                            val active = state.signalStatuses.values.count { it.availability == SignalAvailability.Active }
                            val denied = state.signalStatuses.values.count { it.availability == SignalAvailability.PermissionDenied }
                            SectionHeader(
                                title = "WHAT IT LISTENS TO",
                                trailing = "$active on · $denied denied",
                            )
                        }
                        item("signals-table") {
                            SignalStatusTableCard(statuses = state.signalStatuses)
                        }
                        val hasDenied = state.signalStatuses.values.any { it.availability == SignalAvailability.PermissionDenied }
                        if (hasDenied) {
                            item("denied-help") {
                                HudCard(borderColor = look.hazard.copy(alpha = 0.45f)) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                        Column(Modifier.weight(1f)) {
                                            Text("Optional permissions off", color = look.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
                                            Text(
                                                "Degrades honestly to Unknown when evidence is thin. Health Connect is managed in Health.",
                                                color = look.dim,
                                                fontSize = 11.sp,
                                                fontFamily = look.face,
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        HudSecondaryButton("Review", onClick = { lightTick(); onRequestOptionalPermissions() })
                                    }
                                }
                            }
                        }
                        item("optional-toggles") {
                            OptionalSignalsToggleCard(
                                micEnabled = state.config.micBandsEnabled,
                                gpsEnabled = state.config.coarseGpsEnabled,
                                onToggleMic = { lightTick(); onToggleMicBands(it) },
                                onToggleGps = { lightTick(); onToggleCoarseGps(it) },
                            )
                        }
                    }

                    IdentitiesTab.Privacy -> {
                        item("privacy-promise") { PrivacyPromiseCard() }
                        item("battery-budget") {
                            BatteryBudgetCard(
                                budget = state.powerBudget,
                                config = state.config,
                            )
                        }
                        item("data-controls") {
                            DataControlsCard(
                                placesCount = state.places.size,
                                exampleCount = state.exampleCount,
                                storageBytes = state.storageBytes,
                                exportedJson = state.exportedJson,
                                onExport = { lightTick(); onExport() },
                                onClearExport = onClearExportPreview,
                                onDeleteAll = { lightTick(); onDeleteAll() },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OptInToggleCard(
    enabled: Boolean,
    modeLabel: String,
    onToggle: (Boolean) -> Unit,
) {
    val look = LocalLook.current
    HudCard(borderColor = if (enabled) look.pulse.copy(alpha = 0.45f) else look.grid) {
        Row(
            Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {
                    contentDescription = if (enabled) "Environment sensing on, $modeLabel" else "Environment sensing off, tap to enable"
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Know where I am", color = look.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
                Text(
                    if (enabled) "It checks for a moment now and then, to save battery" else "It learns your places from Wi-Fi, Bluetooth and how you move, and can do things when you get there. It all stays on this phone.",
                    color = look.dim,
                    fontSize = 12.sp,
                    fontFamily = look.face,
                )
            }
            Spacer(Modifier.width(10.dp))
            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = if (look.light) Color.White else look.sheet,
                    checkedTrackColor = look.pulse,
                    uncheckedThumbColor = look.dim,
                    uncheckedTrackColor = look.grid,
                ),
            )
        }
    }
}

@Composable
internal fun PermissionRationaleCard(
    onEnableWithPerms: () -> Unit,
    onEnableBasicOnly: () -> Unit,
    onCancel: () -> Unit,
) {
    val look = LocalLook.current
    HudCard(borderColor = look.pulse.copy(alpha = 0.6f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Lock, null, tint = look.pulse, modifier = Modifier.size(18.dp))
            Text("WHAT IT USES", color = look.pulse, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "All of it is optional and stays on this phone. Without one of these it just knows a bit less.",
            color = look.fg,
            fontSize = 13.sp,
            fontFamily = look.face,
        )
        Spacer(Modifier.height(8.dp))
        RationaleRow("Physical activity", "To tell walking from driving.")
        RationaleRow("Location", "Android wants this before an app may see which Wi-Fi is near. GPS stays off.")
        RationaleRow("Nearby devices", "To notice your car's Bluetooth.")
        RationaleRow("Health Connect", "Only if you already allowed sleep and heart rate in Health.")
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HudActionButton("Turn it on", Icons.Rounded.Check, onClick = onEnableWithPerms)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudSecondaryButton("On, without these", onClick = onEnableBasicOnly)
                HudSecondaryButton("Cancel", onClick = onCancel)
            }
        }
    }
}

@Composable
private fun RationaleRow(title: String, detail: String) {
    val look = LocalLook.current
    Column(Modifier.padding(vertical = 2.dp)) {
        Text(title, color = look.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
        Text(detail, color = look.dim, fontSize = 11.sp, fontFamily = look.face)
    }
}

@Composable
internal fun IdentityHeroCard(
    enabled: Boolean,
    decision: IdentityDecision,
    frameMs: Long,
    motion: Boolean,
    onConfirm: () -> Unit,
    onOpenCorrection: () -> Unit,
) {
    val look = LocalLook.current
    val isUnknown = decision.identity.kind == IdentityKind.Unknown
    val targetSweep = if (enabled && !isUnknown) decision.confidence.toFloat().coerceIn(0f, 1f) else 0f
    val animatedSweep by animateFloatAsState(
        targetValue = targetSweep,
        animationSpec = HudMotion.discreteSpring(motion),
        label = "identityConfidence",
    )
    val pulseLevel = PulseTempo.level(frameMs, PulseTempo.DEFAULT_CPM, reducedMotion = !motion)
    val pct = (decision.confidence * 100.0).roundToInt().coerceIn(0, 100)
    val ringAccent = when {
        !enabled -> look.dim
        isUnknown && decision.ambiguous -> look.hazard
        isUnknown -> look.dim
        decision.confidence >= 0.75 -> look.ok
        else -> look.pulse
    }
    val statusBadge = when {
        !enabled -> "OFF"
        isUnknown && decision.ambiguous -> "SPLIT"
        isUnknown -> "UNCERTAIN"
        decision.confidence >= 0.75 -> "LOCKED"
        else -> "LIKELY"
    }
    val talkBack = if (!enabled) {
        "Environment identities off"
    } else if (isUnknown) {
        "Current identity unknown. ${decision.explanation}"
    } else {
        "Current identity ${decision.identity.label}, $pct percent confidence. ${decision.explanation}"
    }

    HudCard(
        borderColor = if (enabled && !isUnknown) ringAccent.copy(alpha = 0.45f) else look.grid,
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = talkBack },
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 7.dp.toPx()
                    val pad = stroke + 4.dp.toPx()
                    val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
                    val topLeft = Offset(pad, pad)
                    drawArc(look.grid, 135f, 270f, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                    if (enabled && !isUnknown && animatedSweep > 0.01f) {
                        val glowAlpha = (0.16f + 0.24f * pulseLevel).coerceIn(0.12f, 0.42f)
                        drawArc(
                            ringAccent.copy(alpha = glowAlpha),
                            135f,
                            270f * animatedSweep,
                            false,
                            topLeft,
                            arcSize,
                            style = Stroke(stroke * 1.9f, cap = StrokeCap.Round),
                        )
                        drawArc(
                            ringAccent,
                            135f,
                            270f * animatedSweep,
                            false,
                            topLeft,
                            arcSize,
                            style = Stroke(stroke, cap = StrokeCap.Round),
                        )
                    } else if (enabled) {
                        // Honest thin glow when Unknown / uncertain (PLAN 3.1).
                        drawCircle(look.dim.copy(alpha = 0.25f), size.minDimension * 0.36f, style = Stroke(1.dp.toPx()))
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (enabled && !isUnknown) "$pct%" else "—",
                        color = if (enabled && !isUnknown) look.fg else look.dim,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Light,
                        fontFamily = look.face,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    Text(
                        text = statusBadge,
                        color = ringAccent,
                        fontSize = 9.sp,
                        letterSpacing = 1.0.sp,
                        fontFamily = look.face,
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (enabled) decision.identity.label else "Off",
                    color = look.fg,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = look.face,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = decision.explanation,
                    color = look.dim,
                    fontSize = 12.sp,
                    fontFamily = look.face,
                )
            }
        }
        if (enabled) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isUnknown) {
                    HudActionButton("Confirm", Icons.Rounded.Check, onClick = onConfirm)
                }
                HudSecondaryButton(if (isUnknown) "Label this place" else "Not right?", onClick = onOpenCorrection)
            }
        }
    }
}

@Composable
internal fun EvidenceDetailCard(decision: IdentityDecision) {
    val look = LocalLook.current
    HudCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("WHY IT THINKS SO", color = look.dim, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
            Text(
                "${decision.evidence.size} clue${if (decision.evidence.size == 1) "" else "s"}",
                color = look.dim,
                fontSize = 11.sp,
                fontFamily = look.face,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }
        Spacer(Modifier.height(8.dp))
        if (decision.evidence.isEmpty()) {
            Text(
                "Nothing to go on yet. Turn Places on, or give it a moment.",
                color = look.dim,
                fontSize = 12.sp,
                fontFamily = look.face,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                decision.evidence.forEach { item ->
                    val accent = if (item.supports) look.ok else look.hazard
                    val sign = if (item.supports) "+" else "−"
                    val weightPct = (item.weight * 100.0).roundToInt()
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .semantics(mergeDescendants = true) {
                                contentDescription = "${if (item.supports) "Supports" else "Against"}, ${item.signal.label}, ${item.summary}, weight $weightPct percent"
                            },
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(sign, color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                                Text(
                                    item.summary.replaceFirstChar { it.uppercase(Locale.US) },
                                    color = look.fg,
                                    fontSize = 13.sp,
                                    fontFamily = look.face,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${item.signal.label} · $weightPct%",
                                color = look.dim,
                                fontSize = 10.sp,
                                fontFamily = look.face,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                        }
                        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(look.grid)) {
                            Box(
                                Modifier
                                    .fillMaxWidth(item.weight.toFloat().coerceIn(0.04f, 1f))
                                    .height(4.dp)
                                    .background(accent),
                            )
                        }
                    }
                }
            }
        }
        if (decision.candidates.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(look.grid))
            Spacer(Modifier.height(8.dp))
            Text("HOW LIKELY EACH ONE IS", color = look.dim, fontSize = 10.sp, letterSpacing = 1.2.sp, fontFamily = look.face)
            Spacer(Modifier.height(4.dp))
            Text(
                decision.candidates.take(4).joinToString("  ·  ") {
                    "${it.identity.label} ${(it.confidence * 100.0).roundToInt()}%"
                },
                color = look.fg,
                fontSize = 12.sp,
                fontFamily = look.face,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CorrectionCard(
    currentDecision: IdentityDecision,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onSubmitCorrection: (IdentityKind, String) -> Unit,
) {
    val look = LocalLook.current
    var selectedKind by remember { mutableStateOf(IdentityKind.Gym) }
    var customName by remember { mutableStateOf("") }

    HudCard(borderColor = if (expanded) look.pulse.copy(alpha = 0.55f) else look.grid) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("NAME THIS PLACE", color = look.dim, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
                Text(
                    "${HereTalk.title(currentDecision)}. Name it and I'll know it next time.",
                    color = look.dim,
                    fontSize = 11.sp,
                    fontFamily = look.face,
                )
            }
            Spacer(Modifier.width(8.dp))
            HudSecondaryButton(if (expanded) "Close" else "Name it", onClick = onToggleExpand)
        }
        if (expanded) {
            Spacer(Modifier.height(10.dp))
            Text("This is…", color = look.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
            Spacer(Modifier.height(6.dp))
            val quickChoices = listOf(IdentityKind.Home, IdentityKind.Work, IdentityKind.Car, IdentityKind.Gym, IdentityKind.Custom)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                quickChoices.forEach { kind ->
                    val chosen = selectedKind == kind
                    val shape = RoundedCornerShape(50)
                    Box(
                        Modifier
                            .clip(shape)
                            .background(if (chosen) look.pulse.copy(alpha = 0.22f) else Color.Transparent)
                            .border(1.dp, if (chosen) look.pulse else look.grid, shape)
                            .clickable { selectedKind = kind }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            if (kind == IdentityKind.Custom) "Another place" else kind.defaultLabel,
                            color = if (chosen) look.fg else look.dim,
                            fontSize = 12.sp,
                            fontFamily = look.face,
                        )
                    }
                }
            }
            if (selectedKind == IdentityKind.Custom) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = customName,
                    onValueChange = { customName = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("e.g. Kitchen at night, Studio", color = look.dim, fontSize = 13.sp) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = look.fg,
                        unfocusedTextColor = look.fg,
                        focusedBorderColor = look.pulse,
                        unfocusedBorderColor = look.grid,
                    ),
                )
            }
            Spacer(Modifier.height(10.dp))
            val labelToSave = if (selectedKind == IdentityKind.Custom) customName.trim() else selectedKind.defaultLabel
            HudActionButton(
                label = if (labelToSave.isNotEmpty()) "Save as $labelToSave" else "Enter a custom name",
                icon = Icons.Rounded.Check,
                onClick = {
                    if (labelToSave.isNotEmpty()) {
                        onSubmitCorrection(selectedKind, labelToSave)
                        customName = ""
                    }
                },
            )
        }
    }
}

@Composable
private fun LearnedPlaceCard(
    place: LearnedPlace,
    isCurrent: Boolean,
    onConfirm: () -> Unit,
    onRename: (String) -> Unit,
    onForget: () -> Unit,
) {
    val look = LocalLook.current
    var renaming by remember { mutableStateOf(false) }
    var draftName by remember(place.label) { mutableStateOf(place.label) }
    val wifiCount = (place.wifiCentroid.keys + place.connectedWifiHashes).size
    val btCount = place.bluetoothHashes.size

    HudCard(borderColor = if (isCurrent) look.ok.copy(alpha = 0.55f) else look.grid) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(place.label, color = look.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
                HudTag(
                    label = when {
                        isCurrent -> "HERE NOW"
                        place.confirmed -> "NAMED"
                        else -> "NOTICED"
                    },
                    color = when {
                        isCurrent -> look.ok
                        place.confirmed -> look.pulse
                        else -> look.dim
                    },
                )
            }
            Text(
                if (place.sampleCount == 1) "seen once" else "seen ${place.sampleCount} times",
                color = look.dim,
                fontSize = 11.sp,
                fontFamily = look.face,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "Knows it by $wifiCount Wi-Fi network${if (wifiCount == 1) "" else "s"}" + if (btCount == 0) "" else " and $btCount Bluetooth device${if (btCount == 1) "" else "s"}",
            color = look.dim,
            fontSize = 11.sp,
            fontFamily = look.face,
        )
        if (renaming) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = draftName,
                onValueChange = { draftName = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Place name", color = look.dim, fontSize = 11.sp) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = look.fg,
                    unfocusedTextColor = look.fg,
                    focusedBorderColor = look.pulse,
                    unfocusedBorderColor = look.grid,
                ),
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudActionButton("Save name", Icons.Rounded.Check, onClick = {
                    if (draftName.isNotBlank()) {
                        onRename(draftName.trim())
                        renaming = false
                    }
                })
                HudSecondaryButton("Cancel", onClick = { renaming = false; draftName = place.label })
            }
        } else {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!place.confirmed || isCurrent) {
                    HudSecondaryButton("Confirm", onClick = onConfirm)
                }
                HudSecondaryButton("Rename", onClick = { renaming = true })
                HudSecondaryButton("Forget", onClick = onForget, tint = look.hazard)
            }
        }
    }
}

@Composable
private fun OptionalSignalsToggleCard(
    micEnabled: Boolean,
    gpsEnabled: Boolean,
    onToggleMic: (Boolean) -> Unit,
    onToggleGps: (Boolean) -> Unit,
) {
    val look = LocalLook.current
    HudCard {
        Text("MORE WAYS TO TELL (YOU CHOOSE)", color = look.dim, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Mic, null, tint = if (micEnabled) look.pulse else look.dim, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("How the place sounds", color = look.fg, fontSize = 13.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
                Text("Listens for a moment and keeps four numbers: how much low, middle, high and very high sound there is, like a fridge hum or a busy shop floor. The sound itself is thrown away at once so no one's voice is ever kept.", color = look.dim, fontSize = 11.sp, fontFamily = look.face)
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = micEnabled,
                onCheckedChange = onToggleMic,
                colors = SwitchDefaults.colors(checkedTrackColor = look.pulse, uncheckedTrackColor = look.grid),
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(look.grid))
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Place, null, tint = if (gpsEnabled) look.pulse else look.dim, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("Roughly where you are", color = look.fg, fontSize = 13.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
                Text("For places with no Wi-Fi it knows. Only which square of about 550 m you're in, never the exact spot, and at most every five minutes.", color = look.dim, fontSize = 11.sp, fontFamily = look.face)
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = gpsEnabled,
                onCheckedChange = onToggleGps,
                colors = SwitchDefaults.colors(checkedTrackColor = look.pulse, uncheckedTrackColor = look.grid),
            )
        }
    }
}

@Composable
private fun SignalStatusTableCard(statuses: Map<SignalKind, SignalStatus>) {
    val look = LocalLook.current
    HudCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SignalKind.entries.forEachIndexed { idx, kind ->
                if (idx > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(look.grid.copy(alpha = 0.6f)))
                val status = statuses[kind] ?: SignalStatus(kind, SignalAvailability.Quiet, "Waiting")
                val color = availabilityColor(status.availability, look)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {
                            contentDescription = "${status.kind.label}, ${status.availability.badge}, ${status.detail}"
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(status.kind.label, color = look.fg, fontSize = 13.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
                        Text(status.detail, color = look.dim, fontSize = 11.sp, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        StatusDot(color = color, filled = status.availability == SignalAvailability.Active)
                        Text(status.availability.badge, color = color, fontSize = 10.sp, letterSpacing = 0.8.sp, fontFamily = look.face)
                    }
                }
            }
        }
    }
}

@Composable
internal fun PrivacyPromiseCard() {
    val look = LocalLook.current
    HudCard(borderColor = look.ok.copy(alpha = 0.45f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Lock, null, tint = look.ok, modifier = Modifier.size(18.dp))
            Text("ON-DEVICE PRIVACY PROMISE", color = look.ok, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Everything stays on this phone. Nothing is sent over the network, and the offline Ultimate edition runs the full engine with zero internet permission.",
            color = look.fg,
            fontSize = 13.sp,
            fontFamily = look.face,
        )
        Spacer(Modifier.height(8.dp))
        FactRow("Wi-Fi & Bluetooth IDs", "Salted codes only. Names are kept only in a blueprint you save on the Scan page, on this phone")
        FactRow("Microphone", "Off by default · 4 bands only, PCM zeroed immediately")
        FactRow("Location / GPS", "Off by default · coarse ~550 m hashed cell only")
        FactRow("Health Connect", "Read only if already granted in Health (never prompted)")
    }
}

@Composable
internal fun BatteryBudgetCard(
    budget: PowerBudgetReport,
    config: IdentityConfig,
) {
    val look = LocalLook.current
    HudCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.BatteryChargingFull, null, tint = look.pulse, modifier = Modifier.size(18.dp))
            Text("DUTY CYCLE & MEASURED BATTERY BUDGET", color = look.dim, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
        }
        Spacer(Modifier.height(8.dp))
        FactRow("Scheduler mode", budget.modeLabel)
        FactRow("Measured self-cost", budget.summaryLine)
        FactRow("Bursts measured", "${budget.burstCount}")
        FactRow("Measured active duty", String.format(Locale.US, "%.1f%%", budget.activeDutyCyclePct))
        FactRow("Screen-off Wi-Fi active scans", "${budget.screenOffActiveWifiScans} (hard cap: 0)")
        FactRow("Screen-off high-rate IMU", "${budget.screenOffHighRateImuBursts} (hard cap: 0)")
        FactRow("Optional sensors", "Mic ${if (config.micBandsEnabled) "On" else "Off"} · GPS ${if (config.coarseGpsEnabled) "Coarse" else "Off"}")
        Spacer(Modifier.height(6.dp))
        Text(
            "Also surfaced on the Tune screen under Ultimate's own footprint. Daily mAh is calculated strictly from measured burst durations, never guessed.",
            color = look.dim,
            fontSize = 11.sp,
            fontFamily = look.face,
        )
    }
}

@Composable
private fun DataControlsCard(
    placesCount: Int,
    exampleCount: Int,
    storageBytes: Long,
    exportedJson: String?,
    onExport: () -> Unit,
    onClearExport: () -> Unit,
    onDeleteAll: () -> Unit,
) {
    val look = LocalLook.current
    var confirmDelete by remember { mutableStateOf(false) }

    HudCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Info, null, tint = look.dim, modifier = Modifier.size(16.dp))
            Text("LOCAL STORAGE & CONTROLS", color = look.dim, fontSize = 11.sp, letterSpacing = 1.3.sp, fontFamily = look.face)
        }
        Spacer(Modifier.height(8.dp))
        FactRow("Schema version", "v${IdentityStoreCodec.SCHEMA_VERSION}")
        FactRow("Saved places", "$placesCount")
        FactRow("Labeled examples", "$exampleCount")
        FactRow("Disk size", "$storageBytes B")
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudActionButton("Export JSON", Icons.Rounded.FileDownload, onClick = onExport)
            if (!confirmDelete) {
                HudSecondaryButton("Delete all", onClick = { confirmDelete = true }, tint = look.hazard)
            }
        }
        if (confirmDelete) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Delete all learned places, labeled examples and rotate the install salt?",
                color = look.hazard,
                fontSize = 12.sp,
                fontFamily = look.face,
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudActionButton("Confirm delete all", Icons.Rounded.DeleteOutline, onClick = { confirmDelete = false; onDeleteAll() })
                HudSecondaryButton("Cancel", onClick = { confirmDelete = false })
            }
        }
        if (exportedJson != null) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("EXPORTED JSON (COPIED)", color = look.pulse, fontSize = 10.sp, letterSpacing = 1.1.sp, fontFamily = look.face)
                HudSecondaryButton("Hide", onClick = onClearExport)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                exportedJson.take(480) + if (exportedJson.length > 480) "\n…" else "",
                color = look.dim,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

private fun availabilityColor(availability: SignalAvailability, look: LookTokens): Color = when (availability) {
    SignalAvailability.Active -> look.ok
    SignalAvailability.Quiet -> look.pulse
    SignalAvailability.PermissionDenied -> look.hazard
    SignalAvailability.DisabledByUser, SignalAvailability.Unavailable -> look.dim
}

@Composable
private fun StatusDot(color: Color, filled: Boolean) {
    Box(
        Modifier
            .size(7.dp)
            .clip(CircleShape)
            .then(if (filled) Modifier.background(color) else Modifier.border(1.dp, color, CircleShape)),
    )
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
internal fun HudTag(label: String, color: Color) {
    val look = LocalLook.current
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .clip(shape)
            .background(color.copy(alpha = if (look.light) 0.12f else 0.18f))
            .border(1.dp, color.copy(alpha = 0.45f), shape)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(label, color = color, fontSize = 10.sp, letterSpacing = 0.8.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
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
        Text(
            label,
            color = look.dim,
            fontSize = 12.sp,
            fontFamily = look.face,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            value,
            color = look.fg,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = look.face,
            style = TextStyle(fontFeatureSettings = "tnum"),
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
internal fun HudActionButton(label: String, icon: ImageVector, onClick: () -> Unit) {
    val look = LocalLook.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .clip(shape)
            .background(look.pulse.copy(alpha = if (look.light) 0.15f else 0.22f))
            .border(1.dp, look.pulse.copy(alpha = 0.65f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, tint = look.pulse, modifier = Modifier.size(16.dp))
        Text(label, color = look.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
    }
}

@Composable
internal fun HudSecondaryButton(label: String, onClick: () -> Unit, tint: Color? = null) {
    val look = LocalLook.current
    val color = tint ?: look.fg
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .clip(shape)
            .background(if (look.light) look.fg.copy(alpha = 0.05f) else look.grid.copy(alpha = 0.45f))
            .border(1.dp, if (tint != null) tint.copy(alpha = 0.45f) else look.grid, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Text(label, color = color, fontSize = 12.sp, fontFamily = look.face)
    }
}

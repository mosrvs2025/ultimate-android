package app.ultimate.declutter

import app.ultimate.core.alive.houseBackdrop
import app.ultimate.core.alive.houseContainer
import app.ultimate.core.alive.houseLook
import app.ultimate.core.orSay
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import app.ultimate.core.alive.Scaffold
import androidx.compose.material3.Text
import app.ultimate.core.alive.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import app.ultimate.pluck.engine.AppRepository
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.UltimateApp
import app.ultimate.core.AppIcon
import app.ultimate.core.GooeyProgress
import app.ultimate.core.GooeySwitch
import app.ultimate.core.ShellActions
import app.ultimate.core.ToolBackButton
import app.ultimate.core.formatBytes
import app.ultimate.core.motionOn
import app.ultimate.core.rememberLightTick
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens
import app.ultimate.pluck.engine.JobStatus
import app.ultimate.pluck.model.FileNames
import app.ultimate.pluck.model.Replacements
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Stateful Declutter screen wired into [UltimateApp]: merges Storage › "Apps to drop" and Pluck › Cleanup
 * into one calm, honest review flow with Kept memory, Pluck APK backup, and getPackageInfo-verified uninstalls.
 */
@Composable
internal fun DeclutterScreen(
    app: UltimateApp,
    onExit: () -> Unit,
    initialPile: DeclutterPile? = null,
    session: DeclutterSession = remember { DeclutterSession() },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val marks by app.pluckReplacements.marks.collectAsStateWithLifecycle()
    val keptRecords by app.declutterKept.records.collectAsStateWithLifecycle()
    val extractState by app.pluckManager.state.collectAsStateWithLifecycle()

    var loaded by remember { mutableStateOf<DeclutterLoadedData?>(null) }
    var reloadTick by remember { mutableIntStateOf(0) }
    // Session state outlives this composition (see DeclutterSession), so leaving mid-review keeps progress.
    var ui by session.ui
    var autoOpenedPile by remember(initialPile) { mutableStateOf(false) }

    // Active removal state: waits for APK backup (if toggled) then steps through ACTION_DELETE one app at a time.
    var waitingForBatchBackup by session.waitingForBatchBackup
    var waitingForSingleBackupPkg by session.waitingForSingleBackupPkg
    var activeUninstallPkg by session.activeUninstallPkg

    // Composition-local lifecycle guards for the uninstall prompt and its ON_RESUME fallback.
    var isResumed by remember { mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var handledResultPkg by remember { mutableStateOf<String?>(null) }
    var resumeFallbackJob by remember { mutableStateOf<Job?>(null) }
    var sawUsageJump by remember { mutableStateOf(false) }

    // A finished session isn't worth resuming: leaving Declutter after Done resets to the overview,
    // while config-change recreations (e.g. theme switch while tapping Reinstall) keep the Done screen.
    DisposableEffect(session) {
        onDispose {
            val changingConfig = (context as? Activity)?.isChangingConfigurations == true
            if (!changingConfig && session.ui.value.stage is DeclutterStage.Done) {
                session.ui.value = session.ui.value.copy(
                    stage = DeclutterStage.Overview,
                    deckQueue = emptyList(),
                    deckTotal = 0,
                    history = emptyList(),
                    summaryItems = emptyList(),
                    summarySelected = emptySet(),
                    summaryExcluded = emptySet(),
                    removalEntries = emptyList(),
                    keptSheetOpen = false,
                    bannerMessage = null,
                )
            }
        }
    }

    fun reload() { reloadTick++ }

    LaunchedEffect(reloadTick) {
        ui = ui.copy(loading = true)
        app.declutterKept.pruneExpired()
        loaded = DeclutterLoader.load(context, app)
    }

    // Recompute classified piles whenever scan snapshot, Pluck replacement marks, or Kept list changes.
    LaunchedEffect(loaded, marks, keptRecords) {
        val data = loaded ?: return@LaunchedEffect
        val overview = DeclutterEngine.classify(
            apps = data.inputs,
            now = data.nowMs,
            usageKnown = data.usageKnown,
            availableTools = data.availableTools,
            customReplacements = marks.custom,
            acceptedReplacements = marks.accepted,
            kept = keptRecords,
            defaultHomePackage = data.defaultHomePackage,
            ownPackageName = context.packageName,
        )
        // Refresh any candidate details currently in the deck or summary (e.g. after accepting missing features),
        // without dropping cards during in-flight Undo of a Keep decision.
        val byPkg = overview.allCandidates.associateBy { it.packageName }
        val home = data.defaultHomePackage
        val updatedQueue = ui.deckQueue.filterNot { it.packageName == home }.map { byPkg[it.packageName] ?: it }
        val updatedSummary = ui.summaryItems.filterNot { it.packageName == home }.map { byPkg[it.packageName] ?: it }
        var next = ui.copy(
            loading = false,
            usageAccess = data.usageAccess,
            usageKnown = data.usageKnown,
            overview = overview,
            deckQueue = updatedQueue,
            history = ui.history.filterNot { it.candidate.packageName == home },
            summaryItems = updatedSummary,
            summarySelected = ui.summarySelected.filterNot { it == home }.toSet(),
            nowMs = data.nowMs,
        )
        if (next.stage is DeclutterStage.Deck && updatedQueue.isEmpty()) {
            next = if (next.queuedRemoveCandidates.isEmpty()) next.copy(stage = DeclutterStage.Overview)
                else DeclutterEngine.toSummary(next)
        } else if (next.stage == DeclutterStage.Summary && updatedSummary.isEmpty()) {
            next = next.copy(stage = DeclutterStage.Overview)
        }
        if (initialPile != null && !autoOpenedPile && next.stage is DeclutterStage.Overview) {
            autoOpenedPile = true
            val pileDeck = DeclutterEngine.deckFor(overview, initialPile)
            if (pileDeck.isNotEmpty()) {
                next = next.copy(
                    stage = DeclutterStage.Deck(initialPile),
                    deckQueue = pileDeck,
                    deckTotal = pileDeck.size,
                    history = emptyList(),
                    summaryItems = emptyList(),
                    summarySelected = emptySet(),
                    summaryExcluded = emptySet(),
                    bannerMessage = null,
                )
            }
        }
        ui = next
    }

    // Watch Pluck's ExtractManager when backing up one APK from a card or a batch before uninstalling.
    LaunchedEffect(extractState, waitingForBatchBackup, waitingForSingleBackupPkg) {
        // A previous extraction may still be in the lifecycle collector after submit().
        if (extractState != app.pluckManager.state.value) return@LaunchedEffect
        val singlePkg = waitingForSingleBackupPkg
        if (singlePkg != null) {
            val job = extractState.jobs.firstOrNull { it.app.packageName == singlePkg }
            if (!extractState.active) {
                waitingForSingleBackupPkg = null
                val ok = job?.status is JobStatus.Done
                ui = ui.copy(
                    backupBusyPackage = null,
                    backedUpPackages = if (ok) ui.backedUpPackages + singlePkg else ui.backedUpPackages,
                    bannerMessage = when {
                        ok -> "APK backed up to Downloads/Pluck."
                        job != null -> "Could not back up APK."
                        else -> "Backup finished while away; retry if the APK wasn't saved."
                    },
                )
                if (job != null) app.pluckManager.dismiss()
            } else if (job == null) {
                // Pluck moved on to a different extraction while Declutter was closed.
                waitingForSingleBackupPkg = null
                ui = ui.copy(backupBusyPackage = null)
            }
        }
        if (waitingForBatchBackup) {
            val batchPkgs = ui.removalEntries.map { it.candidate.packageName }.toSet()
            val matchingJobs = extractState.jobs.filter { it.app.packageName in batchPkgs }
            when {
                extractState.active && matchingJobs.isNotEmpty() -> {
                    val total = matchingJobs.size.coerceAtLeast(1)
                    val finished = matchingJobs.count { it.status !is JobStatus.Queued && it.status !is JobStatus.Running }
                    val savedPkgs = matchingJobs.mapNotNull { (it.status as? JobStatus.Done)?.entry?.packageName }.toSet()
                    ui = ui.copy(
                        backupStatusText = "Backing up APKs to Downloads/Pluck (${minOf(finished + 1, total)} of $total)…",
                        backupProgress = finished.toFloat() / total,
                        backedUpPackages = ui.backedUpPackages + savedPkgs,
                        removalEntries = ui.removalEntries.map { entry ->
                            val job = matchingJobs.firstOrNull { it.app.packageName == entry.candidate.packageName }
                            when (job?.status) {
                                is JobStatus.Running -> entry.copy(status = RemovalStatus.BackingUp)
                                is JobStatus.Done -> entry.copy(status = RemovalStatus.Pending, backedUp = true)
                                else -> entry
                            }
                        },
                    )
                }
                !extractState.active -> {
                    waitingForBatchBackup = false
                    val savedPkgs = matchingJobs.mapNotNull { (it.status as? JobStatus.Done)?.entry?.packageName }.toSet()
                    ui = DeclutterEngine.finishBackup(ui, savedPkgs)
                    if (matchingJobs.isNotEmpty()) app.pluckManager.dismiss()
                }
                else -> {
                    // Pluck is running an unrelated job; our batch was dismissed while away.
                    waitingForBatchBackup = false
                    ui = DeclutterEngine.finishBackup(ui, emptySet())
                }
            }
        }
    }

    // Sequential Android ACTION_DELETE launcher. Ignores resultCode/EXTRA_RETURN_RESULT; verifies via getPackageInfo.
    fun recordPromptResult(pkg: String, status: RemovalStatus, detail: String?) {
        if (activeUninstallPkg != pkg) return
        ui = ui.copy(
            removalEntries = ui.removalEntries.map { e ->
                if (e.candidate.packageName == pkg) e.copy(status = status, detail = detail) else e
            },
        )
        activeUninstallPkg = null
        handledResultPkg = null
    }

    fun launchPromptVerification(pkg: String, settleMs: Long, retryMs: Long = 0L, requireResumed: Boolean = false): Job =
        scope.launch {
            if (settleMs > 0L) delay(settleMs)
            if (requireResumed && !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@launch
            if (activeUninstallPkg != pkg) return@launch
            var outcome = UninstallVerifier.verify(
                launchSucceeded = true,
                isStillInstalled = { DeclutterLoader.isPackageInstalled(context.packageManager, pkg) },
            )
            if (outcome.first == RemovalStatus.Kept && retryMs > 0L) {
                delay(retryMs)
                if (activeUninstallPkg != pkg) return@launch
                outcome = UninstallVerifier.verify(
                    launchSucceeded = true,
                    isStillInstalled = { DeclutterLoader.isPackageInstalled(context.packageManager, pkg) },
                )
            }
            recordPromptResult(pkg, outcome.first, outcome.second)
        }

    val uninstallLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { _ ->
        val pkg = activeUninstallPkg ?: return@rememberLauncherForActivityResult
        if (handledResultPkg == pkg) return@rememberLauncherForActivityResult
        handledResultPkg = pkg
        resumeFallbackJob?.cancel()
        resumeFallbackJob = null
        // Brief settle pause (plus one retry if still installed) so PackageManager reflects the removal commit.
        launchPromptVerification(pkg, settleMs = 150L, retryMs = 450L)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        isResumed = false
        resumeFallbackJob?.cancel()
        resumeFallbackJob = null
    }

    // Refresh after Usage Access settings, and fall back to direct getPackageInfo verification if an
    // activity recreation dropped the uninstall prompt callback while staying resumed in the foreground.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        isResumed = true
        val current = loaded
        if (current != null && ui.stage != DeclutterStage.Removing) {
            val home = AppRepository.defaultHomePackage(context.packageManager)
            if (current.defaultHomePackage != home) loaded = current.copy(defaultHomePackage = home)
        }
        if (sawUsageJump) {
            sawUsageJump = false
            reload()
        }
        val pkg = activeUninstallPkg ?: return@LifecycleEventEffect
        if (handledResultPkg == pkg) return@LifecycleEventEffect
        resumeFallbackJob?.cancel()
        resumeFallbackJob = launchPromptVerification(pkg, settleMs = 900L, requireResumed = true)
    }

    // Advance sequential uninstall queue one app at a time while on the Removing stage and not backing up.
    LaunchedEffect(ui.stage, ui.removalEntries, activeUninstallPkg, waitingForBatchBackup, ui.removingStopRequested, isResumed) {
        if (ui.stage !is DeclutterStage.Removing || waitingForBatchBackup || activeUninstallPkg != null || !isResumed) return@LaunchedEffect
        val advanced = DeclutterEngine.advanceRemoval(ui)
        if (advanced == ui) return@LaunchedEffect
        ui = advanced
        val pkg = advanced.removalEntries.singleOrNull { it.status == RemovalStatus.Asking }
            ?.candidate?.packageName ?: return@LaunchedEffect
        activeUninstallPkg = pkg
        handledResultPkg = null
        // Home can change during backup or while a previous prompt is open.
        if (pkg == AppRepository.defaultHomePackage(context.packageManager)) {
            recordPromptResult(pkg, RemovalStatus.Kept, "Skipped current Home app")
            return@LaunchedEffect
        }
        try {
            uninstallLauncher.launch(
                Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))
                    .putExtra(Intent.EXTRA_RETURN_RESULT, true),
            )
        } catch (e: Exception) {
            val (status, detail) = UninstallVerifier.verify(
                launchSucceeded = false,
                isStillInstalled = { true },
                errorMessage = e.message,
            )
            ui = ui.copy(
                removalEntries = ui.removalEntries.map { entry ->
                    if (entry.candidate.packageName == pkg) entry.copy(status = status, detail = detail) else entry
                },
            )
            activeUninstallPkg = null
        }
    }

    fun startDeck(pile: DeclutterPile?) {
        val deck = DeclutterEngine.deckFor(ui.overview, pile)
        if (deck.isEmpty()) return
        ui = ui.copy(
            stage = DeclutterStage.Deck(pile),
            deckQueue = deck,
            deckTotal = deck.size,
            history = emptyList(),
            summaryItems = emptyList(),
            summarySelected = emptySet(),
            summaryExcluded = emptySet(),
            bannerMessage = null,
        )
    }

    fun decide(decision: DeckDecision) {
        val top = ui.deckQueue.firstOrNull() ?: return
        val prevKept = app.declutterKept.records.value[top.packageName]
        if (decision == DeckDecision.Keep && !app.declutterKept.keepDurable(top.packageName, top.label)) {
            ui = ui.copy(bannerMessage = "Could not save Keep. Check available storage and try again.")
            return
        }
        ui = DeclutterEngine.applyDecision(ui, decision, previousKept = prevKept)
    }

    fun undoDecision() {
        val (restored, undone) = DeclutterEngine.undoLastDecision(ui)
        if (undone == null) return
        if (undone.decision == DeckDecision.Keep) {
            val saved = undone.previousKept?.let(app.declutterKept::restoreDurable)
                ?: app.declutterKept.unkeepDurable(undone.candidate.packageName)
            if (!saved) {
                ui = ui.copy(bannerMessage = "Could not undo Keep. Check available storage and try again.")
                return
            }
        }
        ui = restored
    }

    fun backupSingleApk(candidate: DeclutterCandidate) {
        val item = candidate.appItem
        if (item == null) {
            ui = ui.copy(bannerMessage = "APK file not available to back up.")
            return
        }
        if (app.pluckManager.state.value.active || waitingForBatchBackup || waitingForSingleBackupPkg != null) {
            ui = ui.copy(bannerMessage = "Pluck is already extracting an APK; try again in a moment.")
            return
        }
        val template = app.getSharedPreferences("pluck", android.content.Context.MODE_PRIVATE)
            .getString("nameTemplate", null)?.ifBlank { FileNames.DEFAULT } ?: FileNames.DEFAULT
        waitingForSingleBackupPkg = candidate.packageName
        ui = ui.copy(backupBusyPackage = candidate.packageName, bannerMessage = null)
        app.pluckManager.submit(listOf(item), compact = false, nameTemplate = template)
    }

    fun beginRemoval() {
        val chosen = ui.summaryItems.filter { it.packageName in ui.summarySelected }
        if (chosen.isEmpty()) return
        val entries = chosen.map { c ->
            RemovalEntry(candidate = c, status = RemovalStatus.Pending, backedUp = c.packageName in ui.backedUpPackages)
        }
        if (ui.backupApksFirst) {
            val toBackup = chosen.filter { it.packageName !in ui.backedUpPackages }.mapNotNull { it.appItem }
            if (chosen.any { it.packageName !in ui.backedUpPackages && it.appItem == null }) {
                ui = ui.copy(bannerMessage = "APK unavailable. Review your selection or turn off backup.")
                return
            }
            if (toBackup.isNotEmpty()) {
                if (app.pluckManager.state.value.active || waitingForSingleBackupPkg != null) {
                    ui = ui.copy(bannerMessage = "Wait for Pluck to finish, then try again.")
                    return
                }
                val template = app.getSharedPreferences("pluck", android.content.Context.MODE_PRIVATE)
                    .getString("nameTemplate", null)?.ifBlank { FileNames.DEFAULT } ?: FileNames.DEFAULT
                waitingForBatchBackup = true
                ui = ui.copy(
                    stage = DeclutterStage.Removing,
                    removalEntries = entries,
                    removingStopRequested = false,
                    backupStatusText = "Starting APK backup to Downloads/Pluck…",
                    backupProgress = 0f,
                )
                app.pluckManager.submit(toBackup, compact = false, nameTemplate = template)
                return
            }
        }
        ui = ui.copy(
            stage = DeclutterStage.Removing,
            removalEntries = entries,
            removingStopRequested = false,
            backupStatusText = null,
            backupProgress = null,
        )
    }

    BackHandler {
        when {
            ui.keptSheetOpen -> ui = ui.copy(keptSheetOpen = false)
            ui.stage is DeclutterStage.Deck -> ui = ui.copy(stage = DeclutterStage.Overview)
            ui.stage is DeclutterStage.Summary -> {
                when {
                    ui.deckQueue.isNotEmpty() -> ui = ui.copy(stage = DeclutterStage.Deck())
                    ui.history.isNotEmpty() -> undoDecision()
                    else -> ui = ui.copy(stage = DeclutterStage.Overview)
                }
            }
            ui.stage is DeclutterStage.Removing -> ui = ui.copy(removingStopRequested = true)
            ui.stage is DeclutterStage.Done -> {
                ui = ui.copy(stage = DeclutterStage.Overview, history = emptyList(), removalEntries = emptyList())
                reload()
            }
            else -> onExit()
        }
    }

    val look = houseLook()
    CompositionLocalProvider(LocalLook provides look) {
        DeclutterContent(
            state = ui,
            onExit = onExit,
            onRefresh = ::reload,
            onAllowUsageAccess = {
                sawUsageJump = true
                runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(context)
            },
            onStartReview = ::startDeck,
            onDecide = ui.deckQueue.firstOrNull()?.packageName.let { shown ->
                { decision ->
                    // Undo can change the top card while the previous swipe animates out.
                    if (ui.stage is DeclutterStage.Deck && ui.deckQueue.firstOrNull()?.packageName == shown) {
                        decide(decision)
                    }
                }
            },
            onUndo = ::undoDecision,
            onJumpToSummary = { ui = DeclutterEngine.toSummary(ui) },
            onBackToOverview = {
                val refreshAfterDone = ui.stage is DeclutterStage.Done
                ui = ui.copy(stage = DeclutterStage.Overview, removalEntries = emptyList(), history = emptyList())
                if (refreshAfterDone) reload()
            },
            onBackToDeck = {
                if (ui.deckQueue.isNotEmpty()) {
                    ui = ui.copy(stage = DeclutterStage.Deck())
                } else {
                    undoDecision()
                }
            },
            onToggleSummaryItem = { pkg -> ui = DeclutterEngine.toggleSummaryItem(ui, pkg) },
            onToggleBackupApks = { on -> ui = ui.copy(backupApksFirst = on) },
            onConfirmRemove = ::beginRemoval,
            onStopRemoving = { ui = ui.copy(removingStopRequested = true) },
            onTryTool = { toolId -> DeclutterLoader.openUltimateTool(app, context, toolId) },
            onBackupSingleApk = ::backupSingleApk,
            onAcceptMissing = { pkg -> scope.launch { app.pluckReplacements.accept(pkg) } },
            onRevokeAccepted = { pkg -> scope.launch { app.pluckReplacements.revoke(pkg) } },
            onReinstall = { pkg -> DeclutterLoader.openReinstall(context, pkg) },
            onOpenKeptList = { ui = ui.copy(keptSheetOpen = true) },
            onCloseKeptList = { ui = ui.copy(keptSheetOpen = false) },
            onUnkeep = { pkg ->
                if (!app.declutterKept.unkeepDurable(pkg)) ui = ui.copy(bannerMessage = "Could not update the Kept list.")
            },
            onClearKept = {
                if (!app.declutterKept.clearDurable()) ui = ui.copy(bannerMessage = "Could not clear the Kept list.")
            },
            onOpenPluck = { app.tools.firstOrNull { it.id == "pluck" }?.let { app.shell.open(it) } },
            onDismissBanner = { ui = ui.copy(bannerMessage = null) },
        )
    }
}

/**
 * Pure stateless UI surface for Declutter.
 * Renders Overview, Review Deck, Summary, Removing, and Done stages, plus the Kept list sheet.
 * Used directly by [DeclutterScreen] and by Roborazzi screenshot tests (`DeclutterShotsTest`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeclutterContent(
    state: DeclutterUiState,
    onExit: () -> Unit,
    onRefresh: () -> Unit = {},
    onAllowUsageAccess: () -> Unit = {},
    onStartReview: (DeclutterPile?) -> Unit = {},
    onDecide: (DeckDecision) -> Unit = {},
    onUndo: () -> Unit = {},
    onJumpToSummary: () -> Unit = {},
    onBackToOverview: () -> Unit = {},
    onBackToDeck: () -> Unit = {},
    onToggleSummaryItem: (String) -> Unit = {},
    onToggleBackupApks: (Boolean) -> Unit = {},
    onConfirmRemove: () -> Unit = {},
    onStopRemoving: () -> Unit = {},
    onTryTool: (String) -> Unit = {},
    onBackupSingleApk: (DeclutterCandidate) -> Unit = {},
    onAcceptMissing: (String) -> Unit = {},
    onRevokeAccepted: (String) -> Unit = {},
    onReinstall: (String) -> Unit = {},
    onOpenKeptList: () -> Unit = {},
    onCloseKeptList: () -> Unit = {},
    onUnkeep: (String) -> Unit = {},
    onClearKept: () -> Unit = {},
    onOpenPluck: () -> Unit = {},
    onDismissBanner: () -> Unit = {},
    showShellActions: Boolean = true,
) {
    val look = LocalLook.current
    val lightTick = rememberLightTick()
    val compact = LocalConfiguration.current.screenWidthDp < 380

    DeskBackdrop {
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
                    navigationIcon = {
                        when (state.stage) {
                            DeclutterStage.Overview -> ToolBackButton(onExit)
                            is DeclutterStage.Deck, DeclutterStage.Done -> IconButton(onClick = { lightTick(); onBackToOverview() }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to Declutter")
                            }
                            DeclutterStage.Summary -> IconButton(onClick = { lightTick(); onBackToDeck() }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to review deck")
                            }
                            DeclutterStage.Removing -> IconButton(onClick = { lightTick(); onStopRemoving() }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Stop after current app")
                            }
                        }
                    },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val titleText = when (val stage = state.stage) {
                                DeclutterStage.Overview -> "Declutter"
                                is DeclutterStage.Deck -> stage.pileFilter?.title ?: "Review deck"
                                DeclutterStage.Summary -> "Summary"
                                DeclutterStage.Removing -> "Removing"
                                DeclutterStage.Done -> "Done"
                            }
                            Text(
                                titleText,
                                color = look.fg,
                                fontFamily = look.face,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (state.stage is DeclutterStage.Overview && !compact) {
                                DeclutterTag("DESK", look.pulse)
                            }
                        }
                    },
                    actions = {
                        when (state.stage) {
                            DeclutterStage.Overview -> {
                                IconButton(onClick = { lightTick(); onRefresh() }, enabled = !state.loading) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Scan again")
                                }
                                if (showShellActions) ShellActions()
                            }
                            is DeclutterStage.Deck -> {
                                IconButton(
                                    onClick = { lightTick(); onUndo() },
                                    enabled = state.history.isNotEmpty(),
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.Undo,
                                        contentDescription = "Undo last decision",
                                        tint = if (state.history.isNotEmpty()) look.fg else look.dim.copy(alpha = 0.4f),
                                    )
                                }
                                if (state.queuedRemoveCandidates.isNotEmpty()) {
                                    Box(
                                        Modifier
                                            .padding(end = 10.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(look.hazard.copy(alpha = 0.16f))
                                            .border(1.dp, look.hazard.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                            .clickable(role = Role.Button) { lightTick(); onJumpToSummary() }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            "Review (${state.queuedRemoveCandidates.size})",
                                            color = look.hazard,
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                            DeclutterStage.Done -> if (state.removalEntries.isEmpty() && state.history.isNotEmpty()) {
                                IconButton(onClick = onUndo) {
                                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo last decision")
                                }
                            }
                            else -> Unit
                        }
                    },
                )
            },
        ) { pad ->
            Column(Modifier.fillMaxSize().padding(pad)) {
                state.bannerMessage?.let { msg ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = if (compact) 12.dp else 16.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(look.pulse.copy(alpha = 0.14f))
                            .border(1.dp, look.pulse.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(msg, Modifier.weight(1f), color = look.fg, fontSize = 12.sp, fontFamily = look.face)
                        IconButton(onClick = onDismissBanner, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = look.dim, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                when (state.stage) {
                    DeclutterStage.Overview -> OverviewStage(
                        state = state,
                        compact = compact,
                        onAllowUsageAccess = onAllowUsageAccess,
                        onStartReview = onStartReview,
                        onTryTool = onTryTool,
                        onBackupSingleApk = onBackupSingleApk,
                        onAcceptMissing = onAcceptMissing,
                        onRevokeAccepted = onRevokeAccepted,
                        onOpenKeptList = onOpenKeptList,
                        onOpenPluck = onOpenPluck,
                    )
                    is DeclutterStage.Deck -> DeckStage(
                        state = state,
                        compact = compact,
                        onDecide = onDecide,
                        onTryTool = onTryTool,
                        onBackupSingleApk = onBackupSingleApk,
                        onAcceptMissing = onAcceptMissing,
                        onRevokeAccepted = onRevokeAccepted,
                    )
                    DeclutterStage.Summary -> SummaryStage(
                        state = state,
                        compact = compact,
                        onToggleItem = onToggleSummaryItem,
                        onToggleBackup = onToggleBackupApks,
                        onConfirmRemove = onConfirmRemove,
                        onBackToDeck = onBackToDeck,
                    )
                    DeclutterStage.Removing -> RemovingStage(
                        state = state,
                        compact = compact,
                        onStop = onStopRemoving,
                    )
                    DeclutterStage.Done -> DoneStage(
                        state = state,
                        compact = compact,
                        onReinstall = onReinstall,
                        onOpenKeptList = onOpenKeptList,
                        onDone = onBackToOverview,
                    )
                }
            }
        }
    }

    if (state.keptSheetOpen) {
        KeptAppsSheet(
            kept = state.overview.activeKept,
            nowMs = state.nowMs,
            onUnkeep = onUnkeep,
            onClearAll = onClearKept,
            onDismiss = onCloseKeptList,
        )
    }
}

// ───────────────────────────── Stage 1: Overview ─────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverviewStage(
    state: DeclutterUiState,
    compact: Boolean,
    onAllowUsageAccess: () -> Unit,
    onStartReview: (DeclutterPile?) -> Unit,
    onTryTool: (String) -> Unit,
    onBackupSingleApk: (DeclutterCandidate) -> Unit,
    onAcceptMissing: (String) -> Unit,
    onRevokeAccepted: (String) -> Unit,
    onOpenKeptList: () -> Unit,
    onOpenPluck: () -> Unit,
) {
    val look = LocalLook.current
    val lightTick = rememberLightTick()
    val padH = if (compact) 12.dp else 16.dp
    val overview = state.overview

    if (state.loading && overview.allCandidates.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(color = look.pulse)
                Text("Reading installed apps on this phone…", color = look.fg, fontFamily = look.face, fontSize = 14.sp)
                Text("Everything stays local. Nothing is uninstalled without your confirmation.", color = look.dim, fontFamily = look.face, fontSize = 12.sp)
            }
        }
        return
    }

    val totalApps = overview.allCandidates.size
    val anyApkOnly = overview.allCandidates.any { it.size.source == SizeSource.ApkOnly }
    val vesselFill = if (totalApps == 0) 0f else (totalApps.toFloat() / 12f).coerceIn(0.18f, 0.85f)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = padH, end = padH, top = 6.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Hero card with filling vessel + Start review CTA.
        item("hero") {
            IndexCardSurface(
                headerTag = "DECLUTTER BRIEFING",
                headerCounter = if (totalApps == 0) "CLEAR" else "$totalApps TO REVIEW",
                accent = if (totalApps == 0) look.ok else look.pulse,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    FreedSpaceVessel(
                        fillFraction = vesselFill,
                        accent = if (totalApps == 0) look.ok else look.pulse,
                        description = if (totalApps == 0) "No apps waiting to declutter" else "$totalApps apps, about ${formatBytes(overview.totalPotentialBytes)} across both piles",
                        width = if (compact) 48.dp else 56.dp,
                        height = if (compact) 66.dp else 76.dp,
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            if (totalApps == 0) "Desk is clear" else "$totalApps app${if (totalApps == 1) "" else "s"} to look over",
                            color = look.fg,
                            fontFamily = look.face,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (compact) 19.sp else 21.sp,
                        )
                        Text(
                            if (totalApps == 0) {
                                if (state.usageKnown) "Nothing idle for 30+ days or duplicated by an Ultimate tool."
                                else "No replaceable apps found yet."
                            } else {
                                "About ${formatBytes(overview.totalPotentialBytes)}" + if (anyApkOnly) " (APK size where app data is unavailable)" else " across app + data"
                            },
                            color = look.dim,
                            fontFamily = look.face,
                            fontSize = 13.sp,
                        )
                    }
                }
                if (totalApps > 0) {
                    DeclutterPrimaryButton(
                        text = "Start review ($totalApps)",
                        onClick = { lightTick(); onStartReview(null) },
                        modifier = Modifier.fillMaxWidth(),
                        leading = { Icon(Icons.Rounded.PlayArrow, null, tint = if (look.light) Color.White else Color(0xFF070B10), modifier = Modifier.size(18.dp)) },
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DeclutterOutlinedButton(
                        text = "Kept list (${overview.activeKept.size})",
                        onClick = { lightTick(); onOpenKeptList() },
                        tint = look.ok,
                        leading = { Icon(Icons.Rounded.Bookmark, null, tint = look.ok, modifier = Modifier.size(16.dp)) },
                    )
                    DeclutterOutlinedButton(
                        text = "Trackers & APKs",
                        onClick = { lightTick(); onOpenPluck() },
                        tint = look.dim,
                        leading = { Icon(Icons.Rounded.Radar, null, tint = look.dim, modifier = Modifier.size(16.dp)) },
                    )
                }
            }
        }

        // Pile 1: Not used (with honest Usage access gate when off).
        item("pile-not-used") {
            val amber = declutterAmber(look)
            IndexCardSurface(
                headerTag = "PILE 01 · NOT USED",
                headerCounter = if (state.usageKnown) "${overview.notUsed.size} APPS" else if (state.usageAccess) "NO HISTORY" else "USAGE OFF",
                accent = amber,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PileGlyph(DeclutterGlyphKind.NotUsed, amber, size = 30.dp)
                    Column(Modifier.weight(1f)) {
                        Text("Not used", color = look.fg, fontFamily = look.face, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        Text(
                            if (state.usageKnown) {
                                if (overview.notUsed.isEmpty()) "Everything installed was opened in the last 30 days."
                                else "${overview.notUsed.size} app${if (overview.notUsed.size == 1) "" else "s"} · ${formatBytes(overview.notUsedBytes)}"
                            } else {
                                "Needs Usage access — nothing offered from usage without it."
                            },
                            color = look.dim,
                            fontFamily = look.face,
                            fontSize = 12.sp,
                        )
                    }
                }
                if (!state.usageAccess) {
                    Text(
                        "To see when apps were last opened and measure app + data sizes, allow Usage access. Everything stays on this phone.",
                        color = look.dim,
                        fontFamily = look.face,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                    DeclutterPrimaryButton(
                        text = "Allow usage access",
                        onClick = { lightTick(); onAllowUsageAccess() },
                        accent = amber,
                        modifier = Modifier.fillMaxWidth(),
                        leading = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = if (look.light) Color.White else Color(0xFF070B10), modifier = Modifier.size(16.dp)) },
                    )
                } else if (!state.usageKnown) {
                    Text(
                        "Usage access is on, but Android has not recorded app usage history yet. Check back after using your phone.",
                        color = look.dim,
                        fontFamily = look.face,
                        fontSize = 12.sp,
                    )
                } else if (overview.notUsed.isNotEmpty()) {
                    overview.notUsed.take(3).forEach { c ->
                        CompactPreviewRow(c)
                    }
                    if (overview.notUsed.size > 3) {
                        Text(
                            "+ ${overview.notUsed.size - 3} more in this pile",
                            color = look.dim,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                        )
                    }
                    DeclutterOutlinedButton(
                        text = "Review Not used (${overview.notUsed.size})",
                        onClick = { lightTick(); onStartReview(DeclutterPile.NotUsed) },
                        tint = amber,
                        modifier = Modifier.fillMaxWidth(),
                        leading = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = amber, modifier = Modifier.size(18.dp)) },
                    )
                }
            }
        }

        // Pile 2: Ultimate already does this.
        item("pile-replaceable") {
            IndexCardSurface(
                headerTag = "PILE 02 · ULTIMATE ALREADY DOES THIS",
                headerCounter = "${overview.replaceable.size} APPS",
                accent = look.pulse,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PileGlyph(DeclutterGlyphKind.Replaceable, look.pulse, size = 30.dp)
                    Column(Modifier.weight(1f)) {
                        Text("Ultimate already does this", color = look.fg, fontFamily = look.face, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        Text(
                            if (overview.replaceable.isEmpty()) "No installed apps match a built-in replacement right now."
                            else "${overview.replaceable.size} app${if (overview.replaceable.size == 1) "" else "s"} · ${formatBytes(overview.replaceableBytes)}" +
                                if (overview.replaceable.any { it.size.source == SizeSource.ApkOnly }) " (APK size only)" else "",
                            color = look.dim,
                            fontFamily = look.face,
                            fontSize = 12.sp,
                        )
                    }
                }
                if (overview.replaceable.isNotEmpty()) {
                    overview.replaceable.take(3).forEach { c ->
                        ReplaceableOverviewRow(
                            candidate = c,
                            isBackingUp = state.backupBusyPackage == c.packageName,
                            isBackedUp = c.packageName in state.backedUpPackages,
                            onTryTool = onTryTool,
                            onBackupSingleApk = onBackupSingleApk,
                            onAcceptMissing = onAcceptMissing,
                            onRevokeAccepted = onRevokeAccepted,
                        )
                    }
                    if (overview.replaceable.size > 3) {
                        Text(
                            "+ ${overview.replaceable.size - 3} more replaceable apps",
                            color = look.dim,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                        )
                    }
                    DeclutterOutlinedButton(
                        text = "Review replaceable (${overview.replaceable.size})",
                        onClick = { lightTick(); onStartReview(DeclutterPile.Replaceable) },
                        tint = look.pulse,
                        modifier = Modifier.fillMaxWidth(),
                        leading = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = look.pulse, modifier = Modifier.size(18.dp)) },
                    )
                }
            }
        }

        // Honest footer: no RAM cleaning / speed boost claims, no silent uninstalls.
        item("honesty-footer") {
            Text(
                "Android always asks before removing any app. Sizes show app + data when available, or APK size only otherwise — cache is never counted twice. Notes apps are never suggested as replaceable.",
                color = look.dim,
                fontFamily = look.face,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun CompactPreviewRow(candidate: DeclutterCandidate) {
    val look = LocalLook.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(declutterCardElevatedBg(look))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(candidate.packageName, size = 34.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    candidate.label,
                    color = look.fg,
                    fontFamily = look.face,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (candidate.precious) DeclutterTag("CAREFUL", look.hazard)
                else if (candidate.notesApp) DeclutterTag("NOTES", declutterAmber(look))
            }
            Text(
                candidate.reason,
                color = look.dim,
                fontFamily = look.face,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(formatBytes(candidate.size.totalBytes), style = MonoNum, color = look.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            if (candidate.size.source == SizeSource.ApkOnly) {
                Text("APK only", color = look.dim, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReplaceableOverviewRow(
    candidate: DeclutterCandidate,
    isBackingUp: Boolean,
    isBackedUp: Boolean,
    onTryTool: (String) -> Unit,
    onBackupSingleApk: (DeclutterCandidate) -> Unit,
    onAcceptMissing: (String) -> Unit,
    onRevokeAccepted: (String) -> Unit,
) {
    val look = LocalLook.current
    val rep = candidate.replacement ?: return
    val toolName = Replacements.toolName(rep.replacement.toolId)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(declutterCardElevatedBg(look))
            .border(1.dp, look.grid.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(candidate.packageName, size = 36.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(candidate.label, color = look.fg, fontFamily = look.face, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Covered by ${rep.via}", color = look.pulse, fontFamily = look.face, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(formatBytes(candidate.size.totalBytes), style = MonoNum, color = look.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(candidate.size.label, color = look.dim, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
            }
        }
        if (rep.replacement.missing.isNotEmpty() && !rep.accepted) {
            Text("Not in $toolName yet:", color = declutterAmber(look), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            rep.replacement.missing.take(2).forEach { m ->
                Text("• $m", color = look.dim, fontSize = 11.sp, lineHeight = 15.sp)
            }
            if (rep.replacement.missing.size > 2) {
                Text("• +${rep.replacement.missing.size - 2} more in review deck", color = look.dim, fontSize = 11.sp)
            }
        } else if (rep.accepted && rep.replacement.missing.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DeclutterTag("ACCEPTED", look.ok)
                Text(
                    "Undo",
                    color = look.pulse,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clickable { onRevokeAccepted(candidate.packageName) }.padding(4.dp),
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            DeclutterOutlinedButton(
                text = "Try $toolName first",
                onClick = { onTryTool(rep.replacement.toolId) },
                tint = look.pulse,
                leading = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = look.pulse, modifier = Modifier.size(14.dp)) },
            )
            DeclutterOutlinedButton(
                text = when {
                    isBackingUp -> "Backing up…"
                    isBackedUp -> "APK backed up"
                    else -> "Back up APK first"
                },
                onClick = { onBackupSingleApk(candidate) },
                enabled = !isBackingUp && !isBackedUp && candidate.appItem != null,
                tint = if (isBackedUp) look.ok else look.dim,
                leading = {
                    Icon(
                        if (isBackedUp) Icons.Rounded.Check else Icons.Rounded.Download,
                        null,
                        tint = if (isBackedUp) look.ok else look.dim,
                        modifier = Modifier.size(14.dp),
                    )
                },
            )
            if (rep.replacement.missing.isNotEmpty() && !rep.accepted) {
                DeclutterOutlinedButton(
                    text = "I don't need those",
                    onClick = { onAcceptMissing(candidate.packageName) },
                    tint = look.ok,
                )
            }
        }
    }
}

// ───────────────────────────── Stage 2: Review Deck ─────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeckStage(
    state: DeclutterUiState,
    compact: Boolean,
    onDecide: (DeckDecision) -> Unit,
    onTryTool: (String) -> Unit,
    onBackupSingleApk: (DeclutterCandidate) -> Unit,
    onAcceptMissing: (String) -> Unit,
    onRevokeAccepted: (String) -> Unit,
) {
    val look = LocalLook.current
    val motion = motionOn()
    val lightTick = rememberLightTick()
    val scope = rememberCoroutineScope()
    val padH = if (compact) 12.dp else 16.dp
    val top = state.deckQueue.firstOrNull()

    if (top == null) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PileGlyph(DeclutterGlyphKind.ClearDesk, look.ok, size = 44.dp)
                Text("All cards sorted", color = look.fg, fontFamily = look.face, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
        }
        return
    }

    val cardIndex = (state.deckTotal - state.deckQueue.size + 1).coerceIn(1, state.deckTotal.coerceAtLeast(1))
    val totalPoolBytes = (state.overview.totalPotentialBytes).coerceAtLeast(1L)
    val queuedBytes = state.queuedRemoveBytes
    val vesselFill = if (queuedBytes <= 0L) 0f else (queuedBytes.toFloat() / totalPoolBytes.toFloat()).coerceIn(0.08f, 1f)

    // Gesture state keyed to the top card so each new card starts cleanly centered.
    val dx = remember(top.packageName) { Animatable(0f) }
    val dy = remember(top.packageName) { Animatable(0f) }
    var rawDx by remember(top.packageName) { mutableFloatStateOf(0f) }
    var rawDy by remember(top.packageName) { mutableFloatStateOf(0f) }
    var cardWidth by remember { mutableFloatStateOf(1f) }
    var cardHeight by remember { mutableFloatStateOf(1f) }
    var committing by remember(top.packageName) { mutableStateOf(false) }

    fun commitDecision(decision: DeckDecision) {
        if (committing) return
        committing = true
        lightTick()
        // Never defer a Keep to the end of a cancellable exit animation.
        if (!motion || decision == DeckDecision.Keep) {
            onDecide(decision)
            committing = false
            if (decision == DeckDecision.Keep) scope.launch { dx.snapTo(0f) }
            return
        }
        scope.launch {
            if (decision == DeckDecision.Remove) dx.animateTo(-cardWidth * 1.35f, tween(200))
            else dy.animateTo(-cardHeight * 1.15f, tween(200))
            onDecide(decision)
        }
    }

    // Nested-scroll bridge for swipe-up (Later): lets tall cards scroll first; once at the bottom
    // (or when a card doesn't scroll), continued upward drag lifts the card and commits Later past threshold.
    val laterNestedScroll = remember(top.packageName, motion) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || committing) return Offset.Zero
                val consumedY = LaterSwipeMath.preScrollConsumeY(rawDy, available.y)
                if (consumedY == 0f) return Offset.Zero
                rawDy = (rawDy + consumedY).coerceAtMost(0f)
                scope.launch { dy.snapTo(rawDy) }
                return Offset(0f, consumedY)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || committing) return Offset.Zero
                val consumedY = LaterSwipeMath.postScrollConsumeY(rawDy, available.y)
                if (consumedY == 0f) return Offset.Zero
                rawDy = (rawDy + consumedY).coerceAtMost(0f)
                scope.launch { dy.snapTo(rawDy) }
                return Offset(0f, consumedY)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (committing || rawDy >= 0f) return Velocity.Zero
                if (LaterSwipeMath.shouldCommitLater(rawDy, cardHeight, available.y)) {
                    commitDecision(DeckDecision.Later)
                    return available
                }
                rawDy = 0f
                if (motion) {
                    dy.animateTo(0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium))
                } else {
                    dy.snapTo(0f)
                }
                return available
            }
        }
    }

    val horizFrac = (dx.value / cardWidth.coerceAtLeast(1f)).coerceIn(-1f, 1f)
    val upFrac = ((-dy.value) / cardHeight.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val filingLeft = abs(dx.value) >= abs(dy.value) && dx.value < 0f
    val keepingRight = abs(dx.value) >= abs(dy.value) && dx.value > 0f
    val deferringUp = dy.value < 0f && abs(dy.value) > abs(dx.value)

    Column(
        Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(horizontal = padH, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
    ) {
        // Telemetry bar: card index, progress, and live filling freed-space vessel.
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(declutterCardBg(look))
                .border(1.dp, look.grid, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FreedSpaceVessel(
                fillFraction = vesselFill,
                accent = if (queuedBytes > 0L) look.hazard else look.pulse,
                description = "Queued to free: ${formatBytes(queuedBytes)}",
                width = 34.dp,
                height = 44.dp,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (queuedBytes > 0L) "${state.queuedRemoveCandidates.size} filed · about ${formatBytes(queuedBytes)}"
                        else "Swipe left to remove · right to keep · up for later",
                        color = if (queuedBytes > 0L) look.fg else look.dim,
                        fontFamily = look.face,
                        fontSize = if (compact) 11.sp else 12.sp,
                        fontWeight = if (queuedBytes > 0L) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "%02d / %02d".format(cardIndex, state.deckTotal.coerceAtLeast(1)),
                        style = MonoNum,
                        color = look.pulse,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                GooeyProgress(
                    progress = { (cardIndex - 1).toFloat() / state.deckTotal.coerceAtLeast(1) },
                    modifier = Modifier.fillMaxWidth().height(5.dp),
                    color = look.pulse,
                    trackColor = look.grid,
                    live = false,
                )
            }
        }

        // Desk stack area: left-edge filing slot + peeking cards + active draggable index card.
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            // Left-edge filing slot that illuminates as a card is filed away to the left.
            val fileGlow = if (filingLeft) abs(horizFrac).coerceIn(0f, 1f) else 0f
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .width(if (fileGlow > 0.05f) 8.dp else 3.dp)
                    .fillMaxHeight(0.72f)
                    .clip(RoundedCornerShape(4.dp))
                    .background(look.hazard.copy(alpha = 0.15f + 0.75f * fileGlow)),
            )

            // Peeking card #3 (bottom of desk stack).
            state.deckQueue.getOrNull(2)?.let {
                Box(
                    Modifier
                        .fillMaxWidth(0.92f)
                        .fillMaxHeight(0.92f)
                        .graphicsLayer {
                            translationY = 14.dp.toPx()
                            rotationZ = if (motion) 1.5f else 0f
                            alpha = 0.45f
                        }
                        .clip(RoundedCornerShape(18.dp))
                        .background(declutterCardStackBg(look))
                        .border(1.dp, look.grid.copy(alpha = 0.5f), RoundedCornerShape(18.dp)),
                )
            }

            // Peeking card #2.
            state.deckQueue.getOrNull(1)?.let { next ->
                Box(
                    Modifier
                        .fillMaxWidth(0.96f)
                        .fillMaxHeight(0.95f)
                        .graphicsLayer {
                            translationY = 7.dp.toPx()
                            rotationZ = if (motion) -1.2f else 0f
                            alpha = 0.72f
                        }
                        .clip(RoundedCornerShape(18.dp))
                        .background(declutterCardStackBg(look))
                        .border(1.dp, look.grid.copy(alpha = 0.75f), RoundedCornerShape(18.dp))
                        .padding(14.dp),
                ) {
                    Text(
                        next.label,
                        color = look.dim.copy(alpha = 0.55f),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Active top index card.
            val cardDescription = buildString {
                append("${top.label}, ${formatBytes(top.size.totalBytes)} (${top.size.label}), ${top.lastOpenedLabel}. ${top.reason}.")
                if (top.precious) append(" Careful: may hold codes, messages or money you can't get back.")
                if (top.notesApp) append(" Notes app: may hold personal notes.")
            }

            Box(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.96f)
                    .onSizeChanged {
                        cardWidth = it.width.toFloat().coerceAtLeast(1f)
                        cardHeight = it.height.toFloat().coerceAtLeast(1f)
                    }
                    .graphicsLayer {
                        translationX = dx.value
                        translationY = dy.value
                        rotationZ = if (motion) horizFrac * 10f else 0f
                        // Slight compression as card files into the left tray.
                        val s = if (filingLeft && motion) (1f - abs(horizFrac) * 0.05f) else 1f
                        scaleX = s
                        scaleY = s
                    }
                    .semantics {
                        contentDescription = cardDescription
                        customActions = listOf(
                            CustomAccessibilityAction("Keep for 90 days") { commitDecision(DeckDecision.Keep); true },
                            CustomAccessibilityAction("Queue for removal") { commitDecision(DeckDecision.Remove); true },
                            CustomAccessibilityAction("Decide later") { commitDecision(DeckDecision.Later); true },
                        )
                    }
                    .nestedScroll(laterNestedScroll)
                    .pointerInput(top.packageName) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                rawDx = dx.value
                            },
                            onDragEnd = {
                                if (committing) return@detectHorizontalDragGestures
                                when {
                                    rawDx > cardWidth * 0.25f -> commitDecision(DeckDecision.Keep)
                                    rawDx < -cardWidth * 0.25f -> commitDecision(DeckDecision.Remove)
                                    else -> {
                                        rawDx = 0f
                                        scope.launch {
                                            if (motion) {
                                                dx.animateTo(0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium))
                                            } else {
                                                dx.snapTo(0f)
                                            }
                                        }
                                    }
                                }
                            },
                            onDragCancel = {
                                rawDx = 0f
                                scope.launch { dx.snapTo(0f) }
                            },
                        ) { change, dragAmount ->
                            if (committing) return@detectHorizontalDragGestures
                            change.consume()
                            rawDx += dragAmount
                            scope.launch { dx.snapTo(rawDx) }
                        }
                    },
            ) {
                DeckIndexCard(
                    candidate = top,
                    cardNumber = "%02d / %02d".format(cardIndex, state.deckTotal.coerceAtLeast(1)),
                    compact = compact,
                    isBackingUp = state.backupBusyPackage == top.packageName,
                    isBackedUp = top.packageName in state.backedUpPackages,
                    onTryTool = onTryTool,
                    onBackupSingleApk = onBackupSingleApk,
                    onAcceptMissing = onAcceptMissing,
                    onRevokeAccepted = onRevokeAccepted,
                )

                // Archival ink stamps during swipe.
                if (keepingRight && horizFrac > 0.08f) {
                    StampSeal(
                        label = "KEEP · 90D",
                        color = look.ok,
                        rotationDeg = if (motion) -10f else 0f,
                        alpha = (horizFrac * 2.2f).coerceAtMost(1f),
                        modifier = Modifier.align(Alignment.TopStart).padding(top = 46.dp, start = 18.dp),
                    )
                }
                if (filingLeft && abs(horizFrac) > 0.08f) {
                    StampSeal(
                        label = "FILE TO REMOVE",
                        color = look.hazard,
                        rotationDeg = if (motion) 10f else 0f,
                        alpha = (abs(horizFrac) * 2.2f).coerceAtMost(1f),
                        modifier = Modifier.align(Alignment.TopEnd).padding(top = 46.dp, end = 18.dp),
                    )
                }
                if (deferringUp && upFrac > 0.08f) {
                    StampSeal(
                        label = "LATER",
                        color = declutterAmber(look),
                        rotationDeg = 0f,
                        alpha = (upFrac * 2.6f).coerceAtMost(1f),
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp),
                    )
                }
            }
        }

        // Visible, large-target Remove / Later / Keep buttons (TalkBack & Fold cover screen friendly).
        Row(
            Modifier.fillMaxWidth().padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DeckActionButton(
                label = "Remove",
                icon = Icons.Rounded.Delete,
                color = look.hazard,
                compact = compact,
                modifier = Modifier.weight(1f),
                onClick = { commitDecision(DeckDecision.Remove) },
            )
            DeckActionButton(
                label = "Later",
                icon = Icons.Rounded.Schedule,
                color = declutterAmber(look),
                compact = compact,
                modifier = Modifier.weight(0.86f),
                onClick = { commitDecision(DeckDecision.Later) },
            )
            DeckActionButton(
                label = "Keep",
                icon = Icons.Rounded.Check,
                color = look.ok,
                compact = compact,
                modifier = Modifier.weight(1f),
                onClick = { commitDecision(DeckDecision.Keep) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeckIndexCard(
    candidate: DeclutterCandidate,
    cardNumber: String,
    compact: Boolean,
    isBackingUp: Boolean,
    isBackedUp: Boolean,
    onTryTool: (String) -> Unit,
    onBackupSingleApk: (DeclutterCandidate) -> Unit,
    onAcceptMissing: (String) -> Unit,
    onRevokeAccepted: (String) -> Unit,
) {
    val look = LocalLook.current
    val amber = declutterAmber(look)
    val pileAccent = when (candidate.primaryPile) {
        DeclutterPile.Replaceable -> look.pulse
        DeclutterPile.NotUsed -> amber
    }
    val headerTag = when {
        candidate.piles.size == 2 -> "REPLACED + NOT USED"
        candidate.primaryPile == DeclutterPile.Replaceable -> "ULTIMATE ALREADY DOES THIS"
        else -> "NOT USED"
    }

    IndexCardSurface(
        modifier = Modifier.fillMaxSize(),
        headerTag = headerTag,
        headerCounter = cardNumber,
        accent = if (candidate.precious) look.hazard else pileAccent,
        borderColor = if (candidate.precious) look.hazard.copy(alpha = 0.65f) else pileAccent.copy(alpha = 0.45f),
    ) {
        val cardScroll = remember(candidate.packageName) { ScrollState(0) }
        val bodyBg = declutterCardBg(look)
        Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(cardScroll),
            verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 12.dp),
        ) {
            // App identity row: icon, name, version, and primary size metric.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(candidate.packageName, size = if (compact) 48.dp else 56.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        candidate.label,
                        color = look.fg,
                        fontFamily = look.face,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (compact) 18.sp else 20.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        candidate.packageName,
                        color = look.dim,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Two crisp fact tiles: Size (honest source) and Last opened.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FactCell(
                    label = candidate.size.label.uppercase(),
                    value = formatBytes(candidate.size.totalBytes),
                    sub = if (candidate.size.source == SizeSource.FullStorage) {
                        "App ${formatBytes(candidate.size.appBytes)} · data ${formatBytes(candidate.size.userDataBytes)} · cache ${formatBytes(candidate.size.cacheBytes)}"
                    } else {
                        "Allow Usage access for data size"
                    },
                    accent = pileAccent,
                    modifier = Modifier.weight(1f),
                )
                FactCell(
                    label = "LAST OPENED",
                    value = candidate.lastOpenedLabel,
                    sub = if (candidate.atLeast) "60-day history window" else "",
                    accent = if (candidate.idleDays != null) amber else look.dim,
                    modifier = Modifier.weight(1f),
                )
            }

            // Plain reason + optional tracker badge.
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(declutterCardElevatedBg(look))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("WHY IT'S HERE", color = look.dim, fontFamily = FontFamily.Monospace, fontSize = 10.sp, letterSpacing = 1.sp)
                Text(candidate.reason, color = look.fg, fontFamily = look.face, fontSize = 14.sp, lineHeight = 20.sp)
                val trackers = candidate.trackerCount
                if (trackers != null) {
                    val ads = candidate.adSdkCount ?: 0
                    val trackerText = when {
                        trackers == 0 -> "Pluck scan: no ad/tracker SDKs found"
                        ads > 0 -> "Pluck scan: $trackers tracker SDK${if (trackers == 1) "" else "s"} ($ads ad SDK${if (ads == 1) "" else "s"})"
                        else -> "Pluck scan: $trackers tracker SDK${if (trackers == 1) "" else "s"}"
                    }
                    DeclutterTag(trackerText, if (ads > 0) look.hazard else look.dim)
                }
            }

            // Precious app warning (authenticators, wallets, banks, Signal, etc.).
            if (candidate.precious) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(look.hazard.copy(alpha = 0.14f))
                        .border(1.dp, look.hazard.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Rounded.Warning, contentDescription = "Precious app warning", tint = look.hazard, modifier = Modifier.size(20.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Check carefully before removing", color = look.hazard, fontWeight = FontWeight.Bold, fontSize = 13.sp, fontFamily = look.face)
                        Text(
                            "This looks like an authenticator, wallet, bank or private messenger. It may hold codes, messages or money you can't get back by reinstalling.",
                            color = look.fg.copy(alpha = 0.9f),
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            fontFamily = look.face,
                        )
                    }
                }
            } else if (candidate.notesApp) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(amber.copy(alpha = 0.12f))
                        .border(1.dp, amber.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Rounded.Shield, contentDescription = "Notes app caution", tint = amber, modifier = Modifier.size(20.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Notes app", color = amber, fontWeight = FontWeight.Bold, fontSize = 13.sp, fontFamily = look.face)
                        Text(
                            "Shown only because it hasn't been opened recently — never preselected. Make sure your notes are backed up before removing.",
                            color = look.fg.copy(alpha = 0.9f),
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            fontFamily = look.face,
                        )
                    }
                }
            }

            // Replacement details block: Ultimate tool, honest missing list, Try it first, Back up APK first.
            candidate.replacement?.let { rep ->
                val toolName = Replacements.toolName(rep.replacement.toolId)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(look.pulse.copy(alpha = if (look.light) 0.08f else 0.10f))
                        .border(1.dp, look.pulse.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("REPLACEMENT", color = look.pulse, fontFamily = FontFamily.Monospace, fontSize = 10.sp, letterSpacing = 1.sp)
                        DeclutterTag(
                            if (rep.safe) "READY" else "CHECK FIRST",
                            if (rep.safe) look.ok else amber,
                        )
                    }
                    Text(rep.via, color = look.fg, fontFamily = look.face, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    rep.replacement.note?.let { note ->
                        Text(note, color = look.dim, fontFamily = look.face, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                    if (rep.replacement.missing.isNotEmpty() && !rep.accepted) {
                        // Collapsed by default so the card's actions stay in view; the count keeps the gap visible.
                        var showMissing by remember(candidate.packageName) { mutableStateOf(false) }
                        val missingCount = rep.replacement.missing.size
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(amber.copy(alpha = 0.10f))
                                .border(1.dp, amber.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button) { showMissing = !showMissing }
                                .semantics {
                                    stateDescription = if (showMissing) "Expanded" else "Collapsed"
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "What $toolName doesn't do ($missingCount)",
                                color = amber,
                                fontFamily = look.face,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                if (showMissing) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = amber,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        if (showMissing) {
                            rep.replacement.missing.forEach { m ->
                                Text("• $m", color = look.fg.copy(alpha = 0.88f), fontFamily = look.face, fontSize = 12.sp, lineHeight = 17.sp)
                            }
                        }
                    } else if (rep.accepted && rep.replacement.missing.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("You marked what's missing as not needed.", color = look.dim, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            Text(
                                "Undo",
                                color = look.pulse,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable { onRevokeAccepted(candidate.packageName) }.padding(4.dp),
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        DeclutterOutlinedButton(
                            text = "Try it first",
                            onClick = { onTryTool(rep.replacement.toolId) },
                            tint = look.pulse,
                            leading = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = look.pulse, modifier = Modifier.size(15.dp)) },
                        )
                        DeclutterOutlinedButton(
                            text = when {
                                isBackingUp -> "Backing up…"
                                isBackedUp -> "APK backed up"
                                else -> "Back up APK first"
                            },
                            onClick = { onBackupSingleApk(candidate) },
                            enabled = !isBackingUp && !isBackedUp && candidate.appItem != null,
                            tint = if (isBackedUp) look.ok else look.fg,
                            leading = {
                                Icon(
                                    if (isBackedUp) Icons.Rounded.Check else Icons.Rounded.Download,
                                    null,
                                    tint = if (isBackedUp) look.ok else look.fg,
                                    modifier = Modifier.size(15.dp),
                                )
                            },
                        )
                        if (rep.replacement.missing.isNotEmpty() && !rep.accepted) {
                            DeclutterOutlinedButton(
                                text = "I don't need those",
                                onClick = { onAcceptMissing(candidate.packageName) },
                                tint = look.ok,
                            )
                        }
                    }
                }
            }
            // Room so the last row can scroll clear of the fade below.
            Spacer(Modifier.height(20.dp))
        }

        // Scroll cue: fade the bottom edge and say there's more, so nothing looks cut off mid-line.
        if (cardScroll.canScrollForward) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(44.dp)
                    .background(Brush.verticalGradient(listOf(bodyBg.copy(alpha = 0f), bodyBg.copy(alpha = 0.92f), bodyBg))),
                verticalArrangement = Arrangement.Bottom,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("More", color = look.dim, fontFamily = FontFamily.Monospace, fontSize = 10.sp, letterSpacing = 1.sp)
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = look.dim, modifier = Modifier.size(16.dp))
                }
            }
        }
        }
    }
}

@Composable
private fun FactCell(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val look = LocalLook.current
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(declutterCardElevatedBg(look))
            .border(1.dp, look.grid.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(label, color = accent, fontFamily = FontFamily.Monospace, fontSize = 9.sp, letterSpacing = 0.9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, color = look.fg, fontFamily = look.face, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (sub.isNotBlank()) {
            Text(sub, color = look.dim, fontFamily = look.face, fontSize = 10.sp, lineHeight = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DeckActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color,
    compact: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val look = LocalLook.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier
            .heightIn(min = 54.dp)
            .clip(shape)
            .background(color.copy(alpha = if (look.light) 0.12f else 0.16f))
            .border(1.2.dp, color.copy(alpha = 0.65f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(if (compact) 17.dp else 19.dp))
        Spacer(Modifier.width(if (compact) 4.dp else 6.dp))
        Text(
            label,
            color = look.fg,
            fontFamily = look.face,
            fontWeight = FontWeight.SemiBold,
            fontSize = if (compact) 12.sp else 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ───────────────────────────── Stage 3: Summary ─────────────────────────────

@Composable
private fun SummaryStage(
    state: DeclutterUiState,
    compact: Boolean,
    onToggleItem: (String) -> Unit,
    onToggleBackup: (Boolean) -> Unit,
    onConfirmRemove: () -> Unit,
    onBackToDeck: () -> Unit,
) {
    val look = LocalLook.current
    val lightTick = rememberLightTick()
    val padH = if (compact) 12.dp else 16.dp
    val selected = state.summaryItems.filter { it.packageName in state.summarySelected }
    val selectedBytes = selected.sumOf { it.size.totalBytes }
    val totalBatchBytes = state.summaryItems.sumOf { it.size.totalBytes }.coerceAtLeast(1L)
    val vesselFill = if (selected.isEmpty()) 0f else (selectedBytes.toFloat() / totalBatchBytes.toFloat()).coerceIn(0.08f, 1f)
    val anyApkOnly = selected.any { it.size.source == SizeSource.ApkOnly }

    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = padH, end = padH, top = 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item("summary-hero") {
                IndexCardSurface(
                    headerTag = "REMOVAL SUMMARY",
                    headerCounter = "${selected.size} OF ${state.summaryItems.size}",
                    accent = look.hazard,
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        FreedSpaceVessel(
                            fillFraction = vesselFill,
                            accent = look.hazard,
                            description = DeclutterEngine.summaryHeadline(selected),
                            width = 50.dp,
                            height = 68.dp,
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                keepSegmentsTogether(DeclutterEngine.summaryHeadline(selected)),
                                color = look.fg,
                                fontFamily = look.face,
                                fontWeight = FontWeight.Bold,
                                fontSize = if (compact) 17.sp else 19.sp,
                            )
                            Text(
                                if (anyApkOnly) "Some sizes are APK size only (Usage access is off). Uncheck any app you want to keep."
                                else "Uncheck any app you changed your mind about before continuing.",
                                color = look.dim,
                                fontFamily = look.face,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }

            item("backup-toggle") {
                IndexCardSurface {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Back up APKs first", color = look.fg, fontFamily = look.face, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Text(
                                "Saves installable APK files to Downloads/Pluck using Pluck before asking Android to uninstall each app.",
                                color = look.dim,
                                fontFamily = look.face,
                                fontSize = 12.sp,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        GooeySwitch(checked = state.backupApksFirst, onCheckedChange = onToggleBackup)
                    }
                }
            }

            items(state.summaryItems, key = { it.packageName }) { item ->
                val checked = item.packageName in state.summarySelected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(declutterCardBg(look))
                        .border(1.dp, if (checked) look.hazard.copy(alpha = 0.45f) else look.grid, RoundedCornerShape(14.dp))
                        .clickable { lightTick(); onToggleItem(item.packageName) }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = checked, onCheckedChange = { lightTick(); onToggleItem(item.packageName) })
                    AppIcon(item.packageName, size = 38.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                item.label,
                                color = if (checked) look.fg else look.dim,
                                fontFamily = look.face,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (item.packageName in state.backedUpPackages) DeclutterTag("APK SAVED", look.ok)
                        }
                        Text(item.reason, color = look.dim, fontFamily = look.face, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (item.precious) {
                            Text("Careful: may hold codes, messages or money you can't get back", color = look.hazard, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        } else if (item.notesApp) {
                            Text("Notes app: make sure your notes are backed up", color = declutterAmber(look), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(end = 6.dp)) {
                        Text(formatBytes(item.size.totalBytes), style = MonoNum, color = if (checked) look.fg else look.dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        if (item.size.source == SizeSource.ApkOnly) {
                            Text("APK only", color = look.dim, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }

        // Sticky confirmation footer.
        Column(
            Modifier
                .fillMaxWidth()
                .background(declutterCardBg(look))
                .border(1.dp, look.grid, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .padding(horizontal = padH, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DeclutterPrimaryButton(
                text = if (selected.isEmpty()) "Pick at least one app" else "Remove these (${selected.size})",
                onClick = { lightTick(); onConfirmRemove() },
                accent = look.hazard,
                enabled = selected.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
                leading = { Icon(Icons.Rounded.Delete, null, tint = if (!selected.isNotEmpty()) look.dim else if (look.light) Color.White else Color(0xFF070B10), modifier = Modifier.size(18.dp)) },
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "Android asks you to confirm each one.",
                    color = look.dim,
                    fontFamily = look.face,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "Back to deck",
                    color = look.pulse,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { lightTick(); onBackToDeck() }.padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/**
 * Lets a "A · B · C" headline wrap only after a "·", so a size like "384 MB" or a count like "2 kept"
 * never splits across lines. Screen readers still get the plain text.
 */
internal fun keepSegmentsTogether(headline: String): String =
    headline.split(" · ").joinToString(" · ") { it.replace(' ', '\u00A0') }

// ───────────────────────────── Stage 4: Removing ─────────────────────────────

@Composable
private fun RemovingStage(
    state: DeclutterUiState,
    compact: Boolean,
    onStop: () -> Unit,
) {
    val look = LocalLook.current
    val padH = if (compact) 12.dp else 16.dp
    val total = state.removalEntries.size.coerceAtLeast(1)
    val finished = state.removalEntries.count { it.status == RemovalStatus.Removed || it.status == RemovalStatus.Kept || it.status == RemovalStatus.Failed }

    LazyColumn(
        Modifier.fillMaxSize().navigationBarsPadding(),
        contentPadding = PaddingValues(start = padH, end = padH, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item("removing-header") {
            IndexCardSurface(
                headerTag = if (state.backupStatusText != null) "BACKING UP APKS" else "UNINSTALL CONFIRMATIONS",
                headerCounter = "$finished / $total",
                accent = look.pulse,
            ) {
                Text(
                    state.backupStatusText ?: "Answer Android's confirmation for each app.",
                    color = look.fg,
                    fontFamily = look.face,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                )
                GooeyProgress(
                    progress = { state.backupProgress ?: (finished.toFloat() / total) },
                    modifier = Modifier.fillMaxWidth().height(7.dp),
                    color = look.pulse,
                    trackColor = look.grid,
                    live = true,
                )
                Text(
                    "After each prompt closes, Declutter checks PackageManager directly to confirm whether the app was removed or kept.",
                    color = look.dim,
                    fontFamily = look.face,
                    fontSize = 12.sp,
                )
                DeclutterOutlinedButton(
                    text = if (state.removingStopRequested) "Stopping after this one…" else "Stop after this one",
                    onClick = onStop,
                    enabled = !state.removingStopRequested,
                    tint = look.hazard,
                )
            }
        }

        items(state.removalEntries, key = { it.candidate.packageName }) { entry ->
            RemovalOutcomeRow(entry = entry, onReinstall = null)
        }
    }
}

// ───────────────────────────── Stage 5: Done ─────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DoneStage(
    state: DeclutterUiState,
    compact: Boolean,
    onReinstall: (String) -> Unit,
    onOpenKeptList: () -> Unit,
    onDone: () -> Unit,
) {
    val look = LocalLook.current
    val lightTick = rememberLightTick()
    val padH = if (compact) 12.dp else 16.dp
    val keptInDeckCount = state.history.count { it.decision == DeckDecision.Keep }
    val summary = remember(state.removalEntries, keptInDeckCount) {
        DeclutterEngine.sessionSummary(state.removalEntries, keptInDeckCount)
    }
    val attemptedBytes = state.removalEntries.sumOf { it.candidate.size.totalBytes }.coerceAtLeast(1L)
    val vesselFill = if (summary.freedBytes <= 0L) 0f else (summary.freedBytes.toFloat() / attemptedBytes.toFloat()).coerceIn(0.15f, 1f)

    LazyColumn(
        Modifier.fillMaxSize().navigationBarsPadding(),
        contentPadding = PaddingValues(start = padH, end = padH, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item("done-hero") {
            IndexCardSurface(
                headerTag = "SESSION COMPLETE",
                headerCounter = "${summary.removedCount} REMOVED",
                accent = look.ok,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    FreedSpaceVessel(
                        fillFraction = vesselFill,
                        accent = look.ok,
                        description = DeclutterEngine.doneHeadline(summary),
                        width = if (compact) 52.dp else 60.dp,
                        height = if (compact) 70.dp else 80.dp,
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            keepSegmentsTogether(DeclutterEngine.doneHeadline(summary)),
                            color = look.fg,
                            fontFamily = look.face,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (compact) 17.sp else 20.sp,
                        )
                        Text(
                            when {
                                summary.removedCount == 0 && summary.stillInstalledCount > 0 ->
                                    "No apps were removed. Apps still installed after Android's prompt stay reviewable and aren't added to your 90-day Kept list."
                                summary.removedCount == 0 ->
                                    "No apps were removed. Apps kept in review won't be asked again for 90 days."
                                summary.stillInstalledCount > 0 ->
                                    "Apps still installed after Android's prompt aren't added to your 90-day Kept list. Tap Reinstall on any removed app if you ever want it back."
                                summary.anyApkOnlyRemoved ->
                                    "The estimate uses APK size where Usage access was off. Tap Reinstall on any app below if you ever want it back."
                                else ->
                                    "Estimated from app + data before removal. Tap Reinstall on any removed app if you ever want it back."
                            },
                            color = look.dim,
                            fontFamily = look.face,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DeclutterPrimaryButton(
                        text = "Back to Declutter",
                        onClick = { lightTick(); onDone() },
                        accent = look.ok,
                    )
                    DeclutterOutlinedButton(
                        text = "Kept list (${state.overview.activeKept.size})",
                        onClick = { lightTick(); onOpenKeptList() },
                        tint = look.pulse,
                        leading = { Icon(Icons.Rounded.Bookmark, null, tint = look.pulse, modifier = Modifier.size(16.dp)) },
                    )
                }
            }
        }

        if (state.removalEntries.isNotEmpty()) {
            item("outcomes-label") {
                Text(
                    "RESULTS PER APP",
                    color = look.dim,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    letterSpacing = 1.2.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            items(state.removalEntries, key = { it.candidate.packageName }) { entry ->
                RemovalOutcomeRow(
                    entry = entry,
                    onReinstall = if (entry.status == RemovalStatus.Removed) { { onReinstall(entry.candidate.packageName) } } else null,
                )
            }
        }
    }
}

@Composable
private fun RemovalOutcomeRow(
    entry: RemovalEntry,
    onReinstall: (() -> Unit)?,
) {
    val look = LocalLook.current
    val amber = declutterAmber(look)
    val (statusLabel, statusColor, icon) = when (entry.status) {
        RemovalStatus.Pending -> Triple("WAITING", look.dim, Icons.Rounded.Schedule)
        RemovalStatus.BackingUp -> Triple("BACKING UP", look.pulse, Icons.Rounded.Download)
        RemovalStatus.Asking -> Triple("ASKING…", amber, Icons.AutoMirrored.Rounded.OpenInNew)
        RemovalStatus.Removed -> Triple("REMOVED", look.ok, Icons.Rounded.CheckCircle)
        RemovalStatus.Kept -> Triple("STILL INSTALLED", look.pulse, Icons.Rounded.Bookmark)
        RemovalStatus.Failed -> Triple("FAILED", look.hazard, Icons.Rounded.Error)
    }

    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(declutterCardBg(look))
            .border(1.dp, statusColor.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = statusLabel, tint = statusColor, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    entry.candidate.label,
                    color = look.fg,
                    fontFamily = look.face,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                DeclutterTag(statusLabel, statusColor)
            }
            Text(
                buildString {
                    append(formatBytes(entry.candidate.size.totalBytes))
                    if (entry.candidate.size.source == SizeSource.ApkOnly) append(" (APK only)")
                    if (entry.backedUp) append(" · APK saved")
                    entry.detail?.let { append(" · $it") }
                },
                color = look.dim,
                fontFamily = look.face,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onReinstall != null) {
            Spacer(Modifier.width(8.dp))
            DeclutterOutlinedButton(
                text = "Reinstall",
                onClick = onReinstall,
                tint = look.pulse,
            )
        }
    }
}

// ───────────────────────────── Kept List Sheet ─────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KeptAppsSheet(
    kept: List<KeptRecord>,
    nowMs: Long,
    onUnkeep: (String) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val look = LocalLook.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = declutterCardBg(look),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Kept apps", color = look.fg, fontFamily = look.face, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                    Text(
                        "Swiping right remembers an app for ${KeptRules.EXPIRY_DAYS} days before asking again.",
                        color = look.dim,
                        fontFamily = look.face,
                        fontSize = 12.sp,
                    )
                }
                if (kept.isNotEmpty()) {
                    DeclutterOutlinedButton("Clear all", onClick = onClearAll, tint = look.hazard)
                }
            }

            if (kept.isEmpty()) {
                Text(
                    "No apps are currently in your Kept list.",
                    color = look.dim,
                    fontFamily = look.face,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                LazyColumn(
                    Modifier.heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(kept, key = { it.packageName }) { record ->
                        val daysLeft = KeptRules.daysRemaining(record, nowMs)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(declutterCardElevatedBg(look))
                                .border(1.dp, look.grid, RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AppIcon(record.packageName, size = 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(record.label, color = look.fg, fontFamily = look.face, fontWeight = FontWeight.Medium, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "Ask again in $daysLeft day${if (daysLeft == 1L) "" else "s"}",
                                    color = look.dim,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            DeclutterOutlinedButton(
                                text = "Review again",
                                onClick = { onUnkeep(record.packageName) },
                                tint = look.pulse,
                                leading = { Icon(Icons.Rounded.Restore, null, tint = look.pulse, modifier = Modifier.size(15.dp)) },
                            )
                        }
                    }
                }
            }
        }
    }
}

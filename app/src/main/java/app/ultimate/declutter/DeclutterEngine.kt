package app.ultimate.declutter

import app.ultimate.core.formatBytes
import app.ultimate.pluck.model.Replacement
import app.ultimate.pluck.model.Replacements
import app.ultimate.storage.InstalledApp
import app.ultimate.storage.UnusedApps

/**
 * Pure storage-size arithmetic for Declutter.
 * Android's [android.app.usage.StorageStats.getDataBytes] already includes [android.app.usage.StorageStats.getCacheBytes];
 * subtracting cache from data guarantees cache is never double-counted.
 */
object DeclutterSizes {
    fun compute(
        apkBytes: Long,
        storageAppBytes: Long?,
        storageDataBytes: Long?,
        storageCacheBytes: Long?,
    ): AppSizeInfo {
        if (storageAppBytes == null || storageDataBytes == null || storageCacheBytes == null) {
            val safeApk = apkBytes.coerceAtLeast(0L)
            return AppSizeInfo(
                appBytes = safeApk,
                userDataBytes = 0L,
                cacheBytes = 0L,
                totalBytes = safeApk,
                source = SizeSource.ApkOnly,
            )
        }
        val app = storageAppBytes.coerceAtLeast(0L)
        val dataWithCache = storageDataBytes.coerceAtLeast(0L)
        val cache = storageCacheBytes.coerceIn(0L, dataWithCache)
        val userData = (dataWithCache - cache).coerceAtLeast(0L)
        return AppSizeInfo(
            appBytes = app,
            userDataBytes = userData,
            cacheBytes = cache,
            totalBytes = app + userData + cache,
            source = SizeSource.FullStorage,
        )
    }
}

/** 90-day memory for apps the user chose to Keep. Pure, so expiry boundaries are tested directly. */
object KeptRules {
    const val EXPIRY_DAYS: Long = 90L
    const val EXPIRY_MS: Long = EXPIRY_DAYS * UnusedApps.DAY

    /** True while [record] is still within its 90-day keep window at [now]. */
    fun isActive(record: KeptRecord, now: Long): Boolean = (now - record.keptAt) < EXPIRY_MS

    /** Whole days remaining before Declutter may ask about this app again (clamped to 0..90). */
    fun daysRemaining(record: KeptRecord, now: Long): Long {
        val elapsed = (now - record.keptAt).coerceAtLeast(0L)
        val remainingMs = (EXPIRY_MS - elapsed).coerceAtLeast(0L)
        if (remainingMs == 0L) return 0L
        return ((remainingMs + UnusedApps.DAY - 1L) / UnusedApps.DAY).coerceIn(1L, EXPIRY_DAYS)
    }

    fun active(records: Map<String, KeptRecord>, now: Long): Map<String, KeptRecord> =
        records.filterValues { isActive(it, now) }
}

/**
 * Source of truth after Android's `ACTION_DELETE` uninstall prompt returns.
 * Never trusts `EXTRA_RETURN_RESULT` or `Activity.resultCode`; checks package presence instead.
 */
object UninstallVerifier {
    fun verify(
        launchSucceeded: Boolean,
        isStillInstalled: () -> Boolean,
        errorMessage: String? = null,
    ): Pair<RemovalStatus, String?> {
        if (!launchSucceeded) {
            return RemovalStatus.Failed to (errorMessage ?: "Could not open Android's uninstall confirmation")
        }
        return try {
            if (isStillInstalled()) {
                RemovalStatus.Kept to "Not removed at prompt"
            } else {
                RemovalStatus.Removed to null
            }
        } catch (e: Exception) {
            RemovalStatus.Failed to (e.message ?: "Could not verify uninstall status")
        }
    }
}

/** Store links for reinstalling a removed app without requiring INTERNET permission. */
object ReinstallLinks {
    fun marketUri(pkg: String): String = "market://details?id=$pkg"
    fun webUrl(pkg: String): String = "https://play.google.com/store/apps/details?id=$pkg"
}

/**
 * Pure nested-scroll math for swipe-up (Later) on scrollable review cards.
 * While the card body can still scroll down, vertical upward drags scroll the body; once the body
 * is at its bottom (or doesn't scroll), remaining upward delta lifts the card toward Later.
 */
object LaterSwipeMath {
    const val COMMIT_HEIGHT_FRACTION = 0.18f
    const val FLICK_HEIGHT_FRACTION = 0.08f
    const val FLICK_VELOCITY_PX_S = -1200f

    /**
     * When the card is already lifted upward ([currentDy] < 0), dragging downward ([availableY] > 0)
     * lowers the card back toward 0 before letting the inner scroll view scroll back up.
     * Continuing to drag upward while already lifted also moves the card directly.
     */
    fun preScrollConsumeY(currentDy: Float, availableY: Float): Float {
        if (currentDy >= 0f || availableY == 0f) return 0f
        return if (availableY > 0f) minOf(availableY, -currentDy) else availableY
    }

    /**
     * Leftover upward drag ([availableY] < 0) unconsumed by the scrollable card body lifts the card.
     * Downward overscroll at the top of the card is never consumed here.
     */
    fun postScrollConsumeY(currentDy: Float, availableY: Float): Float {
        if (availableY >= 0f) return 0f
        return availableY
    }

    /** True when the lifted offset [currentDy] (negative = up) and release [velocityY] should commit Later. */
    fun shouldCommitLater(currentDy: Float, cardHeightPx: Float, velocityY: Float = 0f): Boolean {
        if (cardHeightPx <= 0f || currentDy >= 0f) return false
        val pastDistance = currentDy <= -cardHeightPx * COMMIT_HEIGHT_FRACTION
        val briskFlick = currentDy <= -cardHeightPx * FLICK_HEIGHT_FRACTION && velocityY <= FLICK_VELOCITY_PX_S
        return pastDistance || briskFlick
    }
}

/**
 * Pure classification, pile sorting, deck state transitions, and freed-space math for Declutter v1.
 * Reuses [UnusedApps] idle/precious rules and [Replacements] known/guess/custom rules.
 */
object DeclutterEngine {
    const val DEFAULT_MIN_IDLE_DAYS: Long = 30L

    fun classify(
        apps: List<DeclutterAppInput>,
        now: Long,
        usageKnown: Boolean,
        availableTools: Map<String, String>,
        customReplacements: Map<String, Replacement> = emptyMap(),
        acceptedReplacements: Set<String> = emptySet(),
        kept: Map<String, KeptRecord> = emptyMap(),
        minIdleDays: Long = DEFAULT_MIN_IDLE_DAYS,
        defaultHomePackage: String? = null,
        ownPackageName: String? = null,
    ): DeclutterOverview {
        val activeKeptMap = KeptRules.active(kept, now)
        val candidates = apps.mapNotNull { input ->
            if (input.isSystem) return@mapNotNull null
            if (input.packageName == defaultHomePackage) return@mapNotNull null
            if (input.packageName in Replacements.ours || (ownPackageName != null && input.packageName == ownPackageName)) return@mapNotNull null
            if (input.packageName in activeKeptMap) return@mapNotNull null

            val size = DeclutterSizes.compute(
                apkBytes = input.apkBytes,
                storageAppBytes = input.storageAppBytes,
                storageDataBytes = input.storageDataBytes,
                storageCacheBytes = input.storageCacheBytes,
            )
            val precious = UnusedApps.careful(input.label, input.packageName)
            val notesApp = Replacements.isNotesApp(input.label, input.packageName)
            if (notesApp) return@mapNotNull null

            // 1. Replacement pile ("Ultimate already does this"): uses the exact single source of truth shared with Pluck Cleanup.
            // Excludes system apps, our own packages, the current default launcher, notes apps and precious apps.
            val effectiveReplacement = Replacements.resolveReplacement(
                packageName = input.packageName,
                label = input.label,
                isSystem = input.isSystem,
                available = availableTools,
                custom = customReplacements,
                defaultHomePackage = defaultHomePackage,
                launchable = if (input.isLaunchable) setOf(input.packageName) else emptySet(),
                ownPackageName = ownPackageName,
            )
            val replacementInfo: DeclutterReplacement? = effectiveReplacement?.let { eff ->
                DeclutterReplacement(
                    replacement = eff,
                    via = Replacements.via(eff, availableTools),
                    accepted = input.packageName in acceptedReplacements,
                    isCustom = customReplacements.containsKey(input.packageName),
                )
            }

            // 2. Not used pile: strictly requires Usage access and a launchable app; offers nothing based on usage without it.
            val idlePair: Pair<Long, Boolean>? = if (usageKnown && input.isLaunchable) {
                val stub = InstalledApp(
                    pkg = input.packageName,
                    label = input.label,
                    sizeBytes = size.totalBytes,
                    lastUsedAt = input.lastUsedAt,
                    installedAt = input.installedAt,
                    coveredBy = null,
                )
                UnusedApps.idle(stub, now)
            } else {
                null
            }
            val isNotUsed = idlePair != null && idlePair.first >= minIdleDays

            val piles = buildSet {
                if (isNotUsed) add(DeclutterPile.NotUsed)
                if (replacementInfo != null) add(DeclutterPile.Replaceable)
            }
            if (piles.isEmpty()) return@mapNotNull null

            val primaryPile = if (replacementInfo != null) DeclutterPile.Replaceable else DeclutterPile.NotUsed
            val idleDays = idlePair?.first
            val atLeast = idlePair?.second ?: false
            val lastOpenedLabel = formatLastOpened(usageKnown, input.lastUsedAt, idleDays, atLeast)
            val reason = buildReason(replacementInfo, usageKnown, idleDays, atLeast)

            DeclutterCandidate(
                packageName = input.packageName,
                label = input.label,
                versionName = input.versionName,
                piles = piles,
                primaryPile = primaryPile,
                size = size,
                idleDays = idleDays,
                atLeast = atLeast,
                lastUsedAt = input.lastUsedAt,
                lastOpenedLabel = lastOpenedLabel,
                reason = reason,
                precious = precious,
                notesApp = notesApp,
                replacement = replacementInfo,
                trackerCount = input.trackerCount,
                adSdkCount = input.adSdkCount,
                appItem = input.appItem,
            )
        }

        val sortedAll = sortCandidates(candidates)
        val notUsed = sortNotUsed(candidates.filter { DeclutterPile.NotUsed in it.piles })
        val replaceable = sortReplaceable(candidates.filter { DeclutterPile.Replaceable in it.piles })

        return DeclutterOverview(
            allCandidates = sortedAll,
            notUsed = notUsed,
            replaceable = replaceable,
            totalPotentialBytes = sortedAll.sumOf { it.size.totalBytes },
            notUsedBytes = notUsed.sumOf { it.size.totalBytes },
            replaceableBytes = replaceable.sumOf { it.size.totalBytes },
            activeKept = activeKeptMap.values.sortedByDescending { it.keptAt },
        )
    }

    /**
     * Apps safe to suggest for removal if a bulk pick is ever offered:
     * NEVER includes precious apps, notes apps, or unaccepted partial replacements.
     */
    fun suggestedForRemoval(candidates: List<DeclutterCandidate>): List<DeclutterCandidate> =
        candidates.filter { c ->
            if (c.protectedApp) return@filter false
            val r = c.replacement
            when {
                r != null -> r.safe
                else -> c.atLeast || (c.idleDays ?: 0L) >= UnusedApps.WINDOW_DAYS
            }
        }

    /** Deduplicated candidates for the review deck, optionally scoped to one [pile]. */
    fun deckFor(overview: DeclutterOverview, pile: DeclutterPile?): List<DeclutterCandidate> =
        when (pile) {
            null -> overview.allCandidates
            DeclutterPile.NotUsed -> overview.notUsed
            DeclutterPile.Replaceable -> overview.replaceable
        }

    /** Applies one swipe/button decision to [state] and returns the next state. */
    fun applyDecision(
        state: DeclutterUiState,
        decision: DeckDecision,
        previousKept: KeptRecord? = null,
    ): DeclutterUiState {
        val top = state.deckQueue.firstOrNull() ?: return state
        val remaining = state.deckQueue.drop(1)
        val newHistory = state.history + DeckStep(top, decision, previousKept)
        val next = state.copy(deckQueue = remaining, history = newHistory)
        if (remaining.isNotEmpty()) return next
        return if (next.queuedRemoveCandidates.isNotEmpty()) {
            toSummary(next)
        } else {
            next.copy(
                stage = DeclutterStage.Done,
                removalEntries = emptyList(),
            )
        }
    }

    /**
     * Opens Summary with every app filed to Remove, keeping earlier unchecks ([DeclutterUiState.summaryExcluded])
     * so going back to the deck and returning doesn't silently re-check them.
     */
    fun toSummary(state: DeclutterUiState): DeclutterUiState {
        val queued = state.queuedRemoveCandidates
        if (queued.isEmpty()) return state
        return state.copy(
            stage = DeclutterStage.Summary,
            summaryItems = queued,
            summarySelected = queued.map { it.packageName }.toSet() - state.summaryExcluded,
        )
    }

    /** Checks or unchecks one Summary row and remembers the choice. */
    fun toggleSummaryItem(state: DeclutterUiState, pkg: String): DeclutterUiState =
        if (pkg in state.summarySelected) {
            state.copy(summarySelected = state.summarySelected - pkg, summaryExcluded = state.summaryExcluded + pkg)
        } else {
            state.copy(summarySelected = state.summarySelected + pkg, summaryExcluded = state.summaryExcluded - pkg)
        }

    /** Undoes the last deck decision, putting that card back on top of the deck. */
    fun undoLastDecision(state: DeclutterUiState): Pair<DeclutterUiState, DeckStep?> {
        if (state.stage == DeclutterStage.Removing || state.removalEntries.isNotEmpty()) return state to null
        val last = state.history.lastOrNull() ?: return state to null
        val restoredQueue = listOf(last.candidate) + state.deckQueue
        val restoredStage = if (state.stage is DeclutterStage.Deck) state.stage else DeclutterStage.Deck()
        val next = state.copy(
            stage = restoredStage,
            deckQueue = restoredQueue,
            history = state.history.dropLast(1),
            summaryItems = emptyList(),
            summarySelected = emptySet(),
            // Filing the card again is a fresh choice, so it shouldn't come back unchecked.
            summaryExcluded = state.summaryExcluded - last.candidate.packageName,
        )
        return next to last
    }

    /** Only prompt after every requested backup succeeded, unless the user explicitly opts out. */
    fun finishBackup(state: DeclutterUiState, savedPkgs: Set<String>): DeclutterUiState {
        val missing = state.removalEntries.count { !it.backedUp && it.candidate.packageName !in savedPkgs }
        val retry = missing > 0 && !state.removingStopRequested
        return state.copy(
            stage = if (retry) DeclutterStage.Summary else state.stage,
            backupStatusText = null,
            backupProgress = null,
            backedUpPackages = state.backedUpPackages + savedPkgs,
            removalEntries = if (retry) emptyList() else state.removalEntries.map { entry ->
                val backed = entry.candidate.packageName in savedPkgs || entry.backedUp
                entry.copy(status = RemovalStatus.Pending, backedUp = backed)
            },
            bannerMessage = if (retry) "Backup incomplete for $missing apps. Retry or turn off backup to continue." else null,
        )
    }

    /** Reserve at most one Android prompt. Stop leaves already verified results intact. */
    fun advanceRemoval(state: DeclutterUiState): DeclutterUiState {
        val entries = state.removalEntries
        if (state.stage != DeclutterStage.Removing || state.backupStatusText != null ||
            entries.any { it.status == RemovalStatus.Asking || it.status == RemovalStatus.BackingUp }
        ) return state
        val next = entries.indexOfFirst { it.status == RemovalStatus.Pending }
        if (next < 0 || state.removingStopRequested) {
            return state.copy(
                stage = DeclutterStage.Done,
                removingStopRequested = false,
                removalEntries = entries.map {
                    if (it.status == RemovalStatus.Pending) it.copy(status = RemovalStatus.Kept, detail = "Stopped before asking")
                    else it
                },
            )
        }
        return state.copy(removalEntries = entries.mapIndexed { i, entry ->
            if (i == next) entry.copy(status = RemovalStatus.Asking) else entry
        })
    }

    /** Computes honest freed-space and count totals for the Done screen. Only [RemovalStatus.Removed] counts as freed. */
    fun sessionSummary(entries: List<RemovalEntry>, keptInDeckCount: Int): DeclutterSessionSummary {
        val removed = entries.filter { it.status == RemovalStatus.Removed }
        val keptInRemoval = entries.filter { it.status == RemovalStatus.Kept }
        val failed = entries.filter { it.status == RemovalStatus.Failed }
        return DeclutterSessionSummary(
            freedBytes = removed.sumOf { it.candidate.size.totalBytes },
            removed = removed,
            keptInRemoval = keptInRemoval,
            failed = failed,
            keptInDeckCount = keptInDeckCount.coerceAtLeast(0),
            anyApkOnlyRemoved = removed.any { it.candidate.size.source == SizeSource.ApkOnly },
        )
    }

    fun summaryHeadline(selected: List<DeclutterCandidate>): String {
        val n = selected.size
        val bytes = selected.sumOf { it.size.totalBytes }
        return "Remove $n app${if (n == 1) "" else "s"} · free about ${formatBytes(bytes)}"
    }

    fun doneHeadline(summary: DeclutterSessionSummary): String = buildString {
        append("Estimated recovery ${formatBytes(summary.freedBytes)} · ${summary.removedCount} removed")
        if (summary.keptInDeckCount > 0 || summary.stillInstalledCount == 0) {
            append(" · ${summary.keptInDeckCount} kept in review")
        }
        if (summary.stillInstalledCount > 0) {
            append(" · ${summary.stillInstalledCount} still installed")
        }
        if (summary.failedCount > 0) append(" · ${summary.failedCount} failed")
    }

    internal fun formatLastOpened(usageKnown: Boolean, lastUsedAt: Long, idleDays: Long?, atLeast: Boolean): String {
        if (!usageKnown || idleDays == null) return "Usage unavailable"
        if (lastUsedAt <= 0L) {
            return if (atLeast) {
                "Not opened in at least $idleDays days"
            } else {
                "Never opened · installed ${daysPhrase(idleDays)} ago"
            }
        }
        return when (idleDays) {
            0L -> "Opened today"
            1L -> "Opened yesterday"
            else -> "Last opened $idleDays days ago"
        }
    }

    private fun buildReason(
        replacement: DeclutterReplacement?,
        usageKnown: Boolean,
        idleDays: Long?,
        atLeast: Boolean,
    ): String {
        if (replacement != null) {
            val toolTitle = Replacements.toolName(replacement.replacement.toolId)
            val idleSuffix = if (usageKnown && idleDays != null && idleDays >= 7L) {
                " · not opened in ${if (atLeast) "at least " else ""}${daysPhrase(idleDays)}"
            } else {
                ""
            }
            return "$toolTitle in Ultimate does this$idleSuffix"
        }
        val days = idleDays ?: DEFAULT_MIN_IDLE_DAYS
        return "Not opened in ${if (atLeast) "at least " else ""}${daysPhrase(days)}"
    }

    private fun daysPhrase(days: Long): String = if (days == 1L) "1 day" else "$days days"

    private fun sortCandidates(list: List<DeclutterCandidate>): List<DeclutterCandidate> =
        list.sortedWith(
            compareBy<DeclutterCandidate> { it.protectedApp }
                .thenByDescending { it.replacement != null }
                .thenByDescending { it.replacement?.safe == true }
                .thenByDescending { it.atLeast || (it.idleDays ?: 0L) >= UnusedApps.WINDOW_DAYS }
                .thenByDescending { it.size.totalBytes }
                .thenByDescending { it.idleDays ?: 0L }
                .thenBy { it.label.lowercase() },
        )

    private fun sortNotUsed(list: List<DeclutterCandidate>): List<DeclutterCandidate> =
        list.sortedWith(
            compareBy<DeclutterCandidate> { it.protectedApp }
                .thenByDescending { it.atLeast || (it.idleDays ?: 0L) >= UnusedApps.WINDOW_DAYS }
                .thenByDescending { it.size.totalBytes }
                .thenByDescending { it.idleDays ?: 0L }
                .thenBy { it.label.lowercase() },
        )

    private fun sortReplaceable(list: List<DeclutterCandidate>): List<DeclutterCandidate> =
        list.sortedWith(
            compareByDescending<DeclutterCandidate> { it.replacement?.safe == true }
                .thenByDescending { it.size.totalBytes }
                .thenBy { it.label.lowercase() },
        )
}

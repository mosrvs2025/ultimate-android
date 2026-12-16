package app.ultimate.declutter

import app.ultimate.pluck.model.AppItem
import app.ultimate.pluck.model.Coverage
import app.ultimate.pluck.model.Replacement

/** The two v1 cleanup piles in Declutter. */
enum class DeclutterPile(val title: String, val subtitle: String) {
    NotUsed("Not used", "Idle 30+ days or never opened"),
    Replaceable("Ultimate already does this", "Covered by a built-in tool"),
}

/** Whether an app's reported size includes user data + cache (via StorageStatsManager) or only its APK files. */
enum class SizeSource { FullStorage, ApkOnly }

/**
 * Honest storage footprint for one app.
 * Note: Android's StorageStats.dataBytes already includes cacheBytes; [userDataBytes] has cache subtracted
 * so [totalBytes] never double-counts cache.
 */
data class AppSizeInfo(
    val appBytes: Long,
    val userDataBytes: Long,
    val cacheBytes: Long,
    val totalBytes: Long,
    val source: SizeSource,
) {
    val label: String
        get() = when (source) {
            SizeSource.FullStorage -> "App + data"
            SizeSource.ApkOnly -> "APK size only"
        }
}

/** Raw facts about one installed app, fed into [DeclutterEngine.classify]. Pure data so classification runs in JVM tests. */
data class DeclutterAppInput(
    val packageName: String,
    val label: String,
    val versionName: String = "",
    val isSystem: Boolean = false,
    val apkBytes: Long = 0L,
    /** From StorageStatsManager.appBytes; null when Usage access is off or unavailable. */
    val storageAppBytes: Long? = null,
    /** Raw StorageStatsManager.dataBytes (which ALREADY includes cacheBytes); null when unavailable. */
    val storageDataBytes: Long? = null,
    /** From StorageStatsManager.cacheBytes; null when unavailable. */
    val storageCacheBytes: Long? = null,
    /** Last time used from UsageStatsManager (60-day window), or 0L if unseen / Usage access off. */
    val lastUsedAt: Long = 0L,
    val installedAt: Long = 0L,
    val trackerCount: Int? = null,
    val adSdkCount: Int? = null,
    /** Optional Pluck AppItem so APK backup can reuse Pluck's ExtractManager directly. */
    val appItem: AppItem? = null,
    /** Whether the app has a launcher activity; non-launchable apps are never put in NotUsed or name-guessed. */
    val isLaunchable: Boolean = true,
)

/** Replacement details for a candidate that an Ultimate tool can stand in for. */
data class DeclutterReplacement(
    val replacement: Replacement,
    val via: String,
    val accepted: Boolean,
    val isCustom: Boolean = false,
) {
    val safe: Boolean get() = replacement.coverage == Coverage.Full || accepted
}

/** One classified app ready for overview and review-deck cards. */
data class DeclutterCandidate(
    val packageName: String,
    val label: String,
    val versionName: String,
    val piles: Set<DeclutterPile>,
    val primaryPile: DeclutterPile,
    val size: AppSizeInfo,
    /** Days idle when usage is known; null when Usage access is unavailable. */
    val idleDays: Long?,
    /** True when the 60-day usage window is the lower bound ("at least N days"). */
    val atLeast: Boolean,
    val lastUsedAt: Long,
    val lastOpenedLabel: String,
    val reason: String,
    val precious: Boolean,
    val notesApp: Boolean,
    val replacement: DeclutterReplacement? = null,
    val trackerCount: Int? = null,
    val adSdkCount: Int? = null,
    val appItem: AppItem? = null,
) {
    /** Protected apps (authenticators, wallets, banks, Signal, notes apps) are never preselected or suggested by default. */
    val protectedApp: Boolean get() = precious || notesApp
}

/** An app the user chose to Keep; remembered and suppressed from Declutter for [KeptRules.EXPIRY_DAYS] (90) days. */
data class KeptRecord(
    val packageName: String,
    val label: String,
    val keptAt: Long,
)

/** Classification result driving the Declutter overview and deck. */
data class DeclutterOverview(
    val allCandidates: List<DeclutterCandidate>,
    val notUsed: List<DeclutterCandidate>,
    val replaceable: List<DeclutterCandidate>,
    /** Deduplicated sum across [allCandidates] so apps in both piles are never counted twice. */
    val totalPotentialBytes: Long,
    val notUsedBytes: Long,
    val replaceableBytes: Long,
    val activeKept: List<KeptRecord>,
)

/** One user swipe / button choice on a review card. */
enum class DeckDecision { Keep, Remove, Later }

/** Recorded decision so Undo can reverse Keep, Remove or Later cleanly. */
data class DeckStep(
    val candidate: DeclutterCandidate,
    val decision: DeckDecision,
    val previousKept: KeptRecord? = null,
)

/** Per-app status during and after sequential Android uninstall confirmation. */
enum class RemovalStatus { Pending, BackingUp, Asking, Removed, Kept, Failed }

data class RemovalEntry(
    val candidate: DeclutterCandidate,
    val status: RemovalStatus = RemovalStatus.Pending,
    val detail: String? = null,
    val backedUp: Boolean = false,
)

/** Pure session totals for the Done screen. */
data class DeclutterSessionSummary(
    val freedBytes: Long,
    val removed: List<RemovalEntry>,
    /** Apps that stayed installed after Android's uninstall prompt (cancelled or stopped before asking); NOT added to the 90-day Kept list. */
    val keptInRemoval: List<RemovalEntry>,
    val failed: List<RemovalEntry>,
    /** Apps explicitly chosen Keep (90-day Kept list) during the review deck in this session. */
    val keptInDeckCount: Int,
    val anyApkOnlyRemoved: Boolean,
) {
    val removedCount: Int get() = removed.size
    /** Unified Kept count: only apps actually kept in review (persisted to the 90-day Kept list), never prompt-still-installed apps. */
    val keptCount: Int get() = keptInDeckCount
    val stillInstalledCount: Int get() = keptInRemoval.size
    val failedCount: Int get() = failed.size
}

/** Active screen stage inside Declutter. */
sealed interface DeclutterStage {
    data object Overview : DeclutterStage
    data class Deck(val pileFilter: DeclutterPile? = null) : DeclutterStage
    data object Summary : DeclutterStage
    data object Removing : DeclutterStage
    data object Done : DeclutterStage
}

/** Pure immutable UI state rendered by [DeclutterContent], also used directly in Roborazzi screenshot tests. */
data class DeclutterUiState(
    val loading: Boolean = false,
    val usageAccess: Boolean = false,
    val usageKnown: Boolean = false,
    val overview: DeclutterOverview = DeclutterOverview(emptyList(), emptyList(), emptyList(), 0L, 0L, 0L, emptyList()),
    val stage: DeclutterStage = DeclutterStage.Overview,
    /** Cards remaining in the current deck (index 0 is the active top card). */
    val deckQueue: List<DeclutterCandidate> = emptyList(),
    /** Total cards that started in the current deck run. */
    val deckTotal: Int = 0,
    /** History of decisions made in the current deck run, newest last (for Undo). */
    val history: List<DeckStep> = emptyList(),
    /** Apps currently marked for removal in Summary (packageName -> included in batch). */
    val summaryItems: List<DeclutterCandidate> = emptyList(),
    val summarySelected: Set<String> = emptySet(),
    /** Apps the user unchecked in Summary; stay unchecked when Summary is rebuilt after going back to the deck. */
    val summaryExcluded: Set<String> = emptySet(),
    val backupApksFirst: Boolean = false,
    /** Package names whose APK was already backed up individually from a deck card or batch. */
    val backedUpPackages: Set<String> = emptySet(),
    val backupBusyPackage: String? = null,
    val backupStatusText: String? = null,
    val backupProgress: Float? = null,
    /** Sequential uninstall queue & outcomes. */
    val removalEntries: List<RemovalEntry> = emptyList(),
    val removingStopRequested: Boolean = false,
    val keptSheetOpen: Boolean = false,
    val bannerMessage: String? = null,
    val nowMs: Long = System.currentTimeMillis(),
) {
    val queuedRemoveCandidates: List<DeclutterCandidate>
        get() = history.filter { it.decision == DeckDecision.Remove }.map { it.candidate }

    val queuedRemoveBytes: Long
        get() = queuedRemoveCandidates.sumOf { it.size.totalBytes }

    val deckReviewedCount: Int get() = history.size
}

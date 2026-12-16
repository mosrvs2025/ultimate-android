package app.ultimate.shots

import android.provider.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.declutter.DeckDecision
import app.ultimate.declutter.DeckStep
import app.ultimate.declutter.DeclutterAppInput
import app.ultimate.declutter.DeclutterContent
import app.ultimate.declutter.DeclutterEngine
import app.ultimate.declutter.DeclutterStage
import app.ultimate.declutter.DeclutterUiState
import app.ultimate.declutter.KeptRecord
import app.ultimate.declutter.RemovalEntry
import app.ultimate.declutter.RemovalStatus
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens
import app.ultimate.pluck.model.Replacements
import app.ultimate.storage.UnusedApps
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Opt-in Roborazzi screenshots for Phase 1A (Declutter v1):
 * - Phone viewport (412x915 dp): overview with piles, review deck card, summary, done screen, and no-Usage-access state.
 * - Fold cover-screen viewport (344x882 dp): compact review deck.
 * Skips itself unless `-Pscreenshots` is passed (`screenshots.dir`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w412dp-h915dp-notnight-xxhdpi")
class DeclutterShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)

    private val day = UnusedApps.DAY
    private val now = 1_800_000_000_000L
    private val mb = 1_000_000L

    private val tools = Replacements.availability(
        ownTools = setOf("squeeze", "audio", "pluck", "studio", "sound-meter", "recorder", "edge-gestures", "launcher"),
        installed = setOf("app.ultimate"),
    )

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    private fun save(name: String) {
        val out = dir!!.apply { mkdirs() }.resolve("$name.png")
        compose.onRoot().captureRoboImage(
            out.path,
            roborazziOptions = RoborazziOptions(
                taskType = RoborazziTaskType.Record,
                recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5),
            ),
        )
    }

    private fun withAnimatorScale(scale: Float, block: () -> Unit) {
        val resolver = ApplicationProvider.getApplicationContext<UltimateApp>().contentResolver
        val previous = runCatching { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f)
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
        try {
            block()
        } finally {
            Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, previous)
        }
    }

    private fun sampleInputs(withStorage: Boolean = true): List<DeclutterAppInput> {
        fun entry(
            pkg: String,
            label: String,
            apkMb: Long,
            appMb: Long,
            dataMb: Long,
            cacheMb: Long,
            usedDaysAgo: Long?,
            installedDaysAgo: Long = 320,
            trackers: Int? = null,
            ads: Int? = null,
        ) = DeclutterAppInput(
            packageName = pkg,
            label = label,
            versionName = "4.2",
            isSystem = false,
            apkBytes = apkMb * mb,
            storageAppBytes = if (withStorage) appMb * mb else null,
            storageDataBytes = if (withStorage) dataMb * mb else null,
            storageCacheBytes = if (withStorage) cacheMb * mb else null,
            lastUsedAt = usedDaysAgo?.let { now - it * day } ?: 0L,
            installedAt = now - installedDaysAgo * day,
            trackerCount = trackers,
            adSdkCount = ads,
        )
        return listOf(
            entry("com.samsung.android.sidegesturepad", "One Hand Operation +", 22, 48, 36, 12, usedDaysAgo = 9, trackers = 0, ads = 0),
            entry("com.compress.video.compressor.size.reducer", "Compress Video Size", 34, 68, 190, 44, usedDaysAgo = 47, trackers = 8, ads = 4),
            entry("com.example.brighttorch", "Super Bright Flashlight", 14, 24, 18, 6, usedDaysAgo = 38, trackers = 6, ads = 3),
            entry("com.example.parkingspot", "ParkEasy Meter", 42, 96, 142, 30, usedDaysAgo = null, installedDaysAgo = 420, trackers = 4, ads = 1),
            entry("com.example.airlines", "SkyHop Check-In", 64, 148, 286, 52, usedDaysAgo = 54, trackers = 5, ads = 2),
            entry("com.google.android.apps.authenticator2", "Google Authenticator", 16, 28, 14, 2, usedDaysAgo = 41),
        )
    }

    private fun sampleOverview(usageKnown: Boolean = true) = DeclutterEngine.classify(
        apps = sampleInputs(withStorage = usageKnown),
        now = now,
        usageKnown = usageKnown,
        availableTools = tools,
        kept = mapOf(
            "com.example.transit" to KeptRecord("com.example.transit", "Metro Pass", now - 14 * day),
            "com.example.hiking" to KeptRecord("com.example.hiking", "TrailMap Offline", now - 32 * day),
        ),
    )

    private fun render(name: String, state: DeclutterUiState, look: LookTokens = LookTokens.Pulse) {
        assumeTrue(dir != null)
        withAnimatorScale(0f) {
            compose.mainClock.autoAdvance = false
            compose.setContent {
                UltimateTheme {
                    CompositionLocalProvider(LocalLook provides look) {
                        DeclutterContent(
                            state = state,
                            onExit = {},
                            showShellActions = false,
                        )
                    }
                }
            }
            compose.mainClock.advanceTimeBy(400)
            save(name)
        }
    }

    @Test fun declutterOverview() {
        val ov = sampleOverview(usageKnown = true)
        render(
            name = "declutter-overview",
            state = DeclutterUiState(
                loading = false,
                usageAccess = true,
                usageKnown = true,
                overview = ov,
                stage = DeclutterStage.Overview,
                nowMs = now,
            ),
        )
    }

    @Test fun declutterDeck() {
        val ov = sampleOverview(usageKnown = true)
        val firstQueued = ov.allCandidates.first { it.packageName == "com.example.airlines" }
        val ohoFirst = listOf(ov.allCandidates.first { it.packageName == "com.samsung.android.sidegesturepad" }) +
            ov.allCandidates.filter { it.packageName != "com.samsung.android.sidegesturepad" && it.packageName != firstQueued.packageName }
        render(
            name = "declutter-deck",
            state = DeclutterUiState(
                loading = false,
                usageAccess = true,
                usageKnown = true,
                overview = ov,
                stage = DeclutterStage.Deck(),
                deckQueue = ohoFirst,
                deckTotal = ov.allCandidates.size,
                history = listOf(DeckStep(firstQueued, DeckDecision.Remove)),
                nowMs = now,
            ),
        )
    }

    @Test fun declutterSummary() {
        val ov = sampleOverview(usageKnown = true)
        val chosen = ov.allCandidates.take(4)
        render(
            name = "declutter-summary",
            state = DeclutterUiState(
                loading = false,
                usageAccess = true,
                usageKnown = true,
                overview = ov,
                stage = DeclutterStage.Summary,
                summaryItems = chosen,
                summarySelected = chosen.take(3).map { it.packageName }.toSet(),
                backupApksFirst = true,
                backedUpPackages = setOf(chosen.first().packageName),
                nowMs = now,
            ),
        )
    }

    @Test fun declutterDone() {
        val ov = sampleOverview(usageKnown = true)
        val picked = ov.allCandidates.take(4)
        val outcomes = listOf(
            RemovalEntry(picked[0], RemovalStatus.Removed, backedUp = true),
            RemovalEntry(picked[1], RemovalStatus.Removed, backedUp = true),
            RemovalEntry(picked[2], RemovalStatus.Removed, backedUp = false),
            RemovalEntry(picked[3], RemovalStatus.Kept, detail = "Still installed"),
        )
        render(
            name = "declutter-done",
            state = DeclutterUiState(
                loading = false,
                usageAccess = true,
                usageKnown = true,
                overview = ov,
                stage = DeclutterStage.Done,
                history = listOf(DeckStep(ov.allCandidates.last(), DeckDecision.Keep)),
                removalEntries = outcomes,
                nowMs = now,
            ),
        )
    }

    @Test fun declutterNoUsageAccess() {
        val ov = sampleOverview(usageKnown = false)
        render(
            name = "declutter-no-usage",
            state = DeclutterUiState(
                loading = false,
                usageAccess = false,
                usageKnown = false,
                overview = ov,
                stage = DeclutterStage.Overview,
                nowMs = now,
            ),
        )
    }

    @Config(qualifiers = "w344dp-h882dp-notnight-xxhdpi")
    @Test fun declutterDeckCoverScreen() {
        val ov = sampleOverview(usageKnown = true)
        val queued = ov.allCandidates.first { it.packageName == "com.example.airlines" }
        val deck = listOf(ov.allCandidates.first { it.packageName == "com.compress.video.compressor.size.reducer" }) +
            ov.allCandidates.filter { it.packageName != "com.compress.video.compressor.size.reducer" && it.packageName != queued.packageName }
        render(
            name = "declutter-deck-cover",
            state = DeclutterUiState(
                loading = false,
                usageAccess = true,
                usageKnown = true,
                overview = ov,
                stage = DeclutterStage.Deck(),
                deckQueue = deck,
                deckTotal = ov.allCandidates.size,
                history = listOf(DeckStep(queued, DeckDecision.Remove)),
                nowMs = now,
            ),
        )
    }

    @Test fun declutterFix265() {
        val ov = sampleOverview(usageKnown = true)
        val picked = ov.allCandidates.take(4)
        val outcomes = listOf(
            RemovalEntry(picked[0], RemovalStatus.Removed, backedUp = true),
            RemovalEntry(picked[1], RemovalStatus.Removed, backedUp = true),
            RemovalEntry(picked[2], RemovalStatus.Removed, backedUp = false),
            RemovalEntry(picked[3], RemovalStatus.Kept, detail = "Still installed"),
        )
        render(
            name = "declutter-265-fix",
            state = DeclutterUiState(
                loading = false,
                usageAccess = true,
                usageKnown = true,
                overview = ov,
                stage = DeclutterStage.Done,
                history = listOf(DeckStep(ov.allCandidates.last(), DeckDecision.Keep)),
                removalEntries = outcomes,
                nowMs = now,
            ),
        )
    }
}

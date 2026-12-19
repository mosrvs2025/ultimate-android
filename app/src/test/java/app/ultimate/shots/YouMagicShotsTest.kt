package app.ultimate.shots

import android.provider.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.health.ChakraCenter
import app.ultimate.health.CheckInMode
import app.ultimate.health.ConstellationMode
import app.ultimate.health.ExportSection
import app.ultimate.health.ExportSectionSummary
import app.ultimate.health.HealthDay
import app.ultimate.health.HealthFill
import app.ultimate.health.JournalEntry
import app.ultimate.health.PhoneDay
import app.ultimate.health.YouCheckInPanelMode
import app.ultimate.health.YouExportContent
import app.ultimate.health.YouExportUiState
import app.ultimate.health.YouTodayContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import app.ultimate.health.TrendRange
import app.ultimate.health.PassiveSignal
import app.ultimate.health.YouLockManager
import app.ultimate.health.YouLockScreen
import app.ultimate.health.YouTrendsUiState
import app.ultimate.health.YouTrendsView
import app.ultimate.health.YouTodayLens
import app.ultimate.health.YouTodayUiState
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens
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
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Opt-in Roborazzi screenshots for Ultimate 2.64.0 (You: magic UI + JSON export) at phone viewport
 * (412x915 dp), using fixed clocks and explicit animation progress overrides for deterministic frames:
 * - Glowing orbs on Today with background color mix
 * - Chakra view with breathing figure glow & soft expanding center ripple
 * - Mid rising-light save animation (both on Chakra spine and subtle shimmer on Today)
 * - 7-day weekly constellation sky (with empty unlogged days)
 * - JSON export screen & one-time plain-text warning dialog
 *
 * Skips itself unless `-Pscreenshots` is passed (`screenshots.dir`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w412dp-h915dp-notnight-xxhdpi")
class YouMagicShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)

    private val today = 20_500L
    private val morningMs = LocalDate.ofEpochDay(today).atTime(8, 15).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val afternoonMs = LocalDate.ofEpochDay(today).atTime(15, 40).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val allAllowed = HealthFill.Metric.entries.map { it.permission }.toSet()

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

    private fun sampleWeekEntries(): List<JournalEntry> = listOf(
        JournalEntry("e-d6", today - 6, morningMs - 6 * 86_400_000L, CheckInMode.FullCheckIn, 1, mental = 2, emotional = 2, feeling = "Heavy", physical = 2, spiritual = 3),
        JournalEntry("e-d5", today - 5, morningMs - 5 * 86_400_000L, CheckInMode.FullCheckIn, 2, mental = 3, emotional = 3, feeling = "Calm", physical = 3, spiritual = 3),
        // today - 4 intentionally left empty to render a faint hollow star point
        JournalEntry("e-d3", today - 3, morningMs - 3 * 86_400_000L, CheckInMode.FullCheckIn, 2, mental = 4, emotional = 4, feeling = "Hopeful", physical = 4, spiritual = 4, practice = "Time outside"),
        // today - 2 intentionally left empty
        JournalEntry("e-d1", today - 1, morningMs - 1 * 86_400_000L, CheckInMode.FullCheckIn, 3, mental = 5, emotional = 4, feeling = "Grateful", physical = 4, spiritual = 5, practice = "Meditation"),
        JournalEntry(
            id = "e-today",
            day = today,
            atMs = afternoonMs,
            mode = CheckInMode.FullCheckIn,
            legacyMoodIndex = 2,
            mental = 4,
            emotional = 4,
            feeling = "Calm",
            physical = 4,
            soreness = "Fresh",
            spiritual = 5,
            practice = "Swim",
            note = "Cleared my head with 30 minutes in the pool.",
        ),
        JournalEntry(
            id = "e-chakra-heart",
            day = today,
            atMs = afternoonMs + 120_000L,
            mode = CheckInMode.ChakraDirect,
            chakraRatings = mapOf(ChakraCenter.Heart to 5),
        ),
    )

    private fun sampleHealthDays(): List<HealthDay> = listOf(
        HealthDay(day = today, steps = 8_620L, sleepMin = 468L, restingHr = 56L, hrvMs = 62.0, workouts = 1, workoutMin = 35L),
    )

    private fun samplePhoneDays(): List<PhoneDay> = listOf(
        PhoneDay(day = today, screenMin = 135L, lateMin = 0L),
    )

    private fun renderYou(name: String, state: YouTodayUiState, look: LookTokens = LookTokens.Pulse) {
        assumeTrue(dir != null)
        withAnimatorScale(0f) {
            compose.mainClock.autoAdvance = false
            compose.setContent {
                UltimateTheme {
                    CompositionLocalProvider(LocalLook provides look) {
                        YouTodayContent(state = state)
                    }
                }
            }
            compose.mainClock.advanceTimeBy(400)
            save(name)
        }
    }

    private fun renderExport(name: String, state: YouExportUiState, inlineDialog: Boolean = false, look: LookTokens = LookTokens.Pulse) {
        assumeTrue(dir != null)
        withAnimatorScale(0f) {
            compose.mainClock.autoAdvance = false
            compose.setContent {
                UltimateTheme {
                    CompositionLocalProvider(LocalLook provides look) {
                        YouExportContent(state = state, embedded = false, inlineDialogOverlay = inlineDialog)
                    }
                }
            }
            compose.mainClock.advanceTimeBy(400)
            save(name)
        }
    }

    @Test fun youOrbsOnToday() {
        renderYou(
            name = "you-264-orbs-today",
            state = YouTodayUiState(
                today = today,
                lens = YouTodayLens.Today,
                checkInMode = YouCheckInPanelMode.FullCheckIn,
                entries = sampleWeekEntries(),
                healthAvailable = true,
                healthAllowed = allAllowed,
                healthDays = sampleHealthDays(),
                phoneDays = samplePhoneDays(),
                notificationsToday = 42,
                notificationsNormal = 55.0,
                nowMs = afternoonMs + 600_000L,
                draftMental = 4,
                draftEmotional = 4,
                draftFeeling = "Calm",
                draftPhysical = 3,
                draftSoreness = "Fresh",
                draftSpiritual = 5,
                draftPractice = "Swim",
                draftNote = "Evening swim cleared everything.",
            ),
        )
    }

    @Test fun youChakraGlowAndRipple() {
        renderYou(
            name = "you-264-chakra-ripple",
            state = YouTodayUiState(
                today = today,
                lens = YouTodayLens.Chakra,
                entries = sampleWeekEntries(),
                nowMs = afternoonMs + 600_000L,
                initialChakraSelected = ChakraCenter.Heart,
                chakraRippleOverride = ChakraCenter.Heart to 0.42f,
                chakraBreathOverride = 0.85f,
            ),
        )
    }

    @Test fun youSaveAnimationRisingLight() {
        renderYou(
            name = "you-264-save-rising-light",
            state = YouTodayUiState(
                today = today,
                lens = YouTodayLens.Chakra,
                entries = sampleWeekEntries(),
                nowMs = afternoonMs + 600_000L,
                risingLightProgressOverride = 0.56f,
                chakraBreathOverride = 0.72f,
            ),
        )
    }

    @Test fun youSaveAnimationShimmerOnToday() {
        renderYou(
            name = "you-264-save-shimmer-today",
            state = YouTodayUiState(
                today = today,
                lens = YouTodayLens.Today,
                checkInMode = YouCheckInPanelMode.JustMood,
                entries = sampleWeekEntries(),
                healthAvailable = true,
                healthAllowed = allAllowed,
                healthDays = sampleHealthDays(),
                phoneDays = samplePhoneDays(),
                notificationsToday = 42,
                notificationsNormal = 55.0,
                nowMs = afternoonMs + 600_000L,
                risingLightProgressOverride = 0.54f,
            ),
        )
    }

    @Test fun youWeeklyConstellation() {
        renderYou(
            name = "you-264-constellation",
            state = YouTodayUiState(
                today = today,
                lens = YouTodayLens.Constellation,
                entries = sampleWeekEntries(),
                nowMs = afternoonMs + 600_000L,
                initialConstellationMode = ConstellationMode.Overall,
                constellationTimeMsOverride = 1_400L,
            ),
        )
    }

    @Test fun youExportScreenShot() {
        renderExport(
            name = "you-264-export-screen",
            state = YouExportUiState(
                loading = false,
                summaries = listOf(
                    ExportSectionSummary(ExportSection.Journal, "18 entries"),
                    ExportSectionSummary(ExportSection.Chakra, "7 days computed"),
                    ExportSectionSummary(ExportSection.HealthConnect, "5 metrics allowed"),
                    ExportSectionSummary(ExportSection.Declutter, "4 kept · 2 replacement marks"),
                    ExportSectionSummary(ExportSection.Rules, "3 rules"),
                    ExportSectionSummary(ExportSection.Settings, "6 preference groups · secrets excluded"),
                ),
            ),
        )
    }

    @Test fun youExportWarningDialogShot() {
        renderExport(
            name = "you-264-export-warning",
            inlineDialog = true,
            state = YouExportUiState(
                loading = false,
                summaries = listOf(
                    ExportSectionSummary(ExportSection.Journal, "18 entries"),
                    ExportSectionSummary(ExportSection.Chakra, "7 days computed"),
                    ExportSectionSummary(ExportSection.HealthConnect, "5 metrics allowed"),
                    ExportSectionSummary(ExportSection.Declutter, "4 kept"),
                    ExportSectionSummary(ExportSection.Rules, "3 rules"),
                    ExportSectionSummary(ExportSection.Settings, "6 preference groups · secrets excluded"),
                ),
                showPlainTextWarning = true,
                pendingActionDescription = "Ultimate You & settings",
            ),
        )
    }

    private fun trendEntries(): List<JournalEntry> = (0 until 30).map { i ->
        val day = today - 29 + i
        val swim = i % 3 == 0
        JournalEntry(
            "t-$i", day, morningMs + (day - today) * 86_400_000L, CheckInMode.FullCheckIn, 2,
            mental = 3 + (i % 4) / 2, emotional = 3 + (i % 5) / 3, physical = if (swim) 5 else 3 + (i % 2),
            spiritual = if (swim) 5 else 3, practice = if (swim) "Swim" else null,
        )
    }

    private fun trendHealth(): List<HealthDay> = (0 until 30).map { i ->
        HealthDay(day = today - 29 + i, steps = 4_000L + (i % 7) * 900L, sleepMin = 380L + (i % 5) * 28L, restingHr = 58L - (i % 3), hrvMs = 48.0 + (i % 6) * 3)
    }

    private fun renderTrends(name: String, offsetDp: Int = 0, overlay: PassiveSignal? = null) {
        assumeTrue(dir != null)
        withAnimatorScale(0f) {
            compose.mainClock.autoAdvance = false
            compose.setContent {
                UltimateTheme {
                    CompositionLocalProvider(LocalLook provides LookTokens.Pulse) {
                        Box(Modifier.fillMaxSize().clipToBounds().padding(horizontal = 12.dp)) { Box(Modifier.wrapContentHeight(align = Alignment.Top, unbounded = true).offset(y = (-offsetDp).dp)) {
                            YouTrendsView(
                                state = YouTrendsUiState(
                                    today = today,
                                    entries = trendEntries(),
                                    healthAvailable = true,
                                    healthAllowed = allAllowed,
                                    healthDays = trendHealth(),
                                    initialRange = TrendRange.Month,
                                    initialOverlay = overlay,
                                    drawProgressOverride = 1f,
                                ),
                                compact = false,
                                onBackToToday = {},
                            )
                        } }
                    }
                }
            }
            compose.mainClock.advanceTimeBy(400)
            save(name)
        }
    }

    @Test fun youTrends265() = renderTrends("you-265-trends", offsetDp = 560, overlay = PassiveSignal.entries.first())

    @Test fun youTrendsInsight265() = renderTrends("you-265-insight")

    @Test fun youLockScreen265() {
        assumeTrue(dir != null)
        withAnimatorScale(0f) {
            compose.mainClock.autoAdvance = false
            val lock = YouLockManager(ApplicationProvider.getApplicationContext<UltimateApp>())
            compose.setContent {
                UltimateTheme {
                    CompositionLocalProvider(LocalLook provides LookTokens.Pulse) {
                        YouLockScreen(lock, onExit = {})
                    }
                }
            }
            compose.mainClock.advanceTimeBy(400)
            save("you-265-lock-screen")
        }
    }

    /** Same row as You's overflow menu ("Lock You", off by default), shown on its own. */
    @Test fun youLockSetting265() {
        assumeTrue(dir != null)
        withAnimatorScale(0f) {
            compose.mainClock.autoAdvance = false
            compose.setContent {
                UltimateTheme {
                    CompositionLocalProvider(LocalLook provides LookTokens.Pulse) {
                        androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainer) { Column(Modifier.padding(16.dp)) {
                            DropdownMenuItem(text = { Text("Lock You") }, trailingIcon = { Switch(checked = false, onCheckedChange = null) }, onClick = {})
                            DropdownMenuItem(text = { Text("Export You & settings (JSON)") }, onClick = {})
                        } }
                    }
                }
            }
            compose.mainClock.advanceTimeBy(400)
            save("you-265-lock-setting")
        }
    }
}

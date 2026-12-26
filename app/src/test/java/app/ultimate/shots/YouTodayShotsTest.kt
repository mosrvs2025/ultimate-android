package app.ultimate.shots

import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import android.provider.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.health.ChakraCenter
import app.ultimate.health.CheckInMode
import app.ultimate.health.HealthDay
import app.ultimate.health.HealthFill
import app.ultimate.health.JournalEntry
import app.ultimate.health.PhoneDay
import app.ultimate.health.YouCheckInPanelMode
import app.ultimate.health.YouTodayContent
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
 * Opt-in Roborazzi screenshots for Phase 1B (Ultimate You v1, 2.63.0):
 * - Phone viewport (412x915 dp): Today with dials/overlays, Chakra day view, Full check-in logging flow,
 *   and Just mood + gentle support card state.
 * - Fold cover-screen viewport (344x882 dp): compact Today & Chakra day views.
 * Skips itself unless `-Pscreenshots` is passed (`screenshots.dir`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w412dp-h915dp-notnight-xxhdpi")
class YouTodayShotsTest {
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

    private fun sampleEntries(): List<JournalEntry> = listOf(
        JournalEntry(
            id = "e-afternoon",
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
            id = "e-morning",
            day = today,
            atMs = morningMs,
            mode = CheckInMode.QuickMood,
            legacyMoodIndex = 2,
            emotional = 4,
        ),
        JournalEntry(
            id = "e-chakra",
            day = today,
            atMs = afternoonMs + 120_000L,
            mode = CheckInMode.ChakraDirect,
            chakraRatings = mapOf(ChakraCenter.Heart to 5),
        ),
    )

    private fun sampleHealthDays(): List<HealthDay> = buildList {
        for (i in 1..6) {
            add(HealthDay(day = today - i, steps = 7_400L + i * 250L, sleepMin = 435L, restingHr = 58L, hrvMs = 54.0, workouts = if (i % 2 == 0) 1 else 0, workoutMin = if (i % 2 == 0) 35L else 0L))
        }
        add(HealthDay(day = today, steps = 8_620L, sleepMin = 468L, restingHr = 56L, hrvMs = 62.0, workouts = 1, workoutMin = 35L))
    }

    private fun samplePhoneDays(): List<PhoneDay> =
        (0..6).map { i -> PhoneDay(day = today - i, screenMin = if (i == 0) 135L else 175L, lateMin = if (i == 0) 0L else 15L) }

    private fun render(name: String, state: YouTodayUiState, look: LookTokens = LookTokens.Pulse) {
        assumeTrue(dir != null)
        withAnimatorScale(0f) {
            compose.mainClock.autoAdvance = false
            compose.setContent {
                UltimateTheme {
                    CompositionLocalProvider(LocalLook provides look) {
                        // What the app has behind it.
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
                        YouTodayContent(state = state)
                    }
                }
            }
            compose.mainClock.advanceTimeBy(400)
            save(name)
        }
    }

    @Test fun youTodayDials() {
        render(
            name = "you-today-dials",
            state = YouTodayUiState(
                today = today,
                lens = YouTodayLens.Today,
                checkInMode = YouCheckInPanelMode.FullCheckIn,
                entries = sampleEntries(),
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
                draftPhysical = 4,
                draftSoreness = "Fresh",
                draftSpiritual = 5,
                draftPractice = "Swim",
                draftNote = "Afternoon swim reset everything.",
            ),
        )
    }

    @Test fun youChakraDayView() {
        render(
            name = "you-chakra-day",
            state = YouTodayUiState(
                today = today,
                lens = YouTodayLens.Chakra,
                entries = sampleEntries(),
                nowMs = afternoonMs + 600_000L,
                initialChakraSelected = ChakraCenter.Heart,
            ),
        )
    }

    @Test fun youLoggingJustMoodAndTodayList() {
        render(
            name = "you-logging-just-mood",
            state = YouTodayUiState(
                today = today,
                lens = YouTodayLens.Today,
                checkInMode = YouCheckInPanelMode.JustMood,
                entries = sampleEntries(),
                showSupportCard = false,
                healthAvailable = true,
                healthAllowed = allAllowed,
                healthDays = sampleHealthDays(),
                phoneDays = samplePhoneDays(),
                notificationsToday = 42,
                notificationsNormal = 55.0,
                nowMs = afternoonMs + 600_000L,
            ),
        )
    }

    @Test fun youTodaySupportCard() {
        val lowEntries = (0L..2L).map { d ->
            JournalEntry("low-$d", today - d, morningMs - d * 86_400_000L, CheckInMode.QuickMood, legacyMoodIndex = 0, emotional = 1)
        }
        render(
            name = "you-today-support",
            state = YouTodayUiState(
                today = today,
                lens = YouTodayLens.Today,
                checkInMode = YouCheckInPanelMode.JustMood,
                entries = lowEntries,
                showSupportCard = true,
                healthAvailable = false,
                healthAllowed = null,
                nowMs = afternoonMs,
            ),
        )
    }

    @Config(qualifiers = "w344dp-h882dp-notnight-xxhdpi")
    @Test fun youTodayCoverScreen() {
        render(
            name = "you-today-cover",
            state = YouTodayUiState(
                today = today,
                lens = YouTodayLens.Today,
                checkInMode = YouCheckInPanelMode.FullCheckIn,
                entries = sampleEntries(),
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
                draftSpiritual = 5,
                draftPractice = "Swim",
            ),
        )
    }

    @Config(qualifiers = "w344dp-h882dp-notnight-xxhdpi")
    @Test fun youChakraCoverScreen() {
        render(
            name = "you-chakra-cover",
            state = YouTodayUiState(
                today = today,
                lens = YouTodayLens.Chakra,
                entries = sampleEntries(),
                nowMs = afternoonMs + 600_000L,
                initialChakraSelected = ChakraCenter.Root,
            ),
        )
    }
}

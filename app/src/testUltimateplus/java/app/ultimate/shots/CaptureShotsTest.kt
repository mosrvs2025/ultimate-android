package app.ultimate.shots

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.ToolLaunch
import app.ultimate.core.UltimateTheme
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontFamily
import app.ultimate.capture.*
import app.ultimate.watch.UpdateLook
import app.ultimate.watch.WatchStep
import org.junit.Assert.assertEquals

/** The clock stands still here and a scroll would never end, so nothing scrolls. Capture's page in each state, its countdown, and the watch update card. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h832dp-notnight-xxhdpi")
class CaptureShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)
    private val did = ArrayList<String>(); private var look = CaptureLook()
    private fun save(name: String) { dir?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5))) } }

    private fun page(s: CaptureState, mode: Mode, level: Float = 0f) {
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { CapturePage(s, { level }, mode, look, emptyList(), {}, { did += it.name }, { look = it }, { did += "main" }, { did += "pause" }, { did += "rewind" }, { did += "keep" }) } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(900)
    }

    @Test fun readyToRecord() {
        page(CaptureState(), Mode.Screen); save("capture-screen")
        compose.onNodeWithContentDescription("Start recording the screen").performClick(); compose.onNodeWithText("Video").performClick(); compose.onNodeWithText("Voice").performClick(); assertEquals(listOf("main", "Video", "Voice"), did)
        compose.onNodeWithText("My voice").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); assertEquals(Hear.Me, look.hear)
        compose.onNodeWithContentDescription("My face in a bubble").assertExists()
    }
    @Test fun tapsPenAndSizeAreThere() {
        page(CaptureState(), Mode.Screen); compose.onNodeWithText("a minute", substring = true).assertExists()
        compose.onNodeWithContentDescription("Show my taps").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); assertEquals(false, look.taps)
    }
    @Test @Config(qualifiers = "w384dp-h1500dp-notnight-xxhdpi") fun theOptionsWhole() { page(CaptureState(), Mode.Screen); save("capture-options") }
    @Test fun drawingOnTheScreen() {
        compose.mainClock.autoAdvance = false; var done = false
        val round = List(40) { i -> val a = i / 39.0 * 6.5; Offset((560 + 300 * Math.cos(a)).toFloat(), (820 + 150 * Math.sin(a)).toFloat()) }
        compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFF4F6FA), Color(0xFF243447))))) {
            InkPad(listOf(Ink(InkMath.colors[0], false, round), Ink(InkMath.colors[1], true, listOf(Offset(240f, 1500f), Offset(520f, 1010f))))) { done = true }
            Box(Modifier.align(Alignment.CenterEnd)) { PenButton() }
            Box(Modifier.align(Alignment.TopCenter).padding(16.dp)) { RecordingPill(CaptureState(Phase.Rolling, Mode.Screen, ms = 36_000), Color(0xFF10151C), FontFamily.Default, onStop = { did += "stop" }) }
        } } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(300); save("capture-draw")
        compose.onNodeWithContentDescription("Take the last one back").performClick(); compose.onNodeWithContentDescription("Stop and save").performClick(); assertEquals(listOf("stop"), did)
        compose.onNodeWithContentDescription("Done drawing").performClick(); compose.mainClock.advanceTimeBy(600); compose.waitForIdle(); assertEquals(true, done)
    }
    @Test fun readyToFilm() { page(CaptureState(mode = Mode.Camera), Mode.Camera); save("capture-camera"); compose.onNodeWithText("Front").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); assertEquals(true, look.front) }
    @Test fun recording() {
        page(CaptureState(Phase.Rolling, Mode.Screen, ms = 134_000, hears = true), Mode.Screen, 0.7f); save("capture-rolling")
        compose.onNodeWithText("Pause").performClick(); compose.onNodeWithContentDescription("Stop").performClick(); assertEquals(listOf("pause", "main"), did)
    }
    @Test fun rewindSavesAndGoesOn() {
        page(CaptureState(Phase.Rolling, Mode.Screen, ms = 30_000, rewind = true, kept = 1), Mode.Screen, 0.5f); save("capture-rewind")
        compose.onNodeWithText("Pause").assertDoesNotExist(); compose.onNodeWithText("Save the last 30 seconds").performClick(); compose.onNodeWithText("Turn off").performClick(); assertEquals(listOf("keep", "main"), did)
    }
    @Test fun rewindIsOnTheCardToo() {
        compose.mainClock.autoAdvance = false; var on by androidx.compose.runtime.mutableStateOf(false)
        compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Color(0xFF3A6B8A))) { RecordCard(if (on) RecordKind.Screen else null, false, {}, { did += it.name }, { did += "save" }, {}, {}, rewind = on, onRewind = { did += "rewind" }) } } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(900); save("record-card"); compose.onNodeWithText("Save the last 30 seconds after it happened").performClick()
        on = true; compose.mainClock.advanceTimeBy(300); compose.waitForIdle(); save("record-card-rewind"); compose.onNodeWithText("Save the last 30 seconds").performClick(); compose.onNodeWithText("Turn off Rewind").performClick(); assertEquals(listOf("rewind", "save", "rewind"), did)
    }
    @Test fun paused() { page(CaptureState(Phase.Paused, Mode.Camera, ms = 3_725_000), Mode.Camera); save("capture-paused"); compose.onNodeWithText("Go on").assertIsDisplayed(); compose.onNodeWithText("Nothing is recorded until you go on").assertIsDisplayed() }

    @Test fun recordAsksWhichAndStartsOnTheNextTap() {
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Color(0xFF3A6B8A))) { RecordCard(null, false, { did += "turn" }, { did += it.name }, { did += "stop" }, {}, {}) } } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(900); save("record-card")
        for (w in listOf("voice", "video", "screen")) compose.onNodeWithContentDescription("Record $w").performClick()
        compose.onNodeWithText("Video uses the back camera").performClick(); assertEquals(listOf("Voice", "Video", "Screen", "turn"), did)
    }
    @Test fun whileItFilmsTheCardOnlyStopsIt() {
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { RecordCard(RecordKind.Video, false, {}, { did += it.name }, { did += "stop" }, {}, {}) } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(900); compose.onNodeWithText("Filming").assertIsDisplayed(); compose.onNodeWithText("Stop and save").performClick(); assertEquals(listOf("stop"), did)
    }
    @Test fun thePageOpensOnWhatIsRunningFirst() {
        assertEquals(RecordKind.Voice, RecordKind.first(RecordKind.Voice, null, false, false)); assertEquals(RecordKind.Video, RecordKind.first(RecordKind.Voice, Mode.Camera, false, false))
        assertEquals(RecordKind.Voice, RecordKind.first(RecordKind.Screen, null, true, false)); assertEquals("a recording was opened", RecordKind.Voice, RecordKind.first(RecordKind.Voice, Mode.Camera, false, true))
    }
    /** The real voice page, with the same switch on it, turning into the camera page. */
    @Test fun theRecorderHasVideoOnTheSamePage() {
        val app = ApplicationProvider.getApplicationContext<UltimateApp>(); val tool = app.tools.first { it.id == "recorder" }; compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { tool.Screen({}, ToolLaunch()) } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(900); save("record-voice")
        compose.onNodeWithText("Video").performClick(); compose.mainClock.advanceTimeBy(900); compose.waitForIdle(); compose.onNodeWithText("Tap to film").assertExists()
        compose.onNodeWithText("Voice").performClick(); compose.mainClock.advanceTimeBy(900); compose.waitForIdle(); compose.onNodeWithText("Tap the button to start").assertExists()
    }

    @Test fun countingDown() {
        Capture.state.value = CaptureState(Phase.Count, Mode.Screen, left = 3); compose.mainClock.autoAdvance = false
        try { compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Color(0xFF3A6B8A))) { CountDown(Mode.Screen, { did += "cancel" }, { did += "done" }) } } }
            compose.waitForIdle(); compose.mainClock.advanceTimeBy(550); save("capture-count"); compose.onNodeWithText("Tap to cancel").performClick(); assertEquals(listOf("cancel"), did)
        } finally { Capture.state.value = CaptureState() }
    }

    @Test fun watchUpdates() {
        compose.mainClock.autoAdvance = false; val old = 17L to "1.16.0"; val new = 18L to "1.17.0"
        compose.setContent { UltimateTheme { Column(Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            UpdateLook(old, new, null, false, {}) { did += "send" }; UpdateLook(old, new, WatchStep.of("got:45"), false, {}) {}; UpdateLook(old, new, WatchStep.of("confirm"), false, {}) {}; UpdateLook(new, new, null, true, {}) {}
        } } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(1_500); save("watch-update"); compose.onNodeWithText("Update my watch").performClick(); assertEquals(listOf("send"), did)
    }
}

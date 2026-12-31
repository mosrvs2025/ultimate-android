package app.ultimate.morse

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import app.ultimate.core.UltimateTheme
import app.ultimate.talk.*
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The walkie-talkie and Morse pages, with made-up phones. Pictures only when asked for. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w384dp-h840dp-night-xxhdpi")
class WalkieShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir = System.getProperty("screenshots.dir")?.let(::File)
    @OptIn(ExperimentalRoborazziApi::class)
    private fun save(name: String) { if (dir != null) compose.onRoot().captureRoboImage(File(dir.apply { mkdirs() }, "$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)) }
    private fun page(content: @Composable () -> Unit) { compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { Surface(Modifier.fillMaxSize()) { content() } } }; repeat(5) { compose.mainClock.advanceTimeBy(300); compose.waitForIdle() } }
    private val ears = listOf(Ear("a", "Kitchen phone", true), Ear("b", "Flip", true), Ear("c", "Old phone", false))

    @Test fun holdingTalksAndLettingGoStops() { var down = 0; var up = 0; val at = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).parse("2026-05-04 14:05")!!.time
        page { WalkieFace(TalkHub.State(said = listOf(Said("1", "Flip", at, ShortArray(16_000 * 4)), Said("2", "Kitchen phone", at - 300_000, null, "DINNER"))), ears, true, null, { 0f }, {}, { down++ }, { up++ }, {}, {}, {}, {}) }; save("walkie")
        compose.onNodeWithContentDescription("Talk").performTouchInput { down(center) }; compose.mainClock.advanceTimeBy(700); assertEquals(1, down); assertEquals(0, up)
        compose.onNodeWithContentDescription("Stop talking").performTouchInput { up() }; compose.mainClock.advanceTimeBy(100); assertEquals(1, up); compose.onNodeWithText("Old phone, away").assertIsNotEnabled() }
    @Test fun whileYouTalk() { page { WalkieFace(TalkHub.State(speaking = true), ears, true, null, { 0.7f }, {}, {}, {}, {}, {}, {}, {}) }; save("walkie-talking"); compose.onNodeWithText("Talk now. Let go when you're done").assertIsDisplayed() }
    @Test fun withoutOtherPhones() { var to = ""; page { WalkieFace(TalkHub.State(), emptyList(), false, null, { 0f }, {}, {}, {}, {}, {}, { to = it }, {}) }; save("walkie-alone"); compose.onNodeWithText("Connect my phones").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); assertEquals("mesh", to) }
    @Test fun aSilentPhoneSaysSo() { page { WalkieFace(TalkHub.State(sent = mapOf("a" to null, "b" to "It's on silent, so it keeps this for later.")), ears, true, null, { 0f }, {}, {}, {}, {}, {}, {}, {}) }; compose.onNodeWithText("Flip: It's on silent, so it keeps this for later.").assertIsDisplayed() }

    @Test fun feelingARoom() { page { app.ultimate.stir.StirFace(app.ultimate.stir.StirRadio.State(on = true, with = listOf("Flip"), phase = app.ultimate.stir.Stir.Phase.Moving, rate = 31), { 1.4f }, app.ultimate.stir.Stir.Keen.Middle, {}, {}, {}, {}, {}) }; save("stir"); compose.onNodeWithText("Something is moving").assertIsDisplayed() }
    @Test fun theMapGlowsBetweenThePhones() { val me = app.ultimate.stir.StirRadio.ME; fun k(a: String, b: String) = app.ultimate.stir.StirMap.key(a, b)
        page { app.ultimate.stir.StirFace(app.ultimate.stir.StirRadio.State(on = true, with = listOf("Flip", "Kitchen", "Old phone"), phase = app.ultimate.stir.Stir.Phase.Moving, rate = 88, lines = mapOf(k(me, "Flip") to 1.9f, k(me, "Kitchen") to 0.2f, k(me, "Old phone") to 0.3f, k("Flip", "Kitchen") to 0.5f, k("Flip", "Old phone") to 0.2f, k("Kitchen", "Old phone") to 0.9f)), { 1.9f }, app.ultimate.stir.Stir.Keen.Middle, {}, {}, {}, {}, {}) }; save("stir-map"); compose.onNodeWithText("Kitchen").assertIsDisplayed() }
    @Composable private fun Pad(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, content = content)
    @Test fun sending() { page { Pad { SendFace("ON MY WAY", {}, Way.Light, {}, true, 8, {}, false, {}, true, 10, null, listOf(MorseTo.Phone("a", "Flip")), {}, {}) } }; save("morse-send"); compose.onNodeWithText("Stop").assertIsDisplayed() }
    @Test fun reading() { page { Pad { ReadFace(1, MorseRead.Heard("MEET ME AT THE GA", 100.0, "-"), 0.9f, 700, null, -1, {}, {}) {} } }; save("morse-read"); compose.onNodeWithText("700 hertz, about 12 words a minute").assertIsDisplayed() }
    @Test fun tapping() { val keys = ArrayList<Boolean>(); page { Pad { TapFace(MorseRead.Heard("HELLO", 120.0, ".-"), false, null, listOf(MorseTo.Phone("a", "Flip")), { keys += it }, {}, {}) } }; save("morse-tap"); compose.onNodeWithContentDescription("Morse key").performTouchInput { down(center) }; compose.mainClock.advanceTimeBy(200); compose.onNodeWithContentDescription("Morse key").performTouchInput { up() }; compose.mainClock.advanceTimeBy(50); assertEquals(listOf(true, false), keys) }
    @Test fun theScreenNeverFlashesFast() = assertTrue(1000.0 / (2 * Morse.unit(Way.CALM)) <= 3.0)
}

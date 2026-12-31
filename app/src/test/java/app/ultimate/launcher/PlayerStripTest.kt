package app.ultimate.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import app.ultimate.UltimateApp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w352dp-h780dp-xhdpi")
class PlayerStripTest {
    @get:Rule val ui = createComposeRule()
    private var opens = 0
    private val commands = mutableListOf<Transport>()

    private fun show(width: Int, drive: Boolean, track: Track?) {
        ui.mainClock.autoAdvance = false
        ui.setContent {
            MaterialTheme {
                Box(Modifier.requiredWidth(width.dp)) {
                    PlayerStrip(track, "Open Suno", Color.White, Color.Cyan, Color.Black,
                        drive = drive, onOpen = { opens++ }, onAction = { commands.add(it) })
                }
            }
        }
        repeat(8) { ui.mainClock.advanceTimeByFrame() }
    }

    @Test fun homesMusicCardKeepsAlfieOffWhileItIsThere() {
        ui.mainClock.autoAdvance = false; val there = androidx.compose.runtime.mutableStateOf(true)
        val repo = LauncherRepo.get(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        ui.setContent { MaterialTheme { Box(Modifier.requiredWidth(320.dp)) { if (there.value) MusicCard(repo, null, LiveLine.Playing("Slow river", "The Lanterns", true, "some.player"), null, Modifier) } } }
        repeat(8) { ui.mainClock.advanceTimeByFrame() }
        val taken = app.ultimate.orb.KeepClear.taken.value!!; val card = ui.onNodeWithContentDescription("Playing Slow river", substring = true).fetchSemanticsNode()
        assertEquals(card.size.width.toFloat(), taken.width().toFloat(), 2f); assertEquals(card.size.height.toFloat(), taken.height().toFloat(), 2f)
        there.value = false; repeat(8) { ui.mainClock.advanceTimeByFrame() }
        assertNull(app.ultimate.orb.KeepClear.taken.value)
    }

    @Test fun titleOpensAppWithoutPausingOnNarrowHome() {
        show(210, false, Track("The Universe Has a Dial Tone", "BeMo", true))
        ui.onNodeWithText("The Universe Has a Dial Tone").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
        ui.runOnIdle { assertEquals(1, opens); assertTrue(commands.isEmpty()) }
        ui.onNodeWithContentDescription("Pause").performSemanticsAction(SemanticsActions.OnClick)
        ui.runOnIdle { assertEquals(listOf(Transport.Toggle), commands) }
    }

    @Test fun driveControlsFitAndSkipWithoutLaunching() {
        show(304, true, Track("Déjà Vu Is a Time Machine", "BeMo", false))
        listOf("Previous track", "Play", "Next track").forEach {
            ui.onNodeWithContentDescription(it).assertIsDisplayed().assertWidthIsAtLeast(56.dp)
                .assertHeightIsAtLeast(56.dp).performSemanticsAction(SemanticsActions.OnClick)
        }
        ui.runOnIdle {
            assertEquals(0, opens)
            assertEquals(listOf(Transport.Previous, Transport.Toggle, Transport.Next), commands)
        }
    }

    @Test fun driveStillHasControlsWithoutNotificationAccess() {
        show(288, true, null)
        ui.onNodeWithText("Open Suno").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
        ui.onNodeWithContentDescription("Play or pause").assertIsDisplayed()
        ui.onNodeWithContentDescription("Next track").assertIsDisplayed()
        ui.runOnIdle { assertEquals(1, opens) }
    }
}

class PlaybackProgressTest {
    @Test fun progressRespectsSpeedAndBounds() {
        assertNull(positionFraction(-1, 100, 0, 1f))
        assertNull(positionFraction(0, 0, 100, 1f))
        assertEquals(0.5f, positionFraction(100, 1000, 200, 2f)!!, 0.001f)
        assertEquals(1f, positionFraction(990, 1000, 200, 1f)!!, 0.001f)
        assertEquals(0.1f, positionFraction(100, 1000, -200, 1f)!!, 0.001f)
    }
}

package app.ultimate.squeeze.ui

import app.ultimate.UltimateApp
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w720dp-h900dp-xhdpi")
class SqueezeLayoutTest {
    @get:Rule val ui = createComposeRule()

    @org.junit.Before fun controlFrames() {
        ui.mainClock.autoAdvance = false
    }

    private fun frames() {
        repeat(8) { ui.mainClock.advanceTimeByFrame() }
    }

    @Test fun narrowLargeTextKeepsActionsSeparate() {
        var compares = 0
        var deletes = 0
        ui.setContent {
            val density = Density(LocalDensity.current.density, 1.5f)
            CompositionLocalProvider(LocalDensity provides density) {
                MaterialTheme {
                    Box(Modifier.width(288.dp)) {
                        ResultActions(false, true, { compares++ }, { deletes++ })
                    }
                }
            }
        }
        frames()
        val compare = ui.onNodeWithText("Compare")
        val delete = ui.onNodeWithText("Delete original")
        val first = compare.assertIsDisplayed().getUnclippedBoundsInRoot()
        val second = delete.assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(first.bottom <= second.top)
        assertTrue(second.right - second.left >= 260.dp)
        compare.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        ui.runOnIdle {
            assertEquals(1, compares)
            assertEquals(0, deletes)
        }
        delete.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        ui.runOnIdle { assertEquals(1, deletes) }
    }

    @Test fun wideWindowPlacesActionsSideBySide() {
        ui.setContent {
            MaterialTheme {
                Box(Modifier.requiredWidth(540.dp)) {
                    ResultActions(false, true, {}, {})
                }
            }
        }
        frames()
        val compare = ui.onNodeWithText("Compare").getUnclippedBoundsInRoot()
        val delete = ui.onNodeWithText("Delete original").getUnclippedBoundsInRoot()
        assertTrue("Buttons overlap: $compare and $delete", compare.right <= delete.left)
    }

    @Test fun coverScreenFitsTallRecordingAndKeepsControlsInView() {
        ui.setContent {
            Column(Modifier.width(320.dp)) {
                InlinePreview(screenHeightDp = 800) {
                    Box(Modifier.testTag("frame").aspectRatio(1080f / 2652f))
                }
                Box(Modifier.testTag("controls").fillMaxWidth().height(112.dp))
            }
        }
        frames()
        val frame = ui.onNodeWithTag("frame")
        val bounds = frame.getUnclippedBoundsInRoot()
        val height = bounds.bottom - bounds.top
        assertTrue(height >= 334.dp && height <= 337.dp)
        assertEquals(1080f / 2652f, (bounds.right - bounds.left).value / height.value, 0.01f)
        assertTrue(ui.onNodeWithTag("controls").getUnclippedBoundsInRoot().bottom <= 450.dp)
    }

    @Test fun landscapeUsesAvailableWidth() {
        ui.setContent {
            Box(Modifier.requiredWidth(320.dp)) {
                InlinePreview(screenHeightDp = 800) {
                    Box(Modifier.testTag("landscape").aspectRatio(16f / 9f))
                }
            }
        }
        frames()
        val landscape = ui.onNodeWithTag("landscape").getUnclippedBoundsInRoot()
        assertEquals(320f, (landscape.right - landscape.left).value, 1f)
        assertEquals(180f, (landscape.bottom - landscape.top).value, 1f)
    }

    @Test fun verticalDragScrollsAndHorizontalDragMovesOnlyDivider() {
        lateinit var scroll: ScrollState
        val fraction = mutableStateOf(0.5f)
        ui.setContent {
            scroll = rememberScrollState()
            Column(Modifier.size(280.dp).verticalScroll(scroll)) {
                Box(Modifier.size(260.dp).testTag("preview").comparisonDivider(fraction.value) { fraction.value = it })
                Spacer(Modifier.height(600.dp))
            }
        }
        frames()
        val preview = ui.onNodeWithTag("preview")
        preview.performTouchInput { swipeRight() }
        frames()
        ui.runOnIdle {
            assertTrue(fraction.value > 0.7f)
            assertEquals(0, scroll.value)
        }
        val previous = ui.runOnIdle { fraction.value }
        preview.performTouchInput { swipeUp() }
        frames()
        ui.runOnIdle {
            assertTrue(scroll.value > 0)
            assertEquals(previous, fraction.value, 0.001f)
        }
    }
}

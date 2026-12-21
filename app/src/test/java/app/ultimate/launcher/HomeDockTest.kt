package app.ultimate.launcher

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The dock by touch: hold and drag to rearrange, drag up to take out, swipe to shrink and grow, and the search bar opens search. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = app.ultimate.UltimateApp::class, qualifiers = "w384dp-h832dp-notnight-xxhdpi")
class HomeDockTest {
    @get:Rule val compose = createComposeRule()

    private val labels = mapOf("grok" to "Grok Bot", "claude" to "Claude", "chatgpt" to "ChatGPT", "gemini" to "Gemini", "maps" to "Maps")
    private var searched = 0

    private fun dock(): LauncherRepo {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE).edit().clear().commit()
        val repo = LauncherRepo(ctx)
        repo.setDockPinned(listOf("grok", "claude", "chatgpt"))
        compose.setContent {
            val pinned by repo.dockPinned.collectAsState()
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                HomeDock(repo, pinned, listOf("gemini", "maps"), labels, glow = null, onSearch = { searched++ }, onOpenUltimate = {}, onPick = {}, onHeight = {})
            }
        }
        compose.waitForIdle()
        return repo
    }

    /** Hold on [what], then move by [dx], [dy] pixels and let go. */
    private fun holdAndDrag(what: String, dx: Float, dy: Float) {
        compose.onNodeWithContentDescription(what, substring = true).performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(dx / 10, dy / 10)); advanceEventTime(16) }
            up()
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    private fun slot(): Float = with(compose.density) { 66.dp.toPx() }

    @Test fun holdingAndDraggingAnIconMovesItAlongTheDock() {
        val repo = dock()
        holdAndDrag("Grok Bot", slot() * 2, 0f)
        assertEquals(listOf("claude", "chatgpt", "grok"), repo.dockPinned.value)
    }

    @Test fun draggingALearnedAppAmongYoursKeepsIt() {
        val repo = dock()
        holdAndDrag("Gemini", -slot() * 3, 0f)
        assertEquals(listOf("gemini", "grok", "claude", "chatgpt"), repo.dockPinned.value)
    }

    @Test fun draggingAnIconUpOffTheDockTakesItOut() {
        val repo = dock()
        holdAndDrag("Claude", 0f, -with(compose.density) { 120.dp.toPx() })
        assertEquals(listOf("grok", "chatgpt"), repo.dockPinned.value)
    }

    @Test fun swipingTheDockDownShrinksItAndUpGrowsIt() {
        val repo = dock()
        assertTrue(repo.dockOpen())
        compose.onNodeWithContentDescription("Dock.", substring = true).performTouchInput { swipeDown() }
        compose.mainClock.advanceTimeBy(1_000)
        assertFalse(repo.dockOpen())
        compose.onNodeWithContentDescription("Dock.", substring = true).performTouchInput { swipeUp() }
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue(repo.dockOpen())
    }

    @Test fun swipingUpOnTheDockNeverJumpsIntoSearch() {
        val repo = dock()
        repeat(3) {
            compose.onNodeWithContentDescription("Dock.", substring = true).performTouchInput { swipeUp() }
            compose.mainClock.advanceTimeBy(1_000)
        }
        assertEquals(0, searched)
        assertTrue(repo.dockOpen())
    }

    @Test fun theSearchBarOpensSearch() {
        dock()
        compose.onNodeWithContentDescription("Search or ask").performClick()
        assertEquals(1, searched)
    }
}

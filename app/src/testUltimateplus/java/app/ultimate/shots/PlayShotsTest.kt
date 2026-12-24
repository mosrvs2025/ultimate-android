package app.ultimate.shots

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import app.ultimate.core.UltimateTheme
import app.ultimate.orb.BuddyLook
import app.ultimate.play.Game
import app.ultimate.play.GameKind
import app.ultimate.play.PlayRoom
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The games with made-up app icons: they play, and you can always get out. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w384dp-h832dp-xhdpi")
class PlayShotsTest {
    @get:Rule val compose = createComposeRule()
    private fun icons(): List<ImageBitmap> = listOf("M" to 0xFFEA4335, "C" to 0xFF1A73E8, "S" to 0xFF1DB954, "Y" to 0xFFFF0000, "P" to 0xFFFBBC04, "N" to 0xFF5B4BD6, "W" to 0xFF25D366, "T" to 0xFF111827, "K" to 0xFFF97316, "B" to 0xFF0EA5E9).map { (t, c) ->
        val b = Bitmap.createBitmap(108, 108, Bitmap.Config.ARGB_8888); val g = Canvas(b); g.drawColor(c.toInt()); g.drawText(t, 54f, 74f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1; textSize = 58f; textAlign = Paint.Align.CENTER; isFakeBoldText = true }); b.asImageBitmap() }
    private lateinit var game: Game; private var left = 0
    private fun play(k: GameKind) { compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Color(0xFF3A5A78))) { PlayRoom(k, icons(), BuddyLook.Dots, { left++ }, start = { game = it }) } } }; run(200) }
    private fun run(ms: Long) { compose.waitForIdle(); compose.mainClock.advanceTimeBy(ms); compose.waitForIdle() }
    private val dir = System.getProperty("screenshots.dir")?.let(::File)
    private fun save(n: String) { dir?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$n.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5))) } }
    private fun table() = compose.onNodeWithContentDescription("${game.kind.label} table")

    @Test fun pool() {
        play(GameKind.Pool); val from = game.ball.y
        table().performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(8f, 260f)) }; run(100); save("play-pool"); assertEquals("not yet", 0, game.score)
        table().performTouchInput { up() }; run(500); assertEquals(1, game.score); assertTrue(game.ball.y < from || game.ball.out); run(400); save("play-pool-break")
        run(400); compose.onNodeWithContentDescription("Play Hoops").performClick(); run(200); assertEquals(GameKind.Hoops, game.kind)
        compose.onNodeWithContentDescription("Stop playing").performClick(); run(1_000); assertEquals("out", 1, left)
    }

    @Test fun hoops() {
        play(GameKind.Hoops); table().performTouchInput { down(center); repeat(5) { moveBy(androidx.compose.ui.geometry.Offset(0f, -60f), 12) }; up() }
        run(1_050); save("play-hoops"); run(1_200); assertEquals(3, game.score)
        run(45_000); assertTrue(game.over); compose.onNodeWithText("Again").assertExists(); compose.onNodeWithText("3 points").assertExists(); save("play-over")
        compose.onNodeWithText("Again").performClick(); run(200); assertTrue(!game.over); compose.onAllNodesWithText("Again").assertCountEquals(0)
    }

    @Test fun bowling() {
        play(GameKind.Bowling); save("play-bowling"); table().performTouchInput { down(center); repeat(5) { moveBy(androidx.compose.ui.geometry.Offset(1f, -60f), 12) }; up() }
        run(480); save("play-bowling-hit"); run(6_000); assertTrue(game.ready); assertTrue(compose.onAllNodesWithText("Frame", substring = true).fetchSemanticsNodes().isNotEmpty())
    }
}

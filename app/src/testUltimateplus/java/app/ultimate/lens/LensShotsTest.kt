package app.ultimate.lens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import app.ultimate.core.UltimateTheme
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The camera's two pages over a drawn poster. The camera itself needs a phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class LensShotsTest {
    @get:Rule val compose = createComposeRule()
    private fun save(name: String) { val dir = System.getProperty("screenshots.dir") ?: return; compose.onRoot().captureRoboImage(File(dir, "$name.png"), RoborazziOptions(taskType = RoborazziTaskType.Record)) }
    private fun show(what: @androidx.compose.runtime.Composable () -> Unit) { compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize()) { what() } } }; compose.mainClock.advanceTimeBy(1_000) }
    private val poster = Bitmap.createBitmap(822, 1100, Bitmap.Config.ARGB_8888).also { b -> val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 822f, 1100f, 0xFF35506E.toInt(), 0xFFC98B5A.toInt(), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 822f, 1100f, p); p.shader = null; p.color = 0xFFF6EEDD.toInt(); c.drawRoundRect(160f, 200f, 660f, 760f, 18f, 18f, p)
        p.color = 0xFF22303C.toInt(); p.textSize = 60f; c.drawText("Lantern Night", 210f, 340f, p); p.textSize = 38f; c.drawText("Friday 15 January", 210f, 450f, p); c.drawText("7:30 pm", 210f, 510f, p) }

    @Test fun lookingThroughIt() {
        var shots = 0; val used = mutableListOf<Offer>(); val code = Offers.code("WIFI:T:WPA;S:Cafe Guest;P:not-a-real-one;;"); assertTrue(code.isNotEmpty())
        show { Image(poster.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop); Finder(code, false, null, false, { used += it }, {}, {}, { shots++ }, {}, {}, {}) }
        save("lens"); compose.onNodeWithContentDescription("Take a photo").performClick(); assertEquals(1, shots); assertEquals("a code never acts by itself", emptyList<Offer>(), used)
        compose.onNodeWithText(code.first().label).performClick(); assertEquals(listOf(code.first()), used)
    }
    @Test fun readingAPoster() {
        val t = "Lantern Night\nFriday 15 January\n7:30 pm"; val o = Offers.text(t, LocalDateTime.of(2026, 12, 27, 9, 0)); assertTrue("$o", o.any { it is Offer.Date })
        show { HeldPage(poster, Held(t, offers = o), true, {}, {}, {}, {}, {}, {}) }; save("lens-read")
    }
    @Test fun heAnswersFromHisPanel() {
        show { HeldPage(poster, Held("It's a poster for Lantern Night, on Friday 15 January at half past seven."), true, {}, {}, {}, {}, {}, {}) }; save("lens-answer")
        compose.onNodeWithText("What do you want to know?").assertDoesNotExist(); compose.onNodeWithText("He can be wrong", substring = true).assertExists()
    }
    @Test fun withoutABrain() {
        var brain = 0; show { HeldPage(poster, Held(), false, {}, {}, {}, {}, { brain++ }, {}) }; save("lens-nobrain"); compose.onNodeWithText("a brain to ask about it", substring = true).performClick(); assertEquals(1, brain)
    }
}

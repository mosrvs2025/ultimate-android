package app.ultimate

import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.ultimate.launcher.BURN
import app.ultimate.launcher.Effects
import app.ultimate.launcher.FxPlay
import app.ultimate.launcher.Goodbye
import app.ultimate.launcher.WATER
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/** The showy effects drawn by Android itself, with its graphics and its shader language, which the tests on a computer don't have. */
@RunWith(AndroidJUnit4::class)
class FxDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val ui get() = InstrumentationRegistry.getInstrumentation().uiAutomation
    private fun shell(c: String) = ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(c)).use { it.readBytes() }

    @Before fun animationsOn() { shell("settings put global animator_duration_scale 1") }

    /** The screen now, kept for looking at as well. */
    private fun shot(name: String): Bitmap { compose.waitForIdle(); android.os.SystemClock.sleep(250); val b = ui.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false); shell("screencap -p /sdcard/Download/fx-$name.png"); return b }
    /** Only the stage is compared: the bars around it have a life of their own. */
    private fun differ(a: Bitmap, b: Bitmap): Int { var n = 0; val dp = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density; for (y in (64 * dp).toInt() until (300 * dp).toInt() step 4) for (x in 0 until a.width step 4) { val p = a.getPixel(x, y); val q = b.getPixel(x, y); if (abs((p shr 8 and 255) - (q shr 8 and 255)) + abs((p shr 16 and 255) - (q shr 16 and 255)) > 14) n++ }; return n }
    private fun run(ms: Long) { compose.waitForIdle(); repeat((ms / 16).toInt()) { compose.mainClock.advanceTimeByFrame() } }

    @Test fun shadersCompile() { RuntimeShader(WATER); RuntimeShader(BURN) }

    @Test fun everyEffectIsDrawn() {
        var fx by mutableStateOf(Effects.Fun)
        compose.mainClock.autoAdvance = false
        compose.setContent { Column(Modifier.fillMaxSize().background(Color(0xFF111821)).padding(top = 60.dp, start = 20.dp, end = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { FxPlay(fx, Color(0xFF4DE0D0), Color(0xFF9B8CFF)) } }
        run(600); shot("still"); android.os.SystemClock.sleep(1_500); val still = shot("still"); val calm = differ(still, shot("still")); assertTrue("still before it is touched: $calm", calm < 20)
        compose.onRoot().performTouchInput { click(Offset(60.dp.toPx(), 230.dp.toPx())) }; run(380)
        val wet = differ(still, shot("water")); run(1_800); val dry = differ(still, shot("dry"))
        val drawn = HashMap<Goodbye, Int>()
        for ((how, at) in listOf(Goodbye.Lamp to 220L, Goodbye.Burn to 400L, Goodbye.Shatter to 330L)) {
            // Picking another one plays it by itself, a moment later. The one it starts with is played by closing the card.
            val picked = how != fx.goodbye; fx = Effects.Fun.copy(goodbye = how, water = false)
            if (picked) run(150 + at) else { run(300); compose.onNodeWithText("Close me").performClick(); run(at) }
            val mid = shot(how.name.lowercase()); run(1_000 - at); val gone = shot("gone"); drawn[how] = differ(mid, gone)
            run(1_600); compose.onNodeWithText("Close me").assertExists()
        }
        compose.onRoot().performTouchInput { down(Offset(150.dp.toPx(), 150.dp.toPx())); moveBy(Offset(30f, 0f)) }; run(100)
        repeat(5) { compose.onRoot().performTouchInput { moveBy(Offset(28f, 14f)) }; run(16) }
        shot("wobble"); compose.onRoot().performTouchInput { up() }; run(3_000)
        // Last, so there is a picture of everything even when one is wrong.
        assertTrue("water $wet, then $dry", wet > 200 && dry < 60); assertTrue("$drawn", drawn.values.all { it > 200 })
    }
}

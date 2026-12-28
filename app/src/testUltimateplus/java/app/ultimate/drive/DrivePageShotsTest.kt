package app.ultimate.drive

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.ToolLaunch
import app.ultimate.core.UltimateTheme
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The Drive page as it opens, parked and not recording. A rendering, not a photo. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h900dp-xxhdpi")
class DrivePageShotsTest {
    @get:Rule val compose = createComposeRule()
    private fun save(name: String) = System.getProperty("screenshots.dir")?.let { compose.onRoot().captureRoboImage(File(File(it).apply { mkdirs() }, "$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5))) }

    /** A made-up road: two lanes, a car ahead, one in the next lane, and a limit sign. Drawn here, not filmed. */
    private fun road(): android.graphics.Bitmap = android.graphics.Bitmap.createBitmap(360, 640, android.graphics.Bitmap.Config.ARGB_8888).also { b ->
        val c = android.graphics.Canvas(b); val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        fun box(col: Int, l: Float, t: Float, r: Float, bt: Float) { p.color = col; c.drawRoundRect(l, t, r, bt, 6f, 6f, p) }
        fun shape(col: Int, vararg v: Float) { p.color = col; val s = android.graphics.Path(); s.moveTo(v[0], v[1]); for (i in 2 until v.size step 2) s.lineTo(v[i], v[i + 1]); s.close(); c.drawPath(s, p) }
        c.drawColor(0xFF8FB7D9.toInt()); shape(0xFF6E8F63.toInt(), 0f, 320f, 360f, 320f, 360f, 640f, 0f, 640f); shape(0xFF4A4D52.toInt(), 150f, 320f, 235f, 320f, 420f, 640f, -90f, 640f)
        shape(0xFFE8E8E8.toInt(), 205f, 320f, 207f, 320f, 285f, 640f, 275f, 640f); shape(0xFFE0B43A.toInt(), 158f, 320f, 160f, 320f, 20f, 640f, 8f, 640f)
        box(0xFFB03A3A.toInt(), 152f, 318f, 206f, 356f); box(0xFF3C5A9A.toInt(), 238f, 316f, 300f, 360f); box(0xFFFFFFFF.toInt(), 306f, 250f, 334f, 286f)
        shape(0xFF20242A.toInt(), 0f, 470f, 180f, 440f, 360f, 470f, 360f, 640f, 0f, 640f)
    }

    /** Recording on a drive: the limit by your speed, the sign just read, and steady boxes on a clear picture. Then parked, asked and done. */
    @Test fun aDriveWithSignsAndThenParked() {
        val app = ApplicationProvider.getApplicationContext<UltimateApp>(); val t = System.currentTimeMillis(); compose.mainClock.autoAdvance = false
        val lead = Seen(RoadKind.Car, .41f, .49f, .58f, .56f, .9f)
        try {
            DashCam.frame.value = road()
            DashCam.state.value = DashState(recording = true, startedMs = t - 754_000, recordedMs = 34_000, clipBytes = 21_000_000, progressMs = android.os.SystemClock.elapsedRealtime())
            DashCam.road.value = RoadState(on = true, available = true, frames = 2_140, view = RoadView(t, Lead(RoadKind.Car, 21f, 1.6f, 0f, null, lead), 2, 0, 0, null, listOf(lead, Seen(RoadKind.Car, .655f, .49f, .84f, .565f, .8f))),
                signs = SignsNow(limit = 35, limitAtMs = t, sign = RoadSign(SignKind.Signal), signAtMs = t))
            compose.setContent { UltimateTheme { DriveTool(app).Screen({}, ToolLaunch()) } }; compose.mainClock.advanceTimeBy(1_500)
            compose.onNode(androidx.compose.ui.test.hasContentDescription("Speed limit 35")).assertExists(); compose.onNodeWithText("Signal ahead").assertExists(); save("drive_signs")
            ParkTalk.now.value = Parked("You took the phone out of its holder", t, endsAtMs = t + 8_000); compose.mainClock.advanceTimeBy(1_000)
            compose.onNodeWithText("Still driving").assertIsDisplayed(); save("drive_parked_soon")
            var said: Boolean? = null; ParkTalk.answer = { said = it }; compose.onNodeWithText("Still driving").performClick(); assertTrue(said == false)
            DashCam.state.value = DashState(); DashCam.road.value = RoadState(); DashCam.frame.value = null
            ParkTalk.now.value = Parked("", t, done = true, minutes = 12, metres = 6_920f, spot = true); compose.mainClock.advanceTimeBy(1_000)
            compose.onNodeWithText("12 min · 4.3 mi · spot saved").assertIsDisplayed(); save("drive_parked")
        } finally { ParkTalk.now.value = null; ParkTalk.answer = null; DashCam.state.value = DashState(); DashCam.road.value = RoadState(); DashCam.frame.value = null }
    }

    /** Keep a Blueprint is switched on where you read about it, not two screens away. */
    @Test fun keepABlueprintIsRightThere() {
        val app = ApplicationProvider.getApplicationContext<UltimateApp>()
        BlueprintFeed.enable(app, false)
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { DriveTool(app).Screen({}, ToolLaunch()) } }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Record").assertIsDisplayed(); save("drive_page")
        // By hand: scrolling to a node waits for a still screen, and this clock never lets one come.
        repeat(2) { compose.onRoot().performTouchInput { swipe(Offset(centerX, 700 * density), Offset(centerX, 200 * density), 400) }; compose.mainClock.advanceTimeBy(1_500) }
        compose.mainClock.advanceTimeBy(500); save("drive_page_blueprint")
        compose.onNodeWithText("Keep a Blueprint").performClick(); compose.mainClock.advanceTimeBy(500)
        assertTrue(BlueprintFeed.enabled(app)); BlueprintFeed.enable(app, false); assertFalse(BlueprintFeed.enabled(app))
    }

    /** The switch with what it can't do, trying it parked, and the line that shows while driving. */
    @Test fun watchingThatYouStayAwake() {
        compose.mainClock.autoAdvance = false
        try {
            DashCam.awake.value = AwakeCam(true, Awake.State.Watching)
            compose.setContent { UltimateTheme { androidx.compose.material3.Surface { androidx.compose.foundation.layout.Column { AwakeSetting(true) {}; AwakeLine() } } } }; compose.mainClock.advanceTimeBy(500)
            compose.onNodeWithText("Watching that you stay awake").assertIsDisplayed(); compose.onNodeWithText("Try it, parked").performClick(); compose.mainClock.advanceTimeBy(500)
            assertTrue(DashCam.awakeTry > android.os.SystemClock.elapsedRealtime()); compose.onNodeWithText("Shut your eyes for two seconds", substring = true).assertIsDisplayed(); save("drive_awake")
            DashCam.awake.value = AwakeCam(true, Awake.State.NoEyes); compose.mainClock.advanceTimeBy(500); compose.onNodeWithText("Can't see your eyes. Sunglasses?").assertIsDisplayed()
        } finally { DashCam.awake.value = AwakeCam(); DashCam.awakeTry = 0 }
    }
}

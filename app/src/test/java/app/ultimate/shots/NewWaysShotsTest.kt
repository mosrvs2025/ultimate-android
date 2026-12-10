package app.ultimate.shots

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.launcher.HomeApp
import app.ultimate.launcher.LauncherHome
import app.ultimate.launcher.LauncherRepo
import app.ultimate.launcher.LookPreset
import app.ultimate.launcher.Looks
import app.ultimate.launcher.SketchLetters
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

/** Renderings of the 2.50.0 home styles (Sketch, Bubbles, Shelves) and the pinch style picker, with made-up apps. Only with `-Pscreenshots`. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h832dp-notnight-xxhdpi")
class NewWaysShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)

    private val apps = listOf(
        "Bing" to "com.microsoft.bing", "Bixby" to "com.samsung.android.bixby.agent", "Browser" to "com.sec.android.app.sbrowser",
        "Bumble" to "com.bumble.app", "Business Suite" to "com.facebook.pages.app", "Calculator" to "com.sec.android.app.popupcalculator",
        "Calendar" to "com.samsung.android.calendar", "Camera" to "com.sec.android.app.camera", "Chase" to "com.chase.sig.android",
        "Chrome" to "com.android.chrome", "Clock" to "com.sec.android.app.clockpackage", "Gallery" to "com.sec.android.gallery3d",
        "Gmail" to "com.google.android.gm", "Instagram" to "com.instagram.android", "Maps" to "com.google.android.apps.maps",
        "Messages" to "com.samsung.android.messaging", "Netflix" to "com.netflix.mediaclient", "Notes" to "com.samsung.android.app.notes",
        "Phone" to "com.samsung.android.dialer", "Samsung Pay" to "com.samsung.android.spay", "Settings" to "com.android.settings",
        "Spotify" to "com.spotify.music", "Telegram" to "org.telegram.messenger", "Uber" to "com.ubercab", "WhatsApp" to "com.whatsapp",
        "YouTube" to "com.google.android.youtube", "Amazon" to "com.amazon.mShop.android.shopping", "Venmo" to "com.venmo",
    ).map { (l, p) -> HomeApp(p, l) }
    private val favs = listOf("com.whatsapp", "com.spotify.music", "com.google.android.gm", "com.sec.android.app.camera", "com.google.android.apps.maps")

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    private fun save(name: String) {
        compose.onRoot().captureRoboImage(dir!!.apply { mkdirs() }.resolve("$name.png").path,
            roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    }

    private fun home(look: LookPreset) {
        val repo = LauncherRepo(ApplicationProvider.getApplicationContext())
        repo.seed(apps, favs)
        repo.update { look.apply(it) }
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { LauncherHome(repo, 0, {}, autoLoad = false) } }
        compose.mainClock.advanceTimeBy(1_500)
    }

    @Test fun sketchWaiting() { assumeTrue(dir != null); home(Looks.sketch); save("newways-sketch") }

    @Test fun sketchAfterDrawingAnS() {
        assumeTrue(dir != null); home(Looks.sketch)
        val s = SketchLetters.sample('S', 0, 3.2f, SketchLetters.P(380f, 1150f))
        compose.onNodeWithContentDescription("Draw a letter to find an app").performTouchInput {
            down(Offset(s[0].x, s[0].y)); s.drop(1).forEach { p -> moveTo(Offset(p.x, p.y)) }; up()
        }
        compose.mainClock.advanceTimeBy(1_500)
        compose.onNodeWithContentDescription("Letters drawn: S").assertExists()
        save("newways-sketch-s")
    }

    @Test fun bubbles() { assumeTrue(dir != null); home(Looks.bubbles); save("newways-bubbles") }

    @Test fun shelves() { assumeTrue(dir != null); home(Looks.shelves); save("newways-shelves") }

    @Test fun pinchOpensTheStyles() {
        assumeTrue(dir != null); home(Looks.pulse)
        compose.onRoot().performTouchInput { pinch(Offset(centerX - 300f, centerY - 300f), Offset(centerX - 40f, centerY - 40f), Offset(centerX + 300f, centerY + 300f), Offset(centerX + 40f, centerY + 40f)) }
        compose.mainClock.advanceTimeBy(1_500)
        compose.onNodeWithText("Home styles").assertExists()
        save("newways-style-picker")
    }

    @Test fun desktop() { assumeTrue(dir != null); home(Looks.desktop); save("desktop-home") }

    @Test fun desktopDrawer() {
        assumeTrue(dir != null); home(Looks.desktop)
        compose.onNodeWithContentDescription("All apps: pull up").performClick()
        compose.mainClock.advanceTimeBy(1_500)
        compose.onNodeWithText("Search").assertExists()
        save("desktop-drawer")
    }

    @Test fun pinchHalfway() {
        assumeTrue(dir != null); home(Looks.desktop)
        compose.onRoot().performTouchInput {
            down(0, Offset(centerX - 300f, centerY - 300f)); down(1, Offset(centerX + 300f, centerY + 300f))
            moveTo(0, Offset(centerX - 260f, centerY - 260f)); moveTo(1, Offset(centerX + 260f, centerY + 260f))
            moveTo(0, Offset(centerX - 255f, centerY - 255f)); moveTo(1, Offset(centerX + 255f, centerY + 255f))
        }
        compose.mainClock.advanceTimeBy(800)
        save("desktop-pinch-halfway")
    }
}

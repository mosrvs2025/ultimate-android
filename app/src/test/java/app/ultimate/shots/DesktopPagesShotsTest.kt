package app.ultimate.shots

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.launcher.HomeApp
import app.ultimate.launcher.HomeStyle
import app.ultimate.launcher.LauncherHome
import app.ultimate.launcher.LauncherRepo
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

/** Desktop's pages with a search bar and a card on top of the apps, and the press-and-hold overview (2.61.0). Only with `-Pscreenshots`. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h832dp-notnight-xxhdpi")
class DesktopPagesShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)

    private val apps = listOf("Amazon", "Bing", "Bixby", "Browser", "Bumble", "Calculator", "Calendar", "Camera", "Chase", "Chrome", "Clock", "Contacts",
        "Drive", "Facebook", "Files", "Gallery", "Gmail", "Instagram", "Keep", "Maps", "Messages", "Netflix", "Notes", "Phone", "Photos", "Play Store",
        "Settings", "Slack", "Spotify", "Telegram", "Uber", "Venmo", "WhatsApp", "Wallet", "Weather", "YouTube").mapIndexed { i, l -> HomeApp("pkg.app$i", l) }

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    private fun save(name: String) {
        compose.onRoot().captureRoboImage(dir!!.apply { mkdirs() }.resolve("$name.png").path,
            roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    }

    private fun desktop() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        // Today has the battery card; page 1 has a search bar and the battery card above its apps, and opens as home.
        ctx.getSharedPreferences("launcher_widgets", Context.MODE_PRIVATE).edit()
            .putString("board", "c:Battery").putString("desk", "h:1|s,c:Battery").commit()
        val repo = LauncherRepo(ctx)
        repo.seed(apps, listOf("pkg.app23", "pkg.app20", "pkg.app16", "pkg.app7", "pkg.app28"))
        repo.update { it.copy(homeStyle = HomeStyle.Desktop) }
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { LauncherHome(repo, 0, {}, autoLoad = false) } }
        compose.mainClock.advanceTimeBy(1_500)
    }

    @Test fun pageWithSearchBar() {
        assumeTrue(dir != null); desktop()
        compose.onNodeWithText("Search or ask").assertExists()
        save("desktop-page-search")
    }

    @Test fun overview() {
        assumeTrue(dir != null); desktop()
        compose.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(width * 0.88f, height * 0.72f)) }
        compose.mainClock.advanceTimeBy(1_500)
        compose.onNodeWithText("Add widgets").assertExists()
        compose.onNodeWithText("Wallpaper").assertExists()
        compose.onAllNodesWithContentDescription("Home page")[0].assertExists()
        save("desktop-overview")
    }
}

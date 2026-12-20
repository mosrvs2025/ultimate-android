package app.ultimate.shots

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.launcher.DockRank
import app.ultimate.launcher.HomeApp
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp

/** The 3.6 home screen: the smart dock and the live line, with made-up apps and a made-up history of opens. Only with `-Pscreenshots`. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h832dp-notnight-xxhdpi")
class LivingHomeShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)

    private val apps = listOf(
        "YouTube" to "com.google.android.youtube", "Chrome" to "com.android.chrome", "Claude" to "com.anthropic.claude",
        "ChatGPT" to "com.openai.chatgpt", "Grok Bot" to "ai.x.grok", "Gemini" to "com.google.android.apps.bard",
        "Messages" to "com.samsung.android.messaging", "Spotify" to "com.spotify.music", "Maps" to "com.google.android.apps.maps",
        "Discord" to "com.discord", "Camera" to "com.sec.android.app.camera", "Gmail" to "com.google.android.gm", "Suno" to "com.suno.android",
    ).map { (l, p) -> HomeApp(p, l) }
    private val favs = listOf("com.google.android.youtube", "com.android.chrome")
    private val pinned = listOf("ai.x.grok", "com.anthropic.claude", "com.openai.chatgpt", "com.google.android.apps.bard")

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    private fun save(name: String) {
        compose.onRoot().captureRoboImage(dir!!.apply { mkdirs() }.resolve("$name.png").path,
            roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    }

    @Test fun dockAndLiveLine() = home("living-home", open = true)
    @Test fun slimDock() = home("living-home-slim", open = false)

    @Test fun musicCard() {
        assumeTrue(dir != null)
        val repo = LauncherRepo(ApplicationProvider.getApplicationContext())
        compose.setContent { UltimateTheme { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color(0xFF111821)).padding(20.dp)) {
            app.ultimate.launcher.MusicCard(repo, null, app.ultimate.launcher.LiveLine.Playing("Why Snowpiercer Makes No Sense", "Film Theory", true, "com.google.android.youtube"), null, androidx.compose.ui.Modifier)
        } } }
        compose.mainClock.advanceTimeBy(2_000)
        save("music-card")
    }

    private fun home(name: String, open: Boolean) {
        assumeTrue(dir != null)
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val now = System.currentTimeMillis()
        // Opens over the last few days: Gemini most, then Messages, Spotify, Maps, Discord, Gmail.
        val weights = mapOf("com.google.android.apps.bard" to 14, "com.samsung.android.messaging" to 9, "com.spotify.music" to 7,
            "com.google.android.apps.maps" to 5, "com.discord" to 4, "com.google.android.gm" to 3, "com.android.chrome" to 12)
        val log = weights.flatMap { (pkg, n) -> List(n) { i -> pkg to now - i * 5_400_000L } }.sortedBy { it.second }
        ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE).edit().putString("dockLog", DockRank.encodeLog(log))
            .putString("dockPinned", pinned.joinToString(",")).putBoolean("dockOpen", open).commit()
        @Suppress("DEPRECATION")
        ctx.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL, 62).putExtra(BatteryManager.EXTRA_SCALE, 100)
            .putExtra(BatteryManager.EXTRA_PLUGGED, BatteryManager.BATTERY_PLUGGED_AC))
        val repo = LauncherRepo(ctx)
        repo.seed(apps, favs)
        repo.usageForTests = false
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { LauncherHome(repo, 0, {}, autoLoad = false) } }
        repeat(6) { compose.mainClock.advanceTimeBy(500); Thread.sleep(150) }
        save(name)
    }
}

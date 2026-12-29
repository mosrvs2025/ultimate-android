package app.ultimate.shots

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.WeatherTest
import app.ultimate.core.UltimateTheme
import app.ultimate.launcher.Backdrop
import app.ultimate.launcher.HomeApp
import app.ultimate.launcher.LauncherHome
import app.ultimate.launcher.LauncherRepo
import app.ultimate.launcher.SkyFixed
import app.ultimate.launcher.WeatherPage
import app.ultimate.orb.Spot2
import app.ultimate.weather.Air
import app.ultimate.weather.WeatherStore
import app.ultimate.weather.WeatherTalk
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import androidx.compose.ui.test.performTextInput
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real sky over home, at made-up moments with made-up weather. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h832dp-notnight-xxhdpi")
class SkyShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val apps = listOf("YouTube", "Chrome", "Messages", "Spotify", "Maps", "Discord", "Camera", "Gmail", "Notes", "Gallery", "Phone", "Clock").map { HomeApp("demo." + it.lowercase(), it) }
    private var turn by mutableStateOf(0)
    private fun at(h: Int, m: Int = 0, d: Int = 27) = ZonedDateTime.of(2026, 12, d, h, m, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()
    @Before fun fixed() { assumeTrue(dir != null); val z = ZoneId.systemDefault().rules.getOffset(java.time.Instant.ofEpochMilli(at(12))).totalSeconds; SkyFixed.spot = Spot2(34.0, z / 240.0); SkyFixed.at = at(12); WeatherStore.forTests = true; WeatherStore.load(ctx); WeatherStore.allow(ctx, true) }
    @After fun loose() { SkyFixed.at = null; SkyFixed.spot = null; WeatherStore.allow(ctx, false); WeatherStore.allowed.value = null; WeatherStore.forTests = false }
    private fun save(name: String) = compose.onRoot().captureRoboImage(dir!!.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.4)))
    private fun settle(ms: Long = 1_600) { compose.waitForIdle(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(ms) }
    private fun home() { ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE).edit().clear().putString("dockPinned", "demo.maps,demo.camera").putBoolean("dockOpen", true).commit()
        val repo = LauncherRepo(ctx); repo.seed(apps, apps.take(4).map { it.pkg }); repo.usageForTests = false; repo.update { it.copy(backdrop = Backdrop.Galaxy) }; compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { androidx.compose.runtime.key(turn) { Box(Modifier.fillMaxSize()) { LauncherHome(repo, 0, {}, autoLoad = false) } } } }; repeat(3) { settle(500); Thread.sleep(60) } }
    private fun sky(name: String, t: Long, air: Air?, cloud: Int = 20) { SkyFixed.at = t; WeatherStore.flow.value = air?.let { a -> WeatherTalk.parse(WeatherTest.said(at(12)))!!.let { w -> w.copy(at = t, air = a, cloud = cloud, wind = 18.0) } }; turn++; repeat(3) { settle(700) }; save("sky-$name") }

    @Test fun theRealSkyOverHome() { home(); sky("morning", at(8), Air.Clear, 5); sky("noon", at(12, 20), Air.Part, 45); sky("sunset", at(16, 35), Air.Part, 25); sky("moon", at(23, 10), Air.Clear, 0); sky("rain", at(14), Air.Rain, 95); sky("storm-night", at(21, 30), Air.Storm, 100); sky("snow", at(10), Air.Snow, 90); sky("fog", at(9), Air.Fog, 80) }
    @Test fun askedOnceAndThenItIsThere() { WeatherStore.allowed.value = null; home(); save("sky-offer"); compose.onNode(hasContentDescription("No weather")).performClick(); settle(); assertEquals(false, WeatherStore.allowed.value) }
    @Test fun youPickThePlace() { fun shot(n: String) = compose.onNode(androidx.compose.ui.test.isDialog()).captureRoboImage(dir!!.resolve("$n.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
        fun wait(text: String) = compose.waitUntil(20_000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().isNotEmpty() }
        WeatherStore.choose(ctx, null); WeatherStore.here.value = "near Springfield"; SkyFixed.at = at(12); WeatherStore.flow.value = WeatherTalk.parse(WeatherTest.said(at(12)))
        compose.setContent { UltimateTheme { WeatherPage(true, {}, {}) } }; compose.waitForIdle(); compose.onNodeWithText("Near Springfield").assertExists(); compose.onNodeWithText("Change").performClick(); compose.waitForIdle(); shot("place-pick")
        compose.onNode(hasContentDescription("Type a town")).performTextInput("Paris"); wait("Texas"); shot("place-found"); compose.onNodeWithText("Texas").performClick(); compose.waitForIdle()
        assertEquals("Paris", WeatherStore.chosen.value?.name); assertEquals(33.66, app.ultimate.orb.Heaven.spot!!.lat, 0.1); assertEquals("yesterday's place is gone", null, WeatherStore.flow.value); compose.onNodeWithText("The place you picked").assertExists()
        assertEquals(listOf("Texas"), WeatherStore.lately(ctx).map { it.region }); WeatherStore.flow.value = WeatherTalk.parse(WeatherTest.said(at(12))); compose.waitForIdle(); shot("place-page"); WeatherStore.choose(ctx, null); assertEquals(null, WeatherStore.chosen.value) }
    @Test fun theHoursAndDaysAhead() { SkyFixed.at = at(12); WeatherStore.flow.value = WeatherTalk.parse(WeatherTest.said(at(12))); WeatherStore.units(ctx, true)
        compose.setContent { UltimateTheme { WeatherPage(true, {}, {}) } }; compose.waitForIdle(); compose.onNodeWithText("Cloudy · Rain around 3 PM").assertExists(); compose.onNode(androidx.compose.ui.test.isDialog()).captureRoboImage(dir!!.resolve("sky-page.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5))) }
}
